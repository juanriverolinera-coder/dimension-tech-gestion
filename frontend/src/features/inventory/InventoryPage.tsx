import { publicText } from "../../lib/publicText";
import { QuickStock } from "../QuickAdd";
import { useState } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError } from "../../api/client";
import { InventarioB2Panel } from "./InventarioB2Panel";
import { adjustStock, getStock, inventoryBranches, inventoryCatalog, inventoryWarehouses, inventoryLocations, createInventoryLocation, resolveInventoryLocationQr, listQuarantine, writeOffQuarantine, ordersForInventory, releaseReservation, reservationsForOrder, supplierReceiptOrigins, quarantineSupplierStock, linkWorkshopQuarantineToSupplierReceipt } from "./inventoryApi";
import { listInterventions } from "../workshop/workshopApi";
import { labelPaperOptions, printLocationLabel, type LabelPaper } from "./printLocationLabel";

export function InventoryPage({ permissions, isAdministrator = false, initialBranchId = "", sessionBranchId, onBack }: { permissions: string[]; isAdministrator?: boolean; initialBranchId?: string; sessionBranchId?: string | null; onBack(): void }) {
  const client = useQueryClient();
  const branches = useQuery({ queryKey: ["inventory-branches"], queryFn: inventoryBranches });
  const [branchId, setBranchId] = useState(initialBranchId);
  const activeBranch = branches.data?.find(branch => branch.id === branchId)?.id
    ?? branches.data?.find(branch => branch.id === sessionBranchId)?.id
    ?? branches.data?.find(branch => branch.code.trim().toUpperCase() === "CASEROS")?.id
    ?? branches.data?.[0]?.id ?? "";
  const warehouses = useQuery({ queryKey: ["inventory-warehouses", activeBranch],
    queryFn: () => inventoryWarehouses(activeBranch), enabled: Boolean(activeBranch), retry: false });
  const depositos = warehouses.data ?? [];
  const catalog = useQuery({ queryKey: ["inventory-catalog", activeBranch], queryFn: () => inventoryCatalog(activeBranch), enabled: Boolean(activeBranch) });
  const [productId, setProductId] = useState("");
  const [warehouseId, setWarehouseId] = useState("");
  const [orderId, setOrderId] = useState("");
  const [showAdjustment, setShowAdjustment] = useState(false);
  const [quantity, setQuantity] = useState("1");
  const [reason, setReason] = useState("");
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  const [quarantineWriteOffReason, setQuarantineWriteOffReason] = useState("");
  const [supplierReceiptDetailId, setSupplierReceiptDetailId] = useState("");
  const [supplierQuarantineQuantity, setSupplierQuarantineQuantity] = useState("1");
  const [supplierQuarantineReason, setSupplierQuarantineReason] = useState("");
  const [workshopLinkReceiptById, setWorkshopLinkReceiptById] = useState<Record<string, string>>({});
  const [workshopLinkReasonById, setWorkshopLinkReasonById] = useState<Record<string, string>>({});
  const [releaseReasonByReservation, setReleaseReasonByReservation] = useState<Record<string, string>>({});
  const [locationCode, setLocationCode] = useState("");
  const [locationName, setLocationName] = useState("");
  const [qrPayload, setQrPayload] = useState("");
  const [qrLookupPayload, setQrLookupPayload] = useState("");
  const [labelPaper, setLabelPaper] = useState<LabelPaper>("LABEL_70_40");
  const [labelCopies, setLabelCopies] = useState(1);
  const orders = useQuery({ queryKey: ["inventory-orders", activeBranch], queryFn: () => ordersForInventory(activeBranch), enabled: Boolean(activeBranch) && permissions.includes("ordenes.ver") });
  const interventions = useQuery({ queryKey: ["inventory-order-interventions", orderId], queryFn: () => listInterventions(orderId), enabled: Boolean(orderId) && permissions.includes("intervenciones.ver") });
  const reservations = useQuery({ queryKey: ["inventory-reservations", orderId], queryFn: () => reservationsForOrder(orderId), enabled: Boolean(orderId) && permissions.includes("inventario.ver") });
  const activeProduct = productId ? (catalog.data?.products.some(p => p.id === productId) ? productId : "") : catalog.data?.products[0]?.id || "";
  const activeWarehouse = warehouseId || depositos.find(w => w.type.toUpperCase() === "PRINCIPAL")?.id || depositos[0]?.id || "";
  const stock = useQuery({ queryKey: ["stock", activeProduct, activeWarehouse], queryFn: () => getStock(activeProduct, activeWarehouse), enabled: Boolean(activeProduct) && Boolean(activeWarehouse) });
  const quarantine = useQuery({ queryKey: ["inventory-quarantine", activeBranch], queryFn: () => listQuarantine(activeBranch), enabled: Boolean(activeBranch) && permissions.includes("inventario.ver") });
  const locations = useQuery({ queryKey: ["inventory-locations", activeBranch], queryFn: () => inventoryLocations(activeBranch), enabled: Boolean(activeBranch) && permissions.includes("inventario.ver") });
  const qrLookup = useQuery({ queryKey: ["inventory-location-qr", qrLookupPayload], queryFn: () => resolveInventoryLocationQr(qrLookupPayload), enabled: Boolean(qrLookupPayload), retry: false });
  const supplierOrigins = useQuery({ queryKey: ["inventory-supplier-receipt-origins", activeBranch], queryFn: () => supplierReceiptOrigins(activeBranch), enabled: Boolean(activeBranch) && permissions.includes("*") });
  const selectedSupplierOrigin = supplierOrigins.data?.find((item) => item.receiptDetailId === supplierReceiptDetailId);
  const product = catalog.data?.products.find((p) => p.id === activeProduct);
  const warehouse = depositos.find((w) => w.id === activeWarehouse);

  async function run(action: () => Promise<unknown>, success: string) {
    setError(""); setMessage("");
    try { await action(); setMessage(success); await client.invalidateQueries({ queryKey: ["stock", activeProduct, activeWarehouse] }); await client.invalidateQueries({ queryKey: ["inventario-b2"] }); await client.invalidateQueries({ queryKey: ["inventory-reservations", orderId] }); await client.invalidateQueries({ queryKey: ["inventory-locations", activeBranch] }); }
    catch (e) { setError(e instanceof ApiError ? e.message : "No se pudo completar la operación."); }
  }

  return <section className="workspace-page">
    <div className="workspace-heading"><div><p className="eyebrow">OPERACIÓN · EXISTENCIAS</p><h1>Inventario</h1><p className="muted">Consulta de stock, ajustes auditados y reservas vinculadas a órdenes.</p></div><button className="button-secondary" onClick={onBack}>Volver al resumen</button></div>
    {branches.isPending && <p className="empty-state">Cargando sucursales autorizadas…</p>}
    {branches.isError && <p className="form-error">No se pudieron consultar las sucursales de inventario.</p>}
    {branches.data && <div className="data-panel"><div className="form-grid">
      <div><label htmlFor="inventory-branch">Sucursal</label><select id="inventory-branch" value={activeBranch} onChange={(e) => { setBranchId(e.target.value); setProductId(""); setWarehouseId(""); setOrderId(""); }}><option value="">Seleccionar</option>{branches.data.map((b) => <option key={b.id} value={b.id}>{b.name} · {publicText(b.code)}</option>)}</select></div>
    </div></div>}
    {activeBranch && warehouses.isPending && <p role="status">Cargando depósitos de la sucursal…</p>}
    {activeBranch && permissions.includes("inventario.ver") && <InventarioB2Panel key={activeBranch}
      sucursalId={activeBranch} depositos={depositos} esAdministrador={isAdministrator}
      puedeAjustar={permissions.includes("inventario.ajustar")} />}
    {activeBranch && warehouses.isError && <div role="alert" className="form-error">
      <p>{warehouses.error instanceof ApiError ? warehouses.error.message : "No se pudieron cargar los depósitos."}</p>
      <button type="button" className="button-secondary" onClick={() => void warehouses.refetch()}>Reintentar depósitos</button>
    </div>}
    {activeBranch && permissions.includes("inventario.ver") && <button type="button" className="button-secondary"
      aria-expanded={showAdjustment} aria-controls="inventory-adjustments"
      onClick={() => setShowAdjustment(open => !open)}>{permissions.includes("inventario.ajustar") ? "Registrar entrada o salida" : "Consultar existencias por depósito"}</button>}
    <section id="inventory-adjustments" aria-label="Ajustes de stock" hidden={!showAdjustment}>
    {branches.data && <div className="data-panel"><div className="form-grid">
      <div><label htmlFor="inventory-product">Producto / repuesto</label><select id="inventory-product" value={activeProduct} onChange={(e) => setProductId(e.target.value)}>{catalog.data?.products.map((p) => <option key={p.id} value={p.id}>{publicText(p.sku)} · {p.name}</option>)}</select><QuickStock branch={activeBranch} select={setProductId} /></div>
      {depositos.length === 1 ? <p>Depósito: <strong>{depositos[0].name}</strong></p> : <div><label htmlFor="inventory-warehouse">Depósito</label><select id="inventory-warehouse" value={activeWarehouse} onChange={(e) => setWarehouseId(e.target.value)}>{depositos.map((w) => <option key={w.id} value={w.id}>{w.name} · {publicText(w.code)}</option>)}</select></div>}
    </div></div>}

    {catalog.data && <div className="data-panel"><div className="data-panel-heading"><strong>{product?.name ?? "Producto"} · {warehouse?.name ?? "Depósito"}</strong><span>Stock mínimo: {product?.minimumStock ?? "—"}</span></div>
      <div className="operation-row">
        {permissions.includes("inventario.ajustar") && <form className="customer-form" onSubmit={(e) => { e.preventDefault(); void run(() => adjustStock(activeProduct, activeWarehouse, Number(quantity), "entrada", reason), "Ajuste de entrada registrado."); }}>
          <strong>Ajuste de entrada</strong><div className="form-grid"><div><label htmlFor="inventory-in-qty">Cantidad</label><input id="inventory-in-qty" type="number" min="0.0001" step="0.0001" value={quantity} onChange={(e) => setQuantity(e.target.value)}/></div><div><label htmlFor="inventory-in-reason">Motivo obligatorio</label><input id="inventory-in-reason" value={reason} onChange={(e) => setReason(e.target.value)}/></div></div><button disabled={!activeProduct || !activeWarehouse || Number(quantity) <= 0 || !reason.trim()}>Registrar entrada</button>
        </form>}
        {permissions.includes("inventario.ajustar") && <form className="customer-form" onSubmit={(e) => { e.preventDefault(); void run(() => adjustStock(activeProduct, activeWarehouse, Number(quantity), "salida", reason), "Ajuste de salida registrado."); }}>
          <strong>Ajuste de salida</strong><p className="muted">El servidor verifica existencia, reservas y motivo antes de confirmar.</p><button disabled={!activeProduct || !activeWarehouse || Number(quantity) <= 0 || !reason.trim()}>Registrar salida</button>
        </form>}
      </div>
    </div>}
    </section>
    <details className="customer-create">
      <summary>Reservas, ubicaciones y operaciones de proveedor</summary>
    {stock.isPending && <p className="empty-state">Consultando existencias…</p>}
    {stock.isError && <p className="form-error">{stock.error instanceof ApiError ? stock.error.message : "No se pudo consultar el stock."}</p>}
    {stock.data && <div className="stock-grid">
      <div className="stock-card"><small>Existencia física</small><strong>{stock.data.physical} {product?.unit}</strong></div>
      <div className="stock-card"><small>Reservado</small><strong>{stock.data.reserved} {product?.unit}</strong></div>
      <div className="stock-card"><small>Bloqueado</small><strong>{stock.data.blocked} {product?.unit}</strong></div>
      <div className="stock-card"><small>Disponible</small><strong>{stock.data.available} {product?.unit}</strong></div>
    </div>}
    {permissions.includes("inventario.ver") && <div className="data-panel">
      <div className="data-panel-heading"><strong>Compartimientos internos y QR</strong><span>{locations.data?.length ?? "—"} ubicaciones</span></div>
      <p className="muted">Cada compartimiento contiene un único SKU. El depósito es único por sucursal; almacenamiento y cuarentena son zonas internas. Las unidades en cuarentena permanecen bloqueadas y no se pueden reservar.</p>
      <div className="form-grid">
        <div><label htmlFor="inventory-label-paper">Formato de impresión</label><select id="inventory-label-paper" value={labelPaper} onChange={(e) => setLabelPaper(e.target.value as LabelPaper)}>{labelPaperOptions.map((option) => <option key={option.value} value={option.value}>{option.label}</option>)}</select></div>
        <div><label htmlFor="inventory-label-copies">Cantidad de etiquetas</label><input id="inventory-label-copies" type="number" min={1} max={50} value={labelCopies} onChange={(e) => setLabelCopies(Number(e.target.value))} /></div>
      </div>
      <p className="field-hint">Elegí el formato y luego imprimí desde cada ubicación. Windows permite seleccionar impresora, bandeja, escala y papel. El identificador se imprime como texto legible; el QR gráfico todavía no está incorporado.</p>
      {locations.isPending && <p className="empty-state">Consultando ubicaciones…</p>}
      {locations.isError && <p className="form-error">No se pudieron consultar los compartimientos de esta sucursal.</p>}
      {locations.data?.map((item) => <article className="operation-row" key={item.id}>
        <div>
          <strong>{item.locationCode} · {item.locationName}</strong>
          <p className="muted">{publicText(item.sku)} · {item.productName} · {item.zone === "CUARENTENA" ? "Cuarentena" : "Almacenamiento"} · {item.state}</p>
          <p className="muted">Físico: {item.physical} · Reservado: {item.reserved} · Bloqueado: {item.blocked} · Disponible: {item.available}</p>

          <button type="button" className="button-secondary" onClick={() => {
            void navigator.clipboard?.writeText(item.qrPayload);
            setMessage("Identificador QR copiado. Un lector QR tipo teclado puede ingresarlo en la consulta.");
            setError("");
          }}>Copiar identificador QR</button>
          <button type="button" className="button-secondary" onClick={() => {
            if (!printLocationLabel(item, { paper: labelPaper, copies: labelCopies })) {
              setError("El navegador bloqueó la ventana de impresión. Permití las ventanas emergentes para este sitio.");
            }
          }}>Imprimir etiqueta</button>
        </div>
      </article>)}
      <form className="customer-form" onSubmit={(e) => {
        e.preventDefault();
        setQrLookupPayload(qrPayload.trim());
      }}>
        <strong>Consultar una ubicación por QR</strong>
        <p className="muted">Escaneá el QR con un lector que escriba el contenido como teclado y confirmá la consulta.</p>
        <div className="form-grid">
          <div className="form-span"><label htmlFor="inventory-location-qr">Contenido del QR</label>
            <input id="inventory-location-qr" type="password" autoComplete="off" value={qrPayload} onChange={(e) => setQrPayload(e.target.value)} placeholder="Escaneá la etiqueta"/>
          </div>
        </div>
        <button type="submit" disabled={!qrPayload.trim()}>Consultar ubicación</button>
      </form>
      {qrLookup.isError && <p className="form-error">El QR no corresponde a una ubicación activa o no tenés permiso para verla.</p>}
      {qrLookup.data && qrLookupPayload && <div className="operation-row">
        <strong>{qrLookup.data.locationCode} · {qrLookup.data.locationName}</strong>
        <p className="muted">{qrLookup.data.sku} · {qrLookup.data.productName} · {qrLookup.data.zone}</p>
        <p className="muted">Físico: {qrLookup.data.physical} · Reservado: {qrLookup.data.reserved} · Bloqueado: {qrLookup.data.blocked} · Disponible: {qrLookup.data.available}</p>
      </div>}
      {permissions.includes("inventario.ajustar") && <form className="customer-form" onSubmit={(e) => {
        e.preventDefault();
        void run(async () => {
          await createInventoryLocation(activeWarehouse, activeProduct, locationCode.trim(), locationName.trim());
          setLocationCode(""); setLocationName("");
          await client.invalidateQueries({ queryKey: ["inventory-locations", activeBranch] });
        }, "Compartimiento de almacenamiento creado y asociado al SKU seleccionado.");
      }}>
        <strong>Crear compartimiento de almacenamiento</strong>
        <p className="muted">Se crea dentro del depósito único de la sucursal y queda asociado exclusivamente al producto seleccionado. La ubicación de cuarentena se genera automáticamente cuando una unidad pasa a esa zona.</p>
        <div className="form-grid">
          <div><label htmlFor="inventory-location-code">Código del compartimiento</label>
            <input id="inventory-location-code" value={locationCode} onChange={(e) => setLocationCode(e.target.value)} placeholder="A-01-01"/>
          </div>
          <div><label htmlFor="inventory-location-name">Nombre / referencia</label>
            <input id="inventory-location-name" value={locationName} onChange={(e) => setLocationName(e.target.value)} placeholder="Estante A · Nivel 1"/>
          </div>
        </div>
        <button type="submit" disabled={!activeProduct || !activeWarehouse || !locationCode.trim() || !locationName.trim()}>Crear compartimiento</button>
      </form>}
    </div>}
    {permissions.includes("*") && <div className="data-panel">
      <div className="data-panel-heading"><strong>Enviar stock aceptado a cuarentena de proveedor</strong><span>{supplierOrigins.data?.length ?? "—"} orígenes disponibles</span></div>
      <p className="muted">Para productos que fueron aceptados al recibirlos y después presentaron una falla. Seleccioná el renglón de compra que corresponde al producto y confirmá el depósito físico de origen. El servidor valida la recepción, la sucursal y el stock disponible.</p>
      {supplierOrigins.isError && <p className="form-error">No se pudieron consultar los orígenes de compra.</p>}
      {supplierOrigins.data?.length === 0 && <p className="empty-state">No hay renglones aceptados con cantidades todavía disponibles para una devolución.</p>}
      <div className="form-grid">
        <div><label htmlFor="supplier-quarantine-origin">Origen de compra aceptado</label>
          <select id="supplier-quarantine-origin" value={supplierReceiptDetailId} onChange={(e) => setSupplierReceiptDetailId(e.target.value)}>
            <option value="">Seleccionar recepción / producto</option>
            {supplierOrigins.data?.map((item) => <option key={item.receiptDetailId} value={item.receiptDetailId}>{item.receiptNumber} · {publicText(item.sku)} · {item.productName} · disponible para devolución: {item.remainingQuantity}</option>)}
          </select>
        </div>
        <div><label htmlFor="supplier-quarantine-warehouse">Depósito físico de origen</label>
          <select id="supplier-quarantine-warehouse" value={activeWarehouse} onChange={(e) => setWarehouseId(e.target.value)}>
            <option value="">Seleccionar depósito</option>
            {depositos.map((w) => <option key={w.id} value={w.id}>{w.name} · {publicText(w.code)}</option>)}
          </select>
        </div>
        <div><label htmlFor="supplier-quarantine-quantity">Cantidad</label>
          <input id="supplier-quarantine-quantity" type="number" min="0.0001" step="0.0001" value={supplierQuarantineQuantity} onChange={(e) => setSupplierQuarantineQuantity(e.target.value)}/>
        </div>
        <div><label htmlFor="supplier-quarantine-reason">Falla / motivo detectado</label>
          <input id="supplier-quarantine-reason" value={supplierQuarantineReason} onChange={(e) => setSupplierQuarantineReason(e.target.value)} placeholder="Ej.: dejó de funcionar durante el uso"/>
        </div>
      </div>
      <button type="button" disabled={!selectedSupplierOrigin || !activeWarehouse || !supplierQuarantineReason.trim()
        || !Number.isFinite(Number(supplierQuarantineQuantity)) || Number(supplierQuarantineQuantity) <= 0
        || Number(supplierQuarantineQuantity) > (selectedSupplierOrigin?.remainingQuantity ?? 0)}
        onClick={() => void run(async () => {
          await quarantineSupplierStock(selectedSupplierOrigin!.productId, activeWarehouse,
            selectedSupplierOrigin!.receiptDetailId, Number(supplierQuarantineQuantity), supplierQuarantineReason.trim());
          setSupplierQuarantineReason("");
          setSupplierQuarantineQuantity("1");
          await client.invalidateQueries({ queryKey: ["inventory-quarantine", activeBranch] });
          await client.invalidateQueries({ queryKey: ["inventory-supplier-receipt-origins", activeBranch] });
          await client.invalidateQueries({ queryKey: ["stock"] });
        }, "Unidad trasladada a la zona de cuarentena dentro del mismo depósito; el stock físico total se conserva y queda bloqueado.")}>Enviar a cuarentena</button>
    </div>}
    {permissions.includes("inventario.ver") && <div className="data-panel">
      <div className="data-panel-heading"><strong>Productos en cuarentena</strong><span>{quarantine.data?.length ?? "—"} pendientes</span></div>
      {quarantine.isPending && <p className="empty-state">Consultando productos en cuarentena…</p>}
      {quarantine.isError && <p className="form-error">No se pudo consultar la cuarentena de esta sucursal.</p>}
      {quarantine.data?.length === 0 && <p className="empty-state">No hay productos en cuarentena.</p>}
      {quarantine.data?.map((item) => <div className="operation-row" key={item.id}>
        <div><strong>{publicText(item.sku)} · {item.productName}</strong>
          <p className="muted">Cantidad: {item.quantity} · Estado: {item.state}</p>
          <p className="muted">Motivo: {item.reason}</p>
          <p className="muted">Recibido: {new Date(item.createdAt).toLocaleString("es-AR")}</p>
          {item.evaluationNotes && <p className="muted">Nota histórica: {item.evaluationNotes}</p>}
          {permissions.includes("*") ? <>
            <p className="form-error">
              {item.returnType === "proveedor"
                ? "Unidad defectuosa de proveedor: queda bloqueada y solo puede darse de baja o despacharse mediante la devolución al proveedor."
                : item.returnType === "taller"
                  ? "Unidad defectuosa detectada durante una reparación: permanece bloqueada. Administración puede vincularla con la recepción de proveedor correspondiente o autorizar su baja definitiva."
                  : "Unidad devuelta en condición no apta: queda bloqueada y no vuelve al stock utilizable."}
            </p>
            {item.returnType === "taller" && <div className="form-grid">
              <div className="form-span"><label htmlFor={`workshop-link-receipt-${item.id}`}>Recepción de proveedor de origen</label>
                <select id={`workshop-link-receipt-${item.id}`} value={workshopLinkReceiptById[item.id] ?? ""}
                  onChange={(e) => setWorkshopLinkReceiptById((v) => ({ ...v, [item.id]: e.target.value }))}>
                  <option value="">Seleccionar recepción del mismo producto</option>
                  {supplierOrigins.data?.filter((origin) => origin.productId === item.productId && origin.remainingQuantity >= item.quantity)
                    .map((origin) => <option key={origin.receiptDetailId} value={origin.receiptDetailId}>
                      {origin.receiptNumber} · {publicText(origin.sku)} · saldo reclamable: {origin.remainingQuantity}
                    </option>)}
                </select>
              </div>
              <div className="form-span"><label htmlFor={`workshop-link-reason-${item.id}`}>Confirmación de procedencia</label>
                <input id={`workshop-link-reason-${item.id}`} value={workshopLinkReasonById[item.id] ?? ""}
                  onChange={(e) => setWorkshopLinkReasonById((v) => ({ ...v, [item.id]: e.target.value }))}
                  placeholder="Confirmo que esta unidad corresponde a la recepción seleccionada"/>
              </div>
              <div className="form-span"><button type="button" className="button-secondary"
                disabled={!workshopLinkReceiptById[item.id] || !(workshopLinkReasonById[item.id] ?? "").trim()}
                onClick={() => void run(async () => {
                  await linkWorkshopQuarantineToSupplierReceipt(item.id, workshopLinkReceiptById[item.id], workshopLinkReasonById[item.id].trim());
                  setWorkshopLinkReceiptById((v) => ({ ...v, [item.id]: "" }));
                  setWorkshopLinkReasonById((v) => ({ ...v, [item.id]: "" }));
                  await client.invalidateQueries({ queryKey: ["inventory-quarantine", activeBranch] });
                  await client.invalidateQueries({ queryKey: ["inventory-supplier-receipt-origins", activeBranch] });
                  await client.invalidateQueries({ queryKey: ["supplier-quarantine-candidates"] });
                }, "Unidad vinculada a la recepción. Ya puede continuar por el circuito de devolución al proveedor.")}>Vincular con recepción</button></div>
            </div>}
            <label htmlFor={`quarantine-writeoff-${item.id}`}>Motivo de baja definitiva</label>
            <input id={`quarantine-writeoff-${item.id}`} value={quarantineWriteOffReason} onChange={(e) => setQuarantineWriteOffReason(e.target.value)} placeholder="Ej.: unidad defectuosa sin posibilidad de recuperación"/>
            <button type="button" className="button-secondary" disabled={!quarantineWriteOffReason.trim()} onClick={() => void run(async () => {
              await writeOffQuarantine(item.id, quarantineWriteOffReason.trim());
              setQuarantineWriteOffReason("");
              await client.invalidateQueries({ queryKey: ["inventory-quarantine", activeBranch] });
              await client.invalidateQueries({ queryKey: ["stock"] });
            }, "Baja definitiva registrada y stock descontado.")}>Autorizar baja definitiva</button>
          </> : <p className="muted">La resolución de unidades en cuarentena está reservada a Administración.</p>}
        </div>
      </div>)}
      <p className="muted">Los productos defectuosos en cuarentena permanecen bloqueados y nunca se ofrecen para venta ni reservas. La baja o devolución al proveedor requiere autorización administrativa.</p>
    </div>}
    {permissions.includes("inventario.ver") && catalog.data && <div className="customer-create" style={{ marginTop: 16 }}>
      <strong>Consultar reservas de una orden</strong>
      <p className="muted">Las reservas se generan desde el requerimiento de repuestos de Recepción o Taller. Así queda registrada la necesidad, el faltante y su vínculo con la reparación. Desde Inventario solo se consulta o se libera administrativamente el saldo que nunca fue retirado.</p>
      {!permissions.includes("ordenes.ver") ? <p className="muted">Tu usuario no tiene permiso para consultar órdenes y sus reservas.</p> :
        <div className="form-grid"><div><label htmlFor="inventory-order">Orden de reparación</label><select id="inventory-order" value={orderId} onChange={(e) => setOrderId(e.target.value)}><option value="">Seleccionar orden</option>{orders.data?.map((o) => <option key={o.id} value={o.id}>{o.number} · {o.statusCode}</option>)}</select></div></div>}
    </div>}
    {orderId && reservations.data && <div className="data-panel"><div className="data-panel-heading"><strong>Repuestos asociados a intervenciones</strong><span>{reservations.data.length}</span></div>
      {reservations.data.length === 0 ? <p className="empty-state">Todavía no hay repuestos reservados para esta orden.</p> : reservations.data.map((item) => <div className="operation-row" key={item.id}><div><strong>{catalog.data?.products.find((p) => p.id === item.productId)?.name ?? "Repuesto fuera de catálogo"}</strong><p className="muted">Intervención: {interventions.data?.find((x) => x.id === item.interventionId)?.description ?? "Intervención no disponible"} · Estado: {item.state}</p><p className="muted">Reservado sin retirar: {item.remainingQuantity} · Retirado total: {item.withdrawnQuantity} · En custodia: {item.custodyPendingQuantity}</p><p className="muted">Consumido: {item.consumedQuantity} · Devuelto: {item.returnedQuantity} · Cuarentena: {item.quarantineQuantity} · Liberado: {item.releasedQuantity}</p>
        {item.state === "activa" && item.remainingQuantity > 0 && permissions.includes("inventario.liberar") && <div className="form-grid"><div><label htmlFor={`release-reservation-${item.id}`}>Motivo de liberación administrativa</label><input id={`release-reservation-${item.id}`} value={releaseReasonByReservation[item.id] ?? ""} onChange={(e) => setReleaseReasonByReservation((v) => ({ ...v, [item.id]: e.target.value }))} /></div><div><button type="button" className="button-secondary" disabled={!(releaseReasonByReservation[item.id] ?? "").trim()} onClick={() => void run(async () => { await releaseReservation(item.id, releaseReasonByReservation[item.id].trim()); setReleaseReasonByReservation((v) => ({ ...v, [item.id]: "" })); await client.invalidateQueries({ queryKey: ["inventory-reservations", orderId] }); await client.invalidateQueries({ queryKey: ["order-spare-parts", orderId] }); }, "Saldo nunca retirado liberado administrativamente.")}>Liberar saldo no retirado</button></div></div>}
      </div></div>)}
    </div>}

    {error && <p className="form-error" role="alert">{error}</p>}{message && <p className="success-note" role="status">{message}</p>}
    </details>
  </section>;
}
