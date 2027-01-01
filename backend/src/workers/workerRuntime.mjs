/**
 * Independent worker runtime managing worker registration, identity, heartbeat,
 * health monitoring, lease renewal, execution timeout, graceful cancellation, and recovery.
 */
export class WorkerRuntimeManager {
  constructor({ store, queue, agentService, auditService, heartbeatTimeoutMs = 20_000, nowFn = () => Date.now() }) {
    this.store = store;
    this.queue = queue;
    this.agentService = agentService;
    this.auditService = auditService;
    this.heartbeatTimeoutMs = heartbeatTimeoutMs;
    this.nowFn = nowFn;
  }

  async registerWorker({ workerId, region = 'ME_CENTRAL', capabilities = ['AGENT_EXECUTION'], maxConcurrency = 4 }) {
    const now = this.nowFn();
    const worker = {
      workerId,
      region,
      capabilities: Array.isArray(capabilities) ? capabilities.slice(0, 12) : [],
      maxConcurrency: Math.min(32, Math.max(1, maxConcurrency)),
      health: 'HEALTHY',
      registeredAtMs: now,
      lastHeartbeatAtMs: now,
      activeTaskIds: []
    };
    await this.store.saveWorker(worker);
    return worker;
  }

  async recordHeartbeat({ workerId, activeTaskIds = [] }) {
    const worker = await this.store.getWorker(workerId);
    if (!worker) {
      const err = new Error('Worker not registered');
      err.statusCode = 404;
      throw err;
    }
    const updated = {
      ...worker,
      health: 'HEALTHY',
      lastHeartbeatAtMs: this.nowFn(),
      activeTaskIds: Array.isArray(activeTaskIds) ? activeTaskIds.slice(0, 32) : []
    };
    await this.store.saveWorker(updated);
    return updated;
  }

  async getHealthSummary() {
    const now = this.nowFn();
    const workers = await this.store.listWorkers();
    let activeWorkers = 0;
    let unhealthyWorkers = 0;
    for (const w of workers) {
      const stale = now - (w.lastHeartbeatAtMs || 0) > this.heartbeatTimeoutMs;
      if (stale) unhealthyWorkers++;
      else activeWorkers++;
    }
    return { activeWorkers, unhealthyWorkers, total: workers.length };
  }

  /**
   * Executes one claimed task using the provided executor function with hard timeout enforcement,
   * authoritative agent lifecycle updates (STARTING -> RUNNING -> IDLE / FAILED), and result persistence.
   */
  async executeOnce({ workerId, allowedTenantUid = null, executorFn }) {
    const worker = await this.store.getWorker(workerId);
    if (!worker) throw new Error('Worker must register before claiming tasks.');

    const claimed = await this.queue.claimNextTask({ workerId, allowedTenantUid });
    if (!claimed) return null;

    const agent = await this.store.getAgent(claimed.userId, claimed.agentId);
    if (!agent) {
      await this.queue.failTask({
        taskId: claimed.id,
        workerId,
        leaseToken: claimed.leaseToken,
        errorMessage: 'Agent no longer exists',
        retryable: false
      });
      return { taskId: claimed.id, outcome: 'AGENT_MISSING' };
    }

    await this.queue.markRunning({
      taskId: claimed.id,
      workerId,
      leaseToken: claimed.leaseToken
    });
    await this.agentService.confirmWorkerExecutionState(agent.userId, agent.id, 'RUNNING', {
      workerId,
      currentTaskId: claimed.id
    });

    const controller = new AbortController();
    const timeoutMs = Math.min(300_000, Math.max(500, claimed.timeoutMs || 30_000));
    const timer = setTimeout(() => controller.abort(new Error('TASK_EXECUTION_TIMEOUT')), timeoutMs);
    const startMs = this.nowFn();

    try {
      const res = await Promise.race([
        executorFn({ task: claimed, agent, signal: controller.signal }),
        new Promise((_, reject) => {
          controller.signal.addEventListener('abort', () => {
            reject(Object.assign(new Error('Task execution timed out'), { retryable: true }));
          }, { once: true });
        })
      ]);
      const latencyMs = Math.max(1, this.nowFn() - startMs);
      const { task: completed } = await this.queue.completeTask({
        taskId: claimed.id,
        workerId,
        leaseToken: claimed.leaseToken,
        planSummary: res?.planSummary || '',
        resultOutput: res?.resultOutput || '',
        measuredLatencyMs: latencyMs,
        estimatedTokens: res?.estimatedTokens || 0,
        modelUsed: res?.modelUsed || 'worker-runtime'
      });
      await this.agentService.confirmWorkerExecutionState(agent.userId, agent.id, 'IDLE', {
        workerId,
        currentTaskId: '',
        completedDelta: 1,
        tokensDelta: completed.estimatedTokens || 0,
        lastLatencyMs: completed.measuredLatencyMs
      });
      return { taskId: completed.id, outcome: 'SUCCEEDED', task: completed };
    } catch (err) {
      const updated = await this.queue.failTask({
        taskId: claimed.id,
        workerId,
        leaseToken: claimed.leaseToken,
        errorMessage: err?.message || 'Worker execution failed',
        retryable: err?.retryable !== false
      });
      await this.agentService.confirmWorkerExecutionState(agent.userId, agent.id, 'FAILED', {
        workerId,
        currentTaskId: '',
        failedDelta: 1
      });
      return { taskId: claimed.id, outcome: updated.status, task: updated };
    } finally {
      clearTimeout(timer);
    }
  }
}
