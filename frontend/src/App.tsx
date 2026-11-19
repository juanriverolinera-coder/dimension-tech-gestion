import { useState, type FormEvent } from "react";
import { ApiError } from "./api/client";
import { CustomerPage } from "./features/customers/CustomerPage";
import { EquipmentPage } from "./features/equipment/EquipmentPage";
import { OrdersPage } from "./features/orders/OrdersPage";
import { WorkshopPage } from "./features/workshop/WorkshopPage";
import { InventoryPage } from "./features/inventory/InventoryPage";
import { SalesCashPage } from "./features/sales/SalesCashPage";
import { ProcurementTreasuryPage } from "./features/procurement/ProcurementTreasuryPage";
import { useAuth } from "./auth/AuthContext";

const modules = [
  { id: "clientes", title: "Clientes", detail: "Ficha e historial de atención", permission: "clientes.ver" },
  { id: "equipos", title: "Equipos", detail: "Catálogo y datos de dispositivos", permission: "equipos.ver" },
  { id: "ordenes", title: "Recepción y órdenes", detail: "Ingreso, diagnóstico y seguimiento", permission: "ordenes.ver" },
  { id: "taller", title: "Taller y reparaciones", detail: "Tareas técnicas y control de calidad", permission: "intervenciones.ver" },
  { id: "inventario", title: "Inventario", detail: "Repuestos, reservas y movimientos", permission: "inventario.ver" },
  { id: "compras", title: "Compras y proveedores", detail: "Facturas y cuentas por pagar", permission: "compras.ver" },
  { id: "ventas", title: "Ventas", detail: "Ventas, cambios y devoluciones", permission: "ventas.ver" },
  { id: "caja", title: "Caja y cobros", detail: "Operaciones y cierres de caja", permission: "caja.ver" },
  { id: "tesoreria", title: "Tesorería", detail: "Cuentas, transferencias y conciliaciones", permission: "compras.ver" }
];

const workstations = [
  { id: "reception", title: "Recepción", description: "Clientes, equipos, ingreso, fotografías, presupuestos y entregas.", modules: ["clientes", "equipos", "ordenes"] },
  { id: "technical", title: "Taller técnico", description: "Órdenes asignadas, diagnóstico, reparación y control de calidad.", modules: ["taller", "ordenes"] },
  { id: "inventory", title: "Inventario y compras", description: "Existencias, reservas, reposición, proveedores y recepción de compras.", modules: ["inventario", "compras"] },
  { id: "cash", title: "Caja y ventas", description: "Punto de venta, cobros, pagos mixtos, devoluciones y cierres.", modules: ["ventas", "caja"] },
  { id: "treasury", title: "Tesorería", description: "Cuentas, transferencias, pagos a proveedores y conciliaciones.", modules: ["tesoreria", "compras"] },
  { id: "management", title: "Administración y supervisión", description: "Visión transversal, aprobaciones, control y seguimiento según permisos.", modules: ["clientes", "equipos", "ordenes", "taller", "inventario", "compras", "ventas", "caja", "tesoreria"] }
];

function LoginScreen() {
  const { login } = useAuth();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError("");
    setBusy(true);
    try {
      await login(email.trim(), password);
    } catch (reason) {
      setError(reason instanceof ApiError ? reason.message : "No se pudo iniciar sesión.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <main className="login-layout">
      <section className="login-brand">
        <div className="brand-symbol">DT</div>
        <p className="eyebrow">DIMENSIÓN TECH</p>
        <h1>Gestión central</h1>
        <p className="muted">Todo el taller, conectado en un solo lugar.</p>
        <div className="login-decoration" aria-hidden="true"><span /><span /><span /></div>
      </section>
      <section className="login-panel">
        <div className="panel-heading">
          <p className="eyebrow">ACCESO AL SISTEMA</p>
          <h2>Ingresar</h2>
          <p className="muted">Usá las credenciales asignadas por el administrador.</p>
        </div>
        <form onSubmit={submit}>
          <label htmlFor="email">Correo electrónico</label>
          <input id="email" type="email" autoComplete="username" required maxLength={254}
            value={email} onChange={(event) => setEmail(event.target.value)} />
          <label htmlFor="password">Contraseña</label>
          <input id="password" type="password" autoComplete="current-password" required maxLength={128}
            value={password} onChange={(event) => setPassword(event.target.value)} />
          {error && <p className="form-error" role="alert">{error}</p>}
          <button type="submit" disabled={busy}>{busy ? "Ingresando…" : "Ingresar al sistema"}</button>
        </form>
        <p className="security-note">Conexión segura · Acceso según permisos de usuario</p>
      </section>
    </main>
  );
}

function PasswordChangeScreen() {
  const { changePassword, logout } = useAuth();
  const [current, setCurrent] = useState("");
  const [next, setNext] = useState("");
  const [repeat, setRepeat] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError("");
    if (next !== repeat) {
      setError("Las contraseñas nuevas no coinciden.");
      return;
    }
    setBusy(true);
    try {
      await changePassword(current, next);
    } catch (reason) {
      setError(reason instanceof ApiError ? reason.message : "No se pudo actualizar la contraseña.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <main className="login-layout">
      <section className="login-panel password-panel">
        <p className="eyebrow">SEGURIDAD DE LA CUENTA</p>
        <h1>Actualizá tu contraseña</h1>
        <p className="muted">Por seguridad, la credencial provisional debe reemplazarse antes de operar.</p>
        <form onSubmit={submit}>
          <label htmlFor="current-password">Contraseña provisional</label>
          <input id="current-password" type="password" autoComplete="current-password" required value={current}
            onChange={(event) => setCurrent(event.target.value)} />
          <label htmlFor="new-password">Nueva contraseña</label>
          <input id="new-password" type="password" autoComplete="new-password" minLength={12} maxLength={128}
            required value={next} onChange={(event) => setNext(event.target.value)} />
          <label htmlFor="repeat-password">Repetir nueva contraseña</label>
          <input id="repeat-password" type="password" autoComplete="new-password" minLength={12} maxLength={128}
            required value={repeat} onChange={(event) => setRepeat(event.target.value)} />
          <p className="field-hint">Mínimo 12 caracteres, con mayúscula, minúscula y número.</p>
          {error && <p className="form-error" role="alert">{error}</p>}
          <button type="submit" disabled={busy}>{busy ? "Guardando…" : "Actualizar contraseña"}</button>
          <button type="button" className="button-secondary" onClick={() => void logout()}>Cerrar sesión</button>
        </form>
      </section>
    </main>
  );
}

function Dashboard() {
  const { email, permissions, logout } = useAuth();
  const [activeModule, setActiveModule] = useState<string | null>(null);
  const visibleModules = modules.filter((module) => permissions.includes(module.permission));
  const availableWorkstations = workstations.map((station) => ({ ...station, availableModules: station.modules.map((id) => modules.find((module) => module.id === id)).filter((module): module is (typeof modules)[number] => module !== undefined && visibleModules.some((item) => item.id === module.id)) })).filter((station) => station.availableModules.length > 0);
  const [activeWorkstation, setActiveWorkstation] = useState("reception");
  const currentWorkstation = availableWorkstations.find((station) => station.id === activeWorkstation) ?? availableWorkstations[0];
  const workstationModules = currentWorkstation?.availableModules ?? [];

  return (
    <div className="app-shell">
      <aside className="sidebar">
        <button type="button" className="brand" aria-label="Dimensión Tech inicio" onClick={() => setActiveModule(null)}>
          <span className="brand-mark">DT</span>
          <span><strong>Dimensión Tech</strong><small>GESTIÓN CENTRAL</small></span>
        </button>
        <div className="nav-caption">PUESTO ACTIVO</div>
        <div className="sidebar-workstation">{currentWorkstation?.title ?? "Sin puesto disponible"}</div>
        <nav aria-label="Módulos del puesto activo">
          <button className={activeModule === null ? "nav-link active" : "nav-link"} onClick={() => setActiveModule(null)}>Resumen</button>
          {workstationModules.map((module) => (
            <button key={module.id}
              className={activeModule === module.id ? "nav-link active" : "nav-link"}
              onClick={() => setActiveModule(module.id)}
              disabled={!["clientes", "equipos", "ordenes", "taller", "inventario", "ventas", "caja", "compras", "tesoreria"].includes(module.id)}>
              {module.title}
            </button>
          ))}
        </nav>
        <div className="sidebar-bottom">
          <span className="status-dot" /> API central · sesión activa
        </div>
      </aside>
      <main className="main-content">
        <header className="topbar">
          <div><span className="topbar-label">{currentWorkstation?.title ?? "PANEL DE CONTROL"}</span><strong>{activeModule === "clientes" ? "Gestión de clientes" : activeModule === "equipos" ? "Catálogo de equipos" : activeModule === "ordenes" ? "Recepción y órdenes" : activeModule === "taller" ? "Seguimiento del taller" : activeModule === "inventario" ? "Gestión de inventario" : activeModule === "ventas" || activeModule === "caja" ? "Ventas y caja" : activeModule === "compras" || activeModule === "tesoreria" ? "Compras y tesorería" : "Resumen del puesto"}</strong></div>
          <div className="user-menu"><span>{email}</span><button className="button-secondary compact" onClick={() => void logout()}>Salir</button></div>
        </header>
        {activeModule === "clientes" ? (
          <CustomerPage permissions={permissions} onBack={() => setActiveModule(null)} />
        ) : activeModule === "equipos" ? (
          <EquipmentPage permissions={permissions} onBack={() => setActiveModule(null)} />
        ) : activeModule === "ordenes" ? (
          <OrdersPage permissions={permissions} onBack={() => setActiveModule(null)} />
        ) : activeModule === "taller" ? (
          <WorkshopPage permissions={permissions} onBack={() => setActiveModule(null)} />
        ) : activeModule === "inventario" ? (
          <InventoryPage permissions={permissions} onBack={() => setActiveModule(null)} />
        ) : activeModule === "ventas" || activeModule === "caja" ? (
          <SalesCashPage permissions={permissions} onBack={() => setActiveModule(null)} />
        ) : activeModule === "compras" || activeModule === "tesoreria" ? (
          <ProcurementTreasuryPage permissions={permissions} onBack={() => setActiveModule(null)} />
        ) : (
          <>
            <section className="welcome">
              <p className="eyebrow">DIMENSIÓN TECH · CASEROS</p>
              <h1>{currentWorkstation?.title ?? "Gestión del taller"}</h1>
              <p className="muted">{currentWorkstation?.description ?? "La plataforma está conectada al backend central."} Los accesos visibles respetan los permisos de tu cuenta.</p>
              <label className="workstation-switch-label" htmlFor="workstation-switch">Cambiar puesto de trabajo</label>
              <select id="workstation-switch" className="workstation-switch" value={currentWorkstation?.id ?? ""} onChange={(event) => { setActiveWorkstation(event.target.value); setActiveModule(null); }}>
                {availableWorkstations.map((station) => <option key={station.id} value={station.id}>{station.title}</option>)}
              </select>
            </section>
            <section className="module-section" id="modulos">
              <div className="section-heading"><div><p className="eyebrow">HERRAMIENTAS DEL PUESTO</p><h2>Accesos de trabajo</h2><p className="muted">Entrá a cada módulo. Las operaciones y autorizaciones continúan verificándose en el servidor.</p></div></div>
              {workstationModules.length === 0
                ? <div className="empty-state">Tu cuenta inició sesión, pero todavía no tiene permisos asignados a los módulos operativos.</div>
                : <div className="module-grid">{workstationModules.map((module, index) => <button key={module.id} className="module-card module-card-action" onClick={() => setActiveModule(module.id)}>
                    <span className="module-number">MÓDULO {String(index + 1).padStart(2, "0")}</span><h3>{module.title}</h3><p>{module.detail}</p><span className="module-status">Abrir módulo →</span>
                  </button>)}</div>}
            </section>
            <section className="module-section workstation-picker-section">
              <div className="section-heading"><div><p className="eyebrow">OTROS PUESTOS</p><h2>Cambiar de área</h2></div></div>
              <div className="workstation-grid">{availableWorkstations.filter((station) => station.id !== currentWorkstation?.id).map((station) => <button className="workstation-card workstation-card-button" key={station.id} onClick={() => { setActiveWorkstation(station.id); setActiveModule(null); }}>
                <div className="workstation-card-heading"><span className="workstation-mark">{station.title.slice(0, 1)}</span><div><h3>{station.title}</h3><p>{station.description}</p></div></div><span className="module-status">Cambiar a este puesto →</span>
              </button>)}</div>
            </section>
            <footer className="app-footer">Los importes, permisos, estados y movimientos se validan siempre en el servidor.</footer>
          </>
        )}
      </main>
    </div>
  );
}

export default function App() {
  const { authenticated, mustChangeCredential } = useAuth();
  if (!authenticated) return <LoginScreen />;
  if (mustChangeCredential) return <PasswordChangeScreen />;
  return <Dashboard />;
}
