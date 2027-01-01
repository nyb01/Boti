import crypto from 'node:crypto';
import { AGENT_STATES, assertValidAgentTransition } from './lifecycle.mjs';

/**
 * Authoritative backend agent service.
 * Separates user-requested commands (requestedState) from worker-confirmed lifecycleState.
 */
export class AgentService {
  constructor({ store, quotaManager, auditService, queue = null, nowFn = () => Date.now() }) {
    this.store = store;
    this.quotaManager = quotaManager;
    this.auditService = auditService;
    this.queue = queue;
    this.nowFn = nowFn;
  }

  async createAgent(userId, input) {
    await this.quotaManager.checkAndReserveAgentSlot(userId);
    const now = this.nowFn();
    const agent = {
      id: input.id || `ag_${crypto.randomBytes(8).toString('hex')}`,
      userId,
      name: input.name,
      description: input.description || '',
      category: input.category,
      language: input.language || 'BILINGUAL',
      primaryModel: input.primaryModel || 'gemini-4-hydrogen',
      fallbackModel: input.fallbackModel || 'gemini-3.5-flash-lite',
      thinkingLevel: input.thinkingLevel || 'LOW',
      systemPrompt: input.systemPrompt,
      behavioralRules: input.behavioralRules || '',
      maxConcurrentTasks: input.maxConcurrentTasks ?? 2,
      maxExecutionSeconds: input.maxExecutionSeconds ?? 30,
      maxRetries: input.maxRetries ?? 2,
      tokenBudgetMonthly: input.tokenBudgetMonthly ?? 50_000,
      allowBotToBotComms: Boolean(input.allowBotToBotComms),
      lifecycleState: AGENT_STATES.READY,
      requestedState: 'NONE',
      assignedWorkerId: '',
      workerHealth: 'UNKNOWN',
      lastHeartbeatAtMs: null,
      currentTaskId: '',
      runtimeSource: 'BACKEND_WORKER_REQUIRED',
      runtimeVersion: '3.0.0',
      tasksCompleted: 0,
      failedTasks: 0,
      tokensUsed: 0,
      lastLatencyMs: 0,
      createdAtMs: now,
      updatedAtMs: now
    };

    await this.store.saveAgent(agent);
    await this.auditService?.record({
      actorUid: userId,
      tenantUid: userId,
      eventType: 'AGENT_CREATED',
      targetType: 'AGENT',
      targetId: agent.id,
      outcome: 'SUCCESS',
      context: { category: agent.category }
    });
    return agent;
  }

  async listAgents(userId) {
    return this.store.listAgents(userId);
  }

  async getAgent(userId, agentId) {
    return this.store.getAgent(userId, agentId);
  }

  /**
   * Handles user-submitted lifecycle commands (NOT direct state writes).
   * Transitions to RUNNING/STARTING/IDLE can ONLY happen when a trusted worker confirms execution.
   */
  async submitCommand(userId, agentId, { action, targetTaskId = null, idempotencyKey, correlationId }) {
    const agent = await this.store.getAgent(userId, agentId);
    if (!agent) {
      const err = new Error('Agent not found');
      err.statusCode = 404;
      throw err;
    }

    const now = this.nowFn();
    const cmdId = `cmd_${crypto.randomBytes(6).toString('hex')}`;
    let updatedAgent = { ...agent, requestedState: action, updatedAtMs: now };

    if (action === 'CANCEL_TASK' && targetTaskId && this.queue) {
      await this.queue.cancelTask({ tenantUid: userId, actorUid: userId, taskId: targetTaskId });
    } else if (action === 'PAUSE') {
      assertValidAgentTransition(agent.lifecycleState, AGENT_STATES.PAUSED, { isTrustedWorker: false });
      updatedAgent.lifecycleState = AGENT_STATES.PAUSED;
    } else if (action === 'STOP') {
      const target = agent.lifecycleState === AGENT_STATES.RUNNING ? AGENT_STATES.STOPPING : AGENT_STATES.STOPPED;
      assertValidAgentTransition(agent.lifecycleState, target, { isTrustedWorker: false });
      updatedAgent.lifecycleState = target;
    } else if (action === 'DELETE') {
      assertValidAgentTransition(agent.lifecycleState, AGENT_STATES.TERMINATED, { isTrustedWorker: false });
      await this.store.deleteAgent(userId, agentId);
      await this.quotaManager.releaseAgentSlot(userId);
      updatedAgent.lifecycleState = AGENT_STATES.TERMINATED;
    } else if (action === 'START' || action === 'RESUME') {
      // Request recorded only; authoritative RUNNING requires a trusted worker confirmation!
      updatedAgent.requestedState = action;
    }

    if (action !== 'DELETE') {
      await this.store.saveAgent(updatedAgent);
    }

    const commandRecord = {
      id: cmdId,
      userId,
      agentId,
      action,
      targetTaskId,
      status: action === 'START' || action === 'RESUME' ? 'PENDING_WORKER' : 'APPLIED',
      correlationId: correlationId || `corr_${crypto.randomBytes(6).toString('hex')}`,
      idempotencyKey: idempotencyKey || `idem_${crypto.randomBytes(6).toString('hex')}`,
      createdAtMs: now
    };
    await this.store.saveCommand(commandRecord);

    await this.auditService?.record({
      actorUid: userId,
      tenantUid: userId,
      eventType: `COMMAND_${action}`,
      targetType: 'AGENT',
      targetId: agentId,
      outcome: 'SUCCESS',
      correlationId: commandRecord.correlationId
    });

    return { command: commandRecord, agent: updatedAgent };
  }

  /**
   * Called exclusively by trusted worker runtime after lease verification.
   */
  async confirmWorkerExecutionState(
    userId,
    agentId,
    targetState,
    { workerId, currentTaskId = '', completedDelta = 0, failedDelta = 0, tokensDelta = 0, lastLatencyMs = null }
  ) {
    const agent = await this.store.getAgent(userId, agentId);
    if (!agent) return null;

    if (agent.lifecycleState === AGENT_STATES.READY && targetState === AGENT_STATES.RUNNING) {
      assertValidAgentTransition(AGENT_STATES.READY, AGENT_STATES.STARTING, { isTrustedWorker: true });
      assertValidAgentTransition(AGENT_STATES.STARTING, AGENT_STATES.RUNNING, { isTrustedWorker: true });
    } else {
      assertValidAgentTransition(agent.lifecycleState, targetState, { isTrustedWorker: true });
    }

    const now = this.nowFn();
    const updated = {
      ...agent,
      lifecycleState: targetState,
      assignedWorkerId: workerId || agent.assignedWorkerId,
      workerHealth: 'HEALTHY',
      lastHeartbeatAtMs: now,
      currentTaskId,
      tasksCompleted: (agent.tasksCompleted || 0) + completedDelta,
      failedTasks: (agent.failedTasks || 0) + failedDelta,
      tokensUsed: (agent.tokensUsed || 0) + tokensDelta,
      lastLatencyMs: lastLatencyMs !== null ? lastLatencyMs : (agent.lastLatencyMs || 0),
      updatedAtMs: now
    };
    await this.store.saveAgent(updated);
    return updated;
  }
}
