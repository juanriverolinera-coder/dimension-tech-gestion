import type { Carpeta, FichaBase } from "./legajoDigital";
import { apiBlob, apiRequest } from "../../api/client";

export const estadosLaborales = {
  ACTIVO: "Activo", LICENCIA: "En licencia", SUSPENDIDO: "Suspendido", BAJA: "Baja",
};
export const tiposEvento = {
  INGRESO: "Ingreso", CAMBIO_PUESTO: "Cambio de puesto", CAMBIO_SUCURSAL: "Cambio de sucursal",
  RECONOCIMIENTO: "Reconocimiento", APERCIBIMIENTO: "Apercibimiento", EGRESO: "Egreso",
};
export const tiposLicencia = {
  VACACIONES: "Vacaciones", MEDICA: "Médica", PERSONAL: "Personal", ESTUDIO: "Estudio", OTRA: "Otra",
};
export const estadosLicencia = { PENDIENTE: "Pendiente", APROBADA: "Aprobada", RECHAZADA: "Rechazada" };
export const tiposDocumento = {
  DNI: "DNI", ALTA_TEMPRANA: "Alta temprana", CONTRATO: "Contrato", CERTIFICADO_MEDICO: "Certificado médico", OTRO: "Otro",
};

export type Sucursal = { id: string; code: string; name: string; status: string };
export type Empleado = {
  equipo?: { terminalId: string | null; nombre: string | null; tipo: string; puestoFisico: string; pendiente: boolean } | null;
  empleadoId: string; sucursalId: string | null; nombres: string; apellidos: string;
  legajo: string; fechaIngreso: string; puesto: string | null; estadoLaboral: string;
};
export type DatosLegajo = {
  numeroLegajo: string; dniCuil: string | null; telefono: string | null; direccion: string | null;
  contactoEmergenciaNombre: string | null; contactoEmergenciaTelefono: string | null;
  fechaIngreso: string; puesto: string | null; modalidad: string | null;
  estadoLaboral: keyof typeof estadosLaborales; observaciones: string | null;
};
type Legajo = DatosLegajo & { empleadoId: string; createdAt: string; updatedAt: string };
export type NuevoEvento = {
  tipoEvento: keyof typeof tiposEvento; titulo: string; detalle: string | null; fechaEvento: string;
};
export type NuevaLicencia = {
  tipoLicencia: keyof typeof tiposLicencia; fechaInicio: string; fechaFin: string; motivo: string | null;
};
export type Resolucion = "APROBADA" | "RECHAZADA";
export type TipoDocumento = keyof typeof tiposDocumento;
type Evento = NuevoEvento & { id: string; createdAt: string };
type Licencia = NuevaLicencia & { id: string; estado: keyof typeof estadosLicencia; diasTotales: number; createdAt: string };
type Adjunto = {
  id: string; tipoDocumento: TipoDocumento; nombreArchivo: string; contentType: string;
  tamanoBytes: number; observacion: string | null; createdAt: string;
  carpeta?: Carpeta | null; claseDocumental?: string | null; fechaDocumento?: string | null;
};
export type Credencial = { email: string; temporaryCredential: string };
export type Ficha = { requiereAcceso?: boolean; puestosAdicionales?: string[]; credencial?: Credencial | null; puestoId?: string | null; fichaBase?: FichaBase | null; empleado: Empleado; legajo: Legajo | null; historial: Evento[]; licencias: Licencia[]; adjuntos: Adjunto[]; acceso?: { puesto: string | null; permisos: string[] } };

const base = "/rrhh";
const empleado = (id: string) => `${base}/empleados/${encodeURIComponent(id)}`;
const adjunto = (id: string) => `${base}/adjuntos/${encodeURIComponent(id)}`;
const json = (method: string, payload: object): RequestInit => ({ method, body: JSON.stringify(payload) });

export const listarSucursalesRrhh = (signal?: AbortSignal) => apiRequest<Sucursal[]>("/admin/branches", { signal });
export const listarEmpleadosRrhh = (sucursalId: string, signal?: AbortSignal) =>
  apiRequest<Empleado[]>(`${base}/empleados?${new URLSearchParams({ sucursalId })}`, { signal });
export const obtenerFichaEmpleado = (id: string, signal?: AbortSignal) =>
  apiRequest<Ficha>(`/rrhh/empleados/${encodeURIComponent(id)}`, { signal });
export const obtenerMiFicha = (signal?: AbortSignal) => apiRequest<Ficha>(`${base}/mi-ficha`, { signal });
export const guardarFichaBase = (id: string, datos: FichaBase) =>
  apiRequest<FichaBase>(`${empleado(id)}/ficha-base`, json("PUT", datos));
export const guardarLegajo = (id: string, datos: DatosLegajo) =>
  apiRequest<Legajo>(`${empleado(id)}/legajo`, json("PUT", datos));
export const registrarEventoHistorial = (id: string, datos: NuevoEvento) =>
  apiRequest<Evento>(`${empleado(id)}/historial`, json("POST", datos));
export const registrarLicencia = (id: string, datos: NuevaLicencia) =>
  apiRequest<Licencia>(`${empleado(id)}/licencias`, json("POST", datos));
export const actualizarEstadoLicencia = (id: string, estado: Resolucion) =>
  apiRequest<Licencia>(`${base}/licencias/${encodeURIComponent(id)}/estado`, json("PATCH", { estado }));
export const eliminarAdjuntoLegajo = (id: string) => apiRequest<void>(adjunto(id), { method: "DELETE" });

export function subirAdjuntoLegajo(id: string, file: File, tipoDocumento: TipoDocumento, observacion: string,
  cronologia?: { carpeta: Carpeta; claseDocumental: string; fechaDocumento: string }) {
  const params = new URLSearchParams({ tipoDocumento });
  if (observacion) params.set("observacion", observacion);
  if (cronologia) for (const [key, value] of Object.entries(cronologia)) params.set(key, value);
  const body = new FormData();
  body.set("archivo", file);
  return apiRequest<Adjunto>(`${empleado(id)}/adjuntos?${params}`, { method: "POST", body });
}

export async function descargarAdjuntoLegajo(id: string, nombreArchivo: string) {
  const url = URL.createObjectURL(await apiBlob(`${adjunto(id)}/descargar`));
  const anchor = document.createElement("a");
  anchor.href = url;
  anchor.download = nombreArchivo;
  document.body.append(anchor);
  try {
    anchor.click();
  } finally {
    anchor.remove();
    window.setTimeout(() => URL.revokeObjectURL(url), 1000);
  }
}

export const mensajeRrhh = (error: unknown) => error instanceof Error ? error.message : "No se pudo completar la operación.";

export const estadoLaboral = (estado: string) =>
  estadosLaborales[estado.toUpperCase() as keyof typeof estadosLaborales] ?? estado;
