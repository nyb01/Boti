import { loadConfig } from './config/env.mjs';
import { createLogger } from './security/logger.mjs';
import { RateLimiter } from './security/rateLimiter.mjs';
import { IdempotencyStore } from './security/idempotency.mjs';
import { TokenVerifier } from './auth/tokenVerifier.mjs';
import { AuditService } from './audit/auditService.mjs';
import { TelemetryService } from './telemetry/telemetryService.mjs';
import { QuotaManager } from './agents/quotaManager.mjs';
import { AgentService } from './agents/agentService.mjs';
import { DurableTaskQueue } from './queues/durableQueue.mjs';
import { WorkerRuntimeManager } from './workers/workerRuntime.mjs';
import { InMemoryStore } from './store/inMemoryStore.mjs';
import { createFirestoreAdminResources } from './store/firestoreAdminAdapter.mjs';
import { createBotiHttpServer } from './api/server.mjs';

async function main() {
  const config = loadConfig();
  const logger = createLogger(config.logLevel);

  let store;
  let firebaseAuth = null;
  if (config.storageMode === 'firestore') {
    const admin = await createFirestoreAdminResources({
      projectId: config.firebaseProjectId,
      databaseId: config.firestoreDatabaseId
    });
    store = admin.store;
    firebaseAuth = admin.auth;
  } else {
    store = new InMemoryStore();
  }

  const telemetry = new TelemetryService();
  const auditService = new AuditService(store, logger);
  const rateLimiter = new RateLimiter({ maxRequests: config.rateLimitMaxPerMin });
  const idempotencyStore = new IdempotencyStore();
  const quotaManager = new QuotaManager({
    store,
    defaultMaxConcurrentAgents: config.maxConcurrentAgentsFree,
    defaultMaxConcurrentTasksPerAgent: config.maxConcurrentTasksPerAgent,
    defaultMonthlyTokenBudget: config.tenantTokenBudgetFree
  });
  const queue = new DurableTaskQueue({
    store,
    quotaManager,
    auditService,
    telemetry,
    idempotencyStore,
    defaultLeaseMs: config.defaultLeaseMs
  });
  const agentService = new AgentService({ store, quotaManager, auditService, queue });
  const workerManager = new WorkerRuntimeManager({
    store,
    queue,
    agentService,
    auditService,
    heartbeatTimeoutMs: config.heartbeatTimeoutMs
  });
  const tokenVerifier = new TokenVerifier({
    authMode: config.authMode,
    firebaseAuth,
    workerSharedSecret: config.workerSharedSecret
  });

  const server = createBotiHttpServer({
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
  });

  // Periodic lease recovery loop
  const reaper = setInterval(() => {
    queue.reapExpiredLeases().catch((err) => logger.error('lease_reaper_error', { message: err?.message }));
  }, Math.max(5_000, Math.floor(config.defaultLeaseMs / 2)));

  server.listen(config.port, config.host, () => {
    logger.info('server_started', { port: config.port, storageMode: config.storageMode, authMode: config.authMode });
  });

  const shutdown = (signal) => {
    logger.info('shutdown_initiated', { signal });
    clearInterval(reaper);
    server.close(() => {
      logger.info('server_stopped');
      process.exit(0);
    });
    setTimeout(() => process.exit(1), 10_000).unref();
  };

  process.on('SIGTERM', () => shutdown('SIGTERM'));
  process.on('SIGINT', () => shutdown('SIGINT'));
}

main().catch((err) => {
  process.stderr.write(`${JSON.stringify({ level: 'fatal', msg: err?.message || 'Startup failed' })}\n`);
  process.exit(1);
});
