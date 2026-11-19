import { apiRequest } from "../../api/client";
import type { Customer } from "../customers/customerApi";
import type { Equipment } from "../equipment/equipmentApi";
export type Branch = { id: string; code: string; name: string; timeZone: string };
export type OrderStatus = { id: string; code: string; name: string; finalState: boolean };
export type OrderCatalog = { branches: Branch[]; statuses: OrderStatus[] };
export type Order = { id: string; number: string; year: number; sequence: number; branchId: string; customerId: string; equipmentId: string; statusId: string; statusCode: string; priority: string; intakeChannel: string; receivedAt: string; promisedAt: string | null; notes: string | null };
export type CreateOrderInput = {
  branchId: string; customerId: string; equipmentId: string; initialStatusId: string;
  priority: string; intakeChannel: string; promisedAt: string | null; declaredFault: string;
  declaredHistory: string; accessories: string; lockPatternDeclared: boolean;
  diagnosticConsent: boolean; dataConsent: boolean; conditionsVersion: string; generalNotes: string;
};
export function getOrderCatalog() { return apiRequest<OrderCatalog>("/orders/catalog"); }
export function listOrders(branchId: string, status?: string) {
  const params = new URLSearchParams({ branchId, limit: "100" });
  if (status) params.set("status", status);
  return apiRequest<Order[]>(`/orders?${params.toString()}`);
}
export function createOrder(input: CreateOrderInput) {
  return apiRequest<Order>("/orders", { method: "POST", body: JSON.stringify(input) });
}
export function listCustomersForOrder() { return apiRequest<Customer[]>("/customers?limit=100"); }
export function listEquipmentForOrder() { return apiRequest<Equipment[]>("/equipment?limit=100"); }
