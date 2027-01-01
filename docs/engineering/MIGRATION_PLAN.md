# Boti — Compatibility & Migration Plan

## 1. Existing Data Compatibility

| Collection | Legacy Shape | New Shape | Compatibility Behavior |
| --- | --- | --- | --- |
| `users/{uid}/agents/{agentId}` | Missing `requestedState`, `assignedWorkerId`, `workerHealth`, `currentTaskId`, `lastHeartbeatAt` | Backend-owned fields added with defaults | `@IgnoreExtraProperties` + safe defaults keep existing documents readable immediately. |
| `users/{uid}/agents/{agentId}/memory/{entryId}` | Plaintext `content`, missing `encryptionVersion` (`0`) | `ENC:v1:<base64>`, `encryptionVersion: 1`, `encryptionAad` | Existing plaintext records remain readable and display a `LEGACY` badge with a one-tap **Migrate to ENC:v1** action. **No legacy records are silently deleted.** |
| `users/{uid}/agents/{agentId}/tasks/{taskId}` | Legacy statuses `EXECUTING`, `COMPLETED` | Durable statuses `QUEUED`, `CLAIMED`, `RUNNING`, `RETRY_WAIT`, `SUCCEEDED`, `FAILED`, `CANCELLED`, `DEAD_LETTER` | `AgentTaskStatus` preserves legacy enum values for read compatibility while new writes strictly enqueue `QUEUED`. |
| `users/{uid}/auditLogs/{logId}` | Client-created logs | Backend-only logs (`source: TRUSTED_BACKEND`) | Existing logs remain readable; new client writes are blocked by `firestore.rules`. |

## 2. Memory Migration Strategy

1. **Non-destructive read**: `BotiRepository.decryptMemoryEntry()` inspects `encryptionVersion` and `ENC:v1:` prefix. Legacy entries return `DecryptedMemoryState.LegacyPlaintext(content)`.
2. **In-place upgrade**: User triggers migration (`migrateLegacyMemoryEntry`), which encrypts plaintext with `CryptoKeystoreHelper.encryptWithAad()`, increments `version`, sets `encryptionVersion = 1`, and writes `encryptionAad`. If encryption fails, the legacy entry is preserved untouched.
3. **Rule enforcement**: `firestore.rules` permits reading legacy records, requires `ENC:v1:` on all new creates, and forbids downgrading encrypted records back to plaintext.

## 3. Rollout Order (Do NOT Deploy Without Explicit Approval)

1. Provision backend service on Cloud Run with Secret Manager env vars (`BOTI_MEMORY_MASTER_KEY_BASE64`, `BOTI_WORKER_SHARED_SECRET`, `FIREBASE_PROJECT_ID`, `FIRESTORE_DATABASE_ID`, `BOTI_STORAGE_MODE=firestore`).
2. Run Firestore emulator test suite (`npm run test:rules`) against `firestore.rules` and verify 100% pass.
3. **With explicit human approval**, deploy `firestore.rules` to the target Firebase project.
4. Configure Android client with the HTTPS Cloud Run backend URL (do not bundle privileged secrets).
5. Run staged smoke test: create agent (`CONFIGURED`), submit `START` command (`PENDING_WORKER`), verify worker claim/heartbeat/completion, verify `auditLogs` populated solely by backend.
