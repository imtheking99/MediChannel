"use client";
import { useState, useEffect, useRef, useCallback } from "react";
import { api } from "./ui";
export function useLive(user) {
  const [state, set] = useState("Connecting"),
    [event, receive] = useState({}),
    [tick, refresh] = useState(0);
  const socket = useRef(null);
  const update = useCallback(() => refresh((n) => n + 1), []);
  useEffect(() => {
    let closed = false,
      timer,
      delay = 700;
    function connect() {
      const url = process.env.NEXT_PUBLIC_WS_URL;
      if (!url) {
        set("Live URL missing");
        return;
      }
      const ws = new WebSocket(url);
      socket.current = ws;
      ws.onopen = async () => {
        delay = 700;
        try {
          if (user) {
            const { ticket } = await api("ticket", {});
            if (ws.readyState === 1)
              ws.send(JSON.stringify({ op: "auth", ticket }));
          } else {
            set("Live");
            update();
          }
        } catch {
          set("Sign in again");
        }
      };
      ws.onmessage = (e) => {
        const m = JSON.parse(e.data);
        if (m.kind === "ready") {
          set("Live");
          update();
          return;
        }
        if (m.kind === "expired") {
          set("Sign in again");
          return;
        }
        receive({ ...m, at: Date.now() });
        if (!["typing", "error"].includes(m.kind)) update();
      };
      ws.onclose = () => {
        if (!closed) {
          set("Reconnecting");
          timer = setTimeout(connect, delay);
          delay = Math.min(10000, delay * 2);
        }
      };
      ws.onerror = () => ws.close();
    }
    connect();
    return () => {
      closed = true;
      clearTimeout(timer);
      socket.current?.close();
    };
  }, [user, update]);
  function send(payload) {
    if (socket.current?.readyState !== 1 || state !== "Live")
      throw Error("Wait for a live connection");
    socket.current.send(JSON.stringify(payload));
  }
  return { state, event, tick, update, send };
}
