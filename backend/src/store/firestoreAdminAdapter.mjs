/**
 * Optional Firebase Admin SDK Firestore adapter.
 * Activated ONLY when BOTI_STORAGE_MODE=firestore and GOOGLE_APPLICATION_CREDENTIALS (or Cloud Run workload identity) is configured.
 * Contains zero hardcoded credentials.
 */
export async function createFirestoreAdminResources({ projectId, databaseId }) {
  const { initializeApp, getApps } = await import('firebase-admin/app');
  const { getFirestore } = await import('firebase-admin/firestore');
  const { getAuth } = await import('firebase-admin/auth');

  const app = getApps().length > 0 ? getApps()[0] : initializeApp(projectId ? { projectId } : undefined);
  const db = databaseId && databaseId !== '(default)' ? getFirestore(app, databaseId) : getFirestore(app);
  const auth = getAuth(app);

  const store = {
    async runExclusive(_key, fn) {
      // This method is intentionally not used for cross-instance correctness.
      // Critical queue mutations must use the transaction-backed methods below.
      return fn();
    },
    async claimTaskAtomic({ taskId, workerId, leaseToken, leaseExpiresAtMs, now, maxConcurrentTasks = 2 }) {
      const taskRef = db.collection('taskQueue').doc(taskId);
      return db.runTransaction(async (tx) => {
        const taskSnap = await tx.get(taskRef);
        if (!taskSnap.exists) return null;
        const task = { id: taskSnap.id, ...taskSnap.data() };
        if (task.status !== 'QUEUED' || (task.nextAttemptAtMs || 0) > now || (task.expiresAtMs && task.expiresAtMs <= now)) return null;
        const lockId = Buffer.from(`${task.userId}:${task.agentId}`).toString('base64url');
        const lockRef = db.collection('agentTaskLocks').doc(lockId);
        const lockSnap = await tx.get(lockRef);
        const lock = lockSnap.exists ? lockSnap.data() : {};
        const activeTaskIds = Array.isArray(lock.activeTaskIds) ? lock.activeTaskIds : [];
        if (activeTaskIds.length >= Math.min(10, Math.max(1, maxConcurrentTasks))) return null;
        const claimed = {
          ...task,
          status: 'CLAIMED',
          assignedWorkerId: workerId,
          leaseToken,
          leaseExpiresAtMs,
          updatedAtMs: now
        };
        tx.set(taskRef, claimed);
        tx.set(lockRef, {
          userId: task.userId,
          agentId: task.agentId,
          activeTaskIds: [...new Set([...activeTaskIds, taskId])],
          updatedAtMs: now
        }, { merge: true });
        const mirrorRef = db.collection('users').doc(task.userId).collection('agents').doc(task.agentId).collection('tasks').doc(taskId);
        tx.set(mirrorRef, claimed, { merge: true });
        return claimed;
      });
    },
    async releaseTaskSlotAtomic({ taskId, userId, agentId, now = Date.now() }) {
      const lockId = Buffer.from(`${userId}:${agentId}`).toString('base64url');
      const lockRef = db.collection('agentTaskLocks').doc(lockId);
      await db.runTransaction(async (tx) => {
        const snap = await tx.get(lockRef);
        if (!snap.exists) return;
        const activeTaskIds = Array.isArray(snap.data().activeTaskIds) ? snap.data().activeTaskIds : [];
        tx.set(lockRef, {
          ...snap.data(),
          activeTaskIds: activeTaskIds.filter((id) => id !== taskId),
          updatedAtMs: now
        });
      });
    },
    async saveAgent(agent) {
      await db.collection('users').doc(agent.userId).collection('agents').doc(agent.id).set(agent, { merge: true });
      return agent;
    },
    async getAgent(uid, agentId) {
      const snap = await db.collection('users').doc(uid).collection('agents').doc(agentId).get();
      return snap.exists ? { id: snap.id, ...snap.data() } : null;
    },
    async listAgents(uid) {
      const snap = await db.collection('users').doc(uid).collection('agents').get();
      return snap.docs.map((d) => ({ id: d.id, ...d.data() }));
    },
    async deleteAgent(uid, agentId) {
      const ref = db.collection('users').doc(uid).collection('agents').doc(agentId);
      for (const sub of ['memory', 'tasks', 'messages', 'commands']) {
        const docs = await ref.collection(sub).get();
        await Promise.all(docs.docs.map((d) => d.ref.delete()));
      }
      await ref.delete();
    },
    async saveTask(task) {
      await db.collection('taskQueue').doc(task.id).set(task, { merge: true });
      await db.collection('users').doc(task.userId).collection('agents').doc(task.agentId).collection('tasks').doc(task.id).set(task, { merge: true });
      return task;
    },
    async getTask(taskId) {
      const snap = await db.collection('taskQueue').doc(taskId).get();
      return snap.exists ? { id: snap.id, ...snap.data() } : null;
    },
    async listAllTasks() {
      const snap = await db.collection('taskQueue').limit(500).get();
      return snap.docs.map((d) => ({ id: d.id, ...d.data() }));
    },
    async listTasksForAgent(uid, agentId) {
      const snap = await db.collection('users').doc(uid).collection('agents').doc(agentId).collection('tasks').limit(100).get();
      return snap.docs.map((d) => ({ id: d.id, ...d.data() }));
    },
    async saveDlq(entry) {
      await db.collection('deadLetterQueue').doc(entry.taskId).set(entry, { merge: true });
      return entry;
    },
    async listDlq() {
      const snap = await db.collection('deadLetterQueue').limit(200).get();
      return snap.docs.map((d) => ({ id: d.id, ...d.data() }));
    },
    async saveWorker(worker) {
      await db.collection('workers').doc(worker.workerId).set(worker, { merge: true });
      return worker;
    },
    async getWorker(workerId) {
      const snap = await db.collection('workers').doc(workerId).get();
      return snap.exists ? { id: snap.id, ...snap.data() } : null;
    },
    async listWorkers() {
      const snap = await db.collection('workers').get();
      return snap.docs.map((d) => ({ id: d.id, ...d.data() }));
    },
    async saveMemory(entry) {
      await db.collection('users').doc(entry.userId).collection('agents').doc(entry.agentId).collection('memory').doc(entry.id).set(entry, { merge: true });
      return entry;
    },
    async listMemory(uid, agentId) {
      const snap = await db.collection('users').doc(uid).collection('agents').doc(agentId).collection('memory').get();
      return snap.docs.map((d) => ({ id: d.id, ...d.data() }));
    },
    async appendAuditLog(uid, entry) {
      await db.collection('users').doc(uid).collection('auditLogs').doc(entry.id).set(entry);
    },
    async listAuditLogs(uid, limit = 50) {
      const snap = await db.collection('users').doc(uid).collection('auditLogs').orderBy('createdAtMs', 'desc').limit(limit).get();
      return snap.docs.map((d) => ({ id: d.id, ...d.data() }));
    },
    async saveCommand(cmd) {
      await db.collection('users').doc(cmd.userId).collection('agents').doc(cmd.agentId).collection('commands').doc(cmd.id).set(cmd, { merge: true });
      return cmd;
    },
    async getQuota(uid) {
      const snap = await db.collection('quotas').doc(uid).get();
      return snap.exists ? snap.data() : null;
    },
    async saveQuota(uid, quota) {
      await db.collection('quotas').doc(uid).set(quota, { merge: true });
      return quota;
    },
    db
  };

  return { store, auth, db };
}
