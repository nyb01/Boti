/**
 * Backend configuration loaded exclusively from environment variables.
 * Never embeds credentials, API keys, or service-account JSON.
 */
export function loadConfig(env = process.env) {
  const nodeEnv = env.NODE_ENV || 'development';
  const isProd = nodeEnv === 'production';
  const storageMode = env.BOTI_STORAGE_MODE || (isProd ? 'firestore' : 'memory');
  const authMode = env.BOTI_AUTH_MODE || (isProd ? 'firebase_admin' : 'firebase_admin');

  const allowedOrigins = (env.BOTI_ALLOWED_ORIGINS || '')
    .split(',')
    .map((o) => o.trim())
    .filter(Boolean);

  return Object.freeze({
    nodeEnv,
    isProd,
    host: env.HOST || '0.0.0.0',
    port: clampInt(env.PORT, 8080, 1, 65535),
    storageMode,
    authMode,
    firebaseProjectId: env.FIREBASE_PROJECT_ID || '',
    firestoreDatabaseId: env.FIRESTORE_DATABASE_ID || '(default)',
    allowedOrigins,
    workerSharedSecret: env.BOTI_WORKER_SHARED_SECRET || '',
    memoryMasterKeyBase64: env.BOTI_MEMORY_MASTER_KEY_BASE64 || '',
    rateLimitMaxPerMin: clampInt(env.BOTI_RATE_LIMIT_MAX_PER_MIN, 120, 10, 5000),
    defaultLeaseMs: clampInt(env.BOTI_DEFAULT_LEASE_MS, 30_000, 1_000, 300_000),
    heartbeatTimeoutMs: clampInt(env.BOTI_HEARTBEAT_TIMEOUT_MS, 20_000, 1_000, 180_000),
    maxConcurrentAgentsFree: clampInt(env.BOTI_MAX_CONCURRENT_AGENTS_FREE, 5, 1, 100),
    maxConcurrentTasksPerAgent: clampInt(env.BOTI_MAX_CONCURRENT_TASKS_PER_AGENT, 2, 1, 20),
    tenantTokenBudgetFree: clampInt(env.BOTI_TENANT_TOKEN_BUDGET_FREE, 50_000, 1_000, 10_000_000),
    logLevel: env.BOTI_LOG_LEVEL || 'info'
  });
}

function clampInt(raw, fallback, min, max) {
  const n = Number.parseInt(String(raw ?? ''), 10);
  if (!Number.isFinite(n)) return fallback;
  return Math.min(max, Math.max(min, n));
}
