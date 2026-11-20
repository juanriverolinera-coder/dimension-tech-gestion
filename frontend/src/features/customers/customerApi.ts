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

export function updateCustomer(id: string, input: CreateCustomerInput): Promise<Customer> {
  return apiRequest<Customer>(`/customers/${id}`, {
    method: "PUT",
    body: JSON.stringify({
      ...input,
      email: input.email.trim() || null,
      phone: input.phone.trim() || null
    })
  });
}
