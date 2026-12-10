import { apiRequest } from "../../api/client";

export type Customer = {
  id: string;
  code: string;
  firstName: string;
  lastName: string;
  documentType: string;
  documentNumber: string;
  email: string | null;
  phone: string | null;
  status: string;
};

export type CreateCustomerInput = {
  firstName: string;
  lastName: string;
  documentType: string;
  documentNumber: string;
  documentCountry: string;
  email: string;
  phone: string;
};

export function listCustomers(search: string): Promise<Customer[]> {
  const params = new URLSearchParams({ limit: "50" });
  if (search.trim()) params.set("search", search.trim());
  return apiRequest<Customer[]>(`/customers?${params.toString()}`);
}

export function createCustomer(input: CreateCustomerInput): Promise<Customer> {
  return apiRequest<Customer>("/customers", {
    method: "POST",
    body: JSON.stringify({
      ...input,
      email: input.email.trim() || null,
      phone: input.phone.trim() || null
    })
  });
}

export type CustomerProfile = Pick<CreateCustomerInput, "firstName" | "lastName" | "email" | "phone"> & {
  notes: string;
};

type CustomerEquipment = { id: string; name: string };
export type CustomerDetail = {
  customer: Customer;
  documentCountry: string | null;
  notes: string | null;
  equipment: CustomerEquipment[];
  orders: { id: string; number: string; receivedAt: string; status: string; equipment: CustomerEquipment }[];
};

export function getCustomerDetail(id: string): Promise<CustomerDetail> {
  return apiRequest<CustomerDetail>(`/customers/${id}/detail`);
}

export function updateCustomerProfile(id: string, input: CustomerProfile): Promise<void> {
  return apiRequest<void>(`/customers/${id}/profile`, {
    method: "PATCH",
    body: JSON.stringify({ ...input, email: input.email.trim() || null, phone: input.phone.trim() || null })
  });
}
