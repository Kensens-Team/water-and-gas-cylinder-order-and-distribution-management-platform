"use client";
import { useEffect, useState, useRef, ReactNode, FormEvent } from "react";
import { call, date, problem } from "./client";
import {
  roles,
  labels,
  Store,
  Detail,
  payMethod,
  payMethods,
  payStatus,
  size,
} from "./model";
import {
  Workspace,
  Entry,
  Product,
  pages,
  staffName,
  amount,
  items,
  day,
  total,
  customer,
  active,
} from "./workspace";
import { Kanban, type OrderStep, type StepExtra } from "./kanban";
import { Status } from "./order-detail";
import { Editor, Settings, RoutePlan } from "./workspace-forms";

export function Activate({ reset = false }: { reset?: boolean }) {
  const [error, warn] = useState(""),
    [busy, set] = useState(false);
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    set(true);
    try {
      await call(reset ? "reset" : "activate", {
        token: location.hash.slice(1),
        ...Object.fromEntries(new FormData(e.currentTarget)),
      });
      location.replace("/login");
    } catch (e) {
      warn(problem(e).message);
      set(false);
    }
  }
  return (
    <main className="center">
      <form className="box stack" onSubmit={submit}>
        <b>PARTNER PORTAL</b>
        <h1>{reset ? "Choose a new password" : "Activate your invitation"}</h1>
        {!reset && (
          <label>
            Full name
            <input required maxLength={100} name="name" />
          </label>
        )}
        <label>
          New password
          <input
            required
            type="password"
            autoComplete="new-password"
            minLength={12}
            maxLength={256}
            name="password"
          />
        </label>
        {error && <p role="alert">{error}</p>}
        <button disabled={busy} className="primary">
          {reset ? "Save password" : "Activate account"}
        </button>
      </form>
    </main>
  );
}

function Grid({ columns, rows }: { columns: string[]; rows: ReactNode[][] }) {
  return (
    <section className="sheet">
      <table>
        <thead>
          <tr>
            {columns.map((c) => (
              <th key={c}>{c}</th>
            ))}
          </tr>
        </thead>
        <tbody>
          {rows.map((r, i) => (
            <tr key={i}>
              {r.map((v, j) => (
                <td key={j}>{v}</td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
      {!rows.length && <p className="empty">No records to display.</p>}
    </section>
  );
}
function Chart({
  title,
  values,
  names,
}: {
  title: string;
  values: number[];
  names: string[];
}) {
  return (
    <section className="surface chart">
      <h2>{title}</h2>
      <div>
        {values.map((n, i) => (
          <div key={i}>
            <span>{n || ""}</span>
            <i
              style={{
                background: n === Math.max(...values) ? "#1859d1" : "#bad1fa",
                height: n ? (n / Math.max(...values, 1)) * 74 + "%" : "1px",
              }}
            />
            <small>{names[i]}</small>
          </div>
        ))}
      </div>
    </section>
  );
}
function exportRows(rows: Entry[]) {
  const blob = new Blob(
    [
      [
        "Order,UTC,Status,Method,Payment,Amount TRY",
        ...rows.map((o) =>
          [
            o.orderNumber,
            o.createdAtUtc,
            o.status,
            o.method,
            o.paymentStatus,
            o.total,
          ].join(","),
        ),
      ].join("\r\n"),
    ],
    { type: "text/csv" },
  );
  const a = document.createElement("a");
  a.href = URL.createObjectURL(blob);
  a.download = "orders-" + day(Date.now()) + ".csv";
  a.click();
  URL.revokeObjectURL(a.href);
}

export default function Portal({
  store,
  email,
  view,
  children,
}: {
  children?: ReactNode;
  store: Store;
  email: string;
  view: string;
}) {
  const manager = store.role === "manager",
    root = "/stores/" + store.storeId + "/",
    args = { storeId: store.storeId, role: store.role };
  const [data, set] = useState<Workspace>(),
    [error, warn] = useState(""),
    [notice, tell] = useState(""),
    [busy, lock] = useState(false),
    [modal, open] = useState(""),
    [selected, select] = useState<Product>(),
    [filter, choose] = useState(""),
    [source, channel] = useState(""),
    [q, search] = useState(""),
    [period, range] = useState("1"),
    [person, focus] = useState(""),
    [driver, pick] = useState(""),
    [alerts, show] = useState(false);
  const version = useRef(0),
    working = useRef(false);
  const admin = ["staff", "finance", "reports", "settings"];
  const allowed = (k: string) => manager || !admin.includes(k);
  function failure(e: unknown) {
    const p = problem(e);
    if (p.code === "expired" || p.code === "partner_forbidden") {
      set(undefined);
      location.replace(p.code === "expired" ? "/login" : "/stores");
    } else warn(p.message);
  }
  async function load() {
    const stamp = ++version.current;
    try {
      const d = await call<Workspace>("workspace", {
        ...args,
        includeImages: view === "products" || view === "inventory",
      });
      if (stamp === version.current) {
        set(d);
        warn("");
      }
    } catch (e) {
      if (stamp === version.current) failure(e);
    }
  }
  useEffect(() => {
    void load();
    const refresh = () => {
      if (
        !document.hidden &&
        !working.current &&
        !modal &&
        !["manual", "settings", "deliveries"].includes(view)
      )
        void load();
    };
    const timer = setInterval(refresh, 30000);
    window.addEventListener("focus", refresh);
    return () => {
      version.current++;
      clearInterval(timer);
      window.removeEventListener("focus", refresh);
    };
  }, [store.storeId, view, modal]);
  async function save(action: string, body: object) {
    if (working.current) return;
    working.current = true;
    version.current++;
    lock(true);
    warn("");
    tell("");
    try {
      const r = await call<{ token?: string; id?: string }>("update", {
        ...args,
        action,
        body,
      });
      if (action === "manual" && r.id) {
        location.assign(root + "orders/" + r.id);
        return;
      }
      open("");
      select(undefined);
      tell(
        r.token
          ? "Share privately · valid for 24 hours · " +
              location.origin +
              (action === "reset" ? "/reset#" : "/activate#") +
              r.token
          : "Changes saved.",
      );
      await load();
    } catch (e) {
      failure(e);
    } finally {
      working.current = false;
      lock(false);
    }
  }
  async function changeOrder(
    order: Entry,
    op: OrderStep,
    courierUserId?: string,
    extra?: StepExtra,
  ) {
    if (working.current) return false;
    working.current = true;
    version.current++;
    lock(true);
    warn("");
    tell("");
    try {
      const payload = { ...args, id: order.id };
      const updated = await call<Detail>(
        op,
        op === "assign"
          ? {
              ...payload,
              courierUserId,
              expectedAssignmentId: order.assignmentId ?? undefined,
            }
          : op === "dispatch" || op === "deliver"
            ? { ...payload, assignmentId: order.assignmentId }
            : op === "fail"
              ? { ...payload, assignmentId: order.assignmentId, ...extra }
              : op === "revert"
                ? { ...payload, expectedStatus: order.status }
                : op === "cancel"
                  ? {
                      ...payload,
                      expectedStatus: order.status,
                      note: extra?.note,
                    }
                  : payload,
      );
      set(
        (prev) =>
          prev && {
            ...prev,
            orders: prev.orders.map((row) =>
              row.id === order.id
                ? {
                    ...row,
                    status: updated.order.status,
                    reason: updated.order.history.at(-1)?.reason,
                    reasonNote: updated.order.history.at(-1)?.note,
                    paymentStatus: updated.order.paymentStatus,
                    assignmentId: updated.assignmentId,
                    courierUserId: updated.courierUserId,
                  }
                : row,
            ),
          },
      );
      tell(
        {
          accept: "",
          assign: "Courier assigned.",
          dispatch: "Order is out for delivery.",
          deliver: "Order delivered.",
          revert: "Order moved back.",
          fail: "Failed delivery reported.",
          cancel: "Order cancelled.",
        }[op],
      );
      return true;
    } catch (e) {
      const p = problem(e);
      if (!["expired", "partner_forbidden"].includes(p.code)) await load();
      failure(e);
      return false;
    } finally {
      working.current = false;
      lock(false);
    }
  }
  const d = data;
  const orders = d?.orders || [],
    products = d?.products || [],
    pending = orders.filter((o) => o.status === "pending"),
    waiting = orders.filter((o) => active(o) && !o.courierUserId),
    low = products.filter((p) => p.stock && p.stock.full <= p.stock.threshold);
  const messages = [
    [pending.length, "new orders awaiting approval", "orders"],
    [low.length, "products low in stock", "inventory"],
    [waiting.length, "orders awaiting courier", "deliveries"],
  ] as const;
  const manual = (
    <a className="button primary" href={root + "manual"}>
      + Manual order
    </a>
  );
  const link = (o: Entry) => (
    <a href={root + "orders/" + o.id}>#{o.orderNumber}</a>
  );
  const options = (
    all: string,
    values: Record<string, string>,
    v = filter,
    fn = choose,
  ) => (
    <select aria-label={all} value={v} onChange={(e) => fn(e.target.value)}>
      <option value="">{all}</option>
      {Object.entries(values).map(([k, l]) => (
        <option key={k} value={k}>
          {l}
        </option>
      ))}
    </select>
  );
  const edit = (action: string, p?: Product) => {
    select(p);
    warn("");
    open(action);
  };
  const actions = (...children: ReactNode[]) => (
    <div className="controls">
      {children.map((c, i) => (
        <span key={i}>{c}</span>
      ))}
    </div>
  );
  const add = (label: string, action: string) =>
    manager ? (
      <button className="primary" onClick={() => edit(action)}>
        + {label}
      </button>
    ) : null;
  const days = Array.from({ length: 7 }, (_, i) =>
      day(Date.now() - (6 - i) * 86400000),
    ),
    today = orders.filter((o) => day(o.createdAtUtc) === days[6]);
  const byDay = (n: number) =>
    orders.filter((o) => days.slice(-n).includes(day(o.createdAtUtc)));
  const courierName = (id: string | null) => {
    const s = d?.staff.find((s) => s.userId === id);
    return s ? staffName(s) : id ? "Assigned" : "Unassigned";
  };
  function content(data: Workspace) {
    switch (view) {
      case "table":
        return (
          <>
            {actions(
              manual,
              options("All statuses", labels),
              options(
                "All sources",
                { app: "App", phone: "Phone" },
                source,
                channel,
              ),
              <a className="button" href={root + "orders"}>
                Board view
              </a>,
            )}
            <Grid
              columns={[
                "Order",
                "Customer",
                "Source",
                "Amount",
                "Payment",
                "Status",
              ]}
              rows={orders
                .filter(
                  (o) =>
                    (!filter || o.status === filter) &&
                    (!source || o.source === source),
                )
                .map((o) => [
                  link(o),
                  customer(o),
                  o.source === "app" ? "App" : "Phone",
                  amount(o.total),
                  payMethod(o.method),
                  <Status status={o.status} />,
                ])}
            />
          </>
        );
      case "orders":
      case "kanban":
        return (
          <>
            {actions(
              manual,
              <a className="button" href={root + "table"}>
                Table view
              </a>,
            )}
            <Kanban
              key={store.storeId}
              data={data}
              root={root}
              busy={busy}
              change={changeOrder}
            />
          </>
        );
      case "overview": {
        const rows = period === "1" ? today : byDay(7);
        const yesterday = orders.filter((o) => day(o.createdAtUtc) === days[5]);
        const trend = (v: number, prev: number, otherwise: string) =>
          period === "1" && prev
            ? new Intl.NumberFormat("en", {
                style: "percent",
                maximumFractionDigits: 0,
                signDisplay: "exceptZero",
              }).format(v / prev - 1) + " · vs yesterday"
            : otherwise;
        const sales = (a: Entry[]) =>
          total(a.filter((o) => o.status === "delivered"));
        return (
          <>
            {actions(
              manual,
              <select
                aria-label="Period"
                value={period}
                onChange={(e) => range(e.target.value)}
              >
                <option value="1">Today</option>
                <option value="7">Last 7 days</option>
              </select>,
            )}
            <div className="metrics">
              {[
                [
                  period === "1" ? "Orders today" : "Orders this week",
                  rows.length,
                  trend(rows.length, yesterday.length, "All channels"),
                ],
                ["Pending", pending.length, "Action required"],
                [
                  "Out for delivery",
                  orders.filter((o) => o.status === "outForDelivery").length,
                  data.staff.filter((s) => s.isActive && s.role === "courier")
                    .length + " active couriers",
                ],
                [
                  period === "1" ? "Daily sales" : "Weekly sales",
                  amount(total(rows.filter((o) => o.status === "delivered"))),
                  trend(sales(rows), sales(yesterday), "Delivered orders"),
                ],
              ].map(([label, n, sub]) => (
                <section className="surface" key={label}>
                  <p>{label}</p>
                  <strong>{n}</strong>
                  <small>{sub}</small>
                </section>
              ))}
            </div>
            <div className="twoup">
              <Chart
                title="Hourly order volume"
                names={Array.from(
                  { length: 13 },
                  (_, i) => String(i + 8).padStart(2, "0") + ":00",
                )}
                values={Array.from(
                  { length: 13 },
                  (_, i) =>
                    rows.filter(
                      (o) =>
                        Math.floor(
                          Number(
                            new Date(o.createdAtUtc).toLocaleString("en-GB", {
                              timeZone: "Europe/Nicosia",
                              hour: "2-digit",
                              hourCycle: "h23",
                            }),
                          ),
                        ) ===
                        i + 8,
                    ).length,
                )}
              />
              <section className="surface attention">
                <h2>Action required</h2>
                {messages.map(([n, t, k]) => (
                  <a href={root + k} key={k}>
                    {n} {t}
                  </a>
                ))}
                <a className="button primary" href={root + "orders"}>
                  View orders
                </a>
              </section>
            </div>
            <Grid
              columns={["Order", "Customer", "Product", "Payment", "Status"]}
              rows={rows
                .slice(0, 3)
                .map((o) => [
                  link(o),
                  customer(o),
                  items(o),
                  payMethod(o.method),
                  <Status status={o.status} />,
                ])}
            />
          </>
        );
      }
      case "deliveries": {
        const rows = orders.filter(
          (o) =>
            (active(o) || o.status === "delivered") &&
            (!driver || o.courierUserId === driver),
        );
        return (
          <>
            {actions(
              <button
                className="primary"
                onClick={() =>
                  waiting.length
                    ? location.assign(root + "orders/" + waiting[0].id)
                    : tell("No orders awaiting assignment.")
                }
              >
                + Assign courier
              </button>,
              <button
                onClick={() =>
                  document
                    .getElementById("plan")
                    ?.scrollIntoView({ behavior: "smooth" })
                }
              >
                Plan route
              </button>,
              options(
                "All couriers",
                Object.fromEntries(
                  data.staff
                    .filter((s) => s.role === "courier")
                    .map((s) => [s.userId, staffName(s)]),
                ),
                driver,
                pick,
              ),
            )}
            <Grid
              columns={["Task", "Order", "Area", "Courier", "Status"]}
              rows={rows.map((o) => [
                o.routePosition
                  ? "Stop " + o.routePosition
                  : o.assignmentId?.slice(0, 8) || "—",
                link(o),
                o.area,
                courierName(o.courierUserId),
                <Status status={o.status} />,
              ])}
            />
            <RoutePlan
              key={driver}
              driver={driver}
              pick={pick}
              data={data}
              save={save}
            />
          </>
        );
      }
      case "products":
        return (
          <>
            {actions(
              add("Add product", "product"),
              options("All categories", {
                water: "Water",
                gas_cylinder: "Gas cylinder",
              }),
              options(
                "All products",
                { active: "Active products", inactive: "Inactive products" },
                source,
                channel,
              ),
            )}
            <Grid
              columns={["Product", "Category", "Variant", "Price", "Status"]}
              rows={products
                .filter(
                  (p) =>
                    (!filter || p.category === filter) &&
                    (!source || p.isForSale === (source === "active")),
                )
                .map((p) => [
                  <CatalogItem
                    product={p}
                    edit={manager ? () => edit("product", p) : undefined}
                  />,
                  p.category === "water" ? "Water" : "Gas cylinder",
                  size(p),
                  amount(p.priceTry),
                  p.isForSale ? "Active" : "Inactive",
                ])}
            />
          </>
        );
      case "inventory":
        return (
          <>
            {actions(
              add("Stock movement", "stock"),
              options(
                "All products",
                Object.fromEntries(products.map((p) => [p.id, p.name])),
              ),
            )}
            <Grid
              columns={[
                "Product",
                "Full",
                "Empty",
                "Low stock threshold",
                "Status",
              ]}
              rows={products
                .filter((p) => !filter || p.id === filter)
                .map((p) => [
                  <CatalogItem
                    product={p}
                    edit={manager ? () => edit("stock", p) : undefined}
                  />,
                  p.stock?.full ?? "—",
                  p.stock?.empty ?? "—",
                  p.stock?.threshold ?? "—",
                  !p.stock
                    ? "Not counted"
                    : low.includes(p)
                      ? "Low stock"
                      : "Active",
                ])}
            />
          </>
        );
      case "customers": {
        const groups = new Map<string, Entry[]>();
        for (const o of orders) {
          if (!groups.has(o.customerKey)) groups.set(o.customerKey, []);
          groups.get(o.customerKey)!.push(o);
        }
        return (
          <>
            {actions(
              <input
                placeholder="Search customers"
                value={q}
                onChange={(e) => search(e.target.value)}
              />,
              options("All customers", { app: "App", phone: "Phone" }),
            )}
            <Grid
              columns={["Customer", "Area", "Orders", "Last order"]}
              rows={[...groups.values()]
                .filter(
                  ([o]) =>
                    (!filter || o.source === filter) &&
                    customer(o).toLowerCase().includes(q.toLowerCase()),
                )
                .map((g) => [
                  <button
                    className="plain"
                    onClick={() => focus(g[0].customerKey)}
                  >
                    {customer(g[0])}
                  </button>,
                  g[0].area,
                  g.length,
                  date(g[0].createdAtUtc),
                ])}
            />
            {person && (
              <Grid
                columns={["Order", "Products", "Status"]}
                rows={(groups.get(person) || []).map((o) => [
                  link(o),
                  items(o),
                  labels[o.status],
                ])}
              />
            )}
          </>
        );
      }
      case "staff":
        return (
          <>
            {actions(
              add("Invite staff", "invite"),
              options("All roles", roles),
            )}
            <Grid
              columns={["Staff", "Role", "Status", "Last active", ""]}
              rows={[
                ...data.staff
                  .filter((s) => !filter || s.role === filter)
                  .map((s) => [
                    staffName(s),
                    s.role,
                    s.isActive ? "Active" : "Inactive",
                    "—",
                    s.isActive && s.role !== "manager" && s.email ? (
                      <button
                        disabled={busy}
                        onClick={() => save("reset", { staff: s.userId })}
                      >
                        Reset password
                      </button>
                    ) : (
                      ""
                    ),
                  ]),
                ...data.invites
                  .filter((s) => !filter || s.role === filter)
                  .map((s) => [s.email, s.role, "Pending", "—", ""]),
              ]}
            />
          </>
        );
      case "finance": {
        const rows = (period ? byDay(Number(period)) : orders).filter(
          (o) => !filter || o.method === filter,
        );
        return (
          <>
            {actions(
              <button className="primary" onClick={() => exportRows(rows)}>
                Export report
              </button>,
              options(
                "All dates",
                { 1: "Today", 7: "Last 7 days" },
                period,
                range,
              ),
              options("All payments", payMethods),
            )}
            <Grid
              columns={["Order", "Method", "Amount", "Collection"]}
              rows={rows.map((o) => [
                link(o),
                payMethod(o.method),
                amount(o.total),
                payStatus(o.paymentStatus),
              ])}
            />
            <section className="surface">
              <h2>
                Sales &nbsp;{" "}
                {amount(total(rows.filter((o) => o.status === "delivered")))}
              </h2>
              <p>
                Collected{" "}
                {amount(total(rows.filter((o) => o.paymentStatus === "paid")))}{" "}
                · Unpaid{" "}
                {amount(
                  total(
                    rows.filter(
                      (o) =>
                        o.paymentStatus === "unpaid" &&
                        !["cancelled", "rejected"].includes(o.status),
                    ),
                  ),
                )}
              </p>
            </section>
          </>
        );
      }
      case "reports": {
        const rows = byDay(7).filter((o) => !filter || o.status === filter);
        return (
          <>
            {actions(
              <button className="primary" onClick={() => exportRows(rows)}>
                Export report
              </button>,
              options("Last 7 days", {
                delivered: "Delivered",
                cancelled: "Cancelled",
              }),
            )}
            <Chart
              title="Weekly orders"
              names={days.map((d) =>
                new Date(d + "T12:00Z").toLocaleDateString("en-GB", {
                  weekday: "short",
                  timeZone: "Europe/Nicosia",
                }),
              )}
              values={days.map(
                (d) => rows.filter((o) => day(o.createdAtUtc) === d).length,
              )}
            />
          </>
        );
      }
      case "support":
        return (
          <>
            {actions(
              <button className="primary" onClick={() => edit("ticket")}>
                + Create ticket
              </button>,
              <button
                onClick={() =>
                  tell(
                    "Live chat is unavailable. You can record a support ticket here.",
                  )
                }
              >
                Live chat
              </button>,
            )}
            <Grid
              columns={["Ticket", "Subject", "Priority", "Status"]}
              rows={data.tickets.map((t) => [
                "#T-" + t.id,
                t.subject,
                t.priority,
                t.status === "Open" && manager ? (
                  <button onClick={() => save("close", { ticketId: t.id })}>
                    Close ticket
                  </button>
                ) : (
                  t.status
                ),
              ])}
            />
          </>
        );
      case "settings":
        return (
          <Settings
            key={JSON.stringify([data.hours, data.areas])}
            storeId={store.storeId}
            data={data}
            save={save}
          />
        );
      case "manual":
        return <Editor kind="manual" data={data} save={save} />;
    }
  }
  const key = Object.hasOwn(pages, view) && allowed(view) ? view : "overview";
  return (
    <div className="shell portal">
      <aside>
        <b>PARTNER PORTAL</b>
        <small>{d?.name || store.name}</small>
        <small>OPERATIONS</small>
        <nav>
          {Object.keys(pages)
            .filter(
              (k) => !["manual", "kanban", "table"].includes(k) && allowed(k),
            )
            .map((k) => (
              <a
                key={k}
                aria-current={
                  (["kanban", "manual", "table"].includes(key)
                    ? "orders"
                    : key) === k
                    ? "page"
                    : undefined
                }
                href={root + k}
              >
                {k === "orders" ? "Orders" : pages[k][0]}
                {k === "products" && d && (
                  <span className="productCount">{products.length}</span>
                )}
              </a>
            ))}
          <a className="mobile" href={"/account?store=" + store.storeId}>
            My account
          </a>
        </nav>
        <a
          className="sidebarAccount"
          href={"/account?store=" + store.storeId}
          aria-current={view === "account" ? "page" : undefined}
        >
          <small>{roles[store.role]} account</small>
          <span>{email}</span>
        </a>
      </aside>
      <div className="workspace">
        <header>
          <a href="/stores">Store workspace</a>
          <div className="headerTools">
            {" "}
            <span className={"availability " + (d?.isOpen ? "on" : "")}>
              {!d ? "Loading…" : d.isOpen ? "Accepting orders" : "Closed"}
            </span>
            <div className="notificationMenu">
              {" "}
              <button
                className="plain"
                aria-expanded={alerts}
                onClick={() => show(!alerts)}
              >
                Notifications &nbsp;·&nbsp;{" "}
                {messages.filter(([n]) => n > 0).length}
              </button>
              {alerts && (
                <div className="alerts surface">
                  {messages.map(([n, t, k]) => (
                    <a key={k} href={root + k}>
                      {n} {t}
                    </a>
                  ))}
                </div>
              )}
            </div>{" "}
            <time>{date(new Date().toISOString(), true)}</time>
          </div>
        </header>
        <main>
          {!children && (
            <div className="pageTitle">
              <h1>{pages[key][0]}</h1>
              <p>{pages[key][1]}</p>
            </div>
          )}
          {!modal && error && (
            <p role="alert">
              {error} <button onClick={load}>Refresh</button>
            </p>
          )}
          {notice && (
            <div className="surface" role="status">
              {notice} <button onClick={() => tell("")}>Dismiss</button>
            </div>
          )}
          <fieldset disabled={busy}>
            {children ??
              (d ? (
                key === view ? (
                  content(d)
                ) : (
                  <a href={root + "overview"}>Go to overview</a>
                )
              ) : (
                !error && "Loading workspace…"
              ))}
          </fieldset>
          {modal && d && (
            <div className="overlay">
              <div role="dialog" aria-modal="true" className="surface">
                <button
                  className="dismiss"
                  onClick={() => {
                    open("");
                    warn("");
                  }}
                >
                  Close
                </button>
                {error && <p role="alert">{error}</p>}
                <fieldset disabled={busy}>
                  <Editor
                    kind={modal}
                    selected={selected}
                    data={d}
                    save={save}
                  />
                </fieldset>
              </div>
            </div>
          )}
        </main>
      </div>
    </div>
  );
}

function CatalogItem({
  product,
  edit,
}: {
  product: Product;
  edit?: () => void;
}) {
  const content = (
    <>
      {product.imagePng && (
        <img
          width={44}
          height={44}
          alt=""
          src={"data:image/png;base64," + product.imagePng}
        />
      )}
      <span>
        {product.name}
        <small>{product.brand}</small>
      </span>
    </>
  );
  return edit ? (
    <button type="button" className="plain catalogItem" onClick={edit}>
      {content}
    </button>
  ) : (
    <div className="catalogItem">{content}</div>
  );
}
