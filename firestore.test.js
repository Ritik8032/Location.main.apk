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

function validBeacon(ownerId, code, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    ownerId,
    code,
    label: "My Phone",
    lat: 37.7955,
    lng: -122.3937,
    accuracy: 8.5,
    speed: 2.1,
    heading: 180.0,
    sharing: true,
    createdAt: now,
    updatedAt: now,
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

test("Unauthenticated users cannot read or write beacons or recentCodes", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("devices").doc("ST-8492").get());
  await assertFails(unauthDb.collection("devices").get());
  await assertFails(
    unauthDb.collection("devices").doc("ST-8492").set(validBeacon(ALICE_UID, "ST-8492"))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("recentCodes").get()
  );
});

test("Owner can create, update, get, list, and delete own beacon", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = aliceDb.collection("devices").doc("ST-8492");

  await assertSucceeds(ref.set(validBeacon(ALICE_UID, "ST-8492")));
  await assertSucceeds(ref.get());
  await assertSucceeds(
    aliceDb.collection("devices").where("ownerId", "==", ALICE_UID).get()
  );

  // Partial update mirroring Kotlin repository update
  await assertSucceeds(
    ref.update({
      lat: 37.796,
      lng: -122.394,
      accuracy: 5.0,
      speed: 3.4,
      heading: 192.0,
      sharing: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Pause sharing
  await assertSucceeds(
    ref.update({
      sharing: false,
      speed: 0.0,
      updatedAt: new Date(Date.now() - 400),
    })
  );

  await assertSucceeds(ref.delete());
});

test("Another signed-in user can get a beacon by exact code, cannot list/update/delete it", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("devices").doc("ST-8492").set(
      validBeacon(ALICE_UID, "ST-8492")
    );
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertSucceeds(bobDb.collection("devices").doc("ST-8492").get());
  await assertFails(bobDb.collection("devices").get());
  await assertFails(
    bobDb.collection("devices").doc("ST-8492").update({
      sharing: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(bobDb.collection("devices").doc("ST-8492").delete());
});

test("Rejects invalid coordinates, extra ghost fields, mismatched ownerId, immutable mutation, future timestamps", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  // Ghost field (e.g. @DocumentId id or isVerified)
  await assertFails(
    aliceDb.collection("devices").doc("ST-1001").set(
      validBeacon(ALICE_UID, "ST-1001", { id: "ST-1001" })
    )
  );
  // Mismatched owner
  await assertFails(
    aliceDb.collection("devices").doc("ST-1002").set(
      validBeacon(BOB_UID, "ST-1002")
    )
  );
  // Out of bounds latitude
  await assertFails(
    aliceDb.collection("devices").doc("ST-1003").set(
      validBeacon(ALICE_UID, "ST-1003", { lat: 99.0 })
    )
  );
  // Future timestamp
  await assertFails(
    aliceDb.collection("devices").doc("ST-1004").set(
      validBeacon(ALICE_UID, "ST-1004", {
        updatedAt: new Date(Date.now() + 60000),
      })
    )
  );
  // Invalid lowercase code
  await assertFails(
    aliceDb.collection("devices").doc("st-bad1").set(
      validBeacon(ALICE_UID, "st-bad1")
    )
  );
  // Immutable createdAt change
  await assertSucceeds(
    aliceDb.collection("devices").doc("ST-2001").set(validBeacon(ALICE_UID, "ST-2001"))
  );
  await assertFails(
    aliceDb.collection("devices").doc("ST-2001").update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("recentCodes subcollection enforces strict per-user ownership and schema", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);
  const aliceRef = aliceDb.collection("users").doc(ALICE_UID).collection("recentCodes").doc("ST-8492");

  await assertSucceeds(
    aliceRef.set({
      code: "ST-8492",
      label: "Field Unit",
      createdAt: now,
      lastTrackedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("recentCodes").get()
  );
  await assertSucceeds(
    aliceRef.update({
      lastTrackedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user denial
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("recentCodes").doc("ST-8492").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("recentCodes").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("recentCodes").doc("ST-8492").delete()
  );
  // Immutable createdAt violation
  await assertFails(
    aliceRef.update({
      createdAt: new Date(Date.now() - 300),
      lastTrackedAt: new Date(Date.now() - 300),
    })
  );
  await assertSucceeds(aliceRef.delete());
});

test("Permanent device code profile is locked after creation and isolated per user", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);
  const profileRef = aliceDb.collection("users").doc(ALICE_UID).collection("profile").doc("beacon");

  await assertSucceeds(
    profileRef.set({
      ownerId: ALICE_UID,
      deviceCode: "ST-7777",
      label: "My Phone",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Label update allowed while keeping deviceCode unchanged
  await assertSucceeds(
    profileRef.update({
      label: "Primary Phone",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Changing deviceCode must be rejected permanently
  await assertFails(
    profileRef.update({
      deviceCode: "ST-9999",
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Deleting permanent deviceCode profile must be rejected
  await assertFails(profileRef.delete());

  // Cross-user read/write denied
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("profile").doc("beacon").get()
  );
});
