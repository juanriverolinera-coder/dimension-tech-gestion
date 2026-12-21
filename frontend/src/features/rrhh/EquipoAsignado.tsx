import { useEffect, useState } from "react";
import { apiRequest } from "../../api/client";
import { mensajeRrhh, type Empleado } from "./rrhhApi";

export type Terminal = {
  id: string; name: string; branchId?: string; deviceType?: string; workstationCode?: string;
  assignedEmployeeId?: string | null; assignedEmployeeName?: string; revoked: boolean;
};
type Codigo = { pairingId: string; code: string; expiresAt: string };
const tipos: Record<string, string> = { CELULAR: "Celular", NOTEBOOK: "Notebook", PC: "PC" };
const puestos: Record<string, string> = {
  RECEPCION: "Recepción", TALLER_TECNICO: "Taller técnico", INVENTARIO_COMPRAS: "Inventario y compras",
  CAJA_VENTAS: "Caja y ventas", TESORERIA: "Tesorería"
};

export function descripcionEquipo(equipo: Empleado["equipo"]) {
  if (!equipo) return "Sin equipo fijo";
  return [equipo.pendiente && "Vinculación pendiente", equipo.nombre, tipos[equipo.tipo] ?? equipo.tipo,
    puestos[equipo.puestoFisico] ?? equipo.puestoFisico].filter(Boolean).join(" · ");
}

export function cambioEquipo(form: FormData) {
  const vinculacionId = form.get("vinculacionId");
  if (vinculacionId) return { vinculacionId };
  const terminalId = form.get("terminalId");
  if (terminalId === null) return undefined;
  return terminalId ? { terminalId } : {};
}

type Titular = Pick<Empleado, "empleadoId" | "equipo">;
type Cambio = { sucursalId: string; empleadoId: string | null; terminalId?: string; titularAnteriorId?: string | null; vinculacionId?: string };

export function guardarEquipo(cambio: Cambio) {
  return apiRequest<Empleado | undefined>("/rrhh/equipo", { method: "PUT", body: JSON.stringify(cambio) });
}

type Directo = {
  sucursal: string; empleado: Titular; catalogo?: Terminal[]; onSaved(empleado: Empleado): void;
};

export function EquipoDirecto(props: Directo) {
  const [ocupado, setOcupado] = useState(false);
  return <EquipoAsignado {...props} generando={ocupado} setGenerando={setOcupado} />;
}

export function EquipoAsignado({ sucursal, empleado, generando, setGenerando, catalogo, onSaved }: {
  sucursal: string; empleado?: Titular; generando: boolean; setGenerando(value: boolean): void;
  catalogo?: Terminal[]; onSaved?: Directo["onSaved"];
}) {
  const [aviso, setAviso] = useState("");
  const [terminales, setTerminales] = useState<Terminal[]>([]);
  const [errorLista, setErrorLista] = useState("");
  const [error, setError] = useState("");
  const [nombre, setNombre] = useState("");
  const [tipo, setTipo] = useState("CELULAR");
  const [puesto, setPuesto] = useState("RECEPCION");
  const [emitido, setCodigo] = useState<(Codigo & { asignacion?: Empleado["equipo"] })>();
  const actual = empleado?.equipo;
  const codigo = !onSaved || emitido?.asignacion === actual ? emitido : undefined;
  const inicial = actual?.pendiente ? "pendiente" : actual?.terminalId ?? "";
  const [seleccion, setSeleccion] = useState(inicial);

  useEffect(() => {
    if (!sucursal || catalogo) return;
    const controller = new AbortController();
    apiRequest<Terminal[]>("/admin/devices", { signal: controller.signal }).then(rows => {
      if (!controller.signal.aborted && Array.isArray(rows)) { setErrorLista(""); setTerminales(rows); }
    }).catch(err => { if (!controller.signal.aborted) setErrorLista(mensajeRrhh(err)); });
    return () => controller.abort();
  }, [sucursal, catalogo, inicial]);

  const disponibles = (catalogo ?? terminales).filter(t => !t.revoked && t.branchId === sucursal &&
    (onSaved || !t.assignedEmployeeId || t.assignedEmployeeId === empleado?.empleadoId));

  async function guardar(terminal?: Terminal, vinculacionId?: string) {
    if (!empleado || !onSaved) return;
    const actualizado = await guardarEquipo({
      sucursalId: sucursal, empleadoId: empleado.empleadoId, terminalId: terminal?.id,
      titularAnteriorId: terminal?.assignedEmployeeId, vinculacionId
    });
    if (actualizado) {
      onSaved(actualizado);
      setAviso("Asignación actualizada.");
      return actualizado.equipo;
    }
  }

  async function elegir(id: string) {
    setError(""); setAviso("");
    if (!onSaved) { setSeleccion(id); setCodigo(undefined); return; }
    setGenerando(true);
    try {
      const terminal = disponibles.find(t => t.id === id);
      if (id && !terminal) { setError("Actualizá la lista de equipos."); return; }
      await guardar(terminal);
      setCodigo(undefined);
    } catch (err) { setError(mensajeRrhh(err)); }
    finally { setGenerando(false); }
  }

  async function generar() {
    setGenerando(true);
    setError("");
    try {
      const result = await apiRequest<Codigo>("/admin/device-pairings", {
        method: "POST", body: JSON.stringify({ branchId: sucursal, workstationCode: puesto, deviceType: tipo, deviceName: nombre.trim() || null, expiresMinutes: 30 })
      });
      const asignacion = onSaved ? await guardar(undefined, result.pairingId) : undefined;
      setCodigo({ ...result, asignacion });
      setSeleccion("nuevo");
    } catch (err) { setError(mensajeRrhh(err)); }
    finally { setGenerando(false); }
  }

  return <fieldset className="form-span equipo-asignado" disabled={!sucursal || generando}>
    <legend>Terminal / Equipo asignado</legend>
    {onSaved && <small>Los cambios se guardan al elegir una opción.</small>}
    <label>Equipo vinculado<select value={onSaved ? inicial : seleccion} onChange={e => void elegir(e.target.value)}>
      <option value="">Sin equipo fijo</option>
      {actual && !disponibles.some(t => t.id === inicial) && <option value={inicial}>{descripcionEquipo(actual)}</option>}
      {!onSaved && codigo && <option value="nuevo">Equipo nuevo · {tipos[tipo]} · {puestos[puesto]}</option>}
      {disponibles.map(t => <option key={t.id} value={t.id}>
        {t.name} · {tipos[t.deviceType ?? ""] ?? t.deviceType ?? "Terminal"} · {puestos[t.workstationCode ?? ""] ?? t.workstationCode}
        {onSaved && t.assignedEmployeeId && t.assignedEmployeeId !== empleado?.empleadoId ? " · Reasignar de " + t.assignedEmployeeName : ""}
      </option>)}
    </select></label>
    {errorLista && <p role="alert">{errorLista}</p>}
    {aviso && <small role="status">{aviso}</small>}
    {!onSaved && (codigo ? <input type="hidden" name="vinculacionId" value={codigo.pairingId} />
      : seleccion !== inicial && <input type="hidden" name="terminalId" value={seleccion} />)}
    <details open={onSaved ? undefined : true}>
      <summary>Vincular equipo nuevo</summary>
    <div className="form-grid">
      <label>Nombre del equipo nuevo (opcional)<input maxLength={100} value={nombre} disabled={!!codigo}
        placeholder="Ej. Notebook de taller" onChange={e => setNombre(e.target.value)} /></label>
      <label>Tipo de equipo nuevo<select disabled={!!codigo} value={tipo} onChange={e => setTipo(e.target.value)}>
        {Object.entries(tipos).map(([id, label]) => <option key={id} value={id}>{label}</option>)}
      </select></label>
      <label>Puesto físico del equipo nuevo<select disabled={!!codigo} value={puesto} onChange={e => setPuesto(e.target.value)}>
        {Object.entries(puestos).map(([id, label]) => <option key={id} value={id}>{label}</option>)}
      </select></label>
    </div>
    <button type="button" className="button-secondary" onClick={() => void generar()}>
      + Asignar / Generar código para equipo nuevo
    </button>
    </details>
    {codigo && (!onSaved || actual?.pendiente) && <div className="success-note" role="status">
      Código de vinculación temporal <strong>{codigo.code}</strong> · Vence a las {new Date(codigo.expiresAt).toLocaleTimeString("es-AR")}.
      {onSaved ? <p>Ya podés usar el código con la cuenta del empleado.</p> : <p>Copiá el código antes de guardar. Guardá la ficha para activarlo y usalo una sola vez con la cuenta del empleado en el equipo nuevo.</p>}
      <button type="button" className="button-secondary" onClick={() => { setCodigo(undefined); setSeleccion(inicial); }}>{onSaved ? "Ocultar código" : "Descartar código"}</button>
    </div>}
    {error && <p role="alert">{error}</p>}
  </fieldset>;
}

export function actualizarTitular<T extends Terminal>(rows: T[], empleado: Empleado): T[] {
  return rows.map(t => {
    if (t.id === empleado.equipo?.terminalId) return { ...t, assignedEmployeeId: empleado.empleadoId,
      assignedEmployeeName: [empleado.nombres, empleado.apellidos].join(" ") };
    if (t.assignedEmployeeId === empleado.empleadoId) return { ...t, assignedEmployeeId: null, assignedEmployeeName: "" };
    return t;
  });
}
