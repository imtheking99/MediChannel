"use client";
import { useEffect, useState } from "react";
import {
  api,
  useData,
  Panel,
  Form,
  State,
  Badge,
  Pager,
  fmt,
  cash,
  landing,
  personal,
  password,
  field,
} from "./ui";
import { useLive } from "./useLive";
import { Patient, Doctor, Visit } from "./Visits";
import { Manager, Admin } from "./Staff";
export default function Portal({ area }) {
  const [me, setMe] = useState(null),
    [visit, setVisit] = useState(null),
    [book, setBook] = useState(null);
  const [authTick, bump] = useState(0);
  useEffect(() => {
    if (book)
      document
        .getElementById("booking")
        ?.scrollIntoView({ behavior: "smooth" });
  }, [book]);
  useEffect(() => {
    api("me")
      .then(setMe)
      .catch(() => setMe(null));
  }, [authTick]);
  const live = useLive(me && !me.temporary ? me.id : 0);
  const [notices, ne] = useData(
    area === "public" ? "public/notices" : null,
    live.tick,
  );
  const [feedback] = useData(
    area === "public" ? "public/feedback" : null,
    live.tick,
  );
  const title = {
    public: "Find a consultation",
    patient: "My appointments",
    doctor: "Consultant workspace",
    manager: "Channelling centre",
    admin: "System administration",
    login: "Welcome back",
    register: "Create a patient account",
    password: "Choose a new password",
  }[area];
  const auth = ["login", "register", "password"].includes(area);
  return (
    <>
      <header>
        <a className="brand" href="/">
          <i>+</i>MediChannel
        </a>
        <nav>
          <a href="/">Find a doctor</a>
          {me ? (
            <>
              <a href={"/" + landing(me.role)}>My workspace</a>
              <button
                className="sub"
                onClick={async () => {
                  await api("logout", {});
                  location.assign("/");
                }}
              >
                Sign out
              </button>
            </>
          ) : (
            <>
              <a href="/login">Sign in</a>
              <a className="button" href="/register">
                Register
              </a>
            </>
          )}
        </nav>
      </header>
      <main>
        <div className="hero">
          <span className="eyebrow">Lanka Care Hospital · Colombo</span>
          <h1>{title}</h1>
          <p>
            {area === "public"
              ? "Choose a consultant, find an available number, and book a hospital visit or an online consultation."
              : auth
                ? "Secure access to your MediChannel account."
                : (me?.name || "") + " · Sri Lanka time"}
          </p>
        </div>
        {!auth && (
          <div className="strip" role="status">
            ● {live.state} · Asia/Colombo
          </div>
        )}
        {auth ? (
          <div className="panel auth">
            {area === "register" ? (
              <Form
                fields={[...personal, password]}
                action="Create account"
                submit={async ({ password, ...profile }) => {
                  await api("register", { profile, password });
                  location.assign("/login");
                }}
              />
            ) : area === "login" ? (
              <Form
                fields={[
                  field("email", "Email", "email"),
                  field("password", "Password", "password"),
                ]}
                action="Sign in"
                submit={async (v) => {
                  const a = await api("login", v);
                  location.assign(
                    "/" + (a.temporary ? "password" : landing(a.role)),
                  );
                }}
              />
            ) : (
              <Form
                fields={[password]}
                action="Change password"
                submit={async (v) => {
                  await api("password", v);
                  location.assign("/login");
                }}
              />
            )}
          </div>
        ) : null}
        {visit ? (
          <div className="printable">
            <Visit
              key={visit}
              id={visit}
              me={me}
              live={live}
              close={() => setVisit(null)}
            />
          </div>
        ) : (
          <>
            {area === "public" && (
              <>
                <Search
                  live={live}
                  choose={(s) => {
                    if (!me) {
                      location.assign("/login");
                      return;
                    }
                    setBook(s);
                  }}
                  me={me}
                />
                {book && (
                  <div id="booking">
                    <Panel title={"Book with " + book.doctor_name}>
                      <p>
                        {fmt(book.start_at)} · {cash(book.fee)} · {book.kind}
                      </p>
                      <Form
                        fields={[
                          field("reason", "Reason for visit", "textarea", {
                            maxLength: 800,
                          }),
                        ]}
                        action="Confirm booking"
                        submit={async (v) => {
                          await api("appointments", { ...v, session: book.id });
                          location.assign("/patient");
                        }}
                      />
                      <button className="sub" onClick={() => setBook(null)}>
                        Back
                      </button>
                    </Panel>
                  </div>
                )}
                <Panel title="Hospital notices">
                  <State data={notices} error={ne} />
                  {notices?.map((n) => (
                    <p className="notice" key={n.id}>
                      {n.body}
                    </p>
                  ))}
                </Panel>
                {!!feedback?.length && (
                  <Panel title="Patient feedback">
                    {feedback.map((f, i) => (
                      <p key={i}>
                        <b>
                          {f.doctor} · {f.rating}/5
                        </b>{" "}
                        — {f.comment}
                      </p>
                    ))}
                  </Panel>
                )}
              </>
            )}
            {area === "patient" && me && (
              <Patient
                me={me}
                live={live}
                visit={setVisit}
                reload={() => bump((x) => x + 1)}
              />
            )}
            {area === "doctor" && me && <Doctor live={live} visit={setVisit} />}
            {area === "manager" && me && <Manager live={live} />}
            {area === "admin" && me && <Admin live={live} />}
          </>
        )}
      </main>
      <footer>
        MediChannel · Lanka Care Hospital · Fictional teaching clinic
      </footer>
    </>
  );
}
function Search({ live, choose, me }) {
  const [q, set] = useState({ name: "", spec: "", date: "", kind: "" }),
    [page, p] = useState(0);
  const [rows, error] = useData(
      "public/sessions?" + new URLSearchParams({ ...q, page }),
      live.tick,
    ),
    [specs] = useData("public/catalog/specialisations", live.tick);
  return (
    <>
      <Panel title="Search sessions">
        <div className="filters">
          {[
            ["name", "Doctor name"],
            ["spec", "Specialisation"],
            ["date", "Session date"],
            ["kind", "Visit type"],
          ].map(([k, label]) => (
            <label key={k}>
              {label}
              {["spec", "kind"].includes(k) ? (
                <select
                  value={q[k]}
                  onChange={(e) => {
                    set({ ...q, [k]: e.target.value });
                    p(0);
                  }}
                >
                  <option value="">All</option>
                  {(k === "spec"
                    ? (specs || []).map((s) => s.name)
                    : ["PHYSICAL", "ONLINE"]
                  ).map((x) => (
                    <option key={x}>{x}</option>
                  ))}
                </select>
              ) : (
                <input
                  type={k === "date" ? "date" : "search"}
                  value={q[k]}
                  onChange={(e) => {
                    set({ ...q, [k]: e.target.value });
                    p(0);
                  }}
                />
              )}
            </label>
          ))}
        </div>
      </Panel>
      <h2>Consultation sessions</h2>
      <State data={rows} error={error} />
      <div className="cards">
        {rows?.map((s) => (
          <article className="card" key={s.id}>
            <Badge>{s.kind}</Badge>
            <Badge>{s.status}</Badge>
            <h3>{s.doctor_name}</h3>
            <p>
              {s.specialty} · {s.room_name || "Private online room"}
              <br />
              {fmt(s.start_at)} · {cash(s.fee)}
            </p>
            <b>{s.numbers_left} numbers left</b>
            <div className="bar">
              <button
                disabled={
                  s.status !== "OPEN" ||
                  !s.numbers_left ||
                  (me && me.role !== "CUSTOMER") ||
                  new Date(s.start_at) - Date.now() <
                    (s.kind === "PHYSICAL" ? 60 : 30) * 60000
                }
                onClick={() => choose(s)}
              >
                {me ? "Book appointment" : "Sign in to book"}
              </button>
            </div>
          </article>
        ))}
      </div>
      <Pager page={page} set={p} more={rows?.length === 50} />
    </>
  );
}
