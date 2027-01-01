import crypto from 'node:crypto';
import { assertValidTaskTransition, TASK_STATES } from '../agents/lifecycle.mjs';

/**
 * Durable lease-based task queue enforcing:
 * - Atomic task claiming (no two workers can claim the same task concurrently)
 * - Lease expiration and crash recovery
 * - Exponential backoff retry policy + dead-letter queue
 * - Idempotency key deduplication on enqueue and result completion
 * - Per-agent concurrency limits and per-tenant token quota accounting
 * - Priority ordering and task TTL expiration
 */
export class DurableTaskQueue {
  constructor({
    store,
    quotaManager,
    auditService,
    telemetry,
    idempotencyStore,
    defaultLeaseMs = 30_000,
    baseBackoffMs = 500,
    maxBackoffMs = 60_000,
    nowFn = () => Date.now()
  }) {
    this.store = store;
    this.quotaManager = quotaManager;
    this.auditService = auditService;
    this.telemetry = telemetry;
    this.idempotencyStore = idempotencyStore;
    this.defaultLeaseMs = defaultLeaseMs;
    this.baseBackoffMs = baseBackoffMs;
    this.maxBackoffMs = maxBackoffMs;
    this.nowFn = nowFn;
  }

  async enqueueTask({
    userId,
    agent,
    title,
    promptInput,
    priority = 5,
    maxRetries = 2,
    timeoutMs = 30_000,
    ttlMs = 3_600_000,
    idempotencyKey,
    correlationId
  }) {
    const idemScope = `enqueue:${userId}:${agent.id}:${idempotencyKey}`;
    const existing = this.idempotencyStore.get(idemScope);
    if (existing) return { task: existing, deduplicated: true };

    await this.quotaManager.checkTokenBudget(userId, 1);

    const now = this.nowFn();
    const task = {
      id: `task_${crypto.randomBytes(8).toString('hex')}`,
      userId,
      agentId: agent.id,
      title: String(title || 'Task').slice(0, 120),
      promptInput: String(promptInput || '').slice(0, 4000),
      status: TASK_STATES.QUEUED,
      priority: Math.min(10, Math.max(1, priority)),
      retryCount: 0,
      maxRetries: Math.min(5, Math.max(0, maxRetries)),
      timeoutMs: Math.min(300_000, Math.max(1000, timeoutMs)),
      expiresAtMs: now + Math.max(5_000, ttlMs),
      nextAttemptAtMs: now,
      assignedWorkerId: '',
      leaseToken: '',
      leaseExpiresAtMs: null,
      planSummary: '',
      resultOutput: '',
      errorMessage: '',
      measuredLatencyMs: 0,
      estimatedTokens: 0,
      modelUsed: '',
      measurementSource: 'PENDING_WORKER',
      correlationId: correlationId || `corr_${crypto.randomBytes(6).toString('hex')}`,
      idempotencyKey,
      createdAtMs: now,
      updatedAtMs: now
    };

    await this.store.saveTask(task);
    this.idempotencyStore.set(idemScope, task);
    this.telemetry?.inc('tasksEnqueued', 1);
    await this.auditService?.record({
      actorUid: userId,
      tenantUid: userId,
      eventType: 'TASK_ENQUEUED',
      targetType: 'TASK',
      targetId: task.id,
      outcome: 'SUCCESS',
      correlationId: task.correlationId,
      context: { agentId: agent.id, priority: task.priority }
    });
    return { task, deduplicated: false };
  }

  /**
   * Atomically claims the highest-priority eligible task while respecting:
   * - tenant scope (if restrictedWorkerTenant is provided)
   * - per-agent maxConcurrentTasks
   * - retry backoff schedule (nextAttemptAtMs)
   * - task expiration (expiresAtMs)
   */
  async claimNextTask({ workerId, allowedTenantUid = null, leaseMs = this.defaultLeaseMs }) {
    return this.store.runExclusive('queue:claim', async () => {
      const now = this.nowFn();
      await this.#reapExpiredAndRetryWaitLocked(now);

      const all = await this.store.listAllTasks();
      const activeByAgent = new Map();
      for (const t of all) {
        if (t.status === TASK_STATES.CLAIMED || t.status === TASK_STATES.RUNNING) {
          activeByAgent.set(`${t.userId}:${t.agentId}`, (activeByAgent.get(`${t.userId}:${t.agentId}`) || 0) + 1);
        }
      }

      const candidates = all
        .filter((t) => {
          if (t.status !== TASK_STATES.QUEUED) return false;
          if (allowedTenantUid && t.userId !== allowedTenantUid) return false;
          if ((t.nextAttemptAtMs || 0) > now) return false;
          if (t.expiresAtMs && t.expiresAtMs <= now) return false;
          return true;
        })
        .sort((a, b) => (b.priority - a.priority) || (a.createdAtMs - b.createdAtMs));

      for (const candidate of candidates) {
        const agent = await this.store.getAgent(candidate.userId, candidate.agentId);
        const maxConc = Math.min(10, Math.max(1, agent?.maxConcurrentTasks ?? 2));
        const runningCount = activeByAgent.get(`${candidate.userId}:${candidate.agentId}`) || 0;
        if (runningCount >= maxConc) continue;

        assertValidTaskTransition(candidate.status, TASK_STATES.CLAIMED);
        const leaseToken = `lease_${crypto.randomBytes(12).toString('hex')}`;
        const claimInput = {
          taskId: candidate.id,
          workerId,
          leaseToken,
          leaseExpiresAtMs: now + leaseMs,
          now,
          maxConcurrentTasks: maxConc
        };
        // Firestore adapter performs the read/check/write in one transaction.
        // In-memory adapter serializes the same operation for deterministic tests.
        const claimed = typeof this.store.claimTaskAtomic === 'function'
          ? await this.store.claimTaskAtomic(claimInput)
          : await this.store.runExclusive(`agent:${candidate.userId}:${candidate.agentId}`, async () => {
              const latest = await this.store.getTask(candidate.id);
              if (!latest || latest.status !== TASK_STATES.QUEUED ||
                  (latest.nextAttemptAtMs || 0) > now ||
                  (latest.expiresAtMs && latest.expiresAtMs <= now)) return null;
              const active = (await this.store.listAllTasks()).filter((t) =>
                t.userId === latest.userId && t.agentId === latest.agentId &&
                (t.status === TASK_STATES.CLAIMED || t.status === TASK_STATES.RUNNING));
              if (active.length >= maxConc) return null;
              const next = { ...latest, status: TASK_STATES.CLAIMED,
                assignedWorkerId: workerId, leaseToken,
                leaseExpiresAtMs: now + leaseMs, updatedAtMs: now };
              await this.store.saveTask(next);
              return next;
            });
        if (!claimed) continue;
        this.telemetry?.inc('tasksClaimed', 1);
        return claimed;
      }

      return null;
    });
  }

  async markRunning({ taskId, workerId, leaseToken }) {
    return this.store.runExclusive('queue:claim', async () => {
      const task = await this.#verifyLeaseLocked(taskId, workerId, leaseToken);
      assertValidTaskTransition(task.status, TASK_STATES.RUNNING);
      const updated = {
        ...task,
        status: TASK_STATES.RUNNING,
        startedAtMs: this.nowFn(),
        updatedAtMs: this.nowFn()
      };
      await this.store.saveTask(updated);
      return updated;
    });
  }

  async renewLease({ taskId, workerId, leaseToken, leaseMs = this.defaultLeaseMs }) {
    return this.store.runExclusive('queue:claim', async () => {
      const task = await this.#verifyLeaseLocked(taskId, workerId, leaseToken);
      const now = this.nowFn();
      const updated = { ...task, leaseExpiresAtMs: now + leaseMs, updatedAtMs: now };
      await this.store.saveTask(updated);
      return updated;
    });
  }

  async completeTask({
    taskId,
    workerId,
    leaseToken,
    planSummary = '',
    resultOutput,
    measuredLatencyMs,
    estimatedTokens = 0,
    modelUsed = 'worker-runtime'
  }) {
    const idemScope = `complete:${taskId}:${leaseToken}`;
    const cached = this.idempotencyStore.get(idemScope);
    if (cached) return { task: cached, deduplicated: true };

    if (typeof resultOutput !== 'string' || resultOutput.trim().length === 0) {
      throw new Error('Task resultOutput must be a non-empty string.');
    }

    return this.store.runExclusive('queue:claim', async () => {
      const task = await this.#verifyLeaseLocked(taskId, workerId, leaseToken);
      if (task.status === TASK_STATES.SUCCEEDED) {
        return { task, deduplicated: true };
      }
      assertValidTaskTransition(task.status, TASK_STATES.SUCCEEDED);

      const safeTokens = Math.max(0, Math.min(200_000, Math.trunc(estimatedTokens)));
      const safeLatency = Math.max(1, Math.min(300_000, Math.trunc(measuredLatencyMs || 1)));
      if (safeTokens > 0) {
        await this.quotaManager.consumeTokens(task.userId, safeTokens);
      }

      const now = this.nowFn();
      const completed = {
        ...task,
        status: TASK_STATES.SUCCEEDED,
        planSummary: String(planSummary).slice(0, 2000),
        resultOutput: resultOutput.trim().slice(0, 8000),
        measuredLatencyMs: safeLatency,
        estimatedTokens: safeTokens,
        modelUsed: String(modelUsed).slice(0, 64),
        measurementSource: 'MEASURED_BACKEND_WORKER',
        leaseExpiresAtMs: null,
        leaseToken: '',
        completedAtMs: now,
        updatedAtMs: now
      };
      await this.store.saveTask(completed);
      await this.store.releaseTaskSlotAtomic?.({ taskId: task.id, userId: task.userId, agentId: task.agentId, now });
      this.idempotencyStore.set(idemScope, completed);
      this.telemetry?.inc('tasksSucceeded', 1);
      this.telemetry?.inc('tokensConsumed', safeTokens);
      this.telemetry?.recordLatency(safeLatency);

      await this.auditService?.record({
        actorUid: `worker:${workerId}`,
        tenantUid: task.userId,
        eventType: 'TASK_SUCCEEDED',
        targetType: 'TASK',
        targetId: task.id,
        outcome: 'SUCCESS',
        correlationId: task.correlationId,
        context: { agentId: task.agentId, latencyMs: safeLatency, estimatedTokens: safeTokens }
      });
      return { task: completed, deduplicated: false };
    });
  }

  async failTask({ taskId, workerId, leaseToken, errorMessage, retryable = true }) {
    return this.store.runExclusive('queue:claim', async () => {
      const task = await this.#verifyLeaseLocked(taskId, workerId, leaseToken);
      const now = this.nowFn();
      const nextRetry = (task.retryCount || 0) + 1;

      if (retryable && nextRetry <= (task.maxRetries ?? 2)) {
        assertValidTaskTransition(task.status, TASK_STATES.RETRY_WAIT);
        const backoff = Math.min(this.maxBackoffMs, this.baseBackoffMs * Math.pow(2, nextRetry - 1));
        const retried = {
          ...task,
          status: TASK_STATES.RETRY_WAIT,
          retryCount: nextRetry,
          errorMessage: String(errorMessage || 'Transient worker error').slice(0, 1000),
          nextAttemptAtMs: now + backoff,
          assignedWorkerId: '',
          leaseToken: '',
          leaseExpiresAtMs: null,
          updatedAtMs: now
        };
        await this.store.saveTask(retried);
        await this.store.releaseTaskSlotAtomic?.({ taskId: task.id, userId: task.userId, agentId: task.agentId, now });
        this.telemetry?.inc('tasksRetried', 1);
        await this.auditService?.record({
          actorUid: `worker:${workerId}`,
          tenantUid: task.userId,
          eventType: 'TASK_RETRY_SCHEDULED',
          targetType: 'TASK',
          targetId: task.id,
          outcome: 'FAILED',
          correlationId: task.correlationId,
          context: { retryCount: nextRetry, backoffMs: backoff }
        });
        return retried;
      }

      // Non-retryable or retries exhausted -> FAILED then DEAD_LETTER
      assertValidTaskTransition(task.status, TASK_STATES.FAILED);
      const failed = {
        ...task,
        status: TASK_STATES.FAILED,
        retryCount: nextRetry,
        errorMessage: String(errorMessage || 'Retries exhausted').slice(0, 1000),
        assignedWorkerId: '',
        leaseToken: '',
        leaseExpiresAtMs: null,
        updatedAtMs: now
      };
      await this.store.saveTask(failed);
      await this.store.releaseTaskSlotAtomic?.({ taskId: task.id, userId: task.userId, agentId: task.agentId, now });
      await this.#moveToDlqLocked(failed, retryable ? 'MAX_RETRIES_EXCEEDED' : 'NON_RETRYABLE_ERROR', now);
      this.telemetry?.inc('tasksFailed', 1);
      await this.auditService?.record({
        actorUid: `worker:${workerId}`,
        tenantUid: task.userId,
        eventType: 'TASK_DEAD_LETTERED',
        targetType: 'TASK',
        targetId: task.id,
        outcome: 'FAILED',
        correlationId: task.correlationId,
        context: { retries: nextRetry }
      });
      return await this.store.getTask(task.id);
    });
  }

  async cancelTask({ tenantUid, actorUid, taskId, reason = 'Cancelled by owner' }) {
    return this.store.runExclusive('queue:claim', async () => {
      const task = await this.store.getTask(taskId);
      if (!task || task.userId !== tenantUid) {
        const err = new Error('Task not found for tenant');
        err.statusCode = 404;
        throw err;
      }
      if ([TASK_STATES.SUCCEEDED, TASK_STATES.FAILED, TASK_STATES.CANCELLED, TASK_STATES.DEAD_LETTER].includes(task.status)) {
        return task;
      }
      assertValidTaskTransition(task.status, TASK_STATES.CANCELLED);
      const cancelled = {
        ...task,
        status: TASK_STATES.CANCELLED,
        errorMessage: String(reason).slice(0, 240),
        leaseToken: '',
        leaseExpiresAtMs: null,
        updatedAtMs: this.nowFn()
      };
      await this.store.saveTask(cancelled);
      if (task.assignedWorkerId) await this.store.releaseTaskSlotAtomic?.({ taskId: task.id, userId: task.userId, agentId: task.agentId, now: this.nowFn() });
      this.telemetry?.inc('tasksCancelled', 1);
      await this.auditService?.record({
        actorUid,
        tenantUid,
        eventType: 'TASK_CANCELLED',
        targetType: 'TASK',
        targetId: task.id,
        outcome: 'SUCCESS',
        correlationId: task.correlationId
      });
      return cancelled;
    });
  }

  async reapExpiredLeases() {
    return this.store.runExclusive('queue:claim', async () => this.#reapExpiredAndRetryWaitLocked(this.nowFn()));
  }

  async #reapExpiredAndRetryWaitLocked(now) {
    let recovered = 0;
    let deadLettered = 0;
    const all = await this.store.listAllTasks();
    for (const task of all) {
      if (task.status === TASK_STATES.RETRY_WAIT && (task.nextAttemptAtMs || 0) <= now) {
        await this.store.saveTask({ ...task, status: TASK_STATES.QUEUED, updatedAtMs: now });
        recovered++;
        continue;
      }
      if (task.status === TASK_STATES.QUEUED && task.expiresAtMs && task.expiresAtMs <= now) {
        await this.#moveToDlqLocked(task, 'TASK_EXPIRED', now);
        deadLettered++;
        continue;
      }
      if (
        (task.status === TASK_STATES.CLAIMED || task.status === TASK_STATES.RUNNING) &&
        task.leaseExpiresAtMs && task.leaseExpiresAtMs <= now
      ) {
        const nextRetry = (task.retryCount || 0) + 1;
        if (nextRetry <= (task.maxRetries ?? 2)) {
          const backoff = Math.min(this.maxBackoffMs, this.baseBackoffMs * Math.pow(2, nextRetry - 1));
          await this.store.saveTask({
            ...task,
            status: TASK_STATES.QUEUED,
            retryCount: nextRetry,
            errorMessage: 'Lease expired (worker unresponsive); requeued',
            nextAttemptAtMs: now + backoff,
            assignedWorkerId: '',
            leaseToken: '',
            leaseExpiresAtMs: null,
            updatedAtMs: now
          });
          await this.store.releaseTaskSlotAtomic?.({ taskId: task.id, userId: task.userId, agentId: task.agentId, now });
          this.telemetry?.inc('tasksRetried', 1);
          recovered++;
        } else {
          await this.#moveToDlqLocked(task, 'LEASE_EXPIRED_MAX_RETRIES', now);
          await this.store.releaseTaskSlotAtomic?.({ taskId: task.id, userId: task.userId, agentId: task.agentId, now });
          deadLettered++;
        }
      }
    }
    return { recovered, deadLettered };
  }

  async #moveToDlqLocked(task, reason, now) {
    const dlqTask = {
      ...task,
      status: TASK_STATES.DEAD_LETTER,
      errorMessage: reason,
      assignedWorkerId: '',
      leaseToken: '',
      leaseExpiresAtMs: null,
      updatedAtMs: now
    };
    await this.store.saveTask(dlqTask);
    await this.store.saveDlq({
      taskId: task.id,
      userId: task.userId,
      agentId: task.agentId,
      reason,
      retryCount: task.retryCount || 0,
      correlationId: task.correlationId,
      deadLetteredAtMs: now
    });
    this.telemetry?.inc('tasksDeadLettered', 1);
  }

  async #verifyLeaseLocked(taskId, workerId, leaseToken) {
    const task = await this.store.getTask(taskId);
    if (!task) {
      const err = new Error('Task not found');
      err.statusCode = 404;
      throw err;
    }
    if (task.assignedWorkerId !== workerId || !leaseToken || task.leaseToken !== leaseToken) {
      const err = new Error('Invalid or stale worker lease');
      err.statusCode = 409;
      throw err;
    }
    if (task.status === TASK_STATES.CANCELLED) {
      const err = new Error('Task was cancelled');
      err.statusCode = 409;
      throw err;
    }
    if (task.leaseExpiresAtMs && task.leaseExpiresAtMs <= this.nowFn()) {
      const err = new Error('Worker lease has expired');
      err.statusCode = 409;
      throw err;
    }
    return task;
  }

  async getQueueStats() {
    const all = await this.store.listAllTasks();
    const dlq = await this.store.listDlq();
    return {
      depth: all.filter((t) => t.status === TASK_STATES.QUEUED || t.status === TASK_STATES.RETRY_WAIT).length,
      claimed: all.filter((t) => t.status === TASK_STATES.CLAIMED).length,
      running: all.filter((t) => t.status === TASK_STATES.RUNNING).length,
      succeeded: all.filter((t) => t.status === TASK_STATES.SUCCEEDED).length,
      failed: all.filter((t) => t.status === TASK_STATES.FAILED).length,
      deadLetterDepth: dlq.length
    };
  }
}
