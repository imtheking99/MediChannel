// Run against a disposable seeded database. Creates fictional records for the checks.
import assert from "node:assert/strict";
import { randomInt, randomUUID } from "node:crypto";
import { writeFileSync } from "node:fs";
const root = process.env.API_BASE_URL || "http://localhost:8080";
const pw = process.env.DEMO_PASSWORD,
  adminPw = process.env.ADMIN_PASSWORD;
if (!pw || !adminPw) throw Error("Load your local .env first. See README.");
const results = [];
async function test(name, desc, fn) {
  try {
    await fn();
    results.push({ name, description: desc, result: "PASS" });
    console.log("PASS", name);
  } catch (e) {
    results.push({ name, description: desc, result: "FAIL" });
    console.error("FAIL", name, e.message);
    throw e;
  }
}
async function call(path, { data, token, status = 200 } = {}) {
  const res = await fetch(root + path, {
    method: data === undefined ? "GET" : "POST",
    headers: {
      "Content-Type": "application/json",
      ...(token ? { Authorization: "Bearer " + token } : {}),
    },
    body: data === undefined ? undefined : JSON.stringify(data),
  });
  assert.equal(
    res.status,
    status,
    path + " expected " + status + " received " + res.status,
  );
  const body = await res.text();
  return body ? JSON.parse(body) : null;
}
const post = (path, data, token, status = 204) =>
  call("/api/" + path, { data, token, status });
const get = (path, token, status = 200) =>
  call("/api/" + path, { token, status });
const login = async (email, password = pw) =>
  (await post("login", { email, password }, null, 200)).token;
const stamp = randomUUID().slice(0, 8);
const patient = (i) => ({
  name: "Sample Patient " + i,
  email: "test-" + stamp + "-" + i + "@example.test",
  nic: String(randomInt(100000000, 999999999)) + "V",
  dob: "2000-05-11",
  gender: "Other",
  phone: "0700000000",
  address: "Fictional test address",
});
async function main() {
  let c,
    doc,
    mgr,
    admin,
    other,
    otherProfile = patient(1),
    P,
    D,
    S,
    A,
    O,
    R,
    physical,
    room,
    temporary;
  const now = new Date(Date.now() + 19800000);
  const when = (days, hour) => {
    const d = new Date(now);
    d.setUTCDate(d.getUTCDate() + days);
    d.setUTCHours(hour, 0, 0, 0);
    return d.toISOString().slice(0, 16);
  };
  await test("Health", "GET /health reports a reachable database.", async () =>
    assert.equal((await call("/health")).status, "UP"),
  );
  await test(
    "Guest search",
    "An anonymous visitor can filter sessions by type.",
    async () =>
      assert(
        (await get("public/sessions?kind=ONLINE")).every(
          (x) => x.kind === "ONLINE",
        ),
      ),
  );
  await test(
    "Guest protection",
    "A request to the appointment list without a token receives 401.",
    () => get("appointments", null, 401),
  );
  await test(
    "Patient registration validation",
    "Submit an invalid NIC and confirm the API rejects the profile.",
    () =>
      post(
        "register",
        { profile: { ...otherProfile, nic: "bad" }, password: pw },
        null,
        400,
      ),
  );
  await test(
    "Patient registration",
    "Register a fictional customer and sign in with the new account.",
    async () => {
      await post(
        "register",
        { profile: otherProfile, password: pw },
        null,
        201,
      );
      other = await login(otherProfile.email);
    },
  );
  await test(
    "Unique email",
    "Attempt a second registration with the same email and a different NIC.",
    () =>
      post(
        "register",
        { profile: { ...patient(3), email: otherProfile.email }, password: pw },
        null,
        409,
      ),
  );
  await test(
    "Unique NIC",
    "Attempt a second registration with the same NIC and a different email.",
    () =>
      post(
        "register",
        { profile: { ...patient(4), nic: otherProfile.nic }, password: pw },
        null,
        409,
      ),
  );
  await test(
    "Role bootstrap",
    "Authenticate the four seeded roles and check their account projections.",
    async () => {
      [c, doc, mgr, admin] = await Promise.all([
        login("patient@example.test"),
        login("doctor@example.test"),
        login("manager@example.test"),
        login(process.env.ADMIN_EMAIL, adminPw),
      ]);
      for (const [token, role] of [
        [c, "CUSTOMER"],
        [doc, "DOCTOR"],
        [mgr, "MANAGER"],
        [admin, "ADMIN"],
      ])
        assert.equal((await get("me", token)).role, role);
    },
  );
  await test(
    "Patient denied reports",
    "A customer receives 403 on the reports endpoint.",
    () => get("reports", c, 403),
  );
  await test(
    "Manager denied audit",
    "A manager receives 403 on the admin audit endpoint.",
    () => get("admin/audit", mgr, 403),
  );
  await test(
    "Directory",
    "Read demo doctor and room IDs from the public and management directories.",
    async () => {
      D = (await get("public/catalog/doctors"))[0].id;
      room = (await get("manager/directory", mgr)).rooms[0].id;
    },
  );
  const day = randomInt(100, 15000);
  const session = (kind, days, capacity = 4) => ({
    kind,
    doctor: D,
    room: kind === "ONLINE" ? null : room,
    start: when(days, 9),
    end: when(days, 11),
    capacity,
    minutes: 10,
    fee: 2500,
    status: "OPEN",
  });
  await test(
    "Room validation",
    "A physical session without a room receives 400.",
    () =>
      post(
        "manager/session",
        { ...session("PHYSICAL", day), room: null },
        mgr,
        400,
      ),
  );
  await test("Capacity range", "A session with 61 places receives 400.", () =>
    post("manager/session", session("ONLINE", day, 61), mgr, 400),
  );
  await test(
    "Create session",
    "Create an open physical session with four appointment numbers.",
    async () => {
      S = (await post("manager/session", session("PHYSICAL", day), mgr, 201))
        .id;
    },
  );
  await test(
    "Overlap rejection",
    "A second session for the same consultant at the same time receives 409.",
    () => post("manager/session", session("ONLINE", day), mgr, 409),
  );
  await test(
    "Book physical",
    "Book the visit and verify its initial number, amount, room and estimate.",
    async () => {
      A = (
        await post(
          "appointments",
          { session: S, reason: "Fictional test visit" },
          c,
          201,
        )
      ).id;
      P = (await get("appointments", c)).find((a) => a.id === A);
      assert.equal(P.number, 1);
      assert(P.room_name && P.estimate);
      assert.equal(Number(P.amount), 2500);
    },
  );
  await test(
    "Duplicate booking",
    "A second active booking for the same patient receives 409.",
    () =>
      post("appointments", { session: S, reason: "Second request" }, c, 409),
  );
  await test(
    "Visit ownership",
    "A different patient cannot open this booking record.",
    () => get("appointments/" + A + "/record", other, 403),
  );
  await test(
    "Manager medical privacy",
    "The manager cannot open the patient’s medical record.",
    () => get("appointments/" + A + "/record", mgr, 403),
  );
  await test(
    "Admin medical privacy",
    "The administrator cannot open the patient’s medical record.",
    () => get("appointments/" + A + "/record", admin, 403),
  );
  await test(
    "Treating doctor access",
    "The assigned doctor sees the decrypted reason.",
    async () =>
      assert.equal(
        (await get("appointments/" + A + "/record", doc)).reason,
        "Fictional test visit",
      ),
  );
  await test(
    "Unpaid cancellation",
    "Cancel a future unpaid booking and retain its cancelled row.",
    async () => {
      await post("appointments/" + A + "/action/cancel", {}, c);
      assert.equal(
        (await get("appointments", c)).find((x) => x.id === A).status,
        "CANCELLED",
      );
    },
  );
  await test(
    "Never reuse a number",
    "Rebook the same session and check that the next number is two.",
    async () => {
      A = (
        await post(
          "appointments",
          { session: S, reason: "Fictional second visit" },
          c,
          201,
        )
      ).id;
      assert.equal(
        (await get("appointments", c)).find((x) => x.id === A).number,
        2,
      );
    },
  );
  await test(
    "Estimate after delay",
    "A 20 minute delay produces a 20 minute shift in the estimate.",
    async () => {
      const before = (await get("appointments", c)).find((x) => x.id === A);
      await post("sessions/" + S + "/delay?delay=20", {}, mgr);
      const after = (await get("appointments", c)).find((x) => x.id === A);
      assert.equal(
        new Date(after.estimate) - new Date(before.estimate),
        1200000,
      );
    },
  );
  await test(
    "Delay notification",
    "The affected patient has a stored delay notification.",
    async () =>
      assert(
        (await get("notifications", c)).some(
          (x) => x.appointment === A && x.message.includes("20"),
        ),
      ),
  );
  await test(
    "Payment protection",
    "Mark a booking as paid and verify customer cancellation returns 409.",
    async () => {
      await post("appointments/" + A + "/action/payment?method=CARD", {}, mgr);
      await post("appointments/" + A + "/action/cancel", {}, c, 409);
    },
  );
  await test(
    "Physical queue",
    "Start the session, check that a booked patient must arrive, then call the patient.",
    async () => {
      await post("sessions/" + S + "/start", {}, doc);
      await post("sessions/" + S + "/next", {}, doc, 409);
      await post("appointments/" + A + "/action/arrive", {}, mgr);
      await post("sessions/" + S + "/next", {}, doc);
      assert.equal(
        (await get("appointments", c)).find((x) => x.id === A).serving,
        2,
      );
    },
  );
  await test(
    "Physical chat prohibited",
    "An in-person appointment cannot open an online chat room.",
    () => get("appointments/" + A + "/chat", doc, 403),
  );
  await test(
    "Consultation summary",
    "Save notes, complete the consultation and read the prescription as the patient.",
    async () => {
      await post(
        "appointments/" + A + "/notes",
        {
          diagnosis: "Fictional review",
          advice: "Demo advice",
          prescription: "Demo entry",
        },
        doc,
      );
      await post("appointments/" + A + "/action/complete", {}, doc);
      assert.equal(
        (await get("appointments/" + A + "/record", c)).prescription,
        "Demo entry",
      );
    },
  );
  await test(
    "One feedback",
    "Submit one rating and verify a duplicate receives 409.",
    async () => {
      await post(
        "appointments/" + A + "/feedback",
        { rating: 5, comment: "Fictional feedback" },
        c,
        201,
      );
      await post(
        "appointments/" + A + "/feedback",
        { rating: 4, comment: "Again" },
        c,
        409,
      );
    },
  );
  await test("Session closure", "End the completed physical session.", () =>
    post("sessions/" + S + "/end", {}, doc),
  );
  await test(
    "Last-number race",
    "Send two concurrent bookings for one place. Exactly one succeeds.",
    async () => {
      O = (
        await post("manager/session", session("ONLINE", day + 1, 1), mgr, 201)
      ).id;
      const r = await Promise.all(
        [c, other].map((token) =>
          fetch(root + "/api/appointments", {
            method: "POST",
            headers: {
              Authorization: "Bearer " + token,
              "Content-Type": "application/json",
            },
            body: JSON.stringify({ session: O, reason: "Concurrent demo" }),
          }),
        ),
      );
      assert.deepEqual(r.map((x) => x.status).sort(), [201, 409]);
      const i = r.findIndex((x) => x.status === 201);
      R = (await r[i].json()).id;
      physical = i === 0 ? c : other;
    },
  );
  await test(
    "Room closed before call",
    "The winning patient receives 403 before the online appointment starts.",
    () => get("appointments/" + R + "/chat", physical, 403),
  );
  await test(
    "Online room opens",
    "Start the session, call the patient and open their online chat.",
    async () => {
      await post("sessions/" + O + "/start", {}, doc);
      await post("sessions/" + O + "/next", {}, doc);
      assert(Array.isArray(await get("appointments/" + R + "/chat", physical)));
    },
  );
  await test(
    "Private WebSocket message",
    "Authenticate with a one-use ticket, send chat via WebSocket and read the stored message.",
    async () => {
      const ticket = (await post("ticket", {}, physical, 200)).ticket;
      const ws = new WebSocket(root.replace(/^http/, "ws") + "/live");
      await new Promise((resolve, reject) => {
        const limit = setTimeout(() => {
          ws.close();
          reject(Error("WebSocket timeout"));
        }, 8000);
        ws.onopen = () => ws.send(JSON.stringify({ op: "auth", ticket }));
        ws.onmessage = (e) => {
          const m = JSON.parse(e.data);
          if (m.kind === "ready")
            ws.send(
              JSON.stringify({
                op: "chat",
                appointment: R,
                text: "Demo verified chat",
              }),
            );
          if (m.kind === "chat") {
            clearTimeout(limit);
            ws.close();
            resolve();
          }
        };
        ws.onerror = () => reject(Error("WebSocket failed"));
      });
      assert(
        (await get("appointments/" + R + "/chat", doc)).some(
          (x) => x.body === "Demo verified chat",
        ),
      );
    },
  );
  await test(
    "Read-only archive",
    "Complete the online appointment and retain the encrypted chat history.",
    async () => {
      await post("appointments/" + R + "/action/complete", {}, doc);
      assert((await get("appointments/" + R + "/chat", physical)).length > 0);
    },
  );
  await test(
    "Session cancellation",
    "Cancel a booked session and verify the stored appointment and notification.",
    async () => {
      const sid = (
        await post("manager/session", session("ONLINE", day + 2), mgr, 201)
      ).id;
      const ap = (
        await post(
          "appointments",
          { session: sid, reason: "Cancellation example" },
          c,
          201,
        )
      ).id;
      await post("sessions/" + sid + "/cancel", {}, mgr);
      assert.equal(
        (await get("appointments", c)).find((x) => x.id === ap).status,
        "CANCELLED",
      );
      assert(
        (await get("notifications", c)).some(
          (x) => x.appointment === ap && x.message === "Session cancelled",
        ),
      );
    },
  );
  await test(
    "Temporary password",
    "New staff must replace their temporary password before opening reports.",
    async () => {
      temporary = "staff-" + stamp + "@example.test";
      await post(
        "admin/staff",
        {
          role: "MANAGER",
          email: temporary,
          name: "Fictional Staff",
          password: pw,
        },
        admin,
        201,
      );
      const t = await login(temporary);
      await get("reports", t, 403);
      await post("password", { password: pw + "1" }, t);
      await get("me", t, 401);
      await get("reports", await login(temporary, pw + "1"));
    },
  );
  await test(
    "Admin self-protection",
    "The administrator cannot deactivate their own account.",
    async () => {
      const id = (await get("me", admin)).id;
      await post("admin/users/" + id + "/active?value=false", {}, admin, 403);
    },
  );
  await test(
    "Audit trail",
    "Find a record opening in the audit log without any reason, diagnosis or prescription.",
    async () => {
      const entries = await get("admin/audit", admin);
      assert(entries.some((x) => x.action.startsWith("RECORD_OPEN")));
      assert(!JSON.stringify(entries).includes("Fictional test visit"));
    },
  );
  await test(
    "Login lock",
    "Five failed logins on a fresh account block the correct password.",
    async () => {
      for (let i = 0; i < 5; i++)
        await post(
          "login",
          { email: otherProfile.email, password: "invalid" },
          null,
          401,
        );
      await post(
        "login",
        { email: otherProfile.email, password: pw },
        null,
        401,
      );
    },
  );
}
try {
  await main();
} catch {
  process.exitCode = 1;
} finally {
  if (process.env.TEST_RESULTS)
    writeFileSync(process.env.TEST_RESULTS, JSON.stringify(results, null, 2));
  console.log(
    results.filter((x) => x.result === "PASS").length + " checks passed.",
  );
}
