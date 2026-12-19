import { publicText } from "../../lib/publicText";
import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { apiRequest } from "../../api/client";

export type Shortage = {
  branchId: string; branch: string; warehouseId: string; warehouse: string;
  productId: string; sku: string; productName: string; orderId: string | null;
  orderNumber: string | null; equipment: string | null; requestId: string | null; requestState: string | null;
  required: number; available: number; incoming: number; missing: number;
};

const number = new Intl.NumberFormat("es-AR", { maximumFractionDigits: 4 });

export function ShortageReport({ branchId, onPurchase }: { branchId: string; onPurchase?: (row: Shortage) => void }) {
  const [expanded, setExpanded] = useState(false);
  const query = useQuery({
    queryKey: ["dashboard-shortages", branchId],
    queryFn: ({ signal }) => apiRequest<Shortage[]>(
      "/admin/reports/shortages" + (branchId ? "?branchId=" + encodeURIComponent(branchId) : ""), { signal }),
    refetchInterval: 60_000, refetchOnWindowFocus: true,
  });
  if (query.isError) return <div className="data-panel" role="alert">
    No se pudieron consultar los faltantes. <button onClick={() => void query.refetch()}>Reintentar</button>
  </div>;
  const rows = query.data;
  if (!rows?.length) return null;
  const units = rows.reduce((sum, row) => sum + row.missing, 0);
  const products = new Set(rows.map(row => row.productId)).size;
  const workshopOnly = rows.every(row => row.orderId);
  const itemLabel = workshopOnly ? (products === 1 ? "repuesto faltante" : "repuestos faltantes")
    : (products === 1 ? "artículo faltante" : "artículos faltantes");
  const orders = new Set(rows.flatMap(row => row.orderId ? [row.orderId] : [])).size;
  return <>
    <div className="shortage-alert" role="alert">
      <div><strong>{products} {itemLabel}</strong>
        <span>{units > 0 ? number.format(units) + (units === 1 ? " unidad a pedir" : " unidades a pedir") : "En pedido"} · </span><span>{orders ? orders === 1 ? "1 orden afectada" : orders + " órdenes afectadas" : "Reposición por stock mínimo"}</span>
      </div>
      <button aria-expanded={expanded} aria-controls="shortage-detail" onClick={() => setExpanded(!expanded)}>
        {expanded ? "Ocultar detalle" : "Ver faltantes"}
      </button>
    </div>
    <section hidden={!expanded} id="shortage-detail" className="data-panel report-data-panel">
      <h2>Repuestos faltantes para taller y reposición</h2>
      <p>El stock disponible se asigna primero a las órdenes más antiguas. La cantidad a pedir ya descuenta las reservas y compras en curso.</p>
      <div className="data-table-wrap"><table className="data-table">
        <thead><tr><th>Repuesto / producto</th><th>Orden y equipo</th><th>Sucursal y depósito</th>
          <th>Requerido</th><th>Disponible</th><th>En pedido</th><th>A pedir</th><th>Compras</th></tr></thead>
        <tbody>{rows.map(row => <tr key={[row.warehouseId, row.productId, row.requestId ?? row.orderId].join(":")}>
          <td><strong>{row.productName}</strong><small>{publicText(row.sku)}</small></td>
          <td>{row.orderNumber ?? "Stock mínimo"}<small>{row.equipment}</small></td>
          <td>{row.branch}<small>{row.warehouse}</small></td>
          <td>{number.format(row.required)}</td><td>{number.format(row.available)}</td>
          <td>{number.format(row.incoming)}</td><td><strong>{number.format(row.missing)}</strong></td>
          <td>{row.missing === 0 ? "En pedido" : row.requestState === "RECHAZADA" ? "Solicitud rechazada" : onPurchase
            ? <button className="button-primary" onClick={() => onPurchase(row)}>Ir a Compras</button> : "Sin permiso de compra"}
            {row.missing > 0 && row.requestState === "PENDIENTE" && <small>Pendiente de aprobación</small>}
          </td>
        </tr>)}</tbody>
      </table></div>
    </section>
  </>;
}
