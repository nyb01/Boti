# Boti — Security Threat Model

## 1. Trust Boundaries

1. **Android Client ↔ Firestore**: Untrusted client boundary. Clients may hold a valid Firebase Auth token but can still be modified/rooted. All security-sensitive transitions, counters, audit events, and queue states are denied by `firestore.rules`.
2. **Android Client ↔ Control Plane API**: Authenticated HTTPS (`Authorization: Bearer <idToken>`). Enforces token verification, RBAC, tenant ownership, input validation, prototype-pollution guards, payload caps, rate limiting, and idempotency.
3. **Worker Runtime ↔ Control Plane API**: Dedicated internal worker channel (`X-Worker-Secret` checked via `crypto.timingSafeEqual` + `X-Worker-Id`). Only registered workers with matching `leaseToken` can transition tasks or confirm `RUNNING` state.
4. **Device Memory At Rest**: Android Keystore AES-256-GCM (`ENC:v1:<base64>`) with canonical AAD bound to `userId|agentId|namespace|key`. Remote workers cannot access device-local Android Keystore keys; backend-managed encrypted records use `BOTI_MEMORY_MASTER_KEY_BASE64` injected via Secret Manager / KMS.

## 2. Mitigated Threats

| Threat | Mitigation |
| --- | --- |
| Client marks agent `RUNNING` or forges metrics | Blocked in `firestore.rules` (`lifecycleState`, `tasksCompleted`, `failedTasks`, `tokensUsed`, `workerHealth`, `assignedWorkerId` immutable to clients) and `lifecycle.mjs` (`WORKER_ONLY_STATES`). |
| Client fabricates task completion/result | `firestore.rules` enforces `status == 'QUEUED'`, zeroed counters, and `allow update, delete: if false` on `tasks`. |
| Client fabricates security audit events | `firestore.rules` sets `allow create, update, delete: if false` on `auditLogs`; only backend `AuditService` writes trusted audit events. |
| Cross-tenant data access or claim | Strict `isOwner(userId)` in Firestore, `requireTenantOwnership()` in backend API, and `allowedTenantUid` filter on worker claiming. |
| Double execution by concurrent workers | Serialized atomic `claimNextTask()` with per-claim unique `leaseToken`; stale workers are rejected with HTTP 409. |
| Duplicate billing/business side effects on retry | `IdempotencyStore` keys on both enqueue and completion, plus bounded retry count and `DEAD_LETTER` routing. |
| Plaintext agent memory exposure | `BotiRepository.addMemoryEntry()` encrypts via `CryptoKeystoreHelper.encryptWithAad()` before Firestore write with zero plaintext fallback; `firestore.rules` and backend API both require `^ENC:v1:` envelope. |
| Cross-agent memory ciphertext swap | AES-256-GCM AAD binds ciphertext cryptographically to `userId|agentId|namespace|key`. |
| Secret leakage in logs or APK | Redacted JSON logger masks tokens/secrets/content/prompts; Android APK contains zero backend secrets (`backend/.env.example` holds variable names only). |
| Prototype pollution / NoSQL operator injection | `assertNoPrototypePollution()` rejects `__proto__`, `constructor`, `prototype`, and `$`-prefixed keys. |

## 3. Residual Risks & Operational Requirements

- Production Cloud Run multi-instance deployments must replace `InMemoryStore` with Firestore transactional `claimNextTask` (`db.runTransaction`).
- Worker authentication should migrate from shared secret (`BOTI_WORKER_SHARED_SECRET`) to Cloud Run IAM OIDC identity tokens in production.
- Remote workers cannot decrypt Android Keystore-encrypted memory directly; use per-tenant KMS envelope encryption for memories needed by headless workers.
