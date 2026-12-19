import { cambioEquipo, EquipoAsignado } from "./EquipoAsignado";
import { QuickPosition } from "./QuickPosition";
import { PuestosAdicionales } from "./PuestosAdicionales";
import { useEffect, useState, type FormEvent } from "react";
import { apiRequest } from "../../api/client";
import type { Credencial, Sucursal } from "./rrhhApi";
import { mensajeRrhh } from "./rrhhApi";

const personales = [
  ["cuil", "CUIL", 11], ["fechaNacimiento", "Fecha de nacimiento", 10, "date"],
  ["nacionalidad", "Nacionalidad", 100], ["estadoCivil", "Estado civil", 80],
  ["domicilioReal", "Domicilio real", 200], ["telefono", "Teléfono", 32, "tel"],
  ["email", "Correo electrónico", 254, "email"], ["contactoEmergencia", "Contacto de emergencia", 180],
  ["cbu", "CBU", 22], ["banco", "Banco", 100],
] as const;
type Puesto = { id: string; name: string; roleCode: string | null };
type Alta = { employeeId: string; credencial?: Credencial | null };
type SucursalAlta = Pick<Sucursal, "id" | "name">;

export function AltaEmpleado({ sucursales, inicial, onCancel, onCreated }: {
  sucursales: SucursalAlta[]; inicial: string; onCancel(): void; onCreated(id: string, sucursal: string, credencial?: Credencial | null): void;
}) {
  const [puestos, setPuestos] = useState<Puesto[]>();
  const [requiereAcceso, setRequiereAcceso] = useState(true);
  const [sucursal, setSucursal] = useState(inicial);
  const [principal, setPrincipal] = useState("");
  const [adicionales, setAdicionales] = useState<string[]>([]);
  const [error, setError] = useState("");
  const [generando, setGenerando] = useState(false);
  const [saving, setSaving] = useState(false);
  useEffect(() => {
    const controller = new AbortController();
    apiRequest<Puesto[]>("/admin/positions?incluirSinPerfil=true", { signal: controller.signal }).then(
      rows => { if (!controller.signal.aborted) setPuestos(rows.filter(row => !/^ADMIN/i.test(row.roleCode ?? ""))); },
      err => { if (!controller.signal.aborted) setError(mensajeRrhh(err)); },
    );
    return () => controller.abort();
  }, []);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (saving || generando) return;
    const form = new FormData(event.currentTarget);
    const value = (key: string) => String(form.get(key) ?? "").trim();
    setSaving(true);
    setError("");
    try {
      const sucursalId = value("sucursalId");
      const created = await apiRequest<Alta>("/employees", { method: "POST", body: JSON.stringify({
        nombres: value("nombres"), apellidos: value("apellidos"), dni: value("dni"), sucursalId, equipo: cambioEquipo(form),
        puestoId: value("puestoId"), numeroLegajo: value("numeroLegajo") || null, requiereAcceso, puestosAdicionales: adicionales.filter(id => id !== principal), fichaBase: Object.fromEntries(personales.map(([key]) => [key, value(key) || null])),
      }) });
      onCreated(created.employeeId, sucursalId, created.credencial);
    } catch (err) {
      setError(mensajeRrhh(err));
    } finally { setSaving(false); }
  }
  return <section className="data-panel" aria-label="Nuevo empleado">
    <h2>Nuevo empleado</h2>
    <form className="customer-form" onSubmit={submit}>
      <fieldset disabled={saving} className="rrhh-campos">
        <label>Nombres<input name="nombres" required maxLength={120} /></label>
        <label>Apellidos<input name="apellidos" required maxLength={120} /></label>
        <label>DNI<input name="dni" required inputMode="numeric" pattern="[0-9]{7,9}" maxLength={9} /></label>
        <label>Número de legajo<input name="numeroLegajo" maxLength={24} placeholder="Automático si se deja vacío" /></label>
        <label className="check-label"><input type="checkbox" checked={requiereAcceso}
          onChange={event => setRequiereAcceso(event.target.checked)} />Requiere acceso al sistema (usuario y contraseña)</label>
        {requiereAcceso && <p className="field-hint">Se generará una contraseña temporal al guardar.</p>}
        {personales.map(([name, label, max, type]) => <label key={name}>{label}
          <input name={name} maxLength={max} type={type ?? "text"} required={name === "email" && requiereAcceso}
            inputMode={name === "cuil" || name === "cbu" ? "numeric" : undefined}
            pattern={name === "cuil" ? "[0-9]{11}" : name === "cbu" ? "[0-9]{22}" : undefined} />
        </label>)}
        <label>Sucursal asignada<select name="sucursalId" disabled={generando} value={sucursal} onChange={e => setSucursal(e.target.value)} required>
          <option value="">Seleccionar</option>
          {sucursales.map(row => <option key={row.id} value={row.id}>{row.name}</option>)}
        </select></label>
        <label>Puesto principal<select name="puestoId" value={principal} required onChange={event => {
          setPrincipal(event.target.value);
          const puesto = puestos?.find(row => row.id === event.target.value);
          if (puesto) setRequiereAcceso(Boolean(puesto.roleCode) && !/limpieza|mantenimiento|cadeter/i.test(puesto.name));
        }}>
          <option value="">Seleccionar</option>
          {puestos?.map(row => <option key={row.id} value={row.id}>{row.name}{row.roleCode ? "" : " · sin perfil de acceso"}</option>)}
        </select></label>
      <QuickPosition select={row => { setPuestos(current => [...(current ?? []), row]); setPrincipal(row.id); setRequiereAcceso(!/limpieza|mantenimiento|cadeter/i.test(row.name)); }} />
        {puestos && principal && <PuestosAdicionales puestos={puestos} principal={principal}
          seleccion={adicionales} onChange={setAdicionales} />}
        <EquipoAsignado key={sucursal} sucursal={sucursal} generando={generando} setGenerando={setGenerando} />
        <button type="submit" disabled={generando || !puestos?.length || !sucursales.length}>{saving ? "Guardando…" : "Dar de alta empleado"}</button>
        <button type="button" className="button-secondary" onClick={onCancel}>Cancelar</button>
      </fieldset>
      {!puestos && !error && <p role="status">Cargando puestos…</p>}
      {puestos?.length === 0 && <p className="form-error" role="alert">No hay puestos operativos habilitados.</p>}
      {error && <p className="form-error" role="alert">{error}</p>}
    </form>
  </section>;
}
