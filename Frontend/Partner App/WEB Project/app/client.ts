export const messages: Record<string, string> = {
  invalid_invite: "This invitation is invalid or expired.",
  invalid_balance: "Stock cannot fall below zero.",
  invalid_hours: "Check the opening hours for overlapping intervals.",
  invalid_area: "Choose an active service area.",
  account_exists: "This email already has a Partner account.",
  store_closed: "This store is currently closed.",
  quote_changed: "The price changed. Refresh the catalog.",
  already_recorded: "This movement has already been saved.",
  idempotency_conflict: "This order was already submitted. Refresh the list.",
  invalid_login: "Check your email and password.",
  invalid_request: "Check the details you entered.",
  invalid_credentials: "Incorrect email or password.",
  configuration:
    "The server configuration is incomplete. Contact your administrator.",
  gateway: "The API gateway denied access.",
  expired: "Your session has expired. Sign in again.",
  partner_forbidden: "You do not have permission to do this.",
  invalid_courier: "This courier is no longer available.",
  assignment_changed: "The courier assignment has changed.",
  already_assigned: "This courier is already assigned.",
  order_not_found: "This order is no longer available.",
  invalid_transition: "The order status has changed.",
  status_changed: "The order status has changed.",
  payment_required:
    "Online payment is not completed yet. Wait for the customer to pay.",
  courier_required: "Choose a courier first.",
  invalid_reason: "Choose a reason and add a note.",
  invalid_reset: "This reset link is invalid or expired.",
  invalid_page: "The list has been reset to the first page.",
  network: "Unable to connect. Check your internet connection.",
  origin: "We could not verify this request. Refresh the page.",
  uncertain:
    "The action could not be confirmed. Check the latest order details.",
  revocation:
    "You signed out on this device. We could not confirm that the server session ended.",
};
export class Problem extends Error {
  constructor(
    public code: string,
    public wait = 0,
    public uncertain = false,
  ) {
    super(
      wait
        ? "Try again in " + wait + " seconds."
        : Object.hasOwn(messages, code)
          ? messages[code]
          : messages.network,
    );
  }
}
export function problem(e: unknown) {
  return e instanceof Problem ? e : new Problem("network", 0, true);
}
export async function call<T>(
  op: string,
  args: object = {},
  signal?: AbortSignal,
): Promise<T> {
  const r = await fetch("/api/partner", {
    method: "POST",
    headers: { "Content-Type": "application/json", "X-Partner-Request": "1" },
    body: JSON.stringify({ op, ...args }),
    cache: "no-store",
    signal,
  });
  const data = await r.json();
  if (!r.ok)
    throw new Problem(
      data.error,
      data.wait,
      r.status >= 500 && !["configuration", "gateway"].includes(data.error),
    );
  return data;
}
export function date(iso: string, day = false) {
  return new Intl.DateTimeFormat("en-GB", {
    timeZone: "Europe/Nicosia",
    dateStyle: day ? "long" : "short",
    timeStyle: day ? undefined : "short",
  }).format(new Date(iso));
}
export function money(value: string, currency = "TRY") {
  return new Intl.NumberFormat("en-GB", {
    style: "currency",
    currency,
    currencyDisplay: "narrowSymbol",
  }).format(value as `${number}`);
}
