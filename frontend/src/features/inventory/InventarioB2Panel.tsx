import { publicText } from "../../lib/publicText";
import { FotoProducto } from "./FotoProducto";
import { useState, type FormEvent } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { EtiquetaQrPrintModal, preciosEtiqueta } from "./EtiquetaQrPrintModal";
import { IngresoInventario, mensajeInventario } from "./IngresoInventario";
import { InventarioDialog } from "./InventarioDialog";
import {
  cambiarEstado, guardarCodigos, enviarACuarentena, escanearCodigo, listarInventario, listarMovimientosCuarentena,
  registrarDevolucion, resolverCuarentena, transferirStockInterno, type Item, type Sucursal
} from "./inventarioB2Api";
import type { Warehouse } from "./inventoryApi";
import "./inventarioB2.css";

function EdicionCodigos({ item, onClose, onSaved }: { item: Item; onClose(): void; onSaved(): void }) {
  const save = useMutation({
    mutationFn: (data: FormData) => guardarCodigos(item, String(data.get("sku")), String(data.get("fabricante"))),
    onSuccess: onSaved
  });
  return <InventarioDialog title={`Editar códigos · ${item.nombre}`} onClose={onClose}>
    <form className="customer-form" onSubmit={event => {
      event.preventDefault();
      save.mutate(new FormData(event.currentTarget));
    }}>
      <label>Código comercial<input name="sku" defaultValue={publicText(item.sku).includes("—") ? "" : item.sku} maxLength={48} required /></label>
      <label>Código de barras fabricante<input name="fabricante" defaultValue={item.codigoBarrasFabricante ?? ""} maxLength={100} /></label>
      {save.isError && <p role="alert">{mensajeInventario(save.error, "No se pudieron guardar los códigos.")}</p>}
      <button disabled={save.isPending}>Guardar códigos</button>
    </form>
  </InventarioDialog>;
}

const PAGE_SIZE = 25;
const filtros = [
  ["REPUESTO", "Repuestos (Taller)"], ["PRODUCTO", "Productos (Venta al público)"], ["CUARENTENA", "En Cuarentena"], ["BAJA", "Discontinuados"]
] as const;
type Filtro = (typeof filtros)[number][0];
type Accion = "cuarentena" | "devolucion" | "resolver";
const acciones: Record<Accion, string> = {
  cuarentena: "Enviar a cuarentena", devolucion: "Registrar devolución", resolver: "Resolver cuarentena"
};
const movimientoNombre: Record<string, string> = {
  ENVIO_CUARENTENA: "Envío a cuarentena", DEVOLUCION_CLIENTE: "Devolución de cliente",
  REINGRESO_APROBADO: "Reingreso aprobado", BAJA_RMA: "Baja definitiva RMA"
};

function Paginador({ page, total, onPage }: { page: number; total: number; onPage(value: number): void }) {
  if (total <= PAGE_SIZE && page === 0) return null;
  return <div className="b2-actions">
    <button type="button" className="button-secondary compact" disabled={page === 0} onClick={() => onPage(page - 1)}>Anterior</button>
    <span>Página {page + 1}</span>
    <button type="button" className="button-secondary compact" disabled={(page + 1) * PAGE_SIZE >= total}
      onClick={() => onPage(page + 1)}>Siguiente</button>
  </div>;
}

function MovimientoDialog({ item, accion, scope, depositos, onClose, onSaved }: {
  item: Item; accion: Accion; scope: Sucursal; depositos: Warehouse[]; onClose(): void; onSaved(message: string): void;
}) {
  const mutation = useMutation({
    mutationFn: (data: FormData) => {
      const deposito = String(data.get("depositoId") ?? "");
      const request = { sucursalId: scope.sucursalId, depositoId: depositos.length === 1 ? depositos[0].id : deposito || undefined,
        cantidad: Number(data.get("cantidad")), motivo: String(data.get("motivo")).trim() };
      const referenciaExterna = String(data.get("referenciaExterna") ?? "").trim() || undefined;
      switch (accion) {
        case "cuarentena": return enviarACuarentena(item.itemId, { ...request, referenciaExterna });
        case "devolucion": return registrarDevolucion(item.itemId, { ...request, referenciaExterna });
        case "resolver": return resolverCuarentena(item.itemId, { ...request, aprobarReingreso: data.get("resultado") === "reingresar" });
      }
    },
    onSuccess: (saldo, data) => onSaved(
      accion === "cuarentena" ? `${publicText(saldo.sku)}: envío a cuarentena registrado.`
        : accion === "devolucion" ? `${publicText(saldo.sku)}: devolución registrada en cuarentena.`
          : data.get("resultado") === "reingresar" ? `${publicText(saldo.sku)}: reingreso aprobado.` : `${publicText(saldo.sku)}: baja definitiva RMA registrada.`
    )
  });

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!mutation.isPending) mutation.mutate(new FormData(event.currentTarget));
  }

  const max = accion === "resolver" ? item.stockCuarentena : accion === "cuarentena" ? Math.floor(item.stockDisponible) : undefined;
  return <InventarioDialog title={acciones[accion]} busy={mutation.isPending} onClose={onClose}>
    <p>{item.nombre} · {publicText(item.sku)}</p>
    <form className="customer-form" onSubmit={submit}>
      <fieldset disabled={mutation.isPending}>
        <div className="form-grid">
          {depositos.length === 1 ? <p>Depósito: <strong>{depositos[0].name}</strong></p> : <label>Depósito<select name="depositoId" defaultValue={scope.depositoId ?? ""}>
            <option value="">Detectar depósito del ítem</option>
            {depositos.map((deposito) => <option key={deposito.id} value={deposito.id}>{deposito.name}</option>)}
          </select></label>}
          <label>Cantidad<input name="cantidad" type="number" min={1} max={max} step={1} defaultValue={1} required /></label>
          <label>Motivo<input name="motivo" required maxLength={2000} /></label>
          {accion === "resolver" ? <label>Resolución<select name="resultado" required defaultValue="">
            <option value="">Seleccionar</option>
            <option value="reingresar">Reingresar a stock disponible</option>
            <option value="baja">Dar de baja definitiva RMA</option>
          </select></label> : <label>Referencia de venta u orden<input name="referenciaExterna" maxLength={120} /></label>}
        </div>
        {mutation.isError && <p role="alert" className="form-error">{mensajeInventario(mutation.error, "No se pudo registrar el movimiento.")}</p>}
        <button type="submit">{mutation.isPending ? "Registrando…" : "Confirmar movimiento"}</button>
      </fieldset>
    </form>
  </InventarioDialog>;
}

function StockComercial({ item }: { item: Item }) {
  if (item.tipoItem !== "PRODUCTO") return <>{item.stockDisponible}</>;
  return <dl className="b2-stock-comercial">
    <div><dt>Salón de Ventas</dt><dd>{item.stockSalon ?? 0}</dd></div>
    <div><dt>Depósito</dt><dd>{item.stockDeposito ?? item.stockDisponible}</dd></div>
    <div><dt>Total disponible</dt><dd>{item.stockDisponible}</dd></div>
  </dl>;
}

function TransferenciaDialog({ item, scope, onClose, onSaved }: {
  item: Item; scope: Required<Sucursal>; onClose(): void; onSaved(): void;
}) {
  const [haciaSalon, setHaciaSalon] = useState(true);
  const max = haciaSalon ? item.stockDeposito ?? item.stockDisponible : item.stockSalon ?? 0;
  const save = useMutation({
    mutationFn: (cantidad: number) => transferirStockInterno(item.itemId, { ...scope, cantidad, haciaSalon }),
    onSuccess: onSaved,
  });
  return <InventarioDialog title="Transferencia interna" busy={save.isPending} onClose={onClose}>
    <p>{item.nombre} · {publicText(item.sku)}</p>
    <StockComercial item={item} />
    <form className="customer-form" onSubmit={event => {
      event.preventDefault();
      const cantidad = Number(new FormData(event.currentTarget).get("cantidad"));
      if (!save.isPending && cantidad > 0 && cantidad <= max) save.mutate(cantidad);
    }}>
      <fieldset disabled={save.isPending} className="form-grid">
        <label>Dirección<select value={haciaSalon ? "salon" : "deposito"} onChange={e => setHaciaSalon(e.target.value === "salon")}>
          <option value="salon">Depósito → Salón de Ventas</option>
          <option value="deposito">Salón de Ventas → Depósito</option>
        </select></label>
        <label>Cantidad<input name="cantidad" type="number" min="0.0001" max={max} step="0.0001" required /></label>
        <button type="submit" disabled={max <= 0}>Confirmar transferencia</button>
      </fieldset>
      {max <= 0 && <p className="field-hint">El origen no tiene unidades disponibles.</p>}
      {save.isError && <p role="alert" className="form-error">{mensajeInventario(save.error, "No se pudo registrar la transferencia.")}</p>}
    </form>
  </InventarioDialog>;
}

export function InventarioB2Panel({ sucursalId, depositos, esAdministrador, puedeAjustar }: {
  sucursalId: string; depositos: Warehouse[]; esAdministrador: boolean; puedeAjustar: boolean;
}) {
  const cache = useQueryClient();
  const [vista, setVista] = useState<"catalogo" | "ingreso" | "historial">("catalogo");
  const [tipoAlta, setTipoAlta] = useState<"REPUESTO" | "PRODUCTO" | null>(null);
  const [depositoSeleccionado, setDepositoId] = useState<string>();
  const depositoId = depositoSeleccionado ?? (depositos.find(deposito => deposito.type?.toUpperCase() === "PRINCIPAL")
    ?? depositos[0])?.id ?? "";
  const [filtro, setFiltro] = useState<Filtro>("REPUESTO");
  const [texto, setTexto] = useState("");
  const [q, setQ] = useState("");
  const [codigo, setCodigo] = useState("");
  const [lectura, setLectura] = useState("");
  const [page, setPage] = useState(0);
  const [historyPage, setHistoryPage] = useState(0);
  const [alta, setAlta] = useState<{ sku: string; itemId: string; depositoId: string } | null>(null);
  const [notice, setNotice] = useState("");
  const [etiqueta, setEtiqueta] = useState<{ itemId: string; scope: Sucursal } | null>(null);
  const [transferencia, setTransferencia] = useState<Item | null>(null);
  const [movimiento, setMovimiento] = useState<{ item: Item; accion: Accion } | null>(null);
  const scope = { sucursalId, depositoId: depositoId || undefined };

  const [target, setTarget] = useState<Item | null>(null);
  const discontinued = filtro === "BAJA";
  const change = useMutation({
    mutationFn: (item: Item) => cambiarEstado(item.itemId, sucursalId, !discontinued),
    onSuccess: () => {
      setTarget(null);
      setLectura("");
      setNotice(discontinued ? "Ítem reactivado." : "Ítem discontinuado.");
      actualizar();
    }
  });
  const filtrosCatalogo = {
    discontinuados: discontinued || undefined,
    ...scope, page, size: PAGE_SIZE, q,
    tipoItem: filtro === "REPUESTO" || filtro === "PRODUCTO" ? filtro : undefined,
    soloEnCuarentena: filtro === "CUARENTENA"
  };
  const listado = useQuery({
    queryKey: ["inventario-b2", filtrosCatalogo],
    queryFn: () => listarInventario(filtrosCatalogo), enabled: vista === "catalogo", retry: false
  });
  const scan = useQuery({
    queryKey: ["inventario-b2-escaneo", scope, lectura],
    queryFn: () => escanearCodigo(lectura, scope), enabled: vista === "catalogo" && Boolean(lectura), retry: false
  });
  const historial = useQuery({
    queryKey: ["inventario-b2-historial", scope, historyPage],
    queryFn: () => listarMovimientosCuarentena({ ...scope, page: historyPage, size: PAGE_SIZE }),
    enabled: vista === "historial", retry: false
  });

  function actualizar() {
    for (const key of ["inventario-b2", "inventario-b2-escaneo", "inventario-b2-historial", "inventory-catalog", "spare-parts-catalog", "approved-spare-part-requests", "dashboard-shortages", "stock", "inventory-locations"]) {
      void cache.invalidateQueries({ queryKey: [key] });
    }
  }

  function imprimir(itemId: string, deposito?: string) {
    setEtiqueta({ itemId, scope: { sucursalId, depositoId: deposito || scope.depositoId } });
  }

  const depositoTransferencia = depositoId || (depositos.length === 1 ? depositos[0].id : "");

  const [edicionCodigos, setEdicionCodigos] = useState<Item | null>(null);

  function botones(item: Item) {
    return <div className="b2-actions">
      <button type="button" className="button-secondary compact" onClick={() => imprimir(item.itemId)}>Imprimir QR</button>
      {esAdministrador && puedeAjustar && <button type="button" className="button-secondary compact"
        onClick={() => setEdicionCodigos(item)}>Editar códigos</button>}
      {item.tipoItem === "PRODUCTO" && puedeAjustar && depositoTransferencia && <button type="button"
        className="button-secondary compact" onClick={() => setTransferencia(item)}>Transferencia interna</button>}
      {puedeAjustar && (Object.entries(acciones) as [Accion, string][]).map(([accion, label]) =>
        <button key={accion} type="button" className="button-secondary compact"
          disabled={accion === "resolver" ? item.stockCuarentena === 0 : accion === "cuarentena" && item.stockDisponible < 1}
          onClick={() => setMovimiento({ item, accion })}>{label}</button>)}
    </div>;
  }

  return <div className="b2-inventario">
    {edicionCodigos && <EdicionCodigos item={edicionCodigos} onClose={() => setEdicionCodigos(null)}
      onSaved={() => {
        setEdicionCodigos(null);
        void listado.refetch();
        if (lectura) void scan.refetch();
      }} />}
    <nav className="module-tabs" aria-label="Operaciones de inventario">
      <button type="button" className={vista === "catalogo" ? "tab active" : "tab"} aria-pressed={vista === "catalogo"} onClick={() => setVista("catalogo")}>Catálogo</button>
      {esAdministrador && <button type="button" className={vista === "ingreso" ? "tab active" : "tab"} aria-pressed={vista === "ingreso"}
        onClick={() => setVista("ingreso")}>Ingreso a Inventario</button>}
      <button type="button" className={vista === "historial" ? "tab active" : "tab"} aria-pressed={vista === "historial"}
        onClick={() => setVista("historial")}>Movimientos de cuarentena</button>
    </nav>
    {vista !== "ingreso" && <div className="b2-deposito form-grid"><label>Filtrar por depósito<select value={depositoId} onChange={(event) => {
      setDepositoId(event.target.value); setPage(0); setHistoryPage(0); setLectura("");
    }}><option value="">Todos los depósitos</option>{depositos.map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}</select></label></div>}
    {target && esAdministrador && <InventarioDialog title={discontinued ? "Reactivar ítem" : "Discontinuar ítem"}
      busy={change.isPending} onClose={() => setTarget(null)}>
      <p>{publicText(target.sku)} · {target.nombre}</p>
      <p>{discontinued ? "Volverá a los selectores activos." : "Se ocultará en ventas, compras y taller. Si es compartido, se ocultará en todas las sucursales. Se conservarán las existencias y el historial."}</p>
      {change.isError && <p role="alert">{mensajeInventario(change.error, "No se pudo cambiar el estado.")}</p>}
      <button type="button" disabled={change.isPending} onClick={() => change.mutate(target)}>Confirmar</button>
    </InventarioDialog>}
    {notice && <p role="status" className="success-note">{notice}</p>}
    {vista === "ingreso" && esAdministrador && <section className="data-panel">
      <h2>Ingreso a Inventario</h2>
      <div className="b2-ramas">
        <button type="button" className="button-secondary" aria-pressed={tipoAlta === "REPUESTO"}
          onClick={() => { setTipoAlta("REPUESTO"); setAlta(null); }}>Ingresar repuesto (Taller)</button>
        <button type="button" className="button-secondary" aria-pressed={tipoAlta === "PRODUCTO"}
          onClick={() => { setTipoAlta("PRODUCTO"); setAlta(null); }}>Ingresar producto / accesorio (Mostrador)</button>
      </div>
      {alta ? <div className="success-note"><p role="status">Ítem registrado. SKU: <strong>{publicText(alta.sku)}</strong></p>
        <div className="b2-actions">
          <button type="button" className="button-secondary" onClick={() => imprimir(alta.itemId, alta.depositoId)}>Imprimir etiqueta QR</button>
          <button type="button" className="button-secondary" onClick={() => setAlta(null)}>Registrar otro ítem</button>
        </div>
      </div> : tipoAlta && <IngresoInventario key={tipoAlta} tipo={tipoAlta} sucursalId={sucursalId} depositos={depositos}
        esAdministrador={esAdministrador} onCreated={(item) => { setAlta(item); actualizar(); }} />}
    </section>}
    {vista === "catalogo" && <>
      <section className="data-panel">
        <h2>Catálogo, cuarentena y devoluciones</h2>
        <div className="module-tabs" aria-label="Filtros del catálogo">{filtros.filter(([id]) => esAdministrador || id !== "BAJA").map(([id, label]) =>
          <button type="button" className={filtro === id ? "tab active" : "tab"} key={id} aria-pressed={filtro === id}
            onClick={() => { setFiltro(id); setPage(0); }}>{label}</button>)}</div>
        <div className="b2-searches">
          <form className="search-bar" onSubmit={(event) => { event.preventDefault(); setQ(texto.trim()); setPage(0); }}>
            <label htmlFor="b2-buscar">Buscar por nombre, modelo, SKU o código de barras</label>
            <div className="search-controls"><input id="b2-buscar" value={texto} maxLength={180}
              onChange={(event) => setTexto(event.target.value)} /><button type="submit">Buscar</button></div>
          </form>
          <form className="search-bar" onSubmit={(event) => {
            event.preventDefault();
            if (codigo.trim() === lectura) void scan.refetch();
            else setLectura(codigo.trim());
          }}>
            <label htmlFor="b2-escanear">QR, SKU o código de barras</label>
            <div className="search-controls"><input id="b2-escanear" type={codigo.startsWith("DT-INV|") ? "password" : "text"} autoComplete="off" required value={codigo} maxLength={640}
              onChange={(event) => setCodigo(event.target.value)} /><button type="submit" disabled={!codigo.trim()}>Escanear / Validar QR</button></div>
          </form>
        </div>
        {lectura && scan.isFetching && <p role="status">Validando código…</p>}
        {lectura && scan.isError && <p role="alert" className="form-error">{mensajeInventario(scan.error, "No se pudo validar el código.")}</p>}
        {lectura && scan.data && <section className="b2-ficha" aria-label="Ficha escaneada">
          <h3>{scan.data.nombre} · {scan.data.sku}</h3>
          <p>{scan.data.tipoItem} · {scan.data.sucursalNombre}</p>
          {scan.data.descripcion && <p>{scan.data.descripcion}</p>}
          <p>{[scan.data.marcaDispositivo, scan.data.modeloCompatible, scan.data.calidadRepuesto, scan.data.ubicacionGaveta,
            scan.data.categoriaComercial, scan.data.marca, scan.data.modelo, scan.data.color, preciosEtiqueta(scan.data)].filter(Boolean).join(" · ")}</p>
          <StockComercial item={scan.data} /><p>En cuarentena: {scan.data.stockCuarentena}</p>
          {botones(scan.data)}
        </section>}
        {listado.isPending && <p role="status">Cargando inventario…</p>}
        {listado.isError && <p role="alert" className="form-error">{mensajeInventario(listado.error, "No se pudo consultar el catálogo.")}</p>}
        {listado.data?.items.length === 0 && <div className="empty-state">
          <p>No hay ítems con los filtros seleccionados.</p>
          {esAdministrador && <button type="button" onClick={() => {
            setTipoAlta(filtro === "REPUESTO" ? "REPUESTO" : "PRODUCTO");
            setAlta(null);
            setVista("ingreso");
          }}>+ Alta de producto o repuesto</button>}
        </div>}
        {listado.data && <div className="table-scroll"><table className="data-table">
          <thead><tr><th>Foto</th><th>Ítem</th><th>Tipo</th><th>Detalle</th><th>Stock disponible</th><th>Stock en cuarentena</th><th>Acciones</th></tr></thead>
          <tbody>{listado.data.items.map((item) => <tr key={item.itemId}>
            <td>{item.tipoItem === "PRODUCTO" && <FotoProducto item={item} esAdministrador={esAdministrador}
              onUpdated={() => void listado.refetch()} />}</td>
            <td><strong>{item.nombre}</strong><small>{publicText(item.sku)}</small></td><td><span className="status-pill">{item.tipoItem}</span></td>
            <td>{(item.tipoItem === "REPUESTO" ? [item.modeloCompatible, item.ubicacionGaveta] :
              [item.categoriaComercial, item.marca && `Marca: ${item.marca}`,
                item.modelo && `Modelo: ${item.modelo}`, item.color && `Color: ${item.color}`, preciosEtiqueta(item)]).filter(Boolean).join(" · ") || "—"}</td>
            <td><StockComercial item={item} /></td><td><span className={item.stockCuarentena > 0 ? "b2-cuarentena" : undefined}>{item.stockCuarentena}</span></td>
            <td>{!discontinued && botones(item)}
              {esAdministrador && <button type="button" className="button-secondary compact"
                onClick={() => { change.reset(); setTarget(item); }}>{discontinued ? "Reactivar" : "Dar de baja / Discontinuar"}</button>}
            </td>
          </tr>)}</tbody>
        </table></div>}
        {listado.data && <Paginador page={page} total={listado.data.total} onPage={setPage} />}
      </section>
    </>}
    {vista === "historial" && <section className="data-panel">
      <h2>Historial de movimientos de cuarentena</h2>
      {historial.isPending && <p role="status">Cargando movimientos…</p>}
      {historial.isError && <p role="alert" className="form-error">{mensajeInventario(historial.error, "No se pudo consultar el historial.")}</p>}
      {historial.data?.items.length === 0 && <p>No hay movimientos de cuarentena en este depósito o sucursal.</p>}
      {!!historial.data?.items.length && <div className="table-scroll"><table className="data-table">
        <thead><tr><th>Fecha</th><th>Ítem</th><th>Movimiento</th><th>Cantidad</th><th>Motivo</th><th>Referencia</th></tr></thead>
        <tbody>{historial.data.items.map((item) => <tr key={item.id}>
          <td>{new Date(item.creadoEn).toLocaleString("es-AR")}</td><td>{publicText(item.sku)}</td>
          <td>{movimientoNombre[item.tipoMovimiento] ?? item.tipoMovimiento}</td><td>{item.cantidad}</td>
          <td>{item.motivo}</td><td>{publicText(item.referenciaExterna || "—")}</td>
        </tr>)}</tbody>
      </table></div>}
      {historial.data && <Paginador page={historyPage} total={historial.data.total} onPage={setHistoryPage} />}
    </section>}
    {etiqueta && <EtiquetaQrPrintModal itemId={etiqueta.itemId} scope={etiqueta.scope} onClose={() => setEtiqueta(null)} />}
    {movimiento && <MovimientoDialog item={movimiento.item} accion={movimiento.accion} scope={scope} depositos={depositos}
      onClose={() => setMovimiento(null)} onSaved={(message) => { setMovimiento(null); setNotice(message); actualizar(); }} />}
    {transferencia && depositoTransferencia && <TransferenciaDialog item={transferencia}
      scope={{ sucursalId, depositoId: depositoTransferencia }} onClose={() => setTransferencia(null)}
      onSaved={() => { setTransferencia(null); setNotice("Transferencia interna registrada."); actualizar(); }} />}
  </div>;
}
