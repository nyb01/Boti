# Boti — Backend & Distributed Autonomous Agent Architecture

## 1. Runtime Rationale

- **Backend Runtime**: Node.js 22 ESM (`backend/src/`) chosen for native `node:http`, `node:crypto`, `node:test`, Cloud Run container compatibility, rapid cold starts, and minimal attack surface with zero mandatory third-party framework dependencies.
- **Persistence & Auth**: Firebase Auth (Google Sign-In ID tokens verified via Firebase Admin SDK with revocation checking) and Cloud Firestore (`firestore.rules` default-deny + `firebase-admin` adapter activated via `BOTI_STORAGE_MODE=firestore`). Local/CI runs use `InMemoryStore` with per-key async mutex serialization (`runExclusive`).

## 2. Trust Boundary & Component Topology

```text
[Android App (Jetpack Compose)]
   |-- Firebase Auth ID Token (Bearer) --> [Boti Control Plane API (backend/src/api/server.mjs)]
   |-- ENC:v1 AES-256-GCM memory --------> [Firestore (users/{uid}/agents/{id}/memory)]
   |-- Immutable PENDING commands -------> [Firestore (users/{uid}/agents/{id}/commands)]
   |-- QUEUED task requests only --------> [Firestore (users/{uid}/agents/{id}/tasks)]
                                                 |
                                                 v
                                     [DurableTaskQueue + QuotaManager]
                                                 | (atomic claim + leaseToken)
                                                 v
                                     [Independent Worker Runtime]
                                       - heartbeat & health monitoring
                                       - timeout abort & cancellation
                                       - retries (exp. backoff) -> DEAD_LETTER
                                       - authoritative lifecycle confirmation
                                       - trusted auditLogs & telemetry
```

## 3. Agent Lifecycle Authority

Authoritative states: `CREATED`, `CONFIGURED`, `VALIDATING`, `READY`, `STARTING`, `RUNNING`, `IDLE`, `PAUSED`, `STOPPING`, `STOPPED`, `FAILED`, `RECOVERING`, `TERMINATED`.

- Clients submit commands (`START`, `PAUSE`, `RESUME`, `STOP`, `DELETE`, `CANCEL_TASK`) reflected in `requestedState`.
- Only trusted workers passing lease verification can confirm `STARTING`, `RUNNING`, `IDLE`, and `RECOVERING`.
- `TERMINATED` is strictly terminal and irreversible.

## 4. Durable Task Queue State Machine

- Happy path: `QUEUED -> CLAIMED -> RUNNING -> SUCCEEDED`
- Transient failure path: `QUEUED -> CLAIMED -> RUNNING -> RETRY_WAIT -> QUEUED` (exponential backoff: `baseBackoffMs * 2^(retry-1)`, capped at `maxBackoffMs`)
- Terminal failure / exhaustion / expiration: `RUNNING -> FAILED -> DEAD_LETTER` (or `QUEUED -> DEAD_LETTER` on TTL expiry)
- Cancellation: `QUEUED | CLAIMED | RUNNING | RETRY_WAIT -> CANCELLED`

## 5. Module Layout

| Module | Responsibility |
| --- | --- |
| `backend/src/api/server.mjs` | HTTP API, `/healthz`, `/readyz`, CORS allowlist, body cap, error sanitization |
| `backend/src/auth/` | Firebase Admin ID token verification, timing-safe worker secret check, RBAC |
| `backend/src/agents/` | 13-state machine, command handling, authoritative agent state, quota accounting |
| `backend/src/queues/` | Atomic lease-based queue, backoff retries, DLQ, idempotency, expiration |
| `backend/src/workers/` | Worker registration, heartbeat, health monitoring, timeout abort, recovery |
| `backend/src/security/` | Structured redacted logger, rate limiter, idempotency store, validators, `ServerMemoryCrypto` |
| `backend/src/audit/` | Backend-only append-only audit event writer with sensitive key redaction |
| `backend/src/telemetry/` | Backend-originated queue depth, worker health, latency avg/p95, retry/failure rates |
| `backend/src/store/` | `InMemoryStore` (mutex-serialized) + optional `firestoreAdminAdapter` |

## 6. Resource Governance Scope & Honest Limitations

- **Enforced in backend**: max concurrent agents per tenant, max concurrent tasks per agent, request rate limit per minute, per-task execution timeout (`AbortController`), monthly token budget accounting.
- **Container/infrastructure-level (requires Cloud Run / K8s config)**: hard CPU cgroup limits, OS RAM limits, egress firewall rules for `networkPolicy`.
- **Single-node vs multi-instance locking**: `InMemoryStore.runExclusive()` guarantees atomic claiming in single-process runs; production multi-instance Cloud Run deployments MUST wrap `claimNextTask` and `consumeTokens` in Firestore `runTransaction()`.
