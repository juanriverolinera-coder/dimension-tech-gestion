import { NavLink, Route, Routes } from "react-router-dom";

const sections = [
  ["Inicio", "/"],
  ["Clientes", "/clientes"],
  ["Recepción y órdenes", "/ordenes"],
  ["Taller", "/taller"],
  ["Inventario", "/inventario"],
  ["Compras", "/compras"],
  ["Ventas", "/ventas"],
  ["Caja", "/caja"],
  ["Tesorería", "/tesoreria"]
] as const;

function Placeholder({ title }: { title: string }) {
  return <section className="panel"><p className="eyebrow">DIMENSIÓN TECH · GESTIÓN</p><h1>{title}</h1><p className="muted">Módulo preparado para conectarse al contrato API aprobado. No se simulan operaciones ni saldos.</p><div className="notice">La integración funcional se habilitará cuando el backend central publique y congele este contrato.</div></section>;
}

export default function App() {
  return <div className="app-shell">
    <aside className="sidebar">
      <div className="brand"><span className="brand-mark">DT</span><div><strong>Dimensión Tech</strong><small>GESTIÓN CENTRAL</small></div></div>
      <nav aria-label="Navegación principal">{sections.map(([label, path]) => <NavLink key={path} to={path} end={path === "/"}>{label}</NavLink>)}</nav>
      <div className="sidebar-foot">Backend central · API v1<br/>Acceso sujeto a permisos del servidor</div>
    </aside>
    <main className="main-content">
      <header className="topbar"><span>Panel de gestión</span><span className="connection"><i /> Entorno de desarrollo</span></header>
      <Routes>
        <Route path="/" element={<Placeholder title="Resumen operativo" />} />
        <Route path="/clientes" element={<Placeholder title="Clientes" />} />
        <Route path="/ordenes" element={<Placeholder title="Recepción y órdenes" />} />
        <Route path="/taller" element={<Placeholder title="Taller y reparaciones" />} />
        <Route path="/inventario" element={<Placeholder title="Inventario" />} />
        <Route path="/compras" element={<Placeholder title="Compras y proveedores" />} />
        <Route path="/ventas" element={<Placeholder title="Ventas" />} />
        <Route path="/caja" element={<Placeholder title="Caja" />} />
        <Route path="/tesoreria" element={<Placeholder title="Tesorería" />} />
        <Route path="*" element={<Placeholder title="Sección no encontrada" />} />
      </Routes>
    </main>
  </div>;
}