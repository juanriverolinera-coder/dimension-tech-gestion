import { publicText } from "../../lib/publicText";
import { useState } from "react";

export type Comparison = {
  from: string; to: string;
  metrics: { metric: string; currency: string | null; current: number; previous: number; delta: number; percent: number | null }[];
};

export type StockAlert = {
  sku: string; name: string; itemType: string; branchId: string; branchName: string; depotId: string; depotName: string;
  available: number; minimum: number; reserved: number; movement: number; suggestedQuantity: number;
};

const number = new Intl.NumberFormat("es-AR", { maximumFractionDigits: 4 });
const signed = new Intl.NumberFormat("es-AR", { maximumFractionDigits: 2, signDisplay: "exceptZero" });

export function PeriodComparison({ comparison, include = () => true }: {
  comparison: Comparison; include?: (metric: string) => boolean;
}) {
  const rows = comparison.metrics.filter(({ metric }) => include(metric));
  if (!rows.length) return null;
  return <section className="data-panel report-data-panel" aria-label="Comparativa de períodos">
    <div className="data-panel-heading"><strong>Comparativa de períodos</strong>
      <span>Período anterior {comparison.from} al {comparison.to}</span></div>
    {rows.every(({ current, previous }) => current === 0 && previous === 0)
      ? <p className="empty-state">No hay movimientos en los períodos comparados.</p>
      : <div className="data-table-wrap"><table className="data-table">
        <thead><tr><th>Indicador</th><th>Moneda</th><th>Actual</th><th>Anterior</th><th>Variación absoluta</th><th>Variación %</th></tr></thead>
        <tbody>{rows.map(row => <tr key={`${row.metric}-${row.currency}`}>
          <td>{row.metric}</td><td>{row.currency ?? "—"}</td><td>{number.format(row.current)}</td>
          <td>{number.format(row.previous)}</td><td>{signed.format(row.delta)}</td>
          <td>{row.percent === null ? "Sin base anterior" : `${signed.format(row.percent)} %`}</td>
        </tr>)}</tbody>
      </table></div>}
  </section>;
}

export function ReplenishmentAlerts({ alerts }: { alerts: StockAlert[] }) {
  const [depot, setDepot] = useState("");
  const [kind, setKind] = useState("");
  const [outOnly, setOutOnly] = useState(false);
  const depots = new Map(alerts.map(row => [row.depotId, `${row.branchName} · ${row.depotName}`]));
  const rows = alerts.filter(row => (!depot || row.depotId === depot) && (!kind || row.itemType === kind)
    && (!outOnly || row.available <= 0));

  return <section className="data-panel report-data-panel" aria-label="Alertas de reposición">
    <div className="data-panel-heading"><strong>Alertas de reposición</strong><span>Stock disponible al momento de la consulta</span></div>
    <div className="form-grid">
      <label>Depósito<select value={depot} onChange={e => setDepot(e.target.value)}>
        <option value="">Todos los depósitos con alertas</option>
        {[...depots.entries()].sort((a, b) => a[1].localeCompare(b[1])).map(([id, name]) => <option key={id} value={id}>{name}</option>)}
      </select></label>
      <label>Tipo de inventario<select value={kind} onChange={e => setKind(e.target.value)}>
        <option value="">Todos los tipos</option><option value="REPUESTO">Repuestos</option><option value="PRODUCTO">Productos</option>
      </select></label>
      <label>Criticidad<select value={outOnly ? "out" : "all"} onChange={e => setOutOnly(e.target.value === "out")}>
        <option value="all">Todas las alertas</option><option value="out">Solo sin stock</option>
      </select></label>
    </div>
    {!rows.length ? <p className="empty-state">No hay alertas de reposición para los filtros seleccionados.</p>
      : <div className="data-table-wrap"><table className="data-table">
        <thead><tr><th>Producto</th><th>Sucursal / Depósito</th><th>Estado</th><th>Disponible</th><th>Mínimo</th>
          <th>Reservado</th><th>Movimiento del período</th><th>Reposición estimada</th></tr></thead>
        <tbody>{rows.map(row => <tr key={`${row.sku}-${row.depotId}`}>
          <td><b>{row.name}</b><small>{publicText(row.sku)} · {row.itemType === "REPUESTO" ? "Repuesto" : "Producto"}</small></td>
          <td>{row.branchName} / {row.depotName}</td>
          <td>{row.available <= 0 ? "Sin stock" : row.available === row.minimum ? "En el mínimo" : "Bajo mínimo"}</td>
          <td>{number.format(row.available)}</td><td>{number.format(row.minimum)}</td><td>{number.format(row.reserved)}</td>
          <td>{number.format(row.movement)}</td><td>{number.format(row.suggestedQuantity)}</td>
        </tr>)}</tbody>
      </table></div>}
    <p className="field-hint">La estimación indica cuántas unidades faltan para alcanzar el mínimo de referencia. No genera compras.</p>
  </section>;
}
