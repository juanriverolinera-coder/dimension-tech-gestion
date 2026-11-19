import { useState, type FormEvent } from "react";
import { ApiError } from "./api/client";
import { useAuth } from "./auth/AuthContext";

const modules = [
  { title: "Clientes y equipos", detail: "Ficha e historial de atención", permission: "CLIENTES_VER" },
  { title: "Recepción y órdenes", detail: "Ingreso, diagnóstico y seguimiento", permission: "ORDENES_VER" },
  { title: "Taller y reparaciones", detail: "Tareas técnicas y control de calidad", permission: "INTERVENCIONES_VER" },
  { title: "Inventario", detail: "Repuestos, reservas y movimientos", permission: "INVENTARIO_VER" },
  { title: "Compras y proveedores", detail: "Facturas y cuentas por pagar", permission: "COMPRAS_VER" },
  { title: "Ventas", detail: "Ventas, cambios y devoluciones", permission: "VENTAS_VER" },
  { title: "Caja y cobros", detail: "Operaciones y cierres de caja", permission: "CAJA_VER" },
  { title: "Tesorería", detail: "Cuentas y conciliaciones bancarias", permission: "TESORERIA_VER" }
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
  const visibleModules = modules.filter((module) =>
    permissions.includes(module.permission) || permissions.includes("*")
  );

  return (
    <div className="app-shell">
      <aside className="sidebar">
        <a className="brand" href="/" aria-label="Dimensión Tech inicio">
          <span className="brand-mark">DT</span>
          <span><strong>Dimensión Tech</strong><small>GESTIÓN CENTRAL</small></span>
        </a>
        <div className="nav-caption">OPERACIÓN</div>
        <nav aria-label="Módulos del sistema">
          <a className="nav-link active" href="#inicio">Resumen</a>
          {visibleModules.map((module) => (
            <a className="nav-link" href="#modulos" key={module.permission}>{module.title}</a>
          ))}
        </nav>
        <div className="sidebar-bottom">
          <span className="status-dot" /> API central · sesión activa
        </div>
      </aside>
      <main className="main-content">
        <header className="topbar">
          <div><span className="topbar-label">PANEL DE CONTROL</span><strong>Resumen operativo</strong></div>
          <div className="user-menu"><span>{email}</span><button className="button-secondary compact" onClick={() => void logout()}>Salir</button></div>
        </header>
        <section className="welcome">
          <p className="eyebrow">DIMENSIÓN TECH · CASEROS</p>
          <h1>Gestión del taller</h1>
          <p className="muted">La plataforma está conectada al backend central. Los módulos se habilitan según los permisos de tu cuenta.</p>
        </section>
        <section className="module-section" id="modulos">
          <div className="section-heading"><div><p className="eyebrow">ÁREAS DE TRABAJO</p><h2>Módulos disponibles</h2></div></div>
          {visibleModules.length === 0
            ? <div className="empty-state">Tu cuenta inició sesión, pero todavía no tiene permisos asignados a los módulos operativos.</div>
            : <div className="module-grid">{visibleModules.map((module, index) => (
              <article className="module-card" key={module.permission}>
                <span className="module-number">{String(index + 1).padStart(2, "0")}</span>
                <h3>{module.title}</h3><p>{module.detail}</p>
                <span className="module-status">Base de interfaz · integración en curso</span>
              </article>
            ))}</div>}
        </section>
        <footer className="app-footer">Los importes, permisos, estados y movimientos se validan siempre en el servidor.</footer>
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
