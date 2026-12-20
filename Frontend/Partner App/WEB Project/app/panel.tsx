"use client";
import { useEffect, useState } from "react";
import { call, date, messages, problem } from "./client";
import { home, roles, Store, User } from "./model";
import Orders from "./orders";
import Portal, { Activate } from "./portal";

import { Banner } from "./banner";
function Login({ notice }: { notice: string }) {
  const [visible, show] = useState(false),
    [busy, setBusy] = useState(false),
    [error, set] = useState(notice),
    [wait, tick] = useState(0);
  useEffect(() => {
    if (wait) {
      const timer = setTimeout(() => tick(wait - 1), 1000);
      return () => clearTimeout(timer);
    }
  }, [wait]);
  return (
    <main className="center">
      <section className="login box">
        <Banner title="Partner Portal" subtitle="Store workspace" />
        <form
          noValidate
          onSubmit={async (e) => {
            e.preventDefault();
            if (busy || wait) return;
            const invalid =
              e.currentTarget.querySelector<HTMLInputElement>("input:invalid");
            if (invalid) {
              set(
                invalid.name === "email"
                  ? "Enter a valid email address."
                  : "Enter your password.",
              );
              invalid.focus();
              return;
            }
            const data = new FormData(e.currentTarget);
            setBusy(true);
            set("");
            try {
              await call("login", Object.fromEntries(data));
              location.replace("/");
            } catch (e) {
              const p = problem(e);
              setBusy(false);
              tick(p.wait);
              set(p.wait ? "Too many sign-in attempts." : p.message);
            }
          }}
        >
          <h1>Sign in</h1>
          <label>
            Email
            <input
              type="email"
              name="email"
              autoComplete="username"
              required
              placeholder="Enter your email"
            />
          </label>
          <label htmlFor="password">Password</label>
          <div className="password">
            <input
              id="password"
              type={visible ? "text" : "password"}
              name="password"
              required
              autoComplete="current-password"
              placeholder="Enter your password"
            />
            <button
              type="button"
              aria-pressed={visible}
              onClick={() => show(!visible)}
            >
              {visible ? "Hide" : "Show"}
            </button>
          </div>
          {error && <p role="alert">{error}</p>}
          <button className="primary wide" disabled={busy || !!wait}>
            {busy
              ? "Signing in…"
              : wait
                ? "Try again in " + wait + "s"
                : "Sign in"}
          </button>
        </form>
      </section>
    </main>
  );
}
function Logout() {
  const [busy, set] = useState(false),
    [error, fail] = useState("");
  return (
    <>
      <button
        disabled={busy}
        onClick={async () => {
          set(true);
          try {
            const { revoked } = await call<{ revoked: boolean }>("logout");
            location.replace("/login" + (revoked ? "" : "?notice=revocation"));
          } catch {
            fail("Unable to sign out. Check your connection.");
            set(false);
          }
        }}
      >
        {busy ? "Signing out…" : "Sign out"}
      </button>
      {error && <p role="alert">{error}</p>}
    </>
  );
}
const landing = (s: Store) => home(s);
function Stores({ user, notice }: { user: User; notice: string }) {
  return (
    <main className="center">
      <section className="box stack">
        <b>PARTNER PORTAL</b>
        <h1>
          {user.items.length
            ? "Select a store"
            : "You have no active store memberships."}
        </h1>
        {notice && <p role="alert">{notice}</p>}
        {user.items.map((s) => (
          <a className="choice" key={s.storeId} href={landing(s)}>
            {s.name}
            <small>{roles[s.role]}</small>
          </a>
        ))}
        <div className="actions">
          <button onClick={() => location.reload()}>Refresh</button>
          <Logout />
        </div>
      </section>
    </main>
  );
}
function Account({ store, email }: { store: Store; email: string }) {
  return (
    <section className="box stack">
      <h1>My account</h1>
      <div>
        <small>Email</small>
        {email}
      </div>
      <div>
        <small>Store</small>
        {store.name}
      </div>
      <div>
        <small>Role</small>
        {roles[store.role]}
      </div>
      <div className="actions">
        <a className="button" href="/stores">
          Switch store
        </a>
        <Logout />
      </div>
    </section>
  );
}
export default function Panel({
  path,
  configured,
}: {
  path: string[];
  configured: boolean;
}) {
  const [user, set] = useState<User>(),
    [notice, warn] = useState(""),
    [error, fail] = useState(""),
    [login, show] = useState(false),
    [id, select] = useState("");
  const [route, branch, view, order] = path;
  useEffect(() => {
    if (route === "activate" || route === "reset") return;
    const abort = new AbortController();
    const query = new URLSearchParams(location.search);
    const info = query.get("notice") || "";
    if (Object.hasOwn(messages, info)) warn(messages[info]);
    const restore = (ev: PageTransitionEvent) => {
      if (ev.persisted) location.reload();
    };
    const hide = () => {
      document.body.hidden = true;
    };
    window.addEventListener("pagehide", hide);
    window.addEventListener("pageshow", restore);
    call<User>("session", {}, abort.signal)
      .then((u) => {
        if (abort.signal.aborted) return;
        const current =
          branch ||
          (route === "account"
            ? query.get("store") ||
              (u.items.length === 1 ? u.items[0].storeId : "")
            : "");
        if (route === "login" || !route) {
          location.replace(
            u.items.length === 1 ? landing(u.items[0]) : "/stores",
          );
          return;
        }
        if (current && !u.items.some((s) => s.storeId === current)) {
          location.replace("/stores?notice=partner_forbidden");
          return;
        }
        select(current);
        set(u);
      })
      .catch((e) => {
        if (abort.signal.aborted) return;
        const p = problem(e);
        if (p.code === "expired") {
          if (route === "login") show(true);
          else location.replace("/login" + (route ? "?notice=expired" : ""));
        } else fail(p.message);
      });
    return () => {
      abort.abort();
      window.removeEventListener("pagehide", hide);
      window.removeEventListener("pageshow", restore);
    };
  }, [branch, route]);
  if (route === "activate") return <Activate />;
  if (route === "reset") return <Activate reset />;
  if (login)
    return <Login notice={configured ? notice : messages.configuration} />;
  if (!user)
    return (
      <main className="center">
        <section className="stack box">
          <b>PARTNER PORTAL</b>
          {error ? (
            <>
              <p role="alert">{error}</p>
              <button onClick={() => location.reload()}>Try again</button>
              <Logout />
            </>
          ) : (
            <span role="status">Checking your session…</span>
          )}
        </section>
      </main>
    );
  const store = user.items.find((s) => s.storeId === id);
  if (!store) return <Stores user={user} notice={notice} />;
  const account = route === "account",
    courier = store.role === "courier",
    title = courier ? "My deliveries" : "Orders";
  if (!courier && !account && route === "stores" && !order)
    return (
      <Portal store={store} email={user.email} view={view || "overview"} />
    );
  if (
    !account &&
    (route !== "stores" ||
      view !== (courier ? "tasks" : "orders") ||
      path.length > 4 ||
      (order && !/^[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}$/i.test(order)))
  )
    return <Stores user={user} notice={messages.partner_forbidden} />;
  if (!courier)
    return (
      <Portal
        store={store}
        email={user.email}
        view={account ? "account" : "orders"}
      >
        {account ? (
          <Account store={store} email={user.email} />
        ) : (
          <Orders store={store} id={order} />
        )}
      </Portal>
    );
  return (
    <div className={"shell " + (courier ? "courier" : "")}>
      <aside>
        <b>PARTNER PORTAL</b>
        <small>{store.name}</small>
        <small>OPERATIONS</small>
        <nav>
          <a aria-current={!account ? "page" : undefined} href={home(store)}>
            {title}
          </a>
          <a
            aria-current={account ? "page" : undefined}
            href={"/account?store=" + id}
          >
            My account
          </a>
        </nav>
        <a className="sidebarAccount" href={"/account?store=" + id}>
          <small>{roles[store.role]} account</small>
          <span>{user.email}</span>
        </a>
      </aside>
      <div className="workspace">
        <header>
          <a href="/stores" title="Switch store">
            {store.name} ▾
          </a>
          <span className="tag green">{roles[store.role]}</span>
          <time>{date(new Date().toISOString(), true)}</time>
        </header>
        <main>
          {account ? (
            <Account store={store} email={user.email} />
          ) : (
            <Orders store={store} id={order} />
          )}
        </main>
      </div>
    </div>
  );
}
