import test from 'node:test';
import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import { ServerMemoryCrypto } from '../src/security/memoryCrypto.mjs';

test('ServerMemoryCrypto enforces AES-256-GCM ENC:v1 with unique IV, AAD integrity, and no plaintext fallback', () => {
  const keyB64 = crypto.randomBytes(32).toString('base64');
  const cryptoHelper = new ServerMemoryCrypto(keyB64);

  const aad = ServerMemoryCrypto.buildAad({
    userId: 'u1',
    agentId: 'ag1',
    namespace: 'KNOWLEDGE',
    key: 'customer_tier'
  });

  const enc1 = cryptoHelper.encrypt('vip-account-preference', aad);
  const enc2 = cryptoHelper.encrypt('vip-account-preference', aad);

  assert.ok(enc1.startsWith('ENC:v1:'));
  assert.ok(enc2.startsWith('ENC:v1:'));
  assert.notEqual(enc1, enc2, 'Each encryption must use a unique random IV');
  assert.equal(cryptoHelper.decrypt(enc1, aad), 'vip-account-preference');

  // Wrong AAD (cross-agent transplant attack) must fail authentication
  const wrongAad = ServerMemoryCrypto.buildAad({
    userId: 'u1',
    agentId: 'ag2',
    namespace: 'KNOWLEDGE',
    key: 'customer_tier'
  });
  assert.throws(() => cryptoHelper.decrypt(enc1, wrongAad));

  // Plaintext input must never fall back
  assert.throws(() => cryptoHelper.decrypt('legacy plaintext value', aad), /refusing fallback/);

  // Tampered ciphertext must fail GCM auth tag verification
  const tampered = `${enc1.slice(0, -4)}AAAA`;
  assert.throws(() => cryptoHelper.decrypt(tampered, aad));

  // Short key rejected
  assert.throws(() => new ServerMemoryCrypto(crypto.randomBytes(16).toString('base64')), /32 bytes/);
});
