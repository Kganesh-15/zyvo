const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");
const crypto = require("node:crypto");
const { DatabaseSync } = require("node:sqlite");
const { after, before, test } = require("node:test");
const assert = require("node:assert/strict");
const { createZyvoServer } = require("../server");
const { openDatabase } = require("../database");
const nativeFetch = global.fetch;

const temporaryDirectory = fs.mkdtempSync(path.join(os.tmpdir(), "zyvo-api-test-"));
const secret = "test-only-session-secret-with-more-than-32-bytes";
let server;
let baseUrl;
let spotifyTokenRequests = 0;
let spotifySearchRequests = 0;

test("existing post databases gain category columns safely", () => {
  const databasePath = path.join(temporaryDirectory, "legacy.sqlite");
  const legacyDatabase = new DatabaseSync(databasePath);
  legacyDatabase.exec(`
    CREATE TABLE users (
      id TEXT PRIMARY KEY,
      username TEXT NOT NULL,
      email TEXT NOT NULL,
      display_name TEXT NOT NULL,
      password_hash TEXT NOT NULL,
      password_salt TEXT NOT NULL,
      bio TEXT NOT NULL DEFAULT '',
      avatar_url TEXT,
      created_at TEXT NOT NULL
    );
    CREATE TABLE posts (
      id TEXT PRIMARY KEY,
      author_id TEXT NOT NULL,
      content_type TEXT NOT NULL,
      body TEXT NOT NULL DEFAULT '',
      media_url TEXT,
      created_at TEXT NOT NULL
    );
    CREATE TABLE courses (
      id TEXT PRIMARY KEY,
      creator_id TEXT NOT NULL,
      title TEXT NOT NULL,
      description TEXT NOT NULL DEFAULT '',
      media_url TEXT,
      created_at TEXT NOT NULL
    );
    CREATE TABLE jobs (
      id TEXT PRIMARY KEY,
      employer_id TEXT NOT NULL,
      title TEXT NOT NULL,
      company TEXT NOT NULL,
      location TEXT NOT NULL DEFAULT '',
      description TEXT NOT NULL,
      created_at TEXT NOT NULL
    );
  `);
  legacyDatabase.close();

  const migratedDatabase = openDatabase(databasePath);
  const columns = new Set(migratedDatabase.prepare("PRAGMA table_info(posts)").all().map((column) => column.name));
  assert.ok(columns.has("category"));
  assert.ok(columns.has("subcategory"));
  const userColumns = new Set(migratedDatabase.prepare("PRAGMA table_info(users)").all().map((column) => column.name));
  assert.ok(userColumns.has("cover_url"));
  assert.ok(userColumns.has("website_url"));
  const courseColumns = new Set(migratedDatabase.prepare("PRAGMA table_info(courses)").all().map((column) => column.name));
  assert.ok(courseColumns.has("price_minor"));
  assert.ok(courseColumns.has("product_id"));
  assert.ok(courseColumns.has("archived_at"));
  const jobColumns = new Set(migratedDatabase.prepare("PRAGMA table_info(jobs)").all().map((column) => column.name));
  assert.ok(jobColumns.has("employment_type"));
  assert.ok(jobColumns.has("archived_at"));
  const productColumns = new Set(migratedDatabase.prepare("PRAGMA table_info(products)").all().map((column) => column.name));
  assert.ok(productColumns.has("deleted_at"));
  migratedDatabase.close();
});

before(async () => {
  server = createZyvoServer({
    secret,
    databasePath: path.join(temporaryDirectory, "zyvo.sqlite"),
    uploadDirectory: path.join(temporaryDirectory, "uploads"),
    spotifyClientId: "test-client",
    spotifyClientSecret: "test-secret",
    spotifyFetch: async (url, options = {}) => {
      if (String(url).startsWith("https://accounts.spotify.com/")) {
        spotifyTokenRequests += 1;
        assert.match(options.headers.Authorization, /^Basic /);
        return new Response(JSON.stringify({ access_token: "test-access-token", expires_in: 3600 }), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        });
      }
      spotifySearchRequests += 1;
      assert.equal(options.headers.Authorization, "Bearer test-access-token");
      const requestUrl = new URL(url);
      assert.equal(requestUrl.searchParams.get("type"), "track");
      return new Response(JSON.stringify({
        tracks: {
          items: [{
            id: "track-1",
            name: "Licensed Track",
            artists: [{ name: "Zyvo Test Artist" }],
            album: { name: "Test Album", images: [{ url: "https://i.scdn.co/image/test" }] },
            external_urls: { spotify: "https://open.spotify.com/track/track-1" },
          }],
        },
      }), { status: 200, headers: { "Content-Type": "application/json" } });
    },
  });
  await new Promise((resolve, reject) => {
    server.once("error", reject);
    server.listen(0, "127.0.0.1", resolve);
  });
  baseUrl = `http://127.0.0.1:${server.address().port}`;
});

after(async () => {
  if (server) {
    await new Promise((resolve) => server.close(resolve));
    server.database.close();
  }
  fs.rmSync(temporaryDirectory, { recursive: true, force: true });
});

async function request(route, options = {}) {
  const headers = { ...(options.headers || {}) };
  if (options.token) headers.Authorization = `Bearer ${options.token}`;
  if (options.json !== undefined) headers["Content-Type"] = "application/json";
  const response = await nativeFetch(`${baseUrl}${route}`, {
    method: options.method || "GET",
    headers,
    body: options.json === undefined ? options.body : JSON.stringify(options.json),
  });
  const contentType = response.headers.get("content-type") || "";
  const body = contentType.includes("application/json") ? await response.json() : await response.arrayBuffer();
  return { response, body };
}

async function register(username) {
  const { response, body } = await request("/api/auth/register", {
    method: "POST",
    json: {
      username,
      email: `${username}@example.test`,
      displayName: username,
      password: "A-long-test-password-2026",
    },
  });
  assert.equal(response.status, 201);
  return body;
}

test("health is public; app data requires a valid account session", async () => {
  const health = await request("/api/health");
  assert.equal(health.response.status, 200);
  assert.equal(health.body.status, "ok");

  const protectedResponse = await request("/api/feed");
  assert.equal(protectedResponse.response.status, 401);
  assert.equal(protectedResponse.body.error.code, "AUTH_REQUIRED");

  const account = await register("first_user");
  const me = await request("/api/me", { token: account.token });
  assert.equal(me.response.status, 200);
  assert.equal(me.body.user.username, "first_user");

  const updatedProfile = await request("/api/me", {
    method: "PATCH",
    token: account.token,
    json: { coverUrl: "https://images.example.test/cover.jpg", websiteUrl: "https://example.test" },
  });
  assert.equal(updatedProfile.response.status, 200);
  assert.equal(updatedProfile.body.user.coverUrl, "https://images.example.test/cover.jpg");
  assert.equal(updatedProfile.body.user.websiteUrl, "https://example.test/");
  const clearedCover = await request("/api/me", {
    method: "PATCH",
    token: account.token,
    json: { coverUrl: null },
  });
  assert.equal(clearedCover.response.status, 200);
  assert.equal(clearedCover.body.user.coverUrl, null);
  const avatarFilename = `${crypto.randomUUID()}.jpg`;
  fs.writeFileSync(path.join(server.uploadDirectory, avatarFilename), Buffer.from("profile image"));
  const uploadedAvatar = await request("/api/me", {
    method: "PATCH",
    token: account.token,
    json: { avatarUrl: `/media/${avatarFilename}` },
  });
  assert.equal(uploadedAvatar.response.status, 200);
  const clearedAvatar = await request("/api/me", {
    method: "PATCH",
    token: account.token,
    json: { avatarUrl: null },
  });
  assert.equal(clearedAvatar.body.user.avatarUrl, null);
  assert.equal(fs.existsSync(path.join(server.uploadDirectory, avatarFilename)), false);
  const unsafeWebsite = await request("/api/me", {
    method: "PATCH",
    token: account.token,
    json: { websiteUrl: "javascript:alert(1)" },
  });
  assert.equal(unsafeWebsite.response.status, 400);
  assert.equal(unsafeWebsite.body.error.code, "INVALID_WEBSITE_URL");
});

test("Spotify catalog search is authenticated and uses a cached provider token", async () => {
  const unauthenticated = await request("/api/music/search?q=licensed");
  assert.equal(unauthenticated.response.status, 401);

  const account = await register("spotify_user");
  const firstSearch = await request("/api/music/search?q=licensed%20track", { token: account.token });
  const secondSearch = await request("/api/music/search?q=zyvo%20artist", { token: account.token });
  assert.equal(firstSearch.response.status, 200);
  assert.equal(firstSearch.body.provider, "spotify");
  assert.deepEqual(firstSearch.body.items[0], {
    id: "track-1",
    title: "Licensed Track",
    artists: ["Zyvo Test Artist"],
    album: "Test Album",
    artworkUrl: "https://i.scdn.co/image/test",
    spotifyUrl: "https://open.spotify.com/track/track-1",
  });
  assert.equal(secondSearch.response.status, 200);
  assert.equal(spotifyTokenRequests, 1);
  assert.equal(spotifySearchRequests, 2);
});

test("Spotify catalog reports provider setup errors without client credentials", async () => {
  const unconfiguredServer = createZyvoServer({
    secret,
    databasePath: path.join(temporaryDirectory, "spotify-unconfigured.sqlite"),
    uploadDirectory: path.join(temporaryDirectory, "spotify-unconfigured-uploads"),
    spotifyClientId: null,
    spotifyClientSecret: null,
  });
  await new Promise((resolve, reject) => {
    unconfiguredServer.once("error", reject);
    unconfiguredServer.listen(0, "127.0.0.1", resolve);
  });
  const unconfiguredUrl = `http://127.0.0.1:${unconfiguredServer.address().port}`;
  try {
    const registration = await nativeFetch(`${unconfiguredUrl}/api/auth/register`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        username: "music_setup",
        email: "music_setup@example.test",
        displayName: "Music setup",
        password: "A-long-test-password-2026",
      }),
    });
    const account = await registration.json();
    const result = await nativeFetch(`${unconfiguredUrl}/api/music/search?q=licensed`, {
      headers: { Authorization: `Bearer ${account.token}` },
    });
    const body = await result.json();
    assert.equal(result.status, 503);
    assert.equal(body.error.code, "MUSIC_PROVIDER_NOT_CONFIGURED");
  } finally {
    await new Promise((resolve) => unconfiguredServer.close(resolve));
    unconfiguredServer.database.close();
  }
});

test("registration rejects duplicate accounts and logout revokes the session", async () => {
  const account = await register("second_user");
  const duplicate = await request("/api/auth/register", {
    method: "POST",
    json: {
      username: "second_user",
      email: "other@example.test",
      password: "A-long-test-password-2026",
    },
  });
  assert.equal(duplicate.response.status, 409);

  const signedOut = await request("/api/auth/logout", { method: "POST", token: account.token });
  assert.equal(signedOut.response.status, 200);
  const me = await request("/api/me", { token: account.token });
  assert.equal(me.response.status, 401);
});

test("feed posts support likes, comments, profiles, and follows", async () => {
  const author = await register("post_author");
  const viewer = await register("post_viewer");
  const created = await request("/api/posts", {
    method: "POST",
    token: author.token,
    json: { body: "A real persisted Zyvo post", contentType: "post" },
  });
  assert.equal(created.response.status, 201);
  const postId = created.body.post.id;

  const like = await request(`/api/posts/${postId}/like`, { method: "POST", token: viewer.token });
  assert.equal(like.body.post.likeCount, 1);
  assert.equal(like.body.post.likedByMe, true);

  const comment = await request(`/api/posts/${postId}/comments`, {
    method: "POST",
    token: viewer.token,
    json: { body: "Nice post" },
  });
  assert.equal(comment.response.status, 201);
  const comments = await request(`/api/posts/${postId}/comments`, { token: viewer.token });
  assert.equal(comments.body.items.length, 1);
  assert.equal(comments.body.items[0].body, "Nice post");

  const follow = await request(`/api/users/${author.user.id}/follow`, {
    method: "POST",
    token: viewer.token,
  });
  assert.equal(follow.body.following, true);
  const profile = await request(`/api/users/${author.user.id}`, { token: viewer.token });
  assert.equal(profile.body.user.followerCount, 1);
  assert.equal(profile.body.user.followedByMe, true);
  const authorSummary = await request("/api/me/summary", { token: author.token });
  assert.equal(authorSummary.body.summary.followers, 1);
  assert.equal(authorSummary.body.summary.posts, 1);
  const viewerSummary = await request("/api/me/summary", { token: viewer.token });
  assert.equal(viewerSummary.body.summary.following, 1);
  const following = await request("/api/me/following", { token: viewer.token });
  assert.equal(following.body.items[0].id, author.user.id);

  const feed = await request("/api/feed?type=post", { token: viewer.token });
  assert.equal(feed.body.items[0].id, postId);
  assert.equal(feed.body.items[0].commentCount, 1);
  assert.equal(feed.body.items[0].followingCreator, true);

  const saved = await request(`/api/posts/${postId}/save`, { method: "POST", token: viewer.token });
  assert.equal(saved.body.saved, true);
  const library = await request("/api/me/saved", { token: viewer.token });
  assert.equal(library.body.items[0].id, postId);
  await request(`/api/posts/${postId}/save`, { method: "DELETE", token: viewer.token });
  const emptyLibrary = await request("/api/me/saved", { token: viewer.token });
  assert.equal(emptyLibrary.body.items.length, 0);

  const notifications = await request("/api/notifications", { token: author.token });
  assert.deepEqual(notifications.body.items.map((item) => item.type).sort(), ["comment", "follow", "like"]);
  const markedRead = await request("/api/notifications/read", { method: "POST", token: author.token });
  assert.equal(markedRead.body.markedRead, true);
  const readNotifications = await request("/api/notifications", { token: author.token });
  assert.ok(readNotifications.body.items.every((item) => item.readAt));

  await request(`/api/users/${author.user.id}/follow`, { method: "DELETE", token: viewer.token });
  const emptyFollowing = await request("/api/me/following", { token: viewer.token });
  assert.equal(emptyFollowing.body.items.length, 0);
});

test("category feeds support subcategory filters, search, trending order, and saved state", async () => {
  const author = await register("explore_author");
  const viewer = await register("explore_viewer");
  const secondViewer = await register("explore_second_viewer");

  const popular = await request("/api/posts", {
    method: "POST",
    token: author.token,
    json: {
      body: "Android navigation tips",
      contentType: "post",
      category: "technology",
      subcategory: "coding",
    },
  });
  const newer = await request("/api/posts", {
    method: "POST",
    token: author.token,
    json: {
      body: "Phone camera setup",
      contentType: "post",
      category: "technology",
      subcategory: "gadgets",
    },
  });
  const unrelated = await request("/api/posts", {
    method: "POST",
    token: author.token,
    json: {
      body: "Fresh recipe",
      contentType: "post",
      category: "food",
      subcategory: "recipes",
    },
  });
  assert.equal(popular.response.status, 201);
  assert.equal(popular.body.post.category, "technology");
  assert.equal(popular.body.post.subcategory, "coding");

  const categorySearch = await request(
    "/api/feed?category=technology&subcategory=coding&type=post&q=ANDROID",
    { token: viewer.token },
  );
  assert.deepEqual(categorySearch.body.items.map((post) => post.id), [popular.body.post.id]);

  await request(`/api/posts/${popular.body.post.id}/like`, { method: "POST", token: viewer.token });
  await request(`/api/posts/${popular.body.post.id}/like`, { method: "POST", token: secondViewer.token });
  await request(`/api/posts/${popular.body.post.id}/save`, { method: "POST", token: viewer.token });

  const trending = await request("/api/feed?category=technology&sort=trending", { token: viewer.token });
  assert.equal(trending.body.items[0].id, popular.body.post.id);
  assert.equal(trending.body.items[0].savedByMe, true);
  assert.ok(trending.body.items.some((post) => post.id === newer.body.post.id));
  assert.ok(trending.body.items.every((post) => post.id !== unrelated.body.post.id));

  const creatorSearch = await request("/api/feed?q=explore_author", { token: viewer.token });
  assert.ok(creatorSearch.body.items.length >= 3);

  const invalidCategory = await request("/api/feed?category=not-a-category", { token: viewer.token });
  assert.equal(invalidCategory.response.status, 400);
  assert.equal(invalidCategory.body.error.code, "INVALID_CATEGORY");

  const invalidSubcategory = await request("/api/feed?category=technology&subcategory=recipes", {
    token: viewer.token,
  });
  assert.equal(invalidSubcategory.response.status, 400);
  assert.equal(invalidSubcategory.body.error.code, "INVALID_SUBCATEGORY");

  const invalidUploadCategory = await request("/api/posts", {
    method: "POST",
    token: author.token,
    json: { body: "Invalid category", category: "unknown" },
  });
  assert.equal(invalidUploadCategory.response.status, 400);
  assert.equal(invalidUploadCategory.body.error.code, "INVALID_CATEGORY");
});

test("creators can delete only their own posts and unreferenced uploaded media", async () => {
  const owner = await register("delete_owner");
  const viewer = await register("delete_viewer");
  const upload = await request("/api/media", {
    method: "POST",
    token: owner.token,
    headers: { "Content-Type": "image/png" },
    body: Buffer.from("image bytes"),
  });
  assert.equal(upload.response.status, 201);
  const mediaPath = path.join(server.uploadDirectory, path.basename(upload.body.mediaUrl));
  assert.equal(fs.existsSync(mediaPath), true);

  const firstPost = await request("/api/posts", {
    method: "POST",
    token: owner.token,
    json: { body: "First use", mediaUrl: upload.body.mediaUrl },
  });
  const secondPost = await request("/api/posts", {
    method: "POST",
    token: owner.token,
    json: { body: "Second use", mediaUrl: upload.body.mediaUrl },
  });
  assert.equal(firstPost.response.status, 201);
  assert.equal(firstPost.body.post.ownedByMe, true);
  const ownerUploads = await request("/api/me/uploads", { token: owner.token });
  assert.equal(ownerUploads.body.items.length, 2);
  const viewerUploads = await request("/api/me/uploads", { token: viewer.token });
  assert.equal(viewerUploads.body.items.length, 0);

  const forbidden = await request(`/api/posts/${firstPost.body.post.id}`, {
    method: "DELETE",
    token: viewer.token,
  });
  assert.equal(forbidden.response.status, 403);
  assert.equal(forbidden.body.error.code, "POST_NOT_OWNED");

  const sharedMediaDelete = await request(`/api/posts/${firstPost.body.post.id}`, {
    method: "DELETE",
    token: owner.token,
  });
  assert.equal(sharedMediaDelete.response.status, 200);
  assert.equal(sharedMediaDelete.body.mediaDeleted, false);
  assert.equal(fs.existsSync(mediaPath), true);

  const finalDelete = await request(`/api/posts/${secondPost.body.post.id}`, {
    method: "DELETE",
    token: owner.token,
  });
  assert.equal(finalDelete.response.status, 200);
  assert.equal(finalDelete.body.mediaDeleted, true);
  assert.equal(fs.existsSync(mediaPath), false);
});

test("watch history, playlists, and creator analytics are private and persistent", async () => {
  const creator = await register("watch_creator");
  const viewer = await register("watch_viewer");
  const otherViewer = await register("watch_other");
  const created = await request("/api/posts", {
    method: "POST",
    token: creator.token,
    json: {
      body: "A video worth watching",
      contentType: "video",
      mediaUrl: "https://media.example.test/zyvo-video.mp4",
    },
  });
  assert.equal(created.response.status, 201);
  const videoId = created.body.post.id;

  await request(`/api/posts/${videoId}/watch`, { method: "POST", token: viewer.token });
  await request(`/api/posts/${videoId}/watch`, { method: "POST", token: viewer.token });
  const history = await request("/api/me/watch-history", { token: viewer.token });
  assert.deepEqual(history.body.items.map((post) => post.id), [videoId]);

  const analytics = await request("/api/me/creator-analytics", { token: creator.token });
  assert.deepEqual(analytics.body.analytics, {
    videoCount: 1,
    totalViews: 2,
    uniqueViewers: 1,
    totalLikes: 0,
    totalComments: 0,
  });

  const createdPlaylist = await request("/api/me/playlists", {
    method: "POST",
    token: viewer.token,
    json: { title: "Watch later" },
  });
  assert.equal(createdPlaylist.response.status, 201);
  const playlistId = createdPlaylist.body.playlist.id;
  const addVideo = await request(`/api/me/playlists/${playlistId}/items`, {
    method: "POST",
    token: viewer.token,
    json: { postId: videoId },
  });
  assert.equal(addVideo.body.added, true);

  const playlist = await request(`/api/me/playlists/${playlistId}`, { token: viewer.token });
  assert.equal(playlist.body.items[0].id, videoId);
  const privatePlaylist = await request(`/api/me/playlists/${playlistId}`, { token: otherViewer.token });
  assert.equal(privatePlaylist.response.status, 404);

  const cleared = await request("/api/me/watch-history", { method: "DELETE", token: viewer.token });
  assert.equal(cleared.body.cleared, true);
  const emptyHistory = await request("/api/me/watch-history", { token: viewer.token });
  assert.equal(emptyHistory.body.items.length, 0);
});

test("media upload is authenticated, size-limited, and supports byte-range playback", async () => {
  const account = await register("media_owner");
  const upload = await request("/api/media", {
    method: "POST",
    token: account.token,
    headers: { "Content-Type": "video/mp4" },
    body: Buffer.from("0123456789"),
  });
  assert.equal(upload.response.status, 201);
  assert.equal(upload.body.sizeBytes, 10);

  const media = await fetch(`${baseUrl}${upload.body.mediaUrl}`, { headers: { Range: "bytes=2-5" } });
  assert.equal(media.status, 206);
  assert.equal(media.headers.get("content-range"), "bytes 2-5/10");
  assert.equal(Buffer.from(await media.arrayBuffer()).toString(), "2345");

  const audioUpload = await request("/api/media", {
    method: "POST",
    token: account.token,
    headers: { "Content-Type": "audio/mp4" },
    body: Buffer.from("audio-sample"),
  });
  const audioPost = await request("/api/posts", {
    method: "POST",
    token: account.token,
    json: { contentType: "audio", mediaUrl: audioUpload.body.mediaUrl },
  });
  assert.equal(audioUpload.response.status, 201);
  assert.equal(audioPost.response.status, 201);
  const tracks = await request("/api/feed?type=audio", { token: account.token });
  assert.equal(tracks.body.items[0].contentType, "audio");
});

test("market, learning, and jobs retain user-created data without claiming payment success", async () => {
  const account = await register("maker_user");
  const product = await request("/api/market/products", {
    method: "POST",
    token: account.token,
    json: { title: "Handmade notebook", description: "Bound by hand", priceMinor: 1200 },
  });
  assert.equal(product.response.status, 201);
  assert.equal(product.body.product.ownedByMe, true);
  const productViewer = await register("product_viewer");
  const visibleProducts = await request("/api/market/products", { token: productViewer.token });
  assert.equal(visibleProducts.body.items[0].ownedByMe, false);

  const cart = await request("/api/market/cart", {
    method: "POST",
    token: account.token,
    json: { productId: product.body.product.id, quantity: 2 },
  });
  assert.equal(cart.response.status, 200);
  const cartView = await request("/api/market/cart", { token: account.token });
  assert.equal(cartView.body.totalMinor, 2400);
  await request("/api/market/cart", {
    method: "POST",
    token: productViewer.token,
    json: { productId: product.body.product.id, quantity: 1 },
  });
  const historicalOrderId = crypto.randomUUID();
  const timestamp = new Date().toISOString();
  server.database.prepare(`
    INSERT INTO market_orders (id, user_id, amount_minor, currency, status, created_at, updated_at, paid_at)
    VALUES (?, ?, ?, 'INR', 'paid', ?, ?, ?)
  `).run(historicalOrderId, productViewer.user.id, 1200, timestamp, timestamp, timestamp);
  server.database.prepare(`
    INSERT INTO market_order_items (order_id, product_id, title, unit_price_minor, quantity)
    VALUES (?, ?, ?, ?, ?)
  `).run(historicalOrderId, product.body.product.id, "Handmade notebook", 1200, 1);
  const rejectedProductDelete = await request(`/api/market/products/${product.body.product.id}`, {
    method: "DELETE",
    token: productViewer.token,
  });
  assert.equal(rejectedProductDelete.response.status, 403);
  const deletedProduct = await request(`/api/market/products/${product.body.product.id}`, {
    method: "DELETE",
    token: account.token,
  });
  assert.equal(deletedProduct.response.status, 200);
  const remainingProducts = await request("/api/market/products", { token: productViewer.token });
  assert.equal(remainingProducts.body.items.some((item) => item.id === product.body.product.id), false);
  const buyerCart = await request("/api/market/cart", { token: productViewer.token });
  assert.equal(buyerCart.body.items.length, 0);
  assert.equal(
    server.database.prepare("SELECT title FROM market_order_items WHERE order_id = ?").get(historicalOrderId).title,
    "Handmade notebook"
  );

  const paymentEnvironment = ["RAZORPAY_KEY_ID", "RAZORPAY_KEY_SECRET", "RAZORPAY_WEBHOOK_SECRET"]
    .map((key) => [key, process.env[key]]);
  for (const [key] of paymentEnvironment) delete process.env[key];
  try {
    const checkout = await request("/api/market/checkout", { method: "POST", token: account.token });
    assert.equal(checkout.response.status, 503);
    assert.equal(checkout.body.error.code, "PAYMENT_PROVIDER_NOT_CONFIGURED");
  } finally {
    for (const [key, value] of paymentEnvironment) {
      if (value === undefined) delete process.env[key];
      else process.env[key] = value;
    }
  }

  const course = await request("/api/education/courses", {
    method: "POST",
    token: account.token,
    json: { title: "Intro to drawing", description: "A practical beginner course" },
  });
  assert.equal(course.response.status, 201);
  const enrollment = await request(`/api/education/courses/${course.body.course.id}/enroll`, {
    method: "POST",
    token: account.token,
    json: {},
  });
  assert.equal(enrollment.response.status, 200);
  const enrolledCourses = await request("/api/education/my-courses", { token: account.token });
  assert.equal(enrolledCourses.body.items.length, 1);
  assert.equal(course.body.course.priceMinor, 0);

  const lesson = await request(`/api/education/courses/${course.body.course.id}/lessons`, {
    method: "POST",
    token: account.token,
    json: {
      title: "Original lesson",
      content: "Explain the concept in your own words.",
      example: "A short worked example.",
      exercise: "Try it yourself.",
      quiz: [{
        question: "Which choice is correct?",
        options: ["First", "Second", "Third"],
        correctOption: 1,
        explanation: "The second choice follows the rule.",
      }],
    },
  });
  assert.equal(lesson.response.status, 201);
  assert.equal(lesson.body.lesson.questions[0].correctOption, undefined);
  const lessons = await request(`/api/education/courses/${course.body.course.id}/lessons`, { token: account.token });
  assert.equal(lessons.body.items[0].content, "Explain the concept in your own words.");
  assert.equal(lessons.body.items[0].questions[0].correctOption, undefined);
  const questionId = lessons.body.items[0].questions[0].id;
  const failedQuiz = await request(`/api/education/lessons/${lesson.body.lesson.id}/progress`, {
    method: "POST",
    token: account.token,
    json: { completed: true, answers: { [questionId]: 0 } },
  });
  assert.equal(failedQuiz.body.passed, false);
  assert.equal(failedQuiz.body.completed, false);
  const passedQuiz = await request(`/api/education/lessons/${lesson.body.lesson.id}/progress`, {
    method: "POST",
    token: account.token,
    json: { completed: true, answers: { [questionId]: 1 } },
  });
  assert.equal(passedQuiz.body.scorePercent, 100);
  assert.equal(passedQuiz.body.completed, true);
  const courseProgress = await request(`/api/education/courses/${course.body.course.id}/progress`, { token: account.token });
  assert.equal(courseProgress.body.progress.percentComplete, 100);
  const extraLesson = await request(`/api/education/courses/${course.body.course.id}/lessons`, {
    method: "POST",
    token: account.token,
    json: { title: "Optional lesson", content: "This lesson can be removed." },
  });
  assert.equal(extraLesson.response.status, 201);
  const learner = await register("course_learner");
  const unauthorizedLessonDelete = await request(`/api/education/lessons/${extraLesson.body.lesson.id}`, {
    method: "DELETE",
    token: learner.token,
  });
  assert.equal(unauthorizedLessonDelete.response.status, 403);
  const lessonDelete = await request(`/api/education/lessons/${extraLesson.body.lesson.id}`, {
    method: "DELETE",
    token: account.token,
  });
  assert.equal(lessonDelete.response.status, 200);
  await request(`/api/education/courses/${course.body.course.id}/enroll`, {
    method: "POST",
    token: learner.token,
    json: {},
  });
  const rejectedCourseArchive = await request(`/api/education/courses/${course.body.course.id}`, {
    method: "DELETE",
    token: learner.token,
  });
  assert.equal(rejectedCourseArchive.response.status, 403);
  const archivedCourse = await request(`/api/education/courses/${course.body.course.id}`, {
    method: "DELETE",
    token: account.token,
  });
  assert.equal(archivedCourse.body.archived, true);
  const retainedLessons = await request(`/api/education/courses/${course.body.course.id}/lessons`, {
    token: learner.token,
  });
  assert.equal(retainedLessons.body.items[0].title, "Original lesson");
  const archivedCourseList = await request("/api/education/courses", { token: learner.token });
  assert.equal(archivedCourseList.body.items.some((item) => item.id === course.body.course.id && item.archived), true);
  const newLearner = await register("new_course_learner");
  const hiddenArchivedCourse = await request("/api/education/courses", { token: newLearner.token });
  assert.equal(hiddenArchivedCourse.body.items.some((item) => item.id === course.body.course.id), false);
  const rejectedArchivedEnrollment = await request(`/api/education/courses/${course.body.course.id}/enroll`, {
    method: "POST",
    token: newLearner.token,
    json: {},
  });
  assert.equal(rejectedArchivedEnrollment.response.status, 410);

  const paidCourse = await request("/api/education/courses", {
    method: "POST",
    token: account.token,
    json: { title: "Advanced drawing", description: "An original premium course", priceMinor: 1000 },
  });
  assert.equal(paidCourse.response.status, 201);
  assert.equal(paidCourse.body.course.priceMinor, 1000);
  assert.ok(paidCourse.body.course.productId);
  const unpaidEnrollment = await request(`/api/education/courses/${paidCourse.body.course.id}/enroll`, {
    method: "POST",
    token: learner.token,
    json: {},
  });
  assert.equal(unpaidEnrollment.response.status, 402);
  assert.equal(unpaidEnrollment.body.error.code, "COURSE_PAYMENT_REQUIRED");
  const blockedLessons = await request(`/api/education/courses/${paidCourse.body.course.id}/lessons`, {
    token: learner.token,
  });
  assert.equal(blockedLessons.response.status, 402);

  const job = await request("/api/jobs", {
    method: "POST",
    token: account.token,
    json: {
      title: "Junior designer",
      company: "Zyvo Studio",
      location: "Remote",
      description: "Create accessible product experiences.",
      employmentType: "internship",
    },
  });
  assert.equal(job.response.status, 201);
  assert.equal(job.body.job.employmentType, "internship");
  const application = await request(`/api/jobs/${job.body.job.id}`, {
    method: "POST",
    token: account.token,
    json: { coverNote: "I would love to apply." },
  });
  assert.equal(application.response.status, 201);
  const myApplications = await request("/api/me/applications", { token: account.token });
  assert.equal(myApplications.body.items[0].appliedByMe, true);

  const jobViewer = await register("job_viewer");
  const saveJob = await request(`/api/jobs/${job.body.job.id}/save`, {
    method: "POST",
    token: jobViewer.token,
  });
  assert.equal(saveJob.body.saved, true);
  const savedJobs = await request("/api/me/saved-jobs", { token: jobViewer.token });
  assert.equal(savedJobs.body.items[0].id, job.body.job.id);
  const unsaveJob = await request(`/api/jobs/${job.body.job.id}/save`, {
    method: "DELETE",
    token: jobViewer.token,
  });
  assert.equal(unsaveJob.body.saved, false);
  const resaveJob = await request(`/api/jobs/${job.body.job.id}/save`, {
    method: "POST",
    token: jobViewer.token,
  });
  assert.equal(resaveJob.body.saved, true);
  const rejectedJobArchive = await request(`/api/jobs/${job.body.job.id}`, {
    method: "DELETE",
    token: jobViewer.token,
  });
  assert.equal(rejectedJobArchive.response.status, 403);
  const archivedJob = await request(`/api/jobs/${job.body.job.id}`, {
    method: "DELETE",
    token: account.token,
  });
  assert.equal(archivedJob.body.archived, true);
  const openJobs = await request("/api/jobs", { token: jobViewer.token });
  assert.equal(openJobs.body.items.some((item) => item.id === job.body.job.id), false);
  const retainedSavedJob = await request("/api/me/saved-jobs", { token: jobViewer.token });
  assert.equal(retainedSavedJob.body.items[0].active, false);
  const retainedApplication = await request("/api/me/applications", { token: account.token });
  assert.equal(retainedApplication.body.items[0].active, false);
  const rejectedClosedApplication = await request(`/api/jobs/${job.body.job.id}`, {
    method: "POST",
    token: jobViewer.token,
    json: { coverNote: "Please consider me." },
  });
  assert.equal(rejectedClosedApplication.response.status, 410);
});

test("Razorpay checkout verifies signed payments and only clears the cart after capture", async () => {
  const account = await register("razorpay_user");
  const product = await request("/api/market/products", {
    method: "POST",
    token: account.token,
    json: { title: "Test purchase", description: "For payment verification", priceMinor: 1200 },
  });
  const course = await request("/api/education/courses", {
    method: "POST",
    token: account.token,
    json: { title: "Paid course", description: "Purchased through verified checkout", priceMinor: 1000 },
  });
  assert.equal(course.response.status, 201);
  const courseLesson = await request(`/api/education/courses/${course.body.course.id}/lessons`, {
    method: "POST",
    token: account.token,
    json: { title: "Course lesson", content: "Premium course material." },
  });
  assert.equal(courseLesson.response.status, 201);
  await request("/api/market/cart", {
    method: "POST",
    token: account.token,
    json: { productId: product.body.product.id, quantity: 2 },
  });

  const previousEnvironment = ["RAZORPAY_KEY_ID", "RAZORPAY_KEY_SECRET", "RAZORPAY_WEBHOOK_SECRET"]
    .map((key) => [key, process.env[key]]);
  process.env.RAZORPAY_KEY_ID = "rzp_test_public";
  process.env.RAZORPAY_KEY_SECRET = "test-payment-secret";
  process.env.RAZORPAY_WEBHOOK_SECRET = "test-webhook-secret";
  global.fetch = async (input, options) => {
    const url = String(input);
    assert.equal(options.headers.Authorization, `Basic ${Buffer.from("rzp_test_public:test-payment-secret").toString("base64")}`);
    if (url === "https://api.razorpay.com/v1/orders") {
      const requestBody = JSON.parse(options.body);
      if (requestBody.amount === 2400) {
        return Response.json({ id: "order_test123", amount: 2400, currency: "INR", status: "created" });
      }
      if (requestBody.amount === 1000) {
        return Response.json({ id: "order_course123", amount: 1000, currency: "INR", status: "created" });
      }
      throw new Error(`Unexpected Razorpay order amount: ${requestBody.amount}`);
    }
    if (url === "https://api.razorpay.com/v1/payments/pay_test123") {
      return Response.json({
        id: "pay_test123",
        order_id: "order_test123",
        amount: 2400,
        currency: "INR",
        status: "captured",
      });
    }
    if (url === "https://api.razorpay.com/v1/payments/pay_course123") {
      return Response.json({
        id: "pay_course123",
        order_id: "order_course123",
        amount: 1000,
        currency: "INR",
        status: "captured",
      });
    }
    throw new Error(`Unexpected Razorpay request: ${url}`);
  };

  try {
    const checkout = await request("/api/market/checkout", { method: "POST", token: account.token });
    assert.equal(checkout.response.status, 201);
    assert.equal(checkout.body.order.amountMinor, 2400);
    assert.equal(checkout.body.order.keyId, "rzp_test_public");

    const invalid = await request(`/api/market/orders/${checkout.body.order.id}/verify`, {
      method: "POST",
      token: account.token,
      json: {
        paymentId: "pay_test123",
        razorpayOrderId: "order_test123",
        signature: "0".repeat(64),
      },
    });
    assert.equal(invalid.response.status, 400);
    assert.equal(invalid.body.error.code, "INVALID_PAYMENT_SIGNATURE");

    const signature = crypto.createHmac("sha256", "test-payment-secret")
      .update("order_test123|pay_test123")
      .digest("hex");
    const verified = await request(`/api/market/orders/${checkout.body.order.id}/verify`, {
      method: "POST",
      token: account.token,
      json: {
        paymentId: "pay_test123",
        razorpayOrderId: "order_test123",
        signature,
      },
    });
    assert.equal(verified.response.status, 200);
    assert.equal(verified.body.order.status, "paid");

    const cart = await request("/api/market/cart", { token: account.token });
    assert.equal(cart.body.items.length, 0);

    const learner = await register("course_payment_user");
    const courseCheckout = await request("/api/market/checkout", {
      method: "POST",
      token: learner.token,
      json: { productId: course.body.course.productId },
    });
    assert.equal(courseCheckout.response.status, 201);
    assert.equal(courseCheckout.body.order.amountMinor, 1000);
    const courseSignature = crypto.createHmac("sha256", "test-payment-secret")
      .update("order_course123|pay_course123")
      .digest("hex");
    const coursePayment = await request(`/api/market/orders/${courseCheckout.body.order.id}/verify`, {
      method: "POST",
      token: learner.token,
      json: {
        paymentId: "pay_course123",
        razorpayOrderId: "order_course123",
        signature: courseSignature,
      },
    });
    assert.equal(coursePayment.response.status, 200);
    const learnerCourses = await request("/api/education/my-courses", { token: learner.token });
    assert.equal(learnerCourses.body.items[0].id, course.body.course.id);
    const unlockedLessons = await request(`/api/education/courses/${course.body.course.id}/lessons`, {
      token: learner.token,
    });
    assert.equal(unlockedLessons.body.items[0].title, "Course lesson");
    const archivedCourse = await request(`/api/education/courses/${course.body.course.id}`, {
      method: "DELETE",
      token: account.token,
    });
    assert.equal(archivedCourse.body.archived, true);
    const retainedPaidCourse = await request("/api/education/my-courses", { token: learner.token });
    assert.equal(retainedPaidCourse.body.items[0].archived, true);
    const retainedPaidLessons = await request(`/api/education/courses/${course.body.course.id}/lessons`, {
      token: learner.token,
    });
    assert.equal(retainedPaidLessons.body.items[0].title, "Course lesson");
    const newLearner = await register("new_paid_course_learner");
    const archivedCheckout = await request("/api/market/checkout", {
      method: "POST",
      token: newLearner.token,
      json: { productId: course.body.course.productId },
    });
    assert.equal(archivedCheckout.response.status, 404);

    const webhookBody = JSON.stringify({
      event: "payment.captured",
      payload: {
        payment: {
          entity: {
            id: "pay_test123",
            order_id: "order_test123",
            amount: 2400,
            currency: "INR",
            status: "captured",
          },
        },
      },
    });
    const webhookSignature = crypto.createHmac("sha256", "test-webhook-secret")
      .update(webhookBody)
      .digest("hex");
    const invalidWebhook = await request("/api/webhooks/razorpay", {
      method: "POST",
      headers: { "Content-Type": "application/json", "x-razorpay-signature": "0".repeat(64) },
      body: webhookBody,
    });
    assert.equal(invalidWebhook.response.status, 400);
    assert.equal(invalidWebhook.body.error.code, "INVALID_WEBHOOK_SIGNATURE");

    const webhook = await request("/api/webhooks/razorpay", {
      method: "POST",
      headers: { "Content-Type": "application/json", "x-razorpay-signature": webhookSignature },
      body: webhookBody,
    });
    assert.equal(webhook.response.status, 200);
    assert.equal(webhook.body.order.status, "paid");
  } finally {
    global.fetch = nativeFetch;
    for (const [key, value] of previousEnvironment) {
      if (value === undefined) delete process.env[key];
      else process.env[key] = value;
    }
  }
});

test("unconfigured AI routes report a real setup error", async () => {
  const account = await register("ai_user");
  const previousAccountId = process.env.CLOUDFLARE_ACCOUNT_ID;
  const previousApiToken = process.env.CLOUDFLARE_API_TOKEN;
  delete process.env.CLOUDFLARE_ACCOUNT_ID;
  delete process.env.CLOUDFLARE_API_TOKEN;
  try {
    for (const [route, json] of [
      ["/api/ai/story", { prompt: "A story idea" }],
      ["/api/ai/image", { prompt: "A neon city" }],
      ["/api/ai/video", { prompt: "A wave at sunset", duration: 5 }],
    ]) {
      const result = await request(route, { method: "POST", token: account.token, json });
      assert.equal(result.response.status, 503);
      assert.equal(result.body.error.code, "AI_PROVIDER_NOT_CONFIGURED");
    }
  } finally {
    if (previousAccountId === undefined) delete process.env.CLOUDFLARE_ACCOUNT_ID;
    else process.env.CLOUDFLARE_ACCOUNT_ID = previousAccountId;
    if (previousApiToken === undefined) delete process.env.CLOUDFLARE_API_TOKEN;
    else process.env.CLOUDFLARE_API_TOKEN = previousApiToken;
  }
});

test("Cloudflare AI story, image, and video results are returned and persisted", async () => {
  const account = await register("ai_provider_user");
  const previousAccountId = process.env.CLOUDFLARE_ACCOUNT_ID;
  const previousApiToken = process.env.CLOUDFLARE_API_TOKEN;
  const previousTextModel = process.env.CLOUDFLARE_TEXT_MODEL;
  const previousImageModel = process.env.CLOUDFLARE_IMAGE_MODEL;
  const previousVideoModel = process.env.CLOUDFLARE_VIDEO_MODEL;
  process.env.CLOUDFLARE_ACCOUNT_ID = "a".repeat(32);
  process.env.CLOUDFLARE_API_TOKEN = "test-token";
  process.env.CLOUDFLARE_TEXT_MODEL = "@cf/test/text";
  process.env.CLOUDFLARE_IMAGE_MODEL = "@cf/black-forest-labs/flux-1-schnell";
  process.env.CLOUDFLARE_VIDEO_MODEL = "alibaba/wan-3.0";

  const pngBase64 = Buffer.concat([
    Buffer.from("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADUlEQVR4nGP4z8AAAAMBAQDJ/pLvAAAAAElFTkSuQmCC", "base64"),
    Buffer.alloc(40),
  ]).toString("base64");
  global.fetch = async (input, options) => {
    const url = String(input);
    if (url.startsWith("https://api.cloudflare.com/")) {
      assert.match(options.headers.Authorization, /^Bearer test-token$/);
    }
    if (url.endsWith("/ai/run/@cf/test/text")) {
      return new Response(JSON.stringify({ success: true, result: { response: "A generated story." } }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    }
    if (url.endsWith("/ai/run/@cf/black-forest-labs/flux-1-schnell")) {
      return new Response(JSON.stringify({ success: true, result: { image: pngBase64 } }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    }
    if (url.endsWith("/ai/run")) {
      return new Response(JSON.stringify({ success: true, result: { video: "https://media.example.test/video.mp4" } }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    }
    if (url === "https://media.example.test/video.mp4") {
      return new Response(Buffer.alloc(1200), {
        status: 200,
        headers: { "Content-Type": "video/mp4", "Content-Length": "1200" },
      });
    }
    throw new Error(`Unexpected provider request: ${url}`);
  };

  try {
    const story = await request("/api/ai/story", {
      method: "POST",
      token: account.token,
      json: { prompt: "A small story idea" },
    });
    assert.equal(story.response.status, 200);
    assert.equal(story.body.text, "A generated story.");

    const image = await request("/api/ai/image", {
      method: "POST",
      token: account.token,
      json: { prompt: "A tiny test image" },
    });
    assert.equal(image.response.status, 201);
    assert.match(image.body.mediaUrl, /^\/media\/[0-9a-f-]{36}\.png$/);

    const video = await request("/api/ai/video", {
      method: "POST",
      token: account.token,
      json: { prompt: "A test video", duration: 5 },
    });
    assert.equal(video.response.status, 202);

    let job;
    for (let attempt = 0; attempt < 20; attempt += 1) {
      await new Promise((resolve) => setTimeout(resolve, 10));
      const status = await request(`/api/ai/jobs/${video.body.jobId}`, { token: account.token });
      job = status.body.job;
      if (job.status === "done" || job.status === "failed") break;
    }
    assert.equal(job.status, "done", job.error);
    assert.match(job.mediaUrl, /^\/media\/[0-9a-f-]{36}\.mp4$/);
  } finally {
    global.fetch = nativeFetch;
    if (previousAccountId === undefined) delete process.env.CLOUDFLARE_ACCOUNT_ID;
    else process.env.CLOUDFLARE_ACCOUNT_ID = previousAccountId;
    if (previousApiToken === undefined) delete process.env.CLOUDFLARE_API_TOKEN;
    else process.env.CLOUDFLARE_API_TOKEN = previousApiToken;
    if (previousTextModel === undefined) delete process.env.CLOUDFLARE_TEXT_MODEL;
    else process.env.CLOUDFLARE_TEXT_MODEL = previousTextModel;
    if (previousImageModel === undefined) delete process.env.CLOUDFLARE_IMAGE_MODEL;
    else process.env.CLOUDFLARE_IMAGE_MODEL = previousImageModel;
    if (previousVideoModel === undefined) delete process.env.CLOUDFLARE_VIDEO_MODEL;
    else process.env.CLOUDFLARE_VIDEO_MODEL = previousVideoModel;
  }
});
