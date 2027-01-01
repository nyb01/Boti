import crypto from 'node:crypto';

const FORBIDDEN_CONTEXT_KEYS = new Set([
  'token', 'secret', 'password', 'privatekey', 'authorization', 'plaintext', 'content', 'apikey'
]);

function sanitizeContext(ctx = {}) {
  const safe = {};
  for (const [k, v] of Object.entries(ctx)) {
    if (FORBIDDEN_CONTEXT_KEYS.has(k.toLowerCase())) {
      safe[k] = '[REDACTED]';
    } else if (typeof v === 'string') {
      safe[k] = v.slice(0, 200);
    } else if (typeof v === 'number' || typeof v === 'boolean' || v === null) {
      safe[k] = v;
    }
  }
  return safe;
}

/**
 * Trusted backend-only audit event writer.
 * Clients cannot fabricate, modify, or delete audit events.
 */
export class AuditService {
  constructor(store, logger = null, nowFn = () => Date.now()) {
    this.store = store;
    this.logger = logger;
    this.nowFn = nowFn;
  }

  async record({
    actorUid,
    tenantUid,
    eventType,
    targetType,
    targetId,
    outcome,
    correlationId,
    context = {}
  }) {
    const entry = {
      id: `aud_${crypto.randomBytes(8).toString('hex')}`,
      userId: tenantUid,
      actorUid: actorUid || 'system',
      action: String(eventType || 'UNKNOWN').slice(0, 64),
      targetType: String(targetType || 'SECURITY').slice(0, 32),
      targetId: String(targetId || 'platform').slice(0, 128),
      result: ['SUCCESS', 'DENIED', 'FAILED'].includes(outcome) ? outcome : 'SUCCESS',
      correlationId: String(correlationId || `corr_${crypto.randomBytes(6).toString('hex')}`).slice(0, 64),
      summary: `${eventType} (${outcome}) by ${actorUid || 'system'}`,
      context: sanitizeContext(context),
      source: 'TRUSTED_BACKEND',
      createdAtMs: this.nowFn()
    };
    await this.store.appendAuditLog(tenantUid, entry);
    this.logger?.info('audit_event', entry);
    return entry;
  }

  async listForTenant(tenantUid, limit = 50) {
    return this.store.listAuditLogs(tenantUid, Math.min(200, Math.max(1, limit)));
  }
}
