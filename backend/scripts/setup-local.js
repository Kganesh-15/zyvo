const crypto = require("node:crypto");
const fs = require("node:fs");
const path = require("node:path");

const envPath = path.join(__dirname, "..", ".env");
const contents = [
  "PORT=5000",
  "HOST=0.0.0.0",
  "NODE_ENV=development",
  `ZYVO_SESSION_SECRET=${crypto.randomBytes(48).toString("base64url")}`,
  "ZYVO_DATABASE_PATH=./data/zyvo.sqlite",
  "ZYVO_UPLOAD_DIRECTORY=./uploads",
  "ZYVO_CORS_ORIGINS=*",
  "CLOUDFLARE_ACCOUNT_ID=",
  "CLOUDFLARE_API_TOKEN=",
  "CLOUDFLARE_TEXT_MODEL=@cf/google/gemma-4-26b-a4b-it",
  "CLOUDFLARE_IMAGE_MODEL=@cf/black-forest-labs/flux-1-schnell",
  "CLOUDFLARE_VIDEO_MODEL=alibaba/wan-3.0",
  "RAZORPAY_KEY_ID=",
  "RAZORPAY_KEY_SECRET=",
  "RAZORPAY_WEBHOOK_SECRET=",
  "",
].join("\n");

try {
  fs.writeFileSync(envPath, contents, { flag: "wx", mode: 0o600 });
  console.log("Created backend/.env with a new local session secret.");
  console.log("Add rotated provider credentials to this file when those integrations are configured.");
} catch (error) {
  if (error.code === "EEXIST") {
    console.error("backend/.env already exists. It was left unchanged.");
    process.exitCode = 1;
  } else {
    throw error;
  }
}
