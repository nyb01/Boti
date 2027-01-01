# Boti — Build and Test Instructions

## Prerequisites

- **Android**: JDK 21, Gradle wrapper (`./gradlew`)
- **Backend**: Node.js `>= 22.0.0`, npm `>= 10`
- **Firestore Emulator Tests**: Java 21, Node.js 22, `firebase-tools` (`firebase 15.38.1` installed in container)

## Exact Commands

### 1. Backend Syntax Check & Automated Tests

```bash
npm --prefix backend run lint
npm --prefix backend test
```

Expected: all `.mjs` modules pass `node --check` and all test files in `backend/tests/*.test.mjs` pass (unit, API integration, memory crypto, concurrency, lease recovery, DLQ).

### 2. Android Unit & Robolectric Tests + Debug Build

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

Expected: `BUILD SUCCESSFUL`, covering `BotiCoreTest`, `BotiRobolectricTest`, `ExampleUnitTest`, and `ExampleRobolectricTest`.

### 3. Firestore Security Rules Emulator Tests

```bash
npm install --no-audit --no-fund
npm run test:rules
```

Expected: `firebase emulators:exec --only firestore "node --test firestore.test.js"` runs on `127.0.0.1:8085` and verifies all negative and positive rule assertions.

### 4. Secret & Prohibited Pattern Scan

```bash
grep -rnIE 'signInAnonymously|signInWithEmailAndPassword|AIza[0-9A-Za-z_-]{35}|BEGIN PRIVATE KEY|sk-[A-Za-z0-9]{20,}|GEMINI_API_KEY=' app/src/main/ backend/src/ || true
```

Expected: zero matches.

## Known Environment Limitations

- This AI Studio container has no `.git` directory or linked GitHub remote (`fatal: not a git repository`).
- Live Cloud Run backend, Secret Manager keys, and Firestore production rule deployment are intentionally **not** executed without explicit approval.
- Running `npm run test:rules` requires `@firebase/rules-unit-testing` to be installed via `npm install` (network/registry permitting).
