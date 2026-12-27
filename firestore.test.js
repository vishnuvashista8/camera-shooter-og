const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_01";
const BOB_UID = "bob_uid_02";
const CAROL_UID = "carol_uid_03";
const ROOM_ID = "ROOM_LWR49X";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msAgo = 5000) {
  return new Date(Date.now() - msAgo);
}

function futureDate(msAhead = 60000) {
  return new Date(Date.now() + msAhead);
}

function validUserPayload(uid, ts = pastDate(10000)) {
  return {
    userId: uid,
    callsign: "Valkyrie",
    avatarColor: "CYAN",
    preferredWeapon: "PULSE",
    totalKills: 0,
    totalDeaths: 0,
    matchesPlayed: 0,
    matchesWon: 0,
    xp: 0,
    bestScore: 0,
    bestStreak: 0,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validRoomPayload(hostId, ts = pastDate(10000)) {
  return {
    hostId,
    roomCode: "LWR49X",
    roomName: "Cyber Courtyard",
    mode: "SKIRMISH",
    status: "waiting",
    maxPlayers: 4,
    durationSec: 120,
    memberUids: [hostId],
    teamCyanScore: 0,
    teamSolarScore: 0,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validPlayerPayload(uid, roomId = ROOM_ID, ts = pastDate(5000)) {
  return {
    userId: uid,
    roomId,
    callsign: "Valkyrie",
    team: "CYAN",
    weapon: "PULSE",
    avatarColor: "CYAN",
    ready: true,
    alive: true,
    hp: 100,
    shield: 100,
    score: 0,
    kills: 0,
    deaths: 0,
    streak: 0,
    posX: 1.5,
    posY: 0.0,
    posZ: -4.2,
    yawDeg: 15.0,
    pitchDeg: -4.0,
    lastShotMs: 0,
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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write any collection", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID)));
  await assertFails(db.collection("rooms").where("status", "==", "waiting").get());
  await assertFails(db.collection("rooms").doc(ROOM_ID).set(validRoomPayload(ALICE_UID)));
  await assertFails(db.collection("rooms").doc(ROOM_ID).collection("players").get());
  await assertFails(db.collection("rooms").doc(ROOM_ID).collection("events").get());
});

test("User profile: owner CRUD, partial updates, cross-user denial, and timestamp guards", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID))
  );

  // Loadout partial update succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      callsign: "NovaStrike",
      avatarColor: "MAGENTA",
      preferredWeapon: "RAIL",
      updatedAt: pastDate(1000),
    })
  );

  // Stats partial update succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      totalKills: 7,
      totalDeaths: 2,
      matchesPlayed: 1,
      matchesWon: 1,
      xp: 260,
      bestScore: 950,
      bestStreak: 4,
      updatedAt: pastDate(500),
    })
  );

  // Cross-user read & write denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      callsign: "Hijacked",
      updatedAt: pastDate(1000),
    })
  );

  // Reject future timestamp & extra @DocumentId `id` field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      callsign: "TimeTraveler",
      updatedAt: futureDate(),
    })
  );
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      ...validUserPayload(BOB_UID),
      id: BOB_UID,
    })
  );
  // Reject immutable createdAt modification
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: pastDate(100),
      updatedAt: pastDate(100),
    })
  );
});

test("Match history: owner create/list succeeds, update & cross-user access denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  const ref = aliceDb.collection("users").doc(ALICE_UID).collection("matchHistory").doc("m_1");
  await assertSucceeds(
    ref.set({
      roomCode: "SOLO",
      mode: "SOLO_RANGE",
      score: 1240,
      kills: 9,
      deaths: 1,
      accuracyPct: 72,
      bestStreak: 5,
      result: "COMPLETE",
      createdAt: pastDate(2000),
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("matchHistory").get()
  );
  await assertFails(ref.update({ score: 9999 }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("matchHistory").get());
});

test("Room lifecycle: create, waiting query, join, start, score sync, finish lock", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const carolDb = testEnv.authenticatedContext(CAROL_UID).firestore();

  // Host creates room
  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM_ID).set(validRoomPayload(ALICE_UID))
  );

  // Aligned query succeeds; unfiltered query fails
  await assertSucceeds(aliceDb.collection("rooms").where("status", "==", "waiting").get());
  await assertFails(carolDb.collection("rooms").get());

  // Bob joins waiting room
  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM_ID).update({
      memberUids: [ALICE_UID, BOB_UID],
      updatedAt: pastDate(2000),
    })
  );

  // Non-host Bob cannot start match
  await assertFails(
    bobDb.collection("rooms").doc(ROOM_ID).update({
      status: "active",
      startedAt: pastDate(1500),
      updatedAt: pastDate(1500),
    })
  );

  // Host starts match
  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM_ID).update({
      status: "active",
      startedAt: pastDate(1500),
      updatedAt: pastDate(1500),
    })
  );

  // Active member Bob syncs team scores; non-member Carol cannot
  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM_ID).update({
      teamCyanScore: 100,
      teamSolarScore: 200,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    carolDb.collection("rooms").doc(ROOM_ID).update({
      teamCyanScore: 9999,
      teamSolarScore: 0,
      updatedAt: pastDate(1000),
    })
  );

  // Host finishes match
  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM_ID).update({
      status: "finished",
      winnerId: BOB_UID,
      teamCyanScore: 100,
      teamSolarScore: 200,
      updatedAt: pastDate(500),
    })
  );

  // Terminal state lock: no further updates allowed
  await assertFails(
    aliceDb.collection("rooms").doc(ROOM_ID).update({
      teamCyanScore: 999,
      updatedAt: pastDate(100),
    })
  );
});

test("Room players & combat events: member isolation, telemetry updates, append-only events", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const carolDb = testEnv.authenticatedContext(CAROL_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM_ID).set(validRoomPayload(ALICE_UID))
  );
  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM_ID).update({
      memberUids: [ALICE_UID, BOB_UID],
      updatedAt: pastDate(4000),
    })
  );

  // Alice and Bob create their own player docs
  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM_ID).collection("players").doc(ALICE_UID)
      .set(validPlayerPayload(ALICE_UID))
  );
  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM_ID).collection("players").doc(BOB_UID)
      .set(validPlayerPayload(BOB_UID))
  );

  // Bob updates own combat telemetry
  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM_ID).collection("players").doc(BOB_UID).update({
      alive: true,
      hp: 78,
      shield: 40,
      score: 135,
      kills: 1,
      deaths: 0,
      streak: 1,
      posX: 2.1,
      posY: 0.2,
      posZ: -3.5,
      yawDeg: 42.5,
      pitchDeg: -8.0,
      lastShotMs: Date.now(),
      updatedAt: pastDate(500),
    })
  );

  // Invalid HP (>100) rejected
  await assertFails(
    bobDb.collection("rooms").doc(ROOM_ID).collection("players").doc(BOB_UID).update({
      hp: 150,
      updatedAt: pastDate(500),
    })
  );

  // Bob cannot overwrite Alice's player doc
  await assertFails(
    bobDb.collection("rooms").doc(ROOM_ID).collection("players").doc(ALICE_UID).update({
      hp: 0,
      updatedAt: pastDate(500),
    })
  );

  // Non-member Carol cannot list players or events
  await assertFails(carolDb.collection("rooms").doc(ROOM_ID).collection("players").get());
  await assertFails(carolDb.collection("rooms").doc(ROOM_ID).collection("events").get());

  // Member Alice emits SHOT & HIT events
  const eventRef = aliceDb.collection("rooms").doc(ROOM_ID).collection("events").doc("ev_1");
  await assertSucceeds(
    eventRef.set({
      senderId: ALICE_UID,
      targetId: BOB_UID,
      roomId: ROOM_ID,
      type: "HIT",
      weapon: "PULSE",
      damage: 22,
      originX: 0.0,
      originY: 0.0,
      originZ: 0.0,
      dirX: 0.0,
      dirY: 0.0,
      dirZ: -1.0,
      createdAt: pastDate(500),
    })
  );

  // Events are append-only
  await assertFails(eventRef.update({ damage: 100 }));

  // Bob can list events; cannot spoof senderId
  await assertSucceeds(bobDb.collection("rooms").doc(ROOM_ID).collection("events").get());
  await assertFails(
    bobDb.collection("rooms").doc(ROOM_ID).collection("events").doc("ev_spoof").set({
      senderId: ALICE_UID,
      roomId: ROOM_ID,
      type: "SHOT",
      weapon: "RAIL",
      damage: 0,
      originX: 0.0,
      originY: 0.0,
      originZ: 0.0,
      dirX: 0.0,
      dirY: 0.0,
      dirZ: -1.0,
      createdAt: pastDate(500),
    })
  );
});
