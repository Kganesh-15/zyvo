const fs = require("node:fs");
const path = require("node:path");
const { DatabaseSync } = require("node:sqlite");

function openDatabase(databasePath) {
  fs.mkdirSync(path.dirname(databasePath), { recursive: true });

  const db = new DatabaseSync(databasePath);
  db.exec(`
    PRAGMA foreign_keys = ON;
    PRAGMA journal_mode = WAL;
    PRAGMA busy_timeout = 5000;

    CREATE TABLE IF NOT EXISTS users (
      id TEXT PRIMARY KEY,
      username TEXT NOT NULL UNIQUE COLLATE NOCASE,
      email TEXT NOT NULL UNIQUE COLLATE NOCASE,
      display_name TEXT NOT NULL,
      password_hash TEXT NOT NULL,
      password_salt TEXT NOT NULL,
      bio TEXT NOT NULL DEFAULT '',
      avatar_url TEXT,
      cover_url TEXT,
      website_url TEXT NOT NULL DEFAULT '',
      created_at TEXT NOT NULL
    );

    CREATE TABLE IF NOT EXISTS sessions (
      id TEXT PRIMARY KEY,
      user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      expires_at INTEGER NOT NULL,
      created_at TEXT NOT NULL
    );
    CREATE INDEX IF NOT EXISTS sessions_user_id ON sessions(user_id);

    CREATE TABLE IF NOT EXISTS posts (
      id TEXT PRIMARY KEY,
      author_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      content_type TEXT NOT NULL CHECK (content_type IN ('post', 'video', 'story', 'audio')),
      body TEXT NOT NULL DEFAULT '',
      media_url TEXT,
      category TEXT,
      subcategory TEXT,
      created_at TEXT NOT NULL
    );
    CREATE INDEX IF NOT EXISTS posts_created_at ON posts(created_at DESC);

    CREATE TABLE IF NOT EXISTS follows (
      follower_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      followed_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      created_at TEXT NOT NULL,
      PRIMARY KEY (follower_id, followed_id),
      CHECK (follower_id != followed_id)
    );

    CREATE TABLE IF NOT EXISTS likes (
      user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      post_id TEXT NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
      created_at TEXT NOT NULL,
      PRIMARY KEY (user_id, post_id)
    );

    CREATE TABLE IF NOT EXISTS saved_posts (
      user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      post_id TEXT NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
      created_at TEXT NOT NULL,
      PRIMARY KEY (user_id, post_id)
    );

    CREATE TABLE IF NOT EXISTS watch_history (
      user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      post_id TEXT NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
      last_watched_at TEXT NOT NULL,
      watch_count INTEGER NOT NULL DEFAULT 1 CHECK (watch_count > 0),
      PRIMARY KEY (user_id, post_id)
    );
    CREATE INDEX IF NOT EXISTS watch_history_user_recent ON watch_history(user_id, last_watched_at DESC);

    CREATE TABLE IF NOT EXISTS playlists (
      id TEXT PRIMARY KEY,
      user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      title TEXT NOT NULL,
      created_at TEXT NOT NULL,
      UNIQUE (user_id, title)
    );
    CREATE INDEX IF NOT EXISTS playlists_user_created ON playlists(user_id, created_at DESC);

    CREATE TABLE IF NOT EXISTS playlist_items (
      playlist_id TEXT NOT NULL REFERENCES playlists(id) ON DELETE CASCADE,
      post_id TEXT NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
      added_at TEXT NOT NULL,
      PRIMARY KEY (playlist_id, post_id)
    );

    CREATE TABLE IF NOT EXISTS notifications (
      id TEXT PRIMARY KEY,
      user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      actor_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      notification_type TEXT NOT NULL CHECK (notification_type IN ('like', 'comment', 'follow')),
      post_id TEXT REFERENCES posts(id) ON DELETE CASCADE,
      created_at TEXT NOT NULL,
      read_at TEXT,
      UNIQUE (user_id, actor_id, notification_type, post_id)
    );
    CREATE INDEX IF NOT EXISTS notifications_user_created ON notifications(user_id, created_at DESC);

    CREATE TABLE IF NOT EXISTS comments (
      id TEXT PRIMARY KEY,
      post_id TEXT NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
      author_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      body TEXT NOT NULL,
      created_at TEXT NOT NULL
    );
    CREATE INDEX IF NOT EXISTS comments_post_created ON comments(post_id, created_at);

    CREATE TABLE IF NOT EXISTS products (
      id TEXT PRIMARY KEY,
      seller_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      title TEXT NOT NULL,
      description TEXT NOT NULL DEFAULT '',
      price_minor INTEGER NOT NULL CHECK (price_minor >= 0),
      currency TEXT NOT NULL DEFAULT 'INR',
      image_url TEXT,
      deleted_at TEXT,
      created_at TEXT NOT NULL
    );

    CREATE TABLE IF NOT EXISTS cart_items (
      user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      product_id TEXT NOT NULL REFERENCES products(id) ON DELETE CASCADE,
      quantity INTEGER NOT NULL CHECK (quantity BETWEEN 1 AND 20),
      updated_at TEXT NOT NULL,
      PRIMARY KEY (user_id, product_id)
    );

    CREATE TABLE IF NOT EXISTS market_orders (
      id TEXT PRIMARY KEY,
      user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      razorpay_order_id TEXT UNIQUE,
      amount_minor INTEGER NOT NULL CHECK (amount_minor > 0),
      currency TEXT NOT NULL CHECK (currency = 'INR'),
      status TEXT NOT NULL CHECK (status IN ('pending', 'paid', 'failed')),
      payment_id TEXT UNIQUE,
      created_at TEXT NOT NULL,
      updated_at TEXT NOT NULL,
      paid_at TEXT
    );
    CREATE INDEX IF NOT EXISTS market_orders_user_created ON market_orders(user_id, created_at DESC);

    CREATE TABLE IF NOT EXISTS market_order_items (
      order_id TEXT NOT NULL REFERENCES market_orders(id) ON DELETE CASCADE,
      product_id TEXT NOT NULL,
      title TEXT NOT NULL,
      unit_price_minor INTEGER NOT NULL CHECK (unit_price_minor >= 0),
      quantity INTEGER NOT NULL CHECK (quantity BETWEEN 1 AND 20),
      PRIMARY KEY (order_id, product_id)
    );

    CREATE TABLE IF NOT EXISTS courses (
      id TEXT PRIMARY KEY,
      creator_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      title TEXT NOT NULL,
      description TEXT NOT NULL DEFAULT '',
      media_url TEXT,
      price_minor INTEGER NOT NULL DEFAULT 0 CHECK (price_minor >= 0),
      product_id TEXT UNIQUE,
      archived_at TEXT,
      created_at TEXT NOT NULL
    );

    CREATE TABLE IF NOT EXISTS enrollments (
      user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      course_id TEXT NOT NULL REFERENCES courses(id) ON DELETE CASCADE,
      created_at TEXT NOT NULL,
      PRIMARY KEY (user_id, course_id)
    );

    CREATE TABLE IF NOT EXISTS course_lessons (
      id TEXT PRIMARY KEY,
      course_id TEXT NOT NULL REFERENCES courses(id) ON DELETE CASCADE,
      title TEXT NOT NULL,
      content TEXT NOT NULL,
      example TEXT NOT NULL DEFAULT '',
      exercise TEXT NOT NULL DEFAULT '',
      position INTEGER NOT NULL CHECK (position >= 0),
      created_at TEXT NOT NULL,
      UNIQUE (course_id, position)
    );
    CREATE INDEX IF NOT EXISTS course_lessons_order ON course_lessons(course_id, position);

    CREATE TABLE IF NOT EXISTS course_quiz_questions (
      id TEXT PRIMARY KEY,
      lesson_id TEXT NOT NULL REFERENCES course_lessons(id) ON DELETE CASCADE,
      question TEXT NOT NULL,
      options_json TEXT NOT NULL,
      correct_option INTEGER NOT NULL CHECK (correct_option >= 0),
      explanation TEXT NOT NULL DEFAULT '',
      position INTEGER NOT NULL CHECK (position >= 0)
    );
    CREATE INDEX IF NOT EXISTS course_quiz_lesson_order ON course_quiz_questions(lesson_id, position);

    CREATE TABLE IF NOT EXISTS lesson_progress (
      user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      lesson_id TEXT NOT NULL REFERENCES course_lessons(id) ON DELETE CASCADE,
      score_percent INTEGER NOT NULL DEFAULT 0 CHECK (score_percent BETWEEN 0 AND 100),
      completed_at TEXT,
      updated_at TEXT NOT NULL,
      PRIMARY KEY (user_id, lesson_id)
    );

    CREATE TABLE IF NOT EXISTS jobs (
      id TEXT PRIMARY KEY,
      employer_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      title TEXT NOT NULL,
      company TEXT NOT NULL,
      location TEXT NOT NULL DEFAULT '',
      description TEXT NOT NULL,
      employment_type TEXT NOT NULL DEFAULT 'full_time'
        CHECK (employment_type IN ('full_time', 'part_time', 'contract', 'internship')),
      archived_at TEXT,
      created_at TEXT NOT NULL
    );

    CREATE TABLE IF NOT EXISTS applications (
      user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      job_id TEXT NOT NULL REFERENCES jobs(id) ON DELETE CASCADE,
      cover_note TEXT NOT NULL DEFAULT '',
      created_at TEXT NOT NULL,
      PRIMARY KEY (user_id, job_id)
    );

    CREATE TABLE IF NOT EXISTS saved_jobs (
      user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      job_id TEXT NOT NULL REFERENCES jobs(id) ON DELETE CASCADE,
      created_at TEXT NOT NULL,
      PRIMARY KEY (user_id, job_id)
    );

    CREATE TABLE IF NOT EXISTS ai_jobs (
      id TEXT PRIMARY KEY,
      user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      job_type TEXT NOT NULL CHECK (job_type IN ('video')),
      status TEXT NOT NULL CHECK (status IN ('queued', 'running', 'done', 'failed')),
      prompt TEXT NOT NULL,
      media_url TEXT,
      error_message TEXT,
      created_at TEXT NOT NULL,
      updated_at TEXT NOT NULL
    );
    CREATE INDEX IF NOT EXISTS ai_jobs_user_created ON ai_jobs(user_id, created_at DESC);
  `);

  const postColumns = new Set(db.prepare("PRAGMA table_info(posts)").all().map((column) => column.name));
  if (!postColumns.has("category")) db.exec("ALTER TABLE posts ADD COLUMN category TEXT");
  if (!postColumns.has("subcategory")) db.exec("ALTER TABLE posts ADD COLUMN subcategory TEXT");
  db.exec("CREATE INDEX IF NOT EXISTS posts_category_created ON posts(category, created_at DESC)");
  if (!postColumns.has("title")) db.exec("ALTER TABLE posts ADD COLUMN title TEXT NOT NULL DEFAULT ''");
  if (!postColumns.has("source_type")) {
    db.exec("ALTER TABLE posts ADD COLUMN source_type TEXT NOT NULL DEFAULT 'upload' CHECK (source_type IN ('upload', 'external'))");
  }
  if (!postColumns.has("external_platform")) db.exec("ALTER TABLE posts ADD COLUMN external_platform TEXT");
  if (!postColumns.has("external_video_id")) db.exec("ALTER TABLE posts ADD COLUMN external_video_id TEXT");
  if (!postColumns.has("external_url")) db.exec("ALTER TABLE posts ADD COLUMN external_url TEXT");
  if (!postColumns.has("thumbnail_url")) db.exec("ALTER TABLE posts ADD COLUMN thumbnail_url TEXT");
  if (!postColumns.has("tags_json")) db.exec("ALTER TABLE posts ADD COLUMN tags_json TEXT NOT NULL DEFAULT '[]'");
  if (!postColumns.has("visibility")) {
    db.exec("ALTER TABLE posts ADD COLUMN visibility TEXT NOT NULL DEFAULT 'public' CHECK (visibility IN ('public', 'unlisted', 'private'))");
  }
  if (!postColumns.has("publication_status")) {
    db.exec("ALTER TABLE posts ADD COLUMN publication_status TEXT NOT NULL DEFAULT 'published' CHECK (publication_status IN ('draft', 'published', 'removed'))");
  }
  db.exec("CREATE INDEX IF NOT EXISTS posts_source_created ON posts(source_type, created_at DESC)");
  db.exec("CREATE INDEX IF NOT EXISTS posts_external_video ON posts(external_platform, external_video_id)");

  const userColumns = new Set(db.prepare("PRAGMA table_info(users)").all().map((column) => column.name));
  if (!userColumns.has("cover_url")) db.exec("ALTER TABLE users ADD COLUMN cover_url TEXT");
  if (!userColumns.has("website_url")) db.exec("ALTER TABLE users ADD COLUMN website_url TEXT NOT NULL DEFAULT ''");

  const courseColumns = new Set(db.prepare("PRAGMA table_info(courses)").all().map((column) => column.name));
  if (!courseColumns.has("price_minor")) db.exec("ALTER TABLE courses ADD COLUMN price_minor INTEGER NOT NULL DEFAULT 0");
  if (!courseColumns.has("product_id")) db.exec("ALTER TABLE courses ADD COLUMN product_id TEXT");
  db.exec("CREATE UNIQUE INDEX IF NOT EXISTS courses_product_id ON courses(product_id)");

  const jobColumns = new Set(db.prepare("PRAGMA table_info(jobs)").all().map((column) => column.name));
  if (!jobColumns.has("employment_type")) {
    db.exec("ALTER TABLE jobs ADD COLUMN employment_type TEXT NOT NULL DEFAULT 'full_time'");
  }
  if (!jobColumns.has("archived_at")) db.exec("ALTER TABLE jobs ADD COLUMN archived_at TEXT");
  if (!courseColumns.has("archived_at")) db.exec("ALTER TABLE courses ADD COLUMN archived_at TEXT");
  const productColumns = new Set(db.prepare("PRAGMA table_info(products)").all().map((column) => column.name));
  if (!productColumns.has("deleted_at")) db.exec("ALTER TABLE products ADD COLUMN deleted_at TEXT");

  return db;
}

module.exports = { openDatabase };