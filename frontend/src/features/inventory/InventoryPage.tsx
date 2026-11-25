import { useState } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError } from "../../api/client";
import { adjustStock, getStock, inventoryBranches, inventoryCatalog, listQuarantine, evaluateQuarantine, releaseQuarantine, writeOffQuarantine, ordersForInventory, releaseReservation, reserveStock, reservationsForOrder, supplierReceiptOrigins, quarantineSupplierStock } from "./inventoryApi";
import { listInterventions } from "../workshop/workshopApi";

export function InventoryPage({ permissions, onBack }: { permissions: string[]; onBack(): void }) {
  const client = useQueryClient();
  const branches = useQuery({ queryKey: ["inventory-branches"], queryFn: inventoryBranches });
  const [branchId, setBranchId] = useState("");
  const activeBranch = branchId || branches.data?.[0]?.id || "";
  const catalog = useQuery({ queryKey: ["inventory-catalog", activeBranch], queryFn: () => inventoryCatalog(activeBranch), enabled: Boolean(activeBranch) });
  const [productId, setProductId] = useState("");
  const [warehouseId, setWarehouseId] = useState("");
  const [orderId, setOrderId] = useState("");
  const [interventionId, setInterventionId] = useState("");
  const [quantity, setQuantity] = useState("1");
  const [reason, setReason] = useState("");
  const [reservationId, setReservationId] = useState("");
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  const [quarantineDestinationId, setQuarantineDestinationId] = useState("");
  const [quarantineEvaluationNotes, setQuarantineEvaluationNotes] = useState("");
  const [quarantineReason, setQuarantineReason] = useState("");
  const [quarantineWriteOffReason, setQuarantineWriteOffReason] = useState("");
  const [supplierReceiptDetailId, setSupplierReceiptDetailId] = useState("");
  const [supplierQuarantineQuantity, setSupplierQuarantineQuantity] = useState("1");
  const [supplierQuarantineReason, setSupplierQuarantineReason] = useState("");
  const orders = useQuery({ queryKey: ["inventory-orders", activeBranch], queryFn: () => ordersForInventory(activeBranch), enabled: Boolean(activeBranch) && permissions.includes("ordenes.ver") });
  const interventions = useQuery({ queryKey: ["inventory-order-interventions", orderId], queryFn: () => listInterventions(orderId), enabled: Boolean(orderId) && permissions.includes("intervenciones.ver") });
  const reservations = useQuery({ queryKey: ["inventory-reservations", orderId], queryFn: () => reservationsForOrder(orderId), enabled: Boolean(orderId) && permissions.includes("inventario.ver") });
  const activeProduct = productId || catalog.data?.products[0]?.id || "";
  const activeWarehouse = warehouseId || catalog.data?.warehouses[0]?.id || "";
  const stock = useQuery({ queryKey: ["stock", activeProduct, activeWarehouse], queryFn: () => getStock(activeProduct, activeWarehouse), enabled: Boolean(activeProduct) && Boolean(activeWarehouse) });
  const quarantine = useQuery({ queryKey: ["inventory-quarantine", activeBranch], queryFn: () => listQuarantine(activeBranch), enabled: Boolean(activeBranch) && permissions.includes("inventario.ver") });
  const supplierOrigins = useQuery({ queryKey: ["inventory-supplier-receipt-origins", activeBranch], queryFn: () => supplierReceiptOrigins(activeBranch), enabled: Boolean(activeBranch) && permissions.includes("*") });
  const selectedSupplierOrigin = supplierOrigins.data?.find((item) => item.receiptDetailId === supplierReceiptDetailId);
  const product = catalog.data?.products.find((p) => p.id === activeProduct);
  const warehouse = catalog.data?.warehouses.find((w) => w.id === activeWarehouse);

  async function run(action: () => Promise<unknown>, success: string) {
    setError(""); setMessage("");
    try { await action(); setMessage(success); await client.invalidateQueries({ queryKey: ["stock", activeProduct, activeWarehouse] }); await client.invalidateQueries({ queryKey: ["inventory-reservations", orderId] }); }
    catch (e) { setError(e instanceof ApiError ? e.message : "No se pudo completar la operación."); }
  }

  return <section className="workspace-page">
    <div className="workspace-heading"><div><p className="eyebrow">OPERACIÓN · EXISTENCIAS</p><h1>Inventario</h1><p className="muted">Consulta de stock, ajustes auditados y reservas vinculadas a órdenes.</p></div><button className="button-secondary" onClick={onBack}>Volver al resumen</button></div>
    {branches.isPending && <p className="empty-state">Cargando sucursales autorizadas…</p>}
    {branches.isError && <p className="form-error">No se pudieron consultar las sucursales de inventario.</p>}
    {branches.data && <div className="data-panel"><div className="form-grid">
      <div><label htmlFor="inventory-branch">Sucursal</label><select id="inventory-branch" value={activeBranch} onChange={(e) => { setBranchId(e.target.value); setProductId(""); setWarehouseId(""); setOrderId(""); setInterventionId(""); }}><option value="">Seleccionar</option>{branches.data.map((b) => <option key={b.id} value={b.id}>{b.name} · {b.code}</option>)}</select></div>
      <div><label htmlFor="inventory-product">Producto / repuesto</label><select id="inventory-product" value={activeProduct} onChange={(e) => setProductId(e.target.value)}>{catalog.data?.products.map((p) => <option key={p.id} value={p.id}>{p.sku} · {p.name}</option>)}</select></div>
      <div><label htmlFor="inventory-warehouse">Depósito</label><select id="inventory-warehouse" value={activeWarehouse} onChange={(e) => setWarehouseId(e.target.value)}>{catalog.data?.warehouses.map((w) => <option key={w.id} value={w.id}>{w.name} · {w.code}</option>)}</select></div>
    </div></div>}
    {catalog.isError && <p className="form-error">No se pudo cargar el catálogo de productos y depósitos.</p>}
    {stock.isPending && <p className="empty-state">Consultando existencias…</p>}
    {stock.isError && <p className="form-error">{stock.error instanceof ApiError ? stock.error.message : "No se pudo consultar el stock."}</p>}
    {stock.data && <div className="stock-grid">
      <div className="stock-card"><small>Existencia física</small><strong>{stock.data.physical} {product?.unit}</strong></div>
      <div className="stock-card"><small>Reservado</small><strong>{stock.data.reserved} {product?.unit}</strong></div>
      <div className="stock-card"><small>Bloqueado</small><strong>{stock.data.blocked} {product?.unit}</strong></div>
      <div className="stock-card"><small>Disponible</small><strong>{stock.data.available} {product?.unit}</strong></div>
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
            {supplierOrigins.data?.map((item) => <option key={item.receiptDetailId} value={item.receiptDetailId}>{item.receiptNumber} · {item.supplierCode} · {item.sku} · {item.productName} · disponible para devolución: {item.remainingQuantity}</option>)}
          </select>
        </div>
        <div><label htmlFor="supplier-quarantine-warehouse">Depósito físico de origen</label>
          <select id="supplier-quarantine-warehouse" value={activeWarehouse} onChange={(e) => setWarehouseId(e.target.value)}>
            <option value="">Seleccionar depósito</option>
            {catalog.data?.warehouses.map((w) => <option key={w.id} value={w.id}>{w.name} · {w.code}</option>)}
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
        <div><strong>{item.sku} · {item.productName}</strong>
          <p className="muted">Cantidad: {item.quantity} · Estado: {item.state}</p>
          <p className="muted">Motivo: {item.reason}</p>
          <p className="muted">Recibido: {new Date(item.createdAt).toLocaleString("es-AR")}</p>
          {item.evaluationNotes && <p className="muted">Evaluación: {item.evaluationNotes}</p>}
          {permissions.includes("*") ? <>
          {item.returnType === "proveedor" ? <>
            <p className="form-error">Unidad defectuosa: permanece bloqueada y nunca vuelve al stock utilizable.</p>
            <label htmlFor={`quarantine-writeoff-${item.id}`}>Motivo de baja definitiva</label>
            <input id={`quarantine-writeoff-${item.id}`} value={quarantineWriteOffReason} onChange={(e) => setQuarantineWriteOffReason(e.target.value)} placeholder="Ej.: unidad defectuosa sin reparación posible"/>
            <button type="button" className="button-secondary" disabled={!quarantineWriteOffReason.trim()} onClick={() => void run(async () => {
              await writeOffQuarantine(item.id, quarantineWriteOffReason.trim());
              setQuarantineWriteOffReason("");
              await client.invalidateQueries({ queryKey: ["inventory-quarantine", activeBranch] });
              await client.invalidateQueries({ queryKey: ["stock"] });
            }, "Baja definitiva registrada y stock descontado.")}>Autorizar baja definitiva</button>
          </> : item.state === "cuarentena" ? <>
            <label htmlFor={`quarantine-evaluation-${item.id}`}>Diagnóstico y observaciones técnicas</label>
            <textarea id={`quarantine-evaluation-${item.id}`} value={quarantineEvaluationNotes} onChange={(e) => setQuarantineEvaluationNotes(e.target.value)} placeholder="Describí las pruebas realizadas y el resultado"/>
            <button type="button" disabled={!quarantineEvaluationNotes.trim()} onClick={() => void run(async () => {
              await evaluateQuarantine(item.id, quarantineEvaluationNotes.trim());
              setQuarantineEvaluationNotes("");
              await client.invalidateQueries({ queryKey: ["inventory-quarantine", activeBranch] });
            }, "Evaluación registrada. El producto continúa bloqueado hasta su resolución.")}>Registrar evaluación</button>
          </> : <>
            <div className="form-grid">
              <div><label htmlFor={`quarantine-destination-${item.id}`}>Depósito de la sucursal (único)</label>
                <select id={`quarantine-destination-${item.id}`} value={quarantineDestinationId} onChange={(e) => setQuarantineDestinationId(e.target.value)}>
                  <option value="">Seleccionar depósito</option>
                  {catalog.data?.warehouses.map((w) => <option key={w.id} value={w.id}>{w.name} · {w.code}</option>)}
                </select>
              </div>
              <div><label htmlFor={`quarantine-reason-${item.id}`}>Motivo de resolución / liberación</label>
                <input id={`quarantine-reason-${item.id}`} value={quarantineReason} onChange={(e) => setQuarantineReason(e.target.value)} placeholder="Ej.: reparación comprobada y control de funcionamiento"/>
              </div>
            </div>
            <button type="button" disabled={!quarantineDestinationId || !quarantineReason.trim()} onClick={() => void run(async () => {
              await releaseQuarantine(item.id, quarantineDestinationId, quarantineReason.trim());
              setQuarantineReason("");
              await client.invalidateQueries({ queryKey: ["inventory-quarantine", activeBranch] });
              await client.invalidateQueries({ queryKey: ["stock"] });
              await client.invalidateQueries({ queryKey: ["inventory-catalog", activeBranch] });
            }, "Devolución resuelta dentro del mismo depósito y trasladada a almacenamiento.")}>Autorizar liberación</button>
            <label htmlFor={`quarantine-writeoff-${item.id}`}>Motivo de baja definitiva</label>
            <input id={`quarantine-writeoff-${item.id}`} value={quarantineWriteOffReason} onChange={(e) => setQuarantineWriteOffReason(e.target.value)} placeholder="Ej.: placa irrecuperable, sin posibilidad de reparación"/>
            <button type="button" className="button-secondary" disabled={!quarantineWriteOffReason.trim()} onClick={() => void run(async () => {
              await writeOffQuarantine(item.id, quarantineWriteOffReason.trim());
              setQuarantineWriteOffReason("");
              await client.invalidateQueries({ queryKey: ["inventory-quarantine", activeBranch] });
              await client.invalidateQueries({ queryKey: ["stock"] });
            }, "Baja definitiva registrada y stock descontado.")}>Autorizar baja definitiva</button>
          </>}
          </> : <p className="muted">La liberación está reservada a Administración.</p>}
        </div>
      </div>)}
      <p className="muted">Los productos defectuosos en cuarentena permanecen bloqueados y nunca se ofrecen para venta ni reservas. La baja o devolución al proveedor requiere autorización administrativa.</p>
    </div>}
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
    {permissions.includes("inventario.reservar") && catalog.data && <div className="customer-create" style={{ marginTop: 16 }}>
      <strong>Reservar repuesto para una intervención</strong>
      {!permissions.includes("ordenes.ver") ? <p className="muted">Tu usuario no tiene permiso para consultar órdenes; solicitá ese permiso para reservar por orden.</p> : !permissions.includes("intervenciones.ver") ? <p className="muted">Tu usuario necesita el permiso de consulta de intervenciones para asignar el repuesto a una tarea concreta.</p> :
      <form className="customer-form" onSubmit={(e) => { e.preventDefault(); void run(async () => { const reservation = await reserveStock(activeProduct, activeWarehouse, orderId, Number(quantity), interventionId); setReservationId(reservation.id); }, "Reserva creada y vinculada a la intervención seleccionada."); }}>
        <div className="form-grid"><div><label htmlFor="inventory-order">Orden de reparación</label><select id="inventory-order" value={orderId} onChange={(e) => { setOrderId(e.target.value); setInterventionId(""); }}><option value="">Seleccionar orden</option>{orders.data?.map((o) => <option key={o.id} value={o.id}>{o.number} · {o.statusCode}</option>)}</select></div><div><label htmlFor="inventory-intervention">Intervención</label><select id="inventory-intervention" value={interventionId} onChange={(e) => setInterventionId(e.target.value)}><option value="">Seleccionar intervención</option>{interventions.data?.filter((item) => item.state !== "COMPLETADA").map((item) => <option key={item.id} value={item.id}>{item.type} · {item.description}</option>)}</select></div><div><label htmlFor="inventory-reserve-qty">Cantidad</label><input id="inventory-reserve-qty" type="number" min="0.0001" step="0.0001" value={quantity} onChange={(e) => setQuantity(e.target.value)}/></div></div>
        <button disabled={!orderId || !interventionId || !activeProduct || !activeWarehouse || Number(quantity) <= 0}>Reservar stock</button>
      </form>}
    </div>}
    {orderId && reservations.data && <div className="data-panel"><div className="data-panel-heading"><strong>Repuestos asociados a intervenciones</strong><span>{reservations.data.length}</span></div>
      {reservations.data.length === 0 ? <p className="empty-state">Todavía no hay repuestos reservados para esta orden.</p> : reservations.data.map((item) => <div className="operation-row" key={item.id}><div><strong>{catalog.data?.products.find((p) => p.id === item.productId)?.name ?? item.productId}</strong><p className="muted">Intervención: {interventions.data?.find((x) => x.id === item.interventionId)?.description ?? "Intervención no disponible"} · Estado: {item.state}</p><p className="muted">Reservado: {item.quantity} · Consumido: {item.consumedQuantity} · Pendiente de consumo: {item.remainingQuantity} · Liberado: {item.releasedQuantity}</p></div></div>)}
    </div>}
    {reservationId && <div className="data-panel"><strong>Reserva registrada</strong><p className="muted">{reservationId}</p><button className="button-secondary" onClick={() => void run(() => releaseReservation(reservationId, "Liberación solicitada desde inventario"), "Reserva liberada.")} disabled={!permissions.includes("inventario.liberar")}>Liberar reserva</button></div>}
    {error && <p className="form-error" role="alert">{error}</p>}{message && <p className="success-note" role="status">{message}</p>}
  </section>;
}
