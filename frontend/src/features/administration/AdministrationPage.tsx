import { publicText } from "../../lib/publicText";
import { useEffect, useMemo, useState, type FormEvent } from "react";
import { ApiError, apiRequest } from "../../api/client";

type Branch = { id: string; code: string; name: string; address?: string | null; city?: string | null; province?: string | null; status: string; employeeCount: number; deviceCount: number };
type Employee = { employeeId: string; personId: string; userId?: string | null; name: string; email?: string | null; employeeCode: string; status: string; branchId?: string | null; branchName?: string | null; positionId?: string | null; positionName?: string | null; roleId?: string | null; roleName?: string | null; roleCode?: string | null };
type Position = { id: string; areaId: string; areaName: string; name: string; roleId: string; roleName: string; roleCode: string };
type Area = { id: string; name: string };
type Role = { id: string; code: string; name: string };
type Organization = { id: string; name: string };
type Device = { assignedEmployeeName?: string; id: string; name?: string | null; platform: string; confidence: string; employeeName: string; userId?: string | null; branchId?: string | null; branchName?: string | null; workstationCode?: string | null; lastSeenAt?: string | null; revoked: boolean };
type BranchIndicator = { branchId: string; branchName: string; openOrders: number; overdueOrders: number; salesToday: number; openCashSessions: number; lowStockProducts: number };
type Tab = "branches" | "employees" | "devices";

const workstationOptions = [
  { value: "RECEPCION", label: "Recepción" },
  { value: "TALLER_TECNICO", label: "Taller técnico" },
  { value: "INVENTARIO_COMPRAS", label: "Inventario y compras" },
  { value: "CAJA_VENTAS", label: "Caja y ventas" },
  { value: "TESORERIA", label: "Tesorería" }
];

function errorMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : "No se pudo completar la operación.";
}

export function AdministrationPage({ onBack }: { onBack: () => void }) {
  const [tab, setTab] = useState<Tab>("branches");
  const [branches, setBranches] = useState<Branch[]>([]);
  const [employees, setEmployees] = useState<Employee[]>([]);
  const [roles, setRoles] = useState<Role[]>([]);
  const [positions, setPositions] = useState<Position[]>([]);
  const [areas, setAreas] = useState<Area[]>([]);
  const [organizations, setOrganizations] = useState<Organization[]>([]);
  const [devices, setDevices] = useState<Device[]>([]);
  const [indicators, setIndicators] = useState<BranchIndicator[]>([]);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [search, setSearch] = useState("");
  const [branchForm, setBranchForm] = useState({ organizationId: "", code: "", name: "", address: "", city: "Caseros", province: "Buenos Aires" });
  const [employeeForm, setEmployeeForm] = useState({ firstName: "", lastName: "", documentNumber: "", employeeCode: "", email: "", phone: "", hireDate: "", branchId: "", positionId: "" });
  const [accountForm, setAccountForm] = useState({ employeeId: "", email: "" });
  const [positionForm, setPositionForm] = useState({ areaId: "", name: "", description: "", roleId: "" });
  const [deviceAssignment, setDeviceAssignment] = useState<Record<string, { branchId: string; workstationCode: string }>>({});
  const [pairingForm, setPairingForm] = useState({ branchId: "", workstationCode: "RECEPCION" });
  const [generatedPairing, setGeneratedPairing] = useState<{ code: string; expiresAt: string } | null>(null);

  async function load() {
    setLoading(true);
    setError("");
    try {
      const [branchRows, employeeRows, roleRows, positionRows, areaRows, organizationRows, deviceRows, indicatorRows] = await Promise.all([
        apiRequest<Branch[]>("/admin/branches"),
        apiRequest<Employee[]>("/admin/employees"),
        apiRequest<Role[]>("/admin/roles"),
        apiRequest<Position[]>("/admin/positions"),
        apiRequest<Area[]>("/admin/areas"),
        apiRequest<Organization[]>("/admin/organizations"),
        apiRequest<Device[]>("/admin/devices"),
        apiRequest<BranchIndicator[]>("/admin/indicators")
      ]);
      setBranches(branchRows);
      setEmployees(employeeRows);
      setEmployeeForm((current) => ({ ...current, branchId: current.branchId || branchRows.find((item) => item.status === "ACTIVO" || item.status === "ACTIVA")?.id || "", positionId: current.positionId || positionRows[0]?.id || "" }));
      setRoles(roleRows);
      setPositions(positionRows);
      setAreas(areaRows);
      setOrganizations(organizationRows);
      setDevices(deviceRows);
      setIndicators(indicatorRows);
      setDeviceAssignment(Object.fromEntries(deviceRows.map((device) => [device.id, {
        branchId: device.branchId ?? "",
        workstationCode: device.workstationCode ?? ""
      }])));
    } catch (reason) {
      setError(errorMessage(reason));
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => { void load(); }, []);

  const unassignedEmployees = useMemo(() => employees.filter((employee) => !employee.userId && employee.status === "ACTIVO"), [employees]);
  const filteredEmployees = employees.filter((employee) => [employee.name, employee.employeeCode, employee.email ?? "", employee.branchName ?? "", employee.roleName ?? ""].join(" ").toLowerCase().includes(search.toLowerCase()));
  const filteredBranches = branches.filter((branch) => [branch.name, branch.code, branch.city ?? ""].join(" ").toLowerCase().includes(search.toLowerCase()));
  const filteredDevices = devices.filter((device) => [device.name ?? "", device.assignedEmployeeName, device.employeeName, device.platform, device.branchName ?? ""].join(" ").toLowerCase().includes(search.toLowerCase()));

  async function submitBranch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); setBusy(true); setError(""); setNotice("");
    try {
      await apiRequest("/admin/branches", { method: "POST", body: JSON.stringify(branchForm) });
      setBranchForm({ organizationId: "", code: "", name: "", address: "", city: "Caseros", province: "Buenos Aires" });
      setNotice("Sucursal creada. Queda pendiente su habilitación operativa.");
      await load();
    } catch (reason) { setError(errorMessage(reason)); } finally { setBusy(false); }
  }

  async function setBranchStatus(branch: Branch, status: "ACTIVO" | "SUSPENDIDO") {
    setBusy(true); setError(""); setNotice("");
    try {
      await apiRequest(`/admin/branches/${branch.id}/status`, { method: "PATCH", body: JSON.stringify({ status }) });
      setNotice(status === "ACTIVO" ? "Sucursal habilitada." : "Sucursal suspendida. Se conserva su historial.");
      await load();
    } catch (reason) { setError(errorMessage(reason)); } finally { setBusy(false); }
  }

  async function createEmployee(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); setBusy(true); setError(""); setNotice("");
    try {
      const created = await apiRequest<{ name: string; employeeCode: string }>("/admin/employees", {
        method: "POST", body: JSON.stringify({ ...employeeForm, hireDate: employeeForm.hireDate || null })
      });
      setNotice(`Legajo creado: ${created.name} · ${created.employeeCode}. La sucursal y el puesto quedaron asignados; ahora podés crear su acceso.`);
      setEmployeeForm({ firstName: "", lastName: "", documentNumber: "", employeeCode: "", email: "", phone: "", hireDate: "", branchId: employeeForm.branchId, positionId: employeeForm.positionId });
      await load();
    } catch (reason) { setError(errorMessage(reason)); } finally { setBusy(false); }
  }

  async function createAccount(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const employee = employees.find((item) => item.employeeId === accountForm.employeeId);
    if (!employee || !employee.branchId || !employee.positionId) { setError("Seleccioná un empleado con sucursal y puesto laboral asignados."); return; }
    setBusy(true); setError(""); setNotice("");
    try {
      const created = await apiRequest<{ userId: string; email: string; temporaryCredential: string }>("/admin/users", {
        method: "POST",
        body: JSON.stringify({ personId: employee.personId, employeeId: employee.employeeId, email: accountForm.email, branchId: employee.branchId, positionId: employee.positionId })
      });
      setNotice(`Cuenta creada para ${created.email}. Credencial temporal: ${created.temporaryCredential}. Copiala y entregala por un canal seguro; no se volverá a mostrar.`);
      setAccountForm({ employeeId: "", email: "" });
      await load();
    } catch (reason) { setError(errorMessage(reason)); } finally { setBusy(false); }
  }

  async function transfer(employee: Employee, branchId: string) {
    if (!employee.userId || !branchId || branchId === employee.branchId) return;
    if (!window.confirm(`¿Transferir a ${employee.name}? Mantendrá su puesto actual y deberá iniciar sesión nuevamente.`)) return;
    setBusy(true); setError(""); setNotice("");
    try {
      await apiRequest(`/admin/users/${employee.userId}/branch-transfer`, { method: "POST", body: JSON.stringify({ branchId, reason: "Transferencia gestionada desde Administración" }) });
      setNotice("Empleado transferido. Se revocaron sus sesiones anteriores y conservó su puesto.");
      await load();
    } catch (reason) { setError(errorMessage(reason)); } finally { setBusy(false); }
  }

  async function changePosition(employee: Employee, positionId: string) {
    if (!employee.userId || !positionId || positionId === employee.positionId) return;
    if (!window.confirm(`¿Cambiar el puesto de ${employee.name}? Se revocarán sus sesiones activas.`)) return;
    setBusy(true); setError(""); setNotice("");
    try {
      await apiRequest(`/admin/users/${employee.userId}/position`, { method: "POST", body: JSON.stringify({ positionId, reason: "Cambio de puesto gestionado desde Administración" }) });
      setNotice("Puesto actualizado y sesiones anteriores revocadas. Administración debe reasignar las computadoras compatibles con el nuevo puesto.");
      await load();
    } catch (reason) { setError(errorMessage(reason)); } finally { setBusy(false); }
  }

  async function deactivate(employee: Employee) {
    if (!window.confirm(`¿Dar de baja a ${employee.name}? Se revocarán su cuenta, sesiones y asignaciones; el historial se conservará.`)) return;
    setBusy(true); setError(""); setNotice("");
    try {
      await apiRequest(`/admin/employees/${employee.employeeId}/deactivate`, { method: "POST" });
      setNotice("Empleado dado de baja; cuenta, sesiones y asignaciones revocadas. El historial se conserva.");
      await load();
    } catch (reason) { setError(errorMessage(reason)); } finally { setBusy(false); }
  }

  async function createPosition(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); setBusy(true); setError(""); setNotice("");
    try {
      const created = await apiRequest<Position>("/admin/positions", {
        method: "POST", body: JSON.stringify(positionForm)
      });
      setNotice(`Puesto ${created.name} creado y vinculado al perfil ${created.roleName}.`);
      setPositionForm({ areaId: "", name: "", description: "", roleId: "" });
      await load();
    } catch (reason) { setError(errorMessage(reason)); } finally { setBusy(false); }
  }

  async function generatePairingCode(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setBusy(true); setError(""); setNotice(""); setGeneratedPairing(null);
    try {
      const result = await apiRequest<{ code: string; expiresAt: string }>("/admin/device-pairings", {
        method: "POST", body: JSON.stringify({ ...pairingForm, expiresMinutes: 30 })
      });
      setGeneratedPairing(result);
      setNotice("Código de vinculación generado. Entregalo al empleado del puesto indicado; vence en 30 minutos y solo puede utilizarse una vez.");
    } catch (reason) { setError(errorMessage(reason)); } finally { setBusy(false); }
  }

  async function assignDevice(device: Device) {
    const value = deviceAssignment[device.id];
    if (!value?.branchId || !value.workstationCode) { setError("Cada dispositivo debe tener sucursal y puesto físico."); return; }
    setBusy(true); setError(""); setNotice("");
    try {
      await apiRequest(`/admin/devices/${device.id}/assignment`, { method: "PATCH", body: JSON.stringify(value) });
      setNotice("Asignación del dispositivo actualizada.");
      await load();
    } catch (reason) { setError(errorMessage(reason)); } finally { setBusy(false); }
  }

  return (
    <section className="workspace-page admin-page">
      <div className="workspace-heading">
        <div><p className="eyebrow">CONTROL CENTRAL · SOLO ADMINISTRACIÓN</p><h1>Administración del negocio</h1><p className="muted">Sucursales, empleados, puestos y equipos habilitados. Los cambios quedan sujetos a autorización y auditoría del servidor.</p></div>
        <button className="button-secondary" onClick={onBack}>Volver al resumen</button>
      </div>
      <div className="admin-metrics">
        <article><span>Sucursales</span><strong>{branches.length}</strong><small>{branches.filter((item) => item.status === "ACTIVO" || item.status === "ACTIVA").length} habilitadas</small></article>
        <article><span>Empleados</span><strong>{employees.length}</strong><small>{employees.filter((item) => item.status === "ACTIVO").length} activos</small></article>
        <article><span>Dispositivos</span><strong>{devices.length}</strong><small>{devices.filter((item) => !item.revoked).length} vigentes</small></article>
        <article><span>Órdenes abiertas</span><strong>{indicators.reduce((sum, item) => sum + item.openOrders, 0)}</strong><small>{indicators.reduce((sum, item) => sum + item.overdueOrders, 0)} vencidas</small></article>
      </div>
      <div className="admin-toolbar">
        <div className="module-tabs" role="tablist" aria-label="Administración">
          <button className={tab === "branches" ? "tab active" : "tab"} onClick={() => { setTab("branches"); setSearch(""); }}>Sucursales</button>
          <button className={tab === "employees" ? "tab active" : "tab"} onClick={() => { setTab("employees"); setSearch(""); }}>Empleados y puestos</button>
          <button className={tab === "devices" ? "tab active" : "tab"} onClick={() => { setTab("devices"); setSearch(""); }}>Dispositivos</button>
        </div>
        <input aria-label="Buscar en administración" placeholder="Buscar…" value={search} onChange={(event) => setSearch(event.target.value)} />
      </div>
      {error && <p className="form-error admin-message" role="alert">{error}</p>}
      {notice && <p className="success-note admin-message" role="status">{notice}</p>}
      {loading ? <div className="empty-state">Cargando datos administrativos…</div> : <>
        {tab === "branches" && <div className="admin-columns">
          <div className="data-panel"><div className="data-panel-heading"><h2>Sucursales registradas</h2><span className="muted">{filteredBranches.length} resultados</span></div>
            <div className="admin-list">{filteredBranches.map((branch) => <article className="admin-list-item" key={branch.id}>
              <div><strong>{branch.name}</strong><p>{publicText(branch.code)} · {branch.city ?? "Sin localidad"} · {branch.employeeCount} empleados · {branch.deviceCount} equipos</p><span className={branch.status === "ACTIVO" || branch.status === "ACTIVA" ? "status-pill active" : "status-pill"}>{branch.status}</span></div>
              <button className="button-secondary compact" disabled={busy} onClick={() => void setBranchStatus(branch, branch.status === "ACTIVO" || branch.status === "ACTIVA" ? "SUSPENDIDO" : "ACTIVO")}>{branch.status === "ACTIVO" || branch.status === "ACTIVA" ? "Suspender" : "Habilitar"}</button>
            </article>)}</div>
          </div>
          <div className="data-panel branch-indicators"><div className="data-panel-heading"><h2>Indicadores por sucursal</h2><span className="muted">Vista consolidada · solo Administración</span></div>
            <div className="indicator-list">{indicators.map((item) => <article className="indicator-row" key={item.branchId}>
              <strong>{item.branchName}</strong>
              <div><span>Órdenes abiertas <b>{item.openOrders}</b></span><span>Vencidas <b>{item.overdueOrders}</b></span><span>Ventas hoy <b>{item.salesToday}</b></span><span>Cajas abiertas <b>{item.openCashSessions}</b></span><span>Productos bajo mínimo <b>{item.lowStockProducts}</b></span></div>
            </article>)}</div>
            {indicators.length === 0 && <p className="muted">No hay sucursales para consolidar.</p>}
          </div>
          <form className="data-panel admin-form" onSubmit={submitBranch}><h2>Crear sucursal</h2>
            <label>Organización</label><select required value={branchForm.organizationId} onChange={(event) => setBranchForm({ ...branchForm, organizationId: event.target.value })}><option value="">Seleccionar organización</option>{organizations.map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}</select>
            <label>Código</label><input required maxLength={24} value={branchForm.code} onChange={(event) => setBranchForm({ ...branchForm, code: event.target.value.toUpperCase() })} />
            <label>Nombre de sucursal</label><input required maxLength={100} value={branchForm.name} onChange={(event) => setBranchForm({ ...branchForm, name: event.target.value })} />
            <label>Dirección</label><input maxLength={180} value={branchForm.address} onChange={(event) => setBranchForm({ ...branchForm, address: event.target.value })} />
            <label>Localidad</label><input maxLength={100} value={branchForm.city} onChange={(event) => setBranchForm({ ...branchForm, city: event.target.value })} />
            <label>Provincia</label><input maxLength={100} value={branchForm.province} onChange={(event) => setBranchForm({ ...branchForm, province: event.target.value })} />
            <button type="submit" disabled={busy || organizations.length === 0}>{busy ? "Guardando…" : "Crear sucursal"}</button>
            <p className="field-hint">La sucursal nueva se crea sin habilitar puestos ni dispositivos. La habilitación operativa se realiza después de asignar recursos.</p>
          </form>
        </div>}
        {tab === "employees" && <div className="admin-columns">
          <form className="data-panel admin-form" onSubmit={createEmployee}><h2>Alta de empleado</h2>
            <label>Nombre</label><input required maxLength={120} value={employeeForm.firstName} onChange={(event) => setEmployeeForm({ ...employeeForm, firstName: event.target.value })} />
            <label>Apellido</label><input required maxLength={120} value={employeeForm.lastName} onChange={(event) => setEmployeeForm({ ...employeeForm, lastName: event.target.value })} />
            <label>DNI</label><input required inputMode="numeric" maxLength={32} value={employeeForm.documentNumber} onChange={(event) => setEmployeeForm({ ...employeeForm, documentNumber: event.target.value })} />
            <label>Legajo</label><input required maxLength={24} value={employeeForm.employeeCode} onChange={(event) => setEmployeeForm({ ...employeeForm, employeeCode: event.target.value.toUpperCase() })} />
            <label>Email de contacto</label><input type="email" maxLength={254} value={employeeForm.email} onChange={(event) => setEmployeeForm({ ...employeeForm, email: event.target.value })} />
            <label>Teléfono</label><input maxLength={32} value={employeeForm.phone} onChange={(event) => setEmployeeForm({ ...employeeForm, phone: event.target.value })} />
            <label>Fecha de ingreso</label><input type="date" value={employeeForm.hireDate} onChange={(event) => setEmployeeForm({ ...employeeForm, hireDate: event.target.value })} />
            <label>Sucursal asignada</label><select required value={employeeForm.branchId} onChange={(event) => setEmployeeForm({ ...employeeForm, branchId: event.target.value })}><option value="">Seleccionar sucursal</option>{branches.filter((item) => item.status === "ACTIVO" || item.status === "ACTIVA").map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}</select>
            <label>Puesto laboral único</label><select required value={employeeForm.positionId} onChange={(event) => setEmployeeForm({ ...employeeForm, positionId: event.target.value })}><option value="">Seleccionar puesto</option>{positions.map((item) => <option key={item.id} value={item.id}>{item.areaName} · {item.name}</option>)}</select>
            <button type="submit" disabled={busy || !employeeForm.branchId || !employeeForm.positionId}>{busy ? "Guardando…" : "Crear legajo"}</button>
            <p className="field-hint">El legajo se crea con una única sucursal y un único puesto laboral. El acceso se provisiona en un paso separado.</p>
          </form>
          <form className="data-panel admin-form" onSubmit={createPosition}><h2>Crear puesto laboral</h2>
            <label>Área</label><select required value={positionForm.areaId} onChange={(event) => setPositionForm({ ...positionForm, areaId: event.target.value })}><option value="">Seleccionar área</option>{areas.map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}</select>
            <label>Nombre del puesto</label><input required maxLength={100} value={positionForm.name} onChange={(event) => setPositionForm({ ...positionForm, name: event.target.value })} />
            <label>Descripción</label><textarea maxLength={500} rows={2} value={positionForm.description} onChange={(event) => setPositionForm({ ...positionForm, description: event.target.value })} />
            <label>Perfil de permisos</label><select required value={positionForm.roleId} onChange={(event) => setPositionForm({ ...positionForm, roleId: event.target.value })}><option value="">Seleccionar perfil</option>{roles.map((item) => <option key={item.id} value={item.id}>{item.name} · {publicText(item.code)}</option>)}</select>
            <button type="submit" disabled={busy || areas.length === 0 || roles.length === 0}>{busy ? "Guardando…" : "Crear puesto y vincular permisos"}</button>
            <p className="field-hint">Cada puesto laboral queda asociado a un único perfil de permisos. Los empleados reciben los permisos por su puesto, no por asignaciones individuales.</p>
          </form>
          <form className="data-panel admin-form" onSubmit={createAccount}><h2>Crear acceso para un empleado</h2>
            <label>Empleado sin cuenta</label><select required value={accountForm.employeeId} onChange={(event) => setAccountForm({ ...accountForm, employeeId: event.target.value })}><option value="">Seleccionar empleado</option>{unassignedEmployees.map((item) => <option key={item.employeeId} value={item.employeeId}>{item.name} · {item.employeeCode}</option>)}</select>
            <label>Email de acceso</label><input required type="email" maxLength={254} value={accountForm.email} onChange={(event) => setAccountForm({ ...accountForm, email: event.target.value })} />
            <p className="field-hint">{employees.find((item) => item.employeeId === accountForm.employeeId)?.branchName ?? "La sucursal se toma de la asignación laboral vigente."} · {employees.find((item) => item.employeeId === accountForm.employeeId)?.positionName ?? "El puesto se toma de la asignación laboral vigente."}</p>
            <button type="submit" disabled={busy || !unassignedEmployees.length}>{busy ? "Creando…" : "Crear acceso"}</button>
            <p className="field-hint">El acceso hereda el puesto y los permisos ya asignados al legajo; no se puede elegir una sucursal o puesto diferente durante la creación de la cuenta.</p>
          </form>
          <div className="data-panel"><div className="data-panel-heading"><h2>Empleados y asignaciones</h2><span className="muted">{filteredEmployees.length} resultados</span></div>
            <div className="admin-list">{filteredEmployees.map((employee) => <article className="admin-list-item employee-admin-item" key={employee.employeeId}>
              <div><strong>{employee.name}</strong><p>{employee.employeeCode} · {employee.email ?? "Sin cuenta de acceso"}</p><p>{employee.branchName ?? "Sin sucursal"} · {employee.positionName ?? "Sin puesto laboral"} · Perfil: {employee.roleName ?? "Sin perfil"}</p><span className="status-pill">{employee.status}</span></div>
              {employee.userId && <div className="admin-row-actions">
                <select aria-label={`Sucursal de ${employee.name}`} value={employee.branchId ?? ""} onChange={(event) => void transfer(employee, event.target.value)} disabled={busy}><option value={employee.branchId ?? ""}>{employee.branchName ?? "Sin sucursal"}</option>{branches.filter((item) => item.status === "ACTIVO" || item.status === "ACTIVA").filter((item) => item.id !== employee.branchId).map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}</select>
                <select aria-label={`Puesto laboral de ${employee.name}`} value={employee.positionId ?? ""} onChange={(event) => void changePosition(employee, event.target.value)} disabled={busy}><option value="">Sin puesto laboral</option>{positions.map((item) => <option key={item.id} value={item.id}>{item.areaName} · {item.name}</option>)}</select>
              </div>}
              {employee.status === "ACTIVO" && <button className="button-secondary compact" disabled={busy} onClick={() => void deactivate(employee)}>Dar de baja</button>}
            </article>)}</div>
          </div>
        </div>}
        {tab === "devices" && <>
          <form className="data-panel admin-form pairing-form" onSubmit={generatePairingCode}>
            <h2>Habilitar una computadora nueva</h2>
            <p className="field-hint">Generá un código temporal para la sucursal y el puesto físico donde se instalará el sistema. El empleado lo ingresará en el primer inicio de sesión.</p>
            <div className="pairing-controls">
              <label>Sucursal<select required value={pairingForm.branchId} onChange={(event) => setPairingForm({ ...pairingForm, branchId: event.target.value })}><option value="">Seleccionar sucursal</option>{branches.filter((item) => item.status === "ACTIVO" || item.status === "ACTIVA").map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}</select></label>
              <label>Puesto físico<select required value={pairingForm.workstationCode} onChange={(event) => setPairingForm({ ...pairingForm, workstationCode: event.target.value })}>{workstationOptions.map((item) => <option key={item.value} value={item.value}>{item.label}</option>)}</select></label>
              <button type="submit" disabled={busy || !branches.some((item) => item.id === pairingForm.branchId && (item.status === "ACTIVO" || item.status === "ACTIVA"))}>{busy ? "Generando…" : "Generar código de alta"}</button>
            </div>
            {generatedPairing && <div className="pairing-code"><span>Código de un solo uso</span><strong>{generatedPairing.code}</strong><small>Vence: {new Date(generatedPairing.expiresAt).toLocaleString("es-AR")}</small></div>}
          </form>
          <div className="data-panel"><div className="data-panel-heading"><h2>Equipos registrados</h2><span className="muted">{filteredDevices.length} resultados</span></div>
          <p className="field-hint">Cada equipo físico tiene una única sucursal y puesto. Si se mueve físicamente de local o sector, Administración debe actualizar su asignación; los empleados solo pueden iniciar sesión desde equipos compatibles con su puesto y sucursal.</p>
          <div className="admin-list">{filteredDevices.map((device) => <article className="admin-list-item device-admin-item" key={device.id}>
            <div><strong>{device.name ?? "Dispositivo sin nombre"}</strong><p>Empleado asignado: {device.assignedEmployeeName || "Sin asignar"}</p><p>Último usuario: {device.employeeName} · {device.platform} · {device.confidence}</p><p>Último acceso: {device.lastSeenAt ? new Date(device.lastSeenAt).toLocaleString("es-AR") : "Sin registro"}</p></div>
            <div className="admin-row-actions">
              <select aria-label="Sucursal del dispositivo" value={deviceAssignment[device.id]?.branchId ?? ""} onChange={(event) => setDeviceAssignment((current) => ({ ...current, [device.id]: { ...current[device.id], branchId: event.target.value } }))}><option value="">Sucursal</option>{branches.filter((item) => item.status === "ACTIVO" || item.status === "ACTIVA").map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}</select>
              <select aria-label="Puesto físico del dispositivo" value={deviceAssignment[device.id]?.workstationCode ?? ""} onChange={(event) => setDeviceAssignment((current) => ({ ...current, [device.id]: { ...current[device.id], workstationCode: event.target.value } }))}><option value="">Puesto físico</option>{workstationOptions.map((item) => <option key={item.value} value={item.value}>{item.label}</option>)}</select>
              <button className="button-secondary compact" disabled={busy || device.revoked} onClick={() => void assignDevice(device)}>Guardar asignación</button>
            </div>
          </article>)}</div>
          {devices.length === 0 && <div className="empty-state">Todavía no hay dispositivos vinculados. Generá un código arriba y utilizalo en el primer inicio de sesión de la computadora.</div>}
        </div>
        </>}
      </>}
    </section>
  );
}
