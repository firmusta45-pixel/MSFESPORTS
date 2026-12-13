const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_player_1";
const BOB_UID = "bob_player_2";
const ADMIN_UID = "admin_owner_1";
const ADMIN_EMAIL = "msfgamer34@gmail.com";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msAgo = 2000) {
  return new Date(Date.now() - msAgo);
}

function validUserPayload(uid, overrides = {}) {
  const ts = pastDate(5000);
  return {
    userId: uid,
    displayName: "Pro Player",
    email: `${uid}@example.com`,
    phoneNumber: "+91 9876543210",
    gameUid: "MSF_1001",
    walletBalance: 0,
    banned: false,
    joinedCount: 0,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function validTournamentPayload(overrides = {}) {
  const ts = pastDate(5000);
  return {
    game: "BGMI",
    title: "Erangel Squad Rush #101",
    matchTime: "Today, 8:00 PM",
    prizePool: 2000,
    perKill: 25,
    entryFee: 50,
    filledSlots: 0,
    maxSlots: 48,
    roomId: "",
    roomPassword: "",
    status: "open",
    visibility: "public",
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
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

test("Unauthenticated users are denied all reads and writes", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("app_config").doc("public").get());
  await assertFails(unauthDb.collection("tournaments").where("visibility", "==", "public").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID)));
  await assertFails(unauthDb.collection("transactions").where("userId", "==", ALICE_UID).get());
});

test("Email spoofing attack: unverified admin email is rejected", async () => {
  const spoofDb = testEnv
    .authenticatedContext("spoof_uid", { email: ADMIN_EMAIL, email_verified: false })
    .firestore();
  await assertFails(
    spoofDb.collection("tournaments").doc("t_spoof").set(validTournamentPayload())
  );
  await assertFails(spoofDb.collection("users").get());
  await assertFails(spoofDb.collection("app_config").doc("admin_security").get());
});

test("Verified admin can manage app_config, tournaments, users, and approve deposits/withdraws", async () => {
  const adminDb = testEnv
    .authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true })
    .firestore();

  await assertSucceeds(
    adminDb.collection("app_config").doc("public").set({
      appName: "MSF",
      heroTitle: "MSF Esports Arena",
      heroSubtitle: "Win daily tournaments!",
      noticeText: "Instant QR deposits live!",
      adminUpiId: "msf@upi",
      customQrUrl: "",
      supportLink: "https://wa.me/919999999999",
      minDeposit: 10,
      minWithdraw: 50,
      updatedAt: pastDate(1000),
    })
  );

  await assertSucceeds(
    adminDb.collection("app_config").doc("admin_security").set({
      adminPin: "1234",
      updatedAt: pastDate(1000),
    })
  );

  await assertSucceeds(
    adminDb.collection("tournaments").doc("t1").set(validTournamentPayload())
  );

  await assertSucceeds(
    adminDb.collection("tournaments").doc("t1").update({
      roomId: "8845120",
      roomPassword: "MSF99",
      updatedAt: pastDate(500),
    })
  );

  await assertSucceeds(adminDb.collection("users").get());
  await assertSucceeds(adminDb.collection("transactions").get());
});

test("User profile isolation, anti-cheat wallet balance, and ban enforcement", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Alice cannot self-grant wallet balance or banned=true on signup
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID, { walletBalance: 5000 }))
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID, { banned: true }))
  );
  // Ghost field rejected (Shadow Update test)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({ ...validUserPayload(ALICE_UID), isAdmin: true })
  );
  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) }))
  );

  // Valid signup succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID))
  );

  // Alice can edit displayName, phoneNumber & gameUid
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Alice Pro",
      phoneNumber: "+91 9123456789",
      gameUid: "MSF_ALICE99",
      updatedAt: pastDate(1000),
    })
  );

  // Oversized phoneNumber rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      phoneNumber: "1234567890123456789012345",
      updatedAt: pastDate(800),
    })
  );

  // Alice CANNOT increase her own balance or unban herself
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      walletBalance: 9999,
      updatedAt: pastDate(500),
    })
  );

  // Bob CANNOT read or modify Alice's profile (PII isolation)
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({ displayName: "Hacked", updatedAt: pastDate(500) })
  );
});

test("Atomic tournament join batch succeeds and rejects non-atomic slot manipulation", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID, { walletBalance: 200 }));
    await db.collection("tournaments").doc("t1").set(validTournamentPayload({ entryFee: 50 }));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  // Regular user cannot read unfiltered tournaments without visibility filter
  await assertFails(aliceDb.collection("tournaments").get());
  // Filtered Kotlin query succeeds
  await assertSucceeds(aliceDb.collection("tournaments").where("visibility", "==", "public").get());

  // Non-atomic slot increment without entry creation MUST fail
  await assertFails(
    aliceDb.collection("tournaments").doc("t1").update({
      filledSlots: 1,
      updatedAt: pastDate(1000),
    })
  );

  // Atomic batch: debit user wallet, increment tournament slots, create entry + joined_matches + entry tx
  const batch = aliceDb.batch();
  const now = pastDate(1000);
  batch.update(aliceDb.collection("users").doc(ALICE_UID), {
    walletBalance: 150,
    joinedCount: 1,
    updatedAt: now,
  });
  batch.update(aliceDb.collection("tournaments").doc("t1"), {
    filledSlots: 1,
    updatedAt: now,
  });
  batch.set(aliceDb.collection("tournaments").doc("t1").collection("entries").doc(ALICE_UID), {
    userId: ALICE_UID,
    displayName: "Pro Player",
    gameUid: "MSF_1001",
    joinedAt: now,
  });
  batch.set(aliceDb.collection("users").doc(ALICE_UID).collection("joined_matches").doc("t1"), {
    tournamentId: "t1",
    gameUid: "MSF_1001",
    entryFee: 50,
    joinedAt: now,
  });
  batch.set(aliceDb.collection("transactions").doc("tx_entry_1"), {
    userId: ALICE_UID,
    userName: "Pro Player",
    userEmail: `${ALICE_UID}@example.com`,
    type: "entry",
    amount: 50,
    detail: "Joined: Erangel Squad Rush #101",
    status: "approved",
    createdAt: now,
    updatedAt: now,
  });
  await assertSucceeds(batch.commit());

  // User can list their own joined_matches subcollection, Bob cannot
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("joined_matches").get());
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("joined_matches").get());
});

test("Deposit and withdrawal workflow: player cannot self-approve; admin can approve once", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID, { walletBalance: 100 }));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const now = pastDate(1000);

  // Player CANNOT create pre-approved deposit
  await assertFails(
    aliceDb.collection("transactions").doc("dep_cheat").set({
      userId: ALICE_UID,
      userName: "Pro Player",
      userEmail: "alice@example.com",
      type: "deposit",
      amount: 500,
      detail: "UTR: 123456789012",
      status: "approved",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Player submits pending deposit
  await assertSucceeds(
    aliceDb.collection("transactions").doc("dep_1").set({
      userId: ALICE_UID,
      userName: "Pro Player",
      userEmail: "alice@example.com",
      type: "deposit",
      amount: 500,
      detail: "UTR: 123456789012",
      status: "pending",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Player CANNOT approve their own deposit
  await assertFails(
    aliceDb.collection("transactions").doc("dep_1").update({
      status: "approved",
      updatedAt: pastDate(500),
    })
  );

  // Player filtered query succeeds; unfiltered query fails
  await assertSucceeds(aliceDb.collection("transactions").where("userId", "==", ALICE_UID).get());
  await assertFails(aliceDb.collection("transactions").get());

  // Admin approves deposit and credits wallet atomically
  const approveBatch = adminDb.batch();
  approveBatch.update(adminDb.collection("transactions").doc("dep_1"), {
    status: "approved",
    updatedAt: pastDate(500),
  });
  approveBatch.update(adminDb.collection("users").doc(ALICE_UID), {
    walletBalance: 600,
    updatedAt: pastDate(500),
  });
  await assertSucceeds(approveBatch.commit());

  // Terminal state locking: already-approved transaction cannot be modified again
  await assertFails(
    adminDb.collection("transactions").doc("dep_1").update({
      status: "rejected",
      updatedAt: pastDate(200),
    })
  );
});
