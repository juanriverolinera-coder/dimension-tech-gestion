import { useState } from "react";

const sections = {
  inicio: "Resumen general",
  ordenes: "Órdenes de reparación",
  inventario: "Inventario",
  informes: "Informes y estadísticas",
};

type Section = keyof typeof sections;

const money = new Intl.NumberFormat("es-AR", { style: "currency", currency: "ARS" });
const orders: { state: "REPARACION" | "ENTREGA" | "CERRADA" }[] = [];
const inventory: { stock: number; minimum: number; cost: number }[] = [];
const sales: { total: number; received: number }[] = [];

function Metrics({ entries }: { entries: Record<string, string | number> }) {
  return <div className="demo-metrics">
    {Object.entries(entries).map(([label, value]) => <article key={label}>
      <span>{label}</span><b>{value}</b>
    </article>)}
  </div>;
}

export function DemoPreview() {
  const [section, setSection] = useState<Section>("inicio");
  const revenue = sales.reduce((total, sale) => total + sale.total, 0);
  const received = sales.reduce((total, sale) => total + sale.received, 0);
  const report = {
    "Facturación": money.format(revenue),
    "Cobrado": money.format(received),
    "Saldo pendiente": money.format(revenue - received),
    "Órdenes cerradas": orders.filter(order => order.state === "CERRADA").length,
  };

  function downloadReport() {
    const csv = ["Indicador;Valor", ...Object.entries(report).map(([label, value]) => `${label};${value}`)].join("\n");
    const url = URL.createObjectURL(new Blob(["\uFEFF", csv], { type: "text/csv;charset=utf-8" }));
    const anchor = document.createElement("a");
    anchor.href = url;
    anchor.download = "dimension-tech-informe-demo.csv";
    anchor.click();
    URL.revokeObjectURL(url);
  }

  return <div className="demo-shell">
    <aside className="demo-sidebar">
      <div className="demo-brand"><span className="demo-logo">DT</span><span><b>Dimensión Tech</b><small>GESTIÓN CENTRAL</small></span></div>
      <div className="demo-branch"><span>CASEROS · BUENOS AIRES</span><b>Sucursal principal</b></div>
      <nav>{(Object.keys(sections) as Section[]).map(key => <button key={key}
        className={key === section ? "selected" : ""} onClick={() => setSection(key)}>{sections[key]}</button>)}</nav>
    </aside>
    <main className="demo-main">
      <header className="demo-topbar"><b>{sections[section]}</b></header>
      <div className="demo-content">
        <div className="demo-banner"><span><b>Vista de demostración</b> · Sin conexión a la base operativa.</span><a href="/">Volver al acceso real</a></div>
        <div className="demo-heading">
          <h1>{section === "inicio" ? "Panel de control" : sections[section]}</h1>
          {section === "informes" && <button className="demo-primary" onClick={downloadReport}>Exportar informe CSV</button>}
        </div>
        {section === "inicio" && <>
          <Metrics entries={{
            "Órdenes abiertas": orders.filter(order => order.state !== "CERRADA").length,
            "En reparación": orders.filter(order => order.state === "REPARACION").length,
            "Para entregar": orders.filter(order => order.state === "ENTREGA").length,
            "Ingresos": money.format(received),
          }} />
          <article className="demo-panel"><h2>Últimas órdenes</h2><p>No hay órdenes registradas.</p></article>
        </>}
        {section === "ordenes" && <article className="demo-panel"><p>No hay órdenes registradas.</p></article>}
        {section === "inventario" && <>
          <Metrics entries={{
            "Artículos activos": inventory.length,
            "Stock bajo": inventory.filter(item => item.stock <= item.minimum).length,
            "Valorización de stock": money.format(inventory.reduce((total, item) => total + item.stock * item.cost, 0)),
          }} />
          <article className="demo-panel"><p>No hay artículos registrados.</p></article>
        </>}
        {section === "informes" && <>
          <Metrics entries={report} />
          <article className="demo-panel"><h2>Rankings</h2><p>No hay movimientos para mostrar.</p></article>
        </>}
      </div>
    </main>
  </div>;
}
