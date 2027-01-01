const REDACTED_KEYS = new Set([
  'authorization', 'token', 'idtoken', 'secret', 'password',
  'apikey', 'api_key', 'privatekey', 'private_key', 'credential',
  'content', 'plaintext', 'payload', 'systemprompt', 'system_prompt'
]);

const LEVELS = Object.freeze({ debug: 10, info: 20, warn: 30, error: 40 });

function redactValue(value, depth = 0) {
  if (depth > 4) return '[TRUNCATED]';
  if (value === null || value === undefined) return value;
  if (typeof value === 'string') {
    if (value.startsWith('Bearer ') || value.startsWith('ENC:v1:')) return '[REDACTED]';
    return value.length > 300 ? `${value.slice(0, 300)}...` : value;
  }
  if (Array.isArray(value)) return value.slice(0, 20).map((item) => redactValue(item, depth + 1));
  if (typeof value === 'object') {
    const out = {};
    for (const [k, v] of Object.entries(value)) {
      out[k] = REDACTED_KEYS.has(k.toLowerCase()) ? '[REDACTED]' : redactValue(v, depth + 1);
    }
    return out;
  }
  return value;
}

export function createLogger(level = 'info', sink = (line) => process.stdout.write(`${line}\n`)) {
  const minLevel = LEVELS[level] ?? LEVELS.info;

  function emit(lvl, msg, meta = {}) {
    if ((LEVELS[lvl] ?? 0) < minLevel) return;
    const entry = {
      ts: new Date().toISOString(),
      level: lvl,
      service: 'boti-backend',
      msg,
      ...redactValue(meta)
    };
    sink(JSON.stringify(entry));
  }

  return Object.freeze({
    debug: (msg, meta) => emit('debug', msg, meta),
    info: (msg, meta) => emit('info', msg, meta),
    warn: (msg, meta) => emit('warn', msg, meta),
    error: (msg, meta) => emit('error', msg, meta)
  });
}
