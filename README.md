# Zyvo

Zyvo is a native Kotlin/Jetpack Compose Android app with a Node.js API. Its main creation, social,
learning, career, and marketplace flows are being connected to persistent online services.

## Run the API locally

Requires Node.js 24 or newer; the API uses Node's built-in SQLite support and has no npm dependencies.

```powershell
Set-Location D:\Zyvo\backend
npm run setup
npm start
```

`npm run setup` creates a private local `.env` and a random session secret; it will not overwrite an
existing `.env`. If setup was already run, copy any needed new variable names from
`backend/.env.example` into the existing ignored `.env` and enter credentials there. Check
`http://localhost:5000/api/health` for the API health response.

The local API currently persists accounts, sessions, posts, likes, comments, follows, saved posts,
notifications, uploaded photo/video/audio, market products/cart items, courses/enrollments, and job
listings/applications in SQLite. Android supports account sign-in, a shared social/video feed, post
comments, likes and bookmarks, notifications, media uploads, audio recording, course
publishing/enrollment with lesson progress, watch history/playlists/creator analytics, profile
editing and creator metrics, job search/saving/applications, and product listing/cart management.
Creators can remove their own marketplace products, archive courses and job listings, and delete
their course lessons; existing paid course access, applications, saved-job history, and completed
market orders are retained. Profile owners can also clear their avatar and cover photo. The app
includes an About the Developer page for Ganesh K. with his education, featured projects, and
development interests.

Spotify catalog search is optional and requires a Spotify developer application. Set
`SPOTIFY_CLIENT_ID` and `SPOTIFY_CLIENT_SECRET` in the backend environment; the client secret stays
on the server. Zyvo searches catalog metadata through the Spotify Web API and opens the official
Spotify link for playback. It does not stream Spotify audio inside Zyvo. Creator-uploaded audio
continues to play through Zyvo, subject to the uploader having rights to share it.

Zyvo Office Lite currently creates and edits local `.txt`, `.csv`, and `.md` files; PDF files open
in a compatible viewer on the device. It does not claim Microsoft Office-format compatibility.
Full DOCX/XLSX/PPTX editing and in-app PDF annotation require a configured hosted editor service
such as ONLYOFFICE or Collabora, or a separately configured Microsoft 365 integration.

AI story, image, and video endpoints call Cloudflare Workers AI when newly rotated credentials are
added to `backend/.env`; otherwise they return an explicit setup error. Video generation runs as a
background job and can take several minutes. Marketplace checkout uses a server-created Razorpay
order, Android Standard Checkout, server-side signature/payment verification, and a signed
`payment.captured` webhook. It stays disabled until all three Razorpay values are configured:
`RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, and `RAZORPAY_WEBHOOK_SECRET`. Start with Razorpay test
keys and configure the webhook URL as `https://<your-render-service>.onrender.com/api/webhooks/razorpay`.
Only mark orders paid after Razorpay confirms the captured payment; never place the key secret in
Android source or the APK.

The advanced multi-track video editor, hosted Office editing, production-scale cloud database/media
storage, and licensed in-app streaming still need provider/infrastructure work. Real payments require an approved
Razorpay merchant account, configured webhook, and a successful test-mode checkout.

## Android API address

The Android emulator reaches the development API at `http://10.0.2.2:5000`. Override it with the
Gradle property `zyvoApiBaseUrl` when building for another development server. Production builds
must use an HTTPS API endpoint.

Open the project in Android Studio with JDK 17 or newer and Android SDK 35 installed.

## Deploy the API to Render

The repository includes [`render.yaml`](./render.yaml) for a Node 24 API service with a persistent
disk for SQLite and uploaded media (Render persistent disks may require a paid plan). Create a Render Blueprint from the repository, enter the
Razorpay test credentials when prompted, then set the exact public web origin in
`ZYVO_CORS_ORIGINS` (the blueprint's `https://zyvo.app` value is a placeholder). Add Cloudflare AI
credentials in Render's environment settings if AI generation is needed. Render deployment and
provider activation still require your own accounts and credentials.

After deployment, set the Android Gradle property `zyvoApiBaseUrl` to the HTTPS API URL, for example
`https://zyvo-api.onrender.com`, and build the app. Do not point a public APK at localhost.

## Production requirements

The local backend is a single-server development deployment, not a public hosted service. Before a
public launch, use HTTPS and persistent storage, explicit CORS origins, backups, monitoring, and
verified Razorpay/AI provider configuration. Do not expose the development server directly to the
public internet.

Never put provider API keys in Android source code or APKs. Store rotated credentials only in the
backend's ignored `.env` file or the deployment's secret manager. Any keys previously pasted into
chat should be revoked and replaced.
