import test from 'node:test';
import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import { loadConfig } from '../src/config/env.mjs';
import { createLogger } from '../src/security/logger.mjs';
import { RateLimiter } from '../src/security/rateLimiter.mjs';
import { IdempotencyStore } from '../src/security/idempotency.mjs';
import { TokenVerifier } from '../src/auth/tokenVerifier.mjs';
import { AuditService } from '../src/audit/auditService.mjs';
import { TelemetryService } from '../src/telemetry/telemetryService.mjs';
import { QuotaManager } from '../src/agents/quotaManager.mjs';
import { AgentService } from '../src/agents/agentService.mjs';
import { DurableTaskQueue } from '../src/queues/durableQueue.mjs';
import { WorkerRuntimeManager } from '../src/workers/workerRuntime.mjs';
import { InMemoryStore } from '../src/store/inMemoryStore.mjs';
import { createBotiHttpServer } from '../src/api/server.mjs';
import { ServerMemoryCrypto } from '../src/security/memoryCrypto.mjs';

test('HTTP API enforces auth, cross-tenant denial, command-vs-state separation, ENC:v1 memory, and worker protocol', async () => {
  const workerSecret = 'test-worker-secret-9876543210';
  const config = loadConfig({
    NODE_ENV: 'test',
    BOTI_ALLOWED_ORIGINS: 'https://app.boti.example',
    BOTI_WORKER_SHARED_SECRET: workerSecret
  });

  const store = new InMemoryStore();
  const telemetry = new TelemetryService();
  const logs = [];
  const logger = createLogger('info', (line) => logs.push(line));
  const auditService = new AuditService(store, logger);
  const rateLimiter = new RateLimiter({ maxRequests: 100 });
  const idempotencyStore = new IdempotencyStore();
  const quotaManager = new QuotaManager({ store });
  const queue = new DurableTaskQueue({ store, quotaManager, auditService, telemetry, idempotencyStore });
  const agentService = new AgentService({ store, quotaManager, auditService, queue });
  const workerManager = new WorkerRuntimeManager({ store, queue, agentService, auditService });

  const fakeFirebaseAuth = {
    async verifyIdToken(token) {
      if (token === 'tok_alice') return { uid: 'alice', email: 'alice@example.com', role: 'USER' };
      if (token === 'tok_bob') return { uid: 'bob', email: 'bob@example.com', role: 'USER' };
      throw new Error('bad token');
    }
  };
  const tokenVerifier = new TokenVerifier({
    authMode: 'firebase_admin',
    firebaseAuth: fakeFirebaseAuth,
    workerSharedSecret: workerSecret
  });

  const server = createBotiHttpServer({
    config, store, tokenVerifier, rateLimiter, auditService,
    telemetry, quotaManager, agentService, queue, workerManager, logger
  });

  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const port = server.address().port;
  const base = `http://127.0.0.1:${port}`;

  try {
    // Health endpoint
    const health = await fetch(`${base}/healthz`);
    assert.equal(health.status, 200);

    // Unauthenticated request rejected
    const unauth = await fetch(`${base}/v1/agents`);
    assert.equal(unauth.status, 401);

    // Alice creates an agent
    const createRes = await fetch(`${base}/v1/agents`, {
      method: 'POST',
      headers: { Authorization: 'Bearer tok_alice', 'Content-Type': 'application/json' },
      body: JSON.stringify({
        name: 'API Agent',
        category: 'SUPPORT',
        primaryModel: 'gemini-4-hydrogen',
        thinkingLevel: 'LOW',
        systemPrompt: 'Support customers reliably.'
      })
    });
    assert.equal(createRes.status, 201);
    const { agent } = await createRes.json();
    assert.equal(agent.lifecycleState, 'READY');
    assert.equal(agent.assignedWorkerId, '');

    // Alice submits START command -> agent must NOT become RUNNING without worker confirmation
    const cmdRes = await fetch(`${base}/v1/agents/${agent.id}/commands`, {
      method: 'POST',
      headers: { Authorization: 'Bearer tok_alice', 'Content-Type': 'application/json' },
      body: JSON.stringify({ action: 'START' })
    });
    assert.equal(cmdRes.status, 202);
    const cmdData = await cmdRes.json();
    assert.equal(cmdData.command.status, 'PENDING_WORKER');
    assert.notEqual(cmdData.agent.lifecycleState, 'RUNNING');

    // Bob cannot access Alice's agent
    const bobGet = await fetch(`${base}/v1/agents/${agent.id}`, {
      headers: { Authorization: 'Bearer tok_bob' }
    });
    assert.equal(bobGet.status, 404);

    // Plaintext memory rejected by API
    const plainMem = await fetch(`${base}/v1/agents/${agent.id}/memory`, {
      method: 'POST',
      headers: { Authorization: 'Bearer tok_alice', 'Content-Type': 'application/json' },
      body: JSON.stringify({ namespace: 'KNOWLEDGE', key: 'secret', content: 'plaintext rejected' })
    });
    assert.equal(plainMem.status, 400);

    // ENC:v1 memory accepted
    const cryptoHelper = new ServerMemoryCrypto(crypto.randomBytes(32).toString('base64'));
    const aad = ServerMemoryCrypto.buildAad({ userId: 'alice', agentId: agent.id, namespace: 'KNOWLEDGE', key: 'pref' });
    const encMem = await fetch(`${base}/v1/agents/${agent.id}/memory`, {
      method: 'POST',
      headers: { Authorization: 'Bearer tok_alice', 'Content-Type': 'application/json' },
      body: JSON.stringify({ namespace: 'KNOWLEDGE', key: 'pref', content: cryptoHelper.encrypt('arabic', aad) })
    });
    assert.equal(encMem.status, 201);

    // Alice enqueues task -> worker registers, claims, runs, completes
    const taskRes = await fetch(`${base}/v1/agents/${agent.id}/tasks`, {
      method: 'POST',
      headers: {
        Authorization: 'Bearer tok_alice',
        'Content-Type': 'application/json',
        'Idempotency-Key': 'idem_api_task_1'
      },
      body: JSON.stringify({ title: 'API Job', promptInput: 'Generate summary' })
    });
    assert.equal(taskRes.status, 202);
    const { task } = await taskRes.json();
    assert.equal(task.status, 'QUEUED');

    const wHeaders = {
      'Content-Type': 'application/json',
      'X-Worker-Secret': workerSecret,
      'X-Worker-Id': 'worker_api_1'
    };
    assert.equal((await fetch(`${base}/v1/workers/register`, { method: 'POST', headers: wHeaders, body: '{}' })).status, 200);
    const claimJson = await (await fetch(`${base}/v1/workers/claim`, { method: 'POST', headers: wHeaders, body: '{}' })).json();
    assert.equal(claimJson.task.id, task.id);

    const runRes = await fetch(`${base}/v1/workers/tasks/${task.id}/running`, {
      method: 'POST', headers: wHeaders, body: JSON.stringify({ leaseToken: claimJson.task.leaseToken })
    });
    assert.equal(runRes.status, 200);

    const doneRes = await fetch(`${base}/v1/workers/tasks/${task.id}/complete`, {
      method: 'POST',
      headers: wHeaders,
      body: JSON.stringify({
        leaseToken: claimJson.task.leaseToken,
        resultOutput: 'Verified summary result',
        measuredLatencyMs: 120,
        estimatedTokens: 30
      })
    });
    assert.equal(doneRes.status, 200);
    const doneJson = await doneRes.json();
    assert.equal(doneJson.task.status, 'SUCCEEDED');
    assert.equal(doneJson.task.measurementSource, 'MEASURED_BACKEND_WORKER');

    // Audit log captured backend events without leaking plaintext or secrets
    const auditRes = await (await fetch(`${base}/v1/audit`, { headers: { Authorization: 'Bearer tok_alice' } })).json();
    assert.ok(auditRes.auditLogs.length >= 3);
    assert.ok(auditRes.auditLogs.every((e) => e.source === 'TRUSTED_BACKEND'));
    assert.equal(logs.some((line) => line.includes(workerSecret)), false);
  } finally {
    await new Promise((resolve) => server.close(resolve));
  }
});
