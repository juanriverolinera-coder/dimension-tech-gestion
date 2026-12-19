import { createContext, useContext, useState, type ReactNode } from "react";
import { createPortal } from "react-dom";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { InventarioDialog } from "./inventory/InventarioDialog";
import { IngresoInventario } from "./inventory/IngresoInventario";
import { inventoryWarehouses } from "./inventory/inventoryApi";

export const AdminCatalog = createContext(false);

export function QuickAdd({ title, children }: { title: string; children(close: () => void): ReactNode }) {
  const [open, setOpen] = useState(false);
  const close = () => setOpen(false);
  return <>
    <button type="button" className="button-secondary compact" aria-label={"+ Agregar nuevo · " + title}
      onClick={() => setOpen(true)}>+ Agregar nuevo</button>
    {open && createPortal(<div onSubmit={event => event.stopPropagation()}>
      <InventarioDialog title={title} onClose={close}>{children(close)}</InventarioDialog>
    </div>, document.body)}
  </>;
}

function StockForm({ branch, spare, currency, done }: { branch: string; spare?: boolean; currency?: string; done(id: string): void }) {
  const client = useQueryClient();
  const [type, setType] = useState(spare ? "REPUESTO" as const : "PRODUCTO" as const);
  const warehouses = useQuery({ queryKey: ["inventory-warehouses", branch], queryFn: () => inventoryWarehouses(branch) });
  if (warehouses.isPending) return <p>Cargando depósitos…</p>;
  if (!warehouses.data?.length) return <p role="alert">No hay depósitos disponibles para esta sucursal.</p>;
  return <>
    {spare === undefined && <div className="module-tabs">
      {(["PRODUCTO", "REPUESTO"] as const).map(t => <button key={t} type="button" aria-pressed={type === t}
        onClick={() => setType(t)}>{t === "PRODUCTO" ? "Producto" : "Repuesto"}</button>)}
    </div>}
    <IngresoInventario key={type} tipo={type} quick currency={currency} sucursalId={branch} depositos={warehouses.data} esAdministrador
      onCreated={async item => {
        await Promise.all(["inventory-catalog", "spare-parts-catalog", "inventario-b2"].map(key =>
          client.invalidateQueries({ queryKey: [key] })));
        done(item.itemId);
      }} />
  </>;
}

export function QuickStock({ branch, spare, currency, select }: { branch: string; spare?: boolean; currency?: string; select(id: string): void }) {
  const admin = useContext(AdminCatalog);
  if (!admin || !branch) return null;
  return <QuickAdd title={spare ? "Nuevo repuesto" : "Alta de inventario"}>{close =>
    <StockForm branch={branch} spare={spare} currency={currency} done={id => { select(id); close(); }} />
  }</QuickAdd>;
}
