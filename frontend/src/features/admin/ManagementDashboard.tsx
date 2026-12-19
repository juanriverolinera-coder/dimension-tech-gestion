import { ShortageReport, type Shortage } from "./ShortageReport";
import { useState, type FormEvent } from "react";
import { useQuery } from "@tanstack/react-query";
import { ApiError, apiRequest } from "../../api/client";
import { DashboardCharts, type Visuals } from "./DashboardCharts";
import { ReplenishmentAlerts, type StockAlert } from "./ManagementIndicators";

type Summary = {
  branchName: string; lowStockProducts: number; stockAlerts: StockAlert[];
  treasuryByCurrency: { currency: string; inflows: number }[];
};
const calendar = new Intl.DateTimeFormat("sv-SE", { timeZone: "America/Argentina/Buenos_Aires" });
const format = new Intl.NumberFormat("es-AR", { maximumFractionDigits: 2 });
const message = (error: unknown) => error instanceof ApiError && error.status < 500
  ? error.message : "No se pudieron cargar estos indicadores.";

export function ManagementDashboard({ branchId, onPurchase }: { branchId: string; onPurchase?: (row: Shortage) => void }) {
  const today = calendar.format(new Date());
  const [from, setFrom] = useState(today.slice(0, 8) + "01");
  const [to, setTo] = useState(today);
  const [period, setPeriod] = useState({ from, to });
  const params = new URLSearchParams(period);
  if (branchId) params.set("branchId", branchId);

  const summary = useQuery({ queryKey: ["dashboard-summary", branchId, period],
    queryFn: ({ signal }) => apiRequest<Summary>(`/admin/reports?${params}`, { signal }), retry: false });
  const visual = useQuery({ queryKey: ["dashboard-visual", branchId, period],
    queryFn: ({ signal }) => apiRequest<Visuals>(`/admin/reports/visuals?${params}`, { signal }), retry: false });

  const balances = new Map<string, number>();
  for (const row of visual.data?.balances ?? []) {
    balances.set(row.currency, (balances.get(row.currency) ?? 0) + row.amount);
  }
  const amounts = (values: [string, number][]) => values.length
    ? values.map(([currency, amount]) => `${currency} ${format.format(amount)}`).join(" · ") : "0";
  const cards = [
    ["Órdenes activas", visual.data?.ordersActive, "Estado actual"],
    ["Órdenes entregadas", visual.data?.ordersDelivered, "Entregas del período"],
    ["Ingresos del período", summary.data && amounts(summary.data.treasuryByCurrency.map(row => [row.currency, row.inflows])), "Movimientos de tesorería"],
    ["Saldo de caja y bancos", visual.data && amounts([...balances]), "Cuentas activas · saldo actual"],
    ["Alertas de stock bajo", summary.data?.lowStockProducts, "Ítems en el mínimo o por debajo"],
  ] as const;

  function apply(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (from && to && from <= to) setPeriod({ from, to });
  }

  return <>
    <ShortageReport key={branchId} branchId={branchId} onPurchase={onPurchase} />
    <form className="data-panel" onSubmit={apply}>
      <div className="form-grid report-filters">
        <label>Desde<input type="date" value={from} max={to} required onChange={event => setFrom(event.target.value)} /></label>
        <label>Hasta<input type="date" value={to} min={from} max={today} required onChange={event => setTo(event.target.value)} /></label>
        <button type="submit">Aplicar período</button>
      </div>
    </form>
    {summary.data && <p className="field-hint">{summary.data.branchName}</p>}
    <div className="admin-metrics report-metrics" aria-label="Indicadores del Dashboard">
      {cards.map(([label, value, caption]) => <article key={label}><span>{label}</span>
        <strong>{typeof value === "number" ? format.format(value) : value ?? "—"}</strong><small>{caption}</small>
      </article>)}
    </div>
    {(summary.isPending || visual.isPending) && <p role="status">Cargando indicadores…</p>}
    {(summary.isError || visual.isError) && <div className="data-panel">
      <p className="form-error" role="alert">{message(summary.error ?? visual.error)}</p>
      <button type="button" className="button-secondary" onClick={() => {
        if (summary.isError) void summary.refetch();
        if (visual.isError) void visual.refetch();
      }}>Reintentar</button>
    </div>}
    {visual.data && <DashboardCharts data={visual.data} alerts={summary.data?.stockAlerts ?? []} from={period.from} to={period.to} />}
    {summary.data && <ReplenishmentAlerts alerts={summary.data.stockAlerts} />}
  </>;
}
