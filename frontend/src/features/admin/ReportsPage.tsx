import { useEffect, useState } from "react";
import { ApiError, apiRequest } from "../../api/client";

type BranchOption = { id: string; name: string };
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
  salesRevenue: number;
  averageTicket: number;
  lowStockProducts: number;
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
function currency(value: number) {
  return new Intl.NumberFormat("es-AR", { style: "currency", currency: "ARS", maximumFractionDigits: 0 }).format(value || 0);
}

export function ReportsPage({ branches }: { branches: BranchOption[] }) {
  const [from, setFrom] = useState(monthStart);
  const [to, setTo] = useState(today);
  const [branchId, setBranchId] = useState("");
  const [report, setReport] = useState<ManagementReport | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  async function generate() {
    setLoading(true);
    setError("");
    try {
      const params = new URLSearchParams({ from, to });
      if (branchId) params.set("branchId", branchId);
      const result = await apiRequest<ManagementReport>(`/admin/reports?${params.toString()}`);
      setReport(result);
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
    const rows = [
      ["Indicador", "Resultado"],
      ["Sucursal", report.branchName],
      ["Desde", report.from],
      ["Hasta", report.to],
      ["Órdenes ingresadas", String(report.ordersReceived)],
      ["Órdenes cerradas", String(report.ordersClosed)],
      ["Órdenes abiertas", String(report.ordersOpen)],
      ["Órdenes vencidas", String(report.ordersOverdue)],
      ["Ventas confirmadas", String(report.salesCount)],
      ["Facturación", String(report.salesRevenue)],
      ["Ticket promedio", String(report.averageTicket)],
      ["Productos bajo mínimo", String(report.lowStockProducts)]
    ];
    const csv = rows.map(row => row.map(value => '"' + value.replaceAll('"', '""') + '"').join(";")).join("\n");
    const url = URL.createObjectURL(new Blob(["\\uFEFF" + csv], { type: "text/csv;charset=utf-8" }));
    const link = document.createElement("a");
    link.href = url;
    link.download = `dimension-tech-informe-${report.from}-${report.to}.csv`;
    link.click();
    URL.revokeObjectURL(url);
  }

  return <section className="management-reports">
    <div className="data-panel">
      <div className="data-panel-heading"><strong>Generador de informes</strong><span>Datos reales del sistema · Solo administración</span></div>
      <div className="form-grid report-filters">
        <label>Desde<input type="date" value={from} max={to} onChange={e => setFrom(e.target.value)} /></label>
        <label>Hasta<input type="date" value={to} min={from} max={today()} onChange={e => setTo(e.target.value)} /></label>
        <label>Sucursal<select value={branchId} onChange={e => setBranchId(e.target.value)}><option value="">Todas las sucursales</option>{branches.map(branch => <option key={branch.id} value={branch.id}>{branch.name}</option>)}</select></label>
        <div className="report-filter-actions"><button type="button" onClick={() => void generate()} disabled={loading || !from || !to || to < from}>{loading ? "Generando…" : "Generar informe"}</button></div>
      </div>
    </div>
    {error && <p className="form-error" role="alert">{error}</p>}
    {loading && !report && <div className="empty-state">Consultando los movimientos del período…</div>}
    {report && <>
      <div className="report-heading"><div><p className="eyebrow">INFORME DE GESTIÓN</p><h2>{report.branchName}</h2><p className="field-hint">Período: {report.from} al {report.to}</p></div><div className="action-row"><button type="button" className="button-secondary" onClick={() => window.print()}>Imprimir</button><button type="button" onClick={exportCsv}>Exportar CSV</button></div></div>
      <div className="admin-metrics report-metrics">
        <article><span>Órdenes ingresadas</span><strong>{report.ordersReceived}</strong><small>En el período</small></article>
        <article><span>Órdenes cerradas</span><strong>{report.ordersClosed}</strong><small>Finalizadas</small></article>
        <article><span>Órdenes abiertas</span><strong>{report.ordersOpen}</strong><small>{report.ordersOverdue} vencidas</small></article>
        <article><span>Facturación</span><strong>{currency(report.salesRevenue)}</strong><small>{report.salesCount} ventas confirmadas</small></article>
      </div>
      <div className="data-panel">
        <div className="data-panel-heading"><strong>Resumen operativo y comercial</strong><span>Valores calculados en el servidor</span></div>
        <div className="report-summary-list">
          <div><span>Ventas confirmadas</span><b>{report.salesCount}</b></div>
          <div><span>Ticket promedio</span><b>{currency(report.averageTicket)}</b></div>
          <div><span>Órdenes vencidas</span><b>{report.ordersOverdue}</b></div>
          <div><span>Productos bajo stock mínimo</span><b>{report.lowStockProducts}</b></div>
        </div>
        <p className="field-hint">La facturación suma ventas confirmadas no anuladas. No representa utilidad neta ni cobros conciliados; esos informes contables requieren consolidar costos, pagos y movimientos financieros del período.</p>
      </div>
    </>}
  </section>;
}
