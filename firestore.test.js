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
const ROOM_CODE = "4829103847";
const SAMPLE_HASH = "a".repeat(64);
const SAMPLE_ENC = "v1:AAAAAAAAAAAAAAAA:BBBBBBBBBBBBBBBBBBBBBBBB";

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

test("Unauthenticated users cannot read or write rooms or telemetry", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("rooms").doc(ROOM_CODE).get());
  await assertFails(
    unauthDb.collection("rooms").doc(ROOM_CODE).set({
      passHash: SAMPLE_HASH,
      creatorUid: ALICE_UID,
      memberUids: [ALICE_UID],
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Room creation requires valid 10-digit code and 1 initial member matching auth.uid", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 1000);

  // Invalid non-10-digit room code rejected
  await assertFails(
    aliceDb.collection("rooms").doc("12345").set({
      passHash: SAMPLE_HASH,
      creatorUid: ALICE_UID,
      memberUids: [ALICE_UID],
      createdAt: now,
      updatedAt: now,
    })
  );

  // Valid 10-digit room creation succeeds
  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM_CODE).set({
      passHash: SAMPLE_HASH,
      creatorUid: ALICE_UID,
      memberUids: [ALICE_UID],
      createdAt: now,
      updatedAt: now,
    })
  );

  // Filtered room list succeeds; unfiltered fails
  await assertSucceeds(
    aliceDb.collection("rooms").where("memberUids", "array-contains", ALICE_UID).get()
  );
  await assertFails(aliceDb.collection("rooms").get());
});

test("Strict 2-member cap: 2nd user can join, 3rd user is blocked by rules", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM_CODE).set({
      passHash: SAMPLE_HASH,
      creatorUid: ALICE_UID,
      memberUids: [ALICE_UID],
      createdAt: created,
      updatedAt: created,
    })
  );

  // Bob (2nd member) joins cleanly
  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM_CODE).update({
      memberUids: [ALICE_UID, BOB_UID],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Charlie (3rd member) attempting to join or overwrite is rejected
  await assertFails(
    charlieDb.collection("rooms").doc(ROOM_CODE).update({
      memberUids: [ALICE_UID, BOB_UID, CHARLIE_UID],
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    charlieDb.collection("rooms").doc(ROOM_CODE).update({
      memberUids: [ALICE_UID, CHARLIE_UID],
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Room members can write encrypted live/usage slots and toggle partner sync controls; non-members denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await aliceDb.collection("rooms").doc(ROOM_CODE).set({
    passHash: SAMPLE_HASH,
    creatorUid: ALICE_UID,
    memberUids: [ALICE_UID],
    createdAt: created,
    updatedAt: created,
  });
  await bobDb.collection("rooms").doc(ROOM_CODE).update({
    memberUids: [ALICE_UID, BOB_UID],
    updatedAt: new Date(Date.now() - 3000),
  });

  // Alice writes her encrypted live & usage slots
  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM_CODE).collection("live").doc(ALICE_UID).set({
      uid: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      enc: SAMPLE_ENC,
      updatedAt: new Date(Date.now() - 2000),
    })
  );
  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM_CODE).collection("usage").doc(ALICE_UID).set({
      uid: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      enc: SAMPLE_ENC,
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Bob can query live slots where memberUids contains Bob
  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM_CODE).collection("live")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );

  // Bob can toggle Alice's sync control
  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM_CODE).collection("controls").doc(ALICE_UID).set({
      targetUid: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      syncEnabled: false,
      updatedBy: BOB_UID,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Charlie (non-member) cannot read or write live, usage, or controls
  await assertFails(
    charlieDb.collection("rooms").doc(ROOM_CODE).collection("live").doc(ALICE_UID).get()
  );
  await assertFails(
    charlieDb.collection("rooms").doc(ROOM_CODE).collection("controls").doc(ALICE_UID).set({
      targetUid: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      syncEnabled: true,
      updatedBy: CHARLIE_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Friends by username can connect and view read-only bookshelves without editing", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Alice and Bob claim unique profiles & usernames
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      username: "alice_reader",
      displayName: "Alice",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).set({
      uid: BOB_UID,
      username: "bob_reader",
      displayName: "Bob",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Alice syncs her own bookshelf
  await assertSucceeds(
    aliceDb.collection("bookshelves").doc(ALICE_UID).set({
      ownerUid: ALICE_UID,
      books: [
        {
          id: 1,
          title: "Piranesi",
          author: "Susanna Clarke",
          totalPages: 245,
          currentPage: 245,
          status: "FINISHED",
          shelfTag: "Archive",
          notes: "Done",
          coverTheme: "ASTRONOMY",
        },
      ],
      updatedAt: now,
    })
  );

  // Before friendship is accepted, Bob CANNOT read Alice's bookshelf
  await assertFails(bobDb.collection("bookshelves").doc(ALICE_UID).get());

  // Pair ID sorted lexicographically
  const pairId = `${ALICE_UID}_${BOB_UID}`;

  // Requester cannot force status = ACCEPTED on create
  await assertFails(
    aliceDb.collection("friendships").doc(pairId).set({
      uids: [ALICE_UID, BOB_UID],
      requesterUid: ALICE_UID,
      recipientUid: BOB_UID,
      requesterUsername: "alice_reader",
      recipientUsername: "bob_reader",
      status: "ACCEPTED",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Alice sends PENDING friend request to Bob
  await assertSucceeds(
    aliceDb.collection("friendships").doc(pairId).set({
      uids: [ALICE_UID, BOB_UID],
      requesterUid: ALICE_UID,
      recipientUid: BOB_UID,
      requesterUsername: "alice_reader",
      recipientUsername: "bob_reader",
      status: "PENDING",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Alice (requester) cannot accept her own friend request
  await assertFails(
    aliceDb.collection("friendships").doc(pairId).update({
      status: "ACCEPTED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Still PENDING -> Bob cannot read Alice's bookshelf yet
  await assertFails(bobDb.collection("bookshelves").doc(ALICE_UID).get());

  // Bob accepts the friend request
  await assertSucceeds(
    bobDb.collection("friendships").doc(pairId).update({
      status: "ACCEPTED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Accepted friend Bob CAN read Alice's bookshelf (and Alice can query friendships)
  await assertSucceeds(bobDb.collection("bookshelves").doc(ALICE_UID).get());
  await assertSucceeds(
    bobDb.collection("friendships").where("uids", "array-contains", BOB_UID).get()
  );

  // Owner Alice CAN update her synced bookshelf via .set() overwrite (matching syncMyBookshelf)
  await assertSucceeds(
    aliceDb.collection("bookshelves").doc(ALICE_UID).set({
      ownerUid: ALICE_UID,
      books: [
        {
          id: 1,
          title: "Piranesi",
          author: "Susanna Clarke",
          totalPages: 245,
          currentPage: 245,
          status: "FINISHED",
          shelfTag: "Archive",
          notes: "Done",
          coverTheme: "ASTRONOMY",
        },
        {
          id: 2,
          title: "Exhalation",
          author: "Ted Chiang",
          totalPages: 352,
          currentPage: 84,
          status: "READING",
          shelfTag: "Essays",
          notes: "Great start",
          coverTheme: "CLASSICAL",
        },
      ],
      updatedAt: new Date(Date.now() - 800),
    })
  );

  // Reject Ghost / unexpected fields on friendships & bookshelves
  await assertFails(
    aliceDb.collection("bookshelves").doc(ALICE_UID).set({
      ownerUid: ALICE_UID,
      books: [],
      extraField: "disallowed",
      updatedAt: new Date(Date.now() - 700),
    })
  );

  // CRITICAL: Friend Bob CANNOT edit or delete Alice's bookshelf (strictly read-only)
  await assertFails(
    bobDb.collection("bookshelves").doc(ALICE_UID).update({
      books: [],
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(bobDb.collection("bookshelves").doc(ALICE_UID).delete());

  // Non-friend Charlie CANNOT read Alice's bookshelf or list bookshelves
  await assertFails(charlieDb.collection("bookshelves").doc(ALICE_UID).get());
  await assertFails(charlieDb.collection("bookshelves").get());

  // When Bob unfriends Alice, read access is revoked immediately
  await assertSucceeds(bobDb.collection("friendships").doc(pairId).delete());
  await assertFails(bobDb.collection("bookshelves").doc(ALICE_UID).get());
});

test("Only verified prabhatrsingh16@gmail.com or ahmadhassanhaha1@gmail.com can list all usernames and users or broadcast releases", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const unverifiedDevDb = testEnv.authenticatedContext("dev_unverified", {
    email: "prabhatrsingh16@gmail.com",
    email_verified: false,
  }).firestore();
  const unverifiedCoDevDb = testEnv.authenticatedContext("codev_unverified", {
    email: "ahmadhassanhaha1@gmail.com",
    email_verified: false,
  }).firestore();
  const devDb = testEnv.authenticatedContext("dev_uid", {
    email: "prabhatrsingh16@gmail.com",
    email_verified: true,
  }).firestore();
  const coDevDb = testEnv.authenticatedContext("codev_uid", {
    email: "ahmadhassanhaha1@gmail.com",
    email_verified: true,
  }).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      username: "alice_reader",
      displayName: "Alice",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("usernames").doc("alice_reader").set({
      uid: ALICE_UID,
      username: "alice_reader",
      createdAt: now,
    })
  );

  // Regular user and unverified developers cannot list users/usernames
  await assertFails(aliceDb.collection("users").get());
  await assertFails(aliceDb.collection("usernames").get());
  await assertFails(unverifiedDevDb.collection("users").get());
  await assertFails(unverifiedDevDb.collection("usernames").get());
  await assertFails(unverifiedCoDevDb.collection("users").get());
  await assertFails(unverifiedCoDevDb.collection("usernames").get());

  // Verified prabhatrsingh16@gmail.com and ahmadhassanhaha1@gmail.com CAN list all users and usernames
  await assertSucceeds(devDb.collection("users").get());
  await assertSucceeds(devDb.collection("usernames").get());
  await assertSucceeds(devDb.collection("users").doc(ALICE_UID).get());
  await assertSucceeds(coDevDb.collection("users").get());
  await assertSucceeds(coDevDb.collection("usernames").get());
  await assertSucceeds(coDevDb.collection("users").doc(ALICE_UID).get());

  // Only verified developer accounts can publish app_config/release
  const releasePayload = {
    latestVersionCode: 7,
    latestVersionName: "7",
    releaseNotes: "Update required",
    downloadUrl: "",
    forceUpdate: true,
    databaseStopped: true,
    minSupportedVersionCode: 7,
    forceMessage: "Update required",
    updatedBy: "alice_123",
    updatedAt: now,
  };
  await assertFails(aliceDb.collection("app_config").doc("release").set(releasePayload));
  await assertFails(
    unverifiedDevDb.collection("app_config").doc("release").set({
      ...releasePayload,
      updatedBy: "dev_unverified",
    })
  );
  await assertFails(
    unverifiedCoDevDb.collection("app_config").doc("release").set({
      ...releasePayload,
      updatedBy: "codev_unverified",
    })
  );
  await assertSucceeds(
    devDb.collection("app_config").doc("release").set({
      ...releasePayload,
      updatedBy: "dev_uid",
    })
  );
  await assertSucceeds(
    coDevDb.collection("app_config").doc("release").set({
      ...releasePayload,
      updatedBy: "codev_uid",
    })
  );

  // Popup ad config: verified developers can publish and clear, regular users can only read
  const adPayload = {
    isActive: true,
    adId: "ad_1",
    title: "Special Offer",
    message: "Check out our new book club pick.",
    ctaLabel: "Explore",
    ctaUrl: "https://example.com/offer",
    updatedBy: "dev_uid",
    updatedAt: now,
  };
  await assertFails(
    aliceDb.collection("app_config").doc("popup_ad").set({
      ...adPayload,
      updatedBy: ALICE_UID,
    })
  );
  await assertFails(
    unverifiedDevDb.collection("app_config").doc("popup_ad").set({
      ...adPayload,
      updatedBy: "dev_unverified",
    })
  );
  await assertFails(
    unverifiedCoDevDb.collection("app_config").doc("popup_ad").set({
      ...adPayload,
      updatedBy: "codev_unverified",
    })
  );
  await assertSucceeds(
    devDb.collection("app_config").doc("popup_ad").set(adPayload)
  );
  await assertSucceeds(
    coDevDb.collection("app_config").doc("popup_ad").set({
      ...adPayload,
      updatedBy: "codev_uid",
    })
  );
  await assertSucceeds(aliceDb.collection("app_config").doc("popup_ad").get());

  // Clearing / disabling ad works
  await assertSucceeds(
    coDevDb.collection("app_config").doc("popup_ad").set({
      isActive: false,
      adId: "",
      title: "",
      message: "",
      ctaLabel: "",
      ctaUrl: "",
      updatedBy: "codev_uid",
      updatedAt: now,
    })
  );

  // Regular user cannot update another user's username, but verified developers CAN
  const bobDb = testEnv.authenticatedContext(BOB_UID, {
    email: "bob@example.com",
    email_verified: true,
  }).firestore();
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      username: "alice_hijack",
      updatedAt: now,
    })
  );
  await assertSucceeds(
    devDb.collection("users").doc(ALICE_UID).update({
      username: "alice_renamed",
      updatedAt: now,
    })
  );
  await assertSucceeds(
    devDb.collection("usernames").doc("alice_reader").delete()
  );
  await assertSucceeds(
    devDb.collection("usernames").doc("alice_renamed").set({
      uid: ALICE_UID,
      username: "alice_renamed",
      createdAt: now,
    })
  );

  // Regular user cannot create a profile pre-blocked or unblock themselves
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      uid: BOB_UID,
      username: "bob_reader",
      displayName: "Bob",
      blocked: true,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).set({
      uid: BOB_UID,
      username: "bob_reader",
      displayName: "Bob",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Regular user cannot block or modify blocked on Alice or themselves
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      blocked: true,
      updatedAt: now,
    })
  );
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).update({
      blocked: true,
      updatedAt: now,
    })
  );

  // Verified developer CAN block Alice immediately
  await assertSucceeds(
    devDb.collection("users").doc(ALICE_UID).update({
      blocked: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  const blockedSnap = await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  if (blockedSnap.data()?.blocked !== true) {
    throw new Error("Expected Alice profile blocked === true");
  }

  // Blocked Alice CANNOT unblock herself or mutate her own profile while blocked
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      blocked: false,
      updatedAt: new Date(Date.now() - 200),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      username: "alice_bypass",
      displayName: "Alice Bypass",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Co-developer (ahmadhassanhaha1@gmail.com) CAN unblock Alice
  await assertSucceeds(
    coDevDb.collection("users").doc(ALICE_UID).update({
      blocked: false,
      updatedAt: new Date(Date.now() - 100),
    })
  );
  const unblockedSnap = await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  if (unblockedSnap.data()?.blocked !== false) {
    throw new Error("Expected Alice profile blocked === false after unblock");
  }
});


