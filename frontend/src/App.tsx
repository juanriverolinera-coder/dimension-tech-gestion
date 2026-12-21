import { LaborRates } from "./features/workshop/LaborRates";
import { AdminCatalog } from "./features/QuickAdd";
import type { Shortage } from "./features/admin/ShortageReport";
import { useQuery } from "@tanstack/react-query";
import { IntegrationsPage } from "./features/admin/IntegrationsPage";
import { ManagementDashboard } from "./features/admin/ManagementDashboard";
import { InternalAssets } from "./features/admin/InternalAssets";
import { ConfigurationPanel } from "./features/configuration/ConfigurationPanel";
import { useEffect, useState, type FormEvent } from "react";
import { ApiError, apiRequest } from "./api/client";
import { CustomerPage } from "./features/customers/CustomerPage";
import { EquipmentPage } from "./features/equipment/EquipmentPage";
import { OrdersPage } from "./features/orders/OrdersPage";
import { WorkshopPage } from "./features/workshop/WorkshopPage";
import { InventoryPage } from "./features/inventory/InventoryPage";
import { SalesCashPage } from "./features/sales/SalesCashPage";
import { ProcurementTreasuryPage } from "./features/procurement/ProcurementTreasuryPage";
import { isWebTerminalRecognized, useAuth } from "./auth/AuthContext";
import { MiLegajoPage, RrhhPage } from "./features/rrhh/RrhhPage";
import { ReportsPage } from "./features/admin/ReportsPage";
import { BrandLogo, useBranding } from "./features/branding/Branding";
import { AdminPage } from "./features/admin/AdminPage";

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
  { id: "technical", title: "Taller técnico", description: "Órdenes asignadas, diagnóstico, reparación y control de calidad.", modules: ["taller", "ordenes", "equipos"] },
  { id: "inventory", title: "Inventario y compras", description: "Existencias, reservas, reposición, proveedores y recepción de compras.", modules: ["inventario", "compras"] },
  { id: "cash", title: "Caja y ventas", description: "Punto de venta, cobros, pagos mixtos, devoluciones y cierres.", modules: ["ventas", "caja"] },
  { id: "treasury", title: "Tesorería", description: "Cuentas, transferencias, pagos a proveedores y conciliaciones.", modules: ["tesoreria", "compras"] },
  { id: "management", title: "Administración y supervisión", description: "Indicadores, informes y control central del negocio.", modules: [] }
];

type BootstrapResult = {
  administratorId: string;
  email: string;
  organizationId: string;
  branchId: string;
  message: string;
};

function FirstSetupScreen() {
  const [token, setToken] = useState("");
  const [firstName, setFirstName] = useState("");
  const [lastName, setLastName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [repeatPassword, setRepeatPassword] = useState("");
  const [organizationLegalName, setOrganizationLegalName] = useState("");
  const [organizationName, setOrganizationName] = useState("Dimensión Tech");
  const [branchCode, setBranchCode] = useState("CASEROS");
  const [branchName, setBranchName] = useState("Dimensión Tech - Caseros");
  const [branchAddress, setBranchAddress] = useState("");
  const [locality, setLocality] = useState("Caseros");
  const [province, setProvince] = useState("Buenos Aires");
  const [error, setError] = useState("");
  const [result, setResult] = useState<BootstrapResult | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError("");
    if (password !== repeatPassword) {
      setError("Las contraseñas no coinciden.");
      return;
    }
    if (password.length < 12 || !/[A-Z]/.test(password)
        || !/[a-z]/.test(password) || !/[0-9]/.test(password)) {
      setError("La contraseña debe tener al menos 12 caracteres, con mayúscula, minúscula y número.");
      return;
    }
    setBusy(true);
    try {
      const created = await apiRequest<BootstrapResult>("/bootstrap/first-administrator", {
        method: "POST",
        headers: { "X-Installation-Bootstrap-Token": token },
        body: JSON.stringify({
          firstName, lastName, email, password, organizationLegalName,
          organizationName, branchCode, branchName, branchAddress, locality, province
        })
      });
      setResult(created);
      setToken("");
      setPassword("");
      setRepeatPassword("");
    } catch (reason) {
      setError(reason instanceof ApiError
        ? reason.message
        : "No se pudo completar la configuración inicial. Revisá los datos e intentá nuevamente.");
    } finally {
      setBusy(false);
    }
  }

  if (result) {
    return (
      <main className="login-layout setup-layout">
        <section className="login-panel password-panel setup-panel">
          <p className="eyebrow">DIMENSIÓN TECH · INSTALACIÓN</p>
          <h1>Administración inicial creada</h1>
          <p className="muted">La empresa, la sucursal de Caseros y la cuenta de administración ya están registradas.</p>
          <p><strong>Cuenta:</strong> {result.email}</p>
          <p className="security-note">Por seguridad, el código de instalación ya no se puede volver a utilizar. El responsable de instalación debe retirarlo de la configuración del servidor.</p>
          <button type="button" onClick={() => window.location.assign("/")}>Ir al ingreso del sistema</button>
        </section>
      </main>
    );
  }

  return (
    <main className="login-layout setup-layout">
      <section className="login-panel password-panel setup-panel">
        <p className="eyebrow">DIMENSIÓN TECH · PRIMERA INSTALACIÓN</p>
        <h1>Configurar el acceso principal</h1>
        <p className="muted">Completá estos datos para crear la cuenta que administrará el sistema. Esta operación solo puede realizarse una vez.</p>
        <form onSubmit={submit}>
          <label htmlFor="setup-token">Código de instalación</label>
          <input id="setup-token" type="password" autoComplete="off" required minLength={32}
            value={token} onChange={(event) => setToken(event.target.value)} />
          <label htmlFor="setup-first-name">Nombre del administrador</label>
          <input id="setup-first-name" required maxLength={120} value={firstName}
            onChange={(event) => setFirstName(event.target.value)} />
          <label htmlFor="setup-last-name">Apellido</label>
          <input id="setup-last-name" required maxLength={120} value={lastName}
            onChange={(event) => setLastName(event.target.value)} />
          <label htmlFor="setup-email">Correo para ingresar</label>
          <input id="setup-email" type="email" autoComplete="username" required maxLength={254}
            value={email} onChange={(event) => setEmail(event.target.value)} />
          <label htmlFor="setup-password">Crear contraseña</label>
          <input id="setup-password" type="password" autoComplete="new-password" required minLength={12} maxLength={128}
            value={password} onChange={(event) => setPassword(event.target.value)} />
          <label htmlFor="setup-repeat-password">Repetir contraseña</label>
          <input id="setup-repeat-password" type="password" autoComplete="new-password" required minLength={12} maxLength={128}
            value={repeatPassword} onChange={(event) => setRepeatPassword(event.target.value)} />
          <p className="field-hint">Usá al menos 12 caracteres, con mayúscula, minúscula y número.</p>
          <label htmlFor="setup-legal-name">Razón social legal del titular</label>
          <input id="setup-legal-name" required maxLength={180} value={organizationLegalName}
            onChange={(event) => setOrganizationLegalName(event.target.value)} />
          <label htmlFor="setup-trade-name">Nombre comercial</label>
          <input id="setup-trade-name" maxLength={180} value={organizationName}
            onChange={(event) => setOrganizationName(event.target.value)} />
          <label htmlFor="setup-branch-code">Código de sucursal</label>
          <input id="setup-branch-code" required maxLength={24} value={branchCode}
            onChange={(event) => setBranchCode(event.target.value.toUpperCase())} />
          <label htmlFor="setup-branch-name">Nombre de sucursal</label>
          <input id="setup-branch-name" required maxLength={100} value={branchName}
            onChange={(event) => setBranchName(event.target.value)} />
          <label htmlFor="setup-branch-address">Domicilio del local (opcional)</label>
          <input id="setup-branch-address" maxLength={180} value={branchAddress}
            onChange={(event) => setBranchAddress(event.target.value)} />
          <label htmlFor="setup-locality">Localidad</label>
          <input id="setup-locality" maxLength={100} value={locality}
            onChange={(event) => setLocality(event.target.value)} />
          <label htmlFor="setup-province">Provincia</label>
          <input id="setup-province" maxLength={100} value={province}
            onChange={(event) => setProvince(event.target.value)} />
          {error && <p className="form-error" role="alert">{error}</p>}
          <button type="submit" disabled={busy}>{busy ? "Creando administración…" : "Crear administración inicial"}</button>
        </form>
        <p className="security-note">El código y la contraseña se envían únicamente al servidor protegido. No se guardan en este navegador.</p>
      </section>
    </main>
  );
}

function LoginScreen() {
  const { login } = useAuth();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [pairingCode, setPairingCode] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  const [recognized, setRecognized] = useState<boolean | null>(null);
  const [showPairing, setShowPairing] = useState(false);
  const showPairingField = recognized === false || showPairing;

  useEffect(() => {
    let active = true;
    void isWebTerminalRecognized()
      .then((result) => { if (active) setRecognized(result); })
      .catch(() => { if (active) setRecognized(false); });
    return () => { active = false; };
  }, []);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError("");
    setBusy(true);
    try {
      await login(email.trim(), password, showPairingField ? pairingCode : "");
    } catch (reason) {
      setError(reason instanceof ApiError && reason.status === 401 ? "Credenciales incorrectas."
        : reason instanceof ApiError ? reason.message : "No se pudo iniciar sesión.");
      if (reason instanceof ApiError && reason.status === 403 && recognized) {
        setRecognized(await isWebTerminalRecognized().catch(() => false));
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <main className="login-layout">
      <section className="login-brand">
        <BrandLogo />
        <h1>Gestión central</h1>
        <LoginSlogan />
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
          {showPairingField && <>
            <label htmlFor="pairing-code">Código de vinculación del equipo (solo empleados)</label>
            <input id="pairing-code" type="text" autoComplete="one-time-code" autoCapitalize="none" autoCorrect="off" spellCheck={false} maxLength={32}
              value={pairingCode} onChange={(event) => setPairingCode(event.target.value)}
              placeholder="Ingresá el código entregado por Administración" />
          </>}
          {recognized && !showPairing && <button type="button" className="button-secondary compact"
            onClick={() => setShowPairing(true)}>Vincular otro dispositivo</button>}
          {error && <p className="form-error" role="alert">{error}</p>}
          <button type="submit" disabled={busy || recognized === null}>{busy ? "Ingresando…" : "Ingresar al sistema"}</button>
        </form>
        <p className="security-note">Conexión segura · Acceso según permisos de usuario</p>
        {import.meta.env.DEV && <a className="demo-login-link" href="/?demo=1">Ver demostración interactiva del sistema →</a>}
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
      setError(reason instanceof Error ? reason.message : "No se pudo actualizar la contraseña.");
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

function LoginSlogan() {
  const { branding } = useBranding();
  return branding.slogan ? <p>{branding.slogan}</p> : null;
}

const businessNav = [
  ["informes", "Informes"], ["rrhh", "Recursos Humanos / Personal"], ["inventario", "Inventario"], ["proveedores", "Proveedores"],
  ["tesoreria", "Finanzas (Caja y Bancos)"], ["activos", "Equipos (Notebooks y Teléfonos operativos)"],
] as const;
const configNav = [
  ["comercio", "Comercio y Sucursales"], ["identidad", "Logos e Identidad"],
  ["impresion", "Impresoras y Comprobantes"], ["android-apk", "App Android (APK)"],
  ["integraciones", "Integraciones"], ["tarifario", "Lista de precios de mano de obra"],
] as const;

function Dashboard() {
  const { email, permissions, workContext, logout } = useAuth();
  const { branding } = useBranding();
  const isAdmin = workContext?.isAdministrator === true;
  const canConfigure = permissions.includes("configuracion.administrar");
  const { data: branches = [] } = useQuery({
    queryKey: ["admin-branches"],
    queryFn: async ({ signal }) => (await apiRequest<{ id: string; name: string; status: string }[]>("/admin/branches", { signal }))
      .filter(row => /^ACTIV[AO]$/i.test(row.status)),
    enabled: isAdmin,
  });
  const [branchSelection, setSelectedBranch] = useState("");
  const [shortage, setShortage] = useState<Shortage>();
  const selectedBranch = branches.some(branch => branch.id === branchSelection) ? branchSelection : "";
  const [activeModule, setActiveModule] = useState<string | null>(null);
  const [businessOpen, setBusinessOpen] = useState(true);
  const [configOpen, setConfigOpen] = useState(true);
  const [financeSection, setFinanceSection] = useState<"banks" | "cash">("banks");
  const [manageAccounts, setManageAccounts] = useState(false);
  const adminTitle = [...businessNav, ...configNav].find(([id]) => id === activeModule)?.[1] ?? "Dashboard";
  const [visitedModules, setVisitedModules] = useState<string[]>([]);
  function openModule(moduleId: string) {
    setShortage(undefined);
    setVisitedModules((current) => current.includes(moduleId) ? current : [...current, moduleId]);
    setActiveModule(moduleId);
  }
  const esGerencia = workContext?.roleCode === "GERENCIA" && Boolean(workContext.branchId);
  const puedeGestionarRrhh = workContext?.isAdministrator === true || esGerencia;
  const moduloRrhh = puedeGestionarRrhh ? "rrhh" : "mi-legajo";
  const tituloRrhh = puedeGestionarRrhh ? "RRHH / Personal" : "Mi Legajo";
  const visibleModules = modules.filter((module) =>
    (workContext?.isAdministrator || permissions.includes(module.permission))
    && (module.id !== "tesoreria" || workContext?.isAdministrator)
  );
  const availableWorkstations = workstations.map((station) => ({ ...station, availableModules: station.modules.map((id) => modules.find((module) => module.id === id)).filter((module): module is (typeof modules)[number] => module !== undefined && visibleModules.some((item) => item.id === module.id)) })).filter((station) => station.availableModules.length > 0);
  const currentWorkstation = workContext?.isAdministrator
    ? { id: "management", title: "Administración y supervisión", description: "Indicadores e informes gerenciales, empleados y configuración central.",
        availableModules: visibleModules.filter((module) => module.id === "inventario" && permissions.includes(module.permission)) }
    : availableWorkstations.find((station) => station.title === workContext?.workstationTitle);
  const workstationModules = currentWorkstation ? (isAdmin ? currentWorkstation.availableModules : visibleModules) : [];

  return (
    <div className="app-shell">
      <aside className="sidebar">
        <button type="button" className="brand" aria-label={`${branding.commercialName} inicio`} onClick={() => setActiveModule(null)}>
          <BrandLogo />
        </button>
        {workContext && <label className="dt-branch-select">Sucursal activa
          <select value={isAdmin ? selectedBranch : workContext.branchId ?? ""} disabled={!isAdmin}
            onChange={event => setSelectedBranch(event.target.value)}>
            {isAdmin ? <><option value="">Todas las sucursales</option>{branches.map(branch =>
              <option key={branch.id} value={branch.id}>{branch.name}</option>)}</>
              : <option value={workContext.branchId ?? ""}>{workContext.branchName}</option>}
          </select>
        </label>}
        <div className="nav-caption">PUESTO ACTIVO</div>
        <div className="sidebar-workstation">{currentWorkstation?.title ?? "Sin puesto disponible"}</div>
        <nav aria-label="Módulos del puesto activo">
          {isAdmin ? <>
            <button className={activeModule === null ? "nav-link active" : "nav-link"} aria-current={activeModule === null ? "page" : undefined}
              onClick={() => setActiveModule(null)}>Dashboard</button>
            <details className="erp-nav" open={businessOpen} onToggle={event => setBusinessOpen(event.currentTarget.open)}>
              <summary>Administración del negocio</summary>
              {businessNav.filter(([id]) => id !== "inventario" || permissions.includes("inventario.ver")).map(([id, label]) =>
                <button key={id} className={activeModule === id ? "nav-link active" : "nav-link"}
                  aria-current={activeModule === id ? "page" : undefined} onClick={() => openModule(id)}>{label}</button>)}
            </details>
          </> : <>
          <button className={activeModule === null ? "nav-link active" : "nav-link"} onClick={() => setActiveModule(null)}>Resumen</button>
          {esGerencia && !workContext?.isAdministrator && <button className={activeModule === "informes" ? "nav-link active" : "nav-link"}
            onClick={() => setActiveModule("informes")}>Panel gerencial</button>}
          {workContext && <button className={activeModule === moduloRrhh ? "nav-link active" : "nav-link"}
            onClick={() => setActiveModule(moduloRrhh)}>{tituloRrhh}</button>}
          {!!workstationModules.length && <div className="nav-caption">OPERACIÓN</div>}
          {workstationModules.map((module) => (
            <button key={module.id}
              className={activeModule === module.id ? "nav-link active" : "nav-link"}
              onClick={() => openModule(module.id)}
              disabled={!["clientes", "equipos", "ordenes", "taller", "inventario", "ventas", "caja", "compras", "tesoreria"].includes(module.id)}>
              {module.title}
            </button>
          ))}
          </>}
          {(isAdmin || canConfigure) && <details className="erp-nav" open={configOpen} onToggle={event => setConfigOpen(event.currentTarget.open)}>
              <summary><span aria-hidden="true">⚙️ </span>Configuración</summary>
              {configNav.filter(([id]) => !["integraciones", "tarifario"].includes(id) || isAdmin).map(([id, label]) => <button key={id} className={activeModule === id ? "nav-link active" : "nav-link"}
                aria-current={activeModule === id ? "page" : undefined} disabled={!canConfigure && id !== "tarifario"} onClick={() => openModule(id)}>{label}</button>)}
              {!canConfigure && <p className="nav-caption">Se requiere el permiso de configuración.</p>}
            </details>}
        </nav>
        <div className="sidebar-bottom">
          <span className="status-dot" /> API central · sesión activa
        </div>
      </aside>
      <main className="main-content"><AdminCatalog.Provider value={isAdmin}>
        <header className="topbar">
          <div><span className="topbar-label">{workContext?.branchName ?? "SUCURSAL NO ASIGNADA"}</span><strong>{isAdmin ? adminTitle : activeModule === "informes" ? "Panel gerencial" : activeModule === "configuracion" ? "Configuración" : activeModule === "activos" ? "Activos internos" : activeModule === moduloRrhh ? tituloRrhh : activeModule === "clientes" ? "Gestión de clientes" : activeModule === "equipos" ? "Catálogo de equipos" : activeModule === "ordenes" ? "Recepción y órdenes" : activeModule === "taller" ? "Seguimiento del taller" : activeModule === "inventario" ? "Gestión de inventario" : activeModule === "ventas" || activeModule === "caja" ? "Ventas y caja" : activeModule === "compras" || activeModule === "tesoreria" ? "Compras y tesorería" : "Resumen del puesto"}</strong></div>
          <div className="user-menu"><span>{email}</span><button className="button-secondary compact" onClick={() => void logout()}>Salir</button></div>
        </header>
        {isAdmin && activeModule === null && <section className="workspace-page">
          <header className="workspace-heading"><div><p className="eyebrow">Administración y supervisión</p><h1>Dashboard</h1></div></header>
          <ManagementDashboard branchId={selectedBranch} onPurchase={permissions.some(p => ["compras.crear", "compras.aprobar"].includes(p)) ? row => { setShortage(row); setActiveModule("proveedores"); } : undefined} />
        </section>}
        {!isAdmin && activeModule === null && (
          <>
            <section className="welcome">
              <p className="eyebrow">{branding.commercialName} · {workContext?.branchName ?? "CASEROS"}</p>
              <h1>{currentWorkstation?.title ?? "Gestión del taller"}</h1>
              <p className="muted">{currentWorkstation?.description ?? "La plataforma está conectada al backend central."} Los accesos visibles respetan los permisos de tu cuenta.</p>
              <p className="field-hint">Puesto asignado: <strong>{workContext?.positionName ?? "Sin puesto informado"}</strong>. La sucursal y los permisos están fijados por Administración.</p>
            </section>
            <section className="module-section" id="modulos">
              <div className="section-heading"><div><p className="eyebrow">{workContext?.isAdministrator ? "CONTROL GERENCIAL" : "HERRAMIENTAS DEL PUESTO"}</p><h2>{workContext?.isAdministrator ? "Panel de control" : "Accesos de trabajo"}</h2><p className="muted">{workContext?.isAdministrator ? "Consultá los indicadores, informes y la administración central sin duplicar las pantallas operativas." : "Entrá a cada módulo. Las operaciones y autorizaciones continúan verificándose en el servidor."}</p></div></div>
              {workstationModules.length === 0
                ? <div className="empty-state">{!workContext?.isAdministrator && !currentWorkstation
                    ? "El puesto asignado no coincide con un puesto operativo habilitado. Solicitá a Administración que revise la asignación; no se habilitaron módulos."
                    : "Tu cuenta inició sesión, pero todavía no tiene permisos asignados a los módulos operativos."}</div>
                : <div className="module-grid">{workstationModules.map((module, index) => <button key={module.id} className="module-card module-card-action" onClick={() => openModule(module.id)}>
                    <span className="module-number">MÓDULO {String(index + 1).padStart(2, "0")}</span><h3>{module.title}</h3><p>{module.detail}</p><span className="module-status">Abrir módulo →</span>
                  </button>)}</div>}
            </section>
            <footer className="app-footer">Los importes, permisos, estados y movimientos se validan siempre en el servidor.</footer>
          </>
        )}
        {activeModule === "informes" && isAdmin &&
          <ReportsPage key={selectedBranch} branches={branches} initialBranchId={selectedBranch} />}
        {activeModule === "informes" && esGerencia && workContext?.branchId &&
          <ReportsPage branches={[{ id: workContext.branchId, name: workContext.branchName }]} fixedBranchId={workContext.branchId} />}
        {activeModule === "activos" && isAdmin &&
          <section className="workspace-page" aria-label="Activos internos">
            <InternalAssets key={selectedBranch + branches.length} branches={branches} selectedBranch={selectedBranch} />
            <AdminPage key="terminales" sections={["devices"]} selectedBranch={selectedBranch} isAdministrator onBack={() => setActiveModule(null)} />
          </section>}
        {isAdmin && activeModule === "tarifario" && <LaborRates />}
        {canConfigure && (activeModule === "configuracion" || activeModule === "comercio" ||
          activeModule === "identidad" || activeModule === "impresion" || activeModule === "android-apk" || activeModule === "integraciones") &&
          <section className="workspace-page" aria-label="Configuración">
            <ConfigurationPanel key={activeModule}
              initial={activeModule === "integraciones" ? "integrations" : activeModule === "android-apk" ? "android" : activeModule === "identidad" || activeModule === "impresion" ? "logos" : "fiscal"}
              manageBranches={isAdmin} branchTools={isAdmin && <IntegrationsPage />} />
          </section>}
        {activeModule === "rrhh" && puedeGestionarRrhh && <>
          {isAdmin && <div className="module-tabs" aria-label="Recursos humanos">
            <button type="button" className={!manageAccounts ? "tab active" : "tab"} onClick={() => setManageAccounts(false)}>Legajos digitales</button>
            <button type="button" className={manageAccounts ? "tab active" : "tab"} onClick={() => setManageAccounts(true)}>Puestos y cuentas</button>
          </div>}
          {isAdmin && manageAccounts
            ? <AdminPage key="personal" sections={["positions"]} selectedBranch={selectedBranch} isAdministrator onBack={() => setActiveModule(null)} />
            : <RrhhPage key={selectedBranch} permiteAlta={isAdmin} sucursalAsignada={workContext?.branchId || selectedBranch} onBack={() => setActiveModule(null)} />}
        </>}
        {activeModule === "mi-legajo" && workContext && !puedeGestionarRrhh &&
          <MiLegajoPage onBack={() => setActiveModule(null)} />}
        {visitedModules.includes("clientes") && <div hidden={activeModule !== "clientes"}><CustomerPage permissions={permissions} onBack={() => setActiveModule(null)} /></div>}
        {visitedModules.includes("equipos") && <div hidden={activeModule !== "equipos"}><EquipmentPage permissions={permissions} onBack={() => setActiveModule(null)} /></div>}
        {visitedModules.includes("ordenes") && <div hidden={activeModule !== "ordenes"}><OrdersPage admin={isAdmin} permissions={permissions} onBack={() => setActiveModule(null)} /></div>}
        {visitedModules.includes("taller") && <div hidden={activeModule !== "taller"}><WorkshopPage admin={isAdmin} permissions={permissions} onBack={() => setActiveModule(null)} /></div>}
        {visitedModules.includes("inventario") && <div hidden={activeModule !== "inventario"}><InventoryPage key={selectedBranch} initialBranchId={selectedBranch} sessionBranchId={workContext?.branchId} permissions={permissions} isAdministrator={workContext?.isAdministrator === true} onBack={() => setActiveModule(null)} /></div>}
        {(visitedModules.includes("ventas") || visitedModules.includes("caja")) && <div hidden={activeModule !== "ventas" && activeModule !== "caja"}><SalesCashPage permissions={permissions} onBack={() => setActiveModule(null)} initialSection={activeModule === "caja" ? "cash" : "sales"} /></div>}
        {isAdmin && activeModule === "proveedores" && <ProcurementTreasuryPage key="proveedores" permissions={permissions}
          isAdministrator shortage={shortage} initialSection={shortage ? "purchases" : "suppliers"} allowedSections={["suppliers", "purchases"]} onBack={() => setActiveModule(null)} />}
        {isAdmin && activeModule === "tesoreria" && <>
          {permissions.includes("caja.ver") && <div className="module-tabs" aria-label="Finanzas">
            <button type="button" className={financeSection === "banks" ? "tab active" : "tab"} onClick={() => setFinanceSection("banks")}>Bancos y tesorería</button>
            <button type="button" className={financeSection === "cash" ? "tab active" : "tab"} onClick={() => setFinanceSection("cash")}>Caja y cierres</button>
          </div>}
          {financeSection === "cash" && permissions.includes("caja.ver")
            ? <SalesCashPage permissions={permissions} initialSection="cash" cashOnly onBack={() => setActiveModule(null)} />
            : <ProcurementTreasuryPage key="finanzas" permissions={permissions} isAdministrator
                initialSection="treasury" allowedSections={["treasury"]} onBack={() => setActiveModule(null)} />}
        </>}
        {!isAdmin && (visitedModules.includes("compras") || visitedModules.includes("tesoreria")) && <div hidden={activeModule !== "compras" && activeModule !== "tesoreria"}><ProcurementTreasuryPage permissions={permissions} isAdministrator={Boolean(workContext?.isAdministrator)} onBack={() => setActiveModule(null)} initialSection={activeModule === "tesoreria" ? "treasury" : "purchases"} /></div>}

      </AdminCatalog.Provider></main>
    </div>
  );
}

export default function App() {
  const { authenticated, mustChangeCredential } = useAuth();
  if (window.location.pathname === "/setup") return <FirstSetupScreen />;
  if (!authenticated) return <LoginScreen />;
  if (mustChangeCredential) return <PasswordChangeScreen />;
  return <Dashboard />;
}
