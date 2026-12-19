import { useEffect, useState } from "react";
import { apiRequest } from "../../api/client";
import { mensajeRrhh, type Empleado } from "./rrhhApi";

type Terminal = {
  id: string; name: string; branchId: string; deviceType: string; workstationCode: string;
  assignedEmployeeId?: string; revoked: boolean;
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

export function EquipoAsignado({ sucursal, empleado, generando, setGenerando }: {
  sucursal: string; empleado?: Empleado; generando: boolean; setGenerando(value: boolean): void;
}) {
  const [terminales, setTerminales] = useState<Terminal[]>([]);
  const [errorLista, setErrorLista] = useState("");
  const [error, setError] = useState("");
  const [nombre, setNombre] = useState("");
  const [tipo, setTipo] = useState("CELULAR");
  const [puesto, setPuesto] = useState("RECEPCION");
  const [codigo, setCodigo] = useState<Codigo>();
  const actual = empleado?.equipo;
  const inicial = actual?.pendiente ? "pendiente" : actual?.terminalId ?? "";
  const [seleccion, setSeleccion] = useState(inicial);

  useEffect(() => {
    if (!sucursal) return;
    const controller = new AbortController();
    apiRequest<Terminal[]>("/admin/devices", { signal: controller.signal }).then(rows => {
      if (!controller.signal.aborted && Array.isArray(rows)) setTerminales(rows);
    }).catch(err => { if (!controller.signal.aborted) setErrorLista(mensajeRrhh(err)); });
    return () => controller.abort();
  }, [sucursal]);

  const disponibles = terminales.filter(t => !t.revoked && t.branchId === sucursal &&
    (!t.assignedEmployeeId || t.assignedEmployeeId === empleado?.empleadoId));

  async function generar() {
    setGenerando(true);
    setError("");
    try {
      const result = await apiRequest<Codigo>("/admin/device-pairings", {
        method: "POST", body: JSON.stringify({ branchId: sucursal, workstationCode: puesto, deviceType: tipo, deviceName: nombre.trim() || null, expiresMinutes: 30 })
      });
      setCodigo(result);
      setSeleccion("nuevo");
    } catch (err) { setError(mensajeRrhh(err)); }
    finally { setGenerando(false); }
  }

  return <fieldset className="form-span" disabled={!sucursal || generando}>
    <legend>Terminal / Equipo asignado</legend>
    <label>Equipo vinculado<select value={seleccion} onChange={e => {
      setSeleccion(e.target.value); setCodigo(undefined); setError("");
    }}>
      <option value="">Sin equipo fijo</option>
      {actual && !disponibles.some(t => t.id === inicial) && <option value={inicial}>{descripcionEquipo(actual)}</option>}
      {codigo && <option value="nuevo">Equipo nuevo · {tipos[tipo]} · {puestos[puesto]}</option>}
      {disponibles.map(t => <option key={t.id} value={t.id}>
        {t.name} · {tipos[t.deviceType] ?? t.deviceType ?? "Terminal"} · {puestos[t.workstationCode] ?? t.workstationCode}
      </option>)}
    </select></label>
    {errorLista && <p role="alert">{errorLista}</p>}
    {codigo ? <input type="hidden" name="vinculacionId" value={codigo.pairingId} />
      : seleccion !== inicial && <input type="hidden" name="terminalId" value={seleccion} />}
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
    {codigo && <div className="success-note" role="status">
      Código de vinculación temporal <strong>{codigo.code}</strong> · Vence a las {new Date(codigo.expiresAt).toLocaleTimeString("es-AR")}.
      <p>Copiá el código antes de guardar. Guardá la ficha para activarlo y usalo una sola vez con la cuenta del empleado en el equipo nuevo.</p>
      <button type="button" className="button-secondary" onClick={() => { setCodigo(undefined); setSeleccion(inicial); }}>Descartar código</button>
    </div>}
    {error && <p role="alert">{error}</p>}
  </fieldset>;
}
