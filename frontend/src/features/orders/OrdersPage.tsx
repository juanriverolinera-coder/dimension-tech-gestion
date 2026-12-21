import { LaborBudget } from "../workshop/LaborRates";
import { publicText } from "../../lib/publicText";
import { InventarioDialog } from "../inventory/InventarioDialog";
import { DiagnosticSheet } from "./DiagnosticSheet";
import { WorkshopInspectionReceipt } from "./WorkshopInspection";
import { EquipmentDrawing, damages, views } from "./EquipmentDrawing";
import { IntakeEvidenceForm, ReceiptPhotos, emptyEvidence } from "./IntakeEvidenceForm";
import { QuickCustomer } from "../customers/QuickCustomer";
import { QuickEquipment } from "../equipment/QuickEquipment";
import type { Customer } from "../customers/customerApi";
import type { Equipment } from "../equipment/equipmentApi";
import { DocumentBrand, DocumentFooter } from "../branding/Branding";
import { useEffect, useRef, useState, type FormEvent } from "react";
import { SparePartsPanel } from "../spare-parts/SparePartsPanel";
import { OrderPaymentPanel } from "./OrderPaymentPanel";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, apiRequest } from "../../api/client";
import { createCompleteReception, addReceptionNote, getOrderCatalog, listOrders, listCustomersForOrder, listEquipmentForOrder, getReceptionDetail, addReceivedItem, addPhysicalCondition, uploadReceptionAttachment, downloadReceptionAttachment, deliverOrder, type CreateOrderInput, type Damage, type DamageMark, type DeviceView,
  type IntakeEvidence, type PhysicalCondition } from "./orderApi";

function newIdempotencyKey() { return globalThis.crypto?.randomUUID?.() ?? `reception-${Date.now()}-${Math.random().toString(36).slice(2)}`; }

const initial: CreateOrderInput = { branchId: "", customerId: "", equipmentId: "", initialStatusId: "", priority: "NORMAL", intakeChannel: "MOSTRADOR", promisedAt: null, declaredFault: "", declaredHistory: "", accessories: "", lockPatternDeclared: false, diagnosticConsent: false, dataConsent: false, conditionsVersion: "RECEPCION-1", generalNotes: "" };

export function OrdersPage({ permissions, onBack, admin = false }: { admin?: boolean; permissions: string[]; onBack(): void }) {
  const client = useQueryClient();
  const canAccessCatalog = permissions.includes("ordenes.ver") || permissions.includes("ordenes.crear");
  const [quick, setQuick] = useState<"customer" | "equipment" | null>(null);
  const [newCustomers, setNewCustomers] = useState<Customer[]>([]);
  const [newEquipment, setNewEquipment] = useState<Equipment[]>([]);
  const [evidence, setEvidence] = useState<IntakeEvidence>(emptyEvidence);
  const [newNote, setNewNote] = useState("");
  const receiptRef = useRef<HTMLDivElement>(null);
  const [printing, setPrinting] = useState(false);
  const [paper, setPaper] = useState("a4");
  const [form, setForm] = useState(initial);
  const [idempotencyKey, setIdempotencyKey] = useState(newIdempotencyKey);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [branch, setBranch] = useState("");
  const [status, setStatus] = useState("");
  const [selectedOrderId, setSelectedOrderId] = useState("");
  const [panel, setPanel] = useState<"Detalle" | "Seguimiento" | "Impresión">("Detalle");
  const detailRef = useRef<HTMLElement>(null);
  const [item, setItem] = useState({ type: "ACCESORIO", description: "", quantity: "1", condition: "BUENO", notes: "" });
  const [physical, setPhysical] = useState({ zone: "PANTALLA", condition: "SIN_DANOS", detail: "" });
  const [attachmentCategory, setAttachmentCategory] = useState("FOTO");
  const [deliveryReason, setDeliveryReason] = useState("Entrega al cliente");
  const catalog = useQuery({ queryKey: ["order-catalog"], queryFn: getOrderCatalog, enabled: canAccessCatalog });
  const branchPermissions = useQuery({
    queryKey: ["branch-permissions", branch],
    queryFn: () => apiRequest<string[]>(`/auth/me/permissions?branchId=${encodeURIComponent(branch)}`),
    enabled: Boolean(branch)
  });
  const effectivePermissions = branch ? branchPermissions.data ?? [] : permissions;
  const canCreate = effectivePermissions.includes("ordenes.crear");
  const canView = effectivePermissions.includes("ordenes.ver");
  useEffect(() => {
    if (selectedOrderId && canView) {
      detailRef.current?.focus({ preventScroll: true });
      detailRef.current?.scrollIntoView?.({ block: "start" });
    }
  }, [selectedOrderId, canView]);
  const customers = useQuery({ queryKey: ["customers-for-order"], queryFn: listCustomersForOrder, enabled: canCreate });
  const equipment = useQuery({ queryKey: ["equipment-for-order"], queryFn: listEquipmentForOrder, enabled: canCreate });
  const orders = useQuery({ queryKey: ["orders", branch, status], queryFn: () => listOrders(branch, status), enabled: Boolean(branch) && canView });
  const detail = useQuery({ queryKey: ["reception-detail", selectedOrderId], queryFn: () => getReceptionDetail(selectedOrderId), enabled: Boolean(selectedOrderId) && canView });
  useEffect(() => { if (!branch && catalog.data?.branches.length) { setBranch(catalog.data.branches[0].id); setForm((v) => ({ ...v, branchId: catalog.data!.branches[0].id })); } }, [branch, catalog.data]);
  useEffect(() => { const received = catalog.data?.statuses.find((x) => x.code === "RECIBIDA"); if (received && !form.initialStatusId) setForm((v) => ({ ...v, initialStatusId: received.id })); }, [catalog.data, form.initialStatusId]);
  const create = useMutation({
    mutationFn: ({ input, proof, key }: { input: CreateOrderInput; proof: IntakeEvidence; key: string }) =>
      createCompleteReception(input, proof, key),
    onSuccess: async order => {
      setIdempotencyKey(newIdempotencyKey());
      setEvidence(emptyEvidence);
      setNotice(`Orden ${order.number} recibida correctamente.`);
      setError("");
      setForm(current => ({ ...initial, branchId: current.branchId, initialStatusId: current.initialStatusId }));
      setPanel("Impresión");
      setSelectedOrderId(order.id);
      setNewNote("");
      await client.invalidateQueries({ queryKey: ["orders"] });
    },
  });
  const addNote = useMutation({
    mutationFn: ({ orderId, text }: { orderId: string; text: string }) => addReceptionNote(orderId, text),
    onSuccess: async (_, { orderId }) => {
      setNewNote("");
      await client.invalidateQueries({ queryKey: ["reception-detail", orderId] });
      setNotice("Nota agregada a la ficha.");
    },
    onError: e => setError(e instanceof ApiError ? e.message : "No se pudo guardar la nota."),
  });
  const addItem = useMutation({ mutationFn: () => addReceivedItem(selectedOrderId, { ...item, quantity: Number(item.quantity) }), onSuccess: async () => { setItem({ type: "ACCESORIO", description: "", quantity: "1", condition: "BUENO", notes: "" }); await client.invalidateQueries({ queryKey: ["reception-detail", selectedOrderId] }); setNotice("Elemento recibido agregado a la ficha."); }, onError: (e) => setError(e instanceof ApiError ? e.message : "No se pudo guardar el elemento.") });
  const addCondition = useMutation({ mutationFn: () => addPhysicalCondition(selectedOrderId, physical), onSuccess: async () => { setPhysical((v) => ({ ...v, detail: "" })); await client.invalidateQueries({ queryKey: ["reception-detail", selectedOrderId] }); setNotice("Condición física registrada."); }, onError: (e) => setError(e instanceof ApiError ? e.message : "No se pudo guardar la condición física.") });
  const upload = useMutation({ mutationFn: (file: File) => uploadReceptionAttachment(selectedOrderId, file, attachmentCategory), onSuccess: async () => { await client.invalidateQueries({ queryKey: ["reception-detail", selectedOrderId] }); setNotice("Archivo guardado en la ficha de recepción."); }, onError: (e) => setError(e instanceof ApiError ? e.message : "No se pudo guardar el archivo.") });
  const deliver = useMutation({
    mutationFn: () => deliverOrder(selectedOrderId, deliveryReason.trim()),
    onSuccess: async () => {
      setNotice("Entrega registrada. El servidor confirmó los requisitos de calidad, presupuesto y repuestos.");
      setError("");
      await Promise.all([
        client.invalidateQueries({ queryKey: ["reception-detail", selectedOrderId] }),
        client.invalidateQueries({ queryKey: ["orders", branch] })
      ]);
    },
    onError: (e) => setError(e instanceof ApiError ? e.message : "No se pudo confirmar la entrega.")
  });
  async function downloadAttachment(fileId: string, fileName: string) {
    try {
      const blob = await downloadReceptionAttachment(selectedOrderId, fileId);
      const url = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url;
      link.download = fileName;
      document.body.appendChild(link);
      link.click();
      link.remove();
      URL.revokeObjectURL(url);
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "No se pudo descargar el archivo.");
    }
  }
  async function printReceipt() {
    const receiptElement = receiptRef.current;
    if (!receiptElement || receiptElement.querySelector('[data-reception-photo="loading"]')) {
      setNotice("Esperá a que se carguen las fotografías para imprimir.");
      return;
    }
    setPrinting(true);
    try {
      await Promise.allSettled(Array.from(receiptElement.querySelectorAll("img"),
        image => image.decode?.()));
      const style = document.createElement("style");
      style.textContent = paper === "ticket" ? "@page { margin: 3mm; }" : "@page { size: A4; margin: 10mm; }";
      document.head.append(style);
      try { window.print(); } finally { style.remove(); }
    } finally {
      setPrinting(false);
    }
  }

  function printDeviceLabel() {
    if (!receipt) return;
    const page = window.open("", "_blank");
    if (!page) { setError("Habilitá las ventanas emergentes para imprimir la etiqueta."); return; }
    const doc = page.document;
    doc.title = "Etiqueta de equipo";
    const style = doc.createElement("style");
    style.textContent = "body { margin: 0; color: black; font: bold 16pt Arial, sans-serif; overflow-wrap: anywhere; }";
    doc.head.appendChild(style);
    const number = doc.createElement("div");
    number.textContent = receipt.number;
    doc.body.appendChild(number);
    page.focus();
    page.print();
  }
  function update<K extends keyof CreateOrderInput>(key: K, value: CreateOrderInput[K]) { setForm((v) => ({ ...v, [key]: value })); }
  function submit(event: FormEvent) { event.preventDefault(); setError(""); setNotice(""); create.mutate({ input: form, proof: evidence, key: idempotencyKey }); }
  const branchName = catalog.data?.branches.find((x) => x.id === branch)?.name ?? "";
  const detailData = detail.data;
  const receipt = detailData?.order;
  return <section className="workspace-page">
    <div className="workspace-heading"><div><p className="eyebrow">OPERACIÓN · RECEPCIÓN</p><h1>Órdenes de reparación</h1><p className="muted">Ingreso formal, inspección física, elementos recibidos y evidencia documental.</p></div><button className="button-secondary" onClick={onBack}>Volver al resumen</button></div>
    {catalog.isPending && <p className="empty-state">Cargando sucursales y estados autorizados…</p>}
    {catalog.isError && <p className="form-error">No se pudo cargar el catálogo de órdenes.</p>}
    {branchPermissions.isError && <p className="form-error">No se pudieron verificar los permisos para la sucursal seleccionada.</p>}
    {catalog.data && <>
      <div hidden={Boolean(selectedOrderId && canView)}>
      <div className="data-panel"><div className="data-panel-heading"><strong>Órdenes de {branchName || "la sucursal"}</strong><span>{orders.data?.length ?? 0} órdenes</span></div>
        <div className="search-controls"><label className="field-inline">Sucursal <select value={branch} onChange={(e) => { setBranch(e.target.value); setSelectedOrderId(""); update("branchId", e.target.value); }}><option value="">Seleccionar</option>{catalog.data.branches.map((x) => <option key={x.id} value={x.id}>{x.name} · {publicText(x.code)}</option>)}</select></label>
          <label className="field-inline">Estado <select value={status} onChange={(e) => setStatus(e.target.value)}><option value="">Todos</option>{catalog.data.statuses.map((x) => <option key={x.id} value={x.code}>{x.name}</option>)}</select></label></div>
        {orders.isPending && <p className="empty-state">Cargando órdenes…</p>}
        {orders.isError && <p className="form-error">{orders.error instanceof ApiError ? orders.error.message : "No se pudieron consultar las órdenes."}</p>}
        {orders.data && <div className="table-scroll"><table className="data-table"><thead><tr><th>Número</th><th>Estado</th><th>Prioridad</th><th>Recepción</th><th>Entrega prometida</th>{canView && <th>Ficha</th>}</tr></thead><tbody>{orders.data.map((x) => <tr key={x.id}><td><strong>{x.number}</strong></td><td><span className="status-pill">{x.statusCode}</span></td><td>{x.priority}</td><td>{new Date(x.receivedAt).toLocaleString("es-AR")}</td><td>{x.promisedAt ? new Date(x.promisedAt).toLocaleString("es-AR") : "Sin fecha"}</td>{canView && <td><button type="button" className="button-secondary" onClick={() => { setPanel("Detalle"); setSelectedOrderId(x.id); setNewNote(""); setError(""); setNotice(""); }}>Abrir ficha</button></td>}</tr>)}</tbody></table></div>}
      </div>
      {canCreate && <details className="customer-create" open><summary>Registrar recepción de equipo</summary>
        <div className="action-row">
          {effectivePermissions.includes("clientes.crear") && <button type="button" disabled={create.isPending} onClick={() => setQuick("customer")}>+ Nuevo cliente</button>}
          {effectivePermissions.includes("equipos.crear") && <button type="button" disabled={!form.customerId || create.isPending}
            onClick={() => setQuick("equipment")}>+ Nuevo equipo</button>}
        </div>
        {quick === "customer" && <InventarioDialog title="Nuevo cliente" onClose={() => setQuick(null)}><QuickCustomer onCancel={() => setQuick(null)} onCreated={customer => {
          setNewCustomers(current => [...current, customer]);
          setForm(current => ({ ...current, customerId: customer.id, equipmentId: "" }));
          setQuick(null);
          void client.invalidateQueries({ queryKey: ["customers"] });
        }} /></InventarioDialog>}
        {quick === "equipment" && form.customerId && <InventarioDialog title="Nuevo equipo" onClose={() => setQuick(null)}><QuickEquipment customerId={form.customerId}
          onCancel={() => setQuick(null)} onCreated={device => {
            setNewEquipment(current => [...current, device]);
            update("equipmentId", device.id);
            setQuick(null);
            void client.invalidateQueries({ queryKey: ["equipment"] });
          }} /></InventarioDialog>}
        {(customers.isPending || equipment.isPending) ? <p className="empty-state">Cargando clientes y equipos…</p> : customers.isError || equipment.isError ? <p className="form-error">No se pudieron cargar los clientes o equipos.</p> : <>
          <form className="customer-form" onSubmit={submit}><fieldset disabled={create.isPending} className="form-grid reception-main-fields">
            <div><label htmlFor="intake-customer">Cliente *</label><select id="intake-customer" required value={form.customerId} onChange={e => { setQuick(null); setForm(current => ({ ...current, customerId: e.target.value, equipmentId: "" })); }}><option value="">Seleccionar cliente</option>{[...newCustomers.filter(row => !customers.data?.some(item => item.id === row.id)), ...customers.data ?? []].map((x) => <option key={x.id} value={x.id}>{x.lastName}, {x.firstName} · {publicText(x.code)}</option>)}</select></div>
            <div><label htmlFor="intake-equipment">Equipo *</label><select id="intake-equipment" required value={form.equipmentId} onChange={(e) => update("equipmentId", e.target.value)}><option value="">Seleccionar equipo</option>{[...newEquipment.filter(row => !equipment.data?.some(item => item.id === row.id)), ...equipment.data ?? []].map((x) => <option key={x.id} value={x.id}>{x.brandName} {x.modelName ?? x.manufacturerModel ?? ""} · {x.serialNumber ?? "Sin serie"}</option>)}</select></div>
            <div><label htmlFor="intake-priority">Prioridad</label><select id="intake-priority" value={form.priority} onChange={(e) => update("priority", e.target.value)}><option>NORMAL</option><option>ALTA</option><option>URGENTE</option></select></div>
            <div><label htmlFor="intake-promised">Fecha prometida</label><input id="intake-promised" type="datetime-local" value={form.promisedAt ? form.promisedAt.slice(0,16) : ""} onChange={(e) => update("promisedAt", e.target.value ? new Date(e.target.value).toISOString() : null)}/></div>
            <div className="form-span"><label htmlFor="intake-fault">Falla declarada por el cliente *</label><textarea id="intake-fault" required value={form.declaredFault} onChange={(e) => update("declaredFault", e.target.value)}/></div>
            <div><label htmlFor="intake-history">Antecedentes</label><textarea id="intake-history" value={form.declaredHistory} onChange={(e) => update("declaredHistory", e.target.value)}/></div>
            <div><label htmlFor="intake-accessories">Accesorios declarados</label><textarea id="intake-accessories" value={form.accessories} onChange={(e) => update("accessories", e.target.value)}/></div>
            <div><label className="check-label"><input type="checkbox" checked={form.lockPatternDeclared} onChange={(e) => update("lockPatternDeclared", e.target.checked)}/> Cliente declara patrón/código de bloqueo</label></div>
            <div><label className="check-label"><input type="checkbox" required checked={form.diagnosticConsent} onChange={(e) => update("diagnosticConsent", e.target.checked)}/> Autoriza diagnóstico *</label></div>
            <div><label className="check-label"><input type="checkbox" required checked={form.dataConsent} onChange={(e) => update("dataConsent", e.target.checked)}/> Acepta condiciones de tratamiento de datos *</label></div>
            <div className="form-span"><label htmlFor="intake-notes">Observaciones generales</label><textarea id="intake-notes" value={form.generalNotes} onChange={(e) => update("generalNotes", e.target.value)}/></div>
          </fieldset><IntakeEvidenceForm evidence={evidence} onChange={setEvidence} disabled={create.isPending} />{create.isError && <p className="form-error" role="alert">{create.error instanceof ApiError
            ? create.error.message : "No se pudo registrar la recepción."}</p>}<button disabled={create.isPending || quick !== null || !branch || !form.initialStatusId}>{create.isPending ? "Registrando…" : "Generar orden de recepción"}</button></form>
        </>}
      </details>}
      </div>
    </>}
    {selectedOrderId && canView && <section ref={detailRef} tabIndex={-1} className="data-panel reception-detail" aria-label="Ficha de recepción">
      <div className="data-panel-heading">
        <strong>Ficha de recepción · {receipt?.number ?? orders.data?.find(row => row.id === selectedOrderId)?.number}</strong>
        <button type="button" className="button-secondary" onClick={() => { setSelectedOrderId(""); setError(""); }}>Cerrar ficha</button>
      </div>
      <nav className="module-tabs" aria-label="Secciones de la ficha">
        {(["Detalle", "Seguimiento", "Impresión"] as const).map(name =>
          <button type="button" key={name} className={panel === name ? "tab active" : "tab"}
            aria-pressed={panel === name} onClick={() => setPanel(name)}>{name}</button>)}
      </nav>
      {panel === "Impresión" && <div className="action-row">
        <label>Formato<select value={paper} onChange={event => setPaper(event.target.value)}>
          <option value="a4">A4</option><option value="ticket">Ticket 80 mm</option>
        </select></label>
        <button type="button" className="button-secondary" onClick={() => void printReceipt()} disabled={!receipt || printing}>Imprimir comprobante</button>
        <button type="button" className="button-secondary" onClick={printDeviceLabel} disabled={!receipt}>Imprimir etiqueta del equipo</button>
      </div>}
      {error && <p className="form-error" role="alert">{error}</p>}
      {detail.isPending && <p className="empty-state">Cargando ficha…</p>}
      {detail.isError && <p className="form-error">{detail.error instanceof ApiError ? detail.error.message : "No se pudo consultar la ficha."}</p>}
      <div hidden={panel === "Seguimiento"}>
      {receipt && <div className="reception-print" data-paper={paper} ref={receiptRef}>
        <DocumentBrand /><div className="receipt-heading"><h2>Comprobante de recepción</h2><strong>{receipt.number}</strong></div>
        <p><strong>Sucursal:</strong> {receipt.branchName} · <strong>Canal:</strong> {receipt.channel} · <strong>Estado:</strong> {receipt.statusName}</p>
        <p><strong>Recepción:</strong> {new Date(receipt.receivedAt).toLocaleString("es-AR")} · <strong>Entrega prometida:</strong> {receipt.promisedAt ? new Date(receipt.promisedAt).toLocaleString("es-AR") : "Sin fecha"}</p>
        <p><strong>Recibido por:</strong> {receipt.receivedByLastName}, {receipt.receivedByFirstName}</p>
        <p><strong>Cliente:</strong> {receipt.customerLastName}, {receipt.customerFirstName} · <strong>Teléfono:</strong> {receipt.customerPhone ?? "No informado"}</p>
        <p><strong>Equipo:</strong> {receipt.brandName} {receipt.modelName ?? ""} · {receipt.color ?? "Color s/d"} · {receipt.capacity ?? "Capacidad s/d"} · <strong>Serie/IMEI:</strong> {receipt.serialNumber ?? "No informado"}</p>
        <p><strong>Falla declarada:</strong> {receipt.declaredFault}</p>
        <p><strong>Antecedentes:</strong> {receipt.declaredHistory ?? "No informados"} · <strong>Accesorios declarados:</strong> {receipt.accessories ?? "Ninguno informado"}</p>
        <p><strong>Consentimiento diagnóstico:</strong> {receipt.diagnosticConsent ? "Sí" : "No"} · <strong>Tratamiento de datos:</strong> {receipt.dataConsent ? "Sí" : "No"} · <strong>Versión:</strong> {receipt.conditionsVersion}</p>
        {detailData?.inspection && <WorkshopInspectionReceipt key={selectedOrderId} inspection={detailData.inspection}
          orderId={selectedOrderId} canReveal={canCreate} />}
        <h3>Elementos recibidos</h3><ul>{detailData!.receivedItems.map(x => <li key={x.id}>{x.description} · {x.quantity} · {x.condition}{x.notes ? ` · ${x.notes}` : ""}</li>)}</ul>
        <ReceiptInspection checklist={detailData?.inspection && <DiagnosticSheet value={detailData.inspection} />} conditions={detailData!.physicalConditions} diagram={receipt.diagram} />
        <ReceiptPhotos orderId={selectedOrderId} photos={detailData!.attachments.filter(photo => photo.initial)} />
        {receipt.notes && <><h3>Observaciones generales</h3><p className="reception-note">{receipt.notes}</p></>}
        <h3>Documentación y evidencia adjunta</h3><ul>{detailData!.attachments.map(x => <li key={x.id}>{x.name} · {x.category} · {x.mimeType}</li>)}</ul>
        <p className="receipt-signatures">Firma de aceptación del cliente: ____________________ · Recibido por: {receipt.receivedByFirstName} {receipt.receivedByLastName}</p>
        <DocumentFooter />
      </div>}
      </div>
      <div hidden={panel !== "Detalle"}>
      {receipt && <div className="no-print"><h3>Fotografías y documentos</h3><ul>{detailData!.attachments.map(x => <li key={x.id}><span>{x.name} · {x.category} · {(x.sizeBytes/1024).toFixed(1)} KB</span> <button type="button" className="button-secondary" onClick={() => downloadAttachment(x.id, x.name)}>Descargar</button></li>)}</ul></div>}
      {selectedOrderId && branch && effectivePermissions.includes("presupuestos.crear") &&
        <LaborBudget key={selectedOrderId} order={selectedOrderId} branch={branch} admin={admin} />}
      {selectedOrderId && branch && <OrderPaymentPanel orderId={selectedOrderId} branchId={branch} permissions={effectivePermissions} />}
      </div>
      <div hidden={panel !== "Seguimiento"}>
      {receipt && <div className="no-print"><h3>Historial de estados</h3><ul>{detailData!.statusHistory.map((x,i)=><li key={i}>{new Date(x.occurredAt).toLocaleString("es-AR")} · {x.statusName} · {x.reason ?? "Sin motivo"}</li>)}</ul></div>}
      {receipt && effectivePermissions.includes("ordenes.cambiar_estado") && (receipt.statusCode === "ENTREGADA" || !catalog.data?.statuses.some(status => status.code === receipt.statusCode && status.finalState)) && <div className="data-panel no-print">
        <h3>Entrega del equipo</h3>
        {receipt.statusCode === "ENTREGADA"
          ? <p className="success-note">El equipo figura como entregado.</p>
          : <>
            <p className="field-hint">La confirmación se valida en el servidor. No se permite entregar si falta el control de calidad aprobado, el presupuesto vigente autorizado o quedan repuestos pendientes de resolver.</p>
            <label>Observación de entrega<input required maxLength={500} value={deliveryReason} onChange={event => setDeliveryReason(event.target.value)} /></label>
            <button type="button" disabled={deliver.isPending || !deliveryReason.trim()} onClick={() => deliver.mutate()}>
              {deliver.isPending ? "Validando entrega…" : "Confirmar entrega al cliente"}
            </button>
          </>}
      </div>}
      {receipt && <div className="no-print"><SparePartsPanel branch={branch} orderId={selectedOrderId} origin="RECEPCION" canCreate={canCreate} canApprove={effectivePermissions.includes("compras.aprobar")} canReserve={effectivePermissions.includes("inventario.reservar")} /></div>}
      {receipt && canCreate && <form className="customer-form no-print" onSubmit={event => {
        event.preventDefault();
        if (newNote.trim() && !addNote.isPending) addNote.mutate({ orderId: selectedOrderId, text: newNote.trim() });
      }}>
        <label>Nota posterior <textarea value={newNote} onChange={event => setNewNote(event.target.value)} maxLength={2000} required /></label>
        <button disabled={addNote.isPending || !newNote.trim()}>Agregar nota a la ficha</button>
        {addNote.isError && <p role="alert">{addNote.error instanceof ApiError ? addNote.error.message : "No se pudo agregar la nota."}</p>}
      </form>}
      {receipt && canCreate && <div className="reception-actions no-print">
        <div><h3>Elementos y accesorios recibidos</h3><form className="customer-form" onSubmit={(e) => { e.preventDefault(); addItem.mutate(); }}><div className="form-grid">
          <div><label htmlFor="received-type">Tipo</label><select id="received-type" value={item.type} onChange={e => setItem(v => ({...v,type:e.target.value}))}><option>ACCESORIO</option><option>SIM</option><option>MEMORIA</option><option>OTRO</option></select></div>
          <div><label htmlFor="received-description">Descripción *</label><input id="received-description" required value={item.description} onChange={e => setItem(v => ({...v,description:e.target.value}))}/></div>
          <div><label htmlFor="received-quantity">Cantidad</label><input id="received-quantity" type="number" min="0.0001" step="0.01" required value={item.quantity} onChange={e => setItem(v => ({...v,quantity:e.target.value}))}/></div>
          <div><label htmlFor="received-condition">Estado</label><select id="received-condition" value={item.condition} onChange={e => setItem(v => ({...v,condition:e.target.value}))}><option>BUENO</option><option>USADO</option><option>DAÑADO</option><option>NO_VERIFICADO</option></select></div>
          <div className="form-span"><label htmlFor="received-notes">Observaciones</label><input id="received-notes" value={item.notes} onChange={e => setItem(v => ({...v,notes:e.target.value}))}/></div>
        </div><button disabled={addItem.isPending}>Agregar elemento</button></form></div>
        <div><h3>Condición física del equipo</h3><form className="customer-form" onSubmit={(e) => {e.preventDefault();addCondition.mutate();}}><div className="form-grid">
          <div><label htmlFor="physical-zone">Zona</label><select id="physical-zone" value={physical.zone} onChange={e => setPhysical(v => ({...v,zone:e.target.value}))}><option>PANTALLA</option><option>TAPA</option><option>MARCO</option><option>CAMARAS</option><option>CONECTOR</option><option>OTRA</option></select></div>
          <div><label htmlFor="physical-condition">Condición</label><select id="physical-condition" value={physical.condition} onChange={e => setPhysical(v => ({...v,condition:e.target.value}))}><option>SIN_DANOS</option><option>RAYADO</option><option>GOLPEADO</option><option>ROTO</option><option>FALTANTE</option><option>NO_VERIFICADO</option></select></div>
          <div className="form-span"><label htmlFor="physical-detail">Detalle</label><input id="physical-detail" value={physical.detail} onChange={e => setPhysical(v => ({...v,detail:e.target.value}))}/></div>
        </div><button disabled={addCondition.isPending}>Registrar condición</button></form></div>
        <div><h3>Fotografías y documentos</h3><div className="form-grid"><div><label htmlFor="attachment-category">Tipo de archivo</label><select id="attachment-category" value={attachmentCategory} onChange={e => setAttachmentCategory(e.target.value)}><option>FOTO</option><option>DOCUMENTO</option><option>FIRMA</option></select></div><div><label htmlFor="reception-file">Archivo (máx. 10 MB)</label><input id="reception-file" type="file" accept="image/jpeg,image/png,image/webp,application/pdf" onChange={e => {const file=e.target.files?.[0];if(file)upload.mutate(file);e.currentTarget.value="";}}/></div></div>
        </div>
      </div>}
      </div>
    </section>}
    {error && !selectedOrderId && <p className="form-error" role="alert">{error}</p>}
    {notice && <p className="success-note" role="status">{notice}</p>}
  </section>;
}


function ReceiptInspection({ conditions, diagram, checklist }: {
  checklist: React.ReactNode;
  conditions: PhysicalCondition[]; diagram?: IntakeEvidence["diagram"] | null;
}) {
  const marks: DamageMark[] = conditions.flatMap(row =>
    row.x != null && row.y != null && Object.hasOwn(views, row.zone) && Object.hasOwn(damages, row.condition)
      ? [{ view: row.zone as DeviceView, damage: row.condition as Damage, x: row.x, y: row.y, note: row.detail ?? "" }]
      : []);
  const general = conditions.filter(row => row.x == null || row.y == null);
  return <>
    <div className="receipt-inspection">
      {checklist}
      {(diagram || marks.length > 0) && <EquipmentDrawing diagram={diagram ?? "MOVIL"} marks={marks} />}
    </div>
    {marks.length > 0 && <ol className="reception-mark-list">{marks.map((mark, i) => <li key={i}>
      {views[mark.view]} · {damages[mark.damage]}{mark.note ? ` · ${mark.note}` : ""}
    </li>)}</ol>}
    {general.length > 0 && <ul>{general.map(row =>
      <li key={row.id}>{row.zone}: {row.condition}{row.detail ? ` · ${row.detail}` : ""}</li>)}</ul>}
    {conditions.length === 0 && <p>Sin marcas registradas.</p>}
  </>;
}
