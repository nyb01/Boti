import test from 'node:test';
import assert from 'node:assert/strict';
import { InMemoryStore } from '../src/store/inMemoryStore.mjs';
import { QuotaManager } from '../src/agents/quotaManager.mjs';
import { AuditService } from '../src/audit/auditService.mjs';
import { TelemetryService } from '../src/telemetry/telemetryService.mjs';
import { IdempotencyStore } from '../src/security/idempotency.mjs';
import { DurableTaskQueue } from '../src/queues/durableQueue.mjs';
import { AgentService } from '../src/agents/agentService.mjs';
import { WorkerRuntimeManager } from '../src/workers/workerRuntime.mjs';
import { TASK_STATES } from '../src/agents/lifecycle.mjs';

function buildHarness(clock = { now: 1_000_000 }) {
  const nowFn = () => clock.now;
  const store = new InMemoryStore();
  const telemetry = new TelemetryService(nowFn);
  const auditService = new AuditService(store, null, nowFn);
  const idempotencyStore = new IdempotencyStore({ nowFn });
  const quotaManager = new QuotaManager({
    store,
    defaultMaxConcurrentAgents: 10,
    defaultMaxConcurrentTasksPerAgent: 2,
    defaultMonthlyTokenBudget: 100_000
  });
  const queue = new DurableTaskQueue({
    store,
    quotaManager,
    auditService,
    telemetry,
    idempotencyStore,
    defaultLeaseMs: 10_000,
    baseBackoffMs: 500,
    nowFn
  });
  const agentService = new AgentService({ store, quotaManager, auditService, queue, nowFn });
  const workerManager = new WorkerRuntimeManager({ store, queue, agentService, auditService, heartbeatTimeoutMs: 5_000, nowFn });
  return { clock, store, telemetry, auditService, quotaManager, queue, agentService, workerManager };
}

test('concurrent multi-worker claiming prevents double execution and enforces per-agent concurrency', async () => {
  const { queue, agentService } = buildHarness();
  const agent = await agentService.createAgent('u1', {
    name: 'Concurrent Bot',
    category: 'WORKFLOW',
    systemPrompt: 'Execute tasks deterministically.',
    maxConcurrentTasks: 2
  });

  for (let i = 0; i < 4; i++) {
    await queue.enqueueTask({
      userId: 'u1',
      agent,
      title: `Task ${i}`,
      promptInput: `Payload ${i}`,
      idempotencyKey: `idem_conc_${i}`
    });
  }

  // 10 workers race concurrently; maxConcurrentTasks=2 guarantees exactly 2 claims succeed and all are distinct!
  const claims = await Promise.all(
    Array.from({ length: 10 }, (_, idx) => queue.claimNextTask({ workerId: `worker_${idx}` }))
  );
  const won = claims.filter(Boolean);
  assert.equal(won.length, 2);
  assert.notEqual(won[0].id, won[1].id);
});

test('duplicate enqueue with same idempotency key deduplicates safely', async () => {
  const { queue, agentService } = buildHarness();
  const agent = await agentService.createAgent('u1', {
    name: 'Idem Bot',
    category: 'ASSISTANT',
    systemPrompt: 'Avoid duplicate operations.'
  });

  const first = await queue.enqueueTask({
    userId: 'u1',
    agent,
    title: 'Billing sync',
    promptInput: 'Run sync once',
    idempotencyKey: 'idem_same_key_01'
  });
  const second = await queue.enqueueTask({
    userId: 'u1',
    agent,
    title: 'Billing sync',
    promptInput: 'Run sync once',
    idempotencyKey: 'idem_same_key_01'
  });

  assert.equal(first.deduplicated, false);
  assert.equal(second.deduplicated, true);
  assert.equal(first.task.id, second.task.id);
});

test('exponential backoff retries move to DEAD_LETTER after max retries', async () => {
  const { clock, store, queue, agentService } = buildHarness();
  const agent = await agentService.createAgent('u1', {
    name: 'Retry Bot',
    category: 'MONITORING',
    systemPrompt: 'Check endpoint health.',
    maxRetries: 2
  });

  const { task } = await queue.enqueueTask({
    userId: 'u1',
    agent,
    title: 'Flaky call',
    promptInput: 'Run flaky check',
    maxRetries: 2,
    idempotencyKey: 'idem_retry_01'
  });

  // Attempt 1 fails -> RETRY_WAIT
  const c1 = await queue.claimNextTask({ workerId: 'w1' });
  await queue.markRunning({ taskId: c1.id, workerId: 'w1', leaseToken: c1.leaseToken });
  const f1 = await queue.failTask({ taskId: c1.id, workerId: 'w1', leaseToken: c1.leaseToken, errorMessage: '503' });
  assert.equal(f1.status, TASK_STATES.RETRY_WAIT);
  assert.equal(f1.retryCount, 1);

  // Too early -> not claimable
  assert.equal(await queue.claimNextTask({ workerId: 'w1' }), null);

  // Advance clock past backoff (500ms)
  clock.now += 600;
  const c2 = await queue.claimNextTask({ workerId: 'w1' });
  assert.equal(c2.id, task.id);
  await queue.markRunning({ taskId: c2.id, workerId: 'w1', leaseToken: c2.leaseToken });
  const f2 = await queue.failTask({ taskId: c2.id, workerId: 'w1', leaseToken: c2.leaseToken, errorMessage: '503 again' });
  assert.equal(f2.status, TASK_STATES.RETRY_WAIT);
  assert.equal(f2.retryCount, 2);

  // Advance past 2nd backoff (1000ms) -> 3rd attempt exhausts maxRetries=2 -> DEAD_LETTER
  clock.now += 1200;
  const c3 = await queue.claimNextTask({ workerId: 'w1' });
  await queue.markRunning({ taskId: c3.id, workerId: 'w1', leaseToken: c3.leaseToken });
  const f3 = await queue.failTask({ taskId: c3.id, workerId: 'w1', leaseToken: c3.leaseToken, errorMessage: 'Still failing' });
  assert.equal(f3.status, TASK_STATES.DEAD_LETTER);

  const dlq = await store.listDlq();
  assert.equal(dlq.length, 1);
  assert.equal(dlq[0].taskId, task.id);
});

test('expired lease recovers task after worker crash and prevents stale worker completion', async () => {
  const { clock, queue, agentService, workerManager } = buildHarness();
  const agent = await agentService.createAgent('u1', {
    name: 'Recovery Bot',
    category: 'WORKFLOW',
    systemPrompt: 'Recover safely from worker crashes.'
  });
  await workerManager.registerWorker({ workerId: 'w_crash' });
  await workerManager.registerWorker({ workerId: 'w_healthy' });

  const { task } = await queue.enqueueTask({
    userId: 'u1',
    agent,
    title: 'Long job',
    promptInput: 'Process batch',
    maxRetries: 1,
    idempotencyKey: 'idem_lease_01'
  });

  const crashedClaim = await queue.claimNextTask({ workerId: 'w_crash', leaseMs: 1000 });
  assert.equal(crashedClaim.id, task.id);

  // Worker crashes; clock passes lease expiry
  clock.now += 1500;
  const reaped = await queue.reapExpiredLeases();
  assert.equal(reaped.recovered, 1);

  // Advance past backoff so healthy worker reclaims
  clock.now += 600;
  const healthyClaim = await queue.claimNextTask({ workerId: 'w_healthy' });
  assert.equal(healthyClaim.id, task.id);
  assert.equal(healthyClaim.assignedWorkerId, 'w_healthy');

  // Stale crashed worker cannot complete the task
  await assert.rejects(
    () => queue.completeTask({
      taskId: task.id,
      workerId: 'w_crash',
      leaseToken: crashedClaim.leaseToken,
      resultOutput: 'stale result'
    }),
    /stale worker lease/
  );
});

test('worker executes task end-to-end, validates cancellation, and respects tenant scope', async () => {
  const { store, queue, agentService, workerManager } = buildHarness();
  const agentA = await agentService.createAgent('tenant_a', {
    name: 'Alpha',
    category: 'ASSISTANT',
    systemPrompt: 'Answer concisely.'
  });
  await workerManager.registerWorker({ workerId: 'w_a' });

  await queue.enqueueTask({
    userId: 'tenant_a',
    agent: agentA,
    title: 'Valid run',
    promptInput: 'Say ready',
    idempotencyKey: 'idem_ok_01'
  });

  // Cross-tenant worker cannot claim tenant_a's task
  const wrongTenantClaim = await queue.claimNextTask({ workerId: 'w_a', allowedTenantUid: 'tenant_b' });
  assert.equal(wrongTenantClaim, null);

  const outcome = await workerManager.executeOnce({
    workerId: 'w_a',
    allowedTenantUid: 'tenant_a',
    executorFn: async () => ({
      planSummary: '1. Respond',
      resultOutput: 'Verified response from isolated worker',
      estimatedTokens: 42,
      modelUsed: 'gemini-4-hydrogen'
    })
  });
  assert.equal(outcome.outcome, 'SUCCEEDED');

  const updatedAgent = await store.getAgent('tenant_a', agentA.id);
  assert.equal(updatedAgent.lifecycleState, 'IDLE');
  assert.equal(updatedAgent.tasksCompleted, 1);
  assert.equal(updatedAgent.tokensUsed, 42);

  // Cancel queued task
  const queued = await queue.enqueueTask({
    userId: 'tenant_a',
    agent: agentA,
    title: 'Cancel me',
    promptInput: 'Stop before running',
    idempotencyKey: 'idem_cancel_01'
  });
  const cancelled = await queue.cancelTask({ tenantUid: 'tenant_a', actorUid: 'tenant_a', taskId: queued.task.id });
  assert.equal(cancelled.status, TASK_STATES.CANCELLED);
});
