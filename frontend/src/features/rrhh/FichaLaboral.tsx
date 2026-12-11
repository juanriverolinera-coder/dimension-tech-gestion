import { camposFicha, carpetas, type Carpeta, type FichaBase } from "./legajoDigital";
import { useState, type FormEvent } from "react";
import {
  actualizarEstadoLicencia, descargarAdjuntoLegajo, eliminarAdjuntoLegajo, estadoLaboral, estadosLaborales,
  estadosLicencia, guardarFichaBase, guardarLegajo, mensajeRrhh, registrarEventoHistorial, registrarLicencia, subirAdjuntoLegajo,
  tiposDocumento, tiposEvento, tiposLicencia, type DatosLegajo, type Ficha, type NuevaLicencia, type NuevoEvento,
  type Resolucion, type TipoDocumento,
} from "./rrhhApi";

const pestañas = ["Datos de Legajo", "Historial Laboral", "Licencias y Ausencias", "Documentación Adjunta", "Ficha Base"] as const;
const campos = [
  ["numeroLegajo", "Número de legajo", 40], ["dniCuil", "DNI/CUIL", 30], ["telefono", "Teléfono", 50],
  ["direccion", "Dirección", 200], ["contactoEmergenciaNombre", "Nombre del contacto de emergencia", 120],
  ["contactoEmergenciaTelefono", "Teléfono del contacto de emergencia", 50],
  ["puesto", "Puesto", 80], ["modalidad", "Modalidad", 50],
] as const;
const fecha = (valor?: string | null) => valor ? valor.split("-").reverse().join("/") : "—";
const texto = (datos: FormData, campo: string) => String(datos.get(campo) ?? "").trim();
const opcional = (datos: FormData, campo: string) => texto(datos, campo) || null;
const opciones = (valores: Record<string, string>) => Object.entries(valores).map(([valor, etiqueta]) =>
  <option key={valor} value={valor}>{etiqueta}</option>,
);
const ordenCronologico = <T extends { createdAt: string }>(a: T, b: T) => b.createdAt.localeCompare(a.createdAt);

export function FichaLaboral({ inicial, soloLectura, onLegajo }: {
  inicial: Ficha; soloLectura: boolean; onLegajo?: (id: string, numero: string, estado: string, puesto: string | null) => void;
}) {
  const [ficha, setFicha] = useState(inicial);
  const [carpeta, setCarpeta] = useState<Carpeta | "GENERAL">("GENERAL");
  const [tab, setTab] = useState(0);
  const [ocupado, setOcupado] = useState(false);
  const [aviso, setAviso] = useState<{ exito: boolean; texto: string }>();
  const { empleado, legajo } = ficha;
  const id = empleado.empleadoId;
  const adjuntos = ficha.adjuntos.filter(a => carpeta === "GENERAL" ? !a.carpeta : a.carpeta === carpeta)
    .sort((a, b) => (b.fechaDocumento ?? b.createdAt).localeCompare(a.fechaDocumento ?? a.createdAt) || ordenCronologico(a, b));
  const base: FichaBase = {
    nombreCompleto: `${empleado.nombres} ${empleado.apellidos}`, telefono: legajo?.telefono,
    domicilioReal: legajo?.direccion,
    contactoEmergencia: [legajo?.contactoEmergenciaNombre, legajo?.contactoEmergenciaTelefono].filter(Boolean).join(" · "),
    ...ficha.fichaBase,
  };
  const estadoInicial = empleado.estadoLaboral.toUpperCase() === "EGRESADO" ? "BAJA" : empleado.estadoLaboral.toUpperCase();

  async function ejecutar(operacion: () => Promise<void>, mensaje: string) {
    setOcupado(true);
    setAviso(undefined);
    try {
      await operacion();
      setAviso({ exito: true, texto: mensaje });
    } catch (error) {
      setAviso({ exito: false, texto: mensajeRrhh(error) });
    } finally {
      setOcupado(false);
    }
  }

  function enviar(event: FormEvent<HTMLFormElement>, operacion: (datos: FormData) => Promise<void>,
    mensaje: string, limpiar = true) {
    event.preventDefault();
    const formulario = event.currentTarget;
    const datos = new FormData(formulario);
    const entrada = formulario.elements.namedItem("archivo");
    if (entrada instanceof HTMLInputElement && entrada.files?.[0]) datos.set("archivo", entrada.files[0]);
    void ejecutar(async () => {
      await operacion(datos);
      if (limpiar) formulario.reset();
    }, mensaje);
  }

  async function guardar(datos: FormData) {
    const guardado = await guardarLegajo(id, {
      numeroLegajo: texto(datos, "numeroLegajo"), dniCuil: opcional(datos, "dniCuil"),
      telefono: opcional(datos, "telefono"), direccion: opcional(datos, "direccion"),
      contactoEmergenciaNombre: opcional(datos, "contactoEmergenciaNombre"),
      contactoEmergenciaTelefono: opcional(datos, "contactoEmergenciaTelefono"),
      fechaIngreso: texto(datos, "fechaIngreso"), puesto: opcional(datos, "puesto"),
      modalidad: opcional(datos, "modalidad"), estadoLaboral: texto(datos, "estadoLaboral") as DatosLegajo["estadoLaboral"],
      observaciones: opcional(datos, "observaciones"),
    });
    setFicha((anterior) => ({ ...anterior, legajo: guardado }));
    onLegajo?.(id, guardado.numeroLegajo, guardado.estadoLaboral, guardado.puesto);
  }

  async function agregarEvento(datos: FormData) {
    const evento = await registrarEventoHistorial(id, {
      tipoEvento: texto(datos, "tipoEvento") as NuevoEvento["tipoEvento"], titulo: texto(datos, "titulo"),
      fechaEvento: texto(datos, "fechaEvento"), detalle: opcional(datos, "detalle"),
    });
    setFicha((a) => ({ ...a, historial: [evento, ...a.historial] }));
  }

  async function agregarLicencia(datos: FormData) {
    const fechaInicio = texto(datos, "fechaInicio");
    const fechaFin = texto(datos, "fechaFin");
    if (fechaFin < fechaInicio) throw new Error("La fecha de fin debe ser igual o posterior a la fecha de inicio.");
    const licencia = await registrarLicencia(id, {
      tipoLicencia: texto(datos, "tipoLicencia") as NuevaLicencia["tipoLicencia"],
      fechaInicio, fechaFin, motivo: opcional(datos, "motivo"),
    });
    setFicha((a) => ({ ...a, licencias: [licencia, ...a.licencias] }));
  }

  function resolver(licenciaId: string, estado: Resolucion) {
    if (estado === "RECHAZADA" && !window.confirm("¿Querés rechazar esta licencia?")) return;
    void ejecutar(async () => {
      const licencia = await actualizarEstadoLicencia(licenciaId, estado);
      setFicha((a) => ({ ...a, licencias: a.licencias.map((item) => item.id === licenciaId ? licencia : item) }));
    }, estado === "APROBADA" ? "Licencia aprobada." : "Licencia rechazada.");
  }

  async function subir(datos: FormData) {
    const archivo = datos.get("archivo");
    if (!(archivo instanceof File) || !archivo.size) throw new Error("Seleccioná un archivo PDF, JPG o PNG.");
    if (archivo.size > 10 * 1024 * 1024) throw new Error("El archivo supera el límite de 10 MB.");
    if (!/\.(pdf|jpe?g|png)$/i.test(archivo.name)) throw new Error("Solo se admiten archivos PDF, JPG o PNG.");
    const adjunto = await subirAdjuntoLegajo(id, archivo, texto(datos, "tipoDocumento") as TipoDocumento, texto(datos, "observacion"), carpeta === "GENERAL" ? undefined : {
      carpeta, claseDocumental: texto(datos, "claseDocumental"), fechaDocumento: texto(datos, "fechaDocumento"),
    });
    setFicha((a) => ({ ...a, adjuntos: [adjunto, ...a.adjuntos] }));
  }

  function eliminar(adjuntoId: string, nombre: string) {
    if (!window.confirm(`¿Querés eliminar el adjunto «${nombre}»?`)) return;
    void ejecutar(async () => {
      await eliminarAdjuntoLegajo(adjuntoId);
      setFicha((a) => ({ ...a, adjuntos: a.adjuntos.filter((a) => a.id !== adjuntoId) }));
    }, "Adjunto eliminado.");
  }

  return <article className="rrhh-ficha">
    <header><h2>Ficha Laboral</h2><p>{empleado.nombres} {empleado.apellidos} · {legajo?.numeroLegajo ?? empleado.legajo}</p></header>
    {inicial.acceso && <section aria-label="Puesto y permisos" className="data-panel">
      <strong>{inicial.acceso.puesto ?? "Sin puesto vigente"}</strong>
      {inicial.acceso.permisos.length
        ? <details><summary>Permisos del puesto</summary><ul>{inicial.acceso.permisos.map(permiso =>
          <li key={permiso}>{permiso}</li>)}</ul></details>
        : <p className="muted">Sin permisos de puesto registrados.</p>}
    </section>}
    <nav className="rrhh-pestanas" aria-label="Secciones de la ficha laboral">
      {pestañas.map((nombre, i) => <button key={nombre} className="button-secondary" type="button"
        aria-pressed={i === tab} onClick={() => { setTab(i); setAviso(undefined); }}>{nombre}</button>)}
    </nav>
    {aviso && <p role={aviso.exito ? "status" : "alert"} className={aviso.exito ? "form-success" : "form-error"}>{aviso.texto}</p>}

    <section aria-label={pestañas[tab]}>
      {tab === 0 && <>
        {!legajo && <p className="empty-state">Administración todavía no cargó el legajo laboral.</p>}
        {soloLectura ? <dl className="rrhh-campos">
          {campos.map(([key, label]) => <div key={key}><dt>{label}</dt><dd>{(legajo ? legajo[key]
            : key === "numeroLegajo" ? empleado.legajo : key === "puesto" ? empleado.puesto : null) || "—"}</dd></div>)}
          <div><dt>Fecha de ingreso</dt><dd>{fecha(legajo?.fechaIngreso ?? empleado.fechaIngreso)}</dd></div>
          <div><dt>Estado laboral</dt><dd>{estadoLaboral(legajo?.estadoLaboral ?? empleado.estadoLaboral)}</dd></div>
          <div><dt>Observaciones</dt><dd>{legajo?.observaciones || "—"}</dd></div>
        </dl> : <form onSubmit={(e) => enviar(e, guardar, "Legajo guardado.", false)} key={legajo?.updatedAt}>
          <fieldset disabled={ocupado} className="rrhh-campos">
            {campos.map(([key, label, max]) => <label key={key}>{label}<input name={key} maxLength={max}
              required={key === "numeroLegajo"} pattern={key === "numeroLegajo" ? ".*\\S.*" : undefined}
              defaultValue={(legajo ? legajo[key] : key === "numeroLegajo" ? empleado.legajo : key === "puesto" ? empleado.puesto : null) ?? ""} /></label>)}
            <label>Fecha de ingreso<input name="fechaIngreso" required type="date" defaultValue={legajo?.fechaIngreso ?? empleado.fechaIngreso} /></label>
            <label>Estado laboral<select name="estadoLaboral" defaultValue={legajo?.estadoLaboral ?? estadoInicial}>{opciones(estadosLaborales)}</select></label>
            <label className="rrhh-ancho">Observaciones<textarea name="observaciones" defaultValue={legajo?.observaciones ?? ""} /></label>
            <button type="submit" className="button-primary">Guardar legajo</button>
          </fieldset>
        </form>}
      </>}
      {tab === 1 && <>
        {ficha.historial.length ? <ul className="rrhh-registros">{[...ficha.historial].sort((a, b) =>
          b.fechaEvento.localeCompare(a.fechaEvento) || ordenCronologico(a, b)).map((evento) => <li key={evento.id}>
          <strong>{evento.titulo}</strong><span>{fecha(evento.fechaEvento)} · {tiposEvento[evento.tipoEvento]}</span>
          {evento.detalle && <p>{evento.detalle}</p>}
        </li>)}</ul> : <p className="empty-state">No hay eventos laborales registrados.</p>}
        {!soloLectura && <form onSubmit={(e) => enviar(e, agregarEvento, "Evento laboral registrado.")}>
          <fieldset disabled={ocupado} className="rrhh-campos"><legend>Registrar evento</legend>
            <label>Tipo de evento<select name="tipoEvento">{opciones(tiposEvento)}</select></label>
            <label>Fecha del evento<input name="fechaEvento" type="date" required /></label>
            <label>Título<input name="titulo" required maxLength={150} pattern=".*\S.*" /></label>
            <label>Detalle<textarea name="detalle" /></label>
            <button type="submit" className="button-primary">Agregar evento</button>
          </fieldset>
        </form>}
      </>}
      {tab === 2 && <>
        {ficha.licencias.length ? <ul className="rrhh-registros">{[...ficha.licencias].sort((a, b) =>
          b.fechaInicio.localeCompare(a.fechaInicio) || ordenCronologico(a, b)).map((licencia) => <li key={licencia.id}>
          <strong>{tiposLicencia[licencia.tipoLicencia]}</strong>
          <span>{fecha(licencia.fechaInicio)} al {fecha(licencia.fechaFin)} · {licencia.diasTotales} días · {estadosLicencia[licencia.estado]}</span>
          {licencia.motivo && <p>{licencia.motivo}</p>}
          {!soloLectura && licencia.estado === "PENDIENTE" && <div className="rrhh-acciones">
            <button type="button" className="button-secondary" disabled={ocupado} onClick={() => resolver(licencia.id, "APROBADA")}>Aprobar</button>
            <button type="button" className="button-secondary" disabled={ocupado} onClick={() => resolver(licencia.id, "RECHAZADA")}>Rechazar</button>
          </div>}
        </li>)}</ul> : <p className="empty-state">No hay licencias registradas.</p>}
        {!soloLectura && <form onSubmit={(e) => enviar(e, agregarLicencia, "Licencia registrada.")}>
          <fieldset disabled={ocupado} className="rrhh-campos"><legend>Registrar licencia</legend>
            <label>Tipo de licencia<select name="tipoLicencia">{opciones(tiposLicencia)}</select></label>
            <label>Fecha de inicio<input name="fechaInicio" required type="date" /></label>
            <label>Fecha de fin<input name="fechaFin" required type="date" /></label>
            <label>Motivo<textarea name="motivo" /></label>
            <button type="submit" className="button-primary">Agregar licencia</button>
          </fieldset>
        </form>}
      </>}
      {tab === 3 && <>
        <div className="rrhh-pestanas" aria-label="Carpetas cronológicas">
          <button type="button" className="button-secondary" aria-pressed={carpeta === "GENERAL"} disabled={ocupado}
            onClick={() => setCarpeta("GENERAL")}>General</button>
          {(Object.keys(carpetas) as Carpeta[]).map(item => <button key={item} type="button" className="button-secondary"
            aria-pressed={carpeta === item} disabled={ocupado} onClick={() => setCarpeta(item)}>{carpetas[item].nombre}</button>)}
        </div>
        {adjuntos.length ? <ul className="rrhh-registros">{adjuntos.map((a) => <li key={a.id}>
          <strong>{a.nombreArchivo}</strong><span>{a.claseDocumental ?? tiposDocumento[a.tipoDocumento]} · {fecha(a.fechaDocumento ?? a.createdAt.slice(0, 10))}</span>
          {a.observacion && <p>{a.observacion}</p>}
          <div className="rrhh-acciones">
            <button type="button" className="button-secondary" disabled={ocupado} aria-label={`Descargar ${a.nombreArchivo}`}
              onClick={() => void ejecutar(() => descargarAdjuntoLegajo(a.id, a.nombreArchivo), "Descarga iniciada.")}>Descargar</button>
            {!soloLectura && <button type="button" className="button-secondary" disabled={ocupado}
              aria-label={`Eliminar ${a.nombreArchivo}`} onClick={() => eliminar(a.id, a.nombreArchivo)}>Eliminar</button>}
          </div>
        </li>)}</ul> : <p className="empty-state">No hay documentos adjuntos.</p>}
        {!soloLectura && <form key={carpeta} onSubmit={(e) => enviar(e, subir, "Adjunto cargado.")}>
          <fieldset disabled={ocupado} className="rrhh-campos"><legend>Adjuntar documento</legend>
            {carpeta === "GENERAL" ? <label>Tipo de documento<select name="tipoDocumento">{opciones(tiposDocumento)}</select></label> : <>
              <input type="hidden" name="tipoDocumento" value="OTRO" />
              <label>Clase documental<select name="claseDocumental" required>{carpetas[carpeta].tipos.map(tipo =>
                <option key={tipo}>{tipo}</option>)}</select></label>
              <label>Fecha del documento<input name="fechaDocumento" type="date" required /></label>
            </>}
            <label>Archivo PDF, JPG o PNG (hasta 10 MB)<input name="archivo" type="file" required accept=".pdf,.jpg,.jpeg,.png" /></label>
            <label>Observación<input name="observacion" maxLength={255} /></label>
            <button type="submit" className="button-primary">Subir adjunto</button>
          </fieldset>
        </form>}
      </>}
      {tab === 4 && (soloLectura ? <dl className="rrhh-campos">{camposFicha.map(([key, label]) =>
        <div key={key}><dt>{label}</dt><dd>{base[key] || "—"}</dd></div>)}</dl> :
        <form onSubmit={event => enviar(event, async datos => {
          const valores = Object.fromEntries(camposFicha.map(([key]) => [key, opcional(datos, key)])) as FichaBase;
          const guardada = await guardarFichaBase(id, valores);
          setFicha(prev => ({ ...prev, fichaBase: guardada }));
        }, "Ficha base guardada.", false)}>
          <fieldset className="rrhh-campos" disabled={ocupado}>
            {camposFicha.map(([key, label, max, type]) => <label key={key}>{label}
              {max >= 500 ? <textarea name={key} maxLength={max} defaultValue={base[key] ?? ""} /> :
                <input name={key} type={type ?? "text"} maxLength={max} defaultValue={base[key] ?? ""}
                  inputMode={key === "cuil" || key === "cbu" ? "numeric" : undefined}
                  pattern={key === "cuil" ? "[0-9]{11}" : key === "cbu" ? "[0-9]{22}" : undefined} />}
            </label>)}
            <button type="submit" className="button-primary">Guardar ficha base</button>
          </fieldset>
        </form>)}
    </section>
  </article>;
}
