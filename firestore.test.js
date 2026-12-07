const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "admin_official";
const ADMIN_EMAIL = "smartprintableofficial@gmail.com";
const ALICE_UID = "student_alice";
const BOB_UID = "student_bob";
const DEVICE_HASH = "a".repeat(64);
const FAKE_SCREENSHOT_B64 = "A".repeat(300);

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validUserPayload(uid, email = "alice@gmail.com") {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    email,
    displayName: "Alice Student",
    freeConversionsLeft: 2,
    totalConversions: 0,
    premiumUntilMs: 0,
    createdAt: now,
    updatedAt: now,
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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write any collection", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID)));
  await assertFails(db.collection("appConfig").doc("pricing").get());
  await assertFails(db.collection("paymentRequests").get());
});

test("Student account creation enforces exactly 2 free conversions and zero premium", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@gmail.com",
    email_verified: true,
  }).firestore();

  // Attempt to hack 99 free conversions -> MUST FAIL
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      ...validUserPayload(ALICE_UID),
      freeConversionsLeft: 99,
    })
  );

  // Attempt to hack self-Premium on signup -> MUST FAIL
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      ...validUserPayload(ALICE_UID),
      premiumUntilMs: Date.now() + 86400000 * 30,
    })
  );

  // Valid creation -> SUCCEEDS
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID))
  );
});

test("Student can consume 1 free credit at a time, cannot hack quota or delete profile", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@gmail.com",
    email_verified: true,
  }).firestore();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID))
  );

  // Consume 1st free conversion (2 -> 1) -> SUCCEEDS
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      freeConversionsLeft: 1,
      totalConversions: 1,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Attempt to refill free conversions back to 2 -> MUST FAIL
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      freeConversionsLeft: 2,
      totalConversions: 2,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Attempt to grant self Premium -> MUST FAIL
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      premiumUntilMs: Date.now() + 86400000 * 30,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Consume 2nd free conversion (1 -> 0) -> SUCCEEDS
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      freeConversionsLeft: 0,
      totalConversions: 2,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Attempt 3rd conversion when freeConversionsLeft == 0 & not Premium -> MUST FAIL
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      freeConversionsLeft: -1,
      totalConversions: 3,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      totalConversions: 3,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Attempt to delete own user doc to reset free quota -> MUST FAIL
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).delete());
});

test("Cross-user PII isolation and spoofed unverified admin email denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@gmail.com",
    email_verified: true,
  }).firestore();
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID))
  );

  // Bob cannot read Alice's profile or list users
  const bobDb = testEnv.authenticatedContext(BOB_UID, {
    email: "bob@gmail.com",
    email_verified: true,
  }).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").get());

  // Spoofed admin email with email_verified: false -> MUST FAIL
  const spoofDb = testEnv.authenticatedContext("spoof_uid", {
    email: ADMIN_EMAIL,
    email_verified: false,
  }).firestore();
  await assertFails(spoofDb.collection("users").get());
  await assertFails(
    spoofDb.collection("users").doc(ALICE_UID).update({
      premiumUntilMs: Date.now() + 86400000 * 30,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Screenshot-only payment submission, student isolation, and verified Admin approval", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@gmail.com",
    email_verified: true,
  }).firestore();
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID))
  );

  const now = new Date(Date.now() - 1500);
  const payPayload = {
    userId: ALICE_UID,
    userEmail: "alice@gmail.com",
    userName: "Alice Student",
    amountInr: 25,
    durationDays: 30,
    proofImageBase64: FAKE_SCREENSHOT_B64,
    status: "pending",
    createdAt: now,
    updatedAt: now,
  };

  // Student cannot submit already-approved payment -> MUST FAIL
  await assertFails(
    aliceDb.collection("paymentRequests").doc("req_hack").set({
      ...payPayload,
      status: "approved",
    })
  );

  // Valid screenshot-only pending payment -> SUCCEEDS
  await assertSucceeds(
    aliceDb.collection("paymentRequests").doc("req_1").set(payPayload)
  );

  // Student can query their own paymentRequests (aligned with Kotlin .whereEqualTo("userId", uid))
  await assertSucceeds(
    aliceDb.collection("paymentRequests").where("userId", "==", ALICE_UID).get()
  );

  // Student cannot run unfiltered list on paymentRequests or approve their own request
  await assertFails(aliceDb.collection("paymentRequests").get());
  await assertFails(
    aliceDb.collection("paymentRequests").doc("req_1").update({
      status: "approved",
      decidedAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Verified Admin can list all requests, approve payment, and grant 30 days Premium
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();

  await assertSucceeds(adminDb.collection("paymentRequests").get());
  await assertSucceeds(
    adminDb.collection("paymentRequests").doc("req_1").update({
      status: "approved",
      decidedAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  const futurePremiumMs = Date.now() + 86400000 * 30;
  await assertSucceeds(
    adminDb.collection("users").doc(ALICE_UID).update({
      premiumUntilMs: futurePremiumMs,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Now Alice is Premium and can log unlimited conversions without reducing free quota
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      totalConversions: 1,
      updatedAt: new Date(Date.now() - 400),
    })
  );
});

test("Only verified Admin can update live pricing & QR config; all signed-in users can read it", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@gmail.com",
    email_verified: true,
  }).firestore();

  const cfg = {
    upiId: "6000309468@superyes",
    payeeName: "Smart Printable",
    priceInr: 25,
    originalPriceInr: 199,
    durationDays: 30,
    freePageLimit: 100,
    premiumPageLimit: 600,
    supportEmail: "smartprintableofficial@gmail.com",
    updatedAt: new Date(Date.now() - 1000),
  };

  await assertFails(aliceDb.collection("appConfig").doc("pricing").set(cfg));
  await assertSucceeds(adminDb.collection("appConfig").doc("pricing").set(cfg));
  await assertSucceeds(aliceDb.collection("appConfig").doc("pricing").get());
});

test("Device anti-abuse quota monotonically increments up to 2, blocks reset/delete, and stops multi-Gmail farming", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@gmail.com",
    email_verified: true,
  }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, {
    email: "bob@gmail.com",
    email_verified: true,
  }).firestore();

  const now = new Date(Date.now() - 1000);
  // First Gmail creates device record with 1 free conversion used -> SUCCEEDS
  await assertSucceeds(
    aliceDb.collection("devices").doc(DEVICE_HASH).set({
      deviceHash: DEVICE_HASH,
      freeConversionsUsed: 1,
      firstUid: ALICE_UID,
      lastUid: ALICE_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Second free conversion (1 -> 2) -> SUCCEEDS
  await assertSucceeds(
    aliceDb.collection("devices").doc(DEVICE_HASH).update({
      freeConversionsUsed: 2,
      lastUid: ALICE_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Another Gmail on the same phone can read the device quota (sees 2 used),
  // CANNOT increment beyond 2, CANNOT reset back to 0, CANNOT delete device doc!
  await assertSucceeds(bobDb.collection("devices").doc(DEVICE_HASH).get());
  await assertFails(
    bobDb.collection("devices").doc(DEVICE_HASH).update({
      freeConversionsUsed: 3,
      lastUid: BOB_UID,
      updatedAt: new Date(Date.now() - 300),
    })
  );
  await assertFails(
    bobDb.collection("devices").doc(DEVICE_HASH).update({
      freeConversionsUsed: 0,
      lastUid: BOB_UID,
      updatedAt: new Date(Date.now() - 300),
    })
  );
  await assertFails(bobDb.collection("devices").doc(DEVICE_HASH).delete());
  await assertFails(bobDb.collection("devices").get());
});
