const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_wallet_123";
const BOB_UID = "bob_wallet_456";
const CHARLIE_UID = "charlie_789";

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

test("Unauthenticated user cannot read or write wallet, wallets registry, or transfers", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("wallets").get());
  await assertFails(unauthDb.collection("transfers").get());
});

test("Authenticated owner can create and partially update wallet while preserving immutable createdAt", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      balance: 1000,
      activeBitSize: "RSA_80",
      walletAddress: "rsa1_0123456789abcdef",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      balance: 950,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      balance: -10,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Cross-user isolation blocks Bob from reading or updating Alice's wallet", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      balance: 1000,
      activeBitSize: "RSA_80",
      walletAddress: "rsa1_0123456789abcdef",
      createdAt: new Date(Date.now() - 10000),
      updatedAt: new Date(Date.now() - 10000),
    });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      balance: 0,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Public wallets registry allows owner write and signed-in lookup without hijacking", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("wallets").doc("rsa1_alice00000001").set({
      walletAddress: "rsa1_alice00000001",
      ownerUid: ALICE_UID,
      bitSize: "RSA_80",
      n: "12345678901234567890123",
      e: "65537",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob can look up Alice's public wallet to send coins
  await assertSucceeds(bobDb.collection("wallets").doc("rsa1_alice00000001").get());
  await assertSucceeds(bobDb.collection("wallets").get());

  // Bob cannot overwrite Alice's wallet entry
  await assertFails(
    bobDb.collection("wallets").doc("rsa1_alice00000001").update({
      n: "999",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Cloud transfers allow Alice to send to Bob, Bob to claim once, and block Charlie or replay", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = new Date(Date.now() - 5000);

  // Alice creates UNCLAIMED transfer addressed to Bob
  await assertSucceeds(
    aliceDb.collection("transfers").doc("tx_hash_001").set({
      fromUid: ALICE_UID,
      toUid: BOB_UID,
      fromAddress: "rsa1_alice00000001",
      toAddress: "rsa1_bob0000000002",
      amount: 50,
      nonce: "nc_12345678",
      n: "12345678901234567890123",
      e: "65537",
      sig: "98765432109876543210",
      status: "UNCLAIMED",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob's filtered query succeeds; unfiltered query fails
  await assertSucceeds(
    bobDb
      .collection("transfers")
      .where("toUid", "==", BOB_UID)
      .get()
  );
  await assertFails(charlieDb.collection("transfers").get());
  await assertFails(charlieDb.collection("transfers").doc("tx_hash_001").get());

  // Charlie cannot claim Bob's transfer
  await assertFails(
    charlieDb.collection("transfers").doc("tx_hash_001").update({
      status: "CLAIMED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Bob cannot tamper with amount while claiming
  await assertFails(
    bobDb.collection("transfers").doc("tx_hash_001").update({
      status: "CLAIMED",
      amount: 999999,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Bob claims legitimately
  await assertSucceeds(
    bobDb.collection("transfers").doc("tx_hash_001").update({
      status: "CLAIMED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Terminal state lock: Bob cannot re-claim or mutate after CLAIMED
  await assertFails(
    bobDb.collection("transfers").doc("tx_hash_001").update({
      status: "CLAIMED",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("ML-DSA-44 wallet mode, pq1_ public registry, and 3630-char Base45 transfer signatures succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);
  const fakePk = "A".repeat(1968);
  const fakeSig = "B".repeat(3630);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      balance: 1000,
      activeBitSize: "ML_DSA_44",
      walletAddress: "pq1_0123456789abcdef",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    bobDb.collection("wallets").doc("pq1_bob0000000000002").set({
      walletAddress: "pq1_bob0000000000002",
      ownerUid: BOB_UID,
      bitSize: "ML_DSA_44",
      algo: "ML-DSA-44",
      pk: fakePk,
      n: "",
      e: "",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("transfers").doc("pqc_tx_hash_001").set({
      fromUid: ALICE_UID,
      toUid: BOB_UID,
      fromAddress: "pq1_0123456789abcdef",
      toAddress: "pq1_bob0000000000002",
      amount: 75,
      nonce: "pqc_nonce_001",
      algo: "ML-DSA-44",
      pk: fakePk,
      n: "",
      e: "",
      sig: fakeSig,
      status: "UNCLAIMED",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    bobDb.collection("transfers").doc("pqc_tx_hash_001").update({
      status: "CLAIMED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});
