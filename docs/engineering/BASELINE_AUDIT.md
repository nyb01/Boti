# Boti — Phase 1 Baseline Engineering Audit

> Audit generated directly from the live workspace files before modifying any source code.

## 1. Repository & Tooling State

| Property | Observed Value |
| --- | --- |
| Workspace type | AI Studio Android project container |
| Git status | `fatal: not a git repository (or any of the parent directories): .git` |
| Starting branch / commit | **Not available in this environment** (no `.git` directory or GitHub remote linked) |
| Installed runtimes | `node v22.24.0`, `npm 10.9.9`, `npx 10.9.9`, `python3 3.11.2`, `java 21.0.13.1`, `firebase 15.38.1`, `git 2.39.5` |
| Android SDK / Build | AGP `9.1.1`, Kotlin `2.4.21`, Compose BOM `2026.06.01`, Firebase BOM `35.1.0`, `compileSdk 37`, `targetSdk 37`, `minSdk 24` |
| Application ID / Namespace | `applicationId = "com.aistudio.botfactory.qrxvmp"`, `namespace = "com.example"` |
| Firebase project / DB | `gen-lang-client-0418493380` / `ai-studio-android-02ca09f5-5395-42dd-9a5e-cfacc4baa039` |
| CI/CD workflows | None (`.github/` directory does not exist) |
| Existing backend service | None (`backend/` directory does not exist) |

## 2. Existing Android Architecture

- **UI Layer**: Jetpack Compose + Material 3, adaptive `NavigationBar` (`< 700.dp`) / `NavigationRail` (`>= 700.dp`), Arabic RTL / English LTR switching via `BotFactoryTheme(themeMode, language)`.
- **Screens**: `AuthScreen`, `OverviewScreen`, `BotWizardScreen` (10-step wizard), `FleetGeneratorScreen` (Gemini prompt templates + batch blueprints), `MyBotsScreen`, `AgentDetailScreen` (5 tabs: Overview, Tasks, Memory, Comms, Config), `DashboardScreen`, `FleetDetailScreen`, `EditFleetSheet`, `PromptTemplateEditorSheet`, `AnalyticsLogsScreen`, `SecurityDeveloperScreen`, `SettingsPrivacyScreen`.
- **State Layer**: `BotDashboardViewModel` exposing `StateFlow<UiState<...>>` streams backed by Firestore snapshot listeners.
- **Data / Execution Layer**:
  - `BotFactoryRepository` (profiles, fleet blueprints, prompt templates, fleet logs)
  - `BotiRepository` (agents, isolated memory, tasks, inter-agent messages, audit logs, data export/deletion, RBAC claim reading)
  - `AgentExecutionEngine` (client-side execution via `Firebase.ai` Gemini `gemini-4-hydrogen` / `gemini-3.5-flash-lite`)
  - `AiBlueprintService` (Gemini blueprint/template generation and reply previews)
  - `CryptoKeystoreHelper` (Android Keystore AES-256-GCM utility — **currently unused in the memory persistence path**)
- **Existing Tests**: `BotiCoreTest.kt`, `BotiRobolectricTest.kt`, `ExampleUnitTest.kt`, `ExampleRobolectricTest.kt`, `firestore.test.js` (no root `package.json` or lockfile for emulator tests yet).

## 3. Confirmed Security & Architecture Vulnerabilities

1. **Client-Authoritative Agent Lifecycle (`firestore.rules`, `BotiRepository.kt`)**:
   - The Android client can directly update `lifecycleState` to `STARTING`, `RUNNING`, `IDLE`, `FAILED`, `COMPLETED`-adjacent states without any backend worker confirmation.
   - `BotiRepository.createAgent()` directly initializes agents in `READY` state, and `BotDashboardViewModel.runAutonomousTask()` transitions agents to `RUNNING` on the device itself.
2. **Client-Authoritative Task Execution & Completion (`firestore.rules`, `BotiRepository.kt`)**:
   - Clients can `create` tasks directly in `EXECUTING` status and `update` tasks to `COMPLETED` or `FAILED` with client-supplied `resultOutput`, `measuredLatencyMs`, `estimatedTokens`, and `modelUsed`.
   - Clients can also write bounded increments to `tasksCompleted`, `failedTasks`, `tokensUsed`, and `lastLatencyMs` on `agents/{agentId}`.
3. **Client-Writable Security Audit Logs (`firestore.rules`, `BotiRepository.kt`)**:
   - `auditLogs` allows `create` by the authenticated owner, meaning a modified client can fabricate arbitrary `SUCCESS` or `DENIED` security audit events.
4. **Unencrypted Agent Memory Persistence (`BotiRepository.kt`, `CryptoKeystoreHelper.kt`)**:
   - `CryptoKeystoreHelper.kt` implements AES-256-GCM, **but `BotiRepository.addMemoryEntry()` writes raw plaintext `content` straight to Firestore**.
   - `CryptoKeystoreHelper` also lacks a versioned payload envelope, AAD (associated authenticated data) binding (`userId:agentId:namespace`), and separation between encrypted vs. legacy plaintext records.
5. **No Independent Backend or Worker Runtime**:
   - No backend HTTP API, Firebase Admin SDK verifier, durable task queue, atomic task claiming, execution leases, worker heartbeat/recovery, exponential retry backoff, dead-letter queue, or server-enforced resource/quota accounting exist.
6. **Non-Transactional Fleet/Template & Delete Operations**:
   - Agent deletion loops sequentially over subcollections on the client without backend lease revocation or cancellation of running work.
   - Metadata limits (`cpuLimitUnits`, `memoryLimitMb`, `maxConcurrentTasks`, `tokenBudgetMonthly`) are stored on the agent document without server-side runtime enforcement.
7. **Missing Reproducible Backend / Emulator Manifests & CI**:
   - `firestore.test.js` imports `@firebase/rules-unit-testing`, but no root `package.json`/lockfile exists to install or execute it cleanly.
   - No `.github/workflows/` CI definitions exist for Android build/test, backend tests, rules tests, static/secret scanning, or dependency audits.

## 4. Existing Client-Controlled Security-Sensitive Fields

| Collection | Field(s) Currently Mutable by Client | Required Authority |
| --- | --- | --- |
| `users/{uid}/agents/{agentId}` | `lifecycleState`, `tasksCompleted`, `failedTasks`, `tokensUsed`, `lastLatencyMs`, `runtimeSource`, `runtimeVersion` | **Backend / Trusted Worker only** |
| `users/{uid}/agents/{agentId}/tasks/{taskId}` | `status`, `planSummary`, `resultOutput`, `errorMessage`, `retryCount`, `measuredLatencyMs`, `estimatedTokens`, `modelUsed`, `measurementSource` | **Backend / Trusted Worker only** (client may only enqueue `QUEUED` task request or submit a cancellation command) |
| `users/{uid}/auditLogs/{logId}` | Entire document `create` | **Backend only** (client read-only) |
| `users/{uid}/agents/{agentId}/memory/{entryId}` | Plaintext `content` | Client-encrypted (`enc_v1`) before persistence or backend-managed KMS envelope |
| `users/{uid}/botFleets/{fleetId}` | `successRate`, `avgLatencyMs`, `tasksCompleted`, `errorCount` (initialized to `0`, immutable on update — good baseline, keep locked) | **Backend only** |
| `users/{uid}` | `plan`, `monthlyBotQuota`, `totalBotsGenerated` (already locked on update — preserve) | **Backend only** |

## 5. Functionality That Must Be Preserved

- Google Sign-In via Jetpack Credential Manager + Firebase App Check initialization before Compose.
- All existing screens, 5-tab adaptive navigation, Arabic RTL / English LTR switching, Dark/Light/System themes.
- 10-step `BotWizardScreen`, `FleetGeneratorScreen` (Gemini prompt templates & blueprint generation), `FleetDetailScreen`, `EditFleetSheet`, `PromptTemplateEditorSheet`, `DashboardScreen`, `AnalyticsLogsScreen`, `SecurityDeveloperScreen`, `SettingsPrivacyScreen`.
- In-app JSON workspace export and account deletion flows.
- Honest infrastructure disclosures (never fabricate `RUNNING`, latency, or worker health).

## 6. Phased Implementation Plan

1. **Firestore Trust Boundary (`firestore.rules`, `firestore.test.js`, `firebase-blueprint.json`)**: Deny direct client writes to authoritative lifecycle states, task statuses/results/metrics, worker assignments, heartbeats, leases, queues, quotas, and `auditLogs`. Add client-intent collections (`agentCommands`) for safe command submission (`START`, `PAUSE`, `RESUME`, `STOP`, `DELETE`, `CANCEL_TASK`). Keep legacy blueprint/template CRUD working.
2. **Independent Backend (`backend/`)**: Build a Cloud Run-compatible Node.js 22 service with zero unnecessary bloat (`node:http`, `node:crypto`, `node:test`, plus optional Firebase Admin SDK adapter via env config), clean module layout (`api`, `auth`, `agents`, `tasks`, `workers`, `queues`, `security`, `audit`, `telemetry`, `config`, `tests`), token verification, RBAC, Zod-style validation, rate limiting, idempotency, health/readiness endpoints, graceful shutdown, and structured JSON logging.
3. **Worker Runtime & Durable Queue**: Implement worker registration/heartbeat, atomic transactional task claiming with execution leases, lease expiration recovery, timeout enforcement, cooperative cancellation, exponential backoff retries, dead-letter queue (`DEAD_LETTER`), idempotent result validation, per-agent concurrency limits, and per-tenant quota accounting.
4. **Memory Security (`CryptoKeystoreHelper.kt`, `BotiRepository.kt`)**: Upgrade to versioned `ENC:v1:<base64>` AES-256-GCM with unique 12-byte IV, AAD bound to `userId|agentId|namespace|key`, safe decryption error handling with zero plaintext fallback, no plaintext logging, and explicit legacy plaintext record detection/migration helper without silently deleting existing data.
5. **Android Integration**: Add `BotiBackendClient` (authenticated HTTPS Bearer token client using `HttpURLConnection`, no third-party bloat, no embedded secrets, strict HTTPS enforcement via `network_security_config.xml`), refactor `BotiRepository` to submit lifecycle commands & enqueue tasks through the backend when configured (and surface honest `BACKEND_UNCONFIGURED` / `PENDING` / `OFFLINE` states instead of fabricating `RUNNING` or `COMPLETED`!), update UI cards to clearly distinguish `requestedState` vs `authoritativeState`, `workerHealth`, `lastHeartbeat`, and `currentTask`.
6. **Tests & CI/CD**: Add comprehensive backend unit/integration/concurrency tests, Firestore emulator negative tests, Android unit/Robolectric tests, root/backend `package.json` + lockfile, GitHub Actions workflows, and all required `docs/engineering/*.md` reports.

## 7. Compatibility & Migration Risks

- Existing Firestore agent documents may lack backend-managed fields (`requestedState`, `assignedWorkerId`, `lastHeartbeatAt`, `currentTaskId`, `leaseExpiresAt`). Models must treat missing fields safely with nullable/default values (`@IgnoreExtraProperties`).
- Existing `memory` documents stored before this change are plaintext (`encryptionVersion == 0` / missing). They must remain readable with a clear `LEGACY_PLAINTEXT` indicator and offer safe opt-in/on-read migration rather than silent deletion.
- Because the backend URL (`BOTI_BACKEND_URL`) is not provisioned in this container yet, the Android client must clearly disclose when the backend control plane is unreachable or unconfigured and never fake successful worker execution.
- Because no `.git` repository exists in this workspace, branch/commit metadata cannot be produced locally and must be recorded accurately as unavailable.
