import { useState } from "react";

type Section = "inicio" | "ordenes" | "orden" | "informes" | "inventario";

const money = (value: number) => new Intl.NumberFormat("es-AR", { style: "currency", currency: "ARS", maximumFractionDigits: 0 }).format(value);

const order = {
  number: "OT-2026-00428",
  date: "27/11/2026 · 09:42",
  customer: "María Fernández",
  phone: "11 5555-0182",
  email: "maria.fernandez@example.com",
  device: "Samsung Galaxy A54 5G",
  imei: "356789104523671",
  color: "Grafito",
  condition: "Marcas leves de uso en tapa trasera. Pantalla sin roturas.",
  reported: "El equipo no carga correctamente. Hay que mover el cable para que haga contacto.",
  diagnosis: "Centro de carga con desgaste y falso contacto. Se recomienda reemplazo del módulo de carga y limpieza interna.",
  work: "Reemplazo de placa secundaria de carga, limpieza de conectores y prueba de carga.",
  part: "Placa de carga Samsung A54",
  labor: 38000,
  parts: 24500,
  deposit: 20000,
  status: "Presupuesto aprobado"
};

export function DemoPreview() {
  const [section, setSection] = useState<Section>("inicio");
  const [period, setPeriod] = useState("noviembre");
  const total = order.labor + order.parts;
  const nav = (next: Section) => setSection(next);

  function downloadReport() {
    const rows = [
      ["Indicador", "Valor"],
      ["Órdenes ingresadas", "48"],
      ["Órdenes entregadas", "36"],
      ["En reparación", "8"],
      ["Pendientes de repuesto", "4"],
      ["Facturación del período", "ARS 2.845.000"],
      ["Cobros recibidos", "ARS 2.210.000"],
      ["Saldo pendiente", "ARS 635.000"]
    ];
    const csv = rows.map(row => row.map(value => '"' + value.replaceAll('"', '""') + '"').join(";")).join("\n");
    const url = URL.createObjectURL(new Blob(["\\uFEFF" + csv], { type: "text/csv;charset=utf-8" }));
    const anchor = document.createElement("a");
    anchor.href = url;
    anchor.download = "dimension-tech-informe-noviembre-2026.csv";
    anchor.click();
    URL.revokeObjectURL(url);
  }

  return <div className="demo-shell">
    <aside className="demo-sidebar">
      <div className="demo-brand"><span className="demo-logo">DT</span><span><b>Dimensión Tech</b><small>GESTIÓN CENTRAL</small></span></div>
      <div className="demo-branch"><span>CASEROS · BUENOS AIRES</span><b>Sucursal principal</b></div>
      <div className="demo-nav-label">ESPACIO DE TRABAJO</div>
      <nav>
        <button className={section === "inicio" ? "selected" : ""} onClick={() => nav("inicio")}><i>⌂</i> Resumen general</button>
        <button className={section === "ordenes" || section === "orden" ? "selected" : ""} onClick={() => nav("ordenes")}><i>▤</i> Órdenes de reparación</button>
        <button className={section === "inventario" ? "selected" : ""} onClick={() => nav("inventario")}><i>▦</i> Inventario</button>
        <button className={section === "informes" ? "selected" : ""} onClick={() => nav("informes")}><i>▥</i> Informes y estadísticas</button>
      </nav>
      <div className="demo-side-bottom"><span className="demo-live-dot"/> Vista interactiva · Datos ficticios</div>
    </aside>
    <main className="demo-main">
      <header className="demo-topbar">
        <div><span>DIMENSIÓN TECH / CASEROS</span><b>{section === "inicio" ? "Resumen general" : section === "ordenes" ? "Órdenes de reparación" : section === "orden" ? "Detalle de orden" : section === "inventario" ? "Inventario" : "Informes y estadísticas"}</b></div>
        <div className="demo-user"><span className="demo-avatar">AD</span><span><b>Administrador</b><small>Acceso de demostración</small></span></div>
      </header>
      <div className="demo-content">
        <div className="demo-banner"><span><b>VISTA DE DEMOSTRACIÓN</b> · Información ficticia, sin conexión a la base operativa.</span><a href="/">Volver al acceso real ↗</a></div>
        {section === "inicio" && <section>
          <div className="demo-heading"><div><p className="demo-eyebrow">VIERNES 27 DE NOVIEMBRE DE 2026</p><h1>Panel de control</h1><p>El estado del taller y la actividad comercial en un solo lugar.</p></div><button className="demo-primary" onClick={() => nav("orden")}>＋ Ver orden de ejemplo</button></div>
          <div className="demo-metrics">
            <article><span>Órdenes abiertas</span><b>12</b><small className="up">+3 esta semana</small><em>▤</em></article>
            <article><span>En reparación</span><b>8</b><small>4 esperando repuestos</small><em>⚙</em></article>
            <article><span>Para entregar</span><b>5</b><small className="up">2 listas hoy</small><em>✓</em></article>
            <article><span>Ingresos del mes</span><b>$2,84 M</b><small className="up">+12,8% vs. octubre</small><em>$</em></article>
          </div>
          <div className="demo-grid-main">
            <article className="demo-panel demo-wide"><div className="demo-panel-head"><div><h2>Actividad del taller</h2><p>Órdenes ingresadas durante los últimos 7 días</p></div><span className="demo-tag">Última semana</span></div><div className="demo-chart"><div className="demo-y"><span>20</span><span>15</span><span>10</span><span>5</span><span>0</span></div><div className="demo-bars">{[["Lun",9],["Mar",14],["Mié",11],["Jue",18],["Vie",15],["Sáb",7],["Dom",3]].map(([day,value])=><div className="demo-bar-col" key={String(day)}><b style={{height:(Number(value)*5)+"%"}}/><small>{day}</small></div>)}</div></div></article>
            <article className="demo-panel"><div className="demo-panel-head"><div><h2>Estado de órdenes</h2><p>Distribución actual</p></div></div><div className="demo-status-list"><div><span className="dot blue"/> Recibidas <b>3</b></div><div><span className="dot amber"/> Diagnóstico <b>4</b></div><div><span className="dot purple"/> Reparación <b>8</b></div><div><span className="dot green"/> Listas para entregar <b>5</b></div></div><button className="demo-text-button" onClick={() => nav("ordenes")}>Ver todas las órdenes →</button></article>
          </div>
          <article className="demo-panel demo-recent"><div className="demo-panel-head"><div><h2>Últimas órdenes</h2><p>Seguimiento de los trabajos recientes</p></div><button className="demo-text-button" onClick={() => nav("ordenes")}>Ver todas →</button></div><div className="demo-table-wrap"><table><thead><tr><th>N.º ORDEN</th><th>CLIENTE</th><th>EQUIPO</th><th>ESTADO</th><th>IMPORTE</th></tr></thead><tbody><tr onClick={() => nav("orden")}><td><b>OT-2026-00428</b><small>Hoy · 09:42</small></td><td>María Fernández</td><td>Samsung A54 5G</td><td><span className="demo-pill purple">Presupuesto aprobado</span></td><td>{money(total)}</td></tr><tr><td><b>OT-2026-00427</b><small>Hoy · 09:18</small></td><td>Lucas Benítez</td><td>iPhone 12</td><td><span className="demo-pill green">Lista para entregar</span></td><td>{money(92000)}</td></tr><tr><td><b>OT-2026-00426</b><small>Ayer · 17:35</small></td><td>Sofía Ramírez</td><td>Motorola G84</td><td><span className="demo-pill amber">En diagnóstico</span></td><td>Por presupuestar</td></tr></tbody></table></div></article>
        </section>}
        {(section === "ordenes" || section === "orden") && <section>
          <div className="demo-heading"><div><p className="demo-eyebrow">RECEPCIÓN Y SERVICIO TÉCNICO</p><h1>{section === "orden" ? "Orden de reparación" : "Órdenes de reparación"}</h1><p>Registro, diagnóstico, presupuesto y seguimiento de cada dispositivo.</p></div><button className="demo-primary" onClick={() => nav("orden")}>＋ Abrir orden de ejemplo</button></div>
          {section === "ordenes" ? <article className="demo-panel"><div className="demo-filter"><input placeholder="Buscar por orden, cliente o IMEI…"/><select><option>Todos los estados</option><option>En reparación</option><option>Lista para entregar</option></select><button className="demo-primary" onClick={() => nav("orden")}>Abrir ejemplo</button></div><div className="demo-table-wrap"><table><thead><tr><th>ORDEN</th><th>CLIENTE</th><th>DISPOSITIVO</th><th>INGRESO</th><th>ESTADO</th><th>TOTAL</th></tr></thead><tbody><tr onClick={() => nav("orden")}><td><b>OT-2026-00428</b></td><td>María Fernández</td><td>Samsung Galaxy A54</td><td>27/11/2026</td><td><span className="demo-pill purple">Presupuesto aprobado</span></td><td>{money(total)}</td></tr><tr><td><b>OT-2026-00427</b></td><td>Lucas Benítez</td><td>iPhone 12</td><td>27/11/2026</td><td><span className="demo-pill green">Lista para entregar</span></td><td>{money(92000)}</td></tr><tr><td><b>OT-2026-00426</b></td><td>Sofía Ramírez</td><td>Moto G84</td><td>26/11/2026</td><td><span className="demo-pill amber">En diagnóstico</span></td><td>—</td></tr></tbody></table></div></article> : <article className="demo-panel demo-order-sheet" id="demo-print-order">
            <div className="demo-order-actions"><span className="demo-pill purple">Presupuesto aprobado</span><div><button className="demo-secondary" onClick={() => nav("ordenes")}>← Volver</button><button className="demo-primary" onClick={() => window.print()}>Imprimir orden ↗</button></div></div>
            <div className="demo-order-brand"><div><div className="demo-order-logo">DT</div><div><b>DIMENSIÓN TECH</b><small>Servicio técnico especializado · Caseros, Buenos Aires</small><small>Recepción coordinada · Reparación de celulares</small></div></div><div className="demo-order-number"><span>ORDEN DE REPARACIÓN</span><b>{order.number}</b><small>{order.date}</small></div></div>
            <div className="demo-order-section"><h3>01 · Datos del cliente</h3><div className="demo-order-fields"><div><small>Nombre y apellido</small><b>{order.customer}</b></div><div><small>Teléfono</small><b>{order.phone}</b></div><div><small>Correo electrónico</small><b>{order.email}</b></div></div></div>
            <div className="demo-order-section"><h3>02 · Equipo recibido</h3><div className="demo-order-fields"><div><small>Dispositivo</small><b>{order.device}</b></div><div><small>IMEI / Identificador</small><b>{order.imei}</b></div><div><small>Color</small><b>{order.color}</b></div><div className="span-two"><small>Estado físico al ingreso</small><b>{order.condition}</b></div></div></div>
            <div className="demo-order-section"><h3>03 · Falla y diagnóstico</h3><div className="demo-order-note"><small>Falla informada por el cliente</small><p>{order.reported}</p></div><div className="demo-order-note"><small>Diagnóstico técnico</small><p>{order.diagnosis}</p></div></div>
            <div className="demo-order-section"><h3>04 · Trabajo y presupuesto</h3><div className="demo-order-note"><small>Trabajo propuesto</small><p>{order.work}</p></div><table className="demo-cost-table"><tbody><tr><td>Repuesto · {order.part}</td><td>{money(order.parts)}</td></tr><tr><td>Mano de obra</td><td>{money(order.labor)}</td></tr><tr className="total"><td>Total presupuestado</td><td>{money(total)}</td></tr><tr><td>Seña recibida</td><td>{money(order.deposit)}</td></tr><tr className="balance"><td>Saldo pendiente</td><td>{money(total-order.deposit)}</td></tr></tbody></table></div>
            <div className="demo-order-section"><h3>05 · Condiciones de recepción</h3><p className="demo-terms">El cliente declara haber informado la falla indicada y deja el equipo para diagnóstico y/o reparación. El presupuesto requiere aprobación antes de realizar trabajos adicionales. Los datos y valores de este comprobante son ficticios y se utilizan exclusivamente como muestra de diseño.</p><div className="demo-signatures"><div>Firma del cliente</div><div>Recepción Dimensión Tech</div></div></div>
            <div className="demo-order-footer">DIMENSIÓN TECH · COMPROBANTE DE EJEMPLO · {order.number}</div>
          </article>}
        </section>}
        {section === "inventario" && <section><div className="demo-heading"><div><p className="demo-eyebrow">REPUESTOS Y ACCESORIOS</p><h1>Inventario</h1><p>Existencias, costo, precio de venta y alertas de reposición.</p></div><button className="demo-primary">＋ Nuevo artículo</button></div><article className="demo-panel"><div className="demo-metrics compact-metrics"><article><span>Artículos activos</span><b>286</b><small>Catálogo general</small></article><article><span>Stock bajo</span><b>14</b><small className="warning">Requieren reposición</small></article><article><span>Valorización de stock</span><b>$8,42 M</b><small>Al costo</small></article></div><div className="demo-table-wrap"><table><thead><tr><th>ARTÍCULO</th><th>CÓDIGO</th><th>STOCK</th><th>MÍNIMO</th><th>COSTO</th><th>PRECIO</th><th>ESTADO</th></tr></thead><tbody><tr><td><b>Placa de carga Samsung A54</b></td><td>REP-SAM-A54-CH</td><td>2</td><td>3</td><td>$24.500</td><td>$38.000</td><td><span className="demo-pill amber">Stock bajo</span></td></tr><tr><td><b>Módulo pantalla iPhone 12</b></td><td>MOD-IP12-OLED</td><td>5</td><td>2</td><td>$68.000</td><td>$98.000</td><td><span className="demo-pill green">Disponible</span></td></tr><tr><td><b>Batería Motorola G84</b></td><td>BAT-MOT-G84</td><td>0</td><td>2</td><td>$19.800</td><td>$32.000</td><td><span className="demo-pill red">Sin stock</span></td></tr></tbody></table></div></article></section>}
        {section === "informes" && <section><div className="demo-heading"><div><p className="demo-eyebrow">ADMINISTRACIÓN · INDICADORES</p><h1>Informes y estadísticas</h1><p>Información para controlar el taller y tomar decisiones.</p></div><button className="demo-primary" onClick={downloadReport}>↓ Exportar informe CSV</button></div><div className="demo-report-toolbar"><label>Período del informe <select value={period} onChange={e => setPeriod(e.target.value)}><option value="noviembre">Noviembre 2026</option><option value="octubre">Octubre 2026</option><option value="septiembre">Septiembre 2026</option></select></label><button className="demo-secondary" onClick={() => window.print()}>Imprimir informe</button></div><div className="demo-metrics"><article><span>Facturación</span><b>$2.845.000</b><small>Ventas y reparaciones</small></article><article><span>Cobrado</span><b>$2.210.000</b><small>77,7% de lo facturado</small></article><article><span>Saldo pendiente</span><b>$635.000</b><small>Por cobrar</small></article><article><span>Órdenes cerradas</span><b>36</b><small>De 48 ingresadas</small></article></div><div className="demo-grid-main"><article className="demo-panel"><div className="demo-panel-head"><div><h2>Rendimiento operativo</h2><p>Indicadores del período seleccionado</p></div></div><div className="demo-kpi-list"><div><span>Órdenes ingresadas</span><b>48</b></div><div><span>Órdenes entregadas</span><b>36</b></div><div><span>En reparación</span><b>8</b></div><div><span>Pendientes de repuesto</span><b>4</b></div><div><span>Tiempo medio de resolución</span><b>2,4 días</b></div></div></article><article className="demo-panel"><div className="demo-panel-head"><div><h2>Resumen económico</h2><p>Montos expresados en pesos argentinos</p></div></div><div className="demo-kpi-list"><div><span>Reparaciones</span><b>$1.980.000</b></div><div><span>Venta de accesorios</span><b>$865.000</b></div><div><span>Costo de repuestos</span><b>$742.000</b></div><div><span>Mano de obra</span><b>$1.238.000</b></div><div><span>Margen bruto estimado</span><b>$1.603.000</b></div></div></article></div><p className="demo-disclaimer">Los indicadores de esta demostración son datos ilustrativos. En la versión operativa, los informes se calculan con movimientos y documentos reales del sistema.</p></section>}
      </div>
    </main>
  </div>;
}
