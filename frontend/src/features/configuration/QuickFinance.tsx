import { useContext } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { apiRequest, ApiError } from "../../api/client";
import { AdminCatalog, QuickAdd } from "../QuickAdd";

type Props = {
  branch: string; kind: "account" | "box" | "position"; box?: string; currency?: string;
  select(id: string): void | Promise<void>;
};

export function QuickFinance({ branch, kind, box, currency = "ARS", select }: Props) {
  const admin = useContext(AdminCatalog);
  const client = useQueryClient();
  const account = kind === "account";
  const create = useMutation({
    mutationFn: async (form: FormData) => {
      const name = String(form.get("name")).trim();
      if (account) {
        const result = await apiRequest<{ id: string }>("/treasury/bank-accounts", {
          method: "POST", body: JSON.stringify({ branchId: branch, name, code: form.get("code"), currency,
            externalReference: null, secretReference: null })
        });
        return result.id;
      }
      const path = `/configuration/commerce/branches/${branch}/cash/boxes` + (box ? `/${box}/positions` : "");
      const result = await apiRequest<{ createdId: string }>(path, { method: "POST", body: JSON.stringify({ name }) });
      return result.createdId;
    },
    onSuccess: async id => {
      const keys = account ? ["treasury-accounts", "payment-routing"] : ["branch-cash-settings", "cash-catalog"];
      await Promise.all(keys.map(key => client.invalidateQueries({ queryKey: [key, branch] })));
      await select(id);
    }
  });
  if (!admin || !branch || (kind === "position" && !box)) return null;
  return <QuickAdd title={account ? "Nueva cuenta bancaria · " + currency : box ? "Nuevo puesto POS" : "Nueva caja"}>
    {close => <form className="customer-form" onSubmit={e => {
      e.preventDefault();
      create.mutate(new FormData(e.currentTarget), { onSuccess: close });
    }}>
      <label>Nombre<input name="name" maxLength={80} required /></label>
      {account && <label>Código de cuenta<input name="code" maxLength={24} required /></label>}
      {create.isError && <p role="alert">{create.error instanceof ApiError ? create.error.message : "No se pudo guardar."}</p>}
      <button disabled={create.isPending}>Guardar</button>
    </form>}
  </QuickAdd>;
}
