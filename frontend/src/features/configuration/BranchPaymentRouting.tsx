import { publicText } from "../../lib/publicText";
import { QuickFinance } from "../configuration/QuickFinance";
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, apiRequest } from "../../api/client";

export type Routing = {
  methods: { id: string; name: string; accountId: string | null; point: boolean }[];
  accounts: { id: string; name: string; code: string }[];
};

export function BranchPaymentRouting({ branchId, mercadoPagoOnly = false }: { branchId: string; mercadoPagoOnly?: boolean }) {
  const [open, setOpen] = useState(false);
  const [edits, setEdits] = useState<Record<string, string>>({});
  const client = useQueryClient();
  const path = `/configuration/commerce/branches/${branchId}/payment-routing`;
  const queryKey = ["payment-routing", branchId];
  const query = useQuery({ queryKey, queryFn: () => apiRequest<Routing>(path), enabled: open });
  const save = useMutation({
    mutationFn: (methodId: string) => apiRequest<Routing>(`${path}/${methodId}`, {
      method: "PUT", body: JSON.stringify({ accountId: edits[methodId] }),
    }),
    onSuccess: (data, methodId) => {
      client.setQueryData(queryKey, data);
      setEdits(current => {
        const next = { ...current };
        delete next[methodId];
        return next;
      });
    },
  });
  return <details onToggle={e => setOpen(e.currentTarget.open)}>
    <summary>{mercadoPagoOnly ? "Cuenta de tesorería de Mercado Pago" : "Cuentas de cobro en ARS"}</summary>
    {open && <>
      {query.isPending && <p role="status">Cargando cuentas de cobro…</p>}
      {query.isError && <p role="alert">{query.error instanceof ApiError ? query.error.message : "No se pudieron cargar las cuentas."}</p>}
      {query.data?.methods.filter(method => !mercadoPagoOnly || /mercado pago|point|\bqr\b/i.test(method.name)).map(method => <form className="action-row" key={method.id} onSubmit={e => {
        e.preventDefault();
        if (edits[method.id] && !save.isPending) save.mutate(method.id);
      }}>
        <label>{method.name}<select value={edits[method.id] ?? method.accountId ?? ""}
          onChange={e => setEdits(data => ({ ...data, [method.id]: e.target.value }))}>
          <option value="">Seleccionar cuenta</option>
          {query.data!.accounts.map(account => <option key={account.id} value={account.id}>{account.name} · {publicText(account.code)}</option>)}
        </select></label><QuickFinance branch={branchId} kind="account" select={id => setEdits(current => ({ ...current, [method.id]: id }))} />
        <button disabled={save.isPending || !edits[method.id] || edits[method.id] === method.accountId}>Guardar cuenta</button>
      </form>)}
      {save.isSuccess && <p role="status">Cuenta de cobro actualizada.</p>}
      {save.isError && <p role="alert">{save.error instanceof ApiError ? save.error.message : "No se pudo actualizar la cuenta."}</p>}
    </>}
  </details>;
}
