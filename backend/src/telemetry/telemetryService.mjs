/**
 * Trusted infrastructure telemetry aggregator.
 * Metrics originate solely from backend queue and worker lifecycle events.
 */
export class TelemetryService {
  constructor(nowFn = () => Date.now()) {
    this.nowFn = nowFn;
    this.latenciesMs = [];
    this.counts = {
      tasksEnqueued: 0,
      tasksClaimed: 0,
      tasksSucceeded: 0,
      tasksRetried: 0,
      tasksFailed: 0,
      tasksCancelled: 0,
      tasksDeadLettered: 0,
      tokensConsumed: 0,
      rateLimitRejections: 0,
      authRejections: 0
    };
  }

  inc(metric, delta = 1) {
    if (Object.hasOwn(this.counts, metric)) {
      this.counts[metric] += delta;
    }
  }

  recordLatency(ms) {
    if (!Number.isFinite(ms) || ms < 0) return;
    this.latenciesMs.push(ms);
    if (this.latenciesMs.length > 500) this.latenciesMs.shift();
  }

  snapshot({ activeWorkers = 0, unhealthyWorkers = 0, queueDepth = 0, dlqDepth = 0 } = {}) {
    const sorted = [...this.latenciesMs].sort((a, b) => a - b);
    const avg = sorted.length === 0 ? 0 : Math.round(sorted.reduce((s, x) => s + x, 0) / sorted.length);
    const p95 = sorted.length === 0 ? 0 : Math.round(sorted[Math.floor(sorted.length * 0.95)] ?? sorted[sorted.length - 1]);
    const totalAttempts = this.counts.tasksSucceeded + this.counts.tasksFailed + this.counts.tasksRetried;
    return {
      source: 'TRUSTED_BACKEND',
      capturedAtMs: this.nowFn(),
      workers: { active: activeWorkers, unhealthy: unhealthyWorkers },
      queue: { depth: queueDepth, deadLetterDepth: dlqDepth },
      latencyMs: { avg, p95, samples: sorted.length },
      rates: {
        retryRate: totalAttempts === 0 ? 0 : Number((this.counts.tasksRetried / totalAttempts).toFixed(4)),
        failureRate: totalAttempts === 0 ? 0 : Number((this.counts.tasksFailed / totalAttempts).toFixed(4))
      },
      counters: { ...this.counts }
    };
  }
}
