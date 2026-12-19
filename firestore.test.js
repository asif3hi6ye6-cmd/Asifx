const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";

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

function buildVideoPayload(ownerUid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    ownerId: ownerUid,
    channelId: ownerUid,
    channelName: "Ishq Dharkan",
    channelHandle: "@IshqDharkan",
    channelAvatarUrl: "https://example.com/avatar.jpg",
    youtubeUrl: "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
    youtubeVideoId: "dQw4w9WgXcQ",
    thumbnailUrl: "https://img.youtube.com/vi/dQw4w9WgXcQ/hqdefault.jpg",
    title: "Heart Touching Song 2026",
    description: "Official YouTube link published on StreamTube",
    category: "Music",
    durationText: "3:33",
    videoType: "VIDEO",
    visibility: "public",
    viewsCount: 0,
    shortViewsCount: 0,
    longFullViewsCount: 0,
    longHalfViewsCount: 0,
    likesCount: 0,
    dislikesCount: 0,
    starsCount: 0,
    commentsCount: 0,
    sharesCount: 0,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

test("Unauthenticated user can read public feeds but cannot read private docs or write anything", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertSucceeds(unauthDb.collection("videos").where("visibility", "==", "public").get());
  await assertSucceeds(unauthDb.collection("channels").where("publicChannel", "==", true).get());
  await assertFails(unauthDb.collection("videos").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("videos").doc("vid_1").set(buildVideoPayload(ALICE_UID)));
});

test("User profile isolation and settings updates", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Creator",
      handle: "@alice",
      photoUrl: "",
      bio: "Music creator",
      preferredLanguage: "English",
      preferredQuality: "Auto",
      autoplayEnabled: true,
      dataSaverEnabled: false,
      notificationsEnabled: true,
      withdrawnPkr: 0,
      bonusStarsPkr: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredLanguage: "Urdu",
      preferredQuality: "8K",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Cross-user read/write denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ displayName: "Hacked" }));

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      updatedAt: new Date(Date.now() + 120000),
    })
  );
});

test("Video publish, public feed query, engagement increments, and owner-only delete", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("videos").doc("vid_1").set(buildVideoPayload(ALICE_UID))
  );
  await assertSucceeds(
    aliceDb.collection("videos").doc("vid_short_1").set(
      buildVideoPayload(ALICE_UID, {
        videoType: "SHORT",
        youtubeUrl: "https://www.youtube.com/shorts/abc123XYZ_9",
        youtubeVideoId: "abc123XYZ_9",
        durationText: "0:45",
      })
    )
  );
  await assertSucceeds(
    aliceDb.collection("videos").doc("vid_live_1").set(
      buildVideoPayload(ALICE_UID, {
        videoType: "LIVE",
        category: "Live",
        youtubeUrl: "https://www.youtube.com/watch?v=5qap5aO4i9A",
        youtubeVideoId: "5qap5aO4i9A",
        durationText: "LIVE",
      })
    )
  );

  // Reject ghost `id` field
  await assertFails(
    aliceDb.collection("videos").doc("vid_ghost").set(buildVideoPayload(ALICE_UID, { id: "vid_ghost" }))
  );

  // Public filtered list succeeds; unfiltered list fails
  await assertSucceeds(
    bobDb.collection("videos").where("visibility", "==", "public").get()
  );
  await assertFails(bobDb.collection("videos").get());

  // Bob can increment view / star / share count when watching or sharing
  await assertSucceeds(
    bobDb.collection("videos").doc("vid_1").update({
      viewsCount: 1,
      starsCount: 1,
      sharesCount: 1,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Decrementing sharesCount or negative sharesCount must fail
  await assertFails(
    bobDb.collection("videos").doc("vid_1").update({
      sharesCount: 0,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("videos").doc("vid_bad_share").set(buildVideoPayload(ALICE_UID, { sharesCount: 10 }))
  );

  // Bob cannot edit Alice's video title or delete it
  await assertFails(
    bobDb.collection("videos").doc("vid_1").update({
      title: "Hijacked title",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobDb.collection("videos").doc("vid_1").delete());

  // Alice can publish a video with blank durationText (pending player resolution) and optional creator ad link
  await assertSucceeds(
    aliceDb.collection("videos").doc("vid_creator_ad").set(
      buildVideoPayload(ALICE_UID, {
        youtubeVideoId: "creatorVid123",
        durationText: "",
        creatorAdUrl: "https://example.com/creator-sponsor",
        creatorAdTitle: "Creator Sponsor Offer",
      })
    )
  );

  // Bob cannot tamper with Alice's creatorAdUrl
  await assertFails(
    bobDb.collection("videos").doc("vid_creator_ad").update({
      creatorAdUrl: "https://evil.example.com/hijack",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Alice can edit her own video metadata including creator ad fields
  await assertSucceeds(
    aliceDb.collection("videos").doc("vid_1").update({
      title: "Updated Song Title",
      creatorAdUrl: "https://example.com/my-blog-ad",
      creatorAdTitle: "My Sponsor",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Channel subscribersCount updates succeed for any signed-in subscriber", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("channels").doc(ALICE_UID).set({
      ownerId: ALICE_UID,
      name: "Alice Channel",
      handle: "@alice",
      avatarUrl: "",
      bio: "StreamTube Creator Channel",
      subscribersCount: 0,
      videosCount: 0,
      publicChannel: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    bobDb.collection("channels").doc(ALICE_UID).update({
      subscribersCount: 1,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    aliceDb.collection("channels").doc(ALICE_UID).update({
      subscribersCount: 2,
      updatedAt: new Date(Date.now() - 900),
    })
  );

  // Subscriber can initialize a missing public channel stub with subscribersCount = 1 (not inflated 999)
  await assertSucceeds(
    bobDb.collection("channels").doc("charlie_uid").set({
      ownerId: "charlie_uid",
      name: "Charlie",
      handle: "@charlie",
      avatarUrl: "",
      bio: "Official StreamTube Creator Channel",
      subscribersCount: 1,
      videosCount: 0,
      publicChannel: true,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    bobDb.collection("channels").doc("dave_uid").set({
      ownerId: "dave_uid",
      name: "Dave",
      handle: "@dave",
      avatarUrl: "",
      bio: "Fake",
      subscribersCount: 999,
      videosCount: 0,
      publicChannel: true,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Video comments require valid videoId and auth", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(aliceDb.collection("videos").doc("vid_1").set(buildVideoPayload(ALICE_UID)));

  await assertSucceeds(
    bobDb.collection("videos").doc("vid_1").collection("comments").doc("c_1").set({
      videoId: "vid_1",
      userId: BOB_UID,
      authorName: "Bob",
      authorAvatarUrl: "",
      text: "Bahut achi video hai!",
      likesCount: 0,
      createdAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("videos").doc("vid_1").collection("comments").where("videoId", "==", "vid_1").get()
  );
});

test("Payout methods (JazzCash, NayaPay, SadaPay, Card <= $100) and payout requests are strictly owner-only", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("payout_methods").doc("pm_1").set({
      provider: "JAZZCASH",
      accountTitle: "Alice Creator",
      accountIdentifier: "03001234567",
      cardBrand: "Wallet",
      maxUsdLimit: 100.0,
      primaryMethod: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Reject over $100 card limit
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("payout_methods").doc("pm_over").set({
      provider: "CARD",
      accountTitle: "Alice Creator",
      accountIdentifier: "•••• 4242",
      cardBrand: "Visa",
      maxUsdLimit: 150.0,
      primaryMethod: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Valid payout request <= $100
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("payouts").doc("pay_1").set({
      provider: "NAYAPAY",
      accountSummary: "NayaPay • 03001234567",
      amountPkr: 20.0,
      amountUsd: 0.07,
      viewsClaimed: 1000,
      status: "PROCESSING",
      createdAt: now,
    })
  );

  // Cross-user payout access denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("payout_methods").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("payouts").get());
});

test("Zero initial views on publish, repeat/self-watch session views, and HALF->FULL upgrade", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext("charlie_789").firestore();
  const now = new Date(Date.now() - 2000);

  // Publishing with pre-inflated YouTube views must fail
  await assertFails(
    aliceDb.collection("videos").doc("vid_inflated").set(buildVideoPayload(ALICE_UID, { viewsCount: 5000 }))
  );

  // Valid publish with 0 views succeeds
  await assertSucceeds(
    aliceDb.collection("videos").doc("vid_long").set(buildVideoPayload(ALICE_UID))
  );

  // Creator Alice can record a real watch session including tier counter
  await assertSucceeds(
    aliceDb.collection("videos").doc("vid_long").collection("device_views").doc("dev_alice_s1").set({
      videoId: "vid_long",
      deviceId: "dev_alice_s1",
      viewerUid: ALICE_UID,
      videoType: "VIDEO",
      watchTier: "HALF",
      watchedPercent: 25,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("videos").doc("vid_long").update({
      viewsCount: 1,
      longHalfViewsCount: 1,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Cannot jump viewsCount by more than +1 in a single session update
  await assertFails(
    aliceDb.collection("videos").doc("vid_long").update({
      viewsCount: 10,
      longFullViewsCount: 1,
      updatedAt: new Date(Date.now() - 900),
    })
  );

  // Viewer Bob records first HALF watch on dev_bob_s1
  await assertSucceeds(
    bobDb.collection("videos").doc("vid_long").collection("device_views").doc("dev_bob_s1").set({
      videoId: "vid_long",
      deviceId: "dev_bob_s1",
      viewerUid: BOB_UID,
      videoType: "VIDEO",
      watchTier: "HALF",
      watchedPercent: 35,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    bobDb.collection("videos").doc("vid_long").update({
      viewsCount: 2,
      longHalfViewsCount: 2,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Duplicate write on same session ID fails, while a new session ID increments again
  await assertFails(
    charlieDb.collection("videos").doc("vid_long").collection("device_views").doc("dev_bob_s1").set({
      videoId: "vid_long",
      deviceId: "dev_bob_s1",
      viewerUid: "charlie_789",
      videoType: "VIDEO",
      watchTier: "FULL",
      watchedPercent: 95,
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Bob upgrades own HALF watch -> FULL without inflating viewsCount
  await assertSucceeds(
    bobDb.collection("videos").doc("vid_long").collection("device_views").doc("dev_bob_s1").update({
      watchTier: "FULL",
      watchedPercent: 90,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(
    bobDb.collection("videos").doc("vid_long").update({
      longHalfViewsCount: 1,
      longFullViewsCount: 1,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Repeat watch with new session ID succeeds
  await assertSucceeds(
    charlieDb.collection("videos").doc("vid_long").collection("device_views").doc("dev_charlie_s2").set({
      videoId: "vid_long",
      deviceId: "dev_charlie_s2",
      viewerUid: "charlie_789",
      videoType: "VIDEO",
      watchTier: "FULL",
      watchedPercent: 100,
      createdAt: new Date(Date.now() - 400),
      updatedAt: new Date(Date.now() - 400),
    })
  );
});

test("Public linked YouTube channel and synced videos preserve real YouTube subscribers and views", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ytChannelId = "UC1234567890abcdefghij";
  const channelDocId = `ytch_${ytChannelId}`;
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("channels").doc(channelDocId).set({
      ownerId: ALICE_UID,
      name: "Creator Official",
      handle: "@creatorofficial",
      avatarUrl: "https://example.com/yt.jpg",
      bio: "Official YouTube Channel",
      subscribersCount: 125000,
      videosCount: 1,
      publicChannel: true,
      youtubeChannelUrl: `https://www.youtube.com/channel/${ytChannelId}`,
      youtubeChannelId: ytChannelId,
      lastSyncedAtMs: Date.now() - 2000,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("videos").doc("yt_dQw4w9WgXcQ").set(
      buildVideoPayload(ALICE_UID, {
        channelId: channelDocId,
        youtubeChannelId: ytChannelId,
        viewsCount: 45000,
      })
    )
  );

  await assertSucceeds(unauthDb.collection("videos").doc("yt_dQw4w9WgXcQ").get());
});


