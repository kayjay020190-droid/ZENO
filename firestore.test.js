const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_001";
const BOB_UID = "bob_uid_002";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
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

function validProfile(uid, overrides = {}) {
  const ts = new Date(Date.now() - 1000);
  return {
    userId: uid,
    displayName: "Alice",
    email: "alice@example.com",
    preferredProvider: "GEMINI",
    customInstructions: "Keep replies concise.",
    subscriptionTier: "free",
    subscriptionActive: false,
    onboardingCompleted: true,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

test("Unauthenticated users cannot read or write profiles or messages", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID)));
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("messages").get());
});

test("Owner can create, read, and partially update their UserProfile", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const createdAt = new Date(Date.now() - 5000);
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(
      validProfile(ALICE_UID, { createdAt, updatedAt: createdAt })
    )
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredProvider: "OPENAI",
      customInstructions: "Be extra brief.",
      subscriptionTier: "pro",
      subscriptionProductId: "zeno_pro_monthly",
      subscriptionActive: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Profile rejects invalid provider, future timestamp, ghost field, and immutable createdAt change", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set(
      validProfile(ALICE_UID, { preferredProvider: "UNKNOWN_LLM" })
    )
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set(
      validProfile(ALICE_UID, { createdAt: new Date(Date.now() + 60000) })
    )
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set(
      validProfile(ALICE_UID, { ghostField: "nope" })
    )
  );

  const created = new Date(Date.now() - 5000);
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(
      validProfile(ALICE_UID, { createdAt: created, updatedAt: created })
    )
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Cross-user access to profile and messages is strictly denied", async () => {
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertSucceeds(bobDb.collection("users").doc(BOB_UID).set(validProfile(BOB_UID)));
  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).collection("messages").doc("msg_1").set({
      userId: BOB_UID,
      sender: "USER",
      text: "Hello Zeno",
      errorFlag: false,
      createdAt: new Date(Date.now() - 1000),
    })
  );

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).update({ displayName: "Hacked" }));
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("messages").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("messages").doc("msg_1").delete());
});

test("Owner can create, list, and delete messages; rejects updates and @DocumentId key", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const msgCol = aliceDb.collection("users").doc(ALICE_UID).collection("messages");

  await assertSucceeds(
    msgCol.doc("msg_100").set({
      userId: ALICE_UID,
      sender: "NORA",
      text: "Flashlight on.",
      actionLabel: "Flashlight ON",
      actionDetail: "Torch turned on",
      actionType: "toggle_flashlight",
      actionSucceeded: true,
      errorFlag: false,
      createdAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(msgCol.orderBy("createdAt", "asc").get());
  await assertFails(msgCol.doc("msg_100").update({ text: "Tampered" }));
  await assertFails(
    msgCol.doc("msg_bad").set({
      id: "msg_bad",
      userId: ALICE_UID,
      sender: "USER",
      text: "Has forbidden id key",
      errorFlag: false,
      createdAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(msgCol.doc("msg_100").delete());
});
