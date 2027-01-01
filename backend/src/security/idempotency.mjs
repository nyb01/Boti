/**
 * Idempotency guard preventing duplicate side effects across retries and duplicate deliveries.
 */
export class IdempotencyStore {
  constructor({ ttlMs = 24 * 60 * 60 * 1000, nowFn = () => Date.now() } = {}) {
    this.ttlMs = ttlMs;
    this.nowFn = nowFn;
    this.entries = new Map();
  }

  #prune() {
    const now = this.nowFn();
    for (const [k, v] of this.entries.entries()) {
      if (v.expiresAt <= now) this.entries.delete(k);
    }
  }

  get(scopeKey) {
    this.#prune();
    const item = this.entries.get(scopeKey);
    return item ? item.result : undefined;
  }

  has(scopeKey) {
    this.#prune();
    return this.entries.has(scopeKey);
  }

  set(scopeKey, result) {
    this.#prune();
    this.entries.set(scopeKey, { result, expiresAt: this.nowFn() + this.ttlMs });
  }
}
