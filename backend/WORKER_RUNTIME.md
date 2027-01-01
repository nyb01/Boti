# Boti independent worker runtime

The HTTP control plane and the worker are separate processes. The worker can run on a separate host/container and does not depend on Android remaining open.

## Required environment

Provide `BOTI_BACKEND_URL`, `BOTI_WORKER_SHARED_SECRET`, and `GEMINI_API_KEY`. Firebase Admin credentials/workload identity belong on the backend only. Never commit real credentials.

## Install and run

```bash
cd backend
npm install
npm test
npm run lint
npm start
```

In a separate process/container:

```bash
cd backend
npm run worker
```

Configure `BOTI_STORAGE_MODE=firestore` for durable shared state. The in-memory store is development/test only and is not shared across processes.

## Operational notes

- Worker authentication currently uses a shared worker secret and worker ID header. Use a secret manager and rotate the secret.
- The worker claims tasks through the backend and renews task leases while executing.
- Gemini model availability depends on the configured Google AI project and SDK/API access.
- This implementation does not provide container CPU or memory isolation; those limits must be enforced by the deployment platform.
- Do not deploy until Firestore indexes, IAM, secrets, network policy, and emulator/integration tests are reviewed.
