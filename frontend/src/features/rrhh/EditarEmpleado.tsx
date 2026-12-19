import { cambioEquipo, EquipoAsignado } from "./EquipoAsignado";
import { QuickPosition } from "./QuickPosition";
import { PuestosAdicionales } from "./PuestosAdicionales";
import { useState, type FormEvent } from "react";
import { useQuery } from "@tanstack/react-query";
import { apiRequest } from "../../api/client";
import { mensajeRrhh, type Ficha } from "./rrhhApi";

type Puesto = { id: string; name: string; roleCode: string | null; roleName?: string | null };

export function EditarEmpleado({ ficha, onSaved, onCancel }: {
  ficha: Ficha; onSaved(ficha: Ficha): void; onCancel(): void;
}) {
  const [adicionales, setAdicionales] = useState(ficha.puestosAdicionales ?? []);
  const [error, setError] = useState("");
  const [generando, setGenerando] = useState(false);
  const [saving, setSaving] = useState(false);
  const [requiereAcceso, setRequiereAcceso] = useState(ficha.requiereAcceso ?? false);
  const [position, setPosition] = useState(ficha.puestoId ?? "");
  const puestos = useQuery({
    queryKey: ["rrhh-puestos-edicion"],
    queryFn: async ({ signal }) => (await apiRequest<Puesto[]>("/admin/positions?incluirSinPerfil=true", { signal }))
      .filter(puesto => !/^ADMIN/i.test(puesto.roleCode ?? "")),
  });
  const { empleado, fichaBase, puestoId } = ficha;
  const perfil = puestos.data?.find(puesto => puesto.id === position);
  const puestoEnCatalogo = puestos.data?.some(puesto => puesto.id === puestoId);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (generando || saving) return;
    if (!window.confirm("¿Guardar los cambios en los datos del empleado?")) return;
    setSaving(true);
    setError("");
    const values = new FormData(event.currentTarget);
    const value = (field: string) => String(values.get(field) ?? "").trim();
    try {
      onSaved(await apiRequest<Ficha>(`/rrhh/empleados/${encodeURIComponent(empleado.empleadoId)}`, {
        method: "PUT",
        body: JSON.stringify({
          nombres: value("nombres"), apellidos: value("apellidos"), dni: value("dni"),
          telefono: value("telefono") || null, email: value("email") || null,
          fechaIngreso: value("fechaIngreso"), equipo: cambioEquipo(values), puestoId: value("puestoId") || null, requiereAcceso,
          puestosAdicionales: puestos.data ? adicionales.filter(id => id !== (position || puestoId)) : undefined,
        }),
      }));
    } catch (reason) {
      setError(mensajeRrhh(reason));
    } finally {
      setSaving(false);
    }
  }

  return <form className="customer-form" aria-label="Editar datos del empleado" onSubmit={submit}>
    <fieldset className="rrhh-campos" disabled={saving}>
      <legend>Datos del empleado</legend>
      <label>Nombres<input name="nombres" defaultValue={empleado.nombres} required maxLength={120} /></label>
      <label>Apellidos<input name="apellidos" defaultValue={empleado.apellidos} required maxLength={120} /></label>
      <label>DNI<input name="dni" defaultValue={fichaBase?.dni ?? ""} inputMode="numeric" maxLength={16} /></label>
      <label>Teléfono<input name="telefono" type="tel" defaultValue={fichaBase?.telefono ?? ""} maxLength={32} /></label>
      <label className="check-label"><input type="checkbox" checked={requiereAcceso}
        onChange={event => setRequiereAcceso(event.target.checked)} />Requiere acceso al sistema (usuario y contraseña)</label>
      {ficha.requiereAcceso && !requiereAcceso && <p className="field-hint">Al guardar se deshabilitará la cuenta y se cerrarán sus sesiones.</p>}
      <label>Correo electrónico<input name="email" type="email" required={requiereAcceso && !ficha.requiereAcceso} defaultValue={fichaBase?.email ?? ""} maxLength={254} /></label>
      <label>Fecha de ingreso<input name="fechaIngreso" type="date" defaultValue={empleado.fechaIngreso} required /></label>
      <label>Puesto principal<select name="puestoId" value={position} onChange={event => setPosition(event.target.value)} disabled={!puestos.data}>
        <option value="">Conservar puesto actual</option>
        {puestoId && !puestoEnCatalogo && <option value={puestoId}>{empleado.puesto ?? "Puesto actual"}</option>}
        {puestos.data?.map(puesto => <option key={puesto.id} value={puesto.id}>{puesto.name}</option>)}
      </select></label>
      <EquipoAsignado empleado={empleado} sucursal={empleado.sucursalId ?? ""} generando={generando} setGenerando={setGenerando} />
      <QuickPosition select={row => { setPosition(row.id); }} />
      {puestos.data && <PuestosAdicionales puestos={puestos.data} principal={position || puestoId || ""}
        seleccion={adicionales} onChange={setAdicionales} />}
      <p className="field-hint">Los permisos se asignan mediante el puesto. Elegí otro puesto para aplicar su perfil de permisos.</p>
      {perfil?.roleCode && <p role="status">Perfil de permisos: {perfil.roleName ?? perfil.roleCode}</p>}
    </fieldset>
    {puestos.isPending && <p role="status">Cargando perfiles de puesto…</p>}
    {puestos.isError && <div role="alert">
      <p>No se pudieron cargar los puestos. Podés guardar los demás datos.</p>
      <button type="button" className="button-secondary" onClick={() => void puestos.refetch()}>Reintentar puestos</button>
    </div>}
    {error && <p role="alert" className="form-error">{error}</p>}
    <div className="action-row">
      <button type="submit" disabled={saving || generando}>Guardar datos del empleado</button>
      <button type="button" className="button-secondary" disabled={saving} onClick={onCancel}>Cancelar edición</button>
    </div>
  </form>;
}
