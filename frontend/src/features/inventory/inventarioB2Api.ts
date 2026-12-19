import { ApiError, apiBlob, apiRequest } from "../../api/client";

export type TipoItem = "REPUESTO" | "PRODUCTO";
export type Sucursal = { sucursalId: string; depositoId?: string };
export type Item = Sucursal & {
  itemId: string; sku: string; nombre: string; descripcion: string | null; sucursalNombre: string;
  tipoItem: TipoItem; marcaDispositivo: string | null; modeloCompatible: string | null;
  calidadRepuesto: string | null; ubicacionGaveta: string | null; categoriaComercial: string | null;
  codigoBarrasFabricante: string | null; stockMinimo: number; stockDisponible: number; stockCuarentena: number; stockSalon?: number; stockDeposito?: number;
  fotoVersion?: string | null;
  marca?: string | null; modelo?: string | null; color?: string | null;
  precioVentaArs: number | null; precioVentaUsd: number | null;
};
export type Alta = Required<Sucursal> & {
  categoriaId?: string; nombre: string; descripcion?: string; sku?: string; stockInicial: number; stockMinimo?: number;
  codigoBarrasFabricante?: string; costoUnitario?: number; monedaCosto?: string; precioVentaArs?: number; precioVentaUsd?: number;
};
export type AltaRepuesto = Alta & {
  marcaDispositivo?: string; modeloCompatible?: string; calidadRepuesto?: string; ubicacionGaveta?: string;
};
export type AltaProducto = Alta & { rubroId: string; marca?: string; modelo?: string; color?: string; codigoBarrasFabricante?: string };
export type Categoria = { id: string; codigo: string; nombre: string };
type Saldo = Required<Sucursal> & { itemId: string; sku: string; stockDisponible: number; stockCuarentena: number };
type Movimiento = Sucursal & {
  id: string; sku: string; usuarioId: string | null; creadoEn: string; tipoMovimiento: string;
  cantidad: number; motivo: string; referenciaExterna: string | null;
};
type Pagina<T> = { items: T[]; page: number; size: number; total: number };
type Paginacion = Sucursal & { page: number; size?: number };
export type FormatoEtiqueta = {
  formato: "A4" | "TERMICA_50X25"; anchoEtiquetaMm: number; altoEtiquetaMm: number;
  anchoPapelMm: number; altoPapelMm: number; columnas: number; filas: number; margenMm: number;
};
export type Etiqueta = Pick<Item, "itemId" | "sku" | "nombre" | "tipoItem" | "sucursalNombre" | "ubicacionGaveta" | "precioVentaArs" | "precioVentaUsd">
  & { qrImageBase64: string; qrPayload: string; formatosImpresion: FormatoEtiqueta[] };

const base = "/inventario";

function get<T>(path: string, filters: Record<string, string | number | boolean | undefined>) {
  const params = new URLSearchParams();
  for (const [name, value] of Object.entries(filters)) {
    if (value !== undefined && value !== "") params.set(name, String(value));
  }
  return apiRequest<T>(`${base}${path}?${params}`);
}

function post(path: string, payload: object) {
  return apiRequest<Saldo>(base + path, { method: "POST", body: JSON.stringify(payload) });
}

export const listarCategorias = (sucursalId: string, tipoItem: TipoItem) => get<Categoria[]>("/categorias", { sucursalId, tipoItem });
export const crearRubro = (sucursalId: string, nombre: string, repuesto = false) => apiRequest<Categoria>(base + (repuesto ? "/categorias/repuestos" : "/categorias/comerciales"), {
  method: "POST", body: JSON.stringify({ sucursalId, nombre }),
});
export const crearRepuesto = (payload: AltaRepuesto) => post("/repuestos", payload);
export function crearProducto(payload: AltaProducto, foto?: File) {
  if (!foto?.size) return post("/productos", payload);
  const body = archivoFoto(foto);
  body.set("datos", new Blob([JSON.stringify(payload)], { type: "application/json" }));
  return apiRequest<Saldo>(base + "/productos", { method: "POST", body });
}

function archivoFoto(foto: File) {
  if (foto.size > 5 * 1024 * 1024) throw new ApiError(400, "La foto debe pesar hasta 5 MB.");
  const body = new FormData();
  body.set("foto", foto);
  return body;
}

const rutaFoto = (item: Item) => `${base}/${encodeURIComponent(item.itemId)}/foto?sucursalId=${encodeURIComponent(item.sucursalId)}`;
export const obtenerFoto = (item: Item, signal: AbortSignal) => apiBlob(rutaFoto(item), { signal });
export const actualizarFoto = (item: Item, foto: File) =>
  apiRequest<void>(rutaFoto(item), { method: "PUT", body: archivoFoto(foto) });
export const cambiarEstado = (itemId: string, sucursalId: string, discontinuar: boolean) =>
  post(`/${itemId}/estado`, { sucursalId, discontinuar });
export const listarInventario = (filters: Paginacion & { tipoItem?: TipoItem; q?: string; soloEnCuarentena?: boolean; discontinuados?: boolean }) =>
  get<Pagina<Item>>("", filters);
export type CambioStock = Sucursal & { cantidad: number; motivo: string };
type EntradaCuarentena = CambioStock & { referenciaExterna?: string };
export const enviarACuarentena = (itemId: string, payload: EntradaCuarentena) => post(`/${itemId}/cuarentena`, payload);
export const registrarDevolucion = (itemId: string, payload: EntradaCuarentena) => post(`/${itemId}/devoluciones`, payload);
export const resolverCuarentena = (itemId: string, payload: CambioStock & { aprobarReingreso: boolean }) =>
  post(`/${itemId}/cuarentena/resolver`, payload);
export const listarMovimientosCuarentena = (filters: Paginacion & { itemId?: string }) =>
  get<Pagina<Movimiento>>("/cuarentena/movimientos", filters);
export const obtenerEtiquetaQr = (itemId: string, scope: Sucursal) => get<Etiqueta>(`/${itemId}/etiqueta-qr`, scope);
export const escanearCodigo = (codigo: string, scope: Sucursal) => get<Item>("/escanear", { ...scope, codigo });

export const transferirStockInterno = (itemId: string, payload: Required<Sucursal> & { haciaSalon: boolean; cantidad: number }) =>
  post(`/${encodeURIComponent(itemId)}/transferencias-internas`, payload);

export function guardarCodigos(item: Item, sku: string, codigoBarrasFabricante: string) {
  return apiRequest<void>(`/inventario/${encodeURIComponent(item.itemId)}/codigos?sucursalId=${encodeURIComponent(item.sucursalId)}`, {
    method: "PUT", body: JSON.stringify({ sku, codigoBarrasFabricante })
  });
}
