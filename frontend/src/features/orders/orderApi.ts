import { apiBlob, apiRequest } from "../../api/client";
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
export type ReceptionItem = { id: string; type: string; description: string; quantity: number; condition: string; notes: string | null };
export type PhysicalCondition = { id: string; zone: string; condition: string; detail: string | null; recordedAt: string; x?: number | null; y?: number | null };
export type ReceptionAttachment = { id: string; name: string; mimeType: string; sizeBytes: number; checksum: string; category: string; description: string | null; uploadedAt: string; initial?: boolean };
export type ReceptionHistory = { statusCode: string; statusName: string; reason: string | null; occurredAt: string };
export type ReceptionHeader = {
  id: string; number: string; receivedAt: string; promisedAt: string | null; priority: string; channel: string; notes: string | null;
  statusCode: string; statusName: string; branchName: string; receivedByFirstName: string; receivedByLastName: string; customerFirstName: string; customerLastName: string;
  customerPhone: string | null; customerEmail: string | null; brandName: string; modelName: string | null;
  color: string | null; capacity: string | null; serialNumber: string | null; declaredFault: string;
  declaredHistory: string | null; accessories: string | null; lockPatternDeclared: boolean;
  diagnosticConsent: boolean; dataConsent: boolean; conditionsVersion: string; diagram?: EquipmentDiagram | null;
};
export type CheckResult = "BIEN" | "REGULAR" | "MALO" | "FUNCIONA" | "FALLA" | "NO_TESTEABLE";
export type Unlock = { type: "PATRON"; pattern: number[] } | { type: "CODIGO"; code: string };
export type WorkshopInspection = {
  checks: Record<string, CheckResult>;
  additionalInfo?: string;
  estimate: string | number | null;
  deposit: string | number | null;
};
export type InspectionDraft = WorkshopInspection & { unlock: Unlock | null; unlockConsent: boolean };
export type InspectionSummary = WorkshopInspection & { unlockType: Unlock["type"] | null };
export type ReceptionDetail = { inspection?: InspectionSummary; order: ReceptionHeader; receivedItems: ReceptionItem[]; physicalConditions: PhysicalCondition[]; attachments: ReceptionAttachment[]; statusHistory: ReceptionHistory[] };
export function deliverOrder(orderId: string, reason: string) {
  return apiRequest<Order>(`/orders/${encodeURIComponent(orderId)}/status`, {
    method: "PATCH", body: JSON.stringify({ statusCode: "ENTREGADA", reason })
  });
}
export function getOrderCatalog() { return apiRequest<OrderCatalog>("/orders/catalog"); }
export function listOrders(branchId: string, status?: string) {
  const params = new URLSearchParams({ branchId, limit: "100" });
  if (status) params.set("status", status);
  return apiRequest<Order[]>(`/orders?${params.toString()}`);
}
export function createOrder(input: CreateOrderInput, idempotencyKey: string) {
  return apiRequest<Order>("/orders", { method: "POST", headers: { "Idempotency-Key": idempotencyKey }, body: JSON.stringify(input) });
}
export function listCustomersForOrder() { return apiRequest<Customer[]>("/customers?limit=100"); }
export function listEquipmentForOrder() { return apiRequest<Equipment[]>("/equipment?limit=100"); }
export type EquipmentDiagram = "MOVIL" | "NOTEBOOK";
export type DeviceView = "FRENTE" | "DORSO" | "IZQUIERDO" | "DERECHO" | "SUPERIOR" | "INFERIOR";
export type Damage = "ROTO" | "RAYADO" | "GOLPEADO" | "FALTANTE" | "HUMEDAD";
export type DamageMark = { view: DeviceView; damage: Damage; x: number; y: number; note: string };
export type IntakeItem = Omit<ReceptionItem, "id">;
export type IntakeEvidence = { diagram: EquipmentDiagram; items: IntakeItem[]; marks: DamageMark[]; photos: File[]; inspection: InspectionDraft };

export function createCompleteReception(order: CreateOrderInput, evidence: IntakeEvidence, key: string) {
  const { photos, inspection, ...details } = evidence;
  const unlock = inspection.unlock;
  const provided = unlock?.type === "PATRON" ? unlock.pattern.length > 0 : !!unlock?.code.trim();
  const body = new FormData();
  body.append("data", new Blob([JSON.stringify({ order, ...details, inspection: {
    ...inspection, estimate: inspection.estimate || null, deposit: inspection.deposit || null,
    unlock: provided ? unlock : null,
  } })], { type: "application/json" }));
  for (const photo of photos) body.append("photos", photo);
  return apiRequest<Order>("/orders/reception", { method: "POST", headers: { "Idempotency-Key": key }, body });
}

export function addReceptionNote(orderId: string, text: string) {
  return apiRequest<void>(`/orders/${encodeURIComponent(orderId)}/reception/notes`, {
    method: "POST", body: JSON.stringify({ text }),
  });
}

export function getReceptionDetail(orderId: string) { return apiRequest<ReceptionDetail>(`/orders/${orderId}/reception`); }
export function addReceivedItem(orderId: string, input: { type: string; description: string; quantity: number; condition: string; notes?: string }) {
  return apiRequest<ReceptionItem>(`/orders/${orderId}/received-items`, { method: "POST", body: JSON.stringify(input) });
}
export function addPhysicalCondition(orderId: string, input: { zone: string; condition: string; detail?: string }) {
  return apiRequest<PhysicalCondition>(`/orders/${orderId}/physical-conditions`, { method: "POST", body: JSON.stringify(input) });
}
export function uploadReceptionAttachment(orderId: string, file: File, category = "FOTO", description = "") {
  const body = new FormData();
  body.append("file", file);
  body.append("category", category);
  if (description) body.append("description", description);
  return apiRequest<ReceptionAttachment>(`/orders/${orderId}/attachments`, { method: "POST", body });
}

export function downloadReceptionAttachment(orderId: string, fileId: string, signal?: AbortSignal) {
  return apiBlob(`/orders/${orderId}/attachments/${fileId}`, { signal });
}

export function getReceptionUnlock(orderId: string) {
  return apiRequest<Unlock>(`/orders/${encodeURIComponent(orderId)}/reception/unlock`, { cache: "no-store" });
}
