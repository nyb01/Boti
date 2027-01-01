/**
 * Sliding-window per-key rate limiter enforcing request governance on API routes.
 */
export class RateLimiter {
  constructor({ maxRequests = 120, windowMs = 60_000, nowFn = () => Date.now() } = {}) {
    this.maxRequests = maxRequests;
    this.windowMs = windowMs;
    this.nowFn = nowFn;
    this.buckets = new Map();
  }

  consume(key) {
    const now = this.nowFn();
    const cutoff = now - this.windowMs;
    const hits = (this.buckets.get(key) || []).filter((ts) => ts > cutoff);
    if (hits.length >= this.maxRequests) {
      this.buckets.set(key, hits);
      const retryAfterMs = Math.max(1000, hits[0] + this.windowMs - now);
      return { allowed: false, remaining: 0, retryAfterMs };
    }
    hits.push(now);
    this.buckets.set(key, hits);
    return { allowed: true, remaining: this.maxRequests - hits.length, retryAfterMs: 0 };
  }

  reset() {
    this.buckets.clear();
  }
}
