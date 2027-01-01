const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProfile(uid) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    displayName: "أحمد المشترك",
    email: "ahmed@example.com",
    plan: "PRO",
    monthlyBotQuota: 5000000,
    totalBotsGenerated: 1250000,
    defaultRegion: "ME_CENTRAL",
    createdAt: now,
    updatedAt: now,
  };
}

function validFleet(uid) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    name: "أسطول خدمة العملاء",
    description: "بوتات دعم فني مؤتمتة للاستجابة الفورية",
    category: "SUPPORT",
    prefix: "CS-BOT",
    targetCount: 1000000,
    status: "ACTIVE",
    region: "ME_CENTRAL",
    responseTone: "PROFESSIONAL",
    systemPrompt: "أنت مساعد خدمة عملاء احترافي باللغة العربية.",
    rateLimitPerMin: 1200,
    concurrency: 120,
    timeoutSeconds: 15,
    seed: 424242,
    successRate: 99.4,
    avgLatencyMs: 142,
    tasksCompleted: 842100,
    errorCount: 512,
    personaTags: ["عربي", "دعم فني", "سريع"],
    createdAt: now,
    updatedAt: now,
  };
}

function validLog(uid, fleetId = "fleet_1") {
  return {
    userId: uid,
    fleetId,
    fleetName: "أسطول خدمة العملاء",
    action: "CREATED",
    summary: "تم إنشاء أسطول يضم 1,000,000 بوت",
    createdAt: new Date(Date.now() - 1000),
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("botFleets").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("botFleets")
      .doc("fleet_1")
      .set(validFleet(ALICE_UID))
  );
});

test("Owner can manage profile, fleets, status toggle, settings update, and logs", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID))
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());

  // Create bot fleet (no @DocumentId `id` field)
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("botFleets")
      .doc("fleet_1")
      .set(validFleet(ALICE_UID))
  );

  // List own fleets (works on user-scoped subcollection)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("botFleets").get()
  );

  // Toggle status ACTIVE -> PAUSED
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("botFleets")
      .doc("fleet_1")
      .update({
        status: "PAUSED",
        updatedAt: new Date(Date.now() - 500),
      })
  );

  // Edit settings
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("botFleets")
      .doc("fleet_1")
      .update({
        name: "أسطول الدعم المطور",
        targetCount: 2500000,
        rateLimitPerMin: 2400,
        concurrency: 250,
        updatedAt: new Date(Date.now() - 200),
      })
  );

  // Create and list activity log
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("fleetLogs")
      .doc("log_1")
      .set(validLog(ALICE_UID))
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("fleetLogs").get()
  );
});

test("Cross-user isolation blocks Alice from reading or writing Bob's data", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(BOB_UID).set(validProfile(BOB_UID));
    await db
      .collection("users")
      .doc(BOB_UID)
      .collection("botFleets")
      .doc("bob_fleet")
      .set(validFleet(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("botFleets").get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("botFleets")
      .doc("bob_fleet")
      .update({ status: "PAUSED", updatedAt: new Date(Date.now() - 500) })
  );
});

test("Rules reject shadow fields, @DocumentId id field, invalid status, future timestamp, and immutable edits", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("botFleets")
      .doc("fleet_1")
      .set(validFleet(ALICE_UID))
  );

  // Reject extra ghost field
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("botFleets")
      .doc("fleet_bad_1")
      .set({ ...validFleet(ALICE_UID), isAdmin: true })
  );

  // Reject redundant `id` field
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("botFleets")
      .doc("fleet_bad_2")
      .set({ ...validFleet(ALICE_UID), id: "fleet_bad_2" })
  );

  // Reject invalid status
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("botFleets")
      .doc("fleet_1")
      .update({ status: "DELETED", updatedAt: new Date(Date.now() - 500) })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("botFleets")
      .doc("fleet_1")
      .update({ status: "PAUSED", updatedAt: new Date(Date.now() + 60000) })
  );

  // Reject immutable createdAt modification
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("botFleets")
      .doc("fleet_1")
      .update({
        createdAt: new Date(Date.now() - 100),
        updatedAt: new Date(Date.now() - 100),
      })
  );

  // Reject log update (append-only)
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("fleetLogs")
      .doc("log_1")
      .set(validLog(ALICE_UID))
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("fleetLogs")
      .doc("log_1")
      .update({ summary: "tampered" })
  );
});
