// Additional acceptance cases. Run on a fresh, disposable seeded database.
import assert from "node:assert/strict";
import { randomInt, randomUUID } from "node:crypto";
import { writeFileSync } from "node:fs";
const api = process.env.API_BASE_URL || "http://localhost:8080";
const password = process.env.DEMO_PASSWORD;
const results = [];
async function request(route, token, data, status = 200) {
  const res = await fetch(api + "/api/" + route, {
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
    route + " expected " + status + " received " + res.status,
  );
  const body = await res.text();
  return body ? JSON.parse(body) : null;
}
const login = async (role) =>
  (
    await request("login", null, {
      email: role + "@example.test",
      password: role === "admin" ? process.env.ADMIN_PASSWORD : password,
    })
  ).token;
async function test(name, description, fn) {
  await fn();
  results.push({ name, description, result: "PASS" });
  console.log("PASS", name);
}
async function run() {
  const [mgr, doc, patient, admin] = await Promise.all(
    ["manager", "doctor", "patient", "admin"].map(login),
  );
  const id = (await request("me", doc)).id,
    room = (await request("manager/directory", mgr)).rooms[0].id;
  const now = Date.now();
  const local = (t) => new Date(t + 19800000).toISOString().slice(0, 19);
  const create = async (kind, start, length = 5, doctor = id) =>
    (
      await request(
        "manager/session",
        mgr,
        {
          doctor,
          room: kind === "ONLINE" ? null : room,
          start: local(start),
          end: local(start + length * 60000),
          kind,
          capacity: 6,
          minutes: 5,
          fee: 1250,
          status: "OPEN",
        },
        201,
      )
    ).id;
  const book = (sid, token = patient, expected = 201) =>
    request(
      "appointments",
      token,
      { session: sid, reason: "Fictional boundary test" },
      expected,
    );
  const after = (n) => now + n * 60000;
  await test(
    "Physical booking cutoff",
    "A session that starts in 45 minutes rejects a physical booking.",
    async () => {
      const sid = await create("PHYSICAL", after(45));
      await book(sid, patient, 409);
    },
  );
  await test(
    "Online booking cutoff",
    "A session that starts in 20 minutes rejects an online booking.",
    async () => {
      const sid = await create("ONLINE", after(20));
      await book(sid, patient, 409);
    },
  );
  await test(
    "Three-hour cancellation cutoff",
    "An online session in 90 minutes accepts a booking but denies a cancellation.",
    async () => {
      const sid = await create("ONLINE", after(90));
      const a = await book(sid);
      await request(
        "appointments/" + a.id + "/action/cancel",
        patient,
        {},
        409,
      );
    },
  );
  const suffix = randomUUID().slice(0, 8);
  const staffEmail = "consultant-" + suffix + "@example.test";
  const secondDoc = (
    await request(
      "admin/staff",
      admin,
      { name: "Second Example", email: staffEmail, password, role: "DOCTOR" },
      201,
    )
  ).id;
  const temp = (await request("login", null, { email: staffEmail, password }))
    .token;
  await request("password", temp, { password: password + "2" }, 204);
  const secondToken = (
    await request("login", null, {
      email: staffEmail,
      password: password + "2",
    })
  ).token;
  const spec = (await request("public/catalog/specialisations"))[0].id;
  await request(
    "manager/doctor",
    mgr,
    {
      doctor: secondDoc,
      name: "Second Example",
      slmc: "TEST-" + suffix,
      spec,
      qualifications: "Fictional profile",
      fee: 1250,
      bio: "",
    },
    204,
  );
  const future = now + randomInt(200, 7000) * 86400000;
  await test(
    "Room conflict across doctors",
    "Two different consultants cannot use the same room at overlapping times.",
    async () => {
      await create("PHYSICAL", future, 30);
      await request(
        "manager/session",
        mgr,
        {
          doctor: secondDoc,
          room,
          start: local(future + 60000),
          end: local(future + 1200000),
          kind: "PHYSICAL",
          capacity: 3,
          minutes: 10,
          fee: 1250,
          status: "OPEN",
        },
        409,
      );
    },
  );
  const sid = await create("ONLINE", future + 86400000, 50),
    appt = (await book(sid)).id;
  await test(
    "Different doctor blocked",
    "A doctor assigned to another session cannot read this reason for visit or list its patients.",
    async () => {
      await request(
        "appointments/" + appt + "/record",
        secondToken,
        undefined,
        403,
      );
      await request("reception?session=" + sid, secondToken, undefined, 403);
    },
  );
  const members = [patient];
  for (let i = 1; i <= 3; i++) {
    const email = "queue-" + suffix + "-" + i + "@example.test";
    await request(
      "register",
      null,
      {
        profile: {
          name: "Fictional queue member " + i,
          email,
          nic: randomInt(100000000, 999999999) + "X",
          dob: "2000-01-01",
          gender: "Other",
          phone: "0700000000",
          address: "Fictional address",
        },
        password,
      },
      201,
    );
    const token = (await request("login", null, { email, password })).token;
    members.push(token);
    await book(sid, token);
  }
  await test(
    "Three-away alert",
    "At session start the fourth person has three ahead and receives the threshold alert.",
    async () => {
      await request("sessions/" + sid + "/start", doc, {}, 204);
      const fourth = (await request("appointments", members[3])).find(
        (x) => x.session_id === sid,
      );
      assert.equal(fourth.ahead, 3);
      assert(
        (await request("notifications", members[3])).some(
          (x) => x.appointment === fourth.id && x.message.includes("Three"),
        ),
      );
      assert(
        !(await request("notifications", members[2])).some(
          (x) => x.appointment === fourth.id,
        ),
      );
    },
  );
  await request("sessions/" + sid + "/next", doc, {}, 204);
  async function exchange(token, payload) {
    const ticket = (await request("ticket", token, {})).ticket;
    return new Promise((resolve, reject) => {
      const ws = new WebSocket(api.replace(/^http/, "ws") + "/live");
      const timeout = setTimeout(() => {
        ws.close();
        reject(Error("Timeout"));
      }, 5000);
      ws.onopen = () => ws.send(JSON.stringify({ op: "auth", ticket }));
      ws.onmessage = (e) => {
        const m = JSON.parse(e.data);
        if (m.kind === "ready") ws.send(JSON.stringify(payload));
        if (m.kind === "error") {
          clearTimeout(timeout);
          ws.close();
          resolve(m.message);
        }
      };
      ws.onerror = () => reject(Error("Socket error"));
    });
  }
  await test(
    "Socket ownership",
    "An unrelated patient cannot type into the active online consultation.",
    async () =>
      assert.equal(
        await exchange(members[1], { op: "typing", appointment: appt }),
        "Access denied",
      ),
  );
  await test(
    "Chat maximum length",
    "A 1,001-character message from the owner is refused.",
    async () =>
      assert.match(
        await exchange(patient, {
          op: "chat",
          appointment: appt,
          text: "x".repeat(1001),
        }),
        /1000/,
      ),
  );
  await test(
    "Archived chat is read-only",
    "After completion the patient can read history but a new socket message is refused.",
    async () => {
      await request("appointments/" + appt + "/action/complete", doc, {}, 204);
      await request("appointments/" + appt + "/chat", patient);
      assert.equal(
        await exchange(patient, {
          op: "chat",
          appointment: appt,
          text: "late",
        }),
        "Access denied",
      );
    },
  );
  await test(
    "Account revocation",
    "Deactivate the second consultant and confirm their previously valid token receives 401.",
    async () => {
      await request(
        "admin/users/" + secondDoc + "/active?value=false",
        admin,
        {},
        204,
      );
      await request("me", secondToken, undefined, 401);
    },
  );
}
try {
  await run();
} catch (e) {
  console.error(e.message);
  process.exitCode = 1;
} finally {
  if (process.env.TEST_RESULTS)
    writeFileSync(process.env.TEST_RESULTS, JSON.stringify(results, null, 2));
  console.log(results.length + " additional checks passed.");
}
