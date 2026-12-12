import { apiRequest } from "../../api/client";

export type EquipmentType = { id: string; code: string; name: string; requiresImei: boolean };
export type Brand = { id: string; name: string };
export type Model = { id: string; brandId: string; name: string; manufacturerCode: string | null; variant: string | null };
export type Equipment = {
  id: string; typeId: string; typeName: string; brandId: string; brandName: string;
  modelId: string | null; modelName: string | null; manufacturerModel: string | null;
  color: string | null; capacity: string | null; serialNumber: string | null; notes: string | null;
};
export type EquipmentCatalog = { types: EquipmentType[]; brands: Brand[]; models: Model[] };
export type CreateEquipmentInput = {
  typeId: string; brandId: string; modelId: string | null; manufacturerModel: string;
  color: string; capacity: string; serialNumber: string; notes: string;
};
export function getEquipmentCatalog() { return apiRequest<EquipmentCatalog>("/equipment/catalog"); }
export function listEquipment(search: string) {
  const params = new URLSearchParams({ limit: "50" });
  if (search.trim()) params.set("search", search.trim());
  return apiRequest<Equipment[]>(`/equipment?${params.toString()}`);
}
export function createEquipment(input: CreateEquipmentInput) {
  return apiRequest<Equipment>("/equipment", { method: "POST", body: JSON.stringify(input) });
}

export function updateEquipment(id: string, input: CreateEquipmentInput) {
  return apiRequest<Equipment>(`/equipment/${id}`, { method: "PUT", body: JSON.stringify(input) });
}

type EquipmentCustomer = { id: string; code: string; name: string | null };
export type EquipmentDetail = {
  equipment: Equipment;
  customers: EquipmentCustomer[];
  orders: { id: string; number: string; receivedAt: string; status: string; branch: string; customer: EquipmentCustomer }[];
};

export function getEquipmentDetail(id: string) {
  return apiRequest<EquipmentDetail>(`/equipment/${id}/detail`);
}

export function createEquipmentType(name: string, requiresImei: boolean) {
  return apiRequest<EquipmentType>("/equipment/types", { method: "POST", body: JSON.stringify({ name, requiresImei }) });
}

export function createCustomerEquipment(customerId: string, input: CreateEquipmentInput) {
  return apiRequest<Equipment>(`/equipment/customers/${encodeURIComponent(customerId)}`, {
    method: "POST", body: JSON.stringify(input),
  });
}
