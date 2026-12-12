import { NextResponse } from "next/server";

const SESSION_COOKIE = "mc_session";
const ROLES = new Set(["ADMIN", "MANAGER", "CUSTOMER", "DOCTOR"]);
const PUBLIC_ENDPOINTS = [
  /^login$/,
  /^register$/,
  /^public\/catalog\/(doctors|specialisations)$/,
  /^public\/(sessions|notices|feedback)$/,
];

function isSupportedEndpoint(path, method) {
  if (method === "GET") {
    return [
      /^me$/,
      ...PUBLIC_ENDPOINTS.slice(1),
      /^doctor\/sessions$/,
      /^appointments$/,
      /^appointments\/\d+\/(record|chat)$/,
      /^notifications$/,
      /^reception$/,
      /^reports$/,
      /^manager\/(directory|patient|feedback)$/,
      /^admin\/(users|audit)$/,
    ].some((pattern) => pattern.test(path));
  }

  if (method !== "POST") return false;
  return [
    /^login$/,
    /^register$/,
    /^profile$/,
    /^password$/,
    /^ticket$/,
    /^appointments$/,
    /^appointments\/\d+\/action\/[a-z-]+$/,
    /^appointments\/\d+\/(notes|feedback)$/,
    /^sessions\/\d+\/(start|next|end|delay|cancel)$/,
    /^manager\/session$/,
    /^manager\/directory\/(rooms|specialisations)$/,
    /^manager\/(doctor|notices)$/,
    /^manager\/feedback\/\d+\/(APPROVED|HIDDEN|DELETED)$/,
    /^admin\/staff$/,
    /^admin\/users\/\d+\/(active|reset)$/,
  ].some((pattern) => pattern.test(path));
}

function jsonError(status, error) {
  return NextResponse.json({ error }, { status });
}

function cookieOptions() {
  return {
    httpOnly: true,
    secure: process.env.NODE_ENV === "production",
    sameSite: "lax",
    path: "/",
  };
}

function expectedOrigin(request) {
  const configuredOrigin = process.env.FRONTEND_URL;
  if (configuredOrigin) {
    try {
      const url = new URL(configuredOrigin);
      return ["http:", "https:"].includes(url.protocol) ? url.origin : null;
    } catch {
      return null;
    }
  }

  const host = request.headers.get("host");
  if (!host) return null;
  try {
    const url = new URL(`${request.nextUrl.protocol}//${host}`);
    return ["http:", "https:"].includes(url.protocol) ? url.origin : null;
  } catch {
    return null;
  }
}

function hasValidOrigin(request) {
  const origin = request.headers.get("origin");
  if (!origin || origin !== expectedOrigin(request)) return false;
  return request.headers.get("sec-fetch-site") !== "cross-site";
}

async function handle(request, context) {
  const { path: segments } = await context.params;
  const path = segments.join("/");
  const method = request.method;

  if (method === "POST" && !hasValidOrigin(request)) {
    return jsonError(403, "Cross-origin request rejected");
  }

  if (path === "logout" && method === "POST") {
    const response = new NextResponse(null, { status: 204 });
    response.cookies.set(SESSION_COOKIE, "", {
      ...cookieOptions(),
      maxAge: 0,
    });
    return response;
  }

  if (!isSupportedEndpoint(path, method)) {
    return jsonError(404, "API endpoint not found");
  }

  const baseUrl = process.env.API_BASE_URL;
  if (!baseUrl) return jsonError(500, "API_BASE_URL is not configured");

  let upstreamUrl;
  try {
    const base = new URL(baseUrl);
    if (!["http:", "https:"].includes(base.protocol)) {
      return jsonError(500, "API_BASE_URL must use HTTP or HTTPS");
    }
    upstreamUrl = new URL(
      `/api/${path}${request.nextUrl.search}`,
      base.origin,
    );
  } catch {
    return jsonError(500, "API_BASE_URL is invalid");
  }

  const headers = new Headers({ Accept: "application/json" });
  const contentType = request.headers.get("content-type");
  if (contentType) headers.set("Content-Type", contentType);

  const isPublic = PUBLIC_ENDPOINTS.some((pattern) => pattern.test(path));
  const session = request.cookies.get(SESSION_COOKIE)?.value;
  if (!isPublic && path !== "login" && path !== "register" && session) {
    headers.set("Authorization", `Bearer ${session}`);
  }

  let upstream;
  try {
    upstream = await fetch(upstreamUrl, {
      method,
      headers,
      body: method === "POST" ? await request.arrayBuffer() : undefined,
      cache: "no-store",
      redirect: "manual",
    });
  } catch {
    return jsonError(502, "Backend service is unavailable");
  }

  if (path === "login" && upstream.ok) {
    let result;
    try {
      result = await upstream.json();
    } catch {
      return jsonError(502, "Unexpected response from the backend");
    }

    const token = result?.token;
    const actor = result?.actor;
    const temporary = actor?.role === "CUSTOMER" ? false : actor?.temporary;
    if (
      typeof token !== "string" ||
      !token ||
      !ROLES.has(actor?.role) ||
      typeof temporary !== "boolean"
    ) {
      return jsonError(502, "Unexpected response from the backend");
    }

    const response = NextResponse.json({
      role: actor.role,
      temporary,
    });
    response.cookies.set(SESSION_COOKIE, token, {
      ...cookieOptions(),
      maxAge: temporary ? 3600 : 28800,
    });
    return response;
  }

  const responseBody = await upstream.arrayBuffer();
  const responseHeaders = new Headers({
    "Cache-Control": "no-store",
  });
  const responseContentType = upstream.headers.get("content-type");
  if (responseContentType) {
    responseHeaders.set("Content-Type", responseContentType);
  }
  return new NextResponse(responseBody.byteLength ? responseBody : null, {
    status: upstream.status,
    headers: responseHeaders,
  });
}

export const GET = handle;
export const POST = handle;
