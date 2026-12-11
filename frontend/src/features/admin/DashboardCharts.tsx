import type { StockAlert } from "./ManagementIndicators";
import "./dashboardCharts.css";

type Count = { label: string; count: number };
type Sale = { day: string; currency: string; amount: number };
type Balance = { kind: string; currency: string; amount: number };
export type Visuals = { revenue: Sale[]; states: Count[]; branches: Count[]; technicians: Count[]; balances: Balance[]; ordersActive: number; ordersDelivered: number };

const colors = ["#0A84FF", "#087e86", "#7559d2", "#dc7437", "#238c68", "#b2447b", "#536680"];
const number = new Intl.NumberFormat("es-AR");
const money = (value: number, currency: string) => `${currency} ${number.format(value)}`;

function Bars({ rows, currency }: { rows: { label: string; value: number }[]; currency?: string }) {
  const max = Math.max(1, ...rows.map(row => Math.abs(row.value)));
  return rows.length ? <ul className="erp-bars">{rows.map((row, index) => <li key={`${row.label}-${index}`}>
    <span>{row.label}</span><strong>{currency ? money(row.value, currency) : number.format(row.value)}</strong>
    <div className="erp-bar-track" aria-hidden="true"><span style={{ width: `${Math.abs(row.value) / max * 100}%`,
      background: row.value < 0 ? "#bc3f51" : colors[index % colors.length] }} /></div>
  </li>)}</ul> : <p className="muted">Sin datos para este período.</p>;
}

function Ring({ rows }: { rows: Count[] }) {
  const total = rows.reduce((sum, row) => sum + row.count, 0);
  let end = 0;
  const segments = rows.map((row, index) => {
    const start = end;
    end += total ? row.count / total * 100 : 0;
    return `${colors[index % colors.length]} ${start}% ${end}%`;
  });
  return total ? <div className="erp-ring-layout">
    <div className="erp-ring" style={{ background: `conic-gradient(${segments.join(",")})` }} aria-hidden="true"><strong>{number.format(total)}</strong></div>
    <ul className="erp-legend">{rows.map((row, index) => <li key={`${row.label}-${index}`}>
      <i style={{ background: colors[index % colors.length] }} /> <span>{row.label}</span>
      <b>{number.format(row.count)} · {number.format(Math.round(row.count / total * 1000) / 10)} %</b>
    </li>)}</ul>
  </div> : <p className="muted">Sin registros en el alcance seleccionado.</p>;
}

function Revenue({ rows, from, to }: { rows: Sale[]; from: string; to: string }) {
  const currencies = [...new Set(rows.map(row => row.currency))];
  return currencies.length ? currencies.map(currency => {
    const series = rows.filter(row => row.currency === currency);
    const byDay = new Map(series.map(row => [row.day, row.amount]));
    const start = Date.parse(from);
    const elapsed = Math.round((Date.parse(to) - start) / 86400000);
    const points = Array.from({ length: Math.max(1, elapsed + 1) }, (_, index) => {
      const date = new Date(start + index * 86400000).toISOString().slice(0, 10);
      return { day: date, amount: byDay.get(date) ?? 0 };
    });
    const max = Math.max(1, ...points.map(point => point.amount));
    const min = Math.min(0, ...points.map(point => point.amount));
    const coordinates = points.map((point, index) => [points.length === 1 ? 150 : 12 + index * 276 / elapsed,
      92 - (point.amount - min) / (max - min) * 78]);
    return <div className="erp-line" key={currency}>
      <strong>{money(series.reduce((sum, row) => sum + row.amount, 0), currency)}</strong>
      <svg viewBox="0 0 300 104" role="img" aria-label={`Facturación diaria en ${currency}`}>
        <path d="M12 14H288 M12 53H288 M12 92H288" stroke="#dde5ee" />
        <polyline fill="none" stroke="#087adf" strokeWidth="2.4" points={coordinates.map(point => point.join(",")).join(" ")} />
        {coordinates.length === 1 && <circle cx={coordinates[0][0]} cy={coordinates[0][1]} r="4" fill="#087adf" />}
      </svg>
      <div className="erp-axis"><span>{from}</span><span>{to}</span></div>
      <details><summary>Importes diarios</summary><ul>{series.map(row => <li key={row.day}>{row.day} · {money(row.amount, currency)}</li>)}</ul></details>
    </div>;
  }) : <p className="muted">Sin facturación confirmada para este período.</p>;
}

export function DashboardCharts({ data, alerts, from, to }: { data: Visuals; alerts: StockAlert[]; from: string; to: string }) {
  const counts = (rows: Count[]) => rows.map(row => ({ label: row.label, value: row.count }));
  const currencies = [...new Set(data.balances.map(row => row.currency))];
  const critical = alerts.filter(row => row.available <= 0);
  const low = alerts.filter(row => row.available > 0);
  return <div className="erp-charts">
    <section className="data-panel erp-chart-wide"><h3>Facturación diaria</h3>
      <p className="muted">Ventas confirmadas por día. Cada moneda tiene su propia escala.</p>
      <Revenue rows={data.revenue} from={from} to={to} />
    </section>
    <section className="data-panel"><h3>Órdenes por estado</h3><p className="muted">Estado actual de las órdenes ingresadas en el período.</p><Ring rows={data.states} /></section>
    <section className="data-panel"><h3>Actividad por sucursal</h3><p className="muted">Órdenes ingresadas · hasta 12 sucursales.</p><Bars rows={counts(data.branches)} /></section>
    <section className="data-panel"><h3>Actividad por técnico</h3><p className="muted">Intervenciones completadas con participación asignada · hasta 12 técnicos.</p><Bars rows={counts(data.technicians)} /></section>
    <section className="data-panel"><h3>Caja y bancos</h3><p className="muted">Saldo registrado en cuentas activas por tipo y moneda.</p>
      {currencies.length ? currencies.map(currency => <Bars key={currency} currency={currency}
        rows={data.balances.filter(row => row.currency === currency).map(row => ({ label: row.kind, value: row.amount }))} />)
        : <p className="muted">Sin cuentas activas en el alcance seleccionado.</p>}
    </section>
    <section className="data-panel"><h3>Stock crítico</h3><p className="muted">Alertas vigentes por ítem y depósito.</p>
      <Ring rows={[{ label: "Sin stock", count: critical.length }, { label: "En el mínimo o por debajo", count: low.length }].filter(row => row.count > 0)} />
    </section>
  </div>;
}
