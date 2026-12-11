import { DashboardCharts, type Visuals } from "./DashboardCharts";
import { DocumentBrand, DocumentFooter } from "../branding/Branding";
import { useEffect, useState } from "react";
import { ApiError, apiRequest } from "../../api/client";
import { PeriodComparison, ReplenishmentAlerts, type Comparison, type StockAlert } from "./ManagementIndicators";

type BranchOption = { id: string; name: string };
type RankingRow = { sku: string; name: string; units: number; available: number; minimum: number; currency: string | null; amount: number | null };
type Rankings = {
  consumption: RankingRow[]; sales: RankingRow[];
  salesTotalsByCurrency: { currency: string; amount: number }[]; comparison: Comparison;
};
type ReportKind = "general" | "workshop" | "inventory" | "sales" | "purchases" | "treasury" | "rankings";
const reportNames: Record<ReportKind, string> = { general: "Informe general", workshop: "Órdenes y taller", inventory: "Inventario y alertas", sales: "Ventas", purchases: "Compras", treasury: "Tesorería", rankings: "Rankings de consumo real y ventas netas" };
type CurrencySales = { currency: string; operations: number; revenue: number; averageTicket: number };
type CurrencyPurchases = { currency: string; orders: number; issuedTotal: number };
type CurrencyTreasury = { currency: string; inflows: number; outflows: number; net: number; movements: number };
type ManagementReport = {
  from: string;
  to: string;
  branchId: string | null;
  branchName: string;
  ordersReceived: number;
  ordersClosed: number;
  ordersOpen: number;
  ordersOverdue: number;
  salesCount: number;
  lowStockProducts: number;
  salesByCurrency: CurrencySales[];
  purchasesByCurrency: CurrencyPurchases[];
  treasuryByCurrency: CurrencyTreasury[];
  comparison: Comparison;
  stockAlerts: StockAlert[];
};

function localDate(date: Date) {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  return `${year}-${month}-${day}`;
}
function monthStart() {
  const now = new Date();
  return localDate(new Date(now.getFullYear(), now.getMonth(), 1));
}
function today() { return localDate(new Date()); }
function currency(value: number, code = "ARS") {
  try {
    return new Intl.NumberFormat("es-AR", {
      style: "currency", currency: code, currencyDisplay: "code", maximumFractionDigits: 2
    }).format(value || 0);
  } catch {
    return `${(value || 0).toLocaleString("es-AR")} ${code}`;
  }
}

export function ReportsPage({ branches, fixedBranchId, initialBranchId = "", visual = false }: { branches: BranchOption[]; fixedBranchId?: string; initialBranchId?: string; visual?: boolean }) {
  const [from, setFrom] = useState(monthStart);
  const [to, setTo] = useState(today);
  const [branchId, setBranchId] = useState(fixedBranchId ?? initialBranchId);
  const [reportKind, setReportKind] = useState<ReportKind>("general");
  const show = (kind: ReportKind) => reportKind === "general" || reportKind === kind;
  const [visuals, setVisuals] = useState<Visuals | null>(null);
  const [visualError, setVisualError] = useState("");
  const [report, setReport] = useState<ManagementReport | null>(null);
  const [rankings, setRankings] = useState<Rankings | null>(null);
  const [ascending, setAscending] = useState(false);
  const [rankingCurrency, setRankingCurrency] = useState("");
  const [zeroMovement, setZeroMovement] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  function selectPeriod(period: "today" | "week" | "month" | "previousMonth") {
    const now = new Date();
    const end = period === "previousMonth" ? new Date(now.getFullYear(), now.getMonth(), 0) : now;
    const start = new Date(end);
    if (period === "week") start.setDate(start.getDate() - 6);
    if (period === "month" || period === "previousMonth") start.setDate(1);
    setFrom(localDate(start));
    setTo(localDate(end));
    setReport(null);
    setRankings(null);
  }

  async function generate() {
    setReport(null);
    setRankings(null);
    setVisuals(null);
    setVisualError("");
    setLoading(true);
    setError("");
    try {
      const params = new URLSearchParams({ from, to });
      if (branchId) params.set("branchId", branchId);
      if (reportKind === "rankings") {
        setRankings(await apiRequest<Rankings>(`/admin/reports/rankings?${params.toString()}`));
        return;
      }
      const result = await apiRequest<ManagementReport>(`/admin/reports?${params.toString()}`);
      setReport(result);
      if (visual && reportKind === "general") {
        try {
          const charts = await apiRequest<Visuals>(`/admin/reports/visuals?${params}`);
          setVisuals(charts);
        } catch {
          setVisualError("No se pudieron cargar las gráficas del período.");
        }
      }
    } catch (reason) {
      setError(reason instanceof ApiError ? reason.message : "No se pudo generar el informe.");
      setReport(null);
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => { void generate(); }, []);

  function exportCsv() {
    if (!report) return;
    const rows: string[][] = [
      ["Sección", "Indicador", "Moneda", "Resultado"],
      ["General", "Sucursal", "", report.branchName],
      ["General", "Desde", "", report.from],
      ["General", "Hasta", "", report.to],
      ["Taller", "Órdenes ingresadas", "", String(report.ordersReceived)],
      ["Taller", "Órdenes cerradas (estado actual)", "", String(report.ordersClosed)],
      ["Taller", "Órdenes abiertas (estado actual)", "", String(report.ordersOpen)],
      ["Taller", "Órdenes vencidas (a la fecha de consulta)", "", String(report.ordersOverdue)],
      ["Inventario", "Productos bajo mínimo", "", String(report.lowStockProducts)],
      ...report.salesByCurrency.map(item => ["Ventas", "Ventas confirmadas", item.currency, String(item.operations)]),
      ...report.salesByCurrency.map(item => ["Ventas", "Facturación confirmada", item.currency, String(item.revenue)]),
      ...report.salesByCurrency.map(item => ["Ventas", "Ticket promedio", item.currency, String(item.averageTicket)]),
      ...report.purchasesByCurrency.map(item => ["Compras", "Órdenes emitidas", item.currency, String(item.orders)]),
      ...report.purchasesByCurrency.map(item => ["Compras", "Total emitido", item.currency, String(item.issuedTotal)]),
      ...report.treasuryByCurrency.map(item => ["Tesorería", "Ingresos", item.currency, String(item.inflows)]),
      ...report.treasuryByCurrency.map(item => ["Tesorería", "Egresos", item.currency, String(item.outflows)]),
      ...report.treasuryByCurrency.map(item => ["Tesorería", "Flujo neto", item.currency, String(item.net)])
    ];
    const filteredRows = reportKind === "general" ? rows : rows.filter((row, index) =>
      index === 0 || row[0] === "General" || (reportKind === "workshop" && row[0] === "Taller") ||
      (reportKind === "inventory" && row[0] === "Inventario") ||
      (reportKind === "sales" && row[0] === "Ventas") ||
      (reportKind === "purchases" && row[0] === "Compras") ||
      (reportKind === "treasury" && row[0] === "Tesorería")
    );
    const csv = filteredRows.map(row => row.map(value => '"' + value.replaceAll('"', '""') + '"').join(";")).join("\n");
    const url = URL.createObjectURL(new Blob(["\uFEFF" + csv], { type: "text/csv;charset=utf-8" }));
    const link = document.createElement("a");
    link.href = url;
    link.download = `dimension-tech-informe-${report.from}-${report.to}.csv`;
    link.click();
    URL.revokeObjectURL(url);
  }

  return <section className="management-reports">
    <div className="data-panel">
      <div className="data-panel-heading"><strong>Generador de informes</strong><span>Datos del sistema · Administración y Gerencia</span></div>
      <div className="form-grid report-filters">
        <label>Informe<select aria-label="Tipo de informe" disabled={loading} value={reportKind} onChange={e => { setReportKind(e.target.value as ReportKind); setRankings(null); }}>{(Object.keys(reportNames) as ReportKind[]).map(kind => <option key={kind} value={kind}>{reportNames[kind]}</option>)}</select></label>
        <div className="action-row" aria-label="Períodos predefinidos">
          <button type="button" className="button-secondary" disabled={loading} onClick={() => selectPeriod("today")}>Hoy</button>
          <button type="button" className="button-secondary" disabled={loading} onClick={() => selectPeriod("week")}>Últimos 7 días</button>
          <button type="button" className="button-secondary" disabled={loading} onClick={() => selectPeriod("month")}>Mes actual</button>
          <button type="button" className="button-secondary" disabled={loading} onClick={() => selectPeriod("previousMonth")}>Mes anterior</button>
        </div>
        <label>Desde<input type="date" disabled={loading} value={from} max={to} onChange={e => { setFrom(e.target.value); setReport(null); setRankings(null); }} /></label>
        <label>Hasta<input type="date" disabled={loading} value={to} min={from} max={today()} onChange={e => { setTo(e.target.value); setReport(null); setRankings(null); }} /></label>
        <label>Sucursal<select disabled={loading || Boolean(fixedBranchId)} value={branchId} onChange={e => { setBranchId(e.target.value); setReport(null); setRankings(null); }}>{!fixedBranchId && <option value="">Todas las sucursales</option>}{branches.map(branch => <option key={branch.id} value={branch.id}>{branch.name}</option>)}</select></label>
        <div className="report-filter-actions"><button type="button" onClick={() => void generate()} disabled={loading || !from || !to || to < from}>{loading ? "Generando…" : "Generar informe"}</button></div>
      </div>
    </div>
    {error && <p className="form-error" role="alert">{error}</p>}
    {loading && !report && <div className="empty-state">Consultando los movimientos del período…</div>}
    {reportKind === "rankings" && rankings && <div className="report-print-content"><DocumentBrand />
      <div className="action-row"><button type="button" className="button-secondary" onClick={() => window.print()}>Imprimir ranking</button></div>
      <div className="form-grid"><label>Venta por moneda<select value={rankingCurrency} onChange={e => setRankingCurrency(e.target.value)}>
        <option value="">Todas las monedas</option><option value="ARS">ARS</option><option value="USD">USD</option>
      </select></label>
      <label>Movimiento<select value={zeroMovement ? "zero" : "all"} onChange={e => setZeroMovement(e.target.value === "zero")}>
        <option value="all">Todos los productos</option><option value="zero">Solo sin movimiento neto</option>
      </select></label>
      <label>Orden<select value={ascending ? "asc" : "desc"} onChange={e => setAscending(e.target.value === "asc")}><option value="desc">Mayor movimiento</option><option value="asc">Menor movimiento</option></select></label></div>
      {rankings.salesTotalsByCurrency && <div className="admin-metrics report-metrics">
        {rankings.salesTotalsByCurrency.filter(total => !rankingCurrency || total.currency === rankingCurrency).map(total =>
          <article key={total.currency}><span>Ventas netas · {total.currency}</span><strong>{currency(total.amount, total.currency)}</strong></article>)}
      </div>}
      {rankings.comparison && <PeriodComparison comparison={{ ...rankings.comparison, metrics: rankings.comparison.metrics.filter(
        row => !rankingCurrency || !row.currency || row.currency === rankingCurrency) }} />}
      {([["Consumo real de repuestos", rankings.consumption.filter(row => !zeroMovement || row.units === 0)], ["Ventas netas", rankings.sales.filter(row => (!rankingCurrency || row.currency === rankingCurrency) && (!zeroMovement || row.units === 0))]] as const).map(([heading, rows]) => <div className="data-panel report-data-panel" key={heading}>
        <div className="data-panel-heading"><strong>{heading}</strong></div>
        <div className="data-table-wrap"><table className="data-table"><thead><tr><th>Código</th><th>Producto</th><th>Unidades</th><th>Importe</th><th>Disponible</th><th>Mínimo</th><th>Estado</th></tr></thead><tbody>
        {[...rows].sort((a,b) => (ascending ? a.units-b.units : b.units-a.units) || a.sku.localeCompare(b.sku)).map(row => <tr key={`${row.sku}-${row.currency ?? ""}`}><td>{row.sku}</td><td>{row.name}</td><td>{row.units}</td><td>{row.currency && row.amount !== null ? currency(row.amount,row.currency) : "—"}</td><td>{row.available}</td><td>{row.minimum}</td><td>{row.available <= row.minimum ? "Stock bajo" : "Disponible"}</td></tr>)}
        </tbody></table></div>{!rows.length && <p className="empty-state">No hay productos para los filtros seleccionados.</p>}
      </div>)}
      <DocumentFooter />
    </div>}
    {reportKind !== "rankings" && report && <div className="report-print-content"><DocumentBrand />
      <div className="report-heading"><div><p className="eyebrow">{reportNames[reportKind].toUpperCase()}</p><h2>{report.branchName}</h2><p className="field-hint">Período: {report.from} al {report.to}</p></div><div className="action-row"><button type="button" className="button-secondary" onClick={() => window.print()}>Imprimir</button><button type="button" onClick={exportCsv}>Exportar CSV</button></div></div>
      {visual && reportKind === "general" && visualError && <p role="alert" className="form-error">{visualError}</p>}
      {visual && reportKind === "general" && visuals && <DashboardCharts data={visuals} alerts={report.stockAlerts ?? []}
        from={report.from ?? from} to={report.to ?? to} />}
      {show("sales") && report.comparison && <div className="admin-metrics report-metrics">
        {report.comparison.metrics.filter(row => row.metric === "Facturación" && row.currency).map(row => <article key={row.currency}>
          <span>Facturación · {row.currency}</span><strong>{currency(row.current, row.currency!)}</strong>
          <small>{row.percent === null ? "Sin base anterior" : `${row.percent.toLocaleString("es-AR", { signDisplay: "exceptZero" })} % respecto del período anterior`}</small>
        </article>)}
      </div>}
      {(show("workshop") || show("inventory")) && <div className="admin-metrics report-metrics">
        {show("workshop") && <article><span>Órdenes ingresadas</span><strong>{report.ordersReceived}</strong><small>Recepcionadas en el período</small></article>}
        {show("workshop") && <article><span>Órdenes cerradas</span><strong>{report.ordersClosed}</strong><small>Estado actual de las ingresadas</small></article>}
        {show("workshop") && <article><span>Órdenes abiertas</span><strong>{report.ordersOpen}</strong><small>{report.ordersOverdue} vencidas al consultar</small></article>}
        {show("inventory") && <article><span>Productos bajo mínimo</span><strong>{report.lowStockProducts}</strong><small>Stock disponible actual</small></article>}
      </div>}

      {report.comparison && (reportKind !== "inventory") && <PeriodComparison comparison={report.comparison}
        include={metric => reportKind === "general" || (reportKind === "workshop" && metric === "Órdenes ingresadas")
          || (reportKind === "sales" && ["Operaciones de venta", "Facturación"].includes(metric))
          || (reportKind === "purchases" && metric === "Compras emitidas")
          || (reportKind === "treasury" && metric === "Flujo neto de tesorería")} />}
      {show("inventory") && report.stockAlerts && <ReplenishmentAlerts alerts={report.stockAlerts} />}
      {show("sales") && <div className="data-panel report-data-panel">
        <div className="data-panel-heading"><strong>Ventas confirmadas</strong><span>Separadas por moneda · No incluye ventas anuladas</span></div>
        {report.salesByCurrency.length ? <div className="data-table-wrap"><table className="data-table"><thead><tr><th>Moneda</th><th>Operaciones</th><th>Facturación</th><th>Ticket promedio</th></tr></thead><tbody>
          {report.salesByCurrency.map(item => <tr key={item.currency}><td><b>{item.currency}</b></td><td>{item.operations}</td><td>{currency(item.revenue, item.currency)}</td><td>{currency(item.averageTicket, item.currency)}</td></tr>)}
        </tbody></table></div> : <p className="empty-state">No hay ventas confirmadas en el período.</p>}
      </div>}

      <div className="report-two-columns">
        {show("purchases") && <div className="data-panel report-data-panel">
          <div className="data-panel-heading"><strong>Compras emitidas</strong><span>Órdenes de compra por moneda</span></div>
          {report.purchasesByCurrency.length ? <div className="data-table-wrap"><table className="data-table"><thead><tr><th>Moneda</th><th>Órdenes</th><th>Total emitido</th></tr></thead><tbody>
            {report.purchasesByCurrency.map(item => <tr key={item.currency}><td><b>{item.currency}</b></td><td>{item.orders}</td><td>{currency(item.issuedTotal, item.currency)}</td></tr>)}
          </tbody></table></div> : <p className="empty-state">No hay órdenes de compra emitidas en el período.</p>}
          <p className="field-hint">Importes de órdenes emitidas; no equivalen necesariamente a pagos realizados ni a gastos devengados.</p>
        </div>}
        {show("treasury") && <div className="data-panel report-data-panel">
          <div className="data-panel-heading"><strong>Movimientos de tesorería</strong><span>Ingresos y egresos registrados</span></div>
          {report.treasuryByCurrency.length ? <div className="data-table-wrap"><table className="data-table"><thead><tr><th>Moneda</th><th>Ingresos</th><th>Egresos</th><th>Neto</th></tr></thead><tbody>
            {report.treasuryByCurrency.map(item => <tr key={item.currency}><td><b>{item.currency}</b><small>{item.movements} movimientos</small></td><td>{currency(item.inflows, item.currency)}</td><td>{currency(item.outflows, item.currency)}</td><td><b>{currency(item.net, item.currency)}</b></td></tr>)}
          </tbody></table></div> : <p className="empty-state">No hay movimientos de tesorería en el período.</p>}
          {branchId && <p className="field-hint">Al filtrar por sucursal se consideran las cuentas de tesorería asignadas a esa sucursal; las cuentas centrales sin sucursal no se atribuyen.</p>}
        </div>}
      </div>
      {(show("workshop") || show("inventory")) && <div className="data-panel report-data-panel">
        <div className="data-panel-heading"><strong>Resumen operativo</strong><span>Órdenes e inventario</span></div>
        <div className="report-summary-list">
          {show("workshop") && <div><span>Órdenes ingresadas en el período</span><b>{report.ordersReceived}</b></div>}
          {show("workshop") && <div><span>Órdenes cerradas actualmente</span><b>{report.ordersClosed}</b></div>}
          {show("workshop") && <div><span>Órdenes abiertas actualmente</span><b>{report.ordersOpen}</b></div>}
          {show("workshop") && <div><span>Órdenes vencidas al momento de consulta</span><b>{report.ordersOverdue}</b></div>}
          {show("inventory") && <div><span>Productos con stock disponible igual o inferior al mínimo</span><b>{report.lowStockProducts}</b></div>}
        </div>
        <p className="field-hint">El estado de las órdenes y el stock son valores actuales consultados al generar el informe, no una reconstrucción histórica al cierre del período. La facturación no representa utilidad neta. El flujo de tesorería refleja movimientos registrados, no una conciliación bancaria.</p>
      </div>}
      <DocumentFooter />
    </div>}
  </section>;
}
