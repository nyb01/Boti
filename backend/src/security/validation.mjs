const SAFE_ID_RE = /^[a-zA-Z0-9_-]{1,128}$/;
const ENC_V1_RE = /^ENC:v1:[A-Za-z0-9+/=]{16,8000}$/;

export class ValidationError extends Error {
  constructor(message, code = 'VALIDATION_ERROR') {
    super(message);
    this.name = 'ValidationError';
    this.statusCode = 400;
    this.code = code;
  }
}

export function assertSafeId(value, field = 'id') {
  if (typeof value !== 'string' || !SAFE_ID_RE.test(value)) {
    throw new ValidationError(`Invalid ${field}: must match [a-zA-Z0-9_-]{1,128}`);
  }
  return value;
}

export function assertString(value, field, { min = 1, max = 500, trim = true } = {}) {
  if (typeof value !== 'string') throw new ValidationError(`${field} must be a string`);
  const out = trim ? value.trim() : value;
  if (out.length < min || out.length > max) {
    throw new ValidationError(`${field} length must be between ${min} and ${max}`);
  }
  return out;
}

export function assertInt(value, field, { min = 0, max = 1_000_000 } = {}) {
  if (!Number.isInteger(value) || value < min || value > max) {
    throw new ValidationError(`${field} must be an integer between ${min} and ${max}`);
  }
  return value;
}

export function assertEnum(value, allowed, field) {
  if (typeof value !== 'string' || !allowed.includes(value)) {
    throw new ValidationError(`${field} must be one of: ${allowed.join(', ')}`);
  }
  return value;
}

export function assertNoPrototypePollution(obj) {
  if (!obj || typeof obj !== 'object' || Array.isArray(obj)) {
    throw new ValidationError('Request body must be a JSON object');
  }
  for (const key of Object.keys(obj)) {
    if (key === '__proto__' || key === 'constructor' || key === 'prototype' || key.startsWith('$')) {
      throw new ValidationError(`Disallowed field name: ${key}`);
    }
  }
  return obj;
}

export function assertEncryptedEnvelope(content, field = 'content') {
  if (typeof content !== 'string' || !ENC_V1_RE.test(content)) {
    throw new ValidationError(`${field} must be a valid ENC:v1 encrypted envelope`);
  }
  return content;
}

export const ALLOWED_CATEGORIES = ['SUPPORT', 'QA_LOAD', 'ANALYTICS', 'MONITORING', 'ASSISTANT', 'WORKFLOW'];
export const ALLOWED_COMMANDS = ['START', 'PAUSE', 'RESUME', 'STOP', 'DELETE', 'CANCEL_TASK'];
export const ALLOWED_MEMORY_NS = ['CONVERSATION', 'TASK', 'KNOWLEDGE', 'STRUCTURED'];
export const ALLOWED_MODELS = ['gemini-4-hydrogen', 'gemini-3.8-flash', 'gemini-3.5-flash-lite'];
export const ALLOWED_THINKING = ['MINIMAL', 'LOW', 'MEDIUM', 'HIGH'];
