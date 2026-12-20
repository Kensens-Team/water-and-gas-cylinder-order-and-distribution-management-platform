import "server-only";
import { NextRequest, NextResponse } from "next/server";
import { z } from "zod";
import type { User, Detail, Page, Courier } from "../../model";

const uuid = z.guid();
const branch = {
  storeId: uuid,
  role: z.enum(["manager", "operator", "courier"]),
};
const single = { ...branch, id: uuid };
const command = z.discriminatedUnion("op", [
  z.strictObject({
    op: z.literal("activate"),
    token: z.string().length(43),
    name: z.string().min(1).max(100),
    password: z.string().min(12).max(256),
  }),
  z.strictObject({
    op: z.literal("reset"),
    token: z.string().length(43),
    password: z.string().min(12).max(256),
  }),
  z.strictObject({
    op: z.literal("workspace"),
    includeImages: z.boolean().optional(),
    ...branch,
  }),
  z.strictObject({
    op: z.literal("update"),
    ...branch,
    action: z.enum([
      "manual",
      "product",
      "stock",
      "route",
      "invite",
      "reset",
      "ticket",
      "close",
      "settings",
      "pause",
    ]),
    body: z.record(z.string(), z.unknown()),
  }),
  z.strictObject({
    op: z.literal("login"),
    email: z.string().trim().email(),
    password: z.string().min(1),
  }),
  z.strictObject({ op: z.enum(["session", "logout"]) }),
  z.strictObject({
    op: z.literal("list"),
    ...branch,
    status: z
      .enum([
        "pending",
        "confirmed",
        "preparing",
        "outForDelivery",
        "delivered",
        "deliveryFailed",
        "cancelled",
      ])
      .optional(),
    before: z
      .string()
      .regex(/^[1-9]\d{0,18}$/)
      .optional(),
  }),
  z.strictObject({ op: z.literal("couriers"), ...branch }),
  z.strictObject({ op: z.enum(["detail", "accept"]), ...single }),
  z.strictObject({
    op: z.literal("assign"),
    ...single,
    courierUserId: uuid,
    expectedAssignmentId: uuid.optional(),
  }),
  z.strictObject({
    op: z.enum(["dispatch", "deliver"]),
    ...single,
    assignmentId: uuid,
  }),
  z.strictObject({
    op: z.literal("revert"),
    ...single,
    expectedStatus: z.enum([
      "confirmed",
      "preparing",
      "outForDelivery",
      "deliveryFailed",
      "delivered",
    ]),
  }),
  z.strictObject({
    op: z.literal("fail"),
    ...single,
    assignmentId: uuid,
    reason: z.enum([
      "customerAbsent",
      "customerUnreachable",
      "wrongAddress",
      "other",
    ]),
    note: z.string().max(500).optional(),
  }),
  z.strictObject({
    op: z.literal("cancel"),
    ...single,
    expectedStatus: z.enum([
      "pending",
      "confirmed",
      "preparing",
      "outForDelivery",
      "deliveryFailed",
    ]),
    note: z.string().trim().min(1).max(500),
  }),
]);
const cookie = "grad_partner";
const reply = (data: unknown, status = 200) =>
  NextResponse.json(data, {
    status,
    headers: { "Cache-Control": "private, no-store" },
  });
class Failure extends Error {
  constructor(
    public status: number,
    message: string,
    public wait = 0,
  ) {
    super(message);
  }
}
const base = "https://grad.chatvit.app";
async function api<T>(
  path: string,
  token?: string,
  method = "GET",
  body?: unknown,
): Promise<T> {
  const key = process.env.GRAD_DEV_KEY;
  if (!key || process.env.GRAD_API_BASE_URL?.replace(/\/$/, "") !== base)
    throw new Failure(503, "configuration");
  const res = await fetch(base + "/partner/" + path, {
    method,
    headers: {
      "X-Grad-Dev-Key": key,
      ...(token ? { Authorization: "Bearer " + token } : {}),
      ...(body ? { "Content-Type": "application/json" } : {}),
    },
    body: body ? JSON.stringify(body) : undefined,
    cache: "no-store",
    redirect: "error",
    signal: AbortSignal.timeout(12000),
  });
  const raw = await res.text();
  if (!res.ok) {
    let code = "";
    try {
      const value = JSON.parse(raw).error;
      if (typeof value === "string" && /^[a-z_]{1,48}$/.test(value))
        code = value;
    } catch {}
    if (
      res.status === 404 &&
      /^stores\/[^/]+\/orders\/[^/]+/.test(path) &&
      !raw.trim()
    )
      throw new Failure(404, "order_not_found");
    if (res.status === 429)
      throw new Failure(
        429,
        "limit",
        Number(res.headers.get("retry-after")) || 60,
      );
    if (
      (res.status === 401 &&
        code !== "invalid_credentials" &&
        (!token || raw.trim() !== "")) ||
      (res.status === 403 && code !== "partner_forbidden")
    )
      throw new Failure(502, "gateway");
    throw new Failure(
      res.status,
      res.status === 401 && token ? "expired" : code || "network",
    );
  }
  if (res.status === 204) return undefined as T;
  // Preserve decimal and Int64 literals before JavaScript can round them.
  return JSON.parse(raw, (name, value, context?: { source?: string }) =>
    typeof value === "number" &&
    [
      "total",
      "subtotal",
      "depositTotal",
      "lineTotal",
      "unitPrice",
      "nextBefore",
      "orderNumber",
    ].includes(name)
      ? (context?.source ?? String(value))
      : value,
  );
}
export async function POST(req: NextRequest) {
  const h = req.headers;
  if (
    h.get("origin") !== req.nextUrl.protocol + "//" + h.get("host") ||
    h.get("x-partner-request") !== "1" ||
    h.get("content-type") !== "application/json" ||
    (h.has("sec-fetch-site") && h.get("sec-fetch-site") !== "same-origin")
  )
    return reply({ error: "origin" }, 403);
  const parsed = command.safeParse(await req.json().catch(() => null));
  if (!parsed.success) return reply({ error: "invalid_request" }, 400);
  const c = parsed.data,
    token = req.cookies.get(cookie)?.value;
  try {
    if (c.op === "activate")
      return reply(
        await api("auth/activate", undefined, "POST", {
          name: c.name,
          password: c.password,
          token: c.token,
        }),
      );
    if (c.op === "reset")
      return reply(
        await api("auth/reset", undefined, "POST", {
          token: c.token,
          password: c.password,
        }),
      );
    if (c.op === "login") {
      const { sessionToken, expiresAtUtc } = await api<{
        sessionToken: string;
        expiresAtUtc: string;
      }>("auth/login", undefined, "POST", {
        email: c.email,
        password: c.password,
      });
      if (!sessionToken || !(Date.parse(expiresAtUtc) > Date.now()))
        throw new Failure(502, "gateway");
      const result = reply({ ok: true });
      result.cookies.set(cookie, sessionToken, {
        httpOnly: true,
        sameSite: "lax",
        path: "/",
        secure: process.env.NODE_ENV === "production",
        expires: new Date(expiresAtUtc),
      });
      return result;
    }
    if (c.op === "logout") {
      let revoked = true;
      try {
        if (token) await api("auth/session", token, "DELETE");
      } catch {
        revoked = false;
      }
      const result = reply({ revoked });
      result.cookies.delete(cookie);
      return result;
    }
    if (!token) throw new Failure(401, "expired");
    if (c.op === "session") {
      const { email } = await api<{ email: string }>("auth/session", token);
      const { items } = await api<Pick<User, "items">>("stores", token);
      return reply({ email, items });
    }
    if (!("storeId" in c)) return reply({ error: "invalid_request" }, 400);
    const { items } = await api<Pick<User, "items">>("stores", token);
    const store = items.find(
      (s) => s.storeId === c.storeId && s.role === c.role,
    );
    if (!store) throw new Failure(403, "partner_forbidden");
    const courier = store.role === "courier",
      root = "stores/" + store.storeId;
    if (c.op === "workspace" || c.op === "update") {
      if (courier) throw new Failure(403, "partner_forbidden");
      return reply(
        c.op === "workspace"
          ? await api(
              root +
                "/workspace" +
                (c.includeImages ? "?includeImages=true" : ""),
              token,
            )
          : await api(root + "/workspace/" + c.action, token, "POST", c.body),
      );
    }
    if (c.op === "couriers") {
      if (courier) throw new Failure(403, "partner_forbidden");
      return reply(await api<{ items: Courier[] }>(root + "/couriers", token));
    }
    const orders = root + "/orders";
    if (c.op === "list") {
      const q = new URLSearchParams({ limit: "20" });
      if (c.status) q.set("status", c.status);
      if (c.before) q.set("before", c.before);
      return reply(await api<Page>(orders + "?" + q, token));
    }
    const path = orders + "/" + c.id;
    if (c.op === "detail") return reply(await api<Detail>(path, token));
    // Couriers may only move their own delivery forward; staff may run every step.
    if (courier && !["deliver", "dispatch", "fail"].includes(c.op))
      throw new Failure(403, "partner_forbidden");
    const body =
      c.op === "assign"
        ? {
            courierUserId: c.courierUserId,
            expectedAssignmentId: c.expectedAssignmentId,
          }
        : c.op === "revert"
          ? { expectedStatus: c.expectedStatus }
          : c.op === "cancel"
            ? { expectedStatus: c.expectedStatus, note: c.note }
            : c.op === "fail"
              ? { assignmentId: c.assignmentId, reason: c.reason, note: c.note }
              : "assignmentId" in c
                ? { assignmentId: c.assignmentId }
                : undefined;
    return reply(await api<Detail>(path + "/" + c.op, token, "POST", body));
  } catch (e) {
    const f = e instanceof Failure ? e : new Failure(502, "network");
    const result = reply({ error: f.message, wait: f.wait }, f.status);
    if (f.message === "expired") result.cookies.delete(cookie);
    return result;
  }
}
