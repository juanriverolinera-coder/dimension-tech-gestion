import { QuickFinance } from "../configuration/QuickFinance";
import { cashBoxLabels } from "../cash/cashLabels";
import { useState, type FormEvent } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, apiRequest } from "../../api/client";

type CashSetup = {
  boxes: { id: string; name: string; code: string }[];
  positions: { id: string; boxId: string; name: string }[];
};

export function BranchCashSettings({ branchId, branchName }: { branchId: string; branchName: string }) {
  const [selectedBox, setSelectedBox] = useState("");
  const [open, setOpen] = useState(false);
  const client = useQueryClient();
  const path = `/configuration/commerce/branches/${branchId}/cash`;
  const queryKey = ["branch-cash-settings", branchId];
  const catalog = useQuery({ queryKey, queryFn: () => apiRequest<CashSetup>(path), enabled: open });
  const save = useMutation({
    mutationFn: ({ name, box }: { name: string; box?: string }) =>
      apiRequest<CashSetup>(path + (box ? `/boxes/${box}/positions` : "/boxes"), {
        method: "POST", body: JSON.stringify({ name }),
      }),
    onSuccess: (data) => {
      client.setQueryData(queryKey, data);
      void client.invalidateQueries({ queryKey: ["cash-catalog", branchId] });
    },
  });

  function submit(event: FormEvent<HTMLFormElement>, forPosition: boolean) {
    event.preventDefault();
    const form = event.currentTarget;
    const data = new FormData(form);
    const name = String(data.get("name") ?? "").trim();
    const box = forPosition ? String(data.get("box") ?? "") : undefined;
    if (!name || (forPosition && !box)) return;
    save.mutate({ name, box }, { onSuccess: () => form.reset() });
  }

  const boxLabels = cashBoxLabels(catalog.data?.boxes ?? []);
  return <details onToggle={event => setOpen(event.currentTarget.open)}>
    <summary>Cajas y puestos POS · {branchName}</summary>
    {open && <>
      {catalog.isPending && <p role="status">Cargando cajas y puestos POS…</p>}
      {catalog.isError && <p role="alert">No se pudieron cargar las cajas y puestos POS.</p>}
      {catalog.data && <>
        <ul>{catalog.data.boxes.map(box => <li key={box.id}>{box.name}
          <ul>{catalog.data.positions.filter(pos => pos.boxId === box.id).map(pos => <li key={pos.id}>{pos.name}</li>)}</ul>
        </li>)}</ul>
        <form className="customer-form" onSubmit={event => submit(event, false)}>
          <label>Nombre de la caja <input name="name" maxLength={80} required /></label>
          <button disabled={save.isPending}>Agregar caja</button>
        </form>
        <form className="customer-form" onSubmit={event => submit(event, true)}>
          <label>Caja del puesto POS <select name="box" value={selectedBox || catalog.data.boxes[0]?.id || ""} onChange={e => setSelectedBox(e.target.value)} required>{catalog.data.boxes.map(box =>
            <option key={box.id} value={box.id}>{boxLabels.get(box.id)}</option>)}</select></label><QuickFinance branch={branchId} kind="box" select={setSelectedBox} />
          <label>Nombre del puesto POS <input name="name" maxLength={80} required /></label>
          <button disabled={save.isPending || !catalog.data.boxes.length}>Agregar puesto POS</button>
        </form>
      </>}
      {save.isSuccess && <p role="status">Configuración de caja guardada.</p>}
      {save.isError && <p role="alert">{save.error instanceof ApiError ? save.error.message : "No se pudo guardar."}</p>}
    </>}
  </details>;
}
