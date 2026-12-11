import { AltaEmpleado } from "./AltaEmpleado";
import { ApiError } from "../../api/client";
import { useEffect, useState } from "react";
import {
  estadoLaboral, listarEmpleadosRrhh, listarSucursalesRrhh, mensajeRrhh, obtenerFichaEmpleado, obtenerMiFicha,
  type Empleado, type Ficha, type Sucursal,
} from "./rrhhApi";
import { FichaLaboral } from "./FichaLaboral";
import "./rrhh.css";

type Carga<T> = { datos: T; error?: never } | { datos?: never; error: string };

const normalizar = (valor: string) => valor.normalize("NFD").replace(/\p{Diacritic}/gu, "").toLowerCase();

function FichaSeleccionada({ empleadoId, soloLectura, onLegajo }: {
  empleadoId?: string; soloLectura: boolean; onLegajo?: (id: string, numero: string, estado: string, puesto: string | null) => void;
}) {
  const [carga, setCarga] = useState<Carga<Ficha>>();
  const [intento, setIntento] = useState(0);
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
  return carga.datos && <FichaLaboral inicial={carga.datos} soloLectura={soloLectura} onLegajo={onLegajo} />;
}

export function MiLegajoPage({ onBack }: { onBack: () => void }) {
  return <section className="module-section rrhh">
    <div className="section-heading"><h1>Mi Legajo</h1><button className="button-secondary" onClick={onBack}>Volver al resumen</button></div>
    <FichaSeleccionada soloLectura />
  </section>;
}

function PersonalSucursal({ sucursalId, seleccionInicial = "" }: { sucursalId: string; seleccionInicial?: string }) {
  const [carga, setCarga] = useState<Carga<Empleado[]>>();
  const [seleccion, seleccionar] = useState(seleccionInicial);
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
          onClick={() => seleccionar(e.empleadoId)}>
          <strong>{e.nombres} {e.apellidos}</strong>
          <span>{e.legajo}{e.puesto ? ` · ${e.puesto}` : ""}</span>
          <span className={e.estadoLaboral.toUpperCase() === "ACTIVO" ? "status-pill active" : "status-pill"}>{estadoLaboral(e.estadoLaboral)}</span>
        </button>
      </li>)}</ul> : null}
    </aside>
    <div className="rrhh-detalle">{seleccion
      ? <FichaSeleccionada key={seleccion} empleadoId={seleccion} soloLectura={false}
          onLegajo={(id, legajo, estadoLaboral, puesto) => setCarga((prev) => prev?.datos
            ? { datos: prev.datos.map((e) => e.empleadoId === id ? { ...e, legajo, estadoLaboral, puesto } : e) } : prev)} />
      : <p className="empty-state">Seleccioná un empleado para abrir su ficha laboral.</p>}</div>
  </div>;
}

export function RrhhPage({ sucursalAsignada, onBack, permiteAlta = false }: { sucursalAsignada?: string | null; onBack: () => void; permiteAlta?: boolean }) {
  const [sucursales, setSucursales] = useState<Carga<Sucursal[]>>();
  const [sucursalId, setSucursalId] = useState("");
  const [alta, setAlta] = useState(false);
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
    {alta ? <AltaEmpleado sucursales={opcionesAlta} inicial={activa} onCancel={() => setAlta(false)}
      onCreated={(id, sucursal) => { setSucursalId(sucursal); setNuevo({ id, sucursal }); setAlta(false); }} />
      : activa && <PersonalSucursal key={`${activa}-${nuevo?.id ?? ""}`} sucursalId={activa}
          seleccionInicial={nuevo?.sucursal === activa ? nuevo.id : ""} />}
  </section>;
}
