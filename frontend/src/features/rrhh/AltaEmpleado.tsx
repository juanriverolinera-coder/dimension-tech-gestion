import { useEffect, useState, type FormEvent } from "react";
import { apiRequest } from "../../api/client";
import type { Sucursal } from "./rrhhApi";
import { mensajeRrhh } from "./rrhhApi";

const personales = [
  ["cuil", "CUIL", 11], ["fechaNacimiento", "Fecha de nacimiento", 10, "date"],
  ["nacionalidad", "Nacionalidad", 100], ["estadoCivil", "Estado civil", 80],
  ["domicilioReal", "Domicilio real", 200], ["telefono", "Teléfono", 32, "tel"],
  ["email", "Correo electrónico", 254, "email"], ["contactoEmergencia", "Contacto de emergencia", 180],
  ["cbu", "CBU", 22], ["banco", "Banco", 100],
] as const;
type Puesto = { id: string; name: string; roleCode: string | null };
type Alta = { employeeId: string };
type SucursalAlta = Pick<Sucursal, "id" | "name">;

export function AltaEmpleado({ sucursales, inicial, onCancel, onCreated }: {
  sucursales: SucursalAlta[]; inicial: string; onCancel(): void; onCreated(id: string, sucursal: string): void;
}) {
  const [puestos, setPuestos] = useState<Puesto[]>();
  const [error, setError] = useState("");
  const [saving, setSaving] = useState(false);
  useEffect(() => {
    const controller = new AbortController();
    apiRequest<Puesto[]>("/admin/positions", { signal: controller.signal }).then(
      rows => { if (!controller.signal.aborted) setPuestos(rows.filter(row => row.roleCode && !/^ADMIN/i.test(row.roleCode))); },
      err => { if (!controller.signal.aborted) setError(mensajeRrhh(err)); },
    );
    return () => controller.abort();
  }, []);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (saving) return;
    const form = new FormData(event.currentTarget);
    const value = (key: string) => String(form.get(key) ?? "").trim();
    setSaving(true);
    setError("");
    try {
      const sucursalId = value("sucursalId");
      const created = await apiRequest<Alta>("/employees", { method: "POST", body: JSON.stringify({
        nombres: value("nombres"), apellidos: value("apellidos"), dni: value("dni"), sucursalId,
        puestoId: value("puestoId"), fichaBase: Object.fromEntries(personales.map(([key]) => [key, value(key) || null])),
      }) });
      onCreated(created.employeeId, sucursalId);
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
        {personales.map(([name, label, max, type]) => <label key={name}>{label}
          <input name={name} maxLength={max} type={type ?? "text"}
            inputMode={name === "cuil" || name === "cbu" ? "numeric" : undefined}
            pattern={name === "cuil" ? "[0-9]{11}" : name === "cbu" ? "[0-9]{22}" : undefined} />
        </label>)}
        <label>Sucursal asignada<select name="sucursalId" defaultValue={inicial} required>
          <option value="">Seleccionar</option>
          {sucursales.map(row => <option key={row.id} value={row.id}>{row.name}</option>)}
        </select></label>
        <label>Puesto asignado<select name="puestoId" defaultValue="" required>
          <option value="">Seleccionar</option>
          {puestos?.map(row => <option key={row.id} value={row.id}>{row.name}</option>)}
        </select></label>
        <button type="submit" disabled={!puestos?.length || !sucursales.length}>{saving ? "Guardando…" : "Dar de alta empleado"}</button>
        <button type="button" className="button-secondary" onClick={onCancel}>Cancelar</button>
      </fieldset>
      {!puestos && !error && <p role="status">Cargando puestos…</p>}
      {puestos?.length === 0 && <p className="form-error" role="alert">No hay puestos operativos habilitados.</p>}
      {error && <p className="form-error" role="alert">{error}</p>}
    </form>
  </section>;
}
