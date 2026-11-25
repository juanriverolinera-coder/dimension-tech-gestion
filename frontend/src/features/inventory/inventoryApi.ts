import { apiRequest } from "../../api/client";
import type { Order } from "../orders/orderApi";
export type InventoryBranch = { id: string; code: string; name: string };
export type Product = { id: string; sku: string; name: string; type: string; unit: string; salePrice: number | null; currency: string | null; minimumStock: number };
export type Warehouse = { id: string; code: string; name: string; type: string };
export type InventoryCatalog = { branchId: string; warehouses: Warehouse[]; products: Product[] };
export type Stock = { physical: number; reserved: number; blocked: number; available: number; version: number };
export type Reservation = { id: string; productId: string; warehouseId: string; orderId: string; interventionId: string | null; quantity: number; state: string; idempotencyKey: string };
export type ReservationSummary = { id: string; productId: string; warehouseId: string; orderId: string; interventionId: string | null; quantity: number; consumedQuantity: number; withdrawnQuantity: number; custodyPendingQuantity: number; returnedQuantity: number; quarantineQuantity: number; remainingQuantity: number; releasedQuantity: number; state: string; idempotencyKey: string };
export type InventoryCustody = { id: string; reservationId: string; orderId: string; interventionId: string; productId: string; sku: string; productName: string; warehouseId: string; originLocationId: string; withdrawnQuantity: number; pendingQuantity: number; consumedQuantity: number; returnedQuantity: number; quarantineQuantity: number; state: string; withdrawnBy: string; withdrawnAt: string; reason: string };
export type Movement = { id: string; productId: string; warehouseId: string; orderId: string | null; interventionId: string | null; quantity: number; direction: string; idempotencyKey: string };
export type QuarantineItem = { id: string; returnType: string; productId: string; sku: string; productName: string; quantity: number; reason: string; state: string; createdAt: string; quarantineWarehouseId: string; evaluationNotes: string | null };
export type SupplierReceiptOrigin = { receiptDetailId: string; productId: string; sku: string; productName: string; supplierId: string; supplierCode: string; branchId: string; receiptNumber: string; acceptedQuantity: number; committedQuantity: number; remainingQuantity: number };
export type InventoryLocation = { id: string; qrPayload: string; locationCode: string; locationName: string; state: string; zone: string; branchId: string; branchCode: string; branchName: string; warehouseId: string; warehouseCode: string; warehouseName: string; productId: string; sku: string; productName: string; physical: number; reserved: number; blocked: number; available: number };
export const listQuarantine = (branchId: string) => apiRequest<QuarantineItem[]>(`/inventory/quarantine?branchId=${encodeURIComponent(branchId)}`);
export const supplierReceiptOrigins = (branchId: string) =>
  apiRequest<SupplierReceiptOrigin[]>(`/inventory/supplier-receipt-origins?branchId=${encodeURIComponent(branchId)}`);
export const quarantineSupplierStock = (productId: string, warehouseId: string, receiptDetailId: string, quantity: number, reason: string) =>
  apiRequest<QuarantineItem>("/inventory/quarantine/supplier-stock", { method: "POST", body: JSON.stringify({ productId, warehouseId, receiptDetailId, quantity, reason, idempotencyKey: crypto.randomUUID() }) });
export const evaluateQuarantine = (returnId: string, observations: string) =>
  apiRequest<{ returnId: string; state: string; evaluatedAt: string }>(`/inventory/quarantine/${returnId}/evaluate`, { method: "POST", body: JSON.stringify({ observations }) });
export const writeOffQuarantine = (returnId: string, reason: string) =>
  apiRequest<{ returnId: string; productId: string; quarantineWarehouseId: string; quantity: number; movementId: string; writtenOffAt: string }>(`/inventory/quarantine/${returnId}/write-off`, { method: "POST", body: JSON.stringify({ reason }) });
export const linkWorkshopQuarantineToSupplierReceipt = (returnId: string, receiptDetailId: string, reason: string) =>
  apiRequest<QuarantineItem>(`/inventory/quarantine/${returnId}/link-supplier-receipt`, {
    method: "POST", body: JSON.stringify({ receiptDetailId, reason })
  });
export const releaseQuarantine = (returnId: string, destinationWarehouseId: string, reason: string) =>
  apiRequest<{ returnId: string; productId: string; quarantineWarehouseId: string; destinationWarehouseId: string; quantity: number; resolution: string; resolvedAt: string }>(`/inventory/quarantine/${returnId}/release`, { method: "POST", body: JSON.stringify({ destinationWarehouseId, reason }) });
export const inventoryBranches = () => apiRequest<InventoryBranch[]>("/inventory/branches");
export const inventoryCatalog = (branchId: string) => apiRequest<InventoryCatalog>(`/inventory/catalog?branchId=${encodeURIComponent(branchId)}`);
export const inventoryLocations = (branchId: string) => apiRequest<InventoryLocation[]>(`/inventory/locations?branchId=${encodeURIComponent(branchId)}`);
export const createInventoryLocation = (warehouseId: string, productId: string, code: string, name: string) =>
  apiRequest<InventoryLocation>("/inventory/locations", { method: "POST", body: JSON.stringify({ warehouseId, productId, code, name }) });
export const resolveInventoryLocationQr = (qrPayload: string) =>
  apiRequest<InventoryLocation>("/inventory/locations/resolve-qr", { method: "POST", body: JSON.stringify({ qrPayload }) });
export const getStock = (productId: string, warehouseId: string) => apiRequest<Stock>(`/inventory/stock?productId=${productId}&warehouseId=${warehouseId}`);
export const ordersForInventory = (branchId: string) => apiRequest<Order[]>(`/orders?branchId=${branchId}&limit=100`);
export const adjustStock = (productId: string, warehouseId: string, quantity: number, direction: string, reason: string) =>
  apiRequest<Movement>("/inventory/adjustments", { method: "POST", body: JSON.stringify({ productId, warehouseId, quantity, direction, reason, idempotencyKey: crypto.randomUUID() }) });
export const reservationsForOrder = (orderId: string) => apiRequest<ReservationSummary[]>(`/inventory/orders/${orderId}/reservations`);
export const custodiesForOrder = (orderId: string) => apiRequest<InventoryCustody[]>(`/inventory/orders/${orderId}/custodies`);
export const withdrawReservation = (reservationId: string, interventionId: string, quantity: number, reason: string) =>
  apiRequest<InventoryCustody>(`/inventory/reservations/${reservationId}/withdraw`, { method: "POST", body: JSON.stringify({ interventionId, quantity, reason, idempotencyKey: crypto.randomUUID() }) });
export const resolveCustody = (custodyId: string, action: "CONSUMIR" | "DEVOLVER" | "CUARENTENA", quantity: number, reason: string) =>
  apiRequest<InventoryCustody>(`/inventory/custodies/${custodyId}/resolve`, { method: "POST", body: JSON.stringify({ action, quantity, reason, idempotencyKey: crypto.randomUUID() }) });
export const reserveStock = (productId: string, warehouseId: string, orderId: string, quantity: number, interventionId: string) =>
  apiRequest<Reservation>("/inventory/reservations", { method: "POST", body: JSON.stringify({ productId, warehouseId, orderId, interventionId, quantity, expiresAt: null, idempotencyKey: crypto.randomUUID() }) });
export const releaseReservation = (reservationId: string, reason: string) =>
  apiRequest<void>(`/inventory/reservations/${reservationId}/release`, { method: "POST", body: JSON.stringify({ reason }) });
