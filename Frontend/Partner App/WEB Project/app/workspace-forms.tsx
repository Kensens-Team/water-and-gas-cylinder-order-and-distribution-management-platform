import { useState, FormEvent } from "react";
import {
  Product,
  Workspace,
  Save,
  active,
  staffName,
  amount,
} from "./workspace";
type Props = { data: Workspace; save: Save };
export function Editor({
  data,
  save,
  kind,
  selected,
}: Props & { kind: string; selected?: Product }) {
  const manual = kind === "manual",
    stock = kind === "stock";
  const products = data.products.filter((p) => !manual || p.isForSale);
  const [id, pick] = useState(selected?.id || products[0]?.id),
    [qty, count] = useState(1),
    [category, setCategory] = useState("water");
  const gas = category === "gas_cylinder";
  const [requestId] = useState(() => crypto.randomUUID());
  const p = products.find((x) => x.id === id);
  function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const v = Object.fromEntries(new FormData(e.currentTarget));
    if (manual && p)
      return save(kind, {
        ...v,
        quantity: qty,
        productId: id,
        requestId,
        price: p.priceTry,
      });
    if (stock)
      return save(kind, {
        productId: id,
        requestId,
        full: Number(v.full),
        empty: Number(v.empty),
        threshold: Number(v.threshold),
      });
    if (kind === "product") {
      const { weight, ...rest } = v;
      return save(kind, {
        ...rest,
        productId: selected?.id,
        price: Number(v.price),
        volume: gas ? 0 : Number(v.volume || 0),
        // The API stores cylinder weight in grams.
        weight: gas ? Math.round(Number(weight || 0) * 1000) : 0,
        pack: gas ? 1 : Number(v.pack || 0),
        active: v.active === "on",
      });
    }
    return save(kind, v);
  }
  const select = (
    <label>
      Product
      <select value={id} onChange={(e) => pick(e.target.value)} required>
        {products.map((x) => (
          <option key={x.id} value={x.id}>
            {x.name}
          </option>
        ))}
      </select>
    </label>
  );
  if (manual)
    return (
      <form className="pair" onSubmit={submit}>
        <section className="surface">
          <h2>Customer and delivery</h2>
          <label>
            Customer name
            <input required maxLength={100} name="name" />
          </label>
          <label>
            Phone
            <input
              placeholder="+90…"
              pattern="[+][1-9][0-9]{6,14}"
              required
              name="phone"
            />
          </label>
          <label>
            Delivery address
            <input required maxLength={300} name="address" />
          </label>
          <label>
            Service area
            <select required name="area">
              {data.areas.map((a) => (
                <option key={a.id} value={a.id}>
                  {a.name}
                </option>
              ))}
            </select>
          </label>
          <label>
            Delivery note
            <input name="note" maxLength={500} />
          </label>
          <label>
            Payment method
            <select name="method" defaultValue="cash">
              <option value="cash">Cash on delivery</option>
              <option value="cardOnDelivery">Card on delivery</option>
            </select>
          </label>
        </section>
        <section className="surface">
          <h2>Order summary</h2>
          {select}
          <label>
            Units
            <input
              required
              type="number"
              min={1}
              max={999}
              value={qty || ""}
              onChange={(e) => count(Number(e.target.value))}
            />
          </label>
          {p && (
            <>
              <p>
                {qty} units × {amount(p.priceTry)}
              </p>
              <h2>
                Total &nbsp;{" "}
                {amount((Math.round(p.priceTry * 100) * qty) / 100)}
              </h2>
            </>
          )}
          {!data.isOpen ? (
            <p>Store closed. Check order acceptance and opening hours.</p>
          ) : !p ? (
            <p>No active products.</p>
          ) : null}
          <button
            className="primary"
            disabled={!data.isOpen || !p || !data.areas.length}
          >
            Create order
          </button>
        </section>
      </form>
    );
  return (
    <form onSubmit={submit}>
      <h2>
        {stock
          ? "Stock movement"
          : kind === "product"
            ? selected?.name || "Add product"
            : kind === "invite"
              ? "Invite staff"
              : "Create ticket"}
      </h2>
      {stock ? (
        <>
          {select}
          <div key={id}>
            <label>
              Full change (+/−)
              <input type="number" required name="full" defaultValue="0" />
            </label>
            <label>
              Empty change (+/−)
              <input type="number" required name="empty" defaultValue="0" />
            </label>
            <label>
              Low stock threshold
              <input
                type="number"
                min={0}
                required
                name="threshold"
                defaultValue={p?.stock?.threshold ?? 0}
              />
            </label>
          </div>
        </>
      ) : kind === "product" ? (
        <>
          {!selected && (
            <>
              <label>
                Category
                <select
                  name="category"
                  value={category}
                  onChange={(e) => setCategory(e.target.value)}
                >
                  <option value="water">Water</option>
                  <option value="gas_cylinder">Gas cylinder</option>
                </select>
              </label>
              <label>
                Product name
                <input name="name" required maxLength={160} />
              </label>
              <label>
                Brand
                <input name="brand" required maxLength={100} />
              </label>
              {gas ? (
                <label>
                  Weight (kg)
                  <input
                    type="number"
                    min={0.1}
                    step={0.1}
                    name="weight"
                    required
                  />
                </label>
              ) : (
                <>
                  <label>
                    Volume per unit (ml)
                    <input type="number" min={1} name="volume" required />
                  </label>
                  <label>
                    Pack count
                    <input
                      type="number"
                      min={1}
                      name="pack"
                      defaultValue="1"
                      required
                    />
                  </label>
                </>
              )}
            </>
          )}
          <label>
            Price (TRY)
            <input
              name="price"
              type="number"
              step=".01"
              min=".01"
              required
              defaultValue={selected?.priceTry}
            />
          </label>
          <label>
            <input
              type="checkbox"
              name="active"
              defaultChecked={selected?.isForSale ?? true}
            />{" "}
            Active
          </label>
        </>
      ) : kind === "invite" ? (
        <>
          <label>
            Email
            <input type="email" name="email" required />
          </label>
          <label>
            Role
            <select name="role">
              <option value="courier">Courier</option>
              <option value="operator">Operator</option>
            </select>
          </label>
          <p>
            A one-time link will be generated. Share it privately with the
            intended employee.
          </p>
        </>
      ) : (
        <>
          <label>
            Subject
            <input required name="name" maxLength={250} />
          </label>
          <label>
            Priority
            <select name="priority">
              <option>Normal</option>
              <option>High</option>
            </select>
          </label>
        </>
      )}
      <button className="primary" disabled={stock && !p}>
        Save
      </button>
    </form>
  );
}
const clock = (n: number) =>
  String(Math.floor(n / 60)).padStart(2, "0") +
  ":" +
  String(n % 60).padStart(2, "0");
const minute = (t: string) => Number(t.slice(0, 2)) * 60 + Number(t.slice(3));
export function Settings({ data, save, storeId }: Props & { storeId: string }) {
  const paused =
    data.pausedUntilUtc && Date.parse(data.pausedUntilUtc) > Date.now();
  const [hours, set] = useState(() =>
      data.hours.map((h) => ({ ...h, uid: crypto.randomUUID() })),
    ),
    [areas, choose] = useState(data.areas.map((a) => a.id));
  function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const fields = new FormData(e.currentTarget);
    save("settings", {
      name: fields.get("name"),
      phone: fields.get("phone"),
      hours: hours.map((h, i) => ({
        storeId,
        isoWeekday: h.isoWeekday,
        startMinute: minute(String(fields.get("startMinute" + i))),
        endMinute: minute(String(fields.get("endMinute" + i))),
      })),
      areas,
    });
  }
  return (
    <div className="pair">
      <form className="surface" onSubmit={submit}>
        <h2>General information</h2>
        <label>
          Store name
          <input
            name="name"
            required
            maxLength={160}
            defaultValue={data.name}
          />
        </label>
        <label>
          Phone
          <input required name="phone" defaultValue={data.phoneNumber} />
        </label>
        <details>
          <summary>
            Business hours
            <span>
              {hours.length
                ? hours
                    .map(
                      (h) =>
                        ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"][
                          h.isoWeekday - 1
                        ] +
                        " " +
                        clock(h.startMinute) +
                        "–" +
                        clock(h.endMinute),
                    )
                    .join(", ")
                : "Closed"}
            </span>
          </summary>
          {["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"].map((day, i) => (
            <div className="hour" key={day}>
              <strong>{day}</strong>
              <div>
                {hours
                  .filter((h) => h.isoWeekday === i + 1)
                  .map((h) => (
                    <div key={h.uid}>
                      {(["startMinute", "endMinute"] as const).map((key) => (
                        <input
                          aria-label={day + " " + key}
                          key={key}
                          pattern="([01][0-9]|2[0-3]):[0-5][0-9]|24:00"
                          required
                          defaultValue={clock(h[key])}
                          name={key + hours.indexOf(h)}
                        />
                      ))}
                      <button
                        type="button"
                        onClick={() => set(hours.filter((a) => a !== h))}
                      >
                        Remove
                      </button>
                    </div>
                  ))}
              </div>
              <button
                type="button"
                onClick={() =>
                  set([
                    ...hours,
                    {
                      uid: crypto.randomUUID(),
                      isoWeekday: i + 1,
                      startMinute: 540,
                      endMinute: 1080,
                    },
                  ])
                }
              >
                +
              </button>
            </div>
          ))}
        </details>
        <details>
          <summary>
            Service areas
            <span>
              {data.locations
                .filter((a) => areas.includes(a.id))
                .map((a) => a.name)
                .join(", ") || "Select areas"}
            </span>
          </summary>
          {data.locations.map((a) => (
            <label key={a.id}>
              <input
                type="checkbox"
                checked={areas.includes(a.id)}
                onChange={(e) =>
                  choose(
                    e.target.checked
                      ? [...areas, a.id]
                      : areas.filter((id) => id !== a.id),
                  )
                }
              />
              {a.name} {data.locations.find((x) => x.id === a.parentId)?.name}
            </label>
          ))}
        </details>
        <button className="primary">Save changes</button>
      </form>
      <section className="surface">
        <h2>Order acceptance</h2>
        <strong className={"availability " + (data.isOpen ? "on" : "")}>
          {paused ? "Paused" : data.isOpen ? "Accepting orders" : "Closed"}
        </strong>
        <p>Temporarily pause incoming orders for one hour.</p>
        <button onClick={() => save("pause", { minutes: paused ? 0 : 60 })}>
          {paused ? "Resume orders" : "Pause orders"}
        </button>
      </section>
    </div>
  );
}
export function RoutePlan({
  data,
  driver,
  pick,
  save,
}: Props & { driver: string; pick: (v: string) => void }) {
  const [list, sort] = useState(() =>
    data.orders
      .filter((o) => driver && o.courierUserId === driver && active(o))
      .sort(
        (a, b) => (a.routePosition ?? Infinity) - (b.routePosition ?? Infinity),
      ),
  );
  return (
    <section className="surface" id="plan">
      <h2>Delivery sequence</h2>
      <select
        aria-label="Plan for courier"
        value={driver}
        onChange={(e) => pick(e.target.value)}
      >
        <option value="">Select courier</option>
        {data.staff
          .filter((s) => s.role === "courier" && s.isActive)
          .map((s) => (
            <option key={s.userId} value={s.userId}>
              {staffName(s)}
            </option>
          ))}
      </select>
      {list.map((o, i) => (
        <div key={o.id} className="line">
          <span>
            {i + 1} &nbsp; {o.area} · #{o.orderNumber}
          </span>
          <button
            disabled={!i}
            onClick={() => {
              const copy = [...list];
              copy.splice(i, 1);
              copy.splice(i - 1, 0, o);
              sort(copy);
            }}
          >
            Move up
          </button>
        </div>
      ))}
      <button
        className="primary"
        disabled={!list.length}
        onClick={() =>
          save("route", { courier: driver, orders: list.map((o) => o.id) })
        }
      >
        Confirm route
      </button>
    </section>
  );
}
