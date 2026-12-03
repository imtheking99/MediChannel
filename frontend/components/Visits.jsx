"use client";
import { useState, useEffect } from "react";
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
  personal,
  field,
  Table,
} from "./ui";
export function Buttons({ items, live }) {
  const [msg, set] = useState(""),
    [busy, b] = useState(false);
  return (
    <div className="bar">
      {items.filter(Boolean).map(([label, path, confirm]) => (
        <button
          className="sub"
          key={label}
          disabled={busy}
          onClick={async () => {
            if (confirm && !window.confirm(confirm)) return;
            b(true);
            try {
              await api(path, {});
              set("Updated.");
              live.update();
            } catch (e) {
              set(e.message);
            } finally {
              b(false);
            }
          }}
        >
          {label}
        </button>
      ))}
      <small role="status">{msg}</small>
    </div>
  );
}
export function Patient({ me, live, visit, reload }) {
  const [tab, t] = useState("Appointments"),
    [page, p] = useState(0),
    [period, periodSet] = useState("All");
  const [rows, err] = useData(
      "appointments?page=" + page + "&period=" + period,
      live.tick,
    ),
    [alerts, ae] = useData("notifications?page=" + page, live.tick);
  return (
    <>
      <div className="tabs">
        {["Appointments", "Notifications", "Profile"].map((x) => (
          <button
            className={x === tab ? "active" : "tab"}
            key={x}
            onClick={() => {
              t(x);
              p(0);
            }}
          >
            {x}
          </button>
        ))}
      </div>
      {tab === "Profile" ? (
        <Panel title="Patient profile">
          <Form
            initial={me}
            fields={personal}
            submit={(v) => api("profile", v)}
            onDone={reload}
          />
        </Panel>
      ) : tab === "Notifications" ? (
        <Panel title="Notifications">
          <State data={alerts} error={ae} />
          {alerts?.map((n) => (
            <p className="notice" key={n.id}>
              <b>{n.message}</b>
              <br />
              <small>
                {fmt(n.created)} · Appointment {n.appointment}
              </small>
            </p>
          ))}
          <Pager page={page} set={p} more={alerts?.length === 50} />
        </Panel>
      ) : (
        <>
          <div className="bar">
            <a className="button" href="/">
              Find another appointment
            </a>
            <select
              style={{ width: "auto" }}
              value={period}
              onChange={(e) => {
                periodSet(e.target.value);
                p(0);
              }}
            >
              {["All", "Upcoming", "Past"].map((x) => (
                <option key={x}>{x}</option>
              ))}
            </select>
          </div>
          <State data={rows} error={err} />
          <div className="cards">
            {rows?.map((r) => (
              <article className="card" key={r.id}>
                <Badge>{r.status}</Badge>
                <Badge>{r.payment}</Badge>
                <h3>
                  Number {r.number} · {r.doctor_name}
                </h3>
                <p>
                  {r.kind} · {r.room_name || "Online room"}
                  <br />
                  Estimated {fmt(r.estimate)}
                  <br />
                  {cash(r.amount)}
                </p>
                <small>Reference {r.ref}</small>
                {r.session_status === "IN_PROGRESS" && (
                  <p>
                    <b>
                      Serving {r.serving || "—"} · {r.ahead} ahead of you
                    </b>
                  </p>
                )}
                <div className="bar">
                  <button onClick={() => visit(r.id)}>
                    Consultation record
                  </button>
                </div>
                {r.status === "BOOKED" && (
                  <Buttons
                    live={live}
                    items={[
                      [
                        "Cancel booking",
                        "appointments/" + r.id + "/action/cancel",
                        "Cancel this appointment?",
                      ],
                    ]}
                  />
                )}
              </article>
            ))}
          </div>
          <Pager page={page} set={p} more={rows?.length === 50} />
        </>
      )}
    </>
  );
}
export function Doctor({ live, visit }) {
  const [sid, set] = useState(null),
    [page, p] = useState(0);
  const [rows, e] = useData("doctor/sessions?page=" + page, live.tick);
  return (
    <>
      <Panel title="My sessions">
        <State data={rows} error={e} />
        <Table
          rows={rows}
          columns={[
            ["start_at", "Start", fmt],
            ["kind", "Type"],
            ["status", "Status"],
            ["serving", "Serving"],
            [
              "id",
              "Queue",
              (id) => <button onClick={() => set(id)}>Open queue</button>,
            ],
          ]}
        />
        <Pager page={page} set={p} more={rows?.length === 50} />
      </Panel>
      {sid && (
        <Panel title={"Session " + sid}>
          <Buttons
            live={live}
            items={["start", "next", "end"].map((x, i) => [
              ["Start session", "Call next patient", "End session"][i],
              "sessions/" + sid + "/" + x,
              x === "end" ? "End this session?" : null,
            ])}
          />
          <Queue key={sid} sid={sid} live={live} visit={visit} />
        </Panel>
      )}
    </>
  );
}
export function Queue({ sid, live, visit, manager = false, q = "" }) {
  const [page, p] = useState(0);
  const [rows, e] = useData(
    "reception?" + new URLSearchParams({ session: sid, page, q }),
    live.tick,
  );
  return (
    <>
      <State data={rows} error={e} />
      {rows?.map((r) => (
        <article className="card" key={r.id}>
          <b>
            #{r.number} · {r.patient_name}
          </b>{" "}
          <Badge>{r.status}</Badge>
          <p>
            {r.kind} · {r.payment} · {fmt(r.estimate)}
          </p>
          {manager ? (
            <Buttons
              live={live}
              items={[
                r.kind === "PHYSICAL" &&
                  r.status === "BOOKED" && [
                    "Mark arrived",
                    "appointments/" + r.id + "/action/arrive",
                  ],
                ...["CASH", "CARD", "PENDING"].map((m) => [
                  "Payment: " + m,
                  "appointments/" + r.id + "/action/payment?method=" + m,
                ]),
              ]}
            />
          ) : (
            <>
              <button onClick={() => visit(r.id)}>Open record</button>
              <Buttons
                live={live}
                items={[
                  r.status === "IN_CONSULTATION" && [
                    "Mark completed",
                    "appointments/" + r.id + "/action/complete",
                    "Complete this consultation?",
                  ],
                  ["BOOKED", "ARRIVED", "IN_CONSULTATION"].includes(
                    r.status,
                  ) && [
                    "No-show",
                    "appointments/" + r.id + "/action/no-show",
                    "Mark this patient as a no-show?",
                  ],
                ]}
              />
            </>
          )}
        </article>
      ))}
      <Pager page={page} set={p} more={rows?.length === 50} />
    </>
  );
}
export function Visit({ id, me, live, close }) {
  const path = "appointments/" + id;
  const [r, e] = useData(path + "/record", live.tick);
  const room =
    r?.kind === "ONLINE" &&
    ["IN_CONSULTATION", "COMPLETED"].includes(r?.status);
  const [page, p] = useState(0),
    [msgs, ce] = useData(room ? path + "/chat?page=" + page : null, live.tick),
    [draft, set] = useState(""),
    [typing, t] = useState(false),
    [error, err] = useState("");
  useEffect(() => {
    if (live.event.appointment === id && live.event.kind === "typing") {
      t(true);
      const timer = setTimeout(() => t(false), 1800);
      return () => {
        clearTimeout(timer);
        t(false);
      };
    }
    if (live.event.kind === "error") err(live.event.message);
  }, [live.event, id]);
  return (
    <>
      <div className="bar noPrint">
        <button className="sub" onClick={close}>
          Back to workspace
        </button>
        <button onClick={() => print()}>Print summary</button>
      </div>
      <State data={r} error={e} />
      {r && (
        <Panel title="Consultation summary">
          <p>
            {r.reference} · <Badge>{r.status}</Badge>
          </p>
          {["reason", "diagnosis", "advice", "prescription"].map((k) => (
            <p key={k}>
              <b>{k.charAt(0).toUpperCase() + k.slice(1)}</b>
              <br />
              {r[k] || "No entry"}
            </p>
          ))}
        </Panel>
      )}
      <div className="noPrint">
        {me.role === "DOCTOR" && r?.status === "IN_CONSULTATION" && (
          <Panel title="Clinical notes">
            <Form
              fields={["diagnosis", "advice", "prescription"].map((k) =>
                field(k, k.charAt(0).toUpperCase() + k.slice(1), "textarea", {
                  optional: k !== "diagnosis",
                  maxLength: 2000,
                }),
              )}
              initial={r}
              submit={(v) => api(path + "/notes", v)}
              onDone={live.update}
            />
          </Panel>
        )}
        {room && (
          <Panel title="Private consultation chat">
            <small>
              {live.state} ·{" "}
              {r.status === "COMPLETED" ? "Read only" : "Room open"}
            </small>
            <State data={msgs} error={ce} empty="Start the conversation." />
            <ul className="chat">
              {msgs
                ?.slice()
                .reverse()
                .map((m) => (
                  <li key={m.id}>
                    <b>{m.sender === me.id ? "You" : "Consultation partner"}</b>{" "}
                    · {fmt(m.created)}
                    <br />
                    {m.body}
                  </li>
                ))}
            </ul>
            <Pager page={page} set={p} more={msgs?.length === 50} />
            {typing && <small>Your consultation partner is typing…</small>}
            {r.status === "IN_CONSULTATION" && (
              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  try {
                    live.send({ op: "chat", appointment: id, text: draft });
                    set("");
                    err("");
                  } catch (x) {
                    err(x.message);
                  }
                }}
              >
                <label>
                  Message
                  <input
                    value={draft}
                    maxLength={1000}
                    required
                    onChange={(e) => {
                      set(e.target.value);
                      try {
                        live.send({ op: "typing", appointment: id });
                      } catch {}
                    }}
                  />
                </label>
                <button disabled={!draft.trim() || live.state !== "Live"}>
                  Send
                </button>
                <p role="alert">{error}</p>
              </form>
            )}
          </Panel>
        )}
        {me.role === "CUSTOMER" && r?.status === "COMPLETED" && (
          <Panel title="Rate this visit">
            <Form
              fields={[
                field("rating", "Rating (1–5)", "number", { min: 1, max: 5 }),
                field("comment", "Comment", "textarea", {
                  optional: true,
                  maxLength: 500,
                }),
              ]}
              submit={(v) => api(path + "/feedback", v)}
              action="Submit feedback"
            />
          </Panel>
        )}
      </div>
    </>
  );
}
