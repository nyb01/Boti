# Runtime Fix Sprint

## Changes in this branch

- Added a Firestore transaction-backed task claim method. It re-reads the candidate and active tasks in a transaction before writing the lease.
- Updated the queue to use the atomic claim method where supported.
- Added an in-memory atomic claim implementation with per-agent serialization for deterministic tests.
- Added concurrency tests for duplicate claims and per-agent concurrency limits.
- Added a separate Node worker entry point using the Google GenAI SDK.
- Added worker-scoped agent retrieval API and worker runtime configuration documentation.

## Verification status

This report does not claim that tests, builds, emulator checks, or a live Gemini execution have run. Those checks must be executed in CI or a configured development environment.

## Known limitations / follow-up

- Firestore active-task query may require a composite index for `userId`, `agentId`, and `status`; deploy the index only after review.
- Queue reaping and all state transitions are not yet converted to Firestore transactions. Atomic claiming is improved, but full queue linearizability is not yet proven.
- Worker shared-secret authentication is transitional; prefer workload identity or per-worker credentials for production.
- Worker process shutdown and hard cancellation need integration testing against the deployed Gemini SDK.
- Android repository operations and direct Firestore paths still require a complete audit before claiming all client bypasses have been removed.
- Memory encryption interoperability between Android and the worker is not yet established.
- No production Firebase rules or infrastructure were deployed.
