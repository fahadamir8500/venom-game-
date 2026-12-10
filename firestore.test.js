const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_101";
const BOB_UID = "bob_uid_202";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProfile(uid, now = new Date(Date.now() - 2000)) {
  return {
    userId: uid,
    displayName: "ViperAce",
    totalGames: 1,
    bestScore: 500,
    highestLength: 24,
    totalCoins: 120,
    totalVictories: 0,
    unlockedSkins: ["emerald_viper"],
    unlockedEyes: ["classic_reptile"],
    unlockedAccessories: ["none"],
    unlockedTrails: ["standard_spark"],
    equippedSkin: "emerald_viper",
    equippedEye: "classic_reptile",
    equippedAccessory: "none",
    equippedTrail: "standard_spark",
    createdAt: now,
    updatedAt: now,
  };
}

function validRoom(hostId, visibility = "private", now = new Date(Date.now() - 2000)) {
  return {
    roomCode: "A7K9M2",
    hostId,
    arenaId: "neon",
    mode: visibility === "private" ? "private_room" : "multiplayer_battle",
    visibility,
    status: "waiting",
    maxPlayers: 6,
    memberUids: [hostId],
    matchDurationSec: 120,
    createdAt: now,
    updatedAt: now,
  };
}

function validRoomPlayer(uid, roomId, visibility, memberUids, now = new Date(Date.now() - 2000)) {
  return {
    userId: uid,
    roomId,
    visibility,
    memberUids,
    displayName: "ViperAce",
    skinId: "emerald_viper",
    eyeId: "classic_reptile",
    accessoryId: "none",
    trailId: "standard_spark",
    ready: true,
    alive: true,
    boosting: false,
    posX: 12.5,
    posZ: -8.2,
    angle: 1.25,
    length: 14,
    score: 210,
    kills: 1,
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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user: denied access to users, leaderboard, and rooms", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID)));
  await assertFails(unauth.collection("leaderboard").where("visibility", "==", "public").get());
  await assertFails(unauth.collection("rooms").doc("A7K9M2").get());
});

test("UserProfile: owner create, partial update, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const t0 = new Date(Date.now() - 10000);

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID, t0)));

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      totalCoins: 250,
      bestScore: 950,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user read/write blocked
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ totalCoins: 99999, updatedAt: new Date(Date.now() - 500) }));
});

test("Leaderboard: public query succeeds, unfiltered query fails, owner-only writes", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const t0 = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("leaderboard").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "ViperAce",
      visibility: "public",
      bestScore: 1400,
      highestLength: 55,
      totalVictories: 3,
      equippedSkin: "emerald_viper",
      createdAt: t0,
      updatedAt: t0,
    })
  );

  // Filtered query matching rule succeeds
  await assertSucceeds(
    bobDb.collection("leaderboard").where("visibility", "==", "public").get()
  );

  // Unfiltered list fails
  await assertFails(bobDb.collection("leaderboard").get());

  // Cross-user overwrite fails
  await assertFails(
    bobDb.collection("leaderboard").doc(ALICE_UID).update({
      bestScore: 1,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Multiplayer Rooms & RoomPlayers: create, join, live sync, start, finish, and unauthorized blocks", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const t0 = new Date(Date.now() - 10000);

  await assertSucceeds(aliceDb.collection("rooms").doc("A7K9M2").set(validRoom(ALICE_UID, "private", t0)));
  await assertSucceeds(
    aliceDb.collection("rooms").doc("A7K9M2").collection("players").doc(ALICE_UID)
      .set(validRoomPlayer(ALICE_UID, "A7K9M2", "private", [ALICE_UID], t0))
  );

  // Bob joins private room by code
  await assertSucceeds(
    bobDb.collection("rooms").doc("A7K9M2").update({
      memberUids: [ALICE_UID, BOB_UID],
      updatedAt: new Date(Date.now() - 3000),
    })
  );

  // Bob creates his own player state doc
  await assertSucceeds(
    bobDb.collection("rooms").doc("A7K9M2").collection("players").doc(BOB_UID)
      .set(validRoomPlayer(BOB_UID, "A7K9M2", "private", [ALICE_UID, BOB_UID], t0))
  );

  // Alice updates her player doc with updated memberUids and movement
  await assertSucceeds(
    aliceDb.collection("rooms").doc("A7K9M2").collection("players").doc(ALICE_UID).update({
      memberUids: [ALICE_UID, BOB_UID],
      posX: 22.0,
      posZ: 14.0,
      score: 340,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Bob queries players in private room (aligned with rule)
  await assertSucceeds(
    bobDb.collection("rooms").doc("A7K9M2").collection("players")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );

  // Bob cannot overwrite Alice's player doc
  await assertFails(
    bobDb.collection("rooms").doc("A7K9M2").collection("players").doc(ALICE_UID).update({
      alive: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Non-host Bob cannot start the match
  await assertFails(
    bobDb.collection("rooms").doc("A7K9M2").update({
      status: "playing",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Host Alice starts & finishes match, then terminal state locks further updates
  await assertSucceeds(
    aliceDb.collection("rooms").doc("A7K9M2").update({
      status: "playing",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    aliceDb.collection("rooms").doc("A7K9M2").update({
      status: "finished",
      winnerUid: ALICE_UID,
      winnerName: "ViperAce",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("rooms").doc("A7K9M2").update({
      status: "playing",
      updatedAt: new Date(Date.now() - 200),
    })
  );
});
