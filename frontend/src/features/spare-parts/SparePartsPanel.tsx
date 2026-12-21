import { ProductSearch, type SearchProduct } from "../ProductSearch";
import { publicText } from "../../lib/publicText";
import { QuickStock } from "../QuickAdd";
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, apiRequest } from "../../api/client";


type WarehouseOption = { id: string; code: string; name: string };
type Catalog = { products: SearchProduct[]; warehouses: WarehouseOption[] };
type Requirement = {
  id: string; orderId: string; productId: string; sku: string; productName: string;
  warehouseId: string; warehouseName: string; interventionId: string | null;
  requiredQuantity: number; availableSnapshot: number; reservedQuantity: number; withdrawnPendingQuantity: number; consumedQuantity: number; cancelledQuantity: number;
  shortageQuantity: number; origin: string; state: string; purchaseRequestId: string | null;
  purchaseRequestState: string | null; purchaseRejectionReason: string | null; approvedQuantity: number; purchaseOrders: string | null;
  orderedQuantity: number; receivedQuantity: number; acceptedQuantity: number; createdAt: string;
};

function newKey() {
  return globalThis.crypto?.randomUUID?.() ?? ("spare-" + Date.now() + "-" + Math.random().toString(36).slice(2));
}

export function SparePartsPanel({ branch = "", orderId, origin, canCreate, canApprove, canReserve, interventions = [] }: { branch?: string;
  orderId: string; origin: "RECEPCION" | "TALLER"; canCreate: boolean; canApprove: boolean; canReserve: boolean;
  interventions?: { id: string; type: string; description: string; state: string }[];
}) {
  const client = useQueryClient();
  const [productId, setProductId] = useState("");
  const [interventionId, setInterventionId] = useState("");
  const [idempotencyKey, setIdempotencyKey] = useState(newKey);
  const [warehouseId, setWarehouseId] = useState("");
  const [quantity, setQuantity] = useState("1");
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const catalog = useQuery({
    queryKey: ["spare-parts-catalog", orderId],
    queryFn: () => apiRequest<Catalog>("/orders/" + orderId + "/spare-parts/catalog")
  });
  const requirements = useQuery({
    queryKey: ["order-spare-parts", orderId],
    queryFn: () => apiRequest<Requirement[]>("/orders/" + orderId + "/spare-parts")
  });
  const create = useMutation({
    mutationFn: () => apiRequest<Requirement>("/orders/" + orderId + "/spare-parts", {
      method: "POST",
      body: JSON.stringify({ productId, warehouseId, interventionId: origin === "TALLER" ? (interventionId || null) : null, quantity: Number(quantity), origin, idempotencyKey })
    }),
    onSuccess: async () => {
      setError(""); setNotice("Requerimiento registrado en la orden. Se reservó el stock disponible y solo se solicitó el faltante.");
      setProductId(""); setQuantity("1"); setIdempotencyKey(newKey());
      await Promise.all([
        client.invalidateQueries({ queryKey: ["spare-parts-catalog", orderId] }),
        client.invalidateQueries({ queryKey: ["order-spare-parts", orderId] }),
        client.invalidateQueries({ queryKey: ["inventory-reservations", orderId] }),
        client.invalidateQueries({ queryKey: ["inventory-custodies", orderId] })
      ]);
    },
    onError: (reason) => { setNotice(""); setError(reason instanceof ApiError ? reason.message : "No se pudo registrar el repuesto."); }
  });
  const decide = useMutation({
    mutationFn: ({ id, approved, reason }: { id: string; approved: boolean; reason?: string }) =>
      apiRequest<Requirement>("/spare-parts/" + id + "/purchase-decision", {
        method: "POST", body: JSON.stringify({ approved, reason: reason ?? null })
      }),
    onSuccess: async () => { setError(""); setNotice("Decisión registrada."); await client.invalidateQueries({ queryKey: ["order-spare-parts", orderId] }); },
    onError: (reason) => setError(reason instanceof ApiError ? reason.message : "No se pudo registrar la decisión.")
  });
  const reserve = useMutation({
    mutationFn: (id: string) => apiRequest<Requirement>("/spare-parts/" + id + "/reserve-available", { method: "POST" }),
    onSuccess: async () => {
      setError(""); setNotice("Se reservó el stock disponible para completar el requerimiento.");
      await Promise.all([
        client.invalidateQueries({ queryKey: ["spare-parts-catalog", orderId] }),
        client.invalidateQueries({ queryKey: ["order-spare-parts", orderId] }),
        client.invalidateQueries({ queryKey: ["inventory-reservations", orderId] }),
        client.invalidateQueries({ queryKey: ["inventory-custodies", orderId] })
      ]);
    },
    onError: (reason) => setError(reason instanceof ApiError ? reason.message : "No se pudo reservar el stock disponible.")
  });
  return <section className="data-panel" aria-label="Repuestos requeridos de la orden">
    <div className="data-panel-heading"><strong>Repuestos requeridos</strong><span>{requirements.data?.length ?? 0} registrados</span></div>
    <p className="muted">Este registro es compartido por recepción y taller. Si el repuesto ya fue anotado, consultá su estado en lugar de generar otro pedido.</p>
    {requirements.isPending && <p className="empty-state">Consultando repuestos de la orden…</p>}
    {requirements.isError && <p className="form-error">{requirements.error instanceof ApiError ? requirements.error.message : "No se pudieron consultar los repuestos."}</p>}
    {requirements.data?.map((item) => <article className="quality-control" key={item.id}>
      <div className="data-panel-heading"><strong>{item.productName} · {publicText(item.sku)}</strong><span className="status-pill">{item.state}</span></div>
      <div className="form-grid">
        <p><strong>Requerido:</strong> {item.requiredQuantity}</p>
        <p><strong>Reservado:</strong> {item.reservedQuantity}</p>
        <p><strong>Retirado pendiente:</strong> {item.withdrawnPendingQuantity}</p>
        <p><strong>Consumido:</strong> {item.consumedQuantity}</p>
        <p><strong>Cancelado:</strong> {item.cancelledQuantity}</p>
        <p><strong>Faltante:</strong> {item.shortageQuantity}</p>
        <p><strong>Origen:</strong> {item.origin}</p>
        <p><strong>Depósito:</strong> {item.warehouseName}</p>
        <p><strong>Stock disponible al registrar:</strong> {item.availableSnapshot}</p>
      </div>
      {item.purchaseRequestId && <p><strong>Solicitud de compra:</strong> {item.purchaseRequestState ?? "En seguimiento"} · Aprobado: {item.approvedQuantity}</p>}
      {item.purchaseRejectionReason && <p className="form-error"><strong>Motivo del rechazo:</strong> {item.purchaseRejectionReason}</p>}
      {item.purchaseRequestId && <p><strong>Órdenes de compra:</strong> {item.purchaseOrders ?? "Todavía no generada"} · Comprado: {item.orderedQuantity} · Recibido: {item.receivedQuantity} · Aceptado: {item.acceptedQuantity}</p>}
      {canReserve && item.shortageQuantity > 0 && <button type="button" className="button-secondary compact" onClick={() => reserve.mutate(item.id)} disabled={reserve.isPending}>Reservar stock disponible ahora</button>}
      {canApprove && item.purchaseRequestState === "PENDIENTE" && <div className="operation-actions">
        <button type="button" onClick={() => decide.mutate({ id: item.id, approved: true })} disabled={decide.isPending}>Aprobar compra</button>
        <button type="button" className="button-secondary" onClick={() => {
          const reason = window.prompt("Motivo del rechazo");
          if (reason?.trim()) decide.mutate({ id: item.id, approved: false, reason: reason.trim() });
        }} disabled={decide.isPending}>Rechazar</button>
      </div>}
    </article>)}
    {canCreate && <div className="customer-create" style={{ marginTop: 12 }}>
      <strong>Registrar necesidad de repuesto</strong>
      {catalog.isPending ? <p className="empty-state">Cargando productos y depósitos…</p> : catalog.isError ? <p className="form-error">No se pudo cargar el catálogo de repuestos.</p> : <form className="customer-form" onSubmit={(event) => { event.preventDefault(); setError(""); setNotice(""); create.mutate(); }}>
        <div className="form-grid">
          <div><ProductSearch key={orderId} label="Repuesto" products={catalog.data?.products} warehouse={warehouseId} value={productId} onSelect={setProductId} /><QuickStock branch={branch} spare select={setProductId} /></div>
          <div><label>Depósito</label><select required value={warehouseId} onChange={(event) => setWarehouseId(event.target.value)}><option value="">Seleccionar depósito</option>{catalog.data?.warehouses.map((warehouse) => <option key={warehouse.id} value={warehouse.id}>{warehouse.name} · {publicText(warehouse.code)}</option>)}</select></div>
          <div><label>Cantidad requerida</label><input type="number" min="0.0001" max="999999" step="0.0001" required value={quantity} onChange={(event) => setQuantity(event.target.value)} /></div>
          {origin === "TALLER" && <div><label>Intervención asociada</label>
            <select value={interventionId} onChange={(event) => setInterventionId(event.target.value)}>
              <option value="">Seleccionar intervención (opcional)</option>
              {interventions.filter((item) => !["COMPLETADA", "CANCELADA"].includes(item.state)).map((item) =>
                <option key={item.id} value={item.id}>{item.type} · {item.description}</option>)}
            </select>
          </div>}
        </div>
        <button disabled={create.isPending || !productId || !warehouseId || Number(quantity) <= 0}>{create.isPending ? "Registrando…" : "Registrar repuesto y reservar stock"}</button>
      </form>}
    </div>}
    {error && <p className="form-error" role="alert">{error}</p>}
    {notice && <p className="success-note" role="status">{notice}</p>}
  </section>;
}
