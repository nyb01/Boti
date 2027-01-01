import test from 'node:test';
import assert from 'node:assert/strict';
import { InMemoryStore } from '../src/store/inMemoryStore.mjs';

test('concurrent workers cannot claim the same task or exceed agent concurrency', async () => {
  const store = new InMemoryStore();
  const now = Date.now();
  await store.saveTask({
    id: 'task_race_1', userId: 'tenant_1', agentId: 'agent_1',
    status: 'QUEUED', nextAttemptAtMs: now - 1, expiresAtMs: now + 60000
  });

  const attempts = await Promise.all(
    Array.from({ length: 24 }, (_, i) => store.claimTaskAtomic({
      taskId: 'task_race_1',
      workerId: `worker_${i}`,
      leaseToken: `lease_${i}_token`,
      leaseExpiresAtMs: now + 30000,
      now,
      maxConcurrentTasks: 1
    }))
  );

  const winners = attempts.filter(Boolean);
  assert.equal(winners.length, 1);
  assert.equal((await store.getTask('task_race_1')).status, 'CLAIMED');
});

test('different tasks for one agent respect the concurrency limit', async () => {
  const store = new InMemoryStore();
  const now = Date.now();
  for (let i = 1; i <= 3; i++) {
    await store.saveTask({
      id: `task_${i}`, userId: 'tenant_1', agentId: 'agent_1',
      status: 'QUEUED', nextAttemptAtMs: now - 1, expiresAtMs: now + 60000
    });
  }
  const results = await Promise.all([1, 2, 3].map((i) => store.claimTaskAtomic({
    taskId: `task_${i}`, workerId: `worker_${i}`,
    leaseToken: `lease_${i}_token`, leaseExpiresAtMs: now + 30000,
    now, maxConcurrentTasks: 2
  })));
  assert.equal(results.filter(Boolean).length, 2);
});
