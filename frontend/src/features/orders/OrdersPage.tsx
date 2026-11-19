import { useEffect, useState, type FormEvent } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError } from "../../api/client";
import { getOrderCatalog, listOrders, createOrder, listCustomersForOrder, listEquipmentForOrder, type CreateOrderInput } from "./orderApi";

const initial: CreateOrderInput = { branchId: "", customerId: "", equipmentId: "", initialStatusId: "", priority: "NORMAL", intakeChannel: "MOSTRADOR", promisedAt: null, declaredFault: "", declaredHistory: "", accessories: "", lockPatternDeclared: false, diagnosticConsent: false, dataConsent: false, conditionsVersion: "RECEPCION-1", generalNotes: "" };

export function OrdersPage({ permissions, onBack }: { permissions: string[]; onBack(): void }) {
  const client = useQueryClient();
  const canCreate = permissions.includes("ordenes.crear");
  const [form, setForm] = useState(initial);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [branch, setBranch] = useState("");
  const [status, setStatus] = useState("");
  const catalog = useQuery({ queryKey: ["order-catalog"], queryFn: getOrderCatalog });
  const customers = useQuery({ queryKey: ["customers-for-order"], queryFn: listCustomersForOrder, enabled: canCreate });
  const equipment = useQuery({ queryKey: ["equipment-for-order"], queryFn: listEquipmentForOrder, enabled: canCreate });
  const orders = useQuery({ queryKey: ["orders", branch, status], queryFn: () => listOrders(branch, status), enabled: Boolean(branch) && permissions.includes("ordenes.ver") });
  useEffect(() => { if (!branch && catalog.data?.branches.length) { setBranch(catalog.data.branches[0].id); setForm((v) => ({ ...v, branchId: catalog.data!.branches[0].id })); } }, [branch, catalog.data]);
  useEffect(() => { const received = catalog.data?.statuses.find((x) => x.code === "RECIBIDA"); if (received && !form.initialStatusId) setForm((v) => ({ ...v, initialStatusId: received.id })); }, [catalog.data, form.initialStatusId]);
  const create = useMutation({ mutationFn: createOrder, onSuccess: async (order) => { setNotice(`Orden ${order.number} recibida correctamente.`); setError(""); setForm((v) => ({ ...initial, branchId: v.branchId, initialStatusId: v.initialStatusId })); await client.invalidateQueries({ queryKey: ["orders"] }); }, onError: (e) => setError(e instanceof ApiError ? e.message : "No se pudo registrar la recepción.") });
  function update<K extends keyof CreateOrderInput>(key: K, value: CreateOrderInput[K]) { setForm((v) => ({ ...v, [key]: value })); }
  function submit(event: FormEvent) { event.preventDefault(); setError(""); setNotice(""); create.mutate(form); }
  const branchName = catalog.data?.branches.find((x) => x.id === branch)?.name ?? "";
  return <section className="workspace-page">
    <div className="workspace-heading"><div><p className="eyebrow">OPERACIÓN · RECEPCIÓN</p><h1>Órdenes de reparación</h1><p className="muted">Ingreso formal de equipos, declaración del cliente y consentimientos.</p></div><button className="button-secondary" onClick={onBack}>Volver al resumen</button></div>
    {catalog.isPending && <p className="empty-state">Cargando sucursales y estados autorizados…</p>}
    {catalog.isError && <p className="form-error">No se pudo cargar el catálogo de órdenes.</p>}
    {catalog.data && <>
      <div className="data-panel"><div className="data-panel-heading"><strong>Órdenes de {branchName || "la sucursal"}</strong><span>{orders.data?.length ?? 0} órdenes</span></div>
        <div className="search-controls"><label className="field-inline">Sucursal <select value={branch} onChange={(e) => { setBranch(e.target.value); update("branchId", e.target.value); }}><option value="">Seleccionar</option>{catalog.data.branches.map((x) => <option key={x.id} value={x.id}>{x.name} · {x.code}</option>)}</select></label>
          <label className="field-inline">Estado <select value={status} onChange={(e) => setStatus(e.target.value)}><option value="">Todos</option>{catalog.data.statuses.map((x) => <option key={x.id} value={x.code}>{x.name}</option>)}</select></label></div>
        {orders.isPending && <p className="empty-state">Cargando órdenes…</p>}
        {orders.isError && <p className="form-error">{orders.error instanceof ApiError ? orders.error.message : "No se pudieron consultar las órdenes."}</p>}
        {orders.data && <div className="table-scroll"><table className="data-table"><thead><tr><th>Número</th><th>Estado</th><th>Prioridad</th><th>Recepción</th><th>Entrega prometida</th></tr></thead><tbody>{orders.data.map((x) => <tr key={x.id}><td><strong>{x.number}</strong></td><td><span className="status-pill">{x.statusCode}</span></td><td>{x.priority}</td><td>{new Date(x.receivedAt).toLocaleString("es-AR")}</td><td>{x.promisedAt ? new Date(x.promisedAt).toLocaleString("es-AR") : "Sin fecha"}</td></tr>)}</tbody></table></div>}
      </div>
      {canCreate && <details className="customer-create" open><summary>Registrar recepción de equipo</summary>
        {(customers.isPending || equipment.isPending) ? <p className="empty-state">Cargando clientes y equipos…</p> : customers.isError || equipment.isError ? <p className="form-error">No se pudieron cargar los clientes o equipos.</p> : <>
          <form className="customer-form" onSubmit={submit}><div className="form-grid">
            <div><label htmlFor="intake-customer">Cliente *</label><select id="intake-customer" required value={form.customerId} onChange={(e) => update("customerId", e.target.value)}><option value="">Seleccionar cliente</option>{customers.data?.map((x) => <option key={x.id} value={x.id}>{x.lastName}, {x.firstName} · {x.code}</option>)}</select></div>
            <div><label htmlFor="intake-equipment">Equipo *</label><select id="intake-equipment" required value={form.equipmentId} onChange={(e) => update("equipmentId", e.target.value)}><option value="">Seleccionar equipo</option>{equipment.data?.map((x) => <option key={x.id} value={x.id}>{x.brandName} {x.modelName ?? x.manufacturerModel ?? ""} · {x.serialNumber ?? "Sin serie"}</option>)}</select></div>
            <div><label htmlFor="intake-priority">Prioridad</label><select id="intake-priority" value={form.priority} onChange={(e) => update("priority", e.target.value)}><option>NORMAL</option><option>ALTA</option><option>URGENTE</option></select></div>
            <div><label htmlFor="intake-promised">Fecha prometida</label><input id="intake-promised" type="datetime-local" value={form.promisedAt ? form.promisedAt.slice(0,16) : ""} onChange={(e) => update("promisedAt", e.target.value ? new Date(e.target.value).toISOString() : null)}/></div>
            <div className="form-span"><label htmlFor="intake-fault">Falla declarada por el cliente *</label><textarea id="intake-fault" required value={form.declaredFault} onChange={(e) => update("declaredFault", e.target.value)}/></div>
            <div><label htmlFor="intake-history">Antecedentes</label><textarea id="intake-history" value={form.declaredHistory} onChange={(e) => update("declaredHistory", e.target.value)}/></div>
            <div><label htmlFor="intake-accessories">Accesorios entregados</label><textarea id="intake-accessories" value={form.accessories} onChange={(e) => update("accessories", e.target.value)}/></div>
            <div><label className="check-label"><input type="checkbox" checked={form.lockPatternDeclared} onChange={(e) => update("lockPatternDeclared", e.target.checked)}/> Cliente declara patrón/código de bloqueo</label></div>
            <div><label className="check-label"><input type="checkbox" required checked={form.diagnosticConsent} onChange={(e) => update("diagnosticConsent", e.target.checked)}/> Autoriza diagnóstico *</label></div>
            <div><label className="check-label"><input type="checkbox" required checked={form.dataConsent} onChange={(e) => update("dataConsent", e.target.checked)}/> Acepta condiciones de tratamiento de datos *</label></div>
            <div className="form-span"><label htmlFor="intake-notes">Observaciones generales</label><textarea id="intake-notes" value={form.generalNotes} onChange={(e) => update("generalNotes", e.target.value)}/></div>
          </div>{error && <p className="form-error" role="alert">{error}</p>}<button disabled={create.isPending || !branch || !form.initialStatusId}>{create.isPending ? "Registrando…" : "Confirmar recepción"}</button></form>
        </>}
      </details>}
    </>}
    {notice && <p className="success-note" role="status">{notice}</p>}
  </section>;
}
