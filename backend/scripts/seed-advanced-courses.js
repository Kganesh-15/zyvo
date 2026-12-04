const path = require("node:path");
const catalogPath = path.join(__dirname, "advanced-courses.js");
const catalog = require(catalogPath);

const dryRun = process.argv.includes("--dry-run");
const baseUrl = (process.env.ZYVO_API_BASE_URL || "http://127.0.0.1:3000").replace(/\/+$/, "");

// Checks the catalogue shape up front so a broken edit fails with a clear message.
function validateCatalog(courses) {
  if (!Array.isArray(courses) || courses.length === 0) {
    throw new Error(`advanced-courses.js must export { courses: [...] } (loaded from ${catalogPath}).`);
  }
  courses.forEach((course, ci) => {
    const where = `course #${ci + 1} "${course.title || "?"}"`;
    if (!course.title) throw new Error(`${where}: missing title.`);
    if (!course.description) throw new Error(`${where}: missing description.`);
    if (!Number.isInteger(course.priceMinor)) throw new Error(`${where}: priceMinor must be a whole number (paise).`);
    if (!Array.isArray(course.lessons)) throw new Error(`${where}: "lessons" must be a list.`);
    course.lessons.forEach((lesson, li) => {
      const lwhere = `${where}, lesson #${li + 1} "${lesson.title || "?"}"`;
      if (!lesson.title) throw new Error(`${lwhere}: missing title.`);
      if (!lesson.content) throw new Error(`${lwhere}: missing content.`);
      if (lesson.quiz !== undefined && !Array.isArray(lesson.quiz)) throw new Error(`${lwhere}: "quiz" must be a list.`);
      (lesson.quiz || []).forEach((q, qi) => {
        if (!Array.isArray(q.options) || q.options.length < 2) throw new Error(`${lwhere}, question ${qi + 1}: needs at least 2 options.`);
        if (!Number.isInteger(q.correctOption) || q.correctOption < 0 || q.correctOption >= q.options.length) {
          throw new Error(`${lwhere}, question ${qi + 1}: correctOption must be an index between 0 and ${q.options.length - 1}.`);
        }
      });
    });
  });
  return courses;
}

async function api(method, route, token, body) {
  const response = await fetch(baseUrl + route, {
    method,
    headers: {
      "Content-Type": "application/json",
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
    },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const json = await response.json().catch(() => null);
  if (!response.ok) {
    const message = json?.error?.message || json?.message || `HTTP ${response.status}`;
    throw new Error(`${method} ${route} failed: ${message}`);
  }
  return json;
}

async function login() {
  const identity = process.env.ZYVO_CREATOR_IDENTITY;
  const password = process.env.ZYVO_CREATOR_PASSWORD;
  if (!identity || !password) {
    throw new Error("Set ZYVO_CREATOR_IDENTITY and ZYVO_CREATOR_PASSWORD (environment variables).");
  }
  const session = await api("POST", "/api/auth/login", null, { identity, password });
  if (!session.token) throw new Error("Login succeeded but no session token was returned.");
  return session.token;
}

async function seedViaSecret(courses) {
  const response = await fetch(baseUrl + "/api/admin/seed-courses", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "x-seed-secret": process.env.ZYVO_SEED_SECRET,
    },
    body: JSON.stringify({ courses }),
  });
  const json = await response.json().catch(() => null);
  if (!response.ok) {
    const message = json?.error?.message || `HTTP ${response.status}`;
    throw new Error(`Seed failed: ${message}`);
  }
  return json;
}

async function main() {
  const courses = validateCatalog(catalog.courses);

  if (dryRun) {
    console.log(`Dry run: ${courses.length} courses would be created on ${baseUrl}`);
    for (const course of courses) {
      const lessons = course.lessons;
      console.log(`- ${course.title} (Rs ${course.priceMinor / 100}, ${lessons.length} lessons)`);
      for (const lesson of lessons) {
        console.log(`    * ${lesson.title}: ${(lesson.quiz || []).length} quiz questions`);
      }
    }
    return;
  }

  if (process.env.ZYVO_SEED_SECRET) {
    // Preferred path: no personal account or password needed.
    const result = await seedViaSecret(courses);
    for (const title of result.created) console.log(`ADD   ${title}`);
    for (const title of result.skipped) console.log(`SKIP  ${title} (already exists)`);
    console.log("Done.");
    return;
  }

  const token = await login();
  const existing = await api("GET", "/api/education/courses", token);
  const existingTitles = new Set((existing.items || []).map((item) => item.title));

  for (const course of courses) {
    if (existingTitles.has(course.title)) {
      console.log(`SKIP  ${course.title} (already exists)`);
      continue;
    }
    const created = await api("POST", "/api/education/courses", token, {
      title: course.title,
      description: course.description,
      priceMinor: course.priceMinor,
    });
    const courseId = created.course.id;
    console.log(`ADD   ${course.title}`);

    // Lessons are created in order; the server assigns positions by creation order.
    for (const lesson of course.lessons) {
      await api("POST", `/api/education/courses/${courseId}/lessons`, token, {
        title: lesson.title,
        content: lesson.content,
        example: lesson.example || "",
        exercise: lesson.exercise || "",
        quiz: (lesson.quiz || []).map((q) => ({
          question: q.question,
          options: q.options,
          correctOption: q.correctOption,
          explanation: q.explanation || "",
        })),
      });
      console.log(`      + ${lesson.title}`);
    }
  }
  console.log("Done.");
}

main().catch((error) => {
  console.error(error.message);
  process.exitCode = 1;
});