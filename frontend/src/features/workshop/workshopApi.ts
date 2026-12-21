import { apiRequest } from "../../api/client";
import type { OrderCatalog } from "../orders/orderApi";

export type WorkshopOrder = { id: string; number: string; statusCode: string; priority: string; receivedAt: string; promisedAt: string | null };
export type Employee = { id: string; employeeNumber: string; firstName: string; lastName: string };
export type InterventionParticipant = { employeeId: string; employeeNumber: string; firstName: string; lastName: string; function: string; assignedAt: string; unassignedAt: string | null };
export type InterventionWorkPeriod = { employeeId: string; firstName: string; lastName: string; startedAt: string; finishedAt: string | null; type: string; reason: string | null };
export type Intervention = { id: string; orderId: string; type: string; description: string; state: string; priority: string; startedAt: string | null; completedAt: string | null; participants: InterventionParticipant[]; workPeriods: InterventionWorkPeriod[] };
export type QualityResult = { id: string; catalogTestId: string; code: string; name: string; result: string; mandatory: boolean; notes: string | null; testedBy: string | null; testedAt: string | null };
export type QualityControl = { id: string; orderId: string; interventionId: string | null; type: string; result: string; reviewerEmployeeId: string; exceptionApprovedBy: string | null; exceptionReason: string | null; startedAt: string; finishedAt: string | null; results: QualityResult[] };
export type TariffDetail = { id: string; workCode: string; scope?: string; description: string; equipmentTypeId: string | null; brandId: string | null; modelId: string | null; amount: number; active: boolean };
export type Tariff = { id: string; code: string; name: string; description: string; defaultTariff: boolean; active: boolean; currentVersion: { id: string; currency: string; formulaType: string; details: TariffDetail[] } | null };
export type BudgetLine = { type: string; description: string; quantity: number; cost: number | null; price: number; subtotal: number };
export type Budget = { id: string; versionId: string; number: string; status: string; version: number; currency: string; partsSubtotal: number; laborSubtotal: number; discount: number; taxes: number; total: number; validUntil: string | null; conditions: string | null; lines: BudgetLine[] };

export const orderCatalog = () => apiRequest<OrderCatalog>("/orders/catalog");
export const ordersForBranch = (branchId: string) => apiRequest<WorkshopOrder[]>(`/branches/${branchId}/workshop/orders`);
export const employeesForBranch = (branchId: string) => apiRequest<Employee[]>(`/branches/${branchId}/interventions/catalog`);
export const listInterventions = (orderId: string) => apiRequest<Intervention[]>(`/orders/${orderId}/interventions`);
export const createIntervention = (orderId: string, input: { type: string; description: string; priority: string }) =>
  apiRequest<Intervention>(`/orders/${orderId}/interventions`, { method: "POST", body: JSON.stringify({ ...input, estimatedStart: null, estimatedEnd: null }) });
export const assignEmployee = (id: string, employeeId: string) =>
  apiRequest<void>(`/interventions/${id}/participants`, { method: "POST", body: JSON.stringify({ employeeId, function: "TECNICO" }) });
export const startIntervention = (id: string) => apiRequest<Intervention>(`/interventions/${id}/start`, { method: "POST" });
export const pauseIntervention = (id: string, reason: string) => apiRequest<Intervention>(`/interventions/${id}/pause`, { method: "POST", body: JSON.stringify({ reason }) });
export const completeIntervention = (id: string, notes: string) => apiRequest<Intervention>(`/interventions/${id}/complete`, { method: "POST", body: JSON.stringify({ notes }) });
export const listQuality = (orderId: string) => apiRequest<QualityControl[]>(`/orders/${orderId}/quality-controls`);
export const createQuality = (orderId: string, interventionId: string | null) =>
  apiRequest<QualityControl>(`/orders/${orderId}/quality-controls`, { method: "POST", body: JSON.stringify({ interventionId }) });
export const recordQuality = (controlId: string, resultId: string, result: string, notes: string) =>
  apiRequest<QualityResult>(`/quality-controls/${controlId}/tests/${resultId}`, { method: "PATCH", body: JSON.stringify({ result, notes }) });
export const finalizeQuality = (controlId: string) => apiRequest<QualityControl>(`/quality-controls/${controlId}/finalize`, { method: "POST" });
export const approveQualityException = (controlId: string, reason: string) => apiRequest<QualityControl>(`/quality-controls/${controlId}/exception`, { method: "POST", body: JSON.stringify({ reason }) });
export const tariffsForBranch = (branchId: string) => apiRequest<Tariff[]>(`/branches/${branchId}/tariffs`);
export const getBudget = (orderId: string) => apiRequest<Budget>(`/orders/${orderId}/budget`);
export const createBudget = (orderId: string, tariffId: string, tariffDetailId: string, quantity: number, conditions: string) =>
  apiRequest<Budget>(`/orders/${orderId}/budgets/versions/current`, { method: "POST", body: JSON.stringify({ tariffId, lines: [{ type: "MANO_OBRA", tariffDetailId, quantity }], validUntil: null, conditions }) });
export const authorizeBudget = (budgetId: string, versionId: string, approved: boolean) =>
  apiRequest<void>(`/budgets/${budgetId}/versions/${versionId}/authorization`, { method: "POST", body: JSON.stringify({ approved, channel: "MOSTRADOR" }) });
