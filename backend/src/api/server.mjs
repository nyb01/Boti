import http from 'node:http';
import crypto from 'node:crypto';
import { AuthError, PERMISSIONS, requirePermission, requireTenantOwnership } from '../auth/rbac.mjs';
import {
  ALLOWED_CATEGORIES,
  ALLOWED_COMMANDS,
  ALLOWED_MEMORY_NS,
  ALLOWED_MODELS,
  ALLOWED_THINKING,
  assertEncryptedEnvelope,
  assertEnum,
  assertInt,
  assertNoPrototypePollution,
  assertSafeId,
  assertString,
  ValidationError
} from '../security/validation.mjs';
import { ServerMemoryCrypto } from '../security/memoryCrypto.mjs';

const MAX_BODY_BYTES = 64 * 1024;

function readJsonBody(req) {
  return new Promise((resolve, reject) => {
    let total = 0;
    const chunks = [];
    req.on('data', (chunk) => {
      total += chunk.length;
      if (total > MAX_BODY_BYTES) {
        reject(Object.assign(new Error('Request payload too large'), { statusCode: 413, code: 'PAYLOAD_TOO_LARGE' }));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on('end', () => {
      if (chunks.length === 0) return resolve({});
      try {
        const parsed = JSON.parse(Buffer.concat(chunks).toString('utf8'));
        resolve(assertNoPrototypePollution(parsed));
      } catch (err) {
        if (err instanceof ValidationError) return reject(err);
        reject(new ValidationError('Malformed JSON body', 'INVALID_JSON'));
      }
    });
    req.on('error', reject);
  });
}

function sendJson(res, statusCode, payload, { origin = null, allowedOrigins = [] } = {}) {
  const headers = {
    'Content-Type': 'application/json; charset=utf-8',
    'X-Content-Type-Options': 'nosniff',
    'Cache-Control': 'no-store'
  };
  if (origin && allowedOrigins.includes(origin)) {
    headers['Access-Control-Allow-Origin'] = origin;
    headers['Vary'] = 'Origin';
  }
  res.writeHead(statusCode, headers);
  res.end(JSON.stringify(payload));
}

export function createBotiHttpServer({
  config,
  store,
  tokenVerifier,
  rateLimiter,
  auditService,
  telemetry,
  quotaManager,
  agentService,
  queue,
  workerManager,
  logger
}) {
  const server = http.createServer(async (req, res) => {
    const startMs = Date.now();
    const requestId = `req_${crypto.randomBytes(6).toString('hex')}`;
    const origin = req.headers.origin || null;
    const method = req.method || 'GET';
    const url = new URL(req.url || '/', `http://${req.headers.host || 'localhost'}`);
    const path = url.pathname;

    try {
      // Unauthenticated liveness & readiness endpoints for Cloud Run
      if (method === 'GET' && path === '/healthz') {
        return sendJson(res, 200, { status: 'ok', service: 'boti-backend', requestId });
      }
      if (method === 'GET' && path === '/readyz') {
        const workerHealth = await workerManager.getHealthSummary();
        const qStats = await queue.getQueueStats();
        return sendJson(res, 200, {
          status: 'ready',
          storageMode: config.storageMode,
          authMode: config.authMode,
          workers: workerHealth,
          queue: qStats
        });
      }

      // CORS preflight (strict allowlist; never wildcard)
      if (method === 'OPTIONS') {
        if (origin && config.allowedOrigins.includes(origin)) {
          res.writeHead(204, {
            'Access-Control-Allow-Origin': origin,
            'Access-Control-Allow-Methods': 'GET, POST, PUT, DELETE, OPTIONS',
            'Access-Control-Allow-Headers': 'Authorization, Content-Type, X-Worker-Secret, X-Worker-Id, Idempotency-Key',
            'Vary': 'Origin'
          });
          return res.end();
        }
        res.writeHead(204);
        return res.end();
      }

      // Rate limit by client IP or authenticated key
      const rateKey = `ip:${req.socket.remoteAddress || 'unknown'}`;
      const rl = rateLimiter.consume(rateKey);
      if (!rl.allowed) {
        telemetry?.inc('rateLimitRejections', 1);
        res.setHeader('Retry-After', String(Math.ceil(rl.retryAfterMs / 1000)));
        return sendJson(res, 429, { error: 'Too many requests', code: 'RATE_LIMITED', requestId }, { origin, allowedOrigins: config.allowedOrigins });
      }

      // Worker-authenticated endpoints (internal worker runtime channel)
      if (path.startsWith('/v1/workers/')) {
        const workerActor = tokenVerifier.verifyWorkerRequest(
          req.headers['x-worker-secret'],
          req.headers['x-worker-id']
        );
        requirePermission(workerActor, PERMISSIONS.WORKER_EXECUTE);
        const body = method === 'POST' ? await readJsonBody(req) : {};

        if (method === 'POST' && path === '/v1/workers/register') {
          const worker = await workerManager.registerWorker({
            workerId: workerActor.workerId,
            region: typeof body.region === 'string' ? body.region.slice(0, 32) : 'ME_CENTRAL',
            capabilities: Array.isArray(body.capabilities) ? body.capabilities : ['AGENT_EXECUTION'],
            maxConcurrency: Number.isInteger(body.maxConcurrency) ? body.maxConcurrency : 4
          });
          return sendJson(res, 200, { worker }, { origin, allowedOrigins: config.allowedOrigins });
        }
        if (method === 'POST' && path === '/v1/workers/heartbeat') {
          const worker = await workerManager.recordHeartbeat({
            workerId: workerActor.workerId,
            activeTaskIds: body.activeTaskIds || []
          });
          return sendJson(res, 200, { worker }, { origin, allowedOrigins: config.allowedOrigins });
        }
        if (method === 'POST' && path === '/v1/workers/agent') {
          const taskId = assertSafeId(body.taskId, 'taskId');
          const leaseToken = assertString(body.leaseToken, 'leaseToken', { min: 6, max: 128 });
          const task = await store.getTask(taskId);
          if (!task || task.assignedWorkerId !== workerActor.workerId ||
              task.leaseToken !== leaseToken ||
              !['CLAIMED', 'RUNNING'].includes(task.status) ||
              (task.leaseExpiresAtMs && task.leaseExpiresAtMs <= Date.now())) {
            throw new AuthError('Worker does not hold a valid lease for this task', 403, 'WORKER_TASK_SCOPE_DENIED');
          }
          const agent = await store.getAgent(task.userId, task.agentId);
          if (!agent) return sendJson(res, 404, { error: 'Agent not found' });
          return sendJson(res, 200, { agent });
        }
        if (method === 'POST' && path === '/v1/workers/claim') {
          const claimed = await queue.claimNextTask({
            workerId: workerActor.workerId,
            allowedTenantUid: body.allowedTenantUid ? assertSafeId(body.allowedTenantUid, 'allowedTenantUid') : null
          });
          return sendJson(res, 200, { task: claimed }, { origin, allowedOrigins: config.allowedOrigins });
        }
        const taskActionMatch = path.match(/^\/v1\/workers\/tasks\/([a-zA-Z0-9_-]+)\/(running|complete|fail|renew)$/);
        if (method === 'POST' && taskActionMatch) {
          const [, rawTaskId, action] = taskActionMatch;
          const taskId = assertSafeId(rawTaskId, 'taskId');
          const leaseToken = assertString(body.leaseToken, 'leaseToken', { min: 6, max: 128 });
          if (action === 'running') {
            const task = await queue.markRunning({ taskId, workerId: workerActor.workerId, leaseToken });
            return sendJson(res, 200, { task });
          }
          if (action === 'renew') {
            const task = await queue.renewLease({ taskId, workerId: workerActor.workerId, leaseToken });
            return sendJson(res, 200, { task });
          }
          if (action === 'complete') {
            const resultOutput = assertString(body.resultOutput, 'resultOutput', { min: 1, max: 8000 });
            const outcome = await queue.completeTask({
              taskId,
              workerId: workerActor.workerId,
              leaseToken,
              planSummary: typeof body.planSummary === 'string' ? body.planSummary : '',
              resultOutput,
              measuredLatencyMs: Number.isFinite(body.measuredLatencyMs) ? body.measuredLatencyMs : 1,
              estimatedTokens: Number.isInteger(body.estimatedTokens) ? body.estimatedTokens : 0,
              modelUsed: typeof body.modelUsed === 'string' ? body.modelUsed : 'worker-runtime'
            });
            return sendJson(res, 200, outcome);
          }
          if (action === 'fail') {
            const task = await queue.failTask({
              taskId,
              workerId: workerActor.workerId,
              leaseToken,
              errorMessage: typeof body.errorMessage === 'string' ? body.errorMessage : 'Worker failure',
              retryable: body.retryable !== false
            });
            return sendJson(res, 200, { task });
          }
        }
        return sendJson(res, 404, { error: 'Worker route not found', requestId });
      }

      // User-authenticated control plane endpoints
      const actor = await tokenVerifier.verifyUserRequest(req.headers.authorization);
      const send = (code, payload) => sendJson(res, code, payload, { origin, allowedOrigins: config.allowedOrigins });

      if (method === 'GET' && path === '/v1/metrics') {
        requirePermission(actor, PERMISSIONS.VIEW_METRICS);
        const wh = await workerManager.getHealthSummary();
        const qs = await queue.getQueueStats();
        return send(200, telemetry.snapshot({
          activeWorkers: wh.activeWorkers,
          unhealthyWorkers: wh.unhealthyWorkers,
          queueDepth: qs.depth,
          dlqDepth: qs.deadLetterDepth
        }));
      }

      if (method === 'GET' && path === '/v1/quotas') {
        requirePermission(actor, PERMISSIONS.MANAGE_OWN_AGENTS);
        return send(200, await quotaManager.getLimitsForTenant(actor.uid));
      }

      if (method === 'GET' && path === '/v1/audit') {
        requirePermission(actor, PERMISSIONS.READ_OWN_AUDIT);
        const logs = await auditService.listForTenant(actor.uid, 50);
        return send(200, { auditLogs: logs });
      }

      if (method === 'GET' && path === '/v1/agents') {
        requirePermission(actor, PERMISSIONS.MANAGE_OWN_AGENTS);
        return send(200, { agents: await agentService.listAgents(actor.uid) });
      }

      if (method === 'POST' && path === '/v1/agents') {
        requirePermission(actor, PERMISSIONS.MANAGE_OWN_AGENTS);
        const body = await readJsonBody(req);
        const primaryModel = body.primaryModel ? assertEnum(body.primaryModel, ALLOWED_MODELS, 'primaryModel') : 'gemini-4-hydrogen';
        const thinkingLevel = body.thinkingLevel ? assertEnum(body.thinkingLevel, ALLOWED_THINKING, 'thinkingLevel') : 'LOW';
        if ((primaryModel === 'gemini-4-hydrogen' || primaryModel === 'gemini-3.8-flash') && thinkingLevel === 'MINIMAL') {
          throw new ValidationError(`${primaryModel} requires thinkingLevel LOW or higher`);
        }
        const agent = await agentService.createAgent(actor.uid, {
          name: assertString(body.name, 'name', { min: 2, max: 80 }),
          description: typeof body.description === 'string' ? body.description.slice(0, 500) : '',
          category: assertEnum(body.category || 'ASSISTANT', ALLOWED_CATEGORIES, 'category'),
          primaryModel,
          thinkingLevel,
          systemPrompt: assertString(body.systemPrompt, 'systemPrompt', { min: 10, max: 2500 }),
          maxConcurrentTasks: body.maxConcurrentTasks !== undefined ? assertInt(body.maxConcurrentTasks, 'maxConcurrentTasks', { min: 1, max: 10 }) : 2,
          maxExecutionSeconds: body.maxExecutionSeconds !== undefined ? assertInt(body.maxExecutionSeconds, 'maxExecutionSeconds', { min: 5, max: 300 }) : 30,
          maxRetries: body.maxRetries !== undefined ? assertInt(body.maxRetries, 'maxRetries', { min: 0, max: 5 }) : 2,
          allowBotToBotComms: Boolean(body.allowBotToBotComms)
        });
        return send(201, { agent });
      }

      // Agent detail / commands / tasks / memory
      const agentMatch = path.match(/^\/v1\/agents\/([a-zA-Z0-9_-]+)(?:\/(commands|tasks|memory))?$/);
      if (agentMatch) {
        const [, rawAgentId, sub] = agentMatch;
        const agentId = assertSafeId(rawAgentId, 'agentId');
        const agent = await agentService.getAgent(actor.uid, agentId);
        if (!agent) return send(404, { error: 'Agent not found', requestId });
        requireTenantOwnership(actor, agent.userId);

        if (!sub && method === 'GET') return send(200, { agent });

        if (sub === 'commands' && method === 'POST') {
          requirePermission(actor, PERMISSIONS.MANAGE_OWN_AGENTS);
          const body = await readJsonBody(req);
          const action = assertEnum(body.action, ALLOWED_COMMANDS, 'action');
          const result = await agentService.submitCommand(actor.uid, agentId, {
            action,
            targetTaskId: body.targetTaskId ? assertSafeId(body.targetTaskId, 'targetTaskId') : null,
            idempotencyKey: req.headers['idempotency-key'] ? String(req.headers['idempotency-key']).slice(0, 64) : undefined
          });
          return send(202, result);
        }

        if (sub === 'tasks' && method === 'GET') {
          return send(200, { tasks: await store.listTasksForAgent(actor.uid, agentId) });
        }

        if (sub === 'tasks' && method === 'POST') {
          requirePermission(actor, PERMISSIONS.ENQUEUE_OWN_TASKS);
          const body = await readJsonBody(req);
          const idempotencyKey = assertString(
            String(req.headers['idempotency-key'] || body.idempotencyKey || `idem_${crypto.randomBytes(8).toString('hex')}`),
            'idempotencyKey',
            { min: 6, max: 64 }
          );
          const { task, deduplicated } = await queue.enqueueTask({
            userId: actor.uid,
            agent,
            title: assertString(body.title || 'Agent Task', 'title', { min: 2, max: 120 }),
            promptInput: assertString(body.promptInput, 'promptInput', { min: 2, max: 4000 }),
            priority: body.priority !== undefined ? assertInt(body.priority, 'priority', { min: 1, max: 10 }) : 5,
            maxRetries: agent.maxRetries ?? 2,
            timeoutMs: (agent.maxExecutionSeconds ?? 30) * 1000,
            idempotencyKey
          });
          return send(deduplicated ? 200 : 202, { task, deduplicated });
        }

        if (sub === 'memory' && method === 'POST') {
          requirePermission(actor, PERMISSIONS.MANAGE_OWN_AGENTS);
          const body = await readJsonBody(req);
          const ns = assertEnum(body.namespace || 'KNOWLEDGE', ALLOWED_MEMORY_NS, 'namespace');
          const key = assertString(body.key, 'key', { min: 1, max: 100 });
          const content = assertEncryptedEnvelope(body.content, 'content');
          const entry = {
            id: `mem_${crypto.randomBytes(8).toString('hex')}`,
            userId: actor.uid,
            agentId,
            namespace: ns,
            key,
            content,
            encryptionVersion: 1,
            encryptionAad: ServerMemoryCrypto.buildAad({ userId: actor.uid, agentId, namespace: ns, key }),
            version: 1,
            createdAtMs: Date.now()
          };
          await store.saveMemory(entry);
          return send(201, { entry: { id: entry.id, namespace: ns, key, encryptionVersion: 1 } });
        }

        if (sub === 'memory' && method === 'GET') {
          return send(200, { entries: await store.listMemory(actor.uid, agentId) });
        }
      }

      return send(404, { error: 'Route not found', requestId });
    } catch (err) {
      if (err instanceof AuthError) {
        telemetry?.inc('authRejections', 1);
      }
      const status = Number.isInteger(err?.statusCode) ? err.statusCode : 500;
      const safeMessage = status >= 500 ? 'Internal server error' : (err?.message || 'Request failed');
      logger?.warn('http_error', { requestId, method, path, status, code: err?.code || 'ERR', latencyMs: Date.now() - startMs });
      return sendJson(
        res,
        status,
        { error: safeMessage, code: err?.code || 'ERROR', requestId },
        { origin, allowedOrigins: config.allowedOrigins }
      );
    }
  });

  return server;
}
