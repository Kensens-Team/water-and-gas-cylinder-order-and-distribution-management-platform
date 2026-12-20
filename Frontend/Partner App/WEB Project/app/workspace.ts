import type { Row } from "./model";
export type Ticket = {
  id: number;
  subject: string;
  priority: string;
  status: string;
};
export type Product = {
  id: string;
  name: string;
  brand: string;
  imagePng?: string | null;
  category: string;
  priceTry: number;
  packCount: number;
  unitVolumeMl: number | null;
  unitWeightGrams?: number | null;
  isForSale: boolean;
  stock: null | { full: number; empty: number; threshold: number };
};
export type Entry = Row & {
  customer: string;
  customerKey: string;
  phoneLast4?: string | null;
  area: string;
  items: { productName: string; quantity: number }[];
  method: string;
  paymentStatus: string;
  reason?: string | null;
  reasonNote?: string | null;
};
export type Staff = {
  userId: string;
  firstName: string | null;
  lastName: string | null;
  displayTitle: string;
  email: string | null;
  role: string;
  isActive: boolean;
};
export type Hour = {
  isoWeekday: number;
  startMinute: number;
  endMinute: number;
};
type Area = { id: string; name: string; parentId?: string };
export type Workspace = {
  orders: Entry[];
  staff: Staff[];
  products: Product[];
  tickets: Ticket[];
  invites: { role: string; email: string }[];
  areas: Area[];
  locations: Area[];
  hours: Hour[];
  name: string;
  phoneNumber: string;
  isOpen: boolean;
  pausedUntilUtc: string | null;
};
export const staffName = (s: Staff) =>
  [s.firstName, s.lastName].filter(Boolean).join(" ") ||
  s.email?.split("@")[0] ||
  s.displayTitle;
export const pages: Record<string, [string, string]> = {
  overview: ["Overview", "Your daily operations at a glance."],
  table: ["Orders", "Manage orders from all channels."],
  orders: ["Orders", "Track orders by stage."],
  kanban: ["Orders", "Track orders by stage."],
  manual: ["Manual order", "Add phone orders to the operations queue."],
  deliveries: ["Deliveries", "Manage courier tasks and delivery sequence."],
  products: [
    "Products",
    "Manage product variants, prices and deposit options.",
  ],
  inventory: ["Inventory", "Track full and empty container inventory."],
  customers: ["Customers", "View customers and order history."],
  staff: ["Staff", "Staff invitations and role-based access."],
  finance: ["Finance", "Monitor collections and payment status."],
  reports: ["Reports", "Compare sales and delivery performance."],
  support: ["Support", "Contact platform support and track requests."],
  settings: [
    "Store Settings",
    "Business hours, service areas and order acceptance.",
  ],
};
export type Save = (action: string, body: object) => Promise<void>;
export const day = (time: string | number) =>
  new Intl.DateTimeFormat("sv-SE", { timeZone: "Europe/Nicosia" }).format(
    new Date(time),
  );
export const amount = (n: number | string) =>
  new Intl.NumberFormat("en-US", {
    style: "currency",
    currency: "TRY",
    currencyDisplay: "narrowSymbol",
    minimumFractionDigits: 0,
    maximumFractionDigits: 2,
  }).format(Number(n));
export const total = (a: Entry[]) =>
  a.reduce((n, r) => n + Math.round(Number(r.total) * 100), 0) / 100;
export const customer = (o: Entry) =>
  o.customer ||
  (o.phoneLast4
    ? "Customer ··· " + o.phoneLast4
    : "Customer #" + o.customerKey.slice(0, 6));
export const items = (o: Entry) =>
  o.items.map((i) => i.quantity + " × " + i.productName).join(", ");
export const active = (o: Entry) =>
  ["confirmed", "preparing", "outForDelivery"].includes(o.status);
