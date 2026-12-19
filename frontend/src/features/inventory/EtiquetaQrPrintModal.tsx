import { publicText } from "../../lib/publicText";
import { useRef, useState } from "react";
import { useBranding } from "../branding/Branding";
import "./etiquetaQr.css";
import estilos from "./etiquetaQr.css?raw";
import { useQuery } from "@tanstack/react-query";
import { InventarioDialog } from "./InventarioDialog";
import { mensajeInventario } from "./IngresoInventario";
import { obtenerEtiquetaQr, type Etiqueta, type FormatoEtiqueta, type Sucursal } from "./inventarioB2Api";

const MAX_COPIAS = 220;

const formatoPrecio = new Intl.NumberFormat("es-AR", { minimumFractionDigits: 2, maximumFractionDigits: 2 });

export function preciosEtiqueta(item: Pick<Etiqueta, "precioVentaArs" | "precioVentaUsd">) {
  return ([[ "ARS", item.precioVentaArs ], [ "USD", item.precioVentaUsd ]] as const)
    .flatMap(([moneda, precio]) => precio == null ? [] : [`${moneda} ${formatoPrecio.format(precio)}`]).join(" · ");
}

function Label({ etiqueta, marca }: { etiqueta: Etiqueta; marca: string }) {
  const detalle = etiqueta.tipoItem === "REPUESTO" ? etiqueta.ubicacionGaveta : preciosEtiqueta(etiqueta);
  return <article className="b2-etiqueta">
    <img src={`data:image/png;base64,${etiqueta.qrImageBase64}`} alt={`QR de ${publicText(etiqueta.sku)}`} />
    <div><small className="b2-marca-etiqueta">{marca}</small><strong>{publicText(etiqueta.sku)}</strong><span>{etiqueta.nombre}</span>
      <small>{etiqueta.sucursalNombre}{detalle ? ` · ${detalle}` : ""}</small>
    </div>
  </article>;
}

function Hojas({ etiqueta, formato, copias, marca }: {
  etiqueta: Etiqueta; formato: FormatoEtiqueta; copias: number; marca: string;
}) {
  const porHoja = formato.columnas * formato.filas;
  return <>{Array.from({ length: Math.ceil(copias / porHoja) }, (_, hoja) =>
    <div key={hoja} className={`b2-hoja ${formato.formato === "A4" ? "b2-hoja-a4" : "b2-hoja-termica"}`}>
      {Array.from({ length: Math.min(porHoja, copias - hoja * porHoja) }, (_, copia) =>
        <Label key={copia} etiqueta={etiqueta} marca={marca} />)}
    </div>)}</>;
}

export function EtiquetaQrPrintModal({ itemId, scope, onClose }: {
  itemId: string; scope: Sucursal; onClose(): void;
}) {
  const { branding } = useBranding();
  const preview = useRef<HTMLDivElement>(null);
  const frame = useRef<HTMLIFrameElement>(null);
  const [preparando, setPreparando] = useState(false);
  const [formato, setFormato] = useState<FormatoEtiqueta["formato"]>("TERMICA_50X25");
  const [cantidad, setCantidad] = useState("1");
  const [printError, setPrintError] = useState("");
  const query = useQuery({
    queryKey: ["inventario-b2-etiqueta", scope, itemId],
    queryFn: () => obtenerEtiquetaQr(itemId, scope),
    retry: false
  });
  const etiqueta = query.data;
  const seleccion = etiqueta?.formatosImpresion.find((item) => item.formato === formato);
  const copias = Number(cantidad);
  const cantidadValida = Number.isInteger(copias) && copias >= 1 && copias <= MAX_COPIAS;

  async function imprimir() {
    if (!seleccion || !preview.current || !frame.current?.contentDocument) return;
    setPrintError("");
    setPreparando(true);
    const printDoc = frame.current.contentDocument;
    const printWindow = frame.current.contentWindow;
    try {
      const style = printDoc.createElement("style");
      style.textContent = `${estilos}
        @page { size: ${formato === "A4" ? "A4" : "50mm 25mm"}; margin: ${seleccion.margenMm}mm; }
        body { margin: 0; color: #111; background: white; font-family: Arial, sans-serif; }
        .b2-hoja { break-inside: avoid; }
        .b2-hoja:not(:last-child) { break-after: page; }`;
      printDoc.head.replaceChildren(style);
      printDoc.body.replaceChildren(...Array.from(preview.current.children, hoja => printDoc.importNode(hoja, true)));
      await Promise.all(Array.from(printDoc.images, image => image.decode?.()));
      printWindow?.print();
    } catch {
      setPrintError("No se pudo preparar la imagen QR para imprimir.");
    } finally {
      setPreparando(false);
    }
  }

  return <InventarioDialog title="Imprimir etiqueta QR" onClose={onClose}>
    <iframe ref={frame} title="Documento de etiquetas QR" className="b2-print-frame" aria-hidden="true" tabIndex={-1} />
    {query.isPending && <p role="status">Cargando etiqueta…</p>}
    {query.isError && <p role="alert" className="form-error">{mensajeInventario(query.error, "No se pudo cargar la etiqueta.")}</p>}
    {etiqueta && <>
      <div className="form-grid">
        <label>Formato de etiqueta<select value={formato} onChange={(event) => setFormato(event.target.value as FormatoEtiqueta["formato"])}>
          <option value="TERMICA_50X25">Rollo térmico (50 × 25 mm)</option><option value="A4">Plancha A4</option>
        </select></label>
        <label>Cantidad de etiquetas<input type="number" min={1} max={MAX_COPIAS} value={cantidad}
          onChange={(event) => setCantidad(event.target.value)} /></label>
      </div>
      {seleccion && cantidadValida && <>
        <p>{formato === "A4" ? `Plancha A4 · ${seleccion.columnas} columnas · ${seleccion.filas} filas por hoja` : "Etiqueta térmica · 50 × 25 mm"}</p>
        <div ref={preview} className="b2-etiqueta-preview" aria-label="Vista previa de etiquetas">
          <Hojas etiqueta={etiqueta} formato={seleccion} copias={copias} marca={branding.commercialName} />
        </div>
      </>}
      {!cantidadValida && <p className="form-error">Ingresá entre 1 y {MAX_COPIAS} copias enteras.</p>}
      {printError && <p role="alert" className="form-error">{printError}</p>}
      <div className="b2-actions"><button type="button" className="b2-print-button" disabled={!seleccion || !cantidadValida || preparando}
        onClick={() => void imprimir()}>Imprimir</button></div>
    </>}
  </InventarioDialog>;
}
