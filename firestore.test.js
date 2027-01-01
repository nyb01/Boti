import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds
} from '@firebase/rules-unit-testing';

const PROJECT_ID = 'gen-lang-client-0418493380';
const rules = fs.readFileSync('firestore.rules', 'utf8');

function pastTime() {
  return new Date(Date.now() - 1000);
}

function makeProfile(uid, overrides = {}) {
  const now = pastTime();
  return {
    userId: uid,
    displayName: 'Boti User',
    email: 'user@example.com',
    plan: 'FREE',
    monthlyBotQuota: 50000,
    totalBotsGenerated: 0,
    defaultRegion: 'ME_CENTRAL',
    preferredTheme: 'DARK',
    preferredLanguage: 'AR',
    createdAt: now,
    updatedAt: now,
    ...overrides
  };
}

function makeAgent(uid, overrides = {}) {
  const now = pastTime();
  return {
    userId: uid,
    name: 'Support Agent Alpha',
    description: 'Handles customer order inquiries',
    category: 'SUPPORT',
    language: 'BILINGUAL',
    tags: ['support'],
    modelProvider: 'FIREBASE_GEMINI',
    primaryModel: 'gemini-4-hydrogen',
    fallbackModel: 'gemini-3.5-flash-lite',
    thinkingLevel: 'LOW',
    temperature: 0.4,
    maxOutputTokens: 2048,
    contextWindowTokens: 32768,
    systemPrompt: 'Assist customers clearly and safely.',
    behavioralRules: 'Never reveal internal credentials.',
    responseTone: 'PROFESSIONAL',
    memoryShortTermEnabled: true,
    memoryLongTermEnabled: true,
    memoryRetentionDays: 30,
    allowedTools: ['MEMORY_READ', 'MEMORY_WRITE'],
    allowedPermissions: ['TASK_EXECUTE'],
    requireHumanApproval: false,
    allowBotToBotComms: true,
    maxExecutionSeconds: 30,
    maxRetries: 2,
    cpuLimitUnits: 1,
    memoryLimitMb: 512,
    tokenBudgetMonthly: 200000,
    maxConcurrentTasks: 2,
    storageLimitMb: 50,
    networkPolicy: 'AI_GATEWAY_ONLY',
    riskLevel: 'LOW',
    lifecycleState: 'CONFIGURED',
    requestedState: 'NONE',
    runtimeSource: 'BACKEND_WORKER_REQUIRED',
    runtimeVersion: '3.0.0',
    region: 'ME_CENTRAL',
    tasksCompleted: 0,
    failedTasks: 0,
    tokensUsed: 0,
    lastLatencyMs: 0,
    assignedWorkerId: '',
    workerHealth: 'UNKNOWN',
    currentTaskId: '',
    lastHeartbeatAt: null,
    createdAt: now,
    updatedAt: now,
    ...overrides
  };
}

function makeQueuedTask(uid, agentId, overrides = {}) {
  const now = pastTime();
  return {
    userId: uid,
    agentId,
    title: 'Summarize queue',
    promptInput: 'Summarize open support tickets',
    status: 'QUEUED',
    priority: 5,
    planSummary: '',
    resultOutput: '',
    errorMessage: '',
    retryCount: 0,
    maxRetries: 2,
    measuredLatencyMs: 0,
    estimatedTokens: 0,
    assignedWorkerId: '',
    leaseExpiresAt: null,
    correlationId: 'corr_test_123456',
    idempotencyKey: 'idem_test_123456',
    measurementSource: 'PENDING_WORKER',
    createdAt: now,
    updatedAt: now,
    ...overrides
  };
}

test('Boti zero-trust backend-authoritative Firestore rules', async () => {
  const testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: '127.0.0.1',
      port: 8085
    }
  });

  try {
    const owner = testEnv.authenticatedContext('owner_uid');
    const other = testEnv.authenticatedContext('other_uid');
    const unauth = testEnv.unauthenticatedContext();

    const ownerDb = owner.firestore();
    const otherDb = other.firestore();
    const unauthDb = unauth.firestore();

    // 1. Profile least-privilege & escalation blocks
    await assertFails(unauthDb.doc('users/owner_uid').set(makeProfile('owner_uid')));
    await assertFails(ownerDb.doc('users/owner_uid').set(makeProfile('owner_uid', { plan: 'ENTERPRISE' })));
    await assertSucceeds(ownerDb.doc('users/owner_uid').set(makeProfile('owner_uid')));
    await assertFails(ownerDb.doc('users/owner_uid').update({ plan: 'PRO', updatedAt: pastTime() }));
    await assertFails(ownerDb.doc('users/owner_uid').update({ monthlyBotQuota: 9999999, updatedAt: pastTime() }));
    await assertFails(ownerDb.doc('users/owner_uid').update({ totalBotsGenerated: 99, updatedAt: pastTime() }));
    await assertSucceeds(ownerDb.doc('users/owner_uid').update({ preferredLanguage: 'EN', updatedAt: pastTime() }));

    // 2. Agent lifecycle & worker authority blocks
    await assertFails(ownerDb.doc('users/owner_uid/agents/ag1').set(makeAgent('owner_uid', { lifecycleState: 'RUNNING' })));
    await assertFails(ownerDb.doc('users/owner_uid/agents/ag1').set(makeAgent('owner_uid', { lifecycleState: 'READY' })));
    await assertFails(ownerDb.doc('users/owner_uid/agents/ag1').set(makeAgent('owner_uid', { tasksCompleted: 5 })));
    await assertFails(ownerDb.doc('users/owner_uid/agents/ag1').set(makeAgent('owner_uid', { assignedWorkerId: 'fake_w1' })));
    await assertSucceeds(ownerDb.doc('users/owner_uid/agents/ag1').set(makeAgent('owner_uid')));

    // Client cannot transition lifecycleState or fabricate metrics/worker fields
    await assertFails(ownerDb.doc('users/owner_uid/agents/ag1').update({ lifecycleState: 'RUNNING', updatedAt: pastTime() }));
    await assertFails(ownerDb.doc('users/owner_uid/agents/ag1').update({ tasksCompleted: 1, updatedAt: pastTime() }));
    await assertFails(ownerDb.doc('users/owner_uid/agents/ag1').update({ workerHealth: 'HEALTHY', updatedAt: pastTime() }));
    await assertFails(ownerDb.doc('users/owner_uid/agents/ag1').update({ assignedWorkerId: 'w_fake', updatedAt: pastTime() }));
    await assertFails(ownerDb.doc('users/owner_uid/agents/ag1').delete());

    // Client MAY update safe config metadata or requestedState
    await assertSucceeds(ownerDb.doc('users/owner_uid/agents/ag1').update({ requestedState: 'START', updatedAt: pastTime() }));

    // 3. Cross-tenant access denied
    await assertFails(otherDb.doc('users/owner_uid/agents/ag1').get());
    await assertFails(otherDb.doc('users/owner_uid/agents/ag1/tasks/t1').get());
    await assertFails(otherDb.doc('users/owner_uid/agents/ag1/memory/m1').get());

    // 4. Tasks: client can only enqueue QUEUED request, cannot fabricate EXECUTING/SUCCEEDED/FAILED or mutate
    await assertFails(ownerDb.doc('users/owner_uid/agents/ag1/tasks/t_bad1').set(makeQueuedTask('owner_uid', 'ag1', { status: 'RUNNING' })));
    await assertFails(ownerDb.doc('users/owner_uid/agents/ag1/tasks/t_bad2').set(makeQueuedTask('owner_uid', 'ag1', { status: 'SUCCEEDED', resultOutput: 'fake' })));
    await assertFails(ownerDb.doc('users/owner_uid/agents/ag1/tasks/t_bad3').set(makeQueuedTask('owner_uid', 'ag1', { measuredLatencyMs: 50 })));
    await assertSucceeds(ownerDb.doc('users/owner_uid/agents/ag1/tasks/t1').set(makeQueuedTask('owner_uid', 'ag1')));
    await assertFails(ownerDb.doc('users/owner_uid/agents/ag1/tasks/t1').update({ status: 'SUCCEEDED', updatedAt: pastTime() }));
    await assertFails(ownerDb.doc('users/owner_uid/agents/ag1/tasks/t1').delete());

    // 5. Commands: client can enqueue PENDING command, cannot mutate/delete
    await assertSucceeds(ownerDb.doc('users/owner_uid/agents/ag1/commands/c1').set({
      userId: 'owner_uid',
      agentId: 'ag1',
      action: 'START',
      status: 'PENDING',
      correlationId: 'corr_cmd_123456',
      idempotencyKey: 'idem_cmd_123456',
      createdAt: pastTime()
    }));
    await assertFails(ownerDb.doc('users/owner_uid/agents/ag1/commands/c1').update({ status: 'APPLIED' }));
    await assertFails(ownerDb.doc('users/owner_uid/agents/ag1/commands/c1').delete());

    // 6. Memory: new writes must use ENC:v1 envelope
    await assertFails(ownerDb.doc('users/owner_uid/agents/ag1/memory/m_plain').set({
      userId: 'owner_uid',
      agentId: 'ag1',
      namespace: 'KNOWLEDGE',
      key: 'secret_key',
      content: 'plaintext secret must be denied',
      encryptionVersion: 0,
      encryptionAad: 'owner_uid|ag1|KNOWLEDGE|secret_key',
      version: 1,
      retentionDays: 30,
      createdAt: pastTime(),
      updatedAt: pastTime()
    }));
    await assertSucceeds(ownerDb.doc('users/owner_uid/agents/ag1/memory/m_enc').set({
      userId: 'owner_uid',
      agentId: 'ag1',
      namespace: 'KNOWLEDGE',
      key: 'customer_pref',
      content: 'ENC:v1:QUJDREVGR0hJSktMTU5PUFFSU1RVVldYWVo=',
      encryptionVersion: 1,
      encryptionAad: 'owner_uid|ag1|KNOWLEDGE|customer_pref',
      version: 1,
      retentionDays: 30,
      createdAt: pastTime(),
      updatedAt: pastTime()
    }));
    await assertFails(ownerDb.doc('users/owner_uid/agents/ag1/memory/m_enc').update({
      content: 'downgraded plaintext',
      encryptionVersion: 0,
      version: 2,
      updatedAt: pastTime()
    }));

    // 7. Audit logs: strictly backend-only writes
    await assertFails(ownerDb.doc('users/owner_uid/auditLogs/a1').set({
      userId: 'owner_uid',
      actorUid: 'owner_uid',
      action: 'ADMIN_BYPASS',
      targetType: 'SECURITY',
      targetId: 'ag1',
      result: 'SUCCESS',
      correlationId: 'corr_fake',
      summary: 'forged audit event',
      createdAt: pastTime()
    }));

    // 8. Inter-agent messaging: no self-loop, no forged PROCESSED status
    await assertFails(ownerDb.doc('users/owner_uid/agents/ag1/messages/msg_self').set({
      userId: 'owner_uid',
      fromAgentId: 'ag1',
      toAgentId: 'ag1',
      messageType: 'REQUEST',
      correlationId: 'corr_msg_123456',
      idempotencyKey: 'idem_msg_123456',
      payload: 'self loop',
      status: 'SENT',
      createdAt: pastTime()
    }));
    await assertFails(ownerDb.doc('users/owner_uid/agents/ag1/messages/msg_bad').set({
      userId: 'owner_uid',
      fromAgentId: 'ag2',
      toAgentId: 'ag1',
      messageType: 'REQUEST',
      correlationId: 'corr_msg_123456',
      idempotencyKey: 'idem_msg_123456',
      payload: 'forged processed',
      status: 'PROCESSED',
      createdAt: pastTime()
    }));

    // 9. Backend-only operational collections denied
    await assertFails(ownerDb.doc('workers/w1').get());
    await assertFails(ownerDb.doc('workers/w1').set({ status: 'HEALTHY' }));
    await assertFails(ownerDb.doc('taskQueue/q1').get());
    await assertFails(ownerDb.doc('deadLetterQueue/d1').get());
    await assertFails(ownerDb.doc('quotas/owner_uid').set({ maxAgents: 999 }));
    await assertFails(ownerDb.doc('telemetry/t1').set({ latencyMs: 1 }));
  } finally {
    await testEnv.cleanup();
  }
});
