import crypto from 'node:crypto';

const ALGO = 'aes-256-gcm';
const IV_BYTES = 12;
const TAG_BYTES = 16;
const ENVELOPE_PREFIX = 'ENC:v1:';

/**
 * Server-side AES-256-GCM envelope encryption for backend-managed secrets and memories.
 * Uses a master key from process.env (e.g., injected from Secret Manager / KMS).
 * Never falls back to plaintext on decryption failure.
 */
export class ServerMemoryCrypto {
  constructor(masterKeyBase64) {
    if (!masterKeyBase64 || typeof masterKeyBase64 !== 'string') {
      throw new Error('Server master key is required (BOTI_MEMORY_MASTER_KEY_BASE64).');
    }
    const key = Buffer.from(masterKeyBase64, 'base64');
    if (key.length !== 32) {
      throw new Error('Server master key must decode to exactly 32 bytes for AES-256-GCM.');
    }
    this.key = key;
  }

  /**
   * Builds canonical authenticated additional data bound to tenant, agent, namespace, and key.
   */
  static buildAad({ userId, agentId, namespace, key }) {
    return `${userId}|${agentId}|${namespace}|${key}`;
  }

  encrypt(plaintext, aad) {
    if (typeof plaintext !== 'string' || plaintext.length === 0) {
      throw new Error('Plaintext must be a non-empty string.');
    }
    if (typeof aad !== 'string' || aad.length < 3) {
      throw new Error('AAD binding string is required.');
    }
    const iv = crypto.randomBytes(IV_BYTES);
    const cipher = crypto.createCipheriv(ALGO, this.key, iv, { authTagLength: TAG_BYTES });
    cipher.setAAD(Buffer.from(aad, 'utf8'));
    const encrypted = Buffer.concat([cipher.update(plaintext, 'utf8'), cipher.final()]);
    const tag = cipher.getAuthTag();
    const combined = Buffer.concat([iv, encrypted, tag]);
    return `${ENVELOPE_PREFIX}${combined.toString('base64')}`;
  }

  decrypt(envelope, aad) {
    if (typeof envelope !== 'string' || !envelope.startsWith(ENVELOPE_PREFIX)) {
      throw new Error('Unsupported or plaintext memory format; refusing fallback.');
    }
    if (typeof aad !== 'string' || aad.length < 3) {
      throw new Error('AAD binding string is required.');
    }
    const raw = Buffer.from(envelope.slice(ENVELOPE_PREFIX.length), 'base64');
    if (raw.length <= IV_BYTES + TAG_BYTES) {
      throw new Error('Corrupted encrypted envelope length.');
    }
    const iv = raw.subarray(0, IV_BYTES);
    const tag = raw.subarray(raw.length - TAG_BYTES);
    const ciphertext = raw.subarray(IV_BYTES, raw.length - TAG_BYTES);
    const decipher = crypto.createDecipheriv(ALGO, this.key, iv, { authTagLength: TAG_BYTES });
    decipher.setAAD(Buffer.from(aad, 'utf8'));
    decipher.setAuthTag(tag);
    return Buffer.concat([decipher.update(ciphertext), decipher.final()]).toString('utf8');
  }

  static isEncryptedEnvelope(value) {
    return typeof value === 'string' && value.startsWith(ENVELOPE_PREFIX);
  }
}
