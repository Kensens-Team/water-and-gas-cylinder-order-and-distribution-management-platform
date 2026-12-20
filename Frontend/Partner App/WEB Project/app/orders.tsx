"use client";
import { useEffect, useRef, useState } from "react";
import { call, date, messages, money, problem, Problem } from "./client";
import { home, Store, Detail, Page, Row, Courier } from "./model";
import { Banner } from "./banner";
import { OrderDetail, Status } from "./order-detail";

const filters: Record<string, string> = {
  "": "All statuses",
  pending: "New",
  confirmed: "Confirmed",
  outForDelivery: "Out for delivery",
  delivered: "Completed",
};
function List({
  rows,
  href,
  courier,
}: {
  rows: Row[];
  href: string;
  courier: boolean;
}) {
  if (!rows.length)
    return (
      <p className="empty">
        No {courier ? "deliveries" : "orders"} match this filter.
      </p>
    );
  return (
    <table>
      <thead>
        <tr>
          {[
            "Order",
            "Date and time",
            "Source",
            "Amount",
            "Courier",
            "Status",
          ].map((k) => (
            <th key={k}>{k}</th>
          ))}
        </tr>
      </thead>
      <tbody>
        {rows.map((r) => (
          <tr key={r.id}>
            <td>
              {courier && r.routePosition && (
                <small>Stop {r.routePosition}</small>
              )}
              <a href={href + "/" + r.id + location.search}>#{r.orderNumber}</a>
            </td>
            <td>{date(r.createdAtUtc)}</td>
            <td>
              {r.source === "app"
                ? "App"
                : r.source === "phone"
                  ? "Phone"
                  : r.source}
            </td>
            <td>{money(r.total, r.currency)}</td>
            <td>{r.assignmentId ? "Assigned" : "Unassigned"}</td>
            <td>
              <Status status={r.status} />
            </td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}
export default function Orders({ store, id }: { store: Store; id?: string }) {
  const courier = store.role === "courier",
    href = home(store);
  const [filter, choose] = useState(""),
    [page, setPage] = useState<Page>(),
    [detail, setDetail] = useState<Detail>(),
    [drivers, setDrivers] = useState<Courier[]>(),
    [busy, setBusy] = useState(true),
    [error, setError] = useState(""),
    [wait, tick] = useState(0);
  const lock = useRef(false),
    controller = useRef<AbortController | null>(null);
  const args = { storeId: store.storeId, role: store.role };
  async function run(op = "refresh", body: object = {}, status = filter) {
    if (lock.current || wait) return;
    lock.current = true;
    const request = new AbortController();
    controller.current = request;
    const send = <T,>(action: string, data: object = {}) =>
      call<T>(action, { ...args, ...data }, request.signal);
    setBusy(true);
    setError("");
    const mutation = ["accept", "assign", "dispatch", "deliver"].includes(op);
    async function list(more = false) {
      const result = await send<Page>("list", {
        status: status || undefined,
        before: more ? page?.nextBefore : undefined,
      });
      const all = [...(more ? page?.items || [] : []), ...result.items];
      setPage({
        ...result,
        items: [...new Map(all.map((r) => [r.id, r])).values()],
      });
    }
    async function couriers() {
      setDrivers(undefined);
      setDrivers((await send<{ items: Courier[] }>("couriers")).items);
    }
    function apply(d: Detail) {
      setDetail(d);
      setDrivers(undefined);
      setPage(
        (prev) =>
          prev && {
            ...prev,
            items: prev.items
              .map((r) =>
                r.id === d.order.id
                  ? {
                      ...r,
                      status: d.order.status,
                      assignmentId: d.assignmentId,
                      courierUserId: d.courierUserId,
                    }
                  : r,
              )
              .filter((r) => !status || r.status === status),
          },
      );
    }
    function handle(e: unknown) {
      const p = problem(e);
      if (
        ["expired", "order_not_found", "partner_forbidden"].includes(p.code)
      ) {
        setPage(undefined);
        setDetail(undefined);
        setDrivers(undefined);
        location.replace(
          (p.code === "expired"
            ? "/login"
            : p.code === "partner_forbidden"
              ? "/stores"
              : href) +
            "?notice=" +
            p.code,
        );
        return true;
      }
      if (p.wait) tick(p.wait);
      setError(p.wait ? "Too many requests. Please wait." : p.message);
      return false;
    }
    try {
      if (op === "couriers") {
        await couriers();
        return;
      }
      if (op === "more" || op === "filter") {
        await list(op === "more");
        return;
      }
      if (id) {
        if (mutation) {
          try {
            apply(await send<Detail>(op, { id, ...body }));
          } catch (e) {
            const p = problem(e);
            if (handle(p) || p.wait) return;
            if (p.code === "invalid_courier") {
              await couriers();
              return;
            }
            if (
              !p.uncertain &&
              ![
                "assignment_changed",
                "already_assigned",
                "invalid_transition",
                "status_changed",
              ].includes(p.code)
            )
              return;
            setDetail(undefined);
            setDrivers(undefined);
            if (p.uncertain) setError(messages.uncertain);
            apply(await send<Detail>("detail", { id }));
          }
        } else {
          const d = await send<Detail>("detail", { id });
          if (
            courier &&
            detail?.assignmentId &&
            detail.assignmentId !== d.assignmentId
          ) {
            handle(new Problem("order_not_found"));
            return;
          }
          apply(d);
        }
      }
      await list();
    } catch (e) {
      if (request.signal.aborted) return;
      const p = problem(e);
      if (p.code === "invalid_page") {
        history.replaceState(null, "", location.pathname);
        choose("");
        setPage(undefined);
        try {
          await listReset();
        } catch (e) {
          handle(e);
          return;
        }
      }
      handle(p);
    } finally {
      if (!request.signal.aborted) {
        lock.current = false;
        setBusy(false);
      }
    }
    async function listReset() {
      setPage(await send<Page>("list"));
    }
  }
  useEffect(() => {
    const params = new URLSearchParams(location.search);
    const notice = params.get("notice");
    const selected = params.get("status") || "";
    const initial =
      Object.hasOwn(filters, selected) || (courier && selected === "preparing")
        ? selected
        : "";
    choose(initial);
    history.replaceState(
      null,
      "",
      location.pathname + (initial ? "?status=" + initial : ""),
    );
    void run("refresh", {}, initial).then(() => {
      if (notice === "order_not_found") setError(messages.order_not_found);
    });
    return () => {
      controller.current?.abort();
      lock.current = false;
    };
  }, []);
  useEffect(() => {
    if (wait) {
      const timer = setTimeout(() => tick(wait - 1), 1000);
      return () => clearTimeout(timer);
    }
  }, [wait]);
  useEffect(() => {
    const refresh = () => {
      if (!document.hidden && !drivers && !wait && !error) void run();
    };
    const front = () => {
      if (!document.hidden && !wait) void run();
    };
    document.addEventListener("visibilitychange", front);
    window.addEventListener("online", front);
    const t = id && courier ? setInterval(refresh, 45000) : undefined;
    return () => {
      clearInterval(t);
      document.removeEventListener("visibilitychange", front);
      window.removeEventListener("online", front);
    };
  });
  const disabled = busy || wait > 0;
  const change = (v: string) => {
    if (disabled) return;
    history.replaceState(
      null,
      "",
      location.pathname + (v ? "?status=" + v : ""),
    );
    choose(v);
    setPage(undefined);
    void run("filter", {}, v);
  };
  const rows = [...(page?.items || [])];
  if (courier)
    rows.sort(
      (a, b) => (a.routePosition ?? Infinity) - (b.routePosition ?? Infinity),
    );
  const ready = rows.filter((r) =>
      ["confirmed", "preparing"].includes(r.status),
    ),
    out = rows.filter((r) => r.status === "outForDelivery");
  const groups: [string, Row[]][] = [
    ["Out for delivery", out],
    ["Ready for pickup", ready],
    ["Completed", rows.filter((r) => r.status === "delivered")],
    [
      "Other",
      rows.filter(
        (r) =>
          !["confirmed", "preparing", "outForDelivery", "delivered"].includes(
            r.status,
          ),
      ),
    ],
  ];
  return (
    <div className={id ? "withDetail" : ""}>
      <div className="toolbar">
        <div className="heading">
          <h1>{courier ? "My deliveries" : "Orders"}</h1>
          <p>
            {courier
              ? "Track your assigned deliveries."
              : "Manage orders from all channels."}
          </p>
        </div>
        <button disabled={disabled} onClick={() => run()}>
          {busy ? "Refreshing…" : wait ? wait + "s" : "Refresh"}
        </button>
        {id && (
          <a
            href={href + (filter ? "?status=" + filter : "")}
            className="button"
          >
            Back to list
          </a>
        )}
      </div>
      {error && <p role="alert">{error}</p>}
      <div className="split">
        <section className="listing">
          {courier ? (
            <div className="mobile">
              <Banner title={store.name} subtitle="Delivery tasks" />
            </div>
          ) : null}
          <div className="filters">
            {Object.entries(
              courier
                ? {
                    "": "All statuses",
                    confirmed: "Confirmed",
                    preparing: "Preparing",
                    outForDelivery: "Out for delivery",
                    delivered: "History",
                  }
                : filters,
            ).map(([v, name]) => (
              <button
                key={v}
                disabled={disabled}
                aria-pressed={filter === v}
                onClick={() => change(v)}
              >
                {name}
              </button>
            ))}
          </div>
          {page ? (
            <div className="box table">
              {courier && !filter && rows.length ? (
                groups.map(([title, items]) =>
                  items.length ? (
                    <section key={title}>
                      <h2>{title}</h2>
                      <List rows={items} href={href} courier />
                    </section>
                  ) : null,
                )
              ) : (
                <List rows={rows} href={href} courier={courier} />
              )}
              {page.nextBefore && (
                <button disabled={disabled} onClick={() => run("more")}>
                  Load more
                </button>
              )}
            </div>
          ) : busy ? (
            <p role="status">Loading list…</p>
          ) : null}
        </section>
        {id && (
          <section className="box detail">
            {detail ? (
              <OrderDetail
                key={detail.order.status + detail.assignmentId}
                detail={detail}
                courier={courier}
                drivers={drivers}
                busy={disabled}
                run={run}
                close={() => setDrivers(undefined)}
              />
            ) : busy ? (
              <p role="status">Loading details…</p>
            ) : (
              <p>Refresh to load the order details.</p>
            )}
          </section>
        )}
      </div>
    </div>
  );
}
