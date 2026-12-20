export const roles = {
  manager: "Manager",
  operator: "Operator",
  courier: "Courier",
};
export type Store = { storeId: string; name: string; role: keyof typeof roles };
export type User = { email: string; items: Store[] };
export type Courier = {
  courierUserId: string;
  displayTitle: string;
  firstName: string | null;
  lastName: string | null;
};
export type Row = {
  routePosition?: number | null;
  id: string;
  orderNumber: string;
  status: string;
  source: string;
  createdAtUtc: string;
  total: string;
  currency: string;
  courierUserId: string | null;
  assignmentId: string | null;
};
export type Page = { items: Row[]; nextBefore: string | null };
export type Detail = Pick<Row, "assignmentId" | "courierUserId" | "source"> & {
  guestName?: string | null;
  guestPhone?: string | null;
  order: Omit<Row, "assignmentId" | "courierUserId" | "source"> & {
    storeId: string;
    storeName: string;
    paymentMethod: string;
    paymentStatus: string;
    customerNote: string | null;
    subtotal: string;
    depositTotal: string;
    items: {
      productName: string;
      brand: string;
      quantity: number;
      unitPrice: string;
      lineTotal: string;
    }[];
    address: Record<string, string | null>;
    history: {
      status: string;
      atUtc: string;
      reason?: string | null;
      note?: string | null;
    }[];
  };
};
export const labels: Record<string, string> = {
  pending: "New",
  confirmed: "Confirmed",
  preparing: "Preparing",
  outForDelivery: "Out for delivery",
  delivered: "Completed",
  cancelled: "Cancelled",
  rejected: "Rejected",
  deliveryFailed: "Delivery failed",
};
export const home = (s: Store) =>
  "/stores/" + s.storeId + (s.role === "courier" ? "/tasks" : "/orders");

export const payMethods: Record<string, string> = {
  cash: "Cash on delivery",
  cardOnDelivery: "Card on delivery",
  online: "Online (sandbox)",
};
export const payStatuses: Record<string, string> = {
  unpaid: "Unpaid",
  pending: "Awaiting payment",
  paid: "Paid",
  failed: "Payment failed",
  refunded: "Refunded",
};
export const reasons: Record<string, string> = {
  customerAbsent: "Customer not at the address",
  customerUnreachable: "Customer could not be reached",
  wrongAddress: "Wrong address",
  other: "Other",
  storeCancelled: "Cancelled by the store",
};
/** "10 kg" for a cylinder, "19 L" or "6 × 1 L" for water. */
export const size = (p: {
  unitVolumeMl?: number | null;
  unitWeightGrams?: number | null;
  packCount: number;
}) => {
  const one = p.unitWeightGrams
    ? p.unitWeightGrams / 1000 + " kg"
    : (p.unitVolumeMl ?? 0) >= 1000
      ? (p.unitVolumeMl ?? 0) / 1000 + " L"
      : p.unitVolumeMl + " ml";
  return p.packCount > 1 ? p.packCount + " × " + one : one;
};
export const payMethod = (m: string) => payMethods[m] ?? m;
export const payStatus = (s: string) => payStatuses[s] ?? s;
