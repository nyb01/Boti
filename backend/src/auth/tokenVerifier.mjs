import crypto from 'node:crypto';
import { AuthError, normalizeRole, ROLES } from './rbac.mjs';

/**
 * Verifies caller identity strictly from Bearer Firebase ID tokens (via Firebase Admin SDK
 * when BOTI_AUTH_MODE=firebase_admin) or constant-time worker credentials for worker routes.
 * Never allows unsigned tokens or fallback admin elevation.
 */
export class TokenVerifier {
  constructor({ authMode = 'firebase_admin', firebaseAuth = null, workerSharedSecret = '' } = {}) {
    this.authMode = authMode;
    this.firebaseAuth = firebaseAuth;
    this.workerSharedSecret = workerSharedSecret;
  }

  async verifyUserRequest(authHeader) {
    if (typeof authHeader !== 'string' || !authHeader.startsWith('Bearer ')) {
      throw new AuthError('Missing Bearer authorization token', 401, 'MISSING_TOKEN');
    }
    const token = authHeader.slice('Bearer '.length).trim();
    if (!token) {
      throw new AuthError('Empty Bearer authorization token', 401, 'EMPTY_TOKEN');
    }

    if (this.authMode === 'firebase_admin') {
      if (!this.firebaseAuth) {
        throw new AuthError('Firebase Admin Auth verifier not initialized', 503, 'AUTH_UNAVAILABLE');
      }
      try {
        const decoded = await this.firebaseAuth.verifyIdToken(token, true);
        return {
          uid: decoded.uid,
          email: decoded.email || null,
          role: normalizeRole(decoded.role),
          source: 'firebase_admin'
        };
      } catch {
        throw new AuthError('Invalid or expired Firebase ID token', 401, 'INVALID_TOKEN');
      }
    }

    throw new AuthError('Unsupported auth verifier configuration', 503, 'AUTH_UNAVAILABLE');
  }

  verifyWorkerRequest(workerHeader, workerIdHeader) {
    if (!this.workerSharedSecret || this.workerSharedSecret.length < 16) {
      throw new AuthError('Worker authentication secret not configured', 503, 'WORKER_AUTH_UNCONFIGURED');
    }
    if (typeof workerHeader !== 'string' || typeof workerIdHeader !== 'string' || !workerIdHeader.trim()) {
      throw new AuthError('Missing worker authentication headers', 401, 'MISSING_WORKER_AUTH');
    }
    const expected = Buffer.from(this.workerSharedSecret, 'utf8');
    const actual = Buffer.from(workerHeader, 'utf8');
    if (expected.length !== actual.length || !crypto.timingSafeEqual(expected, actual)) {
      throw new AuthError('Invalid worker credential', 401, 'INVALID_WORKER_CREDENTIAL');
    }
    return {
      uid: `worker:${workerIdHeader.trim()}`,
      workerId: workerIdHeader.trim(),
      role: ROLES.WORKER,
      source: 'worker_secret'
    };
  }
}
