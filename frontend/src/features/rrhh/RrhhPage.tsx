import { descripcionEquipo, EquipoDirecto } from "./EquipoAsignado";
import { AltaEmpleado } from "./AltaEmpleado";
import { ApiError } from "../../api/client";
import { useEffect, useState } from "react";
import {
  estadoLaboral, listarEmpleadosRrhh, listarSucursalesRrhh, mensajeRrhh, obtenerFichaEmpleado, obtenerMiFicha,
  type Credencial, type Empleado, type Ficha, type Sucursal,
} from "./rrhhApi";
import { EditarEmpleado } from "./EditarEmpleado";
import { AdminPage } from "../admin/AdminPage";
import { FichaLaboral } from "./FichaLaboral";
import "./rrhh.css";

type Carga<T> = { datos: T; error?: never } | { datos?: never; error: string };

const normalizar = (valor: string) => valor.normalize("NFD").replace(/\p{Diacritic}/gu, "").toLowerCase();

function CredencialTemporal({ credencial, onClose }: { credencial: Credencial; onClose(): void }) {
  return <section className="data-panel" aria-label="Credencial temporal">
    <p>Cuenta habilitada para <strong>{credencial.email}</strong>.</p>
    <p>Contraseña temporal <code>{credencial.temporaryCredential}</code></p>
    <button type="button" className="button-secondary" onClick={onClose}>Ocultar credencial</button>
  </section>;
}

function FichaSeleccionada({ empleadoId, soloLectura, administraEmpleados = false, editarAlAbrir = false, onLegajo, onEmpleado }: {
  empleadoId?: string; soloLectura: boolean; administraEmpleados?: boolean; editarAlAbrir?: boolean; onEmpleado?: (empleado: Empleado) => void; onLegajo?: (id: string, numero: string, estado: string, puesto: string | null) => void;
}) {
  const [carga, setCarga] = useState<Carga<Ficha>>();
  const [intento, setIntento] = useState(0);
  const [editando, setEditando] = useState(editarAlAbrir);
  const [revision, setRevision] = useState(0);
  const [guardado, setGuardado] = useState(false);
  const [cuenta, setCuenta] = useState(false);
  useEffect(() => {
    const controller = new AbortController();
    const solicitud = empleadoId ? obtenerFichaEmpleado(empleadoId, controller.signal) : obtenerMiFicha(controller.signal);
    solicitud.then(
      (datos) => { if (!controller.signal.aborted) setCarga({ datos }); },
      (error: unknown) => {
        if (controller.signal.aborted) return;
        const message = error instanceof ApiError && error.status === 404
          ? "No se encontró la ficha laboral. Actualizá el listado e intentá nuevamente."
          : error instanceof ApiError && error.status >= 500
            ? "El servidor no pudo cargar la ficha laboral. Reintentá en unos instantes."
            : mensajeRrhh(error);
        setCarga({ error: message });
      },
    );
    return () => controller.abort();
  }, [empleadoId, intento]);

  if (!carga) return <p role="status">Cargando ficha laboral…</p>;
  if (carga.error) return <>
    <p className="form-error" role="alert">{carga.error}</p>
    <button type="button" className="button-secondary" onClick={() => { setCarga(undefined); setIntento(intento + 1); }}>Reintentar</button>
  </>;
  const ficha = carga.datos;
  if (!ficha) return null;
  const actualizarEquipo = (empleado: Empleado) => {
    setCarga(prev => prev?.datos ? { datos: { ...prev.datos, empleado } } : prev);
    onEmpleado?.(empleado);
  };
  return <>
    {administraEmpleados && (editando
      ? <EditarEmpleado ficha={ficha} onCancel={() => setEditando(false)} onSaved={actualizada => {
        setCarga({ datos: actualizada });
        onEmpleado?.(actualizada.empleado);
        setEditando(false);
        setGuardado(true);
        setRevision(value => value + 1);
      }} />
      : <button type="button" className="button-secondary" onClick={() => {
        setGuardado(false);
        setEditando(true);
      }}>Editar datos del empleado</button>)}
    {administraEmpleados && !editando && ficha.empleado.estadoLaboral.toUpperCase() === "ACTIVO" && ficha.empleado.sucursalId &&
      <EquipoDirecto sucursal={ficha.empleado.sucursalId} empleado={ficha.empleado} onSaved={actualizarEquipo} />}
    {ficha.credencial && <CredencialTemporal credencial={ficha.credencial} onClose={() => setCarga({ datos: { ...ficha, credencial: null } })} />}
    {guardado && <p role="status">Datos del empleado actualizados.</p>}
    <FichaLaboral key={revision} inicial={ficha} soloLectura={soloLectura} onLegajo={onLegajo} />
    {administraEmpleados && empleadoId && <details className="customer-create" onToggle={event => setCuenta(event.currentTarget.open)}>
      <summary>Cuenta de acceso</summary>
      {cuenta && <AdminPage sections={["employees"]} employeeId={empleadoId} titular={ficha.empleado} onEquipo={actualizarEquipo} isAdministrator onBack={() => setCuenta(false)} />}
    </details>}
  </>;
}

export function MiLegajoPage({ onBack }: { onBack: () => void }) {
  return <section className="module-section rrhh">
    <div className="section-heading"><h1>Mi Legajo</h1><button className="button-secondary" onClick={onBack}>Volver al resumen</button></div>
    <FichaSeleccionada soloLectura />
  </section>;
}

function PersonalSucursal({ sucursalId, seleccionInicial = "", administraEmpleados }: { sucursalId: string; seleccionInicial?: string; administraEmpleados: boolean }) {
  const [carga, setCarga] = useState<Carga<Empleado[]>>();
  const [seleccion, seleccionar] = useState(seleccionInicial);
  const [editar, setEditar] = useState(false);
  const [busqueda, setBusqueda] = useState("");
  useEffect(() => {
    const controller = new AbortController();
    listarEmpleadosRrhh(sucursalId, controller.signal).then(
      (datos) => { if (!controller.signal.aborted) setCarga({ datos }); },
      (error: unknown) => { if (!controller.signal.aborted) setCarga({ error: mensajeRrhh(error) }); },
    );
    return () => controller.abort();
  }, [sucursalId]);

  const empleados = carga?.datos?.filter((e) =>
    normalizar(`${e.nombres} ${e.apellidos} ${e.puesto ?? ""} ${e.legajo}`).includes(normalizar(busqueda.trim())),
  );
  return <div className="rrhh-maestro">
    <aside className="rrhh-lista">
      <label htmlFor="rrhh-busqueda">Buscar por nombre, puesto o legajo</label>
      <input id="rrhh-busqueda" type="search" value={busqueda} onChange={(event) => setBusqueda(event.target.value)} />
      {!carga && <p role="status">Cargando empleados…</p>}
      {carga?.error && <p className="form-error" role="alert">{carga.error}</p>}
      {empleados?.length === 0 && <p className="muted">No hay empleados que coincidan con la búsqueda.</p>}
      {empleados?.length ? <ul>{empleados.map((e) => <li key={e.empleadoId}>
        <button type="button" className="button-secondary" aria-pressed={seleccion === e.empleadoId}
          onClick={() => { setEditar(false); seleccionar(e.empleadoId); }}>
          <strong id={`rrhh-empleado-${e.empleadoId}`}>{e.nombres} {e.apellidos}</strong>
          <span>{descripcionEquipo(e.equipo)}</span>
          <span>{e.legajo}{e.puesto ? ` · ${e.puesto}` : ""}</span>
          <span className={e.estadoLaboral.toUpperCase() === "ACTIVO" ? "status-pill active" : "status-pill"}>{estadoLaboral(e.estadoLaboral)}</span>
        </button>
        {administraEmpleados && <button type="button" className="button-secondary rrhh-abrir-edicion" aria-describedby={`rrhh-empleado-${e.empleadoId}`}
          onClick={() => { setEditar(true); seleccionar(e.empleadoId); }}>Ver / Editar ficha</button>}
      </li>)}</ul> : null}
    </aside>
    <div className="rrhh-detalle">{seleccion
      ? <FichaSeleccionada key={`${seleccion}-${editar}`} editarAlAbrir={editar} empleadoId={seleccion} soloLectura={false} administraEmpleados={administraEmpleados}
          onEmpleado={actualizado => setCarga(prev => prev?.datos
            ? { datos: prev.datos.map(e => e.empleadoId === actualizado.empleadoId ? actualizado :
              actualizado.equipo?.terminalId && e.equipo?.terminalId === actualizado.equipo.terminalId ? { ...e, equipo: null } : e) } : prev)}
          onLegajo={(id, legajo, estadoLaboral, puesto) => setCarga((prev) => prev?.datos
            ? { datos: prev.datos.map((e) => e.empleadoId === id ? { ...e, legajo, estadoLaboral, puesto } : e) } : prev)} />
      : <p className="empty-state">Seleccioná un empleado para abrir su ficha laboral.</p>}</div>
  </div>;
}

export function RrhhPage({ sucursalAsignada, onBack, permiteAlta = false }: { sucursalAsignada?: string | null; onBack: () => void; permiteAlta?: boolean }) {
  const [sucursales, setSucursales] = useState<Carga<Sucursal[]>>();
  const [sucursalId, setSucursalId] = useState("");
  const [alta, setAlta] = useState(false);
  const [credencialAlta, setCredencialAlta] = useState<Credencial>();
  const [nuevo, setNuevo] = useState<{ id: string; sucursal: string }>();
  useEffect(() => {
    if (sucursalAsignada) return;
    const controller = new AbortController();
    listarSucursalesRrhh(controller.signal).then(
      (datos) => {
        if (controller.signal.aborted) return;
        const activas = datos.filter((b) => ["ACTIVO", "ACTIVA"].includes(b.status.toUpperCase()));
        setSucursales({ datos: activas });
        setSucursalId((activas.find((b) => b.code.toUpperCase() === "CASEROS") ?? activas[0])?.id ?? "");
      },
      (error: unknown) => { if (!controller.signal.aborted) setSucursales({ error: mensajeRrhh(error) }); },
    );
    return () => controller.abort();
  }, [sucursalAsignada]);

  const activa = sucursalAsignada || sucursalId;
  const opcionesAlta = sucursalAsignada ? [{ id: sucursalAsignada, name: "Sucursal activa" }] : sucursales?.datos ?? [];
  return <section className="module-section rrhh">
    <div className="section-heading"><h1>RRHH / Personal</h1>{permiteAlta && <button type="button" onClick={() => setAlta(true)} disabled={alta}>+ Nuevo empleado</button>}<button className="button-secondary" onClick={onBack}>Volver al resumen</button></div>
    {!sucursalAsignada && <>
      {!sucursales && <p role="status">Cargando sucursales…</p>}
      {sucursales?.error && <p className="form-error" role="alert">{sucursales.error}</p>}
      {sucursales?.datos?.length === 0 && <p className="empty-state">No hay sucursales activas.</p>}
      {!!sucursales?.datos?.length && <div className="rrhh-sucursal">
        <label htmlFor="rrhh-sucursal">Sucursal</label>
        <select id="rrhh-sucursal" value={sucursalId} onChange={(event) => setSucursalId(event.target.value)}>
          {sucursales.datos.map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}
        </select>
      </div>}
    </>}
    {credencialAlta && <CredencialTemporal credencial={credencialAlta} onClose={() => setCredencialAlta(undefined)} />}
    {alta ? <AltaEmpleado sucursales={opcionesAlta} inicial={activa} onCancel={() => setAlta(false)}
      onCreated={(id, sucursal, credencial) => { setCredencialAlta(credencial ?? undefined); setSucursalId(sucursal); setNuevo({ id, sucursal }); setAlta(false); }} />
      : activa && <PersonalSucursal key={`${activa}-${nuevo?.id ?? ""}`} sucursalId={activa} administraEmpleados={permiteAlta}
          seleccionInicial={nuevo?.sucursal === activa ? nuevo.id : ""} />}
  </section>;
}
