import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds
} from '@firebase/rules-unit-testing';

const PROJECT_ID = 'gen-lang-client-0418493380';
const DB_ID = 'ai-studio-android-02ca09f5-5395-42dd-9a5e-cfacc4baa039';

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
    lifecycleState: 'READY',
    runtimeSource: 'CLIENT_AI_LOGIC',
    runtimeVersion: '1.0.0',
    region: 'ME_CENTRAL',
    tasksCompleted: 0,
    failedTasks: 0,
    tokensUsed: 0,
    lastLatencyMs: 0,
    createdAt: now,
    updatedAt: now,
    ...overrides
  };
}

function makeFleet(uid, overrides = {}) {
  const now = pastTime();
  return {
    userId: uid,
    name: 'QA Fleet',
    description: 'Load testing blueprint',
    category: 'QA_LOAD',
    prefix: 'QA-BOT',
    targetCount: 10000,
    status: 'PAUSED',
    region: 'ME_CENTRAL',
    responseTone: 'TECHNICAL',
    systemPrompt: 'Authorized QA checks only.',
    rateLimitPerMin: 500,
    concurrency: 50,
    timeoutSeconds: 15,
    seed: 12345,
    successRate: 0,
    avgLatencyMs: 0,
    tasksCompleted: 0,
    errorCount: 0,
    personaTags: ['qa'],
    createdAt: now,
    updatedAt: now,
    ...overrides
  };
}

test('Boti zero-trust Firestore rules verification', async () => {
  const testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: '127.0.0.1',
      port: 8085
    }
  });

  try {
    const aliceCtx = testEnv.authenticatedContext('alice_123');
    const bobCtx = testEnv.authenticatedContext('bob_456');
    const anonCtx = testEnv.unauthenticatedContext();

    const aliceDb = aliceCtx.firestore(DB_ID);
    const bobDb = bobCtx.firestore(DB_ID);
    const anonDb = anonCtx.firestore(DB_ID);

    // 1. Unauthenticated read/write denied
    await assertFails(anonDb.collection('users').doc('alice_123').get());
    await assertFails(anonDb.collection('users').doc('alice_123').set(makeProfile('alice_123')));

    // 2. Profile least-privilege create & no self-escalation to ENTERPRISE
    await assertFails(aliceDb.collection('users').doc('alice_123').set(makeProfile('alice_123', { plan: 'ENTERPRISE', monthlyBotQuota: 50000000 })));
    await assertSucceeds(aliceDb.collection('users').doc('alice_123').set(makeProfile('alice_123')));
    await assertFails(aliceDb.collection('users').doc('alice_123').update({ plan: 'ENTERPRISE', monthlyBotQuota: 50000000, updatedAt: pastTime() }));
    await assertSucceeds(aliceDb.collection('users').doc('alice_123').update({ preferredTheme: 'LIGHT', preferredLanguage: 'EN', updatedAt: pastTime() }));

    // 3. Cross-user isolation
    await assertFails(bobDb.collection('users').doc('alice_123').get());

    // 4. Autonomous Agent cannot forge RUNNING on create or invalid metrics
    const agentRef = aliceDb.collection('users').doc('alice_123').collection('agents').doc('agent_1');
    await assertFails(agentRef.set(makeAgent('alice_123', { lifecycleState: 'RUNNING' })));
    await assertFails(agentRef.set(makeAgent('alice_123', { tasksCompleted: 999 })));
    await assertSucceeds(agentRef.set(makeAgent('alice_123')));

    // Valid transition READY -> STARTING -> RUNNING; invalid jump TERMINATED -> RUNNING denied
    await assertSucceeds(agentRef.update({ lifecycleState: 'STARTING', updatedAt: pastTime() }));
    await assertSucceeds(agentRef.update({ lifecycleState: 'RUNNING', updatedAt: pastTime() }));
    await assertFails(agentRef.update({ lifecycleState: 'CREATED', updatedAt: pastTime() }));
    await assertFails(bobDb.collection('users').doc('alice_123').collection('agents').doc('agent_1').get());

    // 5. Fleet telemetry forgery blocked
    const fleetRef = aliceDb.collection('users').doc('alice_123').collection('botFleets').doc('fleet_1');
    await assertFails(fleetRef.set(makeFleet('alice_123', { successRate: 99.9 })));
    await assertSucceeds(fleetRef.set(makeFleet('alice_123')));
    await assertFails(fleetRef.update({ successRate: 99.9, tasksCompleted: 5000, updatedAt: pastTime() }));

    // 6. Audit logs are append-only (update/delete denied)
    const auditRef = aliceDb.collection('users').doc('alice_123').collection('auditLogs').doc('log_1');
    await assertSucceeds(auditRef.set({
      userId: 'alice_123',
      actorUid: 'alice_123',
      action: 'AGENT_CREATED',
      targetType: 'AGENT',
      targetId: 'agent_1',
      result: 'SUCCESS',
      correlationId: 'corr_12345',
      summary: 'Agent created in READY state',
      createdAt: pastTime()
    }));
    await assertFails(auditRef.update({ summary: 'Tampered' }));
    await assertFails(auditRef.delete());

    // 7. Bot-to-bot self-messaging blocked
    const msgRef = agentRef.collection('messages').doc('msg_1');
    await assertFails(msgRef.set({
      userId: 'alice_123',
      fromAgentId: 'agent_1',
      toAgentId: 'agent_1',
      messageType: 'REQUEST',
      correlationId: 'corr_msg_1',
      idempotencyKey: 'idem_msg_1',
      payload: 'Self loop should fail',
      status: 'SENT',
      createdAt: pastTime()
    }));
    await assertSucceeds(msgRef.set({
      userId: 'alice_123',
      fromAgentId: 'agent_2',
      toAgentId: 'agent_1',
      messageType: 'REQUEST',
      correlationId: 'corr_msg_2',
      idempotencyKey: 'idem_msg_2',
      payload: 'Summarize ticket #102',
      status: 'SENT',
      createdAt: pastTime()
    }));
  } finally {
    await testEnv.cleanup();
  }
});
