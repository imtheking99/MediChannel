"use client";
import { useEffect, useState } from "react";
export const landing = (r) => (r === "CUSTOMER" ? "patient" : r?.toLowerCase());
export async function api(path, data) {
  const res = await fetch("/api/" + path, {
    method: data === undefined ? "GET" : "POST",
    headers: { "Content-Type": "application/json" },
    body: data === undefined ? undefined : JSON.stringify(data),
    cache: "no-store",
  });
  const body = await res.text();
  let value;
  try {
    value = body ? JSON.parse(body) : null;
  } catch {
    throw Error("Unexpected response from the server");
  }
  if (!res.ok) {
    const e = Error(value?.error || "Request failed");
    e.fields = value?.fields || {};
    throw e;
  }
  return value;
}
export function useData(path, tick = 0) {
  const [data, set] = useState(null),
    [error, err] = useState("");
  useEffect(() => {
    let active = true;
    if (!path) {
      set(null);
      return;
    }
    api(path)
      .then((x) => {
        if (active) {
          set(x);
          err("");
        }
      })
      .catch((e) => {
        if (active) {
          err(e.message);
          set(null);
        }
      });
    return () => {
      active = false;
    };
  }, [path, tick]);
  return [data, error];
}
export const fmt = (v) =>
  v
    ? new Intl.DateTimeFormat("en-GB", {
        timeZone: "Asia/Colombo",
        dateStyle: "medium",
        timeStyle: "short",
      }).format(new Date(v))
    : "—";
export const cash = (n) =>
  new Intl.NumberFormat("en-LK", {
    style: "currency",
    currency: "LKR",
    maximumFractionDigits: 2,
  }).format(n);
export function State({ data, error, empty = "No records found." }) {
  return error ? (
    <p role="alert" className="error">
      {error}
    </p>
  ) : data == null ? (
    <p role="status">Loading…</p>
  ) : Array.isArray(data) && !data.length ? (
    <p className="empty">{empty}</p>
  ) : null;
}
export function Badge({ children }) {
  return (
    <span className={"badge " + String(children).toLowerCase()}>
      {String(children).replaceAll("_", " ")}
    </span>
  );
}
export function Panel({ title, children }) {
  return (
    <section className="panel">
      <h2>{title}</h2>
      {children}
    </section>
  );
}
export function Pager({ page, set, more = true }) {
  return (
    <div className="bar">
      <button className="sub" disabled={!page} onClick={() => set(page - 1)}>
        Previous
      </button>
      <small>Page {page + 1}</small>
      <button className="sub" disabled={!more} onClick={() => set(page + 1)}>
        Next
      </button>
    </div>
  );
}
export function Form({
  fields,
  initial = {},
  submit,
  action = "Save",
  onDone,
  reset = false,
}) {
  const [v, set] = useState(initial),
    [errors, err] = useState({}),
    [busy, b] = useState(false),
    [result, out] = useState("");
  async function send(e) {
    e.preventDefault();
    const problems = {};
    for (const f of fields) {
      const input = e.currentTarget.elements.namedItem(f.k);
      if (input && !input.validity.valid)
        problems[f.k] = input.validationMessage;
    }
    err(problems);
    out("");
    if (Object.keys(problems).length) return;
    b(true);
    try {
      let payload = {};
      for (const f of fields) {
        const val = v[f.k] ?? f.default ?? "";
        payload[f.k] =
          f.type === "number" ? (val === "" ? null : Number(val)) : val;
      }
      const msg = await submit(payload);
      out(typeof msg === "string" ? msg : "Saved.");
      if (reset) set(initial);
      onDone?.();
    } catch (ex) {
      const per = {};
      Object.entries(ex.fields || {}).forEach(
        ([k, val]) => (per[k.split(".").pop()] = val),
      );
      err(per);
      out(ex.message);
    } finally {
      b(false);
    }
  }
  return (
    <form noValidate onSubmit={send}>
      <div className="fields">
        {fields.map((f) => {
          const props = {
            name: f.k,
            id: undefined,
            value: v[f.k] ?? f.default ?? "",
            required: !f.optional,
            min: f.min,
            max: f.max,
            minLength: f.minLength,
            maxLength: f.maxLength ?? (f.type === "password" ? 64 : 1000),
            pattern: f.pattern,
            step: f.step,
            onChange: (e) => set({ ...v, [f.k]: e.target.value }),
            "aria-invalid": !!errors[f.k],
          };
          return (
            <label key={f.k}>
              {f.label}
              {f.options ? (
                <select {...props}>
                  <option value="">Choose…</option>
                  {f.options.map((o) => {
                    const [val, label] = Array.isArray(o) ? o : [o, o];
                    return (
                      <option key={val} value={val}>
                        {label}
                      </option>
                    );
                  })}
                </select>
              ) : f.type === "textarea" ? (
                <textarea {...props} />
              ) : (
                <input {...props} type={f.type || "text"} />
              )}
              {f.hint && <small>{f.hint}</small>}
              {errors[f.k] && <small className="error">{errors[f.k]}</small>}
            </label>
          );
        })}
      </div>
      <div className="bar">
        <button disabled={busy}>{busy ? "Saving…" : action}</button>
        <span role="status">{result}</span>
      </div>
    </form>
  );
}
export const field = (k, label, type, extra = {}) => ({
  k,
  label,
  type,
  ...extra,
});
export const password = field("password", "Password", "password", {
  minLength: 8,
  pattern: "(?=.*[A-Za-z])(?=.*[0-9])(?=.*[^A-Za-z0-9\\s]).{8,64}",
  hint: "Use a letter, number and symbol. At least 8 characters.",
});
export const personal = [
  field("name", "Full name", "text", { maxLength: 100 }),
  field("email", "Email", "email", { maxLength: 180 }),
  field("nic", "Sri Lankan NIC", "text", {
    pattern: "([0-9]{9}[VvXx]|[0-9]{12})",
  }),
  field("dob", "Date of birth", "date", {
    max: new Date(Date.now() - 86400000).toISOString().slice(0, 10),
  }),
  field("gender", "Gender", "text", { maxLength: 32 }),
  field("phone", "Mobile number", "tel", { pattern: "07[0-9]{8}" }),
  field("address", "Address", "text", { maxLength: 350 }),
];
export function Table({ rows, columns }) {
  return (
    <div className="scroll">
      <table>
        <thead>
          <tr>
            {columns.map(([k, label]) => (
              <th key={k}>{label}</th>
            ))}
          </tr>
        </thead>
        <tbody>
          {rows?.map((r, i) => (
            <tr key={r.id ?? i}>
              {columns.map(([k, , render]) => (
                <td key={k}>
                  {render ? render(r[k], r) : String(r[k] ?? "—")}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
