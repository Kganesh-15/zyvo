const crypto = require("node:crypto");
const fs = require("node:fs");
const path = require("node:path");
const http = require("node:http");
const { pipeline } = require("node:stream/promises");
const { Transform } = require("node:stream");
const { promisify } = require("node:util");
const { openDatabase } = require("./database");
const { categoriesBySlug } = require("./categories");

const scrypt = promisify(crypto.scrypt);
const ACCESS_TOKEN_TTL_SECONDS = 7 * 24 * 60 * 60;
const JSON_BODY_LIMIT_BYTES = 1024 * 1024;
const MEDIA_BODY_LIMIT_BYTES = 100 * 1024 * 1024;
const PASSWORD_KEY_LENGTH = 64;
const MEDIA_TYPES = new Map([
  ["image/jpeg", "jpg"],
  ["image/png", "png"],
  ["image/webp", "webp"],
  ["video/mp4", "mp4"],
  ["video/webm", "webm"],
  ["audio/mpeg", "mp3"],
  ["audio/mp4", "m4a"],
]);
const MEDIA_MIME_TYPES = new Map(
  [...MEDIA_TYPES].map(([mimeType, extension]) => [extension, mimeType]),
);

class HttpError extends Error {
  constructor(status, code, message) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

function nowIso() {
  return new Date().toISOString();
}

async function searchSpotifyTracks(query, clientId, clientSecret, fetcher, tokenCache) {
  if (!clientId || !clientSecret) {
    throw new HttpError(
      503,
      "MUSIC_PROVIDER_NOT_CONFIGURED",
      "Configure SPOTIFY_CLIENT_ID and SPOTIFY_CLIENT_SECRET on the backend to search Spotify.",
    );
  }

  if (!tokenCache.accessToken || tokenCache.expiresAt <= Date.now() + 30_000) {
    let tokenResponse;
    try {
      tokenResponse = await fetcher("https://accounts.spotify.com/api/token", {
        method: "POST",
        headers: {
          Authorization: `Basic ${Buffer.from(`${clientId}:${clientSecret}`).toString("base64")}`,
          "Content-Type": "application/x-www-form-urlencoded",
        },
        body: new URLSearchParams({ grant_type: "client_credentials" }),
        signal: AbortSignal.timeout(10_000),
      });
    } catch {
      throw new HttpError(502, "MUSIC_PROVIDER_UNAVAILABLE", "Spotify authentication could not be reached.");
    }
    if (!tokenResponse.ok) {
      throw new HttpError(502, "MUSIC_PROVIDER_AUTH_FAILED", "Spotify rejected the configured application credentials.");
    }
    let tokenBody;
    try {
      tokenBody = await tokenResponse.json();
    } catch {
      throw new HttpError(502, "MUSIC_PROVIDER_INVALID_RESPONSE", "Spotify returned an invalid authentication response.");
    }
    if (typeof tokenBody.access_token !== "string" || !Number.isFinite(tokenBody.expires_in)) {
      throw new HttpError(502, "MUSIC_PROVIDER_INVALID_RESPONSE", "Spotify returned an incomplete authentication response.");
    }
    tokenCache.accessToken = tokenBody.access_token;
    tokenCache.expiresAt = Date.now() + tokenBody.expires_in * 1000;
  }

  let searchResponse;
  try {
    const url = new URL("https://api.spotify.com/v1/search");
    url.searchParams.set("q", query);
    url.searchParams.set("type", "track");
    url.searchParams.set("limit", "20");
    searchResponse = await fetcher(url, {
      headers: { Authorization: `Bearer ${tokenCache.accessToken}` },
      signal: AbortSignal.timeout(10_000),
    });
  } catch {
    throw new HttpError(502, "MUSIC_PROVIDER_UNAVAILABLE", "Spotify music search could not be reached.");
  }
  if (!searchResponse.ok) {
    throw new HttpError(502, "MUSIC_PROVIDER_SEARCH_FAILED", "Spotify could not complete the music search.");
  }

  let searchBody;
  try {
    searchBody = await searchResponse.json();
  } catch {
    throw new HttpError(502, "MUSIC_PROVIDER_INVALID_RESPONSE", "Spotify returned an invalid music search response.");
  }
  if (!Array.isArray(searchBody.tracks?.items)) {
    throw new HttpError(502, "MUSIC_PROVIDER_INVALID_RESPONSE", "Spotify returned an incomplete music search response.");
  }

  return searchBody.tracks.items.map((track) => ({
    id: track.id,
    title: track.name,
    artists: Array.isArray(track.artists) ? track.artists.map((artist) => artist.name) : [],
    album: track.album?.name || "",
    artworkUrl: track.album?.images?.[0]?.url || null,
    spotifyUrl: track.external_urls?.spotify || null,
  })).filter((track) => track.id && track.title && track.spotifyUrl);
}

function publicUser(user) {
  return {
    id: user.id,
    username: user.username,
    displayName: user.display_name,
    bio: user.bio,
    avatarUrl: user.avatar_url,
    coverUrl: user.cover_url,
    websiteUrl: user.website_url,
    createdAt: user.created_at,
  };
}

function sendJson(res, status, value, headers = {}) {
  if (res.destroyed || res.writableEnded) return;
  const body = JSON.stringify(value);
  res.writeHead(status, {
    "Content-Type": "application/json; charset=utf-8",
    "Content-Length": Buffer.byteLength(body),
    "Cache-Control": "no-store",
    ...headers,
  });
  res.end(body);
}

function sendError(res, error) {
  if (res.headersSent) {
    res.destroy(error);
    return;
  }
  const status = error instanceof HttpError ? error.status : 500;
  const code = error instanceof HttpError ? error.code : "INTERNAL_ERROR";
  const message =
    error instanceof HttpError ? error.message : "The server could not complete the request.";
  if (status === 500) console.error("[Zyvo API]", error);
  sendJson(res, status, { error: { code, message } });
}

function requirePassword(value) {
  if (typeof value !== "string" || value.length < 10 || value.length > 128) {
    throw new HttpError(400, "INVALID_PASSWORD", "Password must be between 10 and 128 characters.");
  }
  return value;
}

function requireText(value, field, minLength, maxLength) {
  if (typeof value !== "string") {
    throw new HttpError(400, "INVALID_INPUT", `${field} must be a string.`);
  }
  const text = value.trim();
  if (text.length < minLength || text.length > maxLength) {
    throw new HttpError(
      400,
      "INVALID_INPUT",
      `${field} must be between ${minLength} and ${maxLength} characters.`,
    );
  }
  return text;
}

async function readJson(req, limit = JSON_BODY_LIMIT_BYTES) {
  const contentType = req.headers["content-type"] || "";
  if (!contentType.toLowerCase().startsWith("application/json")) {
    throw new HttpError(415, "UNSUPPORTED_MEDIA_TYPE", "Send a JSON request body.");
  }

  const declaredLength = Number(req.headers["content-length"] || 0);
  if (declaredLength > limit) {
    throw new HttpError(413, "BODY_TOO_LARGE", "The request body is too large.");
  }

  const chunks = [];
  let length = 0;
  for await (const chunk of req) {
    length += chunk.length;
    if (length > limit) {
      throw new HttpError(413, "BODY_TOO_LARGE", "The request body is too large.");
    }
    chunks.push(chunk);
  }

  if (chunks.length === 0) {
    throw new HttpError(400, "INVALID_JSON", "The request body is required.");
  }

  let body;
  try {
    body = JSON.parse(Buffer.concat(chunks).toString("utf8"));
  } catch {
    throw new HttpError(400, "INVALID_JSON", "The request body must contain a valid JSON object.");
  }
  if (!body || typeof body !== "object" || Array.isArray(body)) {
    throw new HttpError(400, "INVALID_JSON", "The JSON body must be an object.");
  }
  return body;
}

async function readRawBody(req, limit = JSON_BODY_LIMIT_BYTES) {
  const declaredLength = Number(req.headers["content-length"] || 0);
  if (declaredLength > limit) {
    throw new HttpError(413, "BODY_TOO_LARGE", "The request body is too large.");
  }
  const chunks = [];
  let length = 0;
  for await (const chunk of req) {
    length += chunk.length;
    if (length > limit) {
      throw new HttpError(413, "BODY_TOO_LARGE", "The request body is too large.");
    }
    chunks.push(chunk);
  }
  return Buffer.concat(chunks);
}

function razorpayConfig() {
  const keyId = process.env.RAZORPAY_KEY_ID;
  const keySecret = process.env.RAZORPAY_KEY_SECRET;
  const webhookSecret = process.env.RAZORPAY_WEBHOOK_SECRET;
  if (!keyId || !keySecret || !webhookSecret) {
    throw new HttpError(
      503,
      "PAYMENT_PROVIDER_NOT_CONFIGURED",
      "Configure Razorpay key ID, key secret, and webhook secret on the backend before checkout.",
    );
  }
  return { keyId, keySecret, webhookSecret };
}

async function razorpayRequest(endpoint, config, options = {}) {
  let response;
  try {
    response = await fetch(`https://api.razorpay.com/v1/${endpoint}`, {
      ...options,
      headers: {
        Authorization: `Basic ${Buffer.from(`${config.keyId}:${config.keySecret}`).toString("base64")}`,
        "Content-Type": "application/json",
        ...(options.headers || {}),
      },
      signal: AbortSignal.timeout(20000),
    });
  } catch (error) {
    console.error("[Zyvo payments] Razorpay request failed:", error.message);
    throw new HttpError(502, "PAYMENT_PROVIDER_UNAVAILABLE", "Razorpay could not be reached. Please try again.");
  }

  const responseText = await response.text();
  let result;
  try {
    result = JSON.parse(responseText);
  } catch {
    console.error(`[Zyvo payments] Razorpay returned invalid JSON (HTTP ${response.status}).`);
    throw new HttpError(502, "PAYMENT_PROVIDER_ERROR", "Razorpay returned an invalid response.");
  }
  if (!response.ok) {
    const providerCode = result?.error?.code;
    console.error(`[Zyvo payments] Razorpay returned HTTP ${response.status}${providerCode ? ` (${providerCode})` : ""}.`);
    throw new HttpError(502, "PAYMENT_PROVIDER_ERROR", "Razorpay could not complete the request. Please try again.");
  }
  return result;
}

function matchesHmac(secret, value, suppliedHex) {
  if (typeof suppliedHex !== "string" || !/^[a-f0-9]{64}$/i.test(suppliedHex)) return false;
  const expected = crypto.createHmac("sha256", secret).update(value).digest();
  const supplied = Buffer.from(suppliedHex, "hex");
  return supplied.length === expected.length && crypto.timingSafeEqual(supplied, expected);
}

function marketOrderView(order) {
  return {
    id: order.id,
    status: order.status,
    amountMinor: order.amount_minor,
    currency: order.currency,
    createdAt: order.created_at,
    paidAt: order.paid_at,
  };
}

function markMarketOrderPaid(db, payment) {
  if (payment.status !== "captured") {
    throw new HttpError(409, "PAYMENT_NOT_CAPTURED", "Payment is not captured yet. Please check the order again shortly.");
  }
  const order = db.prepare("SELECT * FROM market_orders WHERE razorpay_order_id = ?").get(payment.order_id);
  if (!order) throw new HttpError(404, "ORDER_NOT_FOUND", "This payment is not linked to a Zyvo order.");
  if (payment.amount !== order.amount_minor || payment.currency !== order.currency) {
    throw new HttpError(400, "PAYMENT_AMOUNT_MISMATCH", "The payment does not match the Zyvo order amount.");
  }

  db.exec("BEGIN IMMEDIATE");
  try {
    const current = db.prepare("SELECT * FROM market_orders WHERE id = ?").get(order.id);
    if (current.status === "paid") {
      if (current.payment_id !== payment.id) {
        throw new HttpError(409, "ORDER_ALREADY_PAID", "This order has already been paid.");
      }
      db.exec("COMMIT");
      return current;
    }
    if (current.status !== "pending") {
      throw new HttpError(409, "ORDER_NOT_PAYABLE", "This order is no longer awaiting payment.");
    }

    const paidAt = nowIso();
    db.prepare(`
      UPDATE market_orders SET status = 'paid', payment_id = ?, paid_at = ?, updated_at = ?
      WHERE id = ? AND status = 'pending'
    `).run(payment.id, paidAt, paidAt, order.id);
    const items = db.prepare("SELECT product_id, quantity FROM market_order_items WHERE order_id = ?").all(order.id);
    for (const item of items) {
      db.prepare("DELETE FROM cart_items WHERE user_id = ? AND product_id = ? AND quantity = ?")
        .run(order.user_id, item.product_id, item.quantity);
      const course = db.prepare("SELECT id FROM courses WHERE product_id = ?").get(item.product_id);
      if (course) {
        db.prepare("INSERT OR IGNORE INTO enrollments (user_id, course_id, created_at) VALUES (?, ?, ?)")
          .run(order.user_id, course.id, paidAt);
      }
    }
    db.exec("COMMIT");
    return db.prepare("SELECT * FROM market_orders WHERE id = ?").get(order.id);
  } catch (error) {
    db.exec("ROLLBACK");
    throw error;
  }
}

function encodeSegment(value) {
  return Buffer.from(JSON.stringify(value)).toString("base64url");
}

function signToken(payload, secret) {
  const header = encodeSegment({ alg: "HS256", typ: "JWT" });
  const body = encodeSegment(payload);
  const signature = crypto
    .createHmac("sha256", secret)
    .update(`${header}.${body}`)
    .digest("base64url");
  return `${header}.${body}.${signature}`;
}

function verifyToken(token, secret) {
  const parts = token.split(".");
  if (parts.length !== 3) throw new HttpError(401, "INVALID_TOKEN", "Sign in to continue.");

  const expected = crypto
    .createHmac("sha256", secret)
    .update(`${parts[0]}.${parts[1]}`)
    .digest();
  let supplied;
  try {
    supplied = Buffer.from(parts[2], "base64url");
  } catch {
    throw new HttpError(401, "INVALID_TOKEN", "Sign in to continue.");
  }
  if (supplied.length !== expected.length || !crypto.timingSafeEqual(supplied, expected)) {
    throw new HttpError(401, "INVALID_TOKEN", "Sign in to continue.");
  }

  try {
    const header = JSON.parse(Buffer.from(parts[0], "base64url").toString("utf8"));
    const payload = JSON.parse(Buffer.from(parts[1], "base64url").toString("utf8"));
    if (header.alg !== "HS256" || typeof payload.sub !== "string" ||
        typeof payload.jti !== "string" || !Number.isInteger(payload.exp) ||
        payload.exp <= Math.floor(Date.now() / 1000)) {
      throw new Error("Invalid token claims.");
    }
    return payload;
  } catch {
    throw new HttpError(401, "INVALID_TOKEN", "Sign in to continue.");
  }
}

async function hashPassword(password, salt) {
  return scrypt(password, salt, PASSWORD_KEY_LENGTH, {
    N: 16384,
    r: 8,
    p: 1,
    maxmem: 64 * 1024 * 1024,
  });
}

function requestAddress(req) {
  return req.socket.remoteAddress || "unknown";
}

function cloudflareCredentials() {
  const accountId = process.env.CLOUDFLARE_ACCOUNT_ID;
  const apiToken = process.env.CLOUDFLARE_API_TOKEN;
  if (!accountId || !/^[a-f0-9]{32}$/i.test(accountId) || !apiToken) {
    throw new HttpError(
      503,
      "AI_PROVIDER_NOT_CONFIGURED",
      "AI generation needs a valid Cloudflare account ID and rotated API token in backend/.env.",
    );
  }
  return { accountId, apiToken };
}

async function cloudflareRun(model, input, timeoutMs = 90000, unifiedEndpoint = false) {
  const { accountId, apiToken } = cloudflareCredentials();
  const accountUrl = `https://api.cloudflare.com/client/v4/accounts/${encodeURIComponent(accountId)}`;
  const endpoint = unifiedEndpoint
    ? `${accountUrl}/ai/run`
    : `${accountUrl}/ai/run/${encodeURI(model)}`;
  let response;
  try {
    response = await fetch(endpoint, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${apiToken}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify(unifiedEndpoint ? { model, input } : input),
      signal: AbortSignal.timeout(timeoutMs),
    });
  } catch (error) {
    if (error.name === "TimeoutError" || error.name === "AbortError") {
      throw new HttpError(504, "AI_PROVIDER_TIMEOUT", "The AI provider took too long to respond. Try again.");
    }
    throw new HttpError(502, "AI_PROVIDER_UNAVAILABLE", "The AI provider could not be reached.");
  }

  const responseText = await response.text();
  let data;
  try {
    data = JSON.parse(responseText);
  } catch {
    throw new HttpError(502, "AI_PROVIDER_INVALID_RESPONSE", "The AI provider returned an unreadable response.");
  }
  const providerMessage = Array.isArray(data.errors)
    ? data.errors.map((item) => item.message).filter(Boolean).join("; ")
    : "";
  if (!response.ok || data.success === false || providerMessage) {
    throw new HttpError(502, "AI_PROVIDER_ERROR", providerMessage || "The AI provider rejected this request.");
  }
  if (data.result === undefined || data.result === null) {
    throw new HttpError(502, "AI_PROVIDER_EMPTY_RESPONSE", "The AI provider returned no result.");
  }
  return data.result;
}

async function saveGeneratedImage(imageData, uploadDirectory) {
  if (typeof imageData !== "string" || imageData.length > 140 * 1024 * 1024) {
    throw new HttpError(502, "AI_IMAGE_INVALID", "The image provider returned invalid image data.");
  }
  const dataUrlMatch = /^data:image\/(jpeg|png|webp);base64,([A-Za-z0-9+/=]+)$/.exec(imageData);
  const base64 = dataUrlMatch ? dataUrlMatch[2] : imageData;
  const bytes = Buffer.from(base64, "base64");
  if (bytes.length < 100 || bytes.length > MEDIA_BODY_LIMIT_BYTES) {
    throw new HttpError(502, "AI_IMAGE_INVALID", "The image provider returned an empty or oversized image.");
  }

  let extension;
  let contentType;
  if (bytes.subarray(0, 8).equals(Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]))) {
    extension = "png";
    contentType = "image/png";
  } else if (bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff) {
    extension = "jpg";
    contentType = "image/jpeg";
  } else if (bytes.subarray(0, 4).toString() === "RIFF" && bytes.subarray(8, 12).toString() === "WEBP") {
    extension = "webp";
    contentType = "image/webp";
  } else {
    throw new HttpError(502, "AI_IMAGE_INVALID", "The image provider returned an unsupported image format.");
  }

  const filename = `${crypto.randomUUID()}.${extension}`;
  await fs.promises.writeFile(path.join(uploadDirectory, filename), bytes, { flag: "wx" });
  return { mediaUrl: `/media/${filename}`, contentType, sizeBytes: bytes.length };
}

async function readVideoReferenceImage(mediaUrl, uploadDirectory) {
  const match = /^\/media\/([0-9a-f-]{36}\.(jpg|png|webp))$/.exec(mediaUrl || "");
  if (!match) {
    throw new HttpError(400, "INVALID_REFERENCE_IMAGE", "Upload a Zyvo image first, then use it as the video reference.");
  }
  const filePath = path.join(uploadDirectory, match[1]);
  let stats;
  try {
    stats = await fs.promises.stat(filePath);
  } catch (error) {
    if (error.code === "ENOENT") throw new HttpError(404, "REFERENCE_IMAGE_NOT_FOUND", "The reference image was not found.");
    throw error;
  }
  if (!stats.isFile() || stats.size < 1 || stats.size > 10 * 1024 * 1024) {
    throw new HttpError(400, "REFERENCE_IMAGE_SIZE", "Reference images must be no larger than 10 MB.");
  }
  const bytes = await fs.promises.readFile(filePath);
  const mimeType = MEDIA_MIME_TYPES.get(match[2]);
  return `data:${mimeType};base64,${bytes.toString("base64")}`;
}

async function runVideoJob(db, uploadDirectory, jobId, prompt, duration, imageUrl) {
  db.prepare("UPDATE ai_jobs SET status = 'running', updated_at = ? WHERE id = ?")
    .run(nowIso(), jobId);
  try {
    const model = process.env.CLOUDFLARE_VIDEO_MODEL ||
      (imageUrl ? "runwayml/gen-4.5" : "alibaba/wan-3.0");
    const input = { prompt };
    if (/^runwayml\//i.test(model)) {
      input.duration = Math.max(2, Math.min(10, duration));
      input.ratio = process.env.CLOUDFLARE_VIDEO_RATIO || "1280:720";
      if (imageUrl) input.image_input = await readVideoReferenceImage(imageUrl, uploadDirectory);
    } else {
      if (imageUrl) {
        throw new HttpError(400, "VIDEO_MODEL_NO_IMAGE_INPUT", "The configured video model does not support reference images.");
      }
      input.duration = Math.max(1, Math.min(15, duration));
      input.ratio = process.env.CLOUDFLARE_VIDEO_RATIO || "adaptive";
      input.resolution = process.env.CLOUDFLARE_VIDEO_RESOLUTION || "480P";
    }

    const result = await cloudflareRun(model, input, 10 * 60 * 1000, true);
    const videoUrl = result.video || result.video_url;
    let parsedUrl;
    try {
      parsedUrl = new URL(videoUrl);
    } catch {
      throw new HttpError(502, "AI_VIDEO_INVALID", "The AI provider did not return a valid video URL.");
    }
    if (parsedUrl.protocol !== "https:" || parsedUrl.username || parsedUrl.password) {
      throw new HttpError(502, "AI_VIDEO_INVALID", "The AI provider returned an unsafe video URL.");
    }
    const response = await fetch(parsedUrl, { signal: AbortSignal.timeout(120000) });
    if (!response.ok) {
      throw new HttpError(502, "AI_VIDEO_DOWNLOAD_FAILED", `The generated video could not be downloaded (${response.status}).`);
    }
    const contentType = response.headers.get("content-type") || "";
    if (!contentType.startsWith("video/") && !/application\/octet-stream/i.test(contentType)) {
      throw new HttpError(502, "AI_VIDEO_INVALID", "The provider URL did not return a video.");
    }
    const bytes = Buffer.from(await response.arrayBuffer());
    if (bytes.length < 1000 || bytes.length > MEDIA_BODY_LIMIT_BYTES) {
      throw new HttpError(502, "AI_VIDEO_INVALID", "The generated video was empty or larger than 100 MB.");
    }
    const filename = `${crypto.randomUUID()}.mp4`;
    await fs.promises.writeFile(path.join(uploadDirectory, filename), bytes, { flag: "wx" });
    db.prepare("UPDATE ai_jobs SET status = 'done', media_url = ?, error_message = NULL, updated_at = ? WHERE id = ?")
      .run(`/media/${filename}`, nowIso(), jobId);
  } catch (error) {
    const message = error instanceof HttpError
      ? error.message
      : "Video generation failed. Check the provider configuration and try again.";
    console.error(`[Zyvo AI] video job ${jobId} failed: ${message}`);
    db.prepare("UPDATE ai_jobs SET status = 'failed', error_message = ?, updated_at = ? WHERE id = ?")
      .run(message, nowIso(), jobId);
  }
}

function createZyvoServer(options = {}) {
  const secret = options.secret || process.env.ZYVO_SESSION_SECRET;
  if (typeof secret !== "string" || Buffer.byteLength(secret) < 32) {
    throw new Error("Set ZYVO_SESSION_SECRET to a random value of at least 32 bytes.");
  }

  const configuredPath = (value, fallback) => {
    const candidate = value || fallback;

    return path.isAbsolute(candidate)
      ? candidate
      : path.resolve(__dirname, candidate);
  };
  const databasePath = configuredPath(
    options.databasePath || process.env.ZYVO_DATABASE_PATH,
    path.join("data", "zyvo.sqlite"),
  );
  const uploadDirectory = configuredPath(
    options.uploadDirectory || process.env.ZYVO_UPLOAD_DIRECTORY,
    "uploads",
  );
  const corsOrigins = options.corsOrigins || process.env.ZYVO_CORS_ORIGINS || "*";
  if (process.env.NODE_ENV === "production" && corsOrigins === "*") {
    throw new Error("Set ZYVO_CORS_ORIGINS to explicit app origins in production.");
  }
  const allowedOrigins = corsOrigins === "*" ? null : new Set(corsOrigins.split(",").map((x) => x.trim()));
  const db = options.db || openDatabase(databasePath);
  fs.mkdirSync(uploadDirectory, { recursive: true });

  const authAttempts = new Map();
  const spotifyTokenCache = { accessToken: null, expiresAt: 0 };
  const spotifyFetch = options.spotifyFetch || globalThis.fetch;
  const spotifyClientId = Object.hasOwn(options, "spotifyClientId")
    ? options.spotifyClientId
    : process.env.SPOTIFY_CLIENT_ID;
  const spotifyClientSecret = Object.hasOwn(options, "spotifyClientSecret")
    ? options.spotifyClientSecret
    : process.env.SPOTIFY_CLIENT_SECRET;
  const server = http.createServer(async (req, res) => {
    res.setHeader("X-Content-Type-Options", "nosniff");
    res.setHeader("X-Frame-Options", "DENY");
    res.setHeader("Referrer-Policy", "no-referrer");
    res.setHeader("Cross-Origin-Resource-Policy", "cross-origin");

    const origin = req.headers.origin;
    if (origin && allowedOrigins && !allowedOrigins.has(origin)) {
      sendJson(res, 403, { error: { code: "ORIGIN_NOT_ALLOWED", message: "This app origin is not allowed." } });
      return;
    }
    if (origin && !allowedOrigins) res.setHeader("Access-Control-Allow-Origin", "*");
    if (origin && allowedOrigins) {
      res.setHeader("Access-Control-Allow-Origin", origin);
      res.setHeader("Vary", "Origin");
    }
    res.setHeader("Access-Control-Allow-Methods", "GET, POST, PATCH, DELETE, OPTIONS");
    res.setHeader("Access-Control-Allow-Headers", "Authorization, Content-Type, Range");
    res.setHeader("Access-Control-Expose-Headers", "Accept-Ranges, Content-Range, Content-Length");

    if (req.method === "OPTIONS") {
      res.writeHead(204);
      res.end();
      return;
    }

    try {
      const requestUrl = new URL(req.url, "http://localhost");
      const route = requestUrl.pathname.split("/").filter(Boolean).map(decodeURIComponent);
      const method = req.method || "GET";

      if (method === "GET" && requestUrl.pathname === "/api/health") {
        sendJson(res, 200, { status: "ok", service: "zyvo-api", timestamp: nowIso() });
        return;
      }

      if (method === "POST" && requestUrl.pathname === "/api/webhooks/razorpay") {
        const webhookSecret = process.env.RAZORPAY_WEBHOOK_SECRET;
        if (!webhookSecret) {
          throw new HttpError(503, "PAYMENT_WEBHOOK_NOT_CONFIGURED", "Configure the Razorpay webhook secret on the backend.");
        }
        const rawBody = await readRawBody(req);
        const signature = req.headers["x-razorpay-signature"];
        if (!matchesHmac(webhookSecret, rawBody, signature)) {
          throw new HttpError(400, "INVALID_WEBHOOK_SIGNATURE", "The Razorpay webhook signature is invalid.");
        }
        let event;
        try {
          event = JSON.parse(rawBody.toString("utf8"));
        } catch {
          throw new HttpError(400, "INVALID_WEBHOOK_BODY", "The Razorpay webhook body is invalid.");
        }
        if (event.event === "payment.captured") {
          const payment = event.payload?.payment?.entity;
          if (!payment || typeof payment.id !== "string" || typeof payment.order_id !== "string") {
            throw new HttpError(400, "INVALID_WEBHOOK_BODY", "The captured payment details are missing.");
          }
          const order = markMarketOrderPaid(db, payment);
          sendJson(res, 200, { received: true, order: marketOrderView(order) });
          return;
        }
        sendJson(res, 200, { received: true });
        return;
      }

      if (method === "POST" && requestUrl.pathname === "/api/admin/seed-courses") {
        const configuredSecret = process.env.ZYVO_SEED_SECRET || "";
        if (!configuredSecret) {
          throw new HttpError(404, "ROUTE_NOT_FOUND", "This Zyvo API route does not exist.");
        }
        const suppliedSecret = String(req.headers["x-seed-secret"] || "");
        const expected = crypto.createHash("sha256").update(configuredSecret).digest();
        const supplied = crypto.createHash("sha256").update(suppliedSecret).digest();
        if (!crypto.timingSafeEqual(expected, supplied)) {
          throw new HttpError(403, "SEED_FORBIDDEN", "The seed secret is incorrect.");
        }
        const body = await readJson(req, 1024 * 1024);
        const result = await seedCourseCatalog(db, body.courses);
        sendJson(res, 200, result);
        return;
      }

      if (method === "POST" && requestUrl.pathname === "/api/auth/register") {
        const body = await readJson(req);
        const username = requireText(body.username, "username", 3, 30);
        if (!/^[a-zA-Z0-9._]+$/.test(username)) {
          throw new HttpError(400, "INVALID_USERNAME", "Use letters, numbers, dots, or underscores for your username.");
        }
        const email = requireText(body.email, "email", 5, 254).toLowerCase();
        if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
          throw new HttpError(400, "INVALID_EMAIL", "Enter a valid email address.");
        }
        const password = requirePassword(body.password);
        const displayName = requireText(body.displayName || username, "displayName", 1, 60);
        if (db.prepare("SELECT 1 FROM users WHERE username = ? OR email = ?").get(username, email)) {
          throw new HttpError(409, "ACCOUNT_EXISTS", "That username or email is already registered.");
        }

        const id = crypto.randomUUID();
        const salt = crypto.randomBytes(16);
        const passwordHash = await hashPassword(password, salt);
        const createdAt = nowIso();
        try {
          db.prepare(`
            INSERT INTO users (id, username, email, display_name, password_hash, password_salt, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?)
          `).run(id, username, email, displayName, passwordHash.toString("hex"), salt.toString("hex"), createdAt);
        } catch (error) {
          if (String(error.message).includes("UNIQUE constraint failed")) {
            throw new HttpError(409, "ACCOUNT_EXISTS", "That username or email is already registered.");
          }
          throw error;
        }

        const user = db.prepare("SELECT * FROM users WHERE id = ?").get(id);
        const session = issueSession(db, user.id, secret);
        sendJson(res, 201, { user: publicUser(user), ...session });
        return;
      }

      if (method === "POST" && requestUrl.pathname === "/api/auth/login") {
        const body = await readJson(req);
        const identity = requireText(body.identity, "identity", 3, 254);
        if (typeof body.password !== "string" || body.password.length === 0 || body.password.length > 128) {
          throw new HttpError(400, "INVALID_PASSWORD", "Password is required.");
        }
        const password = body.password;
        enforceLoginLimit(authAttempts, requestAddress(req));
        const user = db.prepare("SELECT * FROM users WHERE username = ? OR email = ?")
          .get(identity, identity.toLowerCase());
        if (!user) {
          recordLoginFailure(authAttempts, requestAddress(req));
          throw new HttpError(401, "INVALID_CREDENTIALS", "Username/email or password is incorrect.");
        }
        const suppliedHash = await hashPassword(password, Buffer.from(user.password_salt, "hex"));
        const storedHash = Buffer.from(user.password_hash, "hex");
        if (suppliedHash.length !== storedHash.length || !crypto.timingSafeEqual(suppliedHash, storedHash)) {
          recordLoginFailure(authAttempts, requestAddress(req));
          throw new HttpError(401, "INVALID_CREDENTIALS", "Username/email or password is incorrect.");
        }
        authAttempts.delete(requestAddress(req));
        const session = issueSession(db, user.id, secret);
        sendJson(res, 200, { user: publicUser(user), ...session });
        return;
      }

      if (route[0] === "media" && route.length === 2 && ["GET", "HEAD"].includes(method)) {
        await serveMedia(req, res, uploadDirectory, route[1]);
        return;
      }

      const auth = authenticate(req, db, secret);

      if (method === "GET" && requestUrl.pathname === "/api/music/search") {
        const query = requireText(requestUrl.searchParams.get("q"), "q", 2, 100);
        const items = await searchSpotifyTracks(
          query,
          spotifyClientId,
          spotifyClientSecret,
          spotifyFetch,
          spotifyTokenCache,
        );
        sendJson(res, 200, { provider: "spotify", items });
        return;
      }

      if (method === "POST" && requestUrl.pathname === "/api/auth/logout") {
        db.prepare("DELETE FROM sessions WHERE id = ?").run(auth.jti);
        sendJson(res, 200, { signedOut: true });
        return;
      }

      if (method === "GET" && requestUrl.pathname === "/api/me") {
        const user = db.prepare("SELECT * FROM users WHERE id = ?").get(auth.sub);
        if (!user) throw new HttpError(401, "ACCOUNT_NOT_FOUND", "Your account is no longer available.");
        sendJson(res, 200, { user: publicUser(user) });
        return;
      }

      if (method === "GET" && requestUrl.pathname === "/api/me/summary") {
        const summary = db.prepare(`
          SELECT
            (SELECT COUNT(*) FROM follows WHERE followed_id = ?) AS followers,
            (SELECT COUNT(*) FROM follows WHERE follower_id = ?) AS following,
            (SELECT COUNT(*) FROM posts WHERE author_id = ?) AS posts,
            (SELECT COUNT(*) FROM posts WHERE author_id = ? AND content_type = 'video') AS videos,
            (SELECT COUNT(*) FROM posts WHERE author_id = ? AND content_type = 'audio') AS tracks,
            (SELECT COUNT(*) FROM saved_posts WHERE user_id = ?) AS saved_items,
            (SELECT COUNT(*) FROM playlists WHERE user_id = ?) AS playlists,
            (SELECT COUNT(*) FROM courses WHERE creator_id = ?) AS courses_created,
            (SELECT COUNT(*) FROM enrollments WHERE user_id = ?) AS courses_enrolled,
            (SELECT COUNT(*) FROM applications WHERE user_id = ?) AS applications,
            (SELECT COALESCE(SUM(h.watch_count), 0)
              FROM posts p LEFT JOIN watch_history h ON h.post_id = p.id
              WHERE p.author_id = ? AND p.content_type = 'video') AS total_views,
            (SELECT COUNT(DISTINCT h.user_id)
              FROM posts p JOIN watch_history h ON h.post_id = p.id
              WHERE p.author_id = ? AND p.content_type = 'video') AS unique_viewers
        `).get(...Array(12).fill(auth.sub));
        sendJson(res, 200, {
          summary: {
            followers: summary.followers,
            following: summary.following,
            posts: summary.posts,
            videos: summary.videos,
            tracks: summary.tracks,
            savedItems: summary.saved_items,
            playlists: summary.playlists,
            coursesCreated: summary.courses_created,
            coursesEnrolled: summary.courses_enrolled,
            applications: summary.applications,
            totalViews: summary.total_views,
            uniqueViewers: summary.unique_viewers,
          },
        });
        return;
      }

      if (method === "GET" && requestUrl.pathname === "/api/me/saved") {
        const rows = db.prepare(`
          SELECT p.*, u.username, u.display_name, u.avatar_url,
            (SELECT COUNT(*) FROM likes l WHERE l.post_id = p.id) AS like_count,
            (SELECT COUNT(*) FROM comments c WHERE c.post_id = p.id) AS comment_count,
            (SELECT COALESCE(SUM(w.watch_count), 0) FROM watch_history w WHERE w.post_id = p.id) AS view_count,
            EXISTS(SELECT 1 FROM likes l WHERE l.post_id = p.id AND l.user_id = ?) AS liked_by_me,
            (p.author_id = ?) AS owned_by_me,
            EXISTS(SELECT 1 FROM follows f WHERE f.follower_id = ? AND f.followed_id = p.author_id) AS followed_by_me,
            1 AS saved_by_me
          FROM saved_posts s
          JOIN posts p ON p.id = s.post_id
          JOIN users u ON u.id = p.author_id
          WHERE s.user_id = ?
          ORDER BY s.created_at DESC LIMIT ?
        `).all(auth.sub, auth.sub, auth.sub, auth.sub, parseLimit(requestUrl.searchParams.get("limit")));
        sendJson(res, 200, { items: rows.map(feedPost) });
        return;
      }

      if (method === "GET" && requestUrl.pathname === "/api/me/watch-history") {
        const rows = db.prepare(`
          SELECT p.*, u.username, u.display_name, u.avatar_url,
            (SELECT COUNT(*) FROM likes l WHERE l.post_id = p.id) AS like_count,
            (SELECT COUNT(*) FROM comments c WHERE c.post_id = p.id) AS comment_count,
            (SELECT COALESCE(SUM(w.watch_count), 0) FROM watch_history w WHERE w.post_id = p.id) AS view_count,
            EXISTS(SELECT 1 FROM likes l WHERE l.post_id = p.id AND l.user_id = ?) AS liked_by_me,
            EXISTS(SELECT 1 FROM saved_posts s WHERE s.post_id = p.id AND s.user_id = ?) AS saved_by_me,
            (p.author_id = ?) AS owned_by_me,
            EXISTS(SELECT 1 FROM follows f WHERE f.follower_id = ? AND f.followed_id = p.author_id) AS followed_by_me
          FROM watch_history h
          JOIN posts p ON p.id = h.post_id
          JOIN users u ON u.id = p.author_id
          WHERE h.user_id = ?
          ORDER BY h.last_watched_at DESC LIMIT ?
        `).all(auth.sub, auth.sub, auth.sub, auth.sub, auth.sub, parseLimit(requestUrl.searchParams.get("limit")));
        sendJson(res, 200, { items: rows.map(feedPost) });
        return;
      }

      if (method === "GET" && requestUrl.pathname === "/api/me/uploads") {
        const contentType = requestUrl.searchParams.get("type");
        if (contentType && !["post", "video", "story", "audio"].includes(contentType)) {
          throw new HttpError(400, "INVALID_CONTENT_TYPE", "type must be post, video, story, or audio.");
        }
        const filters = ["p.author_id = ?"];
        const parameters = [auth.sub, auth.sub, auth.sub, auth.sub, auth.sub];
        if (contentType) {
          filters.push("p.content_type = ?");
          parameters.push(contentType);
        }
        parameters.push(parseLimit(requestUrl.searchParams.get("limit")));
        const rows = db.prepare(`
          SELECT p.*, u.username, u.display_name, u.avatar_url,
            (SELECT COUNT(*) FROM likes l WHERE l.post_id = p.id) AS like_count,
            (SELECT COUNT(*) FROM comments c WHERE c.post_id = p.id) AS comment_count,
            (SELECT COALESCE(SUM(w.watch_count), 0) FROM watch_history w WHERE w.post_id = p.id) AS view_count,
            EXISTS(SELECT 1 FROM likes l WHERE l.post_id = p.id AND l.user_id = ?) AS liked_by_me,
            EXISTS(SELECT 1 FROM saved_posts s WHERE s.post_id = p.id AND s.user_id = ?) AS saved_by_me,
            (p.author_id = ?) AS owned_by_me,
            EXISTS(SELECT 1 FROM follows f WHERE f.follower_id = ? AND f.followed_id = p.author_id) AS followed_by_me
          FROM posts p JOIN users u ON u.id = p.author_id
          WHERE ${filters.join(" AND ")}
          ORDER BY p.created_at DESC LIMIT ?
        `).all(...parameters);
        sendJson(res, 200, { items: rows.map(feedPost) });
        return;
      }

      if (method === "DELETE" && requestUrl.pathname === "/api/me/watch-history") {
        db.prepare("DELETE FROM watch_history WHERE user_id = ?").run(auth.sub);
        sendJson(res, 200, { cleared: true });
        return;
      }

      if (method === "GET" && requestUrl.pathname === "/api/me/creator-analytics") {
        const analytics = db.prepare(`
          SELECT
            COUNT(DISTINCT p.id) AS video_count,
            COALESCE(SUM(v.watch_count), 0) AS total_views,
            COUNT(DISTINCT v.user_id) AS unique_viewers,
            (SELECT COUNT(*) FROM likes l JOIN posts lp ON lp.id = l.post_id
              WHERE lp.author_id = ? AND lp.content_type = 'video') AS total_likes,
            (SELECT COUNT(*) FROM comments c JOIN posts cp ON cp.id = c.post_id
              WHERE cp.author_id = ? AND cp.content_type = 'video') AS total_comments
          FROM posts p
          LEFT JOIN watch_history v ON v.post_id = p.id
          WHERE p.author_id = ? AND p.content_type = 'video'
        `).get(auth.sub, auth.sub, auth.sub);
        sendJson(res, 200, {
          analytics: {
            videoCount: analytics.video_count,
            totalViews: analytics.total_views,
            uniqueViewers: analytics.unique_viewers,
            totalLikes: analytics.total_likes,
            totalComments: analytics.total_comments,
          },
        });
        return;
      }

      if (method === "GET" && requestUrl.pathname === "/api/me/playlists") {
        const items = db.prepare(`
          SELECT p.id, p.title, p.created_at,
            COUNT(i.post_id) AS item_count
          FROM playlists p LEFT JOIN playlist_items i ON i.playlist_id = p.id
          WHERE p.user_id = ?
          GROUP BY p.id
          ORDER BY p.created_at DESC
        `).all(auth.sub).map((playlist) => ({
          id: playlist.id,
          title: playlist.title,
          createdAt: playlist.created_at,
          itemCount: playlist.item_count,
        }));
        sendJson(res, 200, { items });
        return;
      }

      if (method === "POST" && requestUrl.pathname === "/api/me/playlists") {
        const body = await readJson(req);
        const title = requireText(body.title, "title", 1, 80);
        const id = crypto.randomUUID();
        const createdAt = nowIso();
        try {
          db.prepare("INSERT INTO playlists (id, user_id, title, created_at) VALUES (?, ?, ?, ?)")
            .run(id, auth.sub, title, createdAt);
        } catch (error) {
          if (String(error.message).includes("UNIQUE constraint failed")) {
            throw new HttpError(409, "PLAYLIST_EXISTS", "You already have a playlist with that name.");
          }
          throw error;
        }
        sendJson(res, 201, { playlist: { id, title, createdAt, itemCount: 0 } });
        return;
      }

      if (method === "GET" && route[0] === "api" && route[1] === "me" &&
          route[2] === "playlists" && route.length === 4) {
        const playlist = db.prepare("SELECT id, title, created_at FROM playlists WHERE id = ? AND user_id = ?")
          .get(route[3], auth.sub);
        if (!playlist) throw new HttpError(404, "PLAYLIST_NOT_FOUND", "This playlist was not found.");
        const items = db.prepare(`
          SELECT p.*, u.username, u.display_name, u.avatar_url,
            (SELECT COUNT(*) FROM likes l WHERE l.post_id = p.id) AS like_count,
            (SELECT COUNT(*) FROM comments c WHERE c.post_id = p.id) AS comment_count,
            (SELECT COALESCE(SUM(w.watch_count), 0) FROM watch_history w WHERE w.post_id = p.id) AS view_count,
            EXISTS(SELECT 1 FROM likes l WHERE l.post_id = p.id AND l.user_id = ?) AS liked_by_me,
            EXISTS(SELECT 1 FROM saved_posts s WHERE s.post_id = p.id AND s.user_id = ?) AS saved_by_me,
            (p.author_id = ?) AS owned_by_me,
            EXISTS(SELECT 1 FROM follows f WHERE f.follower_id = ? AND f.followed_id = p.author_id) AS followed_by_me
          FROM playlist_items i
          JOIN posts p ON p.id = i.post_id
          JOIN users u ON u.id = p.author_id
          WHERE i.playlist_id = ?
          ORDER BY i.added_at DESC LIMIT 100
        `).all(auth.sub, auth.sub, auth.sub, auth.sub, playlist.id);
        sendJson(res, 200, {
          playlist: { id: playlist.id, title: playlist.title, createdAt: playlist.created_at },
          items: items.map(feedPost),
        });
        return;
      }

      if (method === "POST" && route[0] === "api" && route[1] === "me" &&
          route[2] === "playlists" && route.length === 5 && route[4] === "items") {
        const playlist = db.prepare("SELECT id FROM playlists WHERE id = ? AND user_id = ?").get(route[3], auth.sub);
        if (!playlist) throw new HttpError(404, "PLAYLIST_NOT_FOUND", "This playlist was not found.");
        const body = await readJson(req);
        const post = db.prepare("SELECT content_type FROM posts WHERE id = ?").get(body.postId);
        if (!post) throw new HttpError(404, "POST_NOT_FOUND", "This video or track was not found.");
        if (!["video", "audio"].includes(post.content_type)) {
          throw new HttpError(400, "UNSUPPORTED_PLAYLIST_ITEM", "Only videos and tracks can be added to playlists.");
        }
        db.prepare("INSERT OR IGNORE INTO playlist_items (playlist_id, post_id, added_at) VALUES (?, ?, ?)")
          .run(playlist.id, body.postId, nowIso());
        sendJson(res, 200, { added: true });
        return;
      }

      if (method === "DELETE" && route[0] === "api" && route[1] === "me" &&
          route[2] === "playlists" && route.length === 4) {
        const result = db.prepare("DELETE FROM playlists WHERE id = ? AND user_id = ?").run(route[3], auth.sub);
        if (result.changes === 0) throw new HttpError(404, "PLAYLIST_NOT_FOUND", "This playlist was not found.");
        sendJson(res, 200, { deleted: true });
        return;
      }

      if (method === "DELETE" && route[0] === "api" && route[1] === "me" &&
          route[2] === "playlists" && route.length === 6 && route[4] === "items") {
        const playlist = db.prepare("SELECT id FROM playlists WHERE id = ? AND user_id = ?").get(route[3], auth.sub);
        if (!playlist) throw new HttpError(404, "PLAYLIST_NOT_FOUND", "This playlist was not found.");
        db.prepare("DELETE FROM playlist_items WHERE playlist_id = ? AND post_id = ?")
          .run(playlist.id, route[5]);
        sendJson(res, 200, { removed: true });
        return;
      }

      if (method === "GET" && requestUrl.pathname === "/api/notifications") {
        const items = db.prepare(`
          SELECT n.id, n.notification_type, n.post_id, n.created_at, n.read_at,
            u.id AS actor_id, u.username, u.display_name, u.avatar_url
          FROM notifications n JOIN users u ON u.id = n.actor_id
          WHERE n.user_id = ?
          ORDER BY n.created_at DESC LIMIT 100
        `).all(auth.sub).map((notification) => ({
          id: notification.id,
          type: notification.notification_type,
          postId: notification.post_id,
          createdAt: notification.created_at,
          readAt: notification.read_at,
          actor: {
            id: notification.actor_id,
            username: notification.username,
            displayName: notification.display_name,
            avatarUrl: notification.avatar_url,
          },
        }));
        sendJson(res, 200, { items });
        return;
      }

      if (method === "POST" && requestUrl.pathname === "/api/notifications/read") {
        db.prepare("UPDATE notifications SET read_at = ? WHERE user_id = ? AND read_at IS NULL")
          .run(nowIso(), auth.sub);
        sendJson(res, 200, { markedRead: true });
        return;
      }

      if (method === "PATCH" && requestUrl.pathname === "/api/me") {
        const body = await readJson(req);
        const previousProfile = db.prepare("SELECT avatar_url, cover_url FROM users WHERE id = ?").get(auth.sub);
        const fields = [];
        const values = [];
        if (Object.hasOwn(body, "displayName")) {
          fields.push("display_name = ?");
          values.push(requireText(body.displayName, "displayName", 1, 60));
        }
        if (Object.hasOwn(body, "bio")) {
          if (typeof body.bio !== "string" || body.bio.length > 500) {
            throw new HttpError(400, "INVALID_INPUT", "bio must be 500 characters or fewer.");
          }
          fields.push("bio = ?");
          values.push(body.bio.trim());
        }
        if (Object.hasOwn(body, "avatarUrl")) {
          fields.push("avatar_url = ?");
          values.push(validateMediaUrl(body.avatarUrl, "avatarUrl", true));
        }
        if (Object.hasOwn(body, "coverUrl")) {
          fields.push("cover_url = ?");
          values.push(validateMediaUrl(body.coverUrl, "coverUrl", true));
        }
        if (Object.hasOwn(body, "websiteUrl")) {
          fields.push("website_url = ?");
          values.push(validateWebsiteUrl(body.websiteUrl));
        }
        if (fields.length === 0) throw new HttpError(400, "EMPTY_UPDATE", "Provide a profile field to update.");
        values.push(auth.sub);
        db.prepare(`UPDATE users SET ${fields.join(", ")} WHERE id = ?`).run(...values);
        const user = db.prepare("SELECT * FROM users WHERE id = ?").get(auth.sub);
        const oldMedia = [previousProfile.avatar_url, previousProfile.cover_url]
          .filter((url, index, list) => url && url !== (index === 0 ? user.avatar_url : user.cover_url));
        let mediaCleanupPending = false;
        for (const mediaUrl of new Set(oldMedia)) {
          const cleanup = await cleanupUnreferencedMedia(db, uploadDirectory, mediaUrl);
          mediaCleanupPending = mediaCleanupPending || cleanup.mediaCleanupPending;
        }
        sendJson(res, 200, { user: publicUser(user), mediaCleanupPending });
        return;
      }

      if (method === "POST" && requestUrl.pathname === "/api/media") {
        const media = await saveMedia(req, uploadDirectory);
        sendJson(res, 201, media);
        return;
      }

      if (method === "POST" && requestUrl.pathname === "/api/ai/story") {
        const body = await readJson(req);
        const prompt = requireText(body.prompt, "prompt", 1, 4000);
        const model = process.env.CLOUDFLARE_TEXT_MODEL || "@cf/google/gemma-4-26b-a4b-it";
        const result = await cloudflareRun(
          model,
          {
            messages: [
              { role: "system", content: "Write an original, engaging story based on the user's idea. Do not claim real events." },
              { role: "user", content: prompt },
            ],
            max_tokens: 1200,
            temperature: 0.8,
          },
          90000,
        );
        if (typeof result.response !== "string" || !result.response.trim()) {
          throw new HttpError(502, "AI_PROVIDER_EMPTY_RESPONSE", "The AI provider returned an empty story.");
        }
        sendJson(res, 200, { text: result.response.trim(), model });
        return;
      }

      if (method === "POST" && requestUrl.pathname === "/api/ai/image") {
        const body = await readJson(req);
        const prompt = requireText(body.prompt, "prompt", 1, 2000);
        const model = process.env.CLOUDFLARE_IMAGE_MODEL || "@cf/black-forest-labs/flux-1-schnell";
        const result = await cloudflareRun(model, { prompt, steps: 4 }, 120000);
        const media = await saveGeneratedImage(result.image, uploadDirectory);
        sendJson(res, 201, { ...media, model });
        return;
      }

      if (method === "POST" && requestUrl.pathname === "/api/ai/video") {
        const body = await readJson(req);
        const prompt = requireText(body.prompt, "prompt", 1, 2000);
        const duration = body.duration === undefined ? 5 : Number(body.duration);
        if (!Number.isInteger(duration) || duration < 2 || duration > 15) {
          throw new HttpError(400, "INVALID_DURATION", "duration must be a whole number from 2 to 15 seconds.");
        }
        const imageUrl = validateMediaUrl(body.imageUrl, "imageUrl", true);
        cloudflareCredentials();
        if (imageUrl) await readVideoReferenceImage(imageUrl, uploadDirectory);

        const id = crypto.randomUUID();
        const createdAt = nowIso();
        db.prepare(`
          INSERT INTO ai_jobs (id, user_id, job_type, status, prompt, created_at, updated_at)
          VALUES (?, ?, 'video', 'queued', ?, ?, ?)
        `).run(id, auth.sub, prompt, createdAt, createdAt);
        setImmediate(() => {
          runVideoJob(db, uploadDirectory, id, prompt, duration, imageUrl)
            .catch((error) => console.error(`[Zyvo AI] video job ${id} could not be updated:`, error));
        });
        sendJson(res, 202, { jobId: id, status: "queued" });
        return;
      }

      if (method === "GET" && route[0] === "api" && route[1] === "ai" &&
          route[2] === "jobs" && route.length === 4) {
        const job = db.prepare(`
          SELECT id, job_type, status, media_url, error_message, created_at, updated_at
          FROM ai_jobs WHERE id = ? AND user_id = ?
        `).get(route[3], auth.sub);
        if (!job) throw new HttpError(404, "AI_JOB_NOT_FOUND", "This generation job was not found.");
        sendJson(res, 200, {
          job: {
            id: job.id,
            type: job.job_type,
            status: job.status,
            mediaUrl: job.media_url,
            error: job.error_message,
            createdAt: job.created_at,
            updatedAt: job.updated_at,
          },
        });
        return;
      }

      if (method === "GET" && (requestUrl.pathname === "/api/feed" || requestUrl.pathname === "/api/posts")) {
        const limit = parseLimit(requestUrl.searchParams.get("limit"));
        const contentType = requestUrl.searchParams.get("type");
        if (contentType && !["post", "video", "story", "audio"].includes(contentType)) {
          throw new HttpError(400, "INVALID_CONTENT_TYPE", "type must be post, video, story, or audio.");
        }
        const category = requestUrl.searchParams.get("category");
        if (category && !categoriesBySlug.has(category)) {
          throw new HttpError(400, "INVALID_CATEGORY", "Choose a supported Zyvo category.");
        }
        const subcategory = requestUrl.searchParams.get("subcategory");
        if (subcategory && (!category || !categoriesBySlug.get(category).subcategories.includes(subcategory))) {
          throw new HttpError(400, "INVALID_SUBCATEGORY", "Choose a subcategory from the selected category.");
        }
        const searchQuery = requestUrl.searchParams.get("q")?.trim() || "";
        if (searchQuery.length > 100) {
          throw new HttpError(400, "INVALID_SEARCH", "Search text must be 100 characters or fewer.");
        }
        const sort = requestUrl.searchParams.get("sort") || "latest";
        if (!["latest", "trending"].includes(sort)) {
          throw new HttpError(400, "INVALID_SORT", "sort must be latest or trending.");
        }

        const source = requestUrl.searchParams.get("source");
        if (source && !["upload", "external"].includes(source)) {
          throw new HttpError(400, "INVALID_SOURCE", "source must be upload or external.");
        }

        const filters = ["p.publication_status = 'published'", "p.visibility = 'public'"];
        const parameters = [auth.sub, auth.sub, auth.sub, auth.sub];
        if (source) {
          filters.push("p.source_type = ?");
          parameters.push(source);
        }
        if (contentType) {
          filters.push("p.content_type = ?");
          parameters.push(contentType);
        }
        if (category) {
          filters.push("p.category = ?");
          parameters.push(category);
        }
        if (subcategory) {
          filters.push("p.subcategory = ?");
          parameters.push(subcategory);
        }
        if (searchQuery) {
          filters.push(`(
            instr(lower(p.body), lower(?)) > 0 OR
            instr(lower(COALESCE(p.title, '')), lower(?)) > 0 OR
            instr(lower(u.display_name), lower(?)) > 0 OR
            instr(lower(u.username), lower(?)) > 0 OR
            instr(lower(COALESCE(p.category, '')), lower(?)) > 0 OR
            instr(lower(COALESCE(p.subcategory, '')), lower(?)) > 0
          )`);
          parameters.push(searchQuery, searchQuery, searchQuery, searchQuery, searchQuery, searchQuery);
        }
        parameters.push(limit);
        const where = filters.length > 0 ? `WHERE ${filters.join(" AND ")}` : "";
        const order = sort === "trending"
          ? "like_count DESC, comment_count DESC, p.created_at DESC, p.id DESC"
          : "p.created_at DESC, p.id DESC";
        const rows = db.prepare(`
          SELECT p.*, u.username, u.display_name, u.avatar_url,
            (SELECT COUNT(*) FROM likes l WHERE l.post_id = p.id) AS like_count,
            (SELECT COUNT(*) FROM comments c WHERE c.post_id = p.id) AS comment_count,
            (SELECT COALESCE(SUM(w.watch_count), 0) FROM watch_history w WHERE w.post_id = p.id) AS view_count,
            EXISTS(SELECT 1 FROM likes l WHERE l.post_id = p.id AND l.user_id = ?) AS liked_by_me,
            EXISTS(SELECT 1 FROM saved_posts s WHERE s.post_id = p.id AND s.user_id = ?) AS saved_by_me,
            (p.author_id = ?) AS owned_by_me,
            EXISTS(SELECT 1 FROM follows f WHERE f.follower_id = ? AND f.followed_id = p.author_id) AS followed_by_me
          FROM posts p JOIN users u ON u.id = p.author_id
          ${where}
          ORDER BY ${order} LIMIT ?
        `).all(...parameters);
        sendJson(res, 200, { items: rows.map(feedPost) });
        return;
      }

      if (method === "POST" && requestUrl.pathname === "/api/videos/external") {
        const body = await readJson(req);
        const source = parseExternalVideoUrl(body.url);
        const title = validateVideoTitle(body.title, true);
        const text = typeof body.body === "string" ? body.body.trim() : "";
        if (text.length > 5000) throw new HttpError(400, "INVALID_INPUT", "Description must be 5000 characters or fewer.");
        const thumbnailUrl = validateThumbnailUrl(body.thumbnailUrl);
        const category = validateCategory(body.category, true);
        const subcategory = validateSubcategory(category, body.subcategory, true);
        const tags = validateTags(body.tags);
        const visibility = validateVisibility(body.visibility);
        const id = crypto.randomUUID();
        const createdAt = nowIso();
        db.prepare(`
          INSERT INTO posts (
            id, author_id, content_type, source_type, title, body, media_url, thumbnail_url,
            external_platform, external_video_id, external_url, tags_json, visibility,
            category, subcategory, created_at
          ) VALUES (?, ?, 'video', 'external', ?, ?, NULL, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        `).run(
          id, auth.sub, title, text, thumbnailUrl,
          source.platform, source.videoId, source.canonicalUrl,
          JSON.stringify(tags), visibility, category, subcategory, createdAt,
        );
        sendJson(res, 201, { post: getFeedPost(db, id, auth.sub) });
        return;
      }

      if (method === "POST" && requestUrl.pathname === "/api/posts") {
        const body = await readJson(req);
        const contentType = body.contentType || "post";
        if (!["post", "video", "story", "audio"].includes(contentType)) {
          throw new HttpError(400, "INVALID_CONTENT_TYPE", "contentType must be post, video, story, or audio.");
        }
        const text = typeof body.body === "string" ? body.body.trim() : "";
        if (text.length > 5000) throw new HttpError(400, "INVALID_INPUT", "Post text must be 5000 characters or fewer.");
        const mediaUrl = validateMediaUrl(body.mediaUrl, "mediaUrl", true);
        const category = validateCategory(body.category, true);
        const subcategory = validateSubcategory(category, body.subcategory, true);
        if (["video", "audio"].includes(contentType) && !mediaUrl) {
          throw new HttpError(400, "MEDIA_REQUIRED", "A video or audio post must include uploaded media.");
        }
        if (!text && !mediaUrl) throw new HttpError(400, "EMPTY_POST", "Add text or upload media before posting.");
        const isVideo = contentType === "video";
        const title = isVideo ? validateVideoTitle(body.title, false) : "";
        const thumbnailUrl = isVideo ? validateThumbnailUrl(body.thumbnailUrl) : null;
        const tags = isVideo ? validateTags(body.tags) : [];
        const visibility = isVideo ? validateVisibility(body.visibility) : "public";
        const id = crypto.randomUUID();
        const createdAt = nowIso();
        db.prepare(`
          INSERT INTO posts (
            id, author_id, content_type, source_type, title, body, media_url, thumbnail_url,
            tags_json, visibility, category, subcategory, created_at
          ) VALUES (?, ?, ?, 'upload', ?, ?, ?, ?, ?, ?, ?, ?, ?)
        `).run(
          id, auth.sub, contentType, title, text, mediaUrl, thumbnailUrl,
          JSON.stringify(tags), visibility, category, subcategory, createdAt,
        );
        sendJson(res, 201, { post: getFeedPost(db, id, auth.sub) });
        return;
      }

      if (route[0] === "api" && route[1] === "posts" &&
          route.length === 4 && route[3] === "watch" && method === "POST") {
        const post = db.prepare("SELECT content_type FROM posts WHERE id = ?").get(route[2]);
        if (!post) throw new HttpError(404, "POST_NOT_FOUND", "This video was not found.");
        if (post.content_type !== "video") {
          throw new HttpError(400, "NOT_A_VIDEO", "Watch history is only available for videos.");
        }
        db.prepare(`
          INSERT INTO watch_history (user_id, post_id, last_watched_at, watch_count)
          VALUES (?, ?, ?, 1)
          ON CONFLICT(user_id, post_id) DO UPDATE SET
            last_watched_at = excluded.last_watched_at,
            watch_count = watch_history.watch_count + 1
        `).run(auth.sub, route[2], nowIso());
        sendJson(res, 200, { recorded: true });
        return;
      }

      if (route[0] === "api" && route[1] === "posts" && route.length >= 3) {
        const postId = route[2];
        ensurePost(db, postId);
        if (route.length === 3 && method === "DELETE") {
          const post = db.prepare("SELECT author_id, media_url, thumbnail_url FROM posts WHERE id = ?").get(postId);
          if (post.author_id !== auth.sub) {
            throw new HttpError(403, "POST_NOT_OWNED", "You can only delete your own posts.");
          }
          db.prepare("DELETE FROM posts WHERE id = ? AND author_id = ?").run(postId, auth.sub);
          const cleanup = await cleanupUnreferencedMedia(db, uploadDirectory, post.media_url);
          const thumbnailCleanup = await cleanupUnreferencedMedia(db, uploadDirectory, post.thumbnail_url);
          sendJson(res, 200, {
            deleted: true,
            ...cleanup,
            thumbnailCleanupPending: thumbnailCleanup.mediaCleanupPending,
          });
          return;
        }
        if (route.length === 4 && route[3] === "like" && method === "POST") {
          const inserted = db.prepare("INSERT OR IGNORE INTO likes (user_id, post_id, created_at) VALUES (?, ?, ?)")
            .run(auth.sub, postId, nowIso());
          if (inserted.changes > 0) {
            const post = db.prepare("SELECT author_id FROM posts WHERE id = ?").get(postId);
            if (post.author_id !== auth.sub) {
              db.prepare(`
                INSERT OR IGNORE INTO notifications (id, user_id, actor_id, notification_type, post_id, created_at)
                VALUES (?, ?, ?, 'like', ?, ?)
              `).run(crypto.randomUUID(), post.author_id, auth.sub, postId, nowIso());
            }
          }
          sendJson(res, 200, { post: getFeedPost(db, postId, auth.sub) });
          return;
        }
        if (route.length === 4 && route[3] === "like" && method === "DELETE") {
          db.prepare("DELETE FROM likes WHERE user_id = ? AND post_id = ?").run(auth.sub, postId);
          sendJson(res, 200, { post: getFeedPost(db, postId, auth.sub) });
          return;
        }
        if (route.length === 4 && route[3] === "save" && method === "POST") {
          db.prepare("INSERT OR IGNORE INTO saved_posts (user_id, post_id, created_at) VALUES (?, ?, ?)")
            .run(auth.sub, postId, nowIso());
          sendJson(res, 200, { saved: true });
          return;
        }
        if (route.length === 4 && route[3] === "save" && method === "DELETE") {
          db.prepare("DELETE FROM saved_posts WHERE user_id = ? AND post_id = ?").run(auth.sub, postId);
          sendJson(res, 200, { saved: false });
          return;
        }
        if (route.length === 4 && route[3] === "comments" && method === "GET") {
          const items = db.prepare(`
            SELECT c.id, c.body, c.created_at, u.id AS user_id, u.username, u.display_name, u.avatar_url
            FROM comments c JOIN users u ON u.id = c.author_id
            WHERE c.post_id = ? ORDER BY c.created_at ASC LIMIT 100
          `).all(postId).map((comment) => ({
            id: comment.id,
            body: comment.body,
            createdAt: comment.created_at,
            author: { id: comment.user_id, username: comment.username, displayName: comment.display_name, avatarUrl: comment.avatar_url },
          }));
          sendJson(res, 200, { items });
          return;
        }
        if (route.length === 4 && route[3] === "comments" && method === "POST") {
          const body = await readJson(req);
          const text = requireText(body.body, "body", 1, 2000);
          const id = crypto.randomUUID();
          const createdAt = nowIso();
          db.prepare("INSERT INTO comments (id, post_id, author_id, body, created_at) VALUES (?, ?, ?, ?, ?)")
            .run(id, postId, auth.sub, text, createdAt);
          const post = db.prepare("SELECT author_id FROM posts WHERE id = ?").get(postId);
          if (post.author_id !== auth.sub) {
            db.prepare(`
              INSERT OR IGNORE INTO notifications (id, user_id, actor_id, notification_type, post_id, created_at)
              VALUES (?, ?, ?, 'comment', ?, ?)
            `).run(crypto.randomUUID(), post.author_id, auth.sub, postId, createdAt);
          }
          sendJson(res, 201, { comment: { id, body: text, createdAt } });
          return;
        }
      }

      if (route[0] === "api" && route[1] === "users" && route.length === 3 && method === "GET") {
        const user = db.prepare(`
          SELECT u.*,
            (SELECT COUNT(*) FROM follows f WHERE f.followed_id = u.id) AS follower_count,
            (SELECT COUNT(*) FROM follows f WHERE f.follower_id = u.id) AS following_count,
            EXISTS(SELECT 1 FROM follows f WHERE f.follower_id = ? AND f.followed_id = u.id) AS followed_by_me
          FROM users u WHERE u.id = ?
        `).get(auth.sub, route[2]);
        if (!user) throw new HttpError(404, "USER_NOT_FOUND", "This Zyvo account was not found.");
        sendJson(res, 200, {
          user: {
            ...publicUser(user),
            followerCount: user.follower_count,
            followingCount: user.following_count,
            followedByMe: Boolean(user.followed_by_me),
          },
        });
        return;
      }

      if (requestUrl.pathname === "/api/me/following" && method === "GET") {
        const items = db.prepare(`
          SELECT u.*,
            (SELECT COUNT(*) FROM follows f WHERE f.followed_id = u.id) AS follower_count,
            (SELECT COUNT(*) FROM follows f WHERE f.follower_id = u.id) AS following_count,
            1 AS followed_by_me
          FROM follows mine
          JOIN users u ON u.id = mine.followed_id
          WHERE mine.follower_id = ?
          ORDER BY mine.created_at DESC LIMIT ?
        `).all(auth.sub, parseLimit(requestUrl.searchParams.get("limit"))).map((user) => ({
          ...publicUser(user),
          followerCount: user.follower_count,
          followingCount: user.following_count,
          followedByMe: true,
        }));
        sendJson(res, 200, { items });
        return;
      }

      if (route[0] === "api" && route[1] === "users" && route.length === 4 &&
          route[3] === "follow" && method === "POST") {
        if (route[2] === auth.sub) throw new HttpError(400, "CANNOT_FOLLOW_SELF", "You cannot follow your own account.");
        if (!db.prepare("SELECT 1 FROM users WHERE id = ?").get(route[2])) {
          throw new HttpError(404, "USER_NOT_FOUND", "This Zyvo account was not found.");
        }
        const inserted = db.prepare("INSERT OR IGNORE INTO follows (follower_id, followed_id, created_at) VALUES (?, ?, ?)")
          .run(auth.sub, route[2], nowIso());
        if (inserted.changes > 0) {
          db.prepare(`
            INSERT OR IGNORE INTO notifications (id, user_id, actor_id, notification_type, created_at)
            VALUES (?, ?, ?, 'follow', ?)
          `).run(crypto.randomUUID(), route[2], auth.sub, nowIso());
        }
        sendJson(res, 200, { following: true });
        return;
      }

      if (route[0] === "api" && route[1] === "users" && route.length === 4 &&
          route[3] === "follow" && method === "DELETE") {
        db.prepare("DELETE FROM follows WHERE follower_id = ? AND followed_id = ?").run(auth.sub, route[2]);
        sendJson(res, 200, { following: false });
        return;
      }

      if (requestUrl.pathname === "/api/market/products" && method === "GET") {
        const limit = parseLimit(requestUrl.searchParams.get("limit"));
        const items = db.prepare(`
          SELECT p.*, u.username AS seller_username, u.display_name AS seller_display_name
          FROM products p JOIN users u ON u.id = p.seller_id
          WHERE p.deleted_at IS NULL
            AND NOT EXISTS (SELECT 1 FROM courses c WHERE c.product_id = p.id)
          ORDER BY p.created_at DESC LIMIT ?
        `).all(limit).map((row) => productView(row, auth.sub));
        sendJson(res, 200, { items });
        return;
      }

      if (requestUrl.pathname === "/api/market/products" && method === "POST") {
        const body = await readJson(req);
        const title = requireText(body.title, "title", 2, 120);
        const description = typeof body.description === "string" ? body.description.trim() : "";
        if (description.length > 4000) throw new HttpError(400, "INVALID_INPUT", "description must be 4000 characters or fewer.");
        if (!Number.isSafeInteger(body.priceMinor) || body.priceMinor < 0 || body.priceMinor > 1000000000) {
          throw new HttpError(400, "INVALID_PRICE", "priceMinor must be a non-negative integer in the smallest currency unit.");
        }
        const imageUrl = validateMediaUrl(body.imageUrl, "imageUrl", true);
        const id = crypto.randomUUID();
        const createdAt = nowIso();
        db.prepare("INSERT INTO products (id, seller_id, title, description, price_minor, image_url, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)")
          .run(id, auth.sub, title, description, body.priceMinor, imageUrl, createdAt);
        sendJson(res, 201, {
          product: productView(db.prepare(`
            SELECT p.*, u.username AS seller_username, u.display_name AS seller_display_name
            FROM products p JOIN users u ON u.id = p.seller_id WHERE p.id = ?
          `).get(id), auth.sub),
        });
        return;
      }

      if (route[0] === "api" && route[1] === "market" && route[2] === "products" &&
          route.length === 4 && method === "DELETE") {
        const product = db.prepare("SELECT id, seller_id FROM products WHERE id = ?").get(route[3]);
        if (!product) throw new HttpError(404, "PRODUCT_NOT_FOUND", "This product was not found.");
        if (product.seller_id !== auth.sub) {
          throw new HttpError(403, "PRODUCT_NOT_OWNED", "Only the seller can delete this product.");
        }
        if (db.prepare("SELECT 1 FROM courses WHERE product_id = ?").get(product.id)) {
          throw new HttpError(409, "COURSE_PRODUCT", "Course purchases are managed through the course catalog.");
        }
        const deletedAt = nowIso();
        db.exec("BEGIN IMMEDIATE");
        try {
          db.prepare("UPDATE products SET deleted_at = ? WHERE id = ? AND seller_id = ?")
            .run(deletedAt, product.id, auth.sub);
          db.prepare("DELETE FROM cart_items WHERE product_id = ?").run(product.id);
          db.exec("COMMIT");
        } catch (error) {
          db.exec("ROLLBACK");
          throw error;
        }
        sendJson(res, 200, { deleted: true });
        return;
      }

      if (route[0] === "api" && route[1] === "market" && route[2] === "cart" && route.length === 3 && method === "GET") {
        const items = db.prepare(`
          SELECT c.quantity, p.id AS product_id, p.title, p.price_minor, p.currency, p.image_url
          FROM cart_items c JOIN products p ON p.id = c.product_id
          WHERE c.user_id = ? AND p.deleted_at IS NULL
            AND NOT EXISTS (
              SELECT 1 FROM courses course
              WHERE course.product_id = p.id AND course.archived_at IS NOT NULL
            )
          ORDER BY c.updated_at DESC
        `).all(auth.sub).map((row) => ({
          productId: row.product_id,
          title: row.title,
          unitPriceMinor: row.price_minor,
          currency: row.currency,
          imageUrl: row.image_url,
          quantity: row.quantity,
          lineTotalMinor: row.price_minor * row.quantity,
        }));
        sendJson(res, 200, { items, totalMinor: items.reduce((total, item) => total + item.lineTotalMinor, 0) });
        return;
      }

      if (route[0] === "api" && route[1] === "market" && route[2] === "cart" && route.length === 3 && method === "POST") {
        const body = await readJson(req);
        if (typeof body.productId !== "string" || !Number.isInteger(body.quantity) || body.quantity < 1 || body.quantity > 20) {
          throw new HttpError(400, "INVALID_CART_ITEM", "Provide a productId and a quantity from 1 to 20.");
        }
        if (!db.prepare(`
          SELECT 1 FROM products p
          WHERE p.id = ? AND p.deleted_at IS NULL
            AND NOT EXISTS (
              SELECT 1 FROM courses c
              WHERE c.product_id = p.id AND c.archived_at IS NOT NULL
            )
        `).get(body.productId)) {
          throw new HttpError(404, "PRODUCT_NOT_FOUND", "This product is no longer available.");
        }
        db.prepare(`
          INSERT INTO cart_items (user_id, product_id, quantity, updated_at) VALUES (?, ?, ?, ?)
          ON CONFLICT(user_id, product_id) DO UPDATE SET quantity = excluded.quantity, updated_at = excluded.updated_at
        `).run(auth.sub, body.productId, body.quantity, nowIso());
        sendJson(res, 200, { cartUpdated: true });
        return;
      }

      if (route[0] === "api" && route[1] === "market" && route[2] === "cart" &&
          route.length === 4 && method === "DELETE") {
        db.prepare("DELETE FROM cart_items WHERE user_id = ? AND product_id = ?").run(auth.sub, route[3]);
        sendJson(res, 200, { cartUpdated: true });
        return;
      }

      if (requestUrl.pathname === "/api/market/checkout" && method === "POST") {
        const config = razorpayConfig();
        const hasBody = Number(req.headers["content-length"] || 0) > 0;
        const checkoutBody = hasBody ? await readJson(req) : {};
        const requestedProductId = checkoutBody.productId === undefined
          ? null
          : requireText(checkoutBody.productId, "productId", 1, 80);
        let items;
        if (requestedProductId) {
          const product = db.prepare(`
            SELECT p.id AS product_id, p.title, p.price_minor, p.currency
            FROM products p
            WHERE p.id = ? AND p.deleted_at IS NULL
              AND NOT EXISTS (
                SELECT 1 FROM courses c
                WHERE c.product_id = p.id AND c.archived_at IS NOT NULL
              )
          `)
            .get(requestedProductId);
          if (!product) throw new HttpError(404, "PRODUCT_NOT_FOUND", "This product or course was not found.");
          items = [{ ...product, quantity: 1 }];
        } else {
          items = db.prepare(`
            SELECT c.product_id, c.quantity, p.title, p.price_minor, p.currency
            FROM cart_items c JOIN products p ON p.id = c.product_id
            WHERE c.user_id = ? AND p.deleted_at IS NULL
              AND NOT EXISTS (
                SELECT 1 FROM courses course
                WHERE course.product_id = p.id AND course.archived_at IS NOT NULL
              )
            ORDER BY c.updated_at DESC
          `).all(auth.sub);
        }
        if (items.length === 0) throw new HttpError(400, "EMPTY_CART", "Add products to your cart before checkout.");
        if (items.some((item) => item.currency !== "INR")) {
          throw new HttpError(400, "UNSUPPORTED_CURRENCY", "All cart items must use INR.");
        }
        const amount = items.reduce((total, item) => total + item.price_minor * item.quantity, 0);
        if (!Number.isSafeInteger(amount) || amount < 100) {
          throw new HttpError(400, "INVALID_ORDER_AMOUNT", "The cart total must be at least ₹1.00.");
        }

        const id = crypto.randomUUID();
        const createdAt = nowIso();
        db.prepare(`
          INSERT INTO market_orders (id, user_id, amount_minor, currency, status, created_at, updated_at)
          VALUES (?, ?, ?, 'INR', 'pending', ?, ?)
        `).run(id, auth.sub, amount, createdAt, createdAt);
        const addOrderItem = db.prepare(`
          INSERT INTO market_order_items (order_id, product_id, title, unit_price_minor, quantity)
          VALUES (?, ?, ?, ?, ?)
        `);
        for (const item of items) {
          addOrderItem.run(id, item.product_id, item.title, item.price_minor, item.quantity);
        }

        let providerOrder;
        try {
          providerOrder = await razorpayRequest("orders", config, {
            method: "POST",
            body: JSON.stringify({
              amount,
              currency: "INR",
              receipt: `zyvo_${id.replaceAll("-", "")}`,
              notes: { zyvo_order_id: id },
            }),
          });
        } catch (error) {
          db.prepare("UPDATE market_orders SET status = 'failed', updated_at = ? WHERE id = ?")
            .run(nowIso(), id);
          throw error;
        }
        if (
          typeof providerOrder.id !== "string" ||
          providerOrder.amount !== amount ||
          providerOrder.currency !== "INR"
        ) {
          db.prepare("UPDATE market_orders SET status = 'failed', updated_at = ? WHERE id = ?")
            .run(nowIso(), id);
          throw new HttpError(502, "PAYMENT_PROVIDER_ERROR", "Razorpay returned an order that did not match the cart.");
        }
        db.prepare("UPDATE market_orders SET razorpay_order_id = ?, updated_at = ? WHERE id = ?")
          .run(providerOrder.id, nowIso(), id);
        sendJson(res, 201, {
          order: {
            ...marketOrderView(db.prepare("SELECT * FROM market_orders WHERE id = ?").get(id)),
            keyId: config.keyId,
            razorpayOrderId: providerOrder.id,
          },
        });
        return;
      }

      if (
        route[0] === "api" && route[1] === "market" && route[2] === "orders" &&
        route.length === 5 && route[4] === "verify" && method === "POST"
      ) {
        const body = await readJson(req);
        const paymentId = requireText(body.paymentId, "paymentId", 5, 80);
        const providerOrderId = requireText(body.razorpayOrderId, "razorpayOrderId", 5, 80);
        const signature = body.signature;
        if (!/^[a-f0-9]{64}$/i.test(signature || "")) {
          throw new HttpError(400, "INVALID_PAYMENT_SIGNATURE", "A valid Razorpay payment signature is required.");
        }
        const order = db.prepare("SELECT * FROM market_orders WHERE id = ? AND user_id = ?")
          .get(route[3], auth.sub);
        if (!order) throw new HttpError(404, "ORDER_NOT_FOUND", "This Zyvo order was not found.");
        if (!order.razorpay_order_id || order.razorpay_order_id !== providerOrderId) {
          throw new HttpError(400, "ORDER_MISMATCH", "This payment does not match your Zyvo order.");
        }

        const config = razorpayConfig();
        if (!matchesHmac(config.keySecret, `${providerOrderId}|${paymentId}`, signature)) {
          throw new HttpError(400, "INVALID_PAYMENT_SIGNATURE", "The Razorpay payment signature is invalid.");
        }
        const payment = await razorpayRequest(`payments/${encodeURIComponent(paymentId)}`, config);
        if (
          payment.id !== paymentId ||
          payment.order_id !== providerOrderId ||
          payment.amount !== order.amount_minor ||
          payment.currency !== order.currency
        ) {
          throw new HttpError(400, "PAYMENT_MISMATCH", "The payment details do not match your Zyvo order.");
        }
        const updatedOrder = payment.status === "captured"
          ? markMarketOrderPaid(db, payment)
          : db.prepare("SELECT * FROM market_orders WHERE id = ?").get(order.id);
        sendJson(res, 200, { order: marketOrderView(updatedOrder) });
        return;
      }

      if (
        route[0] === "api" && route[1] === "market" && route[2] === "orders" &&
        route.length === 4 && method === "GET"
      ) {
        const order = db.prepare("SELECT * FROM market_orders WHERE id = ? AND user_id = ?")
          .get(route[3], auth.sub);
        if (!order) throw new HttpError(404, "ORDER_NOT_FOUND", "This Zyvo order was not found.");
        sendJson(res, 200, { order: marketOrderView(order) });
        return;
      }

      if (requestUrl.pathname === "/api/education/courses" && method === "GET") {
        const items = db.prepare(`
          SELECT c.*, u.username AS creator_username, u.display_name AS creator_display_name,
            EXISTS(SELECT 1 FROM enrollments e WHERE e.course_id = c.id AND e.user_id = ?) AS enrolled_by_me,
            (c.creator_id = ?) AS owned_by_me
          FROM courses c JOIN users u ON u.id = c.creator_id
          WHERE c.archived_at IS NULL
            OR EXISTS (SELECT 1 FROM enrollments e WHERE e.course_id = c.id AND e.user_id = ?)
          ORDER BY c.created_at DESC LIMIT ?
        `).all(auth.sub, auth.sub, auth.sub, parseLimit(requestUrl.searchParams.get("limit"))).map(courseView);
        sendJson(res, 200, { items });
        return;
      }

      if (requestUrl.pathname === "/api/education/courses" && method === "POST") {
        const body = await readJson(req);
        const title = requireText(body.title, "title", 2, 160);
        const description = requireText(body.description, "description", 1, 5000);
        const mediaUrl = validateMediaUrl(body.mediaUrl, "mediaUrl", true);
        const priceMinor = body.priceMinor === undefined ? 0 : body.priceMinor;
        if (!Number.isSafeInteger(priceMinor) || priceMinor < 0 || priceMinor > 100000000 ||
            (priceMinor > 0 && priceMinor < 1000)) {
          throw new HttpError(400, "INVALID_COURSE_PRICE", "Course price must be free or between ₹10 and ₹1,00,000.");
        }
        const id = crypto.randomUUID();
        const createdAt = nowIso();
        const productId = priceMinor > 0 ? crypto.randomUUID() : null;
        db.exec("BEGIN IMMEDIATE");
        try {
          if (productId) {
            db.prepare(`
              INSERT INTO products (id, seller_id, title, description, price_minor, currency, created_at)
              VALUES (?, ?, ?, ?, ?, 'INR', ?)
            `).run(productId, auth.sub, title, description, priceMinor, createdAt);
          }
          db.prepare(`
            INSERT INTO courses (id, creator_id, title, description, media_url, price_minor, product_id, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
          `).run(id, auth.sub, title, description, mediaUrl, priceMinor, productId, createdAt);
          db.prepare("INSERT OR IGNORE INTO enrollments (user_id, course_id, created_at) VALUES (?, ?, ?)")
            .run(auth.sub, id, createdAt);
          db.exec("COMMIT");
        } catch (error) {
          db.exec("ROLLBACK");
          throw error;
        }
        const row = db.prepare(`
          SELECT c.*, u.username AS creator_username, u.display_name AS creator_display_name,
            1 AS enrolled_by_me, 1 AS owned_by_me
          FROM courses c JOIN users u ON u.id = c.creator_id WHERE c.id = ?
        `).get(id);
        sendJson(res, 201, { course: courseView(row) });
        return;
      }

      if (route[0] === "api" && route[1] === "education" && route[2] === "courses" &&
          route.length === 4 && method === "DELETE") {
        const course = db.prepare("SELECT id, creator_id, product_id FROM courses WHERE id = ?").get(route[3]);
        if (!course) throw new HttpError(404, "COURSE_NOT_FOUND", "This course was not found.");
        if (course.creator_id !== auth.sub) {
          throw new HttpError(403, "COURSE_NOT_OWNED", "Only the course creator can remove this course.");
        }
        const archivedAt = nowIso();
        db.exec("BEGIN IMMEDIATE");
        try {
          db.prepare("UPDATE courses SET archived_at = COALESCE(archived_at, ?) WHERE id = ?")
            .run(archivedAt, course.id);
          if (course.product_id) {
            db.prepare("DELETE FROM cart_items WHERE product_id = ?").run(course.product_id);
          }
          db.exec("COMMIT");
        } catch (error) {
          db.exec("ROLLBACK");
          throw error;
        }
        sendJson(res, 200, { archived: true });
        return;
      }

      if (route[0] === "api" && route[1] === "education" && route[2] === "courses" &&
          route.length === 5 && route[4] === "lessons" && method === "GET") {
        accessibleCourse(db, route[3], auth.sub);
        const lessons = db.prepare(`
          SELECT l.*, p.completed_at, p.score_percent
          FROM course_lessons l
          LEFT JOIN lesson_progress p ON p.lesson_id = l.id AND p.user_id = ?
          WHERE l.course_id = ?
          ORDER BY l.position ASC
        `).all(auth.sub, route[3]).map((lesson) => {
          const questions = db.prepare(`
            SELECT id, question, options_json, explanation
            FROM course_quiz_questions WHERE lesson_id = ? ORDER BY position ASC
          `).all(lesson.id);
          return courseLessonView(lesson, questions, lesson.completed_at === null && lesson.score_percent === null
            ? null
            : { completed_at: lesson.completed_at, score_percent: lesson.score_percent });
        });
        sendJson(res, 200, { items: lessons });
        return;
      }

      if (route[0] === "api" && route[1] === "education" && route[2] === "courses" &&
          route.length === 5 && route[4] === "lessons" && method === "POST") {
        const course = db.prepare("SELECT creator_id FROM courses WHERE id = ?").get(route[3]);
        if (!course) throw new HttpError(404, "COURSE_NOT_FOUND", "This course was not found.");
        if (course.creator_id !== auth.sub) {
          throw new HttpError(403, "COURSE_NOT_OWNED", "Only the course creator can add lessons.");
        }
        const body = await readJson(req);
        const title = requireText(body.title, "title", 2, 160);
        const content = requireText(body.content, "content", 1, 20000);
        const example = typeof body.example === "string" ? body.example.trim() : "";
        const exercise = typeof body.exercise === "string" ? body.exercise.trim() : "";
        if (example.length > 10000 || exercise.length > 4000) {
          throw new HttpError(400, "INVALID_LESSON", "Example or exercise text is too long.");
        }
        const quiz = body.quiz === undefined ? [] : body.quiz;
        if (!Array.isArray(quiz) || quiz.length > 20) {
          throw new HttpError(400, "INVALID_QUIZ", "A lesson can contain up to 20 quiz questions.");
        }
        const questions = quiz.map((item) => {
          if (!item || typeof item !== "object" || Array.isArray(item)) {
            throw new HttpError(400, "INVALID_QUIZ", "Each quiz question must be an object.");
          }
          const question = requireText(item.question, "question", 3, 600);
          if (!Array.isArray(item.options) || item.options.length < 2 || item.options.length > 6) {
            throw new HttpError(400, "INVALID_QUIZ", "Each quiz question needs between 2 and 6 options.");
          }
          const options = item.options.map((option) => requireText(option, "option", 1, 300));
          if (!Number.isSafeInteger(item.correctOption) || item.correctOption < 0 || item.correctOption >= options.length) {
            throw new HttpError(400, "INVALID_QUIZ", "Choose a valid correct quiz option.");
          }
          const explanation = typeof item.explanation === "string" ? item.explanation.trim() : "";
          if (explanation.length > 2000) throw new HttpError(400, "INVALID_QUIZ", "Quiz explanations must be 2000 characters or fewer.");
          return { question, options, correctOption: item.correctOption, explanation };
        });

        const id = crypto.randomUUID();
        const position = db.prepare("SELECT COALESCE(MAX(position) + 1, 0) AS next_position FROM course_lessons WHERE course_id = ?")
          .get(route[3]).next_position;
        const createdAt = nowIso();
        db.exec("BEGIN IMMEDIATE");
        try {
          db.prepare(`
            INSERT INTO course_lessons (id, course_id, title, content, example, exercise, position, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
          `).run(id, route[3], title, content, example, exercise, position, createdAt);
          const insertQuestion = db.prepare(`
            INSERT INTO course_quiz_questions (id, lesson_id, question, options_json, correct_option, explanation, position)
            VALUES (?, ?, ?, ?, ?, ?, ?)
          `);
          questions.forEach((question, index) => {
            insertQuestion.run(
              crypto.randomUUID(),
              id,
              question.question,
              JSON.stringify(question.options),
              question.correctOption,
              question.explanation,
              index,
            );
          });
          db.exec("COMMIT");
        } catch (error) {
          db.exec("ROLLBACK");
          throw error;
        }
        const lesson = db.prepare("SELECT * FROM course_lessons WHERE id = ?").get(id);
        const publicQuestions = db.prepare(`
          SELECT id, question, options_json, explanation
          FROM course_quiz_questions WHERE lesson_id = ? ORDER BY position
        `).all(id);
        sendJson(res, 201, { lesson: courseLessonView(lesson, publicQuestions, null) });
        return;
      }

      if (route[0] === "api" && route[1] === "education" && route[2] === "courses" &&
          route.length === 5 && route[4] === "progress" && method === "GET") {
        accessibleCourse(db, route[3], auth.sub);
        const progress = db.prepare(`
          SELECT COUNT(*) AS lesson_count,
            SUM(CASE WHEN p.completed_at IS NOT NULL THEN 1 ELSE 0 END) AS completed_count
          FROM course_lessons l
          LEFT JOIN lesson_progress p ON p.lesson_id = l.id AND p.user_id = ?
          WHERE l.course_id = ?
        `).get(auth.sub, route[3]);
        const total = progress.lesson_count;
        const completed = progress.completed_count || 0;
        sendJson(res, 200, {
          progress: {
            lessonCount: total,
            completedCount: completed,
            percentComplete: total === 0 ? 0 : Math.round(completed / total * 100),
          },
        });
        return;
      }

      if (route[0] === "api" && route[1] === "education" && route[2] === "lessons" &&
          route.length === 4 && method === "DELETE") {
        const lesson = db.prepare(`
          SELECT l.id, c.creator_id FROM course_lessons l
          JOIN courses c ON c.id = l.course_id WHERE l.id = ?
        `).get(route[3]);
        if (!lesson) throw new HttpError(404, "LESSON_NOT_FOUND", "This lesson was not found.");
        if (lesson.creator_id !== auth.sub) {
          throw new HttpError(403, "COURSE_NOT_OWNED", "Only the course creator can delete lessons.");
        }
        db.prepare("DELETE FROM course_lessons WHERE id = ?").run(lesson.id);
        sendJson(res, 200, { deleted: true });
        return;
      }

      if (route[0] === "api" && route[1] === "education" && route[2] === "lessons" &&
          route.length === 5 && route[4] === "progress" && method === "POST") {
        const lesson = db.prepare("SELECT id, course_id FROM course_lessons WHERE id = ?").get(route[3]);
        if (!lesson) throw new HttpError(404, "LESSON_NOT_FOUND", "This lesson was not found.");
        accessibleCourse(db, lesson.course_id, auth.sub);
        const body = await readJson(req);
        if (body.completed !== undefined && typeof body.completed !== "boolean") {
          throw new HttpError(400, "INVALID_PROGRESS", "completed must be true or false.");
        }
        const answers = body.answers === undefined ? {} : body.answers;
        if (!answers || typeof answers !== "object" || Array.isArray(answers)) {
          throw new HttpError(400, "INVALID_PROGRESS", "answers must map quiz IDs to option indexes.");
        }
        const questions = db.prepare(`
          SELECT id, correct_option, options_json FROM course_quiz_questions WHERE lesson_id = ?
        `).all(lesson.id);
        const questionIds = new Set(questions.map((question) => question.id));
        if (Object.keys(answers).some((questionId) => !questionIds.has(questionId))) {
          throw new HttpError(400, "INVALID_PROGRESS", "Answers include a question from another lesson.");
        }
        let correct = 0;
        for (const question of questions) {
          const answer = answers[question.id];
          if (answer === undefined) continue;
          const options = JSON.parse(question.options_json);
          if (!Number.isSafeInteger(answer) || answer < 0 || answer >= options.length) {
            throw new HttpError(400, "INVALID_PROGRESS", "A quiz answer is not a valid option.");
          }
          if (answer === question.correct_option) correct += 1;
        }
        const scorePercent = questions.length === 0 ? 100 : Math.round(correct / questions.length * 100);
        const passed = questions.length === 0 || scorePercent >= 70;
        const completedAt = body.completed === true && passed ? nowIso() : null;
        const updatedAt = nowIso();
        db.prepare(`
          INSERT INTO lesson_progress (user_id, lesson_id, score_percent, completed_at, updated_at)
          VALUES (?, ?, ?, ?, ?)
          ON CONFLICT(user_id, lesson_id) DO UPDATE SET
            score_percent = excluded.score_percent,
            completed_at = COALESCE(excluded.completed_at, lesson_progress.completed_at),
            updated_at = excluded.updated_at
        `).run(auth.sub, lesson.id, scorePercent, completedAt, updatedAt);
        sendJson(res, 200, {
          scorePercent,
          passed,
          completed: Boolean(completedAt) || Boolean(db.prepare(
            "SELECT completed_at FROM lesson_progress WHERE user_id = ? AND lesson_id = ?",
          ).get(auth.sub, lesson.id).completed_at),
        });
        return;
      }

      if (route[0] === "api" && route[1] === "education" && route[2] === "courses" &&
          route.length === 5 && route[4] === "enroll" && method === "POST") {
        const courseId = route[3];
        const course = db.prepare("SELECT price_minor, archived_at FROM courses WHERE id = ?").get(courseId);
        if (!course) {
          throw new HttpError(404, "COURSE_NOT_FOUND", "This course was not found.");
        }
        const alreadyEnrolled = db.prepare("SELECT 1 FROM enrollments WHERE user_id = ? AND course_id = ?")
          .get(auth.sub, courseId);
        if (course.archived_at && !alreadyEnrolled) {
          throw new HttpError(410, "COURSE_ARCHIVED", "This course is no longer accepting learners.");
        }
        if (course.price_minor > 0 &&
            !alreadyEnrolled) {
          throw new HttpError(402, "COURSE_PAYMENT_REQUIRED", "Purchase this course before enrolling.");
        }
        db.prepare("INSERT OR IGNORE INTO enrollments (user_id, course_id, created_at) VALUES (?, ?, ?)")
          .run(auth.sub, courseId, nowIso());
        sendJson(res, 200, { enrolled: true });
        return;
      }

      if (requestUrl.pathname === "/api/education/my-courses" && method === "GET") {
        const items = db.prepare(`
          SELECT c.*, u.username AS creator_username, u.display_name AS creator_display_name,
            e.created_at AS enrolled_at
          FROM enrollments e JOIN courses c ON c.id = e.course_id
          JOIN users u ON u.id = c.creator_id
          WHERE e.user_id = ? ORDER BY e.created_at DESC
        `).all(auth.sub).map((row) => ({ ...courseView(row), enrolledAt: row.enrolled_at }));
        sendJson(res, 200, { items });
        return;
      }

      if (requestUrl.pathname === "/api/jobs" && method === "GET") {
        const items = db.prepare(`
          SELECT j.*, u.username AS employer_username, u.display_name AS employer_display_name,
            EXISTS(SELECT 1 FROM saved_jobs s WHERE s.job_id = j.id AND s.user_id = ?) AS saved_by_me,
            EXISTS(SELECT 1 FROM applications a WHERE a.job_id = j.id AND a.user_id = ?) AS applied_by_me
          FROM jobs j JOIN users u ON u.id = j.employer_id
          WHERE j.archived_at IS NULL
          ORDER BY j.created_at DESC LIMIT ?
        `).all(auth.sub, auth.sub, parseLimit(requestUrl.searchParams.get("limit"))).map((job) => jobView(job, auth.sub));
        sendJson(res, 200, { items });
        return;
      }

      if (requestUrl.pathname === "/api/me/saved-jobs" && method === "GET") {
        const items = db.prepare(`
          SELECT j.*, u.username AS employer_username, u.display_name AS employer_display_name,
            1 AS saved_by_me,
            EXISTS(SELECT 1 FROM applications a WHERE a.job_id = j.id AND a.user_id = ?) AS applied_by_me
          FROM saved_jobs s
          JOIN jobs j ON j.id = s.job_id
          JOIN users u ON u.id = j.employer_id
          WHERE s.user_id = ?
          ORDER BY s.created_at DESC LIMIT ?
        `).all(auth.sub, auth.sub, parseLimit(requestUrl.searchParams.get("limit"))).map((job) => jobView(job, auth.sub));
        sendJson(res, 200, { items });
        return;
      }

      if (requestUrl.pathname === "/api/me/applications" && method === "GET") {
        const items = db.prepare(`
          SELECT j.*, u.username AS employer_username, u.display_name AS employer_display_name,
            EXISTS(SELECT 1 FROM saved_jobs s WHERE s.job_id = j.id AND s.user_id = ?) AS saved_by_me,
            1 AS applied_by_me,
            a.created_at AS applied_at
          FROM applications a
          JOIN jobs j ON j.id = a.job_id
          JOIN users u ON u.id = j.employer_id
          WHERE a.user_id = ?
          ORDER BY a.created_at DESC LIMIT ?
        `).all(auth.sub, auth.sub, parseLimit(requestUrl.searchParams.get("limit"))).map((job) => ({
          ...jobView(job, auth.sub),
          appliedAt: job.applied_at,
        }));
        sendJson(res, 200, { items });
        return;
      }

      if (requestUrl.pathname === "/api/jobs" && method === "POST") {
        const body = await readJson(req);
        const title = requireText(body.title, "title", 2, 160);
        const company = requireText(body.company, "company", 1, 120);
        const location = typeof body.location === "string" ? body.location.trim().slice(0, 120) : "";
        const description = requireText(body.description, "description", 1, 6000);
        const employmentType = body.employmentType === undefined ? "full_time" : body.employmentType;
        if (!["full_time", "part_time", "contract", "internship"].includes(employmentType)) {
          throw new HttpError(400, "INVALID_EMPLOYMENT_TYPE", "Choose full_time, part_time, contract, or internship.");
        }
        const id = crypto.randomUUID();
        const createdAt = nowIso();
        db.prepare(`
          INSERT INTO jobs (id, employer_id, title, company, location, description, employment_type, created_at)
          VALUES (?, ?, ?, ?, ?, ?, ?, ?)
        `).run(id, auth.sub, title, company, location, description, employmentType, createdAt);
        sendJson(res, 201, {
          job: jobView(db.prepare(`
            SELECT j.*, u.username AS employer_username, u.display_name AS employer_display_name
            FROM jobs j JOIN users u ON u.id = j.employer_id WHERE j.id = ?
          `).get(id), auth.sub),
        });
        return;
      }

      if (route[0] === "api" && route[1] === "jobs" && route.length === 3 &&
          route[2] && method === "DELETE") {
        const job = db.prepare("SELECT id, employer_id FROM jobs WHERE id = ?").get(route[2]);
        if (!job) throw new HttpError(404, "JOB_NOT_FOUND", "This job was not found.");
        if (job.employer_id !== auth.sub) {
          throw new HttpError(403, "JOB_NOT_OWNED", "Only the employer can remove this listing.");
        }
        db.prepare("UPDATE jobs SET archived_at = COALESCE(archived_at, ?) WHERE id = ?")
          .run(nowIso(), job.id);
        sendJson(res, 200, { archived: true });
        return;
      }

      if (route[0] === "api" && route[1] === "jobs" && route.length === 4 &&
          route[3] === "save" && ["POST", "DELETE"].includes(method)) {
        const jobId = route[2];
        const job = db.prepare("SELECT archived_at FROM jobs WHERE id = ?").get(jobId);
        if (!job) {
          throw new HttpError(404, "JOB_NOT_FOUND", "This job was not found.");
        }
        if (method === "POST") {
          if (job.archived_at) throw new HttpError(410, "JOB_ARCHIVED", "This job listing is no longer available.");
          db.prepare("INSERT OR IGNORE INTO saved_jobs (user_id, job_id, created_at) VALUES (?, ?, ?)")
            .run(auth.sub, jobId, nowIso());
        } else {
          db.prepare("DELETE FROM saved_jobs WHERE user_id = ? AND job_id = ?").run(auth.sub, jobId);
        }
        sendJson(res, 200, { saved: method === "POST" });
        return;
      }

      if (route[0] === "api" && route[1] === "jobs" && route.length === 3 &&
          route[2] && method === "POST") {
        const jobId = route[2];
        const job = db.prepare("SELECT archived_at FROM jobs WHERE id = ?").get(jobId);
        if (!job) {
          throw new HttpError(404, "JOB_NOT_FOUND", "This job was not found.");
        }
        if (job.archived_at) throw new HttpError(410, "JOB_ARCHIVED", "This job listing is no longer accepting applications.");
        const body = await readJson(req);
        const coverNote = body.coverNote === undefined ? "" : requireText(body.coverNote, "coverNote", 0, 2000);
        db.prepare("INSERT OR IGNORE INTO applications (user_id, job_id, cover_note, created_at) VALUES (?, ?, ?, ?)")
          .run(auth.sub, jobId, coverNote, nowIso());
        sendJson(res, 201, { applied: true });
        return;
      }

      throw new HttpError(404, "ROUTE_NOT_FOUND", "This Zyvo API route does not exist.");
    } catch (error) {
      sendError(res, error);
    }
  });

  server.database = db;
  server.uploadDirectory = uploadDirectory;
  return server;
}

function issueSession(db, userId, secret) {
  const sessionId = crypto.randomUUID();
  const issuedAt = Math.floor(Date.now() / 1000);
  const expiresAt = issuedAt + ACCESS_TOKEN_TTL_SECONDS;
  db.prepare("INSERT INTO sessions (id, user_id, expires_at, created_at) VALUES (?, ?, ?, ?)")
    .run(sessionId, userId, expiresAt, nowIso());
  const token = signToken({ sub: userId, jti: sessionId, iat: issuedAt, exp: expiresAt }, secret);
  return { token, expiresAt: new Date(expiresAt * 1000).toISOString() };
}

function authenticate(req, db, secret) {
  const match = /^Bearer ([^\s]+)$/.exec(req.headers.authorization || "");
  if (!match) throw new HttpError(401, "AUTH_REQUIRED", "Sign in to use this feature.");
  const payload = verifyToken(match[1], secret);
  const session = db.prepare("SELECT user_id, expires_at FROM sessions WHERE id = ?").get(payload.jti);
  if (!session || session.user_id !== payload.sub || session.expires_at <= Math.floor(Date.now() / 1000)) {
    throw new HttpError(401, "SESSION_EXPIRED", "Your session has expired. Sign in again.");
  }
  return payload;
}

function enforceLoginLimit(attempts, address) {
  const entry = attempts.get(address);
  if (entry && entry.count >= 12 && Date.now() - entry.startedAt < 15 * 60 * 1000) {
    throw new HttpError(429, "LOGIN_RATE_LIMIT", "Too many sign-in attempts. Try again in 15 minutes.");
  }
  if (entry && Date.now() - entry.startedAt >= 15 * 60 * 1000) attempts.delete(address);
}

function recordLoginFailure(attempts, address) {
  const entry = attempts.get(address);
  if (!entry || Date.now() - entry.startedAt >= 15 * 60 * 1000) {
    attempts.set(address, { count: 1, startedAt: Date.now() });
  } else {
    entry.count += 1;
  }
}

function parseLimit(value) {
  if (value === null) return 30;
  const limit = Number(value);
  if (!Number.isInteger(limit) || limit < 1 || limit > 100) {
    throw new HttpError(400, "INVALID_LIMIT", "limit must be an integer from 1 to 100.");
  }
  return limit;
}

function validateCategory(value, optional = false) {
  if ((value === undefined || value === null || value === "") && optional) return null;
  if (typeof value !== "string" || !categoriesBySlug.has(value)) {
    throw new HttpError(400, "INVALID_CATEGORY", "Choose a supported Zyvo category.");
  }
  return value;
}

function validateSubcategory(category, value, optional = false) {
  if ((value === undefined || value === null || value === "") && optional) return null;
  if (!category || typeof value !== "string" || !categoriesBySlug.get(category).subcategories.includes(value)) {
    throw new HttpError(400, "INVALID_SUBCATEGORY", "Choose a subcategory from the selected category.");
  }
  return value;
}

function validateMediaUrl(value, field, optional) {
  if ((value === undefined || value === null || value === "") && optional) return null;
  if (typeof value !== "string" || value.length > 2048) {
    throw new HttpError(400, "INVALID_MEDIA_URL", `${field} must be a media URL.`);
  }
  if (value.startsWith("/media/") && /^[a-zA-Z0-9./_-]+$/.test(value) && !value.includes("..")) return value;
  let parsed;
  try {
    parsed = new URL(value);
  } catch {
    throw new HttpError(400, "INVALID_MEDIA_URL", `${field} must use an HTTPS URL or Zyvo media URL.`);
  }
  if (parsed.protocol !== "https:") {
    throw new HttpError(400, "INVALID_MEDIA_URL", `${field} must use HTTPS.`);
  }
  return parsed.toString();
}

function validateWebsiteUrl(value) {
  if (typeof value !== "string" || value.length > 200) {
    throw new HttpError(400, "INVALID_WEBSITE_URL", "websiteUrl must be an HTTPS web address or empty.");
  }
  const trimmed = value.trim();
  if (!trimmed) return "";
  let parsed;
  try {
    parsed = new URL(trimmed);
  } catch {
    throw new HttpError(400, "INVALID_WEBSITE_URL", "Enter a valid HTTPS web address.");
  }
  if (parsed.protocol !== "https:" || parsed.username || parsed.password) {
    throw new HttpError(400, "INVALID_WEBSITE_URL", "websiteUrl must use HTTPS and cannot include credentials.");
  }
  return parsed.toString();
}

function ensurePost(db, postId) {
  if (!db.prepare("SELECT 1 FROM posts WHERE id = ?").get(postId)) {
    throw new HttpError(404, "POST_NOT_FOUND", "This post was not found.");
  }
}

const YOUTUBE_VIDEO_ID_PATTERN = /^[A-Za-z0-9_-]{11}$/;
const THUMBNAIL_URL_PATTERN = /^\/media\/[0-9a-f-]{36}\.(jpg|png|webp)$/;
const VIDEO_VISIBILITIES = ["public", "unlisted", "private"];

function parseExternalVideoUrl(value) {
  if (typeof value !== "string" || value.trim().length === 0 || value.length > 2048) {
    throw new HttpError(400, "INVALID_VIDEO_URL", "Paste a valid video link.");
  }
  let parsed;
  try {
    parsed = new URL(value.trim());
  } catch {
    throw new HttpError(400, "INVALID_VIDEO_URL", "Paste a valid video link.");
  }
  if (parsed.protocol !== "https:") {
    throw new HttpError(400, "INVALID_VIDEO_URL", "Video links must start with https://.");
  }

  const host = parsed.hostname.toLowerCase().replace(/^(www|m)\./, "");
  const segments = parsed.pathname.split("/").filter(Boolean);
  if (host !== "youtube.com" && host !== "youtu.be") {
    throw new HttpError(400, "UNSUPPORTED_VIDEO_PLATFORM", "Only YouTube links are supported for external videos right now.");
  }

  let videoId = null;
  if (host === "youtu.be") {
    videoId = segments[0];
  } else if (segments[0] === "watch") {
    videoId = parsed.searchParams.get("v");
  } else if (["shorts", "embed", "live"].includes(segments[0])) {
    videoId = segments[1];
  }
  if (!videoId || !YOUTUBE_VIDEO_ID_PATTERN.test(videoId)) {
    throw new HttpError(400, "INVALID_VIDEO_URL", "This YouTube link does not point to a video.");
  }
  return {
    platform: "youtube",
    videoId,
    canonicalUrl: `https://www.youtube.com/watch?v=${videoId}`,
  };
}

function validateThumbnailUrl(value) {
  if (value === undefined || value === null || value === "") return null;
  if (typeof value !== "string" || !THUMBNAIL_URL_PATTERN.test(value)) {
    throw new HttpError(400, "INVALID_THUMBNAIL", "Upload a JPEG, PNG, or WebP thumbnail first.");
  }
  return value;
}

function validateVideoTitle(value, required) {
  if ((value === undefined || value === null || value === "") && !required) return "";
  return requireText(value, "title", 3, 120);
}

function validateTags(value) {
  if (value === undefined || value === null) return [];
  if (!Array.isArray(value) || value.length > 10) {
    throw new HttpError(400, "INVALID_TAGS", "Add up to 10 tags.");
  }
  const tags = [...new Set(
    value.map((tag) => {
      if (typeof tag !== "string") throw new HttpError(400, "INVALID_TAGS", "Tags must be text.");
      return tag.trim().toLowerCase().replace(/^#/, "");
    }).filter(Boolean),
  )];
  if (tags.some((tag) => tag.length > 30 || !/^[\p{L}\p{N}_-]+$/u.test(tag))) {
    throw new HttpError(400, "INVALID_TAGS", "Tags can use letters, numbers, _ or - (up to 30 characters).");
  }
  return tags;
}

function validateVisibility(value) {
  const visibility = value || "public";
  if (!VIDEO_VISIBILITIES.includes(visibility)) {
    throw new HttpError(400, "INVALID_VISIBILITY", "visibility must be public, unlisted, or private.");
  }
  return visibility;
}

function feedPost(row) {
  return {
    id: row.id,
    contentType: row.content_type,
    body: row.body,
    mediaUrl: row.media_url,
    title: row.title || "",
    category: row.category || null,
    subcategory: row.subcategory || null,
    sourceType: row.source_type || "upload",
    externalPlatform: row.external_platform || null,
    externalVideoId: row.external_video_id || null,
    externalUrl: row.external_url || null,
    thumbnailUrl: row.thumbnail_url || null,
    tags: JSON.parse(row.tags_json || "[]"),
    visibility: row.visibility || "public",
    viewCount: row.view_count || 0,
    createdAt: row.created_at,
    author: {
      id: row.author_id,
      username: row.username,
      displayName: row.display_name,
      avatarUrl: row.avatar_url,
    },
    likeCount: row.like_count,
    commentCount: row.comment_count,
    likedByMe: Boolean(row.liked_by_me),
    savedByMe: Boolean(row.saved_by_me),
    ownedByMe: Boolean(row.owned_by_me),
    followingCreator: Boolean(row.followed_by_me),
  };
}

function getFeedPost(db, postId, userId) {
  const row = db.prepare(`
    SELECT p.*, u.username, u.display_name, u.avatar_url,
      (SELECT COUNT(*) FROM likes l WHERE l.post_id = p.id) AS like_count,
      (SELECT COUNT(*) FROM comments c WHERE c.post_id = p.id) AS comment_count,
            (SELECT COALESCE(SUM(w.watch_count), 0) FROM watch_history w WHERE w.post_id = p.id) AS view_count,
      EXISTS(SELECT 1 FROM likes l WHERE l.post_id = p.id AND l.user_id = ?) AS liked_by_me,
      EXISTS(SELECT 1 FROM saved_posts s WHERE s.post_id = p.id AND s.user_id = ?) AS saved_by_me,
      (p.author_id = ?) AS owned_by_me,
      EXISTS(SELECT 1 FROM follows f WHERE f.follower_id = ? AND f.followed_id = p.author_id) AS followed_by_me
    FROM posts p JOIN users u ON u.id = p.author_id WHERE p.id = ?
  `).get(userId, userId, userId, userId, postId);
  return feedPost(row);
}

function productView(row, userId) {
  return {
    id: row.id,
    title: row.title,
    description: row.description,
    priceMinor: row.price_minor,
    currency: row.currency,
    imageUrl: row.image_url,
    createdAt: row.created_at,
    ownedByMe: row.seller_id === userId,
    seller: { username: row.seller_username, displayName: row.seller_display_name },
  };
}

// Seeds courses from a catalogue (used by the secret-protected seed endpoint).
// Courses are owned by a system account that nobody can log in to.
async function seedCourseCatalog(db, courses) {
  if (!Array.isArray(courses) || courses.length === 0 || courses.length > 10) {
    throw new HttpError(400, "INVALID_CATALOG", "Send between 1 and 10 courses.");
  }
  const normalized = courses.map((course, ci) => {
    if (!course || typeof course !== "object") {
      throw new HttpError(400, "INVALID_CATALOG", `Course ${ci + 1} must be an object.`);
    }
    const title = requireText(course.title, "title", 2, 160);
    const description = requireText(course.description, "description", 1, 5000);
    const priceMinor = course.priceMinor === undefined ? 0 : course.priceMinor;
    if (!Number.isSafeInteger(priceMinor) || priceMinor < 0 || priceMinor > 100000000 ||
        (priceMinor > 0 && priceMinor < 1000)) {
      throw new HttpError(400, "INVALID_COURSE_PRICE", `Course "${title}" price must be free or between Rs 10 and Rs 1,00,000.`);
    }
    const lessons = course.lessons === undefined ? [] : course.lessons;
    if (!Array.isArray(lessons) || lessons.length > 30) {
      throw new HttpError(400, "INVALID_CATALOG", `Course "${title}" needs a lessons list of at most 30 items.`);
    }
    return {
      title,
      description,
      priceMinor,
      lessons: lessons.map((lesson) => {
        if (!lesson || typeof lesson !== "object") {
          throw new HttpError(400, "INVALID_LESSON", `Lessons in "${title}" must be objects.`);
        }
        const lessonTitle = requireText(lesson.title, "title", 2, 160);
        const content = requireText(lesson.content, "content", 1, 20000);
        const example = typeof lesson.example === "string" ? lesson.example.trim() : "";
        const exercise = typeof lesson.exercise === "string" ? lesson.exercise.trim() : "";
        if (example.length > 10000 || exercise.length > 4000) {
          throw new HttpError(400, "INVALID_LESSON", "Example or exercise text is too long.");
        }
        const quiz = lesson.quiz === undefined ? [] : lesson.quiz;
        if (!Array.isArray(quiz) || quiz.length > 20) {
          throw new HttpError(400, "INVALID_QUIZ", "A lesson can contain up to 20 quiz questions.");
        }
        return {
          title: lessonTitle,
          content,
          example,
          exercise,
          quiz: quiz.map((item) => {
            if (!item || typeof item !== "object" || Array.isArray(item)) {
              throw new HttpError(400, "INVALID_QUIZ", "Each quiz question must be an object.");
            }
            const question = requireText(item.question, "question", 3, 600);
            if (!Array.isArray(item.options) || item.options.length < 2 || item.options.length > 6) {
              throw new HttpError(400, "INVALID_QUIZ", "Each quiz question needs between 2 and 6 options.");
            }
            const options = item.options.map((option) => requireText(option, "option", 1, 300));
            if (!Number.isSafeInteger(item.correctOption) || item.correctOption < 0 || item.correctOption >= options.length) {
              throw new HttpError(400, "INVALID_QUIZ", "Choose a valid correct quiz option.");
            }
            const explanation = typeof item.explanation === "string" ? item.explanation.trim() : "";
            return { question, options, correctOption: item.correctOption, explanation };
          }),
        };
      }),
    };
  });

  let academy = db.prepare("SELECT id FROM users WHERE username = ?").get("zyvo_academy");
  if (!academy) {
    const salt = crypto.randomBytes(16);
    const unusablePassword = crypto.randomBytes(32).toString("hex");
    const hash = await hashPassword(unusablePassword, salt);
    const academyId = crypto.randomUUID();
    db.prepare(`
      INSERT INTO users (id, username, email, display_name, password_hash, password_salt, created_at)
      VALUES (?, ?, ?, ?, ?, ?, ?)
    `).run(academyId, "zyvo_academy", "academy@zyvo.internal", "Zyvo Academy",
      hash.toString("hex"), salt.toString("hex"), nowIso());
    academy = { id: academyId };
  }

  const existingTitles = new Set(
    db.prepare("SELECT title FROM courses WHERE creator_id = ?").all(academy.id).map((row) => row.title),
  );
  const created = [];
  const skipped = [];
  db.exec("BEGIN IMMEDIATE");
  try {
    for (const course of normalized) {
      if (existingTitles.has(course.title)) {
        skipped.push(course.title);
        continue;
      }
      const courseId = crypto.randomUUID();
      const createdAt = nowIso();
      const productId = course.priceMinor > 0 ? crypto.randomUUID() : null;
      if (productId) {
        db.prepare(`
          INSERT INTO products (id, seller_id, title, description, price_minor, currency, created_at)
          VALUES (?, ?, ?, ?, ?, 'INR', ?)
        `).run(productId, academy.id, course.title, course.description, course.priceMinor, createdAt);
      }
      db.prepare(`
        INSERT INTO courses (id, creator_id, title, description, media_url, price_minor, product_id, created_at)
        VALUES (?, ?, ?, ?, NULL, ?, ?, ?)
      `).run(courseId, academy.id, course.title, course.description, course.priceMinor, productId, createdAt);
      course.lessons.forEach((lesson, position) => {
        const lessonId = crypto.randomUUID();
        db.prepare(`
          INSERT INTO course_lessons (id, course_id, title, content, example, exercise, position, created_at)
          VALUES (?, ?, ?, ?, ?, ?, ?, ?)
        `).run(lessonId, courseId, lesson.title, lesson.content, lesson.example, lesson.exercise, position, createdAt);
        lesson.quiz.forEach((question, qPosition) => {
          db.prepare(`
            INSERT INTO course_quiz_questions (id, lesson_id, question, options_json, correct_option, explanation, position)
            VALUES (?, ?, ?, ?, ?, ?, ?)
          `).run(crypto.randomUUID(), lessonId, question.question, JSON.stringify(question.options),
            question.correctOption, question.explanation, qPosition);
        });
      });
      created.push(course.title);
    }
    db.exec("COMMIT");
  } catch (error) {
    db.exec("ROLLBACK");
    throw error;
  }
  return { created, skipped };
}

function courseView(row) {
  return {
    id: row.id,
    title: row.title,
    description: row.description,
    mediaUrl: row.media_url,
    priceMinor: row.price_minor,
    productId: row.product_id,
    enrolledByMe: Boolean(row.enrolled_by_me),
    ownedByMe: Boolean(row.owned_by_me),
    archived: Boolean(row.archived_at),
    createdAt: row.created_at,
    creator: { username: row.creator_username, displayName: row.creator_display_name },
  };
}

function accessibleCourse(db, courseId, userId) {
  const course = db.prepare("SELECT * FROM courses WHERE id = ?").get(courseId);
  if (!course) throw new HttpError(404, "COURSE_NOT_FOUND", "This course was not found.");
  if (course.price_minor > 0 &&
      !db.prepare("SELECT 1 FROM enrollments WHERE user_id = ? AND course_id = ?").get(userId, courseId)) {
    throw new HttpError(402, "COURSE_PAYMENT_REQUIRED", "Purchase this course before accessing its lessons.");
  }
  return course;
}

function courseLessonView(lesson, questions, progress) {
  return {
    id: lesson.id,
    title: lesson.title,
    content: lesson.content,
    example: lesson.example,
    exercise: lesson.exercise,
    position: lesson.position,
    completed: Boolean(progress?.completed_at),
    scorePercent: progress?.score_percent ?? null,
    questions: questions.map((question) => ({
      id: question.id,
      question: question.question,
      options: JSON.parse(question.options_json),
      explanation: progress?.completed_at ? question.explanation : null,
    })),
  };
}

function jobView(row, userId) {
  return {
    id: row.id,
    title: row.title,
    company: row.company,
    location: row.location,
    employmentType: row.employment_type || "full_time",
    description: row.description,
    createdAt: row.created_at,
    ownedByMe: row.employer_id === userId,
    active: !row.archived_at,
    employer: { username: row.employer_username, displayName: row.employer_display_name },
    savedByMe: Boolean(row.saved_by_me),
    appliedByMe: Boolean(row.applied_by_me),
  };
}

async function cleanupUnreferencedMedia(db, uploadDirectory, mediaUrl) {
  const mediaMatch = /^\/media\/([0-9a-f-]{36}\.(?:jpg|png|webp|mp4|webm|mp3|m4a))$/.exec(mediaUrl || "");
  if (!mediaMatch) return { mediaDeleted: false, mediaCleanupPending: false };
  const referenced = db.prepare(`
    SELECT 1 FROM posts WHERE media_url = ?
    UNION ALL SELECT 1 FROM courses WHERE media_url = ?
    UNION ALL SELECT 1 FROM ai_jobs WHERE media_url = ?
    UNION ALL SELECT 1 FROM products WHERE image_url = ?
    UNION ALL SELECT 1 FROM users WHERE avatar_url = ?
    UNION ALL SELECT 1 FROM users WHERE cover_url = ?
    UNION ALL SELECT 1 FROM posts WHERE thumbnail_url = ?
    LIMIT 1
  `).get(mediaUrl, mediaUrl, mediaUrl, mediaUrl, mediaUrl, mediaUrl, mediaUrl);
  if (referenced) return { mediaDeleted: false, mediaCleanupPending: false };
  try {
    await fs.promises.rm(path.join(uploadDirectory, mediaMatch[1]));
    return { mediaDeleted: true, mediaCleanupPending: false };
  } catch (error) {
    if (error.code === "ENOENT") return { mediaDeleted: true, mediaCleanupPending: false };
    console.error("[Zyvo API] Unreferenced media cleanup failed:", error);
    return { mediaDeleted: false, mediaCleanupPending: true };
  }
}

async function saveMedia(req, uploadDirectory) {
  const mediaType = (req.headers["content-type"] || "").split(";")[0].trim().toLowerCase();
  const extension = MEDIA_TYPES.get(mediaType);
  if (!extension) {
    throw new HttpError(415, "UNSUPPORTED_MEDIA_TYPE", "Supported uploads are JPEG, PNG, WebP, MP4, WebM, MP3, and M4A.");
  }
  const declaredLength = Number(req.headers["content-length"]);
  if (!Number.isSafeInteger(declaredLength) || declaredLength < 1) {
    throw new HttpError(411, "CONTENT_LENGTH_REQUIRED", "Media uploads must include Content-Length.");
  }
  if (declaredLength > MEDIA_BODY_LIMIT_BYTES) {
    throw new HttpError(413, "MEDIA_TOO_LARGE", "Media uploads are limited to 100 MB.");
  }

  const filename = `${crypto.randomUUID()}.${extension}`;
  const destination = path.join(uploadDirectory, filename);
  let received = 0;
  const sizeLimit = new Transform({
    transform(chunk, encoding, callback) {
      received += chunk.length;
      if (received > MEDIA_BODY_LIMIT_BYTES || received > declaredLength) {
        callback(new HttpError(413, "MEDIA_TOO_LARGE", "The uploaded file exceeds its declared size limit."));
        return;
      }
      callback(null, chunk);
    },
  });

  try {
    await pipeline(req, sizeLimit, fs.createWriteStream(destination, { flags: "wx" }));
    if (received !== declaredLength) {
      throw new HttpError(400, "UPLOAD_SIZE_MISMATCH", "The uploaded file size did not match Content-Length.");
    }
    return { mediaUrl: `/media/${filename}`, contentType: mediaType, sizeBytes: received };
  } catch (error) {
    await fs.promises.rm(destination, { force: true });
    throw error;
  }
}

async function serveMedia(req, res, uploadDirectory, filename) {
  if (!/^[0-9a-f-]{36}\.(jpg|png|webp|mp4|webm|mp3|m4a)$/.test(filename)) {
    throw new HttpError(404, "MEDIA_NOT_FOUND", "This media file was not found.");
  }
  const filePath = path.join(uploadDirectory, filename);
  let stats;
  try {
    stats = await fs.promises.stat(filePath);
  } catch (error) {
    if (error.code === "ENOENT") throw new HttpError(404, "MEDIA_NOT_FOUND", "This media file was not found.");
    throw error;
  }
  if (!stats.isFile()) throw new HttpError(404, "MEDIA_NOT_FOUND", "This media file was not found.");

  const mimeType = MEDIA_MIME_TYPES.get(path.extname(filename).slice(1));
  const range = req.headers.range;
  let start = 0;
  let end = stats.size - 1;
  let status = 200;
  if (range) {
    const match = /^bytes=(\d*)-(\d*)$/.exec(range);
    if (!match || (!match[1] && !match[2])) {
      res.writeHead(416, { "Content-Range": `bytes */${stats.size}` });
      res.end();
      return;
    }
    if (!match[1]) {
      const suffixLength = Number(match[2]);
      start = Math.max(0, stats.size - suffixLength);
    } else {
      start = Number(match[1]);
      if (match[2]) end = Number(match[2]);
    }
    if (!Number.isSafeInteger(start) || !Number.isSafeInteger(end) || start >= stats.size || end < start) {
      res.writeHead(416, { "Content-Range": `bytes */${stats.size}` });
      res.end();
      return;
    }
    end = Math.min(end, stats.size - 1);
    status = 206;
  }

  const headers = {
    "Content-Type": mimeType,
    "Content-Length": end - start + 1,
    "Accept-Ranges": "bytes",
    "Cache-Control": "public, max-age=31536000, immutable",
    "Cross-Origin-Resource-Policy": "cross-origin",
  };
  if (status === 206) headers["Content-Range"] = `bytes ${start}-${end}/${stats.size}`;
  res.writeHead(status, headers);
  if (req.method === "HEAD") {
    res.end();
    return;
  }
  await pipeline(fs.createReadStream(filePath, { start, end }), res);
}

if (require.main === module) {
  const port = Number(process.env.PORT || 5000);
  const host = process.env.HOST || "0.0.0.0";
  if (!Number.isInteger(port) || port < 1 || port > 65535) {
    throw new Error("PORT must be an integer between 1 and 65535.");
  }

  const server = createZyvoServer();
  server.listen(port, host, () => {
    console.log(`[Zyvo API] listening on http://${host}:${port}`);
  });
  server.on("error", (error) => {
    console.error("[Zyvo API] failed to start:", error);
    process.exitCode = 1;
  });
}

module.exports = { createZyvoServer };