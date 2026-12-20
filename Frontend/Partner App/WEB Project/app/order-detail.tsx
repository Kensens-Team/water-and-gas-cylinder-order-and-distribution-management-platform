import { useState } from "react";
import {
  Courier,
  Detail,
  labels,
  payMethod,
  payStatus,
  reasons,
} from "./model";
import { date, money } from "./client";
export function Status({ status }: { status: string }) {
  return (
    <span
      className={
        "tag " +
        (["outForDelivery", "delivered"].includes(status)
          ? "green"
          : ["confirmed", "preparing", "pending"].includes(status)
            ? "amber"
            : "")
      }
    >
      {Object.hasOwn(labels, status) ? labels[status] : "Updating status"}
    </span>
  );
}
type Props = {
  detail: Detail;
  courier: boolean;
  busy: boolean;
  drivers?: Courier[];
  run: (op?: string, body?: object) => Promise<void>;
  close: () => void;
};
function Picker({ detail, drivers, busy, run, close }: Props) {
  return (
    <section className="stack">
      <h3>Select a courier</h3>
      {drivers?.length ? (
        drivers.map((d) => (
          <button
            key={d.courierUserId}
            disabled={busy || d.courierUserId === detail.courierUserId}
            onClick={() =>
              run("assign", {
                courierUserId: d.courierUserId,
                expectedAssignmentId: detail.assignmentId ?? undefined,
              })
            }
          >
            {[
              d.firstName,
              d.lastName,
              d.displayTitle === "Kurye" ? "Courier" : d.displayTitle,
            ]
              .filter(Boolean)
              .join(" ")}{" "}
            · {d.courierUserId.slice(0, 6)}
            {d.courierUserId === detail.courierUserId ? " (assigned)" : ""}
          </button>
        ))
      ) : (
        <p>No couriers available.</p>
      )}
      <div className="actions">
        <button disabled={busy} onClick={() => run("couriers")}>
          Refresh
        </button>
        <button disabled={busy} onClick={close}>
          Cancel
        </button>
      </div>
    </section>
  );
}
export function OrderDetail(props: Props) {
  const { detail, courier, drivers, busy, run } = props;
  const { order: o, assignmentId } = detail,
    a = o.address;
  const [confirm, ask] = useState(false);
  const ready = ["confirmed", "preparing"].includes(o.status),
    dispatch = o.status === "outForDelivery";
  const price = (v: string) => money(v, o.currency);
  return (
    <article className="stack">
      <div className="line">
        <h2>#{o.orderNumber}</h2>
        <Status status={o.status} />
      </div>
      <small>
        {date(o.createdAtUtc)} ·{" "}
        {assignmentId ? "Courier assigned" : "No courier assigned"}
      </small>
      <section>
        {detail.guestName && (
          <p>
            {detail.guestName} ·{" "}
            <a href={"tel:" + detail.guestPhone}>{detail.guestPhone}</a>
          </p>
        )}
        <h3>{a.name || "Delivery address"}</h3>
        {[
          a.streetAddress,
          a.buildingNumber && "No " + a.buildingNumber,
          a.floor && "Floor " + a.floor,
          a.apartment && "Apartment " + a.apartment,
        ]
          .filter(Boolean)
          .join(" · ")}
        <p>
          {[a.neighborhoodName, a.subdistrictName, a.districtName]
            .filter(Boolean)
            .join(", ")}
        </p>
        {a.addressDetails && <p>{a.addressDetails}</p>}
        {o.customerNote && (
          <p>
            <strong>Order note</strong> {o.customerNote}
          </p>
        )}
      </section>
      <section>
        <h3>Items</h3>
        {o.items.map((item, i) => (
          <div className="line item" key={i}>
            <div>
              {item.quantity} × {item.productName}
              <small>
                {item.brand} · {price(item.unitPrice)}
              </small>
            </div>
            {price(item.lineTotal)}
          </div>
        ))}
        <div className="line">
          Subtotal<span>{price(o.subtotal)}</span>
        </div>
        <div className="line">
          Deposit<span>{price(o.depositTotal)}</span>
        </div>
        <strong className="line">
          Total<span>{price(o.total)}</span>
        </strong>
      </section>
      <section>
        <h3>Payment</h3>
        {payMethod(o.paymentMethod)} · {payStatus(o.paymentStatus)}
      </section>
      <section>
        <h3>Status history</h3>
        {o.history.map((h, i) => (
          <div key={i} className="line">
            <Status status={h.status} />
            <small>
              {date(h.atUtc)}
              {h.reason && " · " + (reasons[h.reason] ?? h.reason)}
              {h.note && " · " + h.note}
            </small>
          </div>
        ))}
      </section>
      {drivers ? (
        <Picker {...props} />
      ) : (
        <div className="bottom">
          {!courier && o.status === "pending" && (
            <button disabled={busy} onClick={() => run("accept")}>
              Accept order
            </button>
          )}
          {!courier && ready && (
            <button disabled={busy} onClick={() => run("couriers")}>
              {assignmentId ? "Change courier" : "Assign courier"}
            </button>
          )}
          {courier &&
            (ready || dispatch) &&
            (!assignmentId ? (
              <button disabled={busy} onClick={() => run()}>
                Assignment missing · Refresh
              </button>
            ) : ready ? (
              <button
                disabled={busy}
                onClick={() => run("dispatch", { assignmentId })}
              >
                Start delivery
              </button>
            ) : confirm ? (
              <div role="group">
                <p>Did you deliver order #{o.orderNumber}?</p>
                <div className="actions">
                  <button disabled={busy} onClick={() => ask(false)}>
                    Cancel
                  </button>
                  <button
                    disabled={busy}
                    className="primary"
                    onClick={() => {
                      ask(false);
                      run("deliver", { assignmentId });
                    }}
                  >
                    Yes, I delivered it
                  </button>
                </div>
              </div>
            ) : (
              <button disabled={busy} onClick={() => ask(true)}>
                Mark as delivered
              </button>
            ))}
        </div>
      )}
    </article>
  );
}
