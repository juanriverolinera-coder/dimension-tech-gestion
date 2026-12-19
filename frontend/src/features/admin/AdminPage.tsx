import { actualizarTitular, EquipoDirecto, guardarEquipo } from "../rrhh/EquipoAsignado";
import type { Empleado } from "../rrhh/rrhhApi";
import { publicText } from "../../lib/publicText";
import { InternalAssets } from "./InternalAssets";
import { ConfigurationPanel } from "../configuration/ConfigurationPanel";
import { useCallback, useEffect, useState, type FormEvent } from "react";
import { ApiError, apiRequest } from "../../api/client";
import { ReportsPage } from "./ReportsPage";
import { IntegrationsPage } from "./IntegrationsPage";

type Branch = { id: string; code: string; name: string; address?: string; city?: string; province?: string; status: string; employeeCount: number; deviceCount: number };
type Organization = { id: string; name: string };
type Area = { id: string; name: string };
type PermissionProfile = { id: string; code: string; name: string };
type Indicator = { branchId: string; branchName: string; openOrders: number; overdueOrders: number; salesToday: number; openCashSessions: number; lowStockProducts: number };
type Position = { id: string; code: string; name: string; areaName: string; roleCode: string; roleName: string };
type Employee = { employeeId: string; personId: string; userId?: string; name: string; email?: string; employeeCode: string; status: string; branchId?: string; branchName?: string; positionId?: string; positionName?: string; roleCode?: string };
type Device = { assignedEmployeeId?: string | null; assignedEmployeeName?: string; deviceType?: string; id: string; name: string; platform: string; confidence: string; userId?: string; employeeName: string; branchId?: string; branchName?: string; branchCode?: string; workstationCode?: string; registeredAt?: string; lastSeenAt?: string; revoked: boolean };
type Pairing = { code: string; expiresAt: string; branchId: string; workstationCode: string };
type CreatedUser = { userId: string; email: string; temporaryCredential: string; temporaryCredentialExpiresAt: string };
type CreatedEmployee = { employeeId: string; personId: string; name: string; employeeCode: string };

const workstationOptions = [
  ["RECEPCION", "Recepción"], ["TALLER_TECNICO", "Taller técnico"],
  ["INVENTARIO_COMPRAS", "Inventario y compras"], ["CAJA_VENTAS", "Caja y ventas"], ["TESORERIA", "Tesorería"]
] as const;

function errorMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : error instanceof Error ? error.message : "No se pudo completar la operación.";
}

type AdminTab = "dashboard" | "branches" | "employees" | "devices" | "positions" | "reports" | "integrations" | "branding" | "assets";

export function AdminPage({ onBack, isAdministrator, canConfigure = false, selectedBranch = "", sections, employeeId, titular, onEquipo }: {
  titular?: Empleado; onEquipo?(empleado: Empleado): void;
  onBack: () => void; isAdministrator: boolean; canConfigure?: boolean; selectedBranch?: string; sections?: AdminTab[]; employeeId?: string;
}) {
  const [tab, setTab] = useState<AdminTab>(sections?.[0] ?? "dashboard");
  const [branches, setBranches] = useState<Branch[]>([]);
  const [organizations, setOrganizations] = useState<Organization[]>([]);
  const [areas, setAreas] = useState<Area[]>([]);
  const [permissionProfiles, setPermissionProfiles] = useState<PermissionProfile[]>([]);
  const [indicators, setIndicators] = useState<Indicator[]>([]);
  const [employees, setEmployees] = useState<Employee[]>([]);
  const [selectedEmployeeId, setSelectedEmployeeId] = useState<string | null>(null);
  const [devices, setDevices] = useState<Device[]>([]);
  const [pendientes, setPendientes] = useState<Record<string, Empleado["equipo"]>>({});
  const [selectedDeviceId, setSelectedDeviceId] = useState<string | null>(null);
  const [positions, setPositions] = useState<Position[]>([]);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [credential, setCredential] = useState<CreatedUser | null>(null);
  const [pairing, setPairing] = useState<Pairing | null>(null);

  const [branchForm, setBranchForm] = useState({ organizationId: "", code: "", name: "", address: "", city: "Caseros", province: "Buenos Aires" });
  const [employeeForm, setEmployeeForm] = useState({ firstName: "", lastName: "", documentNumber: "", employeeCode: "", email: "", phone: "", hireDate: "", branchId: "", positionId: "" });
  const [pairForm, setPairForm] = useState({ branchId: "", workstationCode: "RECEPCION", expiresMinutes: "30" });
  const [positionForm, setPositionForm] = useState({ areaId: "", name: "", description: "", roleId: "" });
  const [orphanAccess, setOrphanAccess] = useState<Record<string, { email: string; branchId: string; positionId: string }>>({});
  const [rowBranches, setRowBranches] = useState<Record<string, string>>({});
  const [rowPositions, setRowPositions] = useState<Record<string, string>>({});
  const [deviceBranches, setDeviceBranches] = useState<Record<string, string>>({});
  const [deviceStations, setDeviceStations] = useState<Record<string, string>>({});

  const refresh = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const [orgs, branchRows, employeeRows, deviceRows, positionRows, areaRows, profileRows, indicatorRows] = await Promise.all([
        apiRequest<Organization[]>("/admin/organizations"),
        apiRequest<Branch[]>("/admin/branches"),
        apiRequest<Employee[]>("/admin/employees"),
        apiRequest<Device[]>("/admin/devices"),
        apiRequest<Position[]>("/admin/positions"),
        apiRequest<Area[]>("/admin/areas"),
        apiRequest<PermissionProfile[]>("/admin/roles"),
        apiRequest<Indicator[]>("/admin/indicators")
      ]);
      setOrganizations(orgs);
      setAreas(areaRows);
      setPermissionProfiles(profileRows);
      setIndicators(indicatorRows);
      setBranches(branchRows);
      setEmployees(employeeRows);
      setDevices(deviceRows);
      setPositions(positionRows);
      setBranchForm((current) => ({ ...current, organizationId: current.organizationId || orgs[0]?.id || "" }));
      setEmployeeForm((current) => ({ ...current, branchId: current.branchId || branchRows.find((b) => b.status === "ACTIVO")?.id || "", positionId: current.positionId || positionRows[0]?.id || "" }));
      setPairForm((current) => ({ ...current, branchId: current.branchId || branchRows.find((b) => b.status === "ACTIVO")?.id || "" }));
      setPositionForm((current) => ({ ...current, areaId: current.areaId || areaRows[0]?.id || "", roleId: current.roleId || profileRows[0]?.id || "" }));
      setOrphanAccess(Object.fromEntries(employeeRows.filter((e) => !e.userId).map((e) => [e.employeeId, {
        email: e.email ?? "", branchId: e.branchId ?? branchRows.find((b) => b.status === "ACTIVO")?.id ?? "",
        positionId: e.positionId ?? positionRows[0]?.id ?? ""
      }])));
      setRowBranches(Object.fromEntries(employeeRows.filter((e) => e.userId).map((e) => [e.userId!, e.branchId ?? ""])));
      setRowPositions(Object.fromEntries(employeeRows.filter((e) => e.userId).map((e) => [e.userId!, e.positionId ?? ""])));
      setDeviceBranches(Object.fromEntries(deviceRows.map((d) => [d.id, d.branchId ?? ""])));
      setDeviceStations(Object.fromEntries(deviceRows.map((d) => [d.id, d.workstationCode ?? "RECEPCION"])));
    } catch (reason) {
      setError(errorMessage(reason));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { void refresh(); }, [refresh]);

  async function run(action: () => Promise<void>, success: string) {
    setBusy(true); setError(""); setNotice(""); setCredential(null); setPairing(null);
    try { await action(); setNotice(success); await refresh(); }
    catch (reason) { setError(errorMessage(reason)); }
    finally { setBusy(false); }
  }

  async function createBranch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    await run(async () => {
      await apiRequest("/admin/branches", { method: "POST", body: JSON.stringify(branchForm) });
      setBranchForm((v) => ({ ...v, code: "", name: "", address: "" }));
    }, "Sucursal creada. Queda suspendida hasta que Administración la habilite.");
  }

  async function toggleBranch(branch: Branch) {
    await run(async () => {
      await apiRequest(`/admin/branches/${branch.id}/status`, {
        method: "PATCH", body: JSON.stringify({ status: branch.status === "ACTIVO" ? "SUSPENDIDO" : "ACTIVO" })
      });
    }, "Estado de sucursal actualizado.");
  }

  async function createEmployee(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setBusy(true); setError(""); setNotice(""); setCredential(null);
    let created: { employeeId: string; personId: string; name: string; employeeCode: string };
    try {
      created = await apiRequest<CreatedEmployee>("/admin/employees", {
        method: "POST",
        body: JSON.stringify({
          firstName: employeeForm.firstName, lastName: employeeForm.lastName,
          documentNumber: employeeForm.documentNumber, employeeCode: employeeForm.employeeCode,
          email: employeeForm.email, phone: employeeForm.phone,
          hireDate: employeeForm.hireDate || null,
          branchId: employeeForm.branchId, positionId: employeeForm.positionId
        })
      });
    } catch (reason) {
      setError(errorMessage(reason)); setBusy(false); return;
    }
    try {
      const access = await apiRequest<CreatedUser>("/admin/users", {
        method: "POST",
        body: JSON.stringify({
          personId: created.personId, employeeId: created.employeeId,
          email: employeeForm.email, positionId: employeeForm.positionId, branchId: employeeForm.branchId
        })
      });
      setCredential(access);
      setNotice(`Legajo ${created.employeeCode} y acceso creados para ${created.name}. Entregá la credencial temporal por un canal seguro.`);
      setEmployeeForm({ firstName: "", lastName: "", documentNumber: "", employeeCode: "", email: "", phone: "", hireDate: "", branchId: employeeForm.branchId, positionId: employeeForm.positionId });
      await refresh();
    } catch (reason) {
      await refresh();
      setError(`El legajo ${created.employeeCode} se creó, pero no se pudo provisionar el acceso: ${errorMessage(reason)}. No vuelvas a crear el legajo; revisá la lista y completá el acceso desde Administración.`);
    } finally { setBusy(false); }
  }

  async function transferEmployee(employee: Employee) {
    if (!employee.userId) return;
    const branchId = rowBranches[employee.userId];
    if (!branchId || branchId === employee.branchId) return;
    await run(async () => {
      await apiRequest(`/admin/users/${employee.userId}/branch-transfer`, {
        method: "POST", body: JSON.stringify({ branchId, reason: "Transferencia administrativa de sucursal" })
      });
    }, "Empleado transferido. Conserva su puesto y permisos.");
  }

  async function changePosition(employee: Employee) {
    if (!employee.userId) return;
    const positionId = rowPositions[employee.userId];
    if (!positionId || positionId === employee.positionId) return;
    await run(async () => {
      await apiRequest(`/admin/users/${employee.userId}/position`, {
        method: "POST", body: JSON.stringify({ positionId, reason: "Cambio administrativo de puesto" })
      });
    }, "Puesto actualizado. Se revocaron las sesiones anteriores.");
  }

  async function deactivateEmployee(employee: Employee) {
    if (!window.confirm(`¿Dar de baja a ${employee.name}? Se revocarán sus accesos y sesiones.`)) return;
    await run(async () => {
      await apiRequest(`/admin/employees/${employee.employeeId}/deactivate`, { method: "POST" });
    }, "Empleado dado de baja y accesos revocados.");
  }

  async function unlockEmployee(employee: Employee) {
    if (!isAdministrator || !employee.userId) return;
    if (!window.confirm(`¿Desbloquear la cuenta de ${employee.name}? Se restablecerán los intentos fallidos y se conservarán su contraseña y dispositivo vinculado.`)) return;
    await run(async () => {
      await apiRequest(`/admin/employees/${employee.employeeId}/unlock`, { method: "POST" });
    }, `Cuenta de ${employee.name} desbloqueada. Conserva su contraseña y su dispositivo vinculado.`);
  }

  async function resetCredential(employee: Employee) {
    if (!employee.userId) return;
    await run(async () => {
      const result = await apiRequest<{ userId: string; temporaryCredential: string; expiresAt: string }>(
        `/admin/users/${employee.userId}/reset-credential`, { method: "POST" });
      setCredential({ userId: result.userId, email: employee.email ?? "", temporaryCredential: result.temporaryCredential, temporaryCredentialExpiresAt: result.expiresAt });
    }, "Credencial temporal regenerada. Entregala por un canal seguro.");
  }

  async function createPosition(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    await run(async () => {
      await apiRequest("/admin/positions", { method: "POST", body: JSON.stringify(positionForm) });
      setPositionForm((v) => ({ ...v, name: "", description: "" }));
    }, "Puesto creado con su perfil de permisos. Ya puede asignarse a un empleado.");
  }

  async function deactivatePosition(position: Position) {
    if (!window.confirm(`¿Desactivar el puesto ${position.name}? Solo se permite si no tiene empleados asignados.`)) return;
    await run(async () => {
      await apiRequest(`/admin/positions/${position.id}/deactivate`, { method: "PATCH" });
    }, "Puesto desactivado.");
  }

  async function provisionExistingEmployee(employee: Employee) {
    const access = orphanAccess[employee.employeeId];
    if (!access?.email || !access.branchId || !access.positionId) return;
    await run(async () => {
      const result = await apiRequest<CreatedUser>("/admin/users", {
        method: "POST",
        body: JSON.stringify({
          personId: employee.personId, employeeId: employee.employeeId,
          email: access.email, positionId: access.positionId, branchId: access.branchId
        })
      });
      setCredential(result);
    }, "Acceso creado. Entregá la credencial temporal por un canal seguro.");
  }

  async function createPairing(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    await run(async () => {
      const result = await apiRequest<Pairing>("/admin/device-pairings", {
        method: "POST", body: JSON.stringify({ ...pairForm, expiresMinutes: Number(pairForm.expiresMinutes) })
      });
      setPairing(result);
    }, "Código de vinculación generado. Usalo en el dispositivo físico correspondiente.");
  }

  async function changeDeviceStatus(device: Device) {
    if (!isAdministrator) return;
    const action = device.revoked ? "reactivate" : "revoke";
    const confirmation = device.revoked
      ? `¿Reactivar ${device.name}? Sus usuarios deberán volver a iniciar sesión.`
      : `¿Revocar ${device.name}? Se cerrarán las sesiones activas de esta terminal.`;
    if (!window.confirm(confirmation)) return;

    await run(async () => {
      await apiRequest(`/admin/devices/${device.id}/${action}`, { method: "POST" });
    }, device.revoked ? "Dispositivo reactivado. Ya se puede iniciar sesión nuevamente."
      : "Dispositivo revocado. Se cerraron sus sesiones activas.");
  }

  async function createReplacementPairing(device: Device) {
    if (!isAdministrator || !device.revoked || !device.branchId || !device.workstationCode) return;
    if (!window.confirm(`¿Generar un código para reemplazar a ${device.name} en la misma sucursal y puesto?`)) return;

    await run(async () => {
      const result = await apiRequest<Pairing>("/admin/device-pairings", {
        method: "POST",
        body: JSON.stringify({ branchId: device.branchId, workstationCode: device.workstationCode })
      });
      setPairing(result);
    }, "Código de reemplazo generado. Usalo en el equipo nuevo. La terminal anterior sigue revocada.");
  }

  async function assignDevice(device: Device) {
    const branchId = deviceBranches[device.id];
    const workstationCode = deviceStations[device.id];
    if (!branchId || !workstationCode) return;
    await run(async () => {
      await apiRequest(`/admin/devices/${device.id}/assignment`, {
        method: "PATCH", body: JSON.stringify({ branchId, workstationCode })
      });
    }, "Dispositivo reasignado. Las sesiones anteriores quedaron revocadas.");
  }

  function mostrarCambio(actualizado: Empleado) {
    setDevices(rows => actualizarTitular(rows, actualizado));
    setPendientes(prev => ({ ...prev, [actualizado.empleadoId]: actualizado.equipo?.pendiente ? actualizado.equipo : null }));
    if (actualizado.empleadoId === employeeId) onEquipo?.(actualizado);
  }

  function selectorEquipo(e: Employee) {
    if (!isAdministrator || !e.branchId || e.status !== "ACTIVO") return "Sin asignación disponible";
    const terminal = devices.find(t => t.assignedEmployeeId === e.employeeId && !t.revoked && t.branchId === e.branchId);
    const equipo = titular?.empleadoId === e.employeeId ? titular.equipo : terminal ? {
      terminalId: terminal.id, nombre: terminal.name, tipo: terminal.deviceType ?? terminal.platform,
      puestoFisico: terminal.workstationCode ?? "", pendiente: false
    } : pendientes[e.employeeId];
    return <EquipoDirecto key={e.employeeId} sucursal={e.branchId} empleado={{ empleadoId: e.employeeId, equipo }}
      catalogo={titular ? actualizarTitular(devices, titular) : devices} onSaved={mostrarCambio} />;
  }

  async function cambiarTitular(d: Device, id: string) {
    if (!d.branchId || busy) return;
    setBusy(true); setError(""); setNotice("");
    try {
      const actualizado = await guardarEquipo({ sucursalId: d.branchId, terminalId: d.id,
        titularAnteriorId: d.assignedEmployeeId, empleadoId: id || null });
      if (actualizado) mostrarCambio(actualizado);
      else setDevices(rows => rows.map(t => t.id === d.id ? { ...t, assignedEmployeeId: null, assignedEmployeeName: "" } : t));
      setNotice(id ? "Titular actualizado." : "Equipo sin asignar.");
    } catch (reason) { setError(errorMessage(reason)); }
    finally { setBusy(false); }
  }

  function selectorTitular(d: Device) {
    if (!isAdministrator || d.revoked || !d.branchId) return d.assignedEmployeeName || "Sin asignar";
    const opciones = employees.filter(e => e.branchId === d.branchId && e.status === "ACTIVO");
    return <select aria-label={`Empleado asignado a ${d.name}`} value={d.assignedEmployeeId ?? ""}
      disabled={busy || loading} onChange={event => void cambiarTitular(d, event.target.value)}>
      <option value="">Sin asignar</option>
      {d.assignedEmployeeId && !opciones.some(e => e.employeeId === d.assignedEmployeeId) &&
        <option disabled value={d.assignedEmployeeId}>{d.assignedEmployeeName}</option>}
      {opciones.map(e => <option key={e.employeeId} value={e.employeeId}>{e.name} · {e.employeeCode}</option>)}
    </select>;
  }

  const selectedDevice = devices.find((device) => device.id === selectedDeviceId);
  const selectedEmployee = employees.find((employee) => employee.employeeId === (employeeId ?? selectedEmployeeId));
  const scopedIndicators = indicators.filter(row => !selectedBranch || row.branchId === selectedBranch);
  const activeBranches = branches.filter((branch) => branch.status === "ACTIVO");
  const tabs = [
    ["branding", "Configuración"], ["assets", "Activos internos"], ["dashboard", "Indicadores"], ["branches", "Sucursales"], ["employees", "Empleados"], ["devices", "Dispositivos"], ["positions", "Puestos"], ["reports", "Informes"], ["integrations", "Integraciones"]
  ] as const;

  return <section className="workspace-page admin-management">
    {!sections && <div className="workspace-heading">
      <div><p className="eyebrow">CONTROL CENTRAL · SOLO ADMINISTRACIÓN</p><h1>Administración del negocio</h1><p className="muted">Sucursales independientes, empleados con un puesto único y terminales fijadas a su ubicación.</p></div>
      <button type="button" className="button-secondary" onClick={onBack}>Volver al inicio</button>
    </div>}
    {error && <p className="form-error" role="alert">{error}</p>}
    {notice && <p className="success-note" role="status">{notice}</p>}
    {credential && <div className="data-panel credential-panel"><h2>Credencial temporal</h2><p><strong>Usuario:</strong> {credential.email}</p><p><strong>Clave:</strong> <code>{credential.temporaryCredential}</code></p><p className="field-hint">Vence: {new Date(credential.temporaryCredentialExpiresAt).toLocaleString("es-AR")}. Se exigirá cambiarla al ingresar.</p><button type="button" className="button-secondary" onClick={() => navigator.clipboard?.writeText(credential.temporaryCredential)}>Copiar clave</button></div>}
    {pairing && <div className="data-panel"><h2>Código de vinculación del dispositivo</h2><p className="pairing-code">{pairing.code}</p><p className="field-hint">Autorización para la sucursal seleccionada. Vence: {new Date(pairing.expiresAt).toLocaleString("es-AR")}.</p></div>}
    <nav className="module-tabs" aria-label="Administración">
      {tabs.filter(([id]) => (!sections || sections.includes(id)) && (id === "branding" ? canConfigure : id !== "assets" || isAdministrator)).map(([id, label]) => <button type="button" key={id} className={tab === id ? "tab active" : "tab"} onClick={() => setTab(id)}>{label}</button>)}
      <button type="button" className="button-secondary compact" onClick={() => void refresh()} disabled={loading || busy}>Actualizar</button>
    </nav>
    {tab === "branding" && canConfigure ? <ConfigurationPanel /> :
      tab === "assets" && isAdministrator ? <InternalAssets key={selectedBranch + branches.length} branches={branches} selectedBranch={selectedBranch} /> : tab === "reports" ? <ReportsPage key={selectedBranch} branches={branches} initialBranchId={selectedBranch} /> : tab === "integrations" ? <IntegrationsPage /> : loading ? <div className="empty-state">Cargando información administrativa…</div> : <>
      {tab === "dashboard" && <section className="admin-live-dashboard" aria-label="Panel de control gerencial">
        <div className="demo-heading">
          <div><p className="demo-eyebrow">ADMINISTRACIÓN CENTRAL · DATOS REALES</p><h1>Panel de control</h1><p>El estado del taller y la actividad comercial en un solo lugar.</p></div>
          <button type="button" className="demo-primary" onClick={() => setTab("reports")}>Ver informes</button>
        </div>
        <p className="field-hint">Las ventas corresponden al día de hoy; las órdenes y el inventario reflejan su estado actual. Los importes y períodos históricos se consultan en Informes.</p>
        {scopedIndicators.length === 0 && <p className="field-hint">Sin operaciones registradas todavía. Los indicadores comienzan en cero.</p>}
        {<>
          <div className="demo-metrics">
            {([
              ["Órdenes abiertas", "openOrders", "▤"],
              ["Órdenes vencidas", "overdueOrders", "⚠"],
              ["Ventas de hoy", "salesToday", "$"],
              ["Cajas abiertas", "openCashSessions", "▣"],
              ["Productos bajo mínimo", "lowStockProducts", "▥"]
            ] as const).map(([label, key, symbol]) => <article key={key}>
              <span>{label}</span>
              <b>{scopedIndicators.reduce((total, item) => total + item[key], 0).toLocaleString("es-AR")}</b>
              <small>Consolidado de {scopedIndicators.length} {scopedIndicators.length === 1 ? "sucursal" : "sucursales"}</small>
              <em aria-hidden="true">{symbol}</em>
            </article>)}
          </div>
          <div className="data-panel">
            <h2>Actividad por sucursal</h2>
            <p className="field-hint">Órdenes abiertas actuales. No se presenta actividad diaria sin registros históricos.</p>
            {scopedIndicators.length === 0 && <p className="field-hint">Sin actividad registrada para graficar.</p>}
            {scopedIndicators.map((item) => {
              const maximum = Math.max(1, ...scopedIndicators.map((row) => row.openOrders));
              return <div key={item.branchId} style={{ marginTop: 14 }}>
                <div className="data-panel-heading"><strong>{item.branchName}</strong><span>{item.openOrders} órdenes abiertas</span></div>
                <div role="img" aria-label={`${item.branchName}: ${item.openOrders} órdenes abiertas`}
                  style={{ height: 12, background: "#e5eaf3", borderRadius: 8, overflow: "hidden" }}>
                  <div style={{ height: "100%", width: `${item.openOrders / maximum * 100}%`, background: "var(--dt-blue)" }} />
                </div>
              </div>;
            })}
          </div>
          <div className="data-panel"><h2>Estado operativo por sucursal</h2>
            <div className="table-scroll"><table className="data-table"><thead><tr><th>Sucursal</th><th>Abiertas</th><th>Vencidas</th><th>Cajas abiertas</th><th>Stock bajo mínimo</th></tr></thead><tbody>
              {scopedIndicators.map((item) => <tr key={item.branchId}><td>{item.branchName}</td><td>{item.openOrders}</td><td>{item.overdueOrders}</td><td>{item.openCashSessions}</td><td>{item.lowStockProducts}</td></tr>)}
            </tbody></table></div>
          </div>
        </>}
      </section>}
      {tab === "branches" && <>
        <div className="data-panel">
          <h2>Crear sucursal</h2><p className="field-hint">Las sucursales nuevas quedan suspendidas hasta su habilitación explícita.</p>
          <form className="customer-form" onSubmit={createBranch}><div className="form-grid">
            <label>Organización<select required value={branchForm.organizationId} onChange={(e) => setBranchForm({ ...branchForm, organizationId: e.target.value })}><option value="">Seleccionar</option>{organizations.map((o) => <option key={o.id} value={o.id}>{o.name}</option>)}</select></label>
            <label>Código<input required maxLength={24} value={branchForm.code} onChange={(e) => setBranchForm({ ...branchForm, code: e.target.value })} /></label>
            <label>Nombre<input required maxLength={100} value={branchForm.name} onChange={(e) => setBranchForm({ ...branchForm, name: e.target.value })} /></label>
            <label>Dirección<input value={branchForm.address} onChange={(e) => setBranchForm({ ...branchForm, address: e.target.value })} /></label>
            <label>Localidad<input value={branchForm.city} onChange={(e) => setBranchForm({ ...branchForm, city: e.target.value })} /></label>
            <label>Provincia<input value={branchForm.province} onChange={(e) => setBranchForm({ ...branchForm, province: e.target.value })} /></label>
          </div><button type="submit" disabled={busy || !organizations.length}>Crear sucursal</button></form>
        </div>
        <div className="data-panel"><div className="data-panel-heading"><strong>Sucursales registradas</strong><span>{branches.length} en total</span></div><div className="table-scroll"><table className="data-table"><thead><tr><th>Sucursal</th><th>Ubicación</th><th>Empleados</th><th>Dispositivos</th><th>Estado</th><th>Indicadores del local</th><th>Acción</th></tr></thead><tbody>
          {branches.map((b) => { const metric = indicators.find((i) => i.branchId === b.id); return <tr key={b.id}><td><strong>{b.name}</strong><small>{publicText(b.code)}</small></td><td>{[b.address, b.city, b.province].filter(Boolean).join(", ") || "—"}</td><td>{b.employeeCount}</td><td>{b.deviceCount}</td><td><span className={b.status === "ACTIVO" ? "status-pill active" : "status-pill"}>{b.status}</span></td><td>{metric ? <small>Órdenes {metric.openOrders} · Vencidas {metric.overdueOrders}<br />Ventas hoy {metric.salesToday} · Cajas abiertas {metric.openCashSessions}<br />Stock bajo {metric.lowStockProducts}</small> : "—"}</td><td><button type="button" className="button-secondary compact" disabled={busy} onClick={() => void toggleBranch(b)}>{b.status === "ACTIVO" ? "Suspender" : "Habilitar"}</button></td></tr>; })}
          {branches.length === 0 && <tr><td colSpan={7}>Todavía no hay sucursales.</td></tr>}
        </tbody></table></div></div>
      </>}
      {tab === "employees" && <>
        {selectedEmployee && <section className="data-panel" aria-label={`Ficha de ${selectedEmployee.name}`}>
          <div className="data-panel-heading"><h2>Ficha del empleado: {selectedEmployee.name}</h2>{!employeeId && <button type="button" className="button-secondary compact" onClick={() => setSelectedEmployeeId(null)}>Cerrar ficha</button>}</div>
          <dl>
            <dt>Legajo</dt><dd>{selectedEmployee.employeeCode}</dd>
            <dt>Correo de acceso</dt><dd>{selectedEmployee.email || "Sin acceso"}</dd>
            <dt>Sucursal</dt><dd>{selectedEmployee.branchName || "Sin asignación"}</dd>
            <dt>Puesto laboral</dt><dd>{selectedEmployee.positionName || "Sin asignación"}</dd>
            <dt>Estado</dt><dd>{selectedEmployee.status}</dd>
          </dl>
          {isAdministrator && selectorEquipo(selectedEmployee)}
          <p className="field-hint">La asistencia, las horas trabajadas, las licencias, las vacaciones y las sanciones requieren registros laborales auditables. No se muestran datos inexistentes.</p>
          {selectedEmployee.userId && <button type="button" className="button-secondary compact" disabled={busy} onClick={() => void resetCredential(selectedEmployee)}>Restablecer credencial</button>}
          {isAdministrator && selectedEmployee.userId && <button type="button" className="button-secondary compact"
            disabled={busy} onClick={() => void unlockEmployee(selectedEmployee)}>Desbloquear cuenta</button>}
        </section>}

        {!employeeId && <div className="data-panel"><h2>Alta de empleado y acceso</h2><p className="field-hint">El legajo se crea junto con su única sucursal y puesto laboral. Después se provisiona la cuenta; la clave temporal se muestra una sola vez.</p>
          <form className="customer-form" onSubmit={createEmployee}><div className="form-grid">
            <label>Nombre<input required value={employeeForm.firstName} onChange={(e) => setEmployeeForm({ ...employeeForm, firstName: e.target.value })} /></label>
            <label>Apellido<input required value={employeeForm.lastName} onChange={(e) => setEmployeeForm({ ...employeeForm, lastName: e.target.value })} /></label>
            <label>DNI<input required value={employeeForm.documentNumber} onChange={(e) => setEmployeeForm({ ...employeeForm, documentNumber: e.target.value })} /></label>
            <label>Legajo<input required maxLength={24} value={employeeForm.employeeCode} onChange={(e) => setEmployeeForm({ ...employeeForm, employeeCode: e.target.value })} /></label>
            <label>Email de acceso<input required type="email" value={employeeForm.email} onChange={(e) => setEmployeeForm({ ...employeeForm, email: e.target.value })} /></label>
            <label>Teléfono<input value={employeeForm.phone} onChange={(e) => setEmployeeForm({ ...employeeForm, phone: e.target.value })} /></label>
            <label>Fecha de ingreso<input type="date" value={employeeForm.hireDate} onChange={(e) => setEmployeeForm({ ...employeeForm, hireDate: e.target.value })} /></label>
            <label>Sucursal<select required value={employeeForm.branchId} onChange={(e) => setEmployeeForm({ ...employeeForm, branchId: e.target.value })}><option value="">Seleccionar</option>{activeBranches.map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}</select></label>
            <label>Puesto laboral<select required value={employeeForm.positionId} onChange={(e) => setEmployeeForm({ ...employeeForm, positionId: e.target.value })}><option value="">Seleccionar</option>{positions.map((p) => <option key={p.id} value={p.id}>{p.areaName} · {p.name}</option>)}</select></label>
          </div><button type="submit" disabled={busy || !activeBranches.length || !positions.length}>Crear empleado y acceso</button></form>
        </div>}
        <div className="data-panel"><div className="data-panel-heading"><strong>{employeeId ? "Gestión de acceso" : "Equipo de trabajo"}</strong>{!employeeId && <span>{employees.length} empleados</span>}</div><div className="table-scroll"><table className="data-table"><thead><tr><th>Empleado</th><th>Sucursal asignada</th><th>Puesto único</th>{isAdministrator && <th>Terminal / Equipo asignado</th>}<th>Estado</th><th>Administrar</th></tr></thead><tbody>
          {employees.filter(e => !employeeId || e.employeeId === employeeId).map((e) => <tr key={e.employeeId}><td>{employeeId ? <strong>{e.name}</strong> : <button type="button" className="button-secondary compact" onClick={() => setSelectedEmployeeId(e.employeeId)} aria-label={`Abrir ficha de ${e.name}`}>{e.name}</button>}<small>{e.employeeCode} · {e.email || "Sin acceso"}</small></td><td>{e.userId ? <><select value={rowBranches[e.userId] ?? ""} onChange={(ev) => setRowBranches({ ...rowBranches, [e.userId!]: ev.target.value })}><option value="">Seleccionar sucursal</option>{activeBranches.map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}</select><button type="button" className="button-secondary compact" disabled={busy || !rowBranches[e.userId] || rowBranches[e.userId] === e.branchId} onClick={() => void transferEmployee(e)}>Transferir</button></> : <select value={orphanAccess[e.employeeId]?.branchId ?? ""} onChange={(ev) => setOrphanAccess({ ...orphanAccess, [e.employeeId]: { ...orphanAccess[e.employeeId], branchId: ev.target.value } })}><option value="">Seleccionar sucursal</option>{activeBranches.map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}</select>}</td>
            <td>{e.userId ? <><strong>{e.positionName || "Sin puesto"}</strong><select value={rowPositions[e.userId] ?? ""} onChange={(ev) => setRowPositions({ ...rowPositions, [e.userId!]: ev.target.value })}><option value="">Seleccionar puesto</option>{positions.map((p) => <option key={p.id} value={p.id}>{p.areaName} · {p.name}</option>)}</select><button type="button" className="button-secondary compact" disabled={busy || !rowPositions[e.userId] || rowPositions[e.userId] === e.positionId} onClick={() => void changePosition(e)}>Cambiar puesto</button></> : <select value={orphanAccess[e.employeeId]?.positionId ?? ""} onChange={(ev) => setOrphanAccess({ ...orphanAccess, [e.employeeId]: { ...orphanAccess[e.employeeId], positionId: ev.target.value } })}><option value="">Seleccionar puesto</option>{positions.map((p) => <option key={p.id} value={p.id}>{p.areaName} · {p.name}</option>)}</select>}</td>
            {isAdministrator && <td>{selectorEquipo(e)}</td>}
            <td><span className={e.status === "ACTIVO" ? "status-pill active" : "status-pill"}>{e.status}</span></td>
            <td>{e.userId ? <><button type="button" className="button-secondary compact" disabled={busy} onClick={() => void resetCredential(e)}>Restablecer clave</button> <button type="button" className="button-secondary compact" disabled={busy || e.status !== "ACTIVO"} onClick={() => void deactivateEmployee(e)}>Dar de baja</button></> : <div className="orphan-access"><input type="email" placeholder="Email de acceso" value={orphanAccess[e.employeeId]?.email ?? ""} onChange={(ev) => setOrphanAccess({ ...orphanAccess, [e.employeeId]: { ...orphanAccess[e.employeeId], email: ev.target.value } })} /><button type="button" className="button-secondary compact" disabled={busy || !orphanAccess[e.employeeId]?.email || !orphanAccess[e.employeeId]?.branchId || !orphanAccess[e.employeeId]?.positionId} onClick={() => void provisionExistingEmployee(e)}>Crear acceso</button></div>}</td>
          </tr>)}
          {(employeeId ? !selectedEmployee : employees.length === 0) && <tr><td colSpan={isAdministrator ? 6 : 5}>No hay empleados registrados.</td></tr>}
        </tbody></table></div></div>
      </>}
      {tab === "devices" && <>
        {selectedDevice && <section className="data-panel" aria-label={`Ficha de ${selectedDevice.name}`}>
          <div className="data-panel-heading">
            <h2>Ficha del dispositivo: {selectedDevice.name}</h2>
            <button type="button" className="button-secondary compact" onClick={() => setSelectedDeviceId(null)}>Cerrar ficha</button>
          </div>
          <dl>
            <dt>Plataforma</dt><dd>{selectedDevice.platform}</dd>
            <dt>Sucursal</dt><dd>{[selectedDevice.branchName, selectedDevice.branchCode].filter(Boolean).join(" · ") || "Sin asignación"}</dd>
            <dt>Puesto de la terminal</dt><dd>{workstationOptions.find(([code]) => code === selectedDevice.workstationCode)?.[1] ?? selectedDevice.workstationCode ?? "Sin asignación"}</dd>
            <dt>Fecha de vinculación</dt><dd>{selectedDevice.registeredAt ? new Date(selectedDevice.registeredAt).toLocaleString("es-AR") : "Sin registro"}</dd>
            <dt>Último uso</dt><dd>{selectedDevice.lastSeenAt ? new Date(selectedDevice.lastSeenAt).toLocaleString("es-AR") : "Sin uso registrado"}</dd>
            <dt>Estado</dt><dd>{selectedDevice.revoked ? "REVOCADO" : selectedDevice.confidence}</dd>
            <dt>Empleado asignado</dt><dd>{selectedDevice.assignedEmployeeName || "Sin asignar"}</dd>
            <dt>Último usuario asociado</dt><dd>{selectedDevice.employeeName}</dd>
          </dl>
          {isAdministrator && <div>
            <button type="button" className="button-secondary compact" disabled={busy}
              onClick={() => void changeDeviceStatus(selectedDevice)}>
              {selectedDevice.revoked ? "Reactivar dispositivo" : "Revocar dispositivo"}
            </button>
            {selectedDevice.revoked && activeBranches.some((branch) => branch.id === selectedDevice.branchId)
              && selectedDevice.workstationCode && <button type="button" className="button-secondary compact"
                disabled={busy} onClick={() => void createReplacementPairing(selectedDevice)}>
                Generar código de reemplazo
              </button>}
          </div>}
        </section>}
        <div className="data-panel"><h2>Vincular una terminal</h2><p className="field-hint">Generá un código temporal. La terminal queda autorizada para los empleados de la sucursal. El puesto físico identifica su ubicación.</p>
          <form className="customer-form" onSubmit={createPairing}><div className="form-grid">
            <label>Sucursal<select required value={pairForm.branchId} onChange={(e) => setPairForm({ ...pairForm, branchId: e.target.value })}><option value="">Seleccionar</option>{activeBranches.map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}</select></label>
            <label>Puesto físico<select value={pairForm.workstationCode} onChange={(e) => setPairForm({ ...pairForm, workstationCode: e.target.value })}>{workstationOptions.map(([code, label]) => <option key={code} value={code}>{label}</option>)}</select></label>
            <label>Vigencia (minutos)<input type="number" min={5} max={120} value={pairForm.expiresMinutes} onChange={(e) => setPairForm({ ...pairForm, expiresMinutes: e.target.value })} /></label>
          </div><button type="submit" disabled={busy || !activeBranches.length}>Generar código</button></form>
        </div>
        <div className="data-panel"><div className="data-panel-heading"><strong>Terminales registradas</strong><span>{devices.length} dispositivos</span></div><div className="table-scroll"><table className="data-table"><thead><tr><th>Dispositivo</th><th>Empleado asignado</th><th>Empleado reciente</th><th>Sucursal</th><th>Puesto físico</th><th>Último acceso</th><th>Acción</th></tr></thead><tbody>
          {devices.map((d) => <tr key={d.id}><td><button type="button" className="button-secondary compact" onClick={() => setSelectedDeviceId(d.id)} aria-label={`Abrir ficha de ${d.name}`}>{d.name}</button><small>{d.deviceType} · {d.platform} · {d.revoked ? "REVOCADO" : d.confidence}</small></td><td>{selectorTitular(d)}</td><td>{d.employeeName}</td><td><select disabled={d.revoked} value={deviceBranches[d.id] ?? ""} onChange={(e) => setDeviceBranches({ ...deviceBranches, [d.id]: e.target.value })}><option value="">Seleccionar</option>{activeBranches.map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}</select></td><td><select disabled={d.revoked} value={deviceStations[d.id] ?? "RECEPCION"} onChange={(e) => setDeviceStations({ ...deviceStations, [d.id]: e.target.value })}>{workstationOptions.map(([code, label]) => <option key={code} value={code}>{label}</option>)}</select></td><td>{d.lastSeenAt ? new Date(d.lastSeenAt).toLocaleString("es-AR") : "—"}</td><td><button type="button" className="button-secondary compact" disabled={busy || d.revoked || !deviceBranches[d.id]} onClick={() => void assignDevice(d)}>Guardar asignación</button></td></tr>)}
          {devices.length === 0 && <tr><td colSpan={7}>No hay terminales registradas.</td></tr>}
        </tbody></table></div></div>
      </>}
      {tab === "positions" && <>
        <div className="data-panel"><h2>Crear puesto laboral</h2><p className="field-hint">Cada puesto se vincula a un único perfil de permisos. No se crean permisos directos por empleado.</p><form className="customer-form" onSubmit={createPosition}><div className="form-grid">
          <label>Área<select required value={positionForm.areaId} onChange={(e) => setPositionForm({ ...positionForm, areaId: e.target.value })}><option value="">Seleccionar área</option>{areas.map((a) => <option key={a.id} value={a.id}>{a.name}</option>)}</select></label>
          <label>Nombre del puesto<input required maxLength={100} value={positionForm.name} onChange={(e) => setPositionForm({ ...positionForm, name: e.target.value })} /></label>
          <label>Perfil de permisos<select required value={positionForm.roleId} onChange={(e) => setPositionForm({ ...positionForm, roleId: e.target.value })}><option value="">Seleccionar perfil</option>{permissionProfiles.map((r) => <option key={r.id} value={r.id}>{r.name} · {publicText(r.code)}</option>)}</select></label>
          <label>Descripción<input value={positionForm.description} onChange={(e) => setPositionForm({ ...positionForm, description: e.target.value })} /></label>
        </div><button type="submit" disabled={busy || !areas.length || !permissionProfiles.length}>Crear puesto</button></form></div>
        <div className="data-panel"><div className="data-panel-heading"><strong>Catálogo de puestos laborales</strong><span>{positions.length} puestos activos</span></div><p className="field-hint">Cada empleado tiene un solo puesto laboral vigente. El puesto determina su perfil de permisos; al transferirlo de sucursal se conserva automáticamente. Los cambios de puesto revocan las sesiones previas.</p><div className="table-scroll"><table className="data-table"><thead><tr><th>Área</th><th>Puesto</th><th>Código</th><th>Perfil de permisos</th><th>Acción</th></tr></thead><tbody>{positions.map((p) => <tr key={p.id}><td>{p.areaName}</td><td><strong>{p.name}</strong></td><td>{publicText(p.code)}</td><td>{p.roleName} <small>{p.roleCode}</small></td><td><button type="button" className="button-secondary compact" disabled={busy || employees.some((e) => e.positionId === p.id && e.status === "ACTIVO")} onClick={() => void deactivatePosition(p)}>Desactivar</button></td></tr>)}{positions.length === 0 && <tr><td colSpan={5}>No hay puestos activos configurados.</td></tr>}</tbody></table></div></div>
      </>}
    </>}
    <p className="app-footer">Toda alta, transferencia, cambio de puesto, suspensión y reasignación se valida y registra en el backend. Los puestos operativos no pueden cambiar su sucursal.</p>
  </section>;
}
