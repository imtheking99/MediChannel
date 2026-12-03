"use client";
import { useState } from "react";
import {
  api,
  useData,
  Panel,
  Form,
  State,
  Pager,
  Table,
  fmt,
  cash,
  password,
  field,
  personal,
} from "./ui";
import { Queue, Buttons } from "./Visits";
function Tabs({ items, tab, set }) {
  return (
    <div className="tabs">
      {items.map((x) => (
        <button
          key={x}
          className={x === tab ? "active" : "tab"}
          onClick={() => set(x)}
        >
          {x}
        </button>
      ))}
    </div>
  );
}
function Reports({ live }) {
  const [r, e] = useData("reports", live.tick);
  return (
    <>
      <State data={r} error={e} />
      {r && (
        <>
          <Panel title="Today’s sessions">
            <State data={r.today} empty="No sessions scheduled for today." />
            <Table
              rows={r.today}
              columns={[
                ["doctor_name", "Consultant"],
                ["start_at", "Start", fmt],
                ["status", "Status"],
                ["serving", "Serving"],
              ]}
            />
          </Panel>
          <Panel title="Daily activity">
            <Table
              rows={r.daily}
              columns={[
                ["day", "Day"],
                ["appointments", "Appointments"],
                ["physical", "Physical"],
                ["online", "Online"],
                ["no_show_pct", "No-show %"],
                ["revenue", "Revenue", cash],
              ]}
            />
          </Panel>
          <Panel title="Consultant activity">
            <Table
              rows={r.doctors}
              columns={[
                ["name", "Consultant"],
                ["bookings", "Bookings"],
                ["average_rating", "Average rating"],
              ]}
            />
          </Panel>
        </>
      )}
    </>
  );
}
const opt = (rows, key = "name") => (rows || []).map((r) => [r.id, r[key]]);
function Directory({ live }) {
  const [page, p] = useState(0),
    [r, e] = useData("manager/directory?page=" + page, live.tick),
    [profiles] = useData("public/catalog/doctors", live.tick);
  const [edit, set] = useState(null),
    [doctor, d] = useState(null);
  return (
    <>
      <State data={r} error={e} />
      {r && (
        <>
          {["rooms", "specialisations"].map((group) => (
            <Panel
              key={group}
              title={
                group === "rooms" ? "Consultation rooms" : "Specialisations"
              }
            >
              <Table
                rows={r[group]}
                columns={[
                  ["name", "Name"],
                  ["active", "Active"],
                  [
                    "id",
                    "Edit",
                    (id, row) => (
                      <button
                        className="sub"
                        onClick={() => set({ group, ...row })}
                      >
                        Edit
                      </button>
                    ),
                  ],
                ]}
              />
              <Form
                key={edit?.group === group ? edit.id : "new"}
                fields={[
                  field("text", "Name", "text", { maxLength: 100 }),
                  field("active", "Status", null, {
                    options: [
                      ["true", "Active"],
                      ["false", "Archived"],
                    ],
                    default: "true",
                  }),
                ]}
                initial={
                  edit?.group === group
                    ? { text: edit.name, active: String(edit.active) }
                    : {}
                }
                action={edit?.group === group ? "Update" : "Add"}
                submit={(v) =>
                  api(
                    "manager/directory/" +
                      group +
                      "?active=" +
                      v.active +
                      (edit?.group === group ? "&id=" + edit.id : ""),
                    { text: v.text },
                  )
                }
                onDone={() => {
                  set(null);
                  live.update();
                }}
              />
              {edit?.group === group && (
                <button className="sub" onClick={() => set(null)}>
                  Clear selection
                </button>
              )}
            </Panel>
          ))}
          <Panel title="Consultant profiles">
            <Table
              rows={profiles}
              columns={[
                ["name", "Consultant"],
                ["slmc", "SLMC"],
                ["specialty", "Speciality"],
                [
                  "id",
                  "Edit",
                  (_, row) => (
                    <button onClick={() => d({ ...row, doctor: row.id })}>
                      Edit
                    </button>
                  ),
                ],
              ]}
            />
            <Form
              key={doctor?.id || 0}
              initial={doctor || {}}
              fields={[
                field("doctor", "Doctor account", null, {
                  options: opt(r.staff),
                }),
                field("name", "Public name"),
                field("slmc", "SLMC registration"),
                field("spec", "Specialisation", null, {
                  options: opt(r.specialisations.filter((x) => x.active)),
                }),
                field("qualifications", "Qualifications"),
                field("fee", "Standard fee (LKR)", "number", {
                  min: 0,
                  step: ".01",
                }),
                field("bio", "Biography", "textarea", {
                  optional: true,
                  maxLength: 600,
                }),
              ]}
              submit={(v) => api("manager/doctor", v)}
              onDone={() => {
                d(null);
                live.update();
              }}
            />
          </Panel>
          <Pager
            page={page}
            set={p}
            more={Object.values(r).some((x) => x.length === 50)}
          />
        </>
      )}
    </>
  );
}
function Sessions({ live }) {
  const [page, p] = useState(0),
    [rows, e] = useData("public/sessions?page=" + page, live.tick),
    [r] = useData("manager/directory", live.tick),
    [docs] = useData("public/catalog/doctors", live.tick),
    [edit, set] = useState(null),
    [queue, q] = useState(0);
  const local = (v) =>
    new Date(new Date(v).getTime() + 19800000).toISOString().slice(0, 16);
  return (
    <>
      <Panel title="Session schedule">
        <State data={rows} error={e} />
        <Table
          rows={rows}
          columns={[
            ["id", "ID"],
            ["doctor_name", "Consultant"],
            ["start_at", "Start", fmt],
            ["status", "Status"],
            [
              "id2",
              "Actions",
              (_, s) => (
                <div className="bar">
                  <button onClick={() => q(s.id)}>Manage</button>
                  <button
                    className="sub"
                    onClick={() =>
                      set({
                        ...s,
                        room: s.room || "",
                        start: local(s.start_at),
                        end: local(s.end_at),
                      })
                    }
                  >
                    Edit
                  </button>
                </div>
              ),
            ],
          ]}
        />
        <Pager page={page} set={p} more={rows?.length === 50} />
      </Panel>
      {queue > 0 && (
        <Panel title={"Manage session " + queue}>
          <Form
            fields={[
              field("delay", "Total delay in minutes", "number", {
                min: 0,
                max: 1440,
              }),
            ]}
            submit={(v) =>
              api("sessions/" + queue + "/delay?delay=" + v.delay, {})
            }
            onDone={live.update}
          />
          <Buttons
            live={live}
            items={[
              [
                "Cancel session",
                "sessions/" + queue + "/cancel",
                "Cancel this session and notify all affected patients?",
              ],
            ]}
          />
          <Queue sid={queue} live={live} manager />
        </Panel>
      )}
      <Panel title={edit ? "Edit session " + edit.id : "Create a session"}>
        <Form
          key={edit?.id || 0}
          initial={edit || {}}
          fields={[
            field("doctor", "Consultant", null, { options: opt(docs) }),
            field("kind", "Visit type", null, {
              options: ["PHYSICAL", "ONLINE"],
            }),
            field("room", "Room (physical only)", null, {
              optional: true,
              options: opt(r?.rooms.filter((x) => x.active)),
            }),
            field("start", "Start (Colombo)", "datetime-local"),
            field("end", "End (Colombo)", "datetime-local"),
            field("capacity", "Maximum patients", "number", {
              min: 1,
              max: 60,
            }),
            field("minutes", "Minutes per patient", "number", {
              min: 5,
              max: 30,
            }),
            field("fee", "Session fee (LKR)", "number", {
              min: 0,
              step: ".01",
            }),
            field("status", "Booking status", null, {
              options: ["OPEN", "SCHEDULED"],
              default: "OPEN",
            }),
          ]}
          submit={(v) =>
            api("manager/session" + (edit ? "?id=" + edit.id : ""), {
              ...v,
              room: v.room || null,
            })
          }
          onDone={() => {
            set(null);
            live.update();
          }}
        />
        {edit && (
          <button className="sub" onClick={() => set(null)}>
            New session
          </button>
        )}
      </Panel>
    </>
  );
}
function Reception({ live }) {
  const [q, set] = useState(""),
    [patient, p] = useState(null),
    [sessions] = useData("public/sessions?kind=PHYSICAL", live.tick);
  return (
    <>
      <Panel title="Today’s appointments">
        <label>
          Booking reference, NIC or email
          <input
            type="search"
            value={q}
            onChange={(e) => set(e.target.value)}
          />
        </label>
        <Queue manager live={live} sid={0} q={q} />
      </Panel>
      <Panel title="Walk-in booking">
        <Form
          fields={[field("q", "Patient email or NIC")]}
          action="Find patient"
          submit={async (v) => {
            const r = await api("manager/patient?q=" + encodeURIComponent(v.q));
            p(r[0]?.id);
            return r.length ? "Patient found." : "No matching patient.";
          }}
        />
        {patient && (
          <Form
            fields={[
              field("session", "Physical session", null, {
                options: (sessions || [])
                  .filter((s) => s.status === "OPEN")
                  .map((s) => [s.id, s.doctor_name + " · " + fmt(s.start_at)]),
              }),
            ]}
            action="Book walk-in"
            submit={(v) => api("appointments", { session: v.session, patient })}
            onDone={live.update}
          />
        )}
      </Panel>
      <Panel title="Register a new walk-in patient">
        <Form
          fields={[...personal, password]}
          action="Register patient"
          submit={async ({ password, ...profile }) => {
            const r = await api("register", { profile, password });
            p(r.id);
            return "Patient created. Select their session above.";
          }}
        />
      </Panel>
    </>
  );
}
function Notices({ live }) {
  const [page, p] = useState(0),
    [r, e] = useData("manager/feedback?page=" + page, live.tick);
  return (
    <>
      <Panel title="Publish hospital notice">
        <Form
          fields={[field("text", "Notice", "textarea")]}
          submit={(v) => api("manager/notices", v)}
          action="Publish"
          reset
          onDone={live.update}
        />
      </Panel>
      <Panel title="Moderate feedback">
        <State data={r} error={e} />
        {r?.map((f) => (
          <div key={f.id}>
            <b>
              {f.rating}/5 · {f.status}
            </b>
            <p>{f.comment}</p>
            <Buttons
              live={live}
              items={["APPROVED", "HIDDEN", "DELETED"].map((x) => [
                x,
                "manager/feedback/" + f.id + "/" + x,
                x === "DELETED" ? "Delete this feedback?" : null,
              ])}
            />
          </div>
        ))}
        <Pager page={page} set={p} more={r?.length === 50} />
      </Panel>
    </>
  );
}
export function Manager({ live }) {
  const [tab, set] = useState("Dashboard");
  const View = {
    Dashboard: Reports,
    Directory,
    Sessions,
    Reception,
    Communications: Notices,
  }[tab];
  return (
    <>
      <Tabs
        items={[
          "Dashboard",
          "Directory",
          "Sessions",
          "Reception",
          "Communications",
        ]}
        tab={tab}
        set={set}
      />
      <View live={live} />
    </>
  );
}
export function Admin({ live }) {
  const [tab, set] = useState("Dashboard"),
    [page, p] = useState(0),
    [q, search] = useState(""),
    [reset, r] = useState(null);
  const [rows, e] = useData(
    tab === "Accounts"
      ? "admin/users?" + new URLSearchParams({ page, q })
      : tab === "Audit"
        ? "admin/audit?page=" + page
        : null,
    live.tick,
  );
  return (
    <>
      <Tabs
        items={["Dashboard", "Accounts", "Create staff", "Audit"]}
        tab={tab}
        set={(x) => {
          set(x);
          p(0);
        }}
      />
      {tab === "Dashboard" ? (
        <Reports live={live} />
      ) : tab === "Create staff" ? (
        <Panel title="Create staff account">
          <Form
            fields={[
              field("name", "Full name"),
              field("email", "Staff email", "email"),
              field("role", "Role", null, { options: ["DOCTOR", "MANAGER"] }),
              { ...password, label: "Temporary password" },
            ]}
            action="Create account"
            reset
            submit={(v) => api("admin/staff", v)}
            onDone={live.update}
          />
        </Panel>
      ) : (
        <Panel title={tab === "Audit" ? "System audit log" : "User accounts"}>
          {tab === "Accounts" && (
            <label>
              Search by exact email or NIC
              <input
                value={q}
                onChange={(e) => {
                  search(e.target.value);
                  p(0);
                }}
              />
            </label>
          )}
          <State data={rows} error={e} />
          <Table
            rows={rows}
            columns={
              tab === "Audit"
                ? [
                    ["created", "Time", fmt],
                    ["actor", "User ID"],
                    ["action", "Event"],
                    ["ip", "IP address"],
                  ]
                : [
                    ["name", "Name"],
                    ["email", "Email"],
                    ["role", "Role"],
                    ["active", "Active"],
                    [
                      "id",
                      "Actions",
                      (id, row) => (
                        <>
                          <Buttons
                            live={live}
                            items={[
                              [
                                row.active ? "Deactivate" : "Activate",
                                "admin/users/" +
                                  id +
                                  "/active?value=" +
                                  !row.active,
                                "Change account access?",
                              ],
                            ]}
                          />
                          {["DOCTOR", "MANAGER"].includes(row.role) && (
                            <button onClick={() => r(id)}>
                              Reset password
                            </button>
                          )}
                        </>
                      ),
                    ],
                  ]
            }
          />
          <Pager page={page} set={p} more={rows?.length === 50} />
          {reset && tab === "Accounts" && (
            <Form
              fields={[password]}
              action={"Reset password for user " + reset}
              submit={(v) => api("admin/users/" + reset + "/reset", v)}
              onDone={() => {
                r(null);
                live.update();
              }}
            />
          )}
        </Panel>
      )}
    </>
  );
}
