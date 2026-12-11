import { cookies } from "next/headers";
export const runtime = "nodejs";
export const dynamic = "force-dynamic";
async function proxy(req, { params }) {
  const { path } = await params;
  if (!path.every((p) => /^[a-zA-Z0-9_-]+$/.test(p)))
    return Response.json({ error: "Invalid path" }, { status: 400 });
  const write = req.method === "POST";
  if (write && req.headers.get("origin") !== process.env.FRONTEND_URL)
    return Response.json({ error: "Origin denied" }, { status: 403 });
  const jar = await cookies(),
    route = path.join("/"),
    headers = { "Cache-Control": "no-store" };
  if (route === "logout" && write) {
    jar.delete("mc_session");
    return Response.json({ ok: true }, { headers });
  }
  const target = new URL("/api/" + route, process.env.API_BASE_URL);
  target.search = new URL(req.url).search;
  try {
    const token = jar.get("mc_session")?.value;
    const res = await fetch(target, {
      method: req.method,
      headers: {
        "Content-Type": "application/json",
        ...(token && !["register", "login"].includes(route)
          ? { Authorization: "Bearer " + token }
          : {}),
      },
      body: write ? await req.text() : undefined,
      cache: "no-store",
    });
    if (route === "login" && res.ok) {
      const data = await res.json();
      jar.set("mc_session", data.token, {
        httpOnly: true,
        secure: process.env.FRONTEND_URL.startsWith("https://"),
        sameSite: "strict",
        path: "/",
        maxAge: 3600,
      });
      return Response.json(
        { role: data.role, temporary: data.temporary },
        { headers },
      );
    }
    if (route === "password" && res.ok) jar.delete("mc_session");
    return new Response(res.status === 204 ? null : await res.text(), {
      status: res.status,
      headers: { ...headers, "Content-Type": "application/json" },
    });
  } catch {
    return Response.json(
      { error: "The API is unavailable. Please try again." },
      { status: 503, headers },
    );
  }
}
export { proxy as GET, proxy as POST };
