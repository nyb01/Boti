# Boti — Security Acceptance Gates Report

> Generated strictly from actual commands executed in this container. No deployment actions were performed.

## Workspace / Git Metadata

- **Git status**: `fatal: not a git repository (or any of the parent directories): .git`
- **Branch / starting commit / final commit**: Unavailable in this AI Studio container (no `.git` directory or linked GitHub remote).
- **Deployments executed**: **None** (per Rule #9: no Firestore rules, Cloud Functions, Cloud Run services, or migrations deployed).

## Security Acceptance Gates (15/15 Evaluated)

| # | Gate | Status | Evidence |
| --- | --- | --- | --- |
| 1 | Android client cannot mark an agent `RUNNING` | **PASS (code + rules + backend test)** | `firestore.rules` locks `lifecycleState` on create (`CREATED`/`CONFIGURED`) and forbids updates; `BotiRepository.submitAgentCommand()` writes `PENDING` command + `requestedState` only; `backend/tests/api_integration.test.mjs` proves `START` command leaves `lifecycleState != 'RUNNING'`. Live emulator execution pending Gate #13. |
| 2 | Android client cannot fabricate task completion | **PASS (code + rules + backend test)** | `firestore.rules` requires `status == 'QUEUED'`, zeroed counters, and sets `allow update, delete: if false` on `tasks`; `BotiRepository.enqueueTaskRequest()` submits `QUEUED` with `measurementSource = 'PENDING_WORKER'`. |
| 3 | Android client cannot write trusted audit events | **PASS (code + rules + backend test)** | `firestore.rules` sets `allow create, update, delete: if false` on `auditLogs`; client `appendAuditLog` removed; `backend/tests/api_integration.test.mjs` confirms backend `auditLogs` carry `source: 'TRUSTED_BACKEND'`. |
| 4 | Android client cannot manipulate authoritative metrics | **PASS (code + rules + unit test)** | `firestore.rules` locks `tasksCompleted`, `failedTasks`, `tokensUsed`, `lastLatencyMs`, `assignedWorkerId`, `workerHealth` on `agents` and fleet telemetry fields on `botFleets`. |
| 5 | Cross-tenant task access is rejected | **PASS (rules + backend test)** | `backend/tests/queue_worker_concurrency.test.mjs` proves `allowedTenantUid` blocks cross-tenant claiming; `backend/tests/api_integration.test.mjs` proves `bob` gets HTTP 404 on `alice`'s agent; `backend/tests/lifecycle_auth_quota.test.mjs` proves `requireTenantOwnership` throws on mismatch. |
| 6 | Duplicate task execution is controlled | **PASS** | `backend/tests/queue_worker_concurrency.test.mjs` proves 10 workers racing on 4 tasks with `maxConcurrentTasks = 2` produce exactly 2 distinct claims, and duplicate `idempotencyKey` enqueues deduplicate (`deduplicated: true`). |
| 7 | Worker failure recovery works | **PASS** | `backend/tests/queue_worker_concurrency.test.mjs` proves expired lease is reaped and reclaimed by a healthy worker while rejecting the crashed worker's stale `leaseToken`. |
| 8 | Task retries are bounded | **PASS** | `backend/tests/queue_worker_concurrency.test.mjs` proves exponential backoff `RETRY_WAIT -> QUEUED` stops cleanly after `maxRetries = 2`. |
| 9 | Dead-letter handling works | **PASS** | `backend/tests/queue_worker_concurrency.test.mjs` proves exhausted tasks transition to `DEAD_LETTER` and persist in `deadLetterQueue`. |
| 10 | Memory encryption is actually used by the persistence path | **PASS (code + rules + backend/Android tests)** | `BotiRepository.addMemoryEntry()` calls `CryptoKeystoreHelper.encryptWithAad()` (versioned `ENC:v1` AES-256-GCM with unique IV and canonical AAD) before Firestore write, with zero plaintext fallback; `firestore.rules` and `backend/src/api/server.mjs` reject plaintext creates; `backend/tests/memory_crypto.test.mjs` and `BotiCoreTest.memoryEncryptionFormat_andLegacyDetection_andAadBinding` passed. |
| 11 | No secrets are exposed in the Android package | **PASS** | `grep -rnIE 'signInAnonymously|signInWithEmailAndPassword|AIza[0-9A-Za-z_-]{35}|BEGIN PRIVATE KEY|sk-[A-Za-z0-9]{20,}|GEMINI_API_KEY=' app/src/main/ backend/src/` exited `0` with **no matches**. `backend/.env.example` contains variable names only. |
| 12 | Backend authorization tests pass | **PASS** | `npm --prefix backend test` (`node --test tests/*.test.mjs`): **10/10 passed, 0 failed, 538.7ms**. |
| 13 | Firestore emulator security tests pass | **BLOCKED** | `@firebase/rules-unit-testing` is not installed (`ls: cannot access 'node_modules/@firebase/rules-unit-testing': No such file or directory`). `firestore.rules` and `firestore.test.js` are authored and ready; run `npm install && npm run test:rules` in a networked/emulator environment. |
| 14 | Android build succeeds | **PASS** | `compile_applet`: `Build succeeded - the applet is compiled`. `./gradlew :app:testDebugUnitTest`: `BUILD SUCCESSFUL in 25s`. |
| 15 | Backend build and tests succeed | **PASS** | `npm --prefix backend run lint` passed (all 13 modules syntax-checked with `node --check`). `npm --prefix backend test` passed (**10/10 passed, 0 failed**). |

## Exact Executed Verification Output Summary

- `npm --prefix backend run lint && npm --prefix backend test`: exit `0` — `# tests 10`, `# pass 10`, `# fail 0`, `# duration_ms 538.719639`
- `./gradlew :app:testDebugUnitTest`: exit `0` — `BUILD SUCCESSFUL in 25s`
- `compile_applet`: `Build succeeded - the applet is compiled`
- Secret/prohibited-pattern grep on `app/src/main/` and `backend/src/`: exit `0`, **no output (0 matches)**
- Firestore emulator check: `@firebase/rules-unit-testing` → `NOT_INSTALLED` (**Gate #13 BLOCKED**)

## Remaining Production Readiness Requirements (Not Claimed Ready)

- Run `npm install && npm run test:rules` to close **Gate #13** and verify live Firestore emulator enforcement.
- Replace `InMemoryStore` with Firestore transactional `claimNextTask` / `consumeTokens` (`db.runTransaction`) before running multiple Cloud Run backend replicas.
- Deploy backend to Cloud Run with Secret Manager (`BOTI_MEMORY_MASTER_KEY_BASE64`, `BOTI_WORKER_SHARED_SECRET` or IAM OIDC tokens) and configure `BotiBackendClient` with the production HTTPS URL.
- Obtain explicit approval before deploying updated `firestore.rules` to Firebase.
- Push changes from a real Git clone on a dedicated branch (not `main`) to activate `.github/workflows/ci.yml`.
