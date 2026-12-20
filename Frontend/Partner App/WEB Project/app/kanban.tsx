"use client";
import { useEffect, useRef, useState, type PointerEvent } from "react";
import { date } from "./client";
import { payMethod, payStatus, reasons } from "./model";
import {
  type Workspace,
  type Entry,
  customer,
  items,
  amount,
  staffName,
  day,
} from "./workspace";

const lanes = ["New", "Preparing", "Out for delivery", "Delivered"];
// Delivered keeps only today's orders so the board stays short.
const today = () => day(Date.now());
function column(o: Entry) {
  return o.status === "pending"
    ? 0
    : ["confirmed", "preparing"].includes(o.status)
      ? 1
      : o.status === "outForDelivery" || o.status === "deliveryFailed"
        ? 2
        : o.status === "delivered" && day(o.createdAtUtc) === today()
          ? 3
          : -1;
}
function elapsed(t: string) {
  const min = Math.max(0, Math.floor((Date.now() - Date.parse(t)) / 60000));
  return min < 60
    ? min + " min ago"
    : min < 1440
      ? Math.floor(min / 60) + " h ago"
      : date(t, true);
}
type Target = { lane: number; index: number };
type Drag = {
  order: Entry;
  pointer: number;
  x: number;
  y: number;
  left: number;
  top: number;
  width: number;
  started: boolean;
};
export type OrderStep =
  "accept" | "assign" | "dispatch" | "deliver" | "revert" | "fail" | "cancel";
export type StepExtra = { reason?: string; note?: string };
type Props = {
  data: Workspace;
  root: string;
  busy: boolean;
  change: (
    order: Entry,
    op: OrderStep,
    courier?: string,
    extra?: StepExtra,
  ) => Promise<boolean>;
};
function CardText({ o }: { o: Entry }) {
  return (
    <>
      <strong>
        #{o.orderNumber} · {customer(o)}
      </strong>
      <span>{items(o)}</span>
      <span className="cardPrice">
        {amount(o.total)} &nbsp;·&nbsp; {payMethod(o.method)}
        {o.method === "online" && o.paymentStatus !== "paid" && (
          <> &nbsp;·&nbsp; {payStatus(o.paymentStatus)}</>
        )}
      </span>
      <small>
        {[o.area, elapsed(o.createdAtUtc)].filter(Boolean).join(" · ")}
      </small>
      {o.status === "deliveryFailed" && (
        <span className="cardAlert">
          Delivery failed · {reasons[o.reason ?? ""] ?? "No reason"}
          {o.reasonNote ? " · " + o.reasonNote : ""}
        </span>
      )}
    </>
  );
}
export function Kanban({ data, root, busy, change }: Props) {
  const board = useRef<HTMLDivElement>(null),
    drag = useRef<Drag | null>(null),
    target = useRef<Target | null>(null);
  const [floating, float] = useState<{
    o: Entry;
    left: number;
    top: number;
    width: number;
    hit: Target | null;
  }>();
  const [selected, select] = useState<Entry>(),
    [note, say] = useState("");
  const [mode, setMode] = useState<"" | "fail" | "cancel">(""),
    [why, setWhy] = useState("customerAbsent"),
    [text, setText] = useState("");
  const dialog = useRef<HTMLDialogElement>(null);
  const storageKey = "partner:board:" + root;
  const [orderIds, rank] = useState<string[][]>(() => {
    try {
      const stored: unknown = JSON.parse(
        sessionStorage.getItem(storageKey) ?? "null",
      );
      if (
        Array.isArray(stored) &&
        stored.length === lanes.length &&
        stored.every(
          (list) =>
            Array.isArray(list) && list.every((id) => typeof id === "string"),
        )
      )
        return stored;
    } catch {
      /* Storage can be disabled. */
    }
    return lanes.map(() => []);
  });
  const suppressClick = useRef(false);

  const groups = lanes.map((_, i) => {
    const rows = data.orders.filter((o) => column(o) === i),
      ids = orderIds[i];
    const positions = new Map(ids.map((id, k) => [id, k]));
    return rows.sort(
      (a, b) => (positions.get(a.id) ?? -1) - (positions.get(b.id) ?? -1),
    );
  });
  const drivers = data.staff.filter((s) => s.role === "courier" && s.isActive);
  const current =
    selected && drivers.find((s) => s.userId === selected.courierUserId);
  function end() {
    drag.current = null;
    target.current = null;
    float(undefined);
  }
  useEffect(() => {
    function escape(e: KeyboardEvent) {
      if (e.key === "Escape") end();
    }
    window.addEventListener("keydown", escape);
    window.addEventListener("blur", end);
    return () => {
      window.removeEventListener("keydown", escape);
      window.removeEventListener("blur", end);
    };
  }, []);
  useEffect(() => {
    if (selected) dialog.current?.showModal();
  }, [selected]);
  function start(e: PointerEvent<HTMLDivElement>, o: Entry) {
    if (
      busy ||
      !e.isPrimary ||
      e.button !== 0 ||
      drag.current ||
      (e.target as Element).closest("a")
    )
      return;
    if (e.pointerType === "touch" && !(e.target as Element).closest(".grip"))
      return;
    suppressClick.current = false;
    const capture = (e.target as Element).closest(".grip") ?? e.currentTarget;
    capture.setPointerCapture(e.pointerId);
    const rect = e.currentTarget.getBoundingClientRect();
    drag.current = {
      order: o,
      pointer: e.pointerId,
      x: e.clientX,
      y: e.clientY,
      left: rect.left,
      top: rect.top,
      width: rect.width,
      started: false,
    };
    say("");
  }
  function move(e: PointerEvent<HTMLDivElement>) {
    const d = drag.current;
    if (!d || d.pointer !== e.pointerId || !board.current) return;
    const x = e.clientX,
      y = e.clientY;
    if (!d.started) {
      if (Math.hypot(x - d.x, y - d.y) < 5) return;
      d.started = true;
      suppressClick.current = true;
    }
    const rect = board.current.getBoundingClientRect();
    if (x > rect.right - 36 || x < rect.left + 36)
      board.current.scrollLeft += x > rect.right - 36 ? 16 : -16;
    if (y < 55 || y > innerHeight - 55) window.scrollBy(0, y < 55 ? -16 : 16);
    const area = document
      .elementFromPoint(x, y)
      ?.closest<HTMLElement>("[data-lane]");
    let hit: Target | null = null;
    if (area && board.current.contains(area)) {
      const cards = Array.from(
        area.querySelectorAll<HTMLElement>("[data-card]"),
      );
      const index = cards.findIndex((card) => {
        const box = card.getBoundingClientRect();
        return y < box.top + box.height / 2;
      });
      hit = {
        lane: Number(area.dataset.lane),
        index: index === -1 ? cards.length : index,
      };
    }
    target.current = hit;
    float({
      o: d.order,
      left: d.left + x - d.x,
      top: d.top + y - d.y,
      width: d.width,
      hit,
    });
  }
  function reorder(o: Entry, lane: number, index: number) {
    const ids = groups[lane].map((r) => r.id).filter((k) => k !== o.id);
    ids.splice(index, 0, o.id);
    const next = orderIds.map((list, i) =>
      i === lane ? ids : list.filter((id) => id !== o.id),
    );
    rank(next);
    try {
      sessionStorage.setItem(storageKey, JSON.stringify(next));
    } catch {
      /* In-memory order still works. */
    }
  }
  async function drop(e: PointerEvent<HTMLDivElement>) {
    const d = drag.current,
      to = target.current;
    if (!d || d.pointer !== e.pointerId) return;
    end();
    if (!d.started || !to || busy) return;
    const o = d.order,
      from = column(o);
    if (to.lane === from) {
      const idx = groups[from].findIndex((x) => x.id === o.id);
      reorder(o, from, to.index - (idx < to.index ? 1 : 0));
    } else if (to.lane === from + 1) {
      // Forward: accept, send out with the assigned courier, or deliver.
      const step: OrderStep =
        from === 0 ? "accept" : from === 1 ? "dispatch" : "deliver";
      if (o.status === "deliveryFailed") {
        say("Send the order out again before marking it delivered.");
        select(o);
      } else if (from === 1 && !o.courierUserId) {
        say("Choose a courier first.");
        select(o);
      } else if (await change(o, step)) reorder(o, to.lane, to.index);
    } else if (to.lane === from - 1) {
      // Back one stage, for a card moved by mistake.
      if (await change(o, "revert")) reorder(o, to.lane, to.index);
    } else say("Move the order one stage at a time.");
  }
  function close() {
    select(undefined);
    setMode("");
    setText("");
  }
  function act(op: OrderStep, courier?: string, extra?: StepExtra) {
    if (!selected) return;
    const o = selected;
    close();
    void change(o, op, courier, extra);
  }
  const from = floating ? column(floating.o) : -1;
  const hit = floating?.hit;
  const lane = selected ? column(selected) : -1;
  return (
    <>
      <div className="board" ref={board} aria-label="Orders by stage">
        {groups.map((rows, i) => {
          const over = hit?.lane === i,
            valid = i === from || i === from + 1 || i === from - 1;
          return (
            <section
              data-lane={i}
              aria-label={lanes[i]}
              key={i}
              className={over ? (valid ? "dropHere" : "blocked") : ""}
            >
              <h3>
                {lanes[i]} &nbsp;·&nbsp; {rows.length}
              </h3>
              {rows.map((o, j) => (
                <div
                  key={o.id}
                  data-card={o.id}
                  className={
                    "orderCard" +
                    (floating?.o.id === o.id ? " picked" : "") +
                    (over && valid && hit.index === j ? " insertBefore" : "")
                  }
                  onPointerDown={(e) => start(e, o)}
                  onPointerMove={move}
                  onPointerUp={drop}
                  onPointerCancel={end}
                  onLostPointerCapture={end}
                >
                  <CardText o={o} />
                  <button
                    className="grip"
                    aria-label={"Move order #" + o.orderNumber}
                    title="Drag or choose an action"
                    onClick={(e) => {
                      if (e.detail && suppressClick.current) return;
                      say("");
                      select(o);
                    }}
                  >
                    <span />
                  </button>
                  <div className="cardActions">
                    <a
                      draggable={false}
                      className="button"
                      href={root + "orders/" + o.id}
                    >
                      View details
                    </a>
                    {i === 1 && o.courierUserId && <small>Assigned</small>}
                  </div>
                </div>
              ))}
              {over && valid && hit.index === rows.length && (
                <div className="insertEnd" />
              )}
            </section>
          );
        })}
      </div>
      {floating && (
        <div
          className="orderCard flying"
          aria-hidden
          style={{
            left: floating.left,
            top: floating.top,
            width: floating.width,
          }}
        >
          <CardText o={floating.o} />
          <strong>
            {!hit
              ? "Move order"
              : hit.lane === from
                ? "Reorder"
                : hit.lane === from - 1
                  ? "Move back"
                  : hit.lane !== from + 1
                    ? "Move unavailable"
                    : from === 0
                      ? "Accept order"
                      : from === 2
                        ? "Mark as delivered"
                        : floating.o.courierUserId
                          ? "Send out for delivery"
                          : "Select courier"}
          </strong>
        </div>
      )}
      {note && (
        <button className="boardNote" role="status" onClick={() => say("")}>
          {note} &nbsp;×
        </button>
      )}
      {selected && (
        <dialog
          ref={dialog}
          className="boardDialog"
          onCancel={close}
          aria-labelledby="move-title"
        >
          <h2 id="move-title">
            #{selected.orderNumber} · {customer(selected)}
          </h2>
          {lane === 0 && (
            <button className="primary" onClick={() => act("accept")}>
              Accept and move to Preparing
            </button>
          )}
          {lane === 1 && (
            <>
              <p>
                {current
                  ? "Courier: " + staffName(current)
                  : "Choose a courier for this order."}
              </p>
              {current && (
                <button className="primary" onClick={() => act("dispatch")}>
                  Send out for delivery
                </button>
              )}
              {drivers.length === 0 && <p>No active couriers in this store.</p>}
              {drivers
                .filter((s) => s.userId !== selected.courierUserId)
                .map((s) => (
                  <button
                    key={s.userId}
                    onClick={() => act("assign", s.userId)}
                  >
                    {current ? "Change to " : "Assign to "}
                    {staffName(s)}
                  </button>
                ))}
            </>
          )}
          {lane === 2 && mode === "" && (
            <>
              <p>
                {current ? "Courier: " + staffName(current) : "On the way."}
              </p>
              {selected.status === "deliveryFailed" ? (
                <>
                  <p className="cardAlert">
                    Delivery failed ·{" "}
                    {reasons[selected.reason ?? ""] ?? "No reason"}
                    {selected.reasonNote ? " · " + selected.reasonNote : ""}
                  </p>
                  <button className="primary" onClick={() => act("dispatch")}>
                    Send out again
                  </button>
                </>
              ) : (
                <>
                  <button className="primary" onClick={() => act("deliver")}>
                    Mark as delivered
                  </button>
                  <button onClick={() => setMode("fail")}>
                    Could not deliver
                  </button>
                </>
              )}
            </>
          )}
          {mode === "fail" && (
            <>
              <label>
                Reason
                <select value={why} onChange={(e) => setWhy(e.target.value)}>
                  {[
                    "customerAbsent",
                    "customerUnreachable",
                    "wrongAddress",
                    "other",
                  ].map((r) => (
                    <option key={r} value={r}>
                      {reasons[r]}
                    </option>
                  ))}
                </select>
              </label>
              <label>
                Note {why === "other" ? "" : "(optional)"}
                <textarea
                  maxLength={500}
                  value={text}
                  onChange={(e) => setText(e.target.value)}
                />
              </label>
              <button
                className="primary"
                disabled={why === "other" && !text.trim()}
                onClick={() =>
                  act("fail", undefined, {
                    reason: why,
                    note: text.trim() || undefined,
                  })
                }
              >
                Report failed delivery
              </button>
            </>
          )}
          {mode === "cancel" && (
            <>
              <label>
                Why is the order cancelled?
                <textarea
                  maxLength={500}
                  value={text}
                  onChange={(e) => setText(e.target.value)}
                />
              </label>
              <button
                className="danger"
                disabled={!text.trim()}
                onClick={() => act("cancel", undefined, { note: text.trim() })}
              >
                Cancel order
              </button>
            </>
          )}
          {lane === 3 && mode === "" && <p>Delivered.</p>}
          {lane > 0 && mode === "" && (
            <button onClick={() => act("revert")}>
              Move back to {lanes[lane - 1]}
            </button>
          )}
          {lane < 3 && mode === "" && (
            <button className="danger" onClick={() => setMode("cancel")}>
              Cancel order…
            </button>
          )}
          <button onClick={mode ? () => setMode("") : close}>
            {mode ? "Back" : "Close"}
          </button>
        </dialog>
      )}
    </>
  );
}
