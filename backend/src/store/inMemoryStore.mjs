/**
 * Transactional in-memory store for deterministic local development, CI unit/integration,
 * and high-concurrency worker race testing without external cloud dependencies.
 */
export class InMemoryStore {
  constructor() {
    this.agents = new Map();       // key: `${uid}:${agentId}`
    this.tasks = new Map();        // key: taskId
    this.dlq = new Map();          // key: taskId
    this.workers = new Map();      // key: workerId
    this.memories = new Map();     // key: `${uid}:${agentId}:${entryId}`
    this.auditLogs = new Map();    // key: uid -> []
    this.commands = new Map();     // key: commandId
    this.quotas = new Map();       // key: uid
    this.locks = new Map();        // key: lockName -> Promise chain
  }

  /**
   * Serializes async operations on the same key to guarantee atomic check-then-act semantics.
   */
  async runExclusive(key, fn) {
    const prev = this.locks.get(key) || Promise.resolve();
    let release;
    const next = new Promise((resolve) => { release = resolve; });
    this.locks.set(key, prev.then(() => next));
    await prev;
    try {
      return await fn();
    } finally {
      release();
      if (this.locks.get(key) === next) this.locks.delete(key);
    }
  }

  async saveAgent(agent) {
    this.agents.set(`${agent.userId}:${agent.id}`, structuredClone(agent));
    return structuredClone(agent);
  }

  async getAgent(uid, agentId) {
    const found = this.agents.get(`${uid}:${agentId}`);
    return found ? structuredClone(found) : null;
  }

  async listAgents(uid) {
    const out = [];
    for (const agent of this.agents.values()) {
      if (agent.userId === uid) out.push(structuredClone(agent));
    }
    return out.sort((a, b) => (b.updatedAtMs || 0) - (a.updatedAtMs || 0));
  }

  async deleteAgent(uid, agentId) {
    this.agents.delete(`${uid}:${agentId}`);
    for (const k of this.memories.keys()) {
      if (k.startsWith(`${uid}:${agentId}:`)) this.memories.delete(k);
    }
  }

  async claimTaskAtomic({ taskId, workerId, leaseToken, leaseExpiresAtMs, now, maxConcurrentTasks = 2 }) {
    const snapshot = this.tasks.get(taskId);
    if (!snapshot) return null;
    const lockKey = `agent:${snapshot.userId}:${snapshot.agentId}`;
    return this.runExclusive(lockKey, async () => {
      const task = this.tasks.get(taskId);
      if (!task || task.status !== 'QUEUED' ||
          (task.nextAttemptAtMs || 0) > now ||
          (task.expiresAtMs && task.expiresAtMs <= now)) return null;
      const active = [...this.tasks.values()].filter((item) =>
        item.userId === task.userId && item.agentId === task.agentId &&
        (item.status === 'CLAIMED' || item.status === 'RUNNING'));
      if (active.length >= Math.min(10, Math.max(1, maxConcurrentTasks))) return null;
      const claimed = {
        ...task, status: 'CLAIMED', assignedWorkerId: workerId,
        leaseToken, leaseExpiresAtMs, updatedAtMs: now
      };
      this.tasks.set(taskId, structuredClone(claimed));
      return structuredClone(claimed);
    });
  }

  async saveTask(task) {
    this.tasks.set(task.id, structuredClone(task));
    return structuredClone(task);
  }

  async getTask(taskId) {
    const t = this.tasks.get(taskId);
    return t ? structuredClone(t) : null;
  }

  async listAllTasks() {
    return [...this.tasks.values()].map((t) => structuredClone(t));
  }

  async listTasksForAgent(uid, agentId) {
    return [...this.tasks.values()]
      .filter((t) => t.userId === uid && t.agentId === agentId)
      .sort((a, b) => (b.createdAtMs || 0) - (a.createdAtMs || 0))
      .map((t) => structuredClone(t));
  }

  async saveDlq(entry) {
    this.dlq.set(entry.taskId, structuredClone(entry));
    return structuredClone(entry);
  }

  async listDlq() {
    return [...this.dlq.values()].map((d) => structuredClone(d));
  }

  async saveWorker(worker) {
    this.workers.set(worker.workerId, structuredClone(worker));
    return structuredClone(worker);
  }

  async getWorker(workerId) {
    const w = this.workers.get(workerId);
    return w ? structuredClone(w) : null;
  }

  async listWorkers() {
    return [...this.workers.values()].map((w) => structuredClone(w));
  }

  async saveMemory(entry) {
    this.memories.set(`${entry.userId}:${entry.agentId}:${entry.id}`, structuredClone(entry));
    return structuredClone(entry);
  }

  async listMemory(uid, agentId) {
    const out = [];
    const prefix = `${uid}:${agentId}:`;
    for (const [k, v] of this.memories.entries()) {
      if (k.startsWith(prefix)) out.push(structuredClone(v));
    }
    return out;
  }

  async appendAuditLog(uid, entry) {
    const list = this.auditLogs.get(uid) || [];
    list.unshift(structuredClone(entry));
    this.auditLogs.set(uid, list.slice(0, 500));
  }

  async listAuditLogs(uid, limit = 50) {
    return (this.auditLogs.get(uid) || []).slice(0, limit).map((e) => structuredClone(e));
  }

  async saveCommand(cmd) {
    this.commands.set(cmd.id, structuredClone(cmd));
    return structuredClone(cmd);
  }

  async getQuota(uid) {
    const q = this.quotas.get(uid);
    return q ? structuredClone(q) : null;
  }

  async saveQuota(uid, quota) {
    this.quotas.set(uid, structuredClone(quota));
    return structuredClone(quota);
  }
}
