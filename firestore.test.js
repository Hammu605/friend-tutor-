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

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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

function validProfile(uid, ts) {
  return {
    userId: uid,
    displayName: "Alice Learner",
    email: "alice@example.com",
    level: "B1",
    dailyGoalMinutes: 15,
    preferredVoice: "Kore",
    streakCount: 3,
    totalMinutes: 45,
    totalWords: 12,
    todayMinutes: 10,
    lastPracticeDate: "2026-12-21",
    createdAt: ts,
    updatedAt: ts,
  };
}

function validVocab(uid, ts) {
  return {
    userId: uid,
    word: "serendipity",
    phonetic: "/ˌsɛr.ənˈdɪp.ɪ.ti/",
    partOfSpeech: "noun",
    definition: "Finding something valuable or pleasant by chance.",
    example: "Meeting my English mentor at the cafe was pure serendipity.",
    source: "daily",
    status: "learning",
    createdAt: ts,
    updatedAt: ts,
  };
}

function validSession(uid, ts) {
  return {
    userId: uid,
    mode: "voice",
    title: "Coffee Shop Small Talk",
    summary: "Practiced ordering drinks and making polite small talk.",
    transcript: "Tutor: Hello! Learner: Hi, I would like a latte.",
    feedback: "Natural phrasing and warm intonation.",
    durationSeconds: 180,
    score: 88,
    createdAt: ts,
    updatedAt: ts,
  };
}

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 2000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID, ts)));
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("vocab").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("sessions").get());
});

test("Owner can create, read, and partially update profile; invalid payloads fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const updated = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID, created))
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());

  // Listing /users root is forbidden to protect PII
  await assertFails(aliceDb.collection("users").get());

  // Partial update allowed
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      level: "B2",
      preferredVoice: "Aoede",
      dailyGoalMinutes: 20,
      updatedAt: updated,
    })
  );

  // Reject ghost field / shadow update
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: updated,
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: updated,
      updatedAt: updated,
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      dailyGoalMinutes: 25,
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Owner can CRUD vocab cards and list empty/populated subcollection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const updated = new Date(Date.now() - 1000);

  // Empty subcollection list succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("vocab").get()
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("vocab").doc("word_1").set(validVocab(ALICE_UID, created))
  );

  // Matches Kotlin repository partial update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("vocab").doc("word_1").update({
      status: "mastered",
      updatedAt: updated,
    })
  );

  // Reject @DocumentId 'id' inside map payload
  const withId = { ...validVocab(ALICE_UID, created), id: "word_2" };
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("vocab").doc("word_2").set(withId)
  );

  // Reject invalid status enum
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("vocab").doc("word_1").update({
      status: "MASTERED",
      updatedAt: updated,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("vocab").doc("word_1").delete()
  );
});

test("Owner can create, list, and delete practice sessions", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("sessions").doc("sess_1").set(validSession(ALICE_UID, created))
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("sessions").orderBy("createdAt", "desc").get()
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("sessions").doc("sess_1").delete()
  );
});

test("Cross-user access is strictly denied across profile, vocab, and sessions", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const adminDb = context.firestore();
    const ts = new Date(Date.now() - 10000);
    await adminDb.collection("users").doc(BOB_UID).set(validProfile(BOB_UID, ts));
    await adminDb.collection("users").doc(BOB_UID).collection("vocab").doc("w1").set(validVocab(BOB_UID, ts));
    await adminDb.collection("users").doc(BOB_UID).collection("sessions").doc("s1").set(validSession(BOB_UID, ts));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = new Date(Date.now() - 1000);

  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).update({ displayName: "Hacked", updatedAt: ts }));
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("vocab").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("vocab").doc("w1").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("sessions").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("sessions").doc("s1").delete());
});
