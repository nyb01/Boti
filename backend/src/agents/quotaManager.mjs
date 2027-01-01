export class QuotaExceededError extends Error {
  constructor(message, code = 'QUOTA_EXCEEDED') {
    super(message);
    this.name = 'QuotaExceededError';
    this.code = code;
    this.statusCode = 429;
  }
}

/**
 * Authoritative backend quota & concurrency accounting.
 * Uses serialized critical section per tenant in single-node mode and Firestore transactions
 * when backed by Firestore Admin SDK.
 */
export class QuotaManager {
  constructor({
    store,
    defaultMaxConcurrentAgents = 5,
    defaultMaxConcurrentTasksPerAgent = 2,
    defaultMonthlyTokenBudget = 50_000
  }) {
    this.store = store;
    this.defaultMaxConcurrentAgents = defaultMaxConcurrentAgents;
    this.defaultMaxConcurrentTasksPerAgent = defaultMaxConcurrentTasksPerAgent;
    this.defaultMonthlyTokenBudget = defaultMonthlyTokenBudget;
  }

  async getLimitsForTenant(tenantUid) {
    const custom = await this.store.getQuota(tenantUid);
    return {
      tenantUid,
      maxConcurrentAgents: custom?.maxConcurrentAgents ?? this.defaultMaxConcurrentAgents,
      maxConcurrentTasksPerAgent: custom?.maxConcurrentTasksPerAgent ?? this.defaultMaxConcurrentTasksPerAgent,
      monthlyTokenBudget: custom?.monthlyTokenBudget ?? this.defaultMonthlyTokenBudget,
      tokensUsedThisMonth: custom?.tokensUsedThisMonth ?? 0,
      activeAgents: custom?.activeAgents ?? 0
    };
  }

  async checkAndReserveAgentSlot(tenantUid) {
    return this.store.runExclusive(`quota:${tenantUid}`, async () => {
      const limits = await this.getLimitsForTenant(tenantUid);
      if (limits.activeAgents >= limits.maxConcurrentAgents) {
        throw new QuotaExceededError(
          `Concurrent agent limit reached (${limits.activeAgents}/${limits.maxConcurrentAgents})`,
          'MAX_CONCURRENT_AGENTS_EXCEEDED'
        );
      }
      const next = { ...limits, activeAgents: limits.activeAgents + 1 };
      await this.store.saveQuota(tenantUid, next);
      return next;
    });
  }

  async releaseAgentSlot(tenantUid) {
    return this.store.runExclusive(`quota:${tenantUid}`, async () => {
      const limits = await this.getLimitsForTenant(tenantUid);
      const next = { ...limits, activeAgents: Math.max(0, limits.activeAgents - 1) };
      await this.store.saveQuota(tenantUid, next);
      return next;
    });
  }

  async checkTokenBudget(tenantUid, estimatedTokens = 1) {
    const limits = await this.getLimitsForTenant(tenantUid);
    if (limits.tokensUsedThisMonth + estimatedTokens > limits.monthlyTokenBudget) {
      throw new QuotaExceededError(
        `Monthly token quota exceeded (${limits.tokensUsedThisMonth}/${limits.monthlyTokenBudget})`,
        'TOKEN_QUOTA_EXCEEDED'
      );
    }
    return limits;
  }

  async consumeTokens(tenantUid, tokensUsed) {
    if (!Number.isInteger(tokensUsed) || tokensUsed <= 0) return this.getLimitsForTenant(tenantUid);
    return this.store.runExclusive(`quota:${tenantUid}`, async () => {
      const limits = await this.getLimitsForTenant(tenantUid);
      if (limits.tokensUsedThisMonth + tokensUsed > limits.monthlyTokenBudget) {
        throw new QuotaExceededError(
          `Monthly token quota exceeded (${limits.tokensUsedThisMonth}+${tokensUsed}/${limits.monthlyTokenBudget})`,
          'TOKEN_QUOTA_EXCEEDED'
        );
      }
      const next = { ...limits, tokensUsedThisMonth: limits.tokensUsedThisMonth + tokensUsed };
      await this.store.saveQuota(tenantUid, next);
      return next;
    });
  }
}
