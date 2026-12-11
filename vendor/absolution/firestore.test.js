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
const CHARLIE_UID = "charlie_789";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validMemoryPayload(ownerUid, memberUids = [ownerUid], overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    ownerId: ownerUid,
    memberUids,
    title: "Prepare Q4 architecture review",
    content: "Draft summary slides and collect feedback from design before Friday.",
    category: "WORK",
    status: "ACTIVE",
    actionableTask: true,
    tags: ["architecture", "review"],
    subtasks: ["Outline key risks", "Share deck link"],
    completedSubtasks: [],
    sharedListName: "Work",
    aiOrganized: true,
    aiNote: "Extracted 2 concrete steps and categorized under Work.",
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

test("Unauthenticated user cannot read or write users, memories, or shared_lists", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("memories").where("memberUids", "array-contains", ALICE_UID).get()
  );
  await assertFails(
    unauthDb.collection("memories").doc("mem_1").set(validMemoryPayload(ALICE_UID))
  );
  await assertFails(
    unauthDb.collection("shared_lists").where("memberUids", "array-contains", ALICE_UID).get()
  );
});

test("User profile is strictly isolated to owner", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      samplesSeeded: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      savedVideos: [
        "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
        "https://www.youtube.com/@mkbhd"
      ],
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Memories: owner create, filtered query, partial update, and security bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  // Valid creates with PHOTOS, YOUTUBE, and WRITINGS categories (mirrors Kotlin MemoryRepository map)
  await assertSucceeds(
    aliceDb.collection("memories").doc("mem_1").set(validMemoryPayload(ALICE_UID, [ALICE_UID], { category: "WRITINGS" }))
  );
  await assertSucceeds(
    aliceDb.collection("memories").doc("mem_yt").set(
      validMemoryPayload(ALICE_UID, [ALICE_UID], {
        category: "YOUTUBE",
        youtubeUrl: "https://www.youtube.com/@mkbhd",
      })
    )
  );
  await assertSucceeds(
    aliceDb.collection("memories").doc("mem_photo").set(
      validMemoryPayload(ALICE_UID, [ALICE_UID], {
        category: "PHOTOS",
        photoUri: "content://media/picker/1001",
      })
    )
  );
  await assertSucceeds(
    aliceDb.collection("memories").doc("mem_video").set(
      validMemoryPayload(ALICE_UID, [ALICE_UID], {
        category: "PHOTOS",
        videoUri: "content://media/picker/2002",
      })
    )
  );

  // Filtered query matching Kotlin observeMemories()
  await assertSucceeds(
    aliceDb.collection("memories").where("memberUids", "array-contains", ALICE_UID).get()
  );

  // Unfiltered list query MUST fail
  await assertFails(aliceDb.collection("memories").get());

  // Partial update preserving createdAt and ownerId
  await assertSucceeds(
    aliceDb.collection("memories").doc("mem_1").update({
      status: "COMPLETED",
      completedSubtasks: ["Outline key risks"],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject @DocumentId 'id' inside document body
  await assertFails(
    aliceDb.collection("memories").doc("mem_bad_id").set(
      validMemoryPayload(ALICE_UID, [ALICE_UID], { id: "mem_bad_id" })
    )
  );

  // Reject shadow/ghost field
  await assertFails(
    aliceDb.collection("memories").doc("mem_ghost").set(
      validMemoryPayload(ALICE_UID, [ALICE_UID], { isVerified: true })
    )
  );

  // Reject future timestamp (> request.time)
  await assertFails(
    aliceDb.collection("memories").doc("mem_future").set(
      validMemoryPayload(ALICE_UID, [ALICE_UID], {
        createdAt: new Date(Date.now() + 60000),
        updatedAt: new Date(Date.now() + 60000),
      })
    )
  );

  // Reject immutable createdAt modification on update
  await assertFails(
    aliceDb.collection("memories").doc("mem_1").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject invalid category enum
  await assertFails(
    aliceDb.collection("memories").doc("mem_1").update({
      category: "INVALID_CAT",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Memories: tiered collaborator permissions & non-member isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();

  await assertSucceeds(
    aliceDb
      .collection("memories")
      .doc("shared_mem_1")
      .set(validMemoryPayload(ALICE_UID, [ALICE_UID, BOB_UID]))
  );

  // Collaborator Bob can read & query
  await assertSucceeds(bobDb.collection("memories").doc("shared_mem_1").get());
  await assertSucceeds(
    bobDb.collection("memories").where("memberUids", "array-contains", BOB_UID).get()
  );

  // Collaborator Bob can toggle status / snooze / complete subtasks
  await assertSucceeds(
    bobDb.collection("memories").doc("shared_mem_1").update({
      status: "SNOOZED",
      snoozedUntilMillis: Date.now() + 3600000,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Collaborator Bob CANNOT hijack ownerId, alter memberUids, rewrite title, or delete
  await assertFails(
    bobDb.collection("memories").doc("shared_mem_1").update({
      title: "Hijacked Title",
      updatedAt: new Date(Date.now() - 400),
    })
  );
  await assertFails(
    bobDb.collection("memories").doc("shared_mem_1").update({
      memberUids: [BOB_UID],
      updatedAt: new Date(Date.now() - 400),
    })
  );
  await assertFails(bobDb.collection("memories").doc("shared_mem_1").delete());

  // Non-member Charlie is completely denied
  await assertFails(charlieDb.collection("memories").doc("shared_mem_1").get());
  await assertFails(
    charlieDb.collection("memories").doc("shared_mem_1").update({
      status: "COMPLETED",
      updatedAt: new Date(Date.now() - 400),
    })
  );
});

test("SharedLists: owner CRUD, filtered list query, and cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("shared_lists").doc("list_home").set({
      ownerId: ALICE_UID,
      memberUids: [ALICE_UID],
      name: "Home",
      description: "Household reminders and errands",
      accentKey: "FOREST",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("shared_lists").where("memberUids", "array-contains", ALICE_UID).get()
  );
  await assertFails(aliceDb.collection("shared_lists").get());

  // Bob cannot read or modify Alice's private list
  await assertFails(bobDb.collection("shared_lists").doc("list_home").get());
  await assertFails(
    bobDb.collection("shared_lists").doc("list_home").update({
      name: "Steal List",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Alice adds Bob as collaborator
  await assertSucceeds(
    aliceDb.collection("shared_lists").doc("list_home").update({
      memberUids: [ALICE_UID, BOB_UID],
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(bobDb.collection("shared_lists").doc("list_home").get());
});

test("PublicUsers: signed-in users can browse directory, owner-only writes enforced", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("public_users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      savedVideosCount: 3,
      statusText: "Collecting anime & design pins",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(bobDb.collection("public_users").get());
  await assertSucceeds(bobDb.collection("public_users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("public_users").get());
  await assertFails(
    bobDb.collection("public_users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("public_users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      samplesSeeded: true,
      createdAt: now,
      updatedAt: now,
    })
  );
});
