import test from 'node:test';
import assert from 'node:assert/strict';
import {
  AGENT_STATES,
  assertValidAgentTransition,
  assertValidTaskTransition,
  TASK_STATES
} from '../src/agents/lifecycle.mjs';
import { hasPermission, normalizeRole, PERMISSIONS, requireTenantOwnership, ROLES } from '../src/auth/rbac.mjs';
import { TokenVerifier } from '../src/auth/tokenVerifier.mjs';
import { QuotaManager } from '../src/agents/quotaManager.mjs';
import { InMemoryStore } from '../src/store/inMemoryStore.mjs';

test('lifecycle state machine enforces worker-only execution states and terminal invariants', () => {
  assert.throws(
    () => assertValidAgentTransition(AGENT_STATES.READY, AGENT_STATES.RUNNING, { isTrustedWorker: false }),
    /trusted backend worker/
  );
  assert.doesNotThrow(
    () => assertValidAgentTransition(AGENT_STATES.STARTING, AGENT_STATES.RUNNING, { isTrustedWorker: true })
  );
  assert.throws(
    () => assertValidAgentTransition(AGENT_STATES.CREATED, AGENT_STATES.READY, { isTrustedWorker: true }),
    /Invalid agent lifecycle transition/
  );
  assert.throws(
    () => assertValidAgentTransition(AGENT_STATES.TERMINATED, AGENT_STATES.RUNNING, { isTrustedWorker: true })
  );

  // Task transitions
  assert.doesNotThrow(() => assertValidTaskTransition(TASK_STATES.QUEUED, TASK_STATES.CLAIMED));
  assert.doesNotThrow(() => assertValidTaskTransition(TASK_STATES.CLAIMED, TASK_STATES.RUNNING));
  assert.doesNotThrow(() => assertValidTaskTransition(TASK_STATES.RUNNING, TASK_STATES.SUCCEEDED));
  assert.doesNotThrow(() => assertValidTaskTransition(TASK_STATES.RUNNING, TASK_STATES.RETRY_WAIT));
  assert.doesNotThrow(() => assertValidTaskTransition(TASK_STATES.RETRY_WAIT, TASK_STATES.QUEUED));
  assert.throws(() => assertValidTaskTransition(TASK_STATES.QUEUED, TASK_STATES.SUCCEEDED));
  assert.throws(() => assertValidTaskTransition(TASK_STATES.SUCCEEDED, TASK_STATES.RUNNING));
});

test('RBAC and token verification reject cross-tenant access and invalid worker credentials', async () => {
  assert.equal(normalizeRole(null), ROLES.USER);
  assert.equal(normalizeRole('SUPER_FAKE'), ROLES.USER);
  assert.equal(hasPermission(ROLES.USER, PERMISSIONS.WORKER_EXECUTE), false);
  assert.equal(hasPermission(ROLES.USER, PERMISSIONS.ADMIN_ALL), false);
  assert.equal(hasPermission(ROLES.ADMIN, PERMISSIONS.ADMIN_ALL), true);

  assert.throws(
    () => requireTenantOwnership({ uid: 'alice', role: ROLES.USER }, 'bob'),
    /cross-tenant/
  );
  assert.doesNotThrow(
    () => requireTenantOwnership({ uid: 'alice', role: ROLES.USER }, 'alice')
  );

  const verifier = new TokenVerifier({ authMode: 'firebase_admin', firebaseAuth: null, workerSharedSecret: 'very-strong-worker-secret-1234' });
  await assert.rejects(() => verifier.verifyUserRequest(''), /Missing Bearer/);
  assert.throws(() => verifier.verifyWorkerRequest('wrong-secret-0000000000000', 'w1'), /Invalid worker/);
  const okWorker = verifier.verifyWorkerRequest('very-strong-worker-secret-1234', 'w1');
  assert.equal(okWorker.role, ROLES.WORKER);
  assert.equal(okWorker.workerId, 'w1');
});

test('QuotaManager enforces concurrent agent caps and token budgets atomically', async () => {
  const store = new InMemoryStore();
  const qm = new QuotaManager({
    store,
    defaultMaxConcurrentAgents: 2,
    defaultMonthlyTokenBudget: 1000
  });

  await qm.checkAndReserveAgentSlot('u1');
  await qm.checkAndReserveAgentSlot('u1');
  await assert.rejects(() => qm.checkAndReserveAgentSlot('u1'), /Concurrent agent limit/);
  await qm.releaseAgentSlot('u1');
  await assert.doesNotReject(() => qm.checkAndReserveAgentSlot('u1'));

  await qm.consumeTokens('u1', 700);
  await assert.rejects(() => qm.consumeTokens('u1', 400), /token quota exceeded/);
  const concurrentResults = await Promise.allSettled([
    qm.consumeTokens('u1', 200),
    qm.consumeTokens('u1', 200)
  ]);
  assert.equal(concurrentResults.filter((r) => r.status === 'fulfilled').length, 1);
  assert.equal(concurrentResults.filter((r) => r.status === 'rejected').length, 1);
});
