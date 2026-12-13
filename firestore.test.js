const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_driver_123";
const BOB_UID = "bob_responder_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProfilePayload(uid, ts) {
  return {
    userId: uid,
    displayName: "Dr. Karim",
    preferredRole: "DRIVER",
    vehicleLabel: "Amb-102",
    vehicleType: "AMBULANCE",
    radiusKm: 3,
    ttsEnabled: true,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validLaneResponderPayload(uid, ts, activeDuty = true) {
  return {
    userId: uid,
    officerName: "Lane Officer Rafiq",
    postName: "Shahbagh Intersection Lane",
    lat: 23.7389,
    lng: 90.3956,
    activeDuty,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validCorridorPayload(driverId, ts, status = "ACTIVE") {
  return {
    driverId,
    driverName: "Unit 102",
    vehicleLabel: "Dhaka-Metro-CHA-19",
    vehicleType: "AMBULANCE",
    originName: "Farmgate, Dhaka",
    destinationName: "Dhaka Medical College Hospital",
    originLat: 23.7561,
    originLng: 90.3872,
    destLat: 23.7259,
    destLng: 90.3976,
    currentLat: 23.7510,
    currentLng: 90.3910,
    distanceKm: 4.2,
    etaMinutes: 9,
    bengaliAlert: "জরুরি সতর্কতা! ঢাকা মেডিকেল অভিমুখে অ্যাম্বুলেন্স আসছে।",
    roadSummary: "Kazi Nazrul Islam Ave -> Shahbagh",
    routePolyline: "23.7561,90.3872;23.7259,90.3976",
    status,
    createdAt: ts,
    updatedAt: ts,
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

test("Unauthenticated user cannot read or write users, lane_responders, or corridors", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, past))
  );
  await assertFails(
    unauthDb.collection("lane_responders").where("activeDuty", "==", true).get()
  );
  await assertFails(
    unauthDb.collection("lane_responders").doc(BOB_UID).set(validLaneResponderPayload(BOB_UID, past))
  );
  await assertFails(
    unauthDb.collection("corridors").where("status", "==", "ACTIVE").get()
  );
  await assertFails(
    unauthDb.collection("corridors").doc("corr_1").set(validCorridorPayload(ALICE_UID, past))
  );
});

test("OperatorProfile enforces strict per-user isolation and valid schema", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, past))
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredRole: "RESPONDER",
      radiusKm: 5,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Cross-user read/write must fail
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      preferredRole: "DRIVER",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject extra @DocumentId 'id' field or future timestamp
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      ...validProfilePayload(BOB_UID, past),
      id: BOB_UID,
    })
  );
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set(
      validProfilePayload(BOB_UID, new Date(Date.now() + 60000))
    )
  );
});

test("LaneResponder enforces self-write ownership and activeDuty filtered query", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    bobDb.collection("lane_responders").doc(BOB_UID).set(validLaneResponderPayload(BOB_UID, past, true))
  );

  // Driver can query activeDuty lane officers
  await assertSucceeds(
    aliceDb.collection("lane_responders").where("activeDuty", "==", true).get()
  );

  // Unfiltered query on lane_responders must fail
  await assertFails(aliceDb.collection("lane_responders").get());

  // Driver cannot overwrite Bob's lane responder post
  await assertFails(
    aliceDb.collection("lane_responders").doc(BOB_UID).update({
      activeDuty: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Bob can toggle off-duty
  await assertSucceeds(
    bobDb.collection("lane_responders").doc(BOB_UID).update({
      activeDuty: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Once off-duty, Alice cannot read Bob's private responder doc
  await assertFails(aliceDb.collection("lane_responders").doc(BOB_UID).get());
});

test("Driver can create, update telemetry, and complete corridor; terminal state locks updates", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("corridors").doc("corr_1").set(validCorridorPayload(ALICE_UID, past))
  );

  await assertSucceeds(
    aliceDb.collection("corridors").doc("corr_1").update({
      currentLat: 23.7400,
      currentLng: 90.3940,
      distanceKm: 2.1,
      etaMinutes: 5,
      bengaliAlert: "সতর্কতা! অ্যাম্বুলেন্স শাহবাগের কাছাকাছি, ২.১ কিমি দূরে।",
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  await assertFails(
    bobDb.collection("corridors").doc("corr_1").update({
      distanceKm: 0.5,
      updatedAt: new Date(Date.now() - 1500),
    })
  );

  await assertFails(
    aliceDb.collection("corridors").doc("corr_1").update({
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertFails(
    aliceDb.collection("corridors").doc("corr_2").set({
      ...validCorridorPayload(ALICE_UID, past),
      id: "corr_2",
    })
  );

  await assertSucceeds(
    aliceDb.collection("corridors").doc("corr_1").update({
      status: "COMPLETED",
      distanceKm: 0.0,
      etaMinutes: 0,
      bengaliAlert: "জরুরি ট্রিপ সম্পন্ন হয়েছে।",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertFails(
    aliceDb.collection("corridors").doc("corr_1").update({
      distanceKm: 1.0,
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Corridor queries enforce status ACTIVE or driverId ownership; unfiltered query fails", async () => {
  const past = new Date(Date.now() - 10000);
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("corridors").doc("active_1").set(validCorridorPayload(ALICE_UID, past, "ACTIVE"));
    await db.collection("corridors").doc("done_1").set(validCorridorPayload(ALICE_UID, past, "COMPLETED"));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    bobDb.collection("corridors").where("status", "==", "ACTIVE").get()
  );

  await assertSucceeds(
    aliceDb.collection("corridors").where("driverId", "==", ALICE_UID).get()
  );

  await assertFails(bobDb.collection("corridors").doc("done_1").get());
  await assertFails(
    bobDb.collection("corridors").where("driverId", "==", ALICE_UID).get()
  );

  await assertFails(bobDb.collection("corridors").get());
});
