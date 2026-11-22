import { useState, type FormEvent } from "react";
import { useQuery } from "@tanstack/react-query";
import { ApiError, apiRequest } from "../../api/client";
import { inventoryBranches, inventoryCatalog } from "../inventory/inventoryApi";

type Supplier = { id: string; code: string; name: string; state: string; preferredCurrency: string };
type PurchaseLine = { id: string; productId: string; description: string; ordered: number; received: number; accepted: number; rejected: number; unitCost: number };
type Purchase = { id: string; number: string; supplierId: string; branchId: string; state: string; currency: string; total: number; lines: PurchaseLine[] };
type Account = { id: string; branchId: string; code: string; name: string; type: string; currency: string; active: boolean };
type ReconciliationView = { id: string; state: string; difference: number; matchedCount: number; unmatchedCount: number; lines: { id: string; movementId: string | null; date: string; description: string | null; amount: number; direction: string; state: string }[] };
type MovementCandidate = { id: string; reference: string | null; date: string; amount: number; direction: string; type: string };
type Payable = { invoiceId: string; type: string; number: string; dueDate: string; currency: string; total: number; paid: number; balance: number };
const amount = (n: number, currency = "ARS") => new Intl.NumberFormat("es-AR", { style: "currency", currency }).format(n);

export function ProcurementTreasuryPage({ permissions, onBack }: { permissions: string[]; onBack(): void }) {
  const [section, setSection] = useState<"purchases" | "suppliers" | "treasury">("purchases");
  const branches = useQuery({ queryKey: ["inventory-branches"], queryFn: inventoryBranches });
  const [selectedBranchId, setSelectedBranchId] = useState("");
  const branchId = selectedBranchId || branches.data?.[0]?.id || "";
  const catalog = useQuery({ queryKey: ["inventory-catalog", branchId], queryFn: () => inventoryCatalog(branchId), enabled: Boolean(branchId) && permissions.includes("compras.aprobar") });
  const suppliers = useQuery({ queryKey: ["suppliers"], queryFn: () => apiRequest<Supplier[]>("/suppliers") });
  const accounts = useQuery({ queryKey: ["treasury-accounts", branchId], queryFn: () => apiRequest<Account[]>(`/treasury/accounts?branchId=${encodeURIComponent(branchId)}`), enabled: Boolean(branchId) });
  const [supplierId, setSupplierId] = useState("");
  const [productId, setProductId] = useState("");
  const [warehouseId, setWarehouseId] = useState("");
  const [quantity, setQuantity] = useState("1");
  const [unitCost, setUnitCost] = useState("");
  const [shipping, setShipping] = useState("0");
  const [purchase, setPurchase] = useState<Purchase | null>(null);
  const [purchaseId, setPurchaseId] = useState("");
  const [receiptLineId, setReceiptLineId] = useState("");
  const [acceptedQuantity, setAcceptedQuantity] = useState("1");
  const [rejectedQuantity, setRejectedQuantity] = useState("0");
  const [deliveryNote, setDeliveryNote] = useState("");
  const [supplierPersonId, setSupplierPersonId] = useState("");
  const [supplierOrgId, setSupplierOrgId] = useState("");
  const [supplierCode, setSupplierCode] = useState("");
  const [invoiceType, setInvoiceType] = useState("FACTURA");
  const [invoiceNumber, setInvoiceNumber] = useState("");
  const [invoiceNet, setInvoiceNet] = useState("");
  const [invoiceTax, setInvoiceTax] = useState("0");
  const [invoiceTotal, setInvoiceTotal] = useState("");
  const [invoiceDue, setInvoiceDue] = useState("");
  const [payables, setPayables] = useState<Payable[]>([]);
  const [payAmount, setPayAmount] = useState("");
  const [payDate, setPayDate] = useState(new Date().toISOString().slice(0, 10));
  const [paymentId, setPaymentId] = useState("");
  const [externalPaymentReference, setExternalPaymentReference] = useState("");
  const [payInvoiceId, setPayInvoiceId] = useState("");
  const [applyAmount, setApplyAmount] = useState("");
  const [bankCode, setBankCode] = useState("");
  const [bankName, setBankName] = useState("");
  const [bankCurrency, setBankCurrency] = useState("ARS");
  const [sourceAccountId, setSourceAccountId] = useState("");
  const [destinationAccountId, setDestinationAccountId] = useState("");
  const [transferAmount, setTransferAmount] = useState("");
  const [reconciliationAccountId, setReconciliationAccountId] = useState("");
  const [reconStart, setReconStart] = useState("");
  const [reconEnd, setReconEnd] = useState("");
  const [openingBalance, setOpeningBalance] = useState("0");
  const [closingBalance, setClosingBalance] = useState("0");
  const [statementLines, setStatementLines] = useState("[]");
  const [reconciliationId, setReconciliationId] = useState("");
  const [reconciliationData, setReconciliationData] = useState<ReconciliationView | null>(null);
  const [reconciliationDetailId, setReconciliationDetailId] = useState("");
  const [treasuryMovementId, setTreasuryMovementId] = useState("");
  const [movementCandidates, setMovementCandidates] = useState<MovementCandidate[]>([]);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const activeSupplier = supplierId || suppliers.data?.[0]?.id || "";
  const activeProduct = productId || catalog.data?.products[0]?.id || "";
  const activeWarehouse = warehouseId || catalog.data?.warehouses[0]?.id || "";

  async function run<T>(action: () => Promise<T>, success: string): Promise<T | undefined> {
    setBusy(true); setError(""); setMessage("");
    try { const result = await action(); setMessage(success); return result; }
    catch (e) { setError(e instanceof ApiError ? e.message : "No se pudo completar la operación."); return undefined; }
    finally { setBusy(false); }
  }

  async function createPurchase(e: FormEvent) {
    e.preventDefault();
    const result = await run(() => apiRequest<Purchase>("/purchases", { method: "POST", body: JSON.stringify({
      supplierId: activeSupplier, branchId, currency: "ARS", shipping: Number(shipping), expectedDelivery: null, notes: null,
      lines: [{ productId: activeProduct, quantity: Number(quantity), unitCost: Number(unitCost) }]
    }) }), "Orden de compra creada.");
    if (result) { setPurchase(result); setPurchaseId(result.id); setReceiptLineId(result.lines[0]?.id ?? ""); }
  }
  async function loadPurchase(e: FormEvent) {
    e.preventDefault();
    const result = await run(() => apiRequest<Purchase>(`/purchases/${purchaseId.trim()}`), "Orden de compra consultada.");
    if (result) { setPurchase(result); setReceiptLineId(result.lines[0]?.id ?? ""); }
  }
  async function approvePurchase() {
    if (!purchase) return;
    const result = await run(() => apiRequest<Purchase>(`/purchases/${purchase.id}/approve`, { method: "POST" }), "Orden de compra aprobada.");
    if (result) setPurchase(result);
  }
  async function receivePurchase(e: FormEvent) {
    e.preventDefault(); if (!purchase) return;
    const result = await run(() => apiRequest(`/purchases/${purchase.id}/receipts`, { method: "POST", body: JSON.stringify({
      warehouseId: activeWarehouse, supplierDeliveryNote: deliveryNote || null, notes: null, idempotencyKey: crypto.randomUUID(),
      lines: [{ purchaseLineId: receiptLineId, receivedQuantity: Number(acceptedQuantity) + Number(rejectedQuantity), acceptedQuantity: Number(acceptedQuantity), rejectedQuantity: Number(rejectedQuantity), notes: null }]
    }) }), "Recepción registrada. Solo las unidades aceptadas ingresan al inventario.");
    if (result) { const updated = await apiRequest<Purchase>(`/purchases/${purchase.id}`).catch(() => null); if (updated) setPurchase(updated); }
  }
  async function createSupplier(e: FormEvent) {
    e.preventDefault();
    const result = await run(() => apiRequest<Supplier>("/suppliers", { method: "POST", body: JSON.stringify({
      personId: supplierPersonId || null, organizationId: supplierOrgId || null, code: supplierCode, paymentTerms: "CONTADO", paymentDays: 0, preferredCurrency: "ARS", notes: null
    }) }), "Proveedor registrado.");
    if (result) await suppliers.refetch();
  }
  async function createInvoice(e: FormEvent) {
    e.preventDefault(); if (!activeSupplier) return;
    const result = await run(() => apiRequest(`/suppliers/${activeSupplier}/invoices`, { method: "POST", headers: { "Idempotency-Key": crypto.randomUUID() }, body: JSON.stringify({
      purchaseOrderId: purchase?.id ?? null, receiptId: null, type: invoiceType, pointOfSale: null, number: invoiceNumber || null,
      issueDate: new Date().toISOString().slice(0,10), dueDate: invoiceDue || null, currency: "ARS",
      net: Number(invoiceNet), tax: Number(invoiceTax), total: Number(invoiceTotal), fileId: null
    }) }), "Factura del proveedor registrada.");
    if (result) await loadAccount(activeSupplier);
  }
  async function loadAccount(id: string) {
    const result = await run(() => apiRequest<Payable[]>(`/suppliers/${id}/account`), "Cuenta corriente consultada.");
    if (result) setPayables(result);
  }
  async function requestPayment(e: FormEvent) {
    e.preventDefault(); if (!activeSupplier) return;
    const result = await run(() => apiRequest<{id:string}> (`/suppliers/${activeSupplier}/payments`, { method: "POST", headers: { "Idempotency-Key": crypto.randomUUID() }, body: JSON.stringify({
      amount: Number(payAmount), currency: "ARS", scheduledDate: payDate, notes: null
    }) }), "Solicitud de pago creada y pendiente de aprobación.");
    if (result) setPaymentId(result.id);
  }
  async function approvePayment() {
    if (!paymentId) return;
    await run(() => apiRequest(`/suppliers/payments/${paymentId}/approve`, { method: "POST" }), "Pago aprobado.");
  }
  async function confirmPayment(e: FormEvent) {
    e.preventDefault(); if (!paymentId) return;
    await run(() => apiRequest(`/suppliers/payments/${paymentId}/confirm`, { method: "POST", body: JSON.stringify({
      treasuryAccountId: sourceAccountId, externalReference: externalPaymentReference, idempotencyKey: crypto.randomUUID()
    }) }), "Pago confirmado en tesorería.");
  }
  async function applyPayment(e: FormEvent) {
    e.preventDefault(); if (!paymentId || !payInvoiceId) return;
    await run(() => apiRequest(`/suppliers/payments/${paymentId}/invoices/${payInvoiceId}/applications`, { method: "POST", body: JSON.stringify({ amount: Number(applyAmount), idempotencyKey: crypto.randomUUID() }) }), "Pago aplicado a la factura.");
    if (activeSupplier) await loadAccount(activeSupplier);
  }
  async function createBankAccount(e: FormEvent) {
    e.preventDefault();
    const result = await run(() => apiRequest<Account>("/treasury/bank-accounts", { method: "POST", body: JSON.stringify({
      branchId, code: bankCode, name: bankName, currency: bankCurrency, externalReference: null, secretReference: null
    }) }), "Cuenta bancaria registrada.");
    if (result) await accounts.refetch();
  }
  async function transfer(e: FormEvent) {
    e.preventDefault();
    await run(() => apiRequest("/treasury/bank-transfers", { method: "POST", body: JSON.stringify({
      sourceAccountId, destinationAccountId, amount: Number(transferAmount), currency: bankCurrency, reference: "Transferencia interna", idempotencyKey: crypto.randomUUID()
    }) }), "Transferencia entre cuentas registrada.");
  }
  async function reconcile(e: FormEvent) {
    e.preventDefault();
    let lines: unknown;
    try { lines = JSON.parse(statementLines); if (!Array.isArray(lines)) throw new Error(); } catch { setError("Los movimientos del extracto deben ser un arreglo JSON válido."); return; }
    const result = await run(() => apiRequest<ReconciliationView>("/treasury/reconciliations", { method: "POST", body: JSON.stringify({
      accountId: reconciliationAccountId, startDate: reconStart, endDate: reconEnd, currency: bankCurrency,
      openingBalance: Number(openingBalance), closingBalance: Number(closingBalance), statementReference: null,
      idempotencyKey: crypto.randomUUID(), notes: null, lines
    }) }), "Conciliación creada y coincidencias exactas procesadas.");
    if (result) {
      setReconciliationId(result.id); setReconciliationData(result);
      const pending = result.lines.find(line => !line.movementId)?.id ?? "";
      setReconciliationDetailId(pending); setTreasuryMovementId("");
      setMovementCandidates(pending ? await apiRequest<MovementCandidate[]>(`/treasury/reconciliations/${result.id}/details/${pending}/candidates`) : []);
    }
  }
  async function matchReconciliationLine(e: FormEvent) {
    e.preventDefault();
    if (!reconciliationId || !reconciliationDetailId || !treasuryMovementId) return;
    const result = await run(() => apiRequest<ReconciliationView>(`/treasury/reconciliations/${reconciliationId}/details/${reconciliationDetailId}/match`, {
      method: "POST", body: JSON.stringify({ movementId: treasuryMovementId })
    }), "Renglón de extracto emparejado con el movimiento interno.");
    if (result) {
      setReconciliationData(result);
      const pending = result.lines.find(line => !line.movementId)?.id ?? "";
      setReconciliationDetailId(pending); setTreasuryMovementId("");
      setMovementCandidates(pending ? await apiRequest<MovementCandidate[]>(`/treasury/reconciliations/${reconciliationId}/details/${pending}/candidates`) : []);
    }
  }
  async function refreshReconciliation() {
    if (!reconciliationId) return;
    const result = await run(() => apiRequest<ReconciliationView>(`/treasury/reconciliations/${reconciliationId}`), "Conciliación actualizada.");
    if (result) {
      setReconciliationData(result);
      const pending = result.lines.find(line => !line.movementId)?.id ?? "";
      setReconciliationDetailId(pending); setTreasuryMovementId("");
      setMovementCandidates(pending ? await apiRequest<MovementCandidate[]>(`/treasury/reconciliations/${reconciliationId}/details/${pending}/candidates`) : []);
    }
  }
  async function closeReconciliation() {
    if (!reconciliationId) return;
    await run(() => apiRequest(`/treasury/reconciliations/${reconciliationId}/close`, { method: "POST" }), "Conciliación cerrada.");
  }

  return <section className="workspace-page">
    <div className="workspace-heading"><div><p className="eyebrow">OPERACIÓN · ABASTECIMIENTO Y FINANZAS</p><h1>Compras y tesorería</h1><p className="muted">Proveedores, órdenes de compra, recepciones, cuentas por pagar, transferencias y conciliación bancaria.</p>
      <div className="form-grid"><div><label>Sucursal de operación</label><select value={branchId} onChange={e => { setSelectedBranchId(e.target.value); setProductId(""); setWarehouseId(""); setPurchase(null); setPurchaseId(""); setReceiptLineId(""); setPayables([]); setPaymentId(""); setPayInvoiceId(""); setSourceAccountId(""); setDestinationAccountId(""); setReconciliationAccountId(""); setReconciliationId(""); setReconciliationData(null); setReconciliationDetailId(""); setTreasuryMovementId(""); setMovementCandidates([]); setMessage(""); setError(""); }} disabled={!branches.data?.length || busy}><option value="">Seleccionar sucursal</option>{branches.data?.map(b => <option key={b.id} value={b.id}>{b.name} · {b.code}</option>)}</select></div></div>
    </div><button className="button-secondary" onClick={onBack}>Volver al resumen</button></div>
    <div className="module-tabs"><button className={section === "purchases" ? "tab active" : "tab"} onClick={() => setSection("purchases")}>Compras y recepción</button><button className={section === "suppliers" ? "tab active" : "tab"} onClick={() => setSection("suppliers")}>Proveedores y pagos</button><button className={section === "treasury" ? "tab active" : "tab"} onClick={() => setSection("treasury")}>Tesorería y conciliación</button></div>
    {section === "purchases" && <>
      {permissions.includes("compras.crear") && <div className="data-panel"><h2>Nueva orden de compra</h2><form className="customer-form" onSubmit={createPurchase}><div className="form-grid"><div><label>Proveedor</label><select value={activeSupplier} onChange={e=>setSupplierId(e.target.value)}>{suppliers.data?.map(s=><option key={s.id} value={s.id}>{s.name} · {s.code}</option>)}</select></div><div><label>Producto</label><select value={activeProduct} onChange={e=>setProductId(e.target.value)}>{catalog.data?.products.map(p=><option key={p.id} value={p.id}>{p.sku} · {p.name}</option>)}</select></div><div><label>Cantidad</label><input type="number" min="0.0001" step="0.0001" value={quantity} onChange={e=>setQuantity(e.target.value)}/></div><div><label>Costo unitario ARS</label><input type="number" min="0" step="0.01" value={unitCost} onChange={e=>setUnitCost(e.target.value)}/></div><div><label>Flete</label><input type="number" min="0" step="0.01" value={shipping} onChange={e=>setShipping(e.target.value)}/></div></div><button disabled={busy || !activeSupplier || !branchId || !activeProduct || Number(quantity)<=0 || Number(unitCost)<0}>Crear orden</button></form></div>}
      <div className="data-panel"><h2>Orden y recepción</h2><form className="search-controls" onSubmit={loadPurchase}><input value={purchaseId} onChange={e=>setPurchaseId(e.target.value)} placeholder="UUID de orden de compra" required/><button disabled={busy}>Consultar</button></form>
        {purchase && <><div className="sale-summary"><div><small>Orden</small><strong>{purchase.number}</strong></div><div><small>Estado</small><strong>{purchase.state}</strong></div><div><small>Total</small><strong>{amount(purchase.total,purchase.currency)}</strong></div></div><div className="table-scroll"><table className="data-table"><thead><tr><th>Producto</th><th>Solicitado</th><th>Recibido</th><th>Id de línea</th></tr></thead><tbody>{purchase.lines.map(line=><tr key={line.id}><td>{line.description}</td><td>{line.ordered}</td><td>{line.received}</td><td><code>{line.id}</code></td></tr>)}</tbody></table></div>
          {purchase.state !== "RECIBIDA" && permissions.includes("compras.aprobar") && <button onClick={()=>void approvePurchase()} disabled={busy}>Aprobar orden</button>}
          {permissions.includes("compras.recibir") && <form className="customer-form" onSubmit={receivePurchase}><h3>Registrar recepción parcial o total</h3><div className="form-grid"><div><label>Depósito de destino</label><select value={activeWarehouse} onChange={e=>setWarehouseId(e.target.value)}>{catalog.data?.warehouses.map(w=><option key={w.id} value={w.id}>{w.name}</option>)}</select></div><div><label>Línea de compra</label><select value={receiptLineId} onChange={e=>setReceiptLineId(e.target.value)}>{purchase.lines.map(l=><option key={l.id} value={l.id}>{l.description} · {l.id}</option>)}</select></div><div><label>Unidades aceptadas</label><input type="number" min="0" step="0.0001" value={acceptedQuantity} onChange={e=>setAcceptedQuantity(e.target.value)}/></div><div><label>Unidades rechazadas</label><input type="number" min="0" step="0.0001" value={rejectedQuantity} onChange={e=>setRejectedQuantity(e.target.value)}/></div><div><label>Remito del proveedor</label><input value={deliveryNote} onChange={e=>setDeliveryNote(e.target.value)}/></div></div><button disabled={busy || !receiptLineId || Number(acceptedQuantity)+Number(rejectedQuantity)<=0}>Confirmar recepción</button></form>}
        </>}
      </div>
    </>}
    {section === "suppliers" && <>
      <div className="data-panel"><h2>Proveedores</h2>{suppliers.data?.map(s=><div className="supplier-row" key={s.id}><div><strong>{s.name}</strong><small>{s.code} · {s.state} · {s.id}</small></div><button className="button-secondary" onClick={()=>{setSupplierId(s.id);void loadAccount(s.id);}}>Ver cuenta</button></div>)}</div>
      {permissions.includes("compras.crear") && <div className="data-panel"><h2>Alta de proveedor</h2><p className="muted">Vinculá un contacto o una organización previamente registrada.</p><form className="customer-form" onSubmit={createSupplier}><div className="form-grid"><div><label>ID de persona (opcional)</label><input value={supplierPersonId} onChange={e=>setSupplierPersonId(e.target.value)}/></div><div><label>ID de organización (opcional)</label><input value={supplierOrgId} onChange={e=>setSupplierOrgId(e.target.value)}/></div><div><label>Código</label><input required value={supplierCode} onChange={e=>setSupplierCode(e.target.value)}/></div></div><button disabled={busy || (!supplierPersonId && !supplierOrgId) || !supplierCode}>Registrar proveedor</button></form></div>}
      <div className="data-panel"><h2>Facturas y cuentas por pagar</h2><button className="button-secondary" onClick={()=>void loadAccount(activeSupplier)} disabled={!activeSupplier}>Consultar saldo del proveedor</button>
        {payables.map(p=><div className="supplier-row" key={p.invoiceId}><div><strong>{p.type} {p.number}</strong><small>Vence: {p.dueDate || "Sin vencimiento"} · Pagado {amount(p.paid,p.currency)} · Saldo {amount(p.balance,p.currency)}</small></div><button className="button-secondary" onClick={()=>setPayInvoiceId(p.invoiceId)}>Seleccionar factura</button></div>)}
        {permissions.includes("compras.crear") && <form className="customer-form" onSubmit={createInvoice}><h3>Registrar factura del proveedor</h3><div className="form-grid"><div><label>Tipo</label><select value={invoiceType} onChange={e=>setInvoiceType(e.target.value)}><option value="FACTURA">Factura</option><option value="TICKET">Ticket</option><option value="NOTA_CREDITO">Nota de crédito</option></select></div><div><label>Número</label><input value={invoiceNumber} onChange={e=>setInvoiceNumber(e.target.value)}/></div><div><label>Neto</label><input type="number" min="0" step="0.01" value={invoiceNet} onChange={e=>setInvoiceNet(e.target.value)}/></div><div><label>Impuestos</label><input type="number" min="0" step="0.01" value={invoiceTax} onChange={e=>setInvoiceTax(e.target.value)}/></div><div><label>Total</label><input type="number" min="0.01" step="0.01" value={invoiceTotal} onChange={e=>setInvoiceTotal(e.target.value)}/></div><div><label>Vencimiento</label><input type="date" value={invoiceDue} onChange={e=>setInvoiceDue(e.target.value)}/></div></div><button disabled={busy || !activeSupplier || Number(invoiceTotal)<=0}>Guardar factura</button></form>}
        <form className="customer-form" onSubmit={requestPayment}><h3>Solicitar pago</h3><div className="form-grid"><div><label>Importe</label><input type="number" min="0.01" step="0.01" value={payAmount} onChange={e=>setPayAmount(e.target.value)}/></div><div><label>Fecha programada</label><input type="date" value={payDate} onChange={e=>setPayDate(e.target.value)}/></div></div><button disabled={busy || !activeSupplier || Number(payAmount)<=0}>Crear solicitud</button></form>
        {paymentId && <div className="payment-actions"><p>Solicitud: <code>{paymentId}</code></p><button className="button-secondary" onClick={()=>void approvePayment()}>Aprobar pago</button><form onSubmit={confirmPayment}><label>Referencia externa del pago</label><input required value={externalPaymentReference} onChange={e=>setExternalPaymentReference(e.target.value)} placeholder="Comprobante bancario / transferencia"/><label>Cuenta de tesorería</label><select value={sourceAccountId} onChange={e=>setSourceAccountId(e.target.value)}>{accounts.data?.map(a=><option key={a.id} value={a.id}>{a.name} · {a.currency}</option>)}</select><button disabled={busy || !sourceAccountId || !externalPaymentReference.trim()}>Confirmar pago</button></form><form onSubmit={applyPayment}><label>Factura seleccionada</label><select value={payInvoiceId} onChange={e=>setPayInvoiceId(e.target.value)}>{payables.map(p=><option key={p.invoiceId} value={p.invoiceId}>{p.type} {p.number} · saldo {amount(p.balance,p.currency)}</option>)}</select><label>Importe a aplicar</label><input type="number" min="0.01" step="0.01" value={applyAmount} onChange={e=>setApplyAmount(e.target.value)}/><button disabled={busy || !payInvoiceId || Number(applyAmount)<=0}>Aplicar pago</button></form></div>}
      </div>
    </>}
    {section === "treasury" && <>
      <div className="data-panel"><h2>Cuentas de tesorería</h2><p className="field-hint">Estas operaciones están restringidas a administradores; el backend vuelve a validar el rol antes de ejecutar cualquier movimiento.</p>{accounts.data?.map(a=><div className="supplier-row" key={a.id}><div><strong>{a.name}</strong><small>{a.code} · {a.type} · {a.currency} · {a.active ? "Activa" : "Inactiva"} · {a.id}</small></div></div>)}</div>
      {permissions.includes("compras.aprobar") && <div className="data-panel"><h2>Registrar cuenta bancaria</h2><form className="customer-form" onSubmit={createBankAccount}><div className="form-grid"><div><label>Código</label><input value={bankCode} onChange={e=>setBankCode(e.target.value)} required/></div><div><label>Nombre</label><input value={bankName} onChange={e=>setBankName(e.target.value)} required/></div><div><label>Moneda</label><select value={bankCurrency} onChange={e=>setBankCurrency(e.target.value)}><option>ARS</option><option>USD</option></select></div></div><button disabled={busy || !branchId}>Crear cuenta bancaria</button></form></div>}
      <div className="data-panel"><h2>Transferencia entre cuentas</h2><form className="customer-form" onSubmit={transfer}><div className="form-grid"><div><label>Cuenta origen</label><select value={sourceAccountId} onChange={e=>setSourceAccountId(e.target.value)}>{accounts.data?.map(a=><option key={a.id} value={a.id}>{a.name} · {a.currency}</option>)}</select></div><div><label>Cuenta destino</label><select value={destinationAccountId} onChange={e=>setDestinationAccountId(e.target.value)}>{accounts.data?.map(a=><option key={a.id} value={a.id}>{a.name} · {a.currency}</option>)}</select></div><div><label>Importe</label><input type="number" min="0.01" step="0.01" value={transferAmount} onChange={e=>setTransferAmount(e.target.value)}/></div></div><button disabled={busy || !sourceAccountId || !destinationAccountId || sourceAccountId===destinationAccountId || Number(transferAmount)<=0}>Transferir</button></form></div>
      <div className="data-panel"><h2>Conciliación bancaria</h2><p className="muted">Cargá los movimientos del extracto. Las coincidencias exactas se emparejan automáticamente; no se cierra si quedan diferencias o renglones pendientes.</p><form className="customer-form" onSubmit={reconcile}><div className="form-grid"><div><label>Cuenta</label><select value={reconciliationAccountId} onChange={e=>setReconciliationAccountId(e.target.value)}>{accounts.data?.map(a=><option key={a.id} value={a.id}>{a.name}</option>)}</select></div><div><label>Desde</label><input type="date" required value={reconStart} onChange={e=>setReconStart(e.target.value)}/></div><div><label>Hasta</label><input type="date" required value={reconEnd} onChange={e=>setReconEnd(e.target.value)}/></div><div><label>Saldo inicial</label><input type="number" step="0.01" value={openingBalance} onChange={e=>setOpeningBalance(e.target.value)}/></div><div><label>Saldo final</label><input type="number" step="0.01" value={closingBalance} onChange={e=>setClosingBalance(e.target.value)}/></div><div className="form-span"><label>Renglones del extracto (JSON)</label><textarea rows={5} value={statementLines} onChange={e=>setStatementLines(e.target.value)}/></div></div><button disabled={busy || !reconciliationAccountId}>Crear conciliación</button></form>
        {reconciliationId && <div className="supplier-row"><strong>Conciliación {reconciliationId}</strong><button className="button-secondary" onClick={()=>void closeReconciliation()} disabled={busy || (reconciliationData?.unmatchedCount ?? 0) > 0}>Intentar cierre</button></div>}
      </div>
    </>}
      {reconciliationData && <div className="data-panel"><div className="sale-summary"><div><small>Estado</small><strong>{reconciliationData.state}</strong></div><div><small>Emparejados</small><strong>{reconciliationData.matchedCount}</strong></div><div><small>Pendientes</small><strong>{reconciliationData.unmatchedCount}</strong></div></div><button className="button-secondary" onClick={()=>void refreshReconciliation()} disabled={busy}>Actualizar conciliación</button><div className="table-scroll"><table className="data-table"><thead><tr><th>Fecha</th><th>Detalle</th><th>Importe</th><th>Sentido</th><th>Estado</th><th>ID</th></tr></thead><tbody>{reconciliationData.lines.map(line=><tr key={line.id}><td>{line.date}</td><td>{line.description || "—"}</td><td>{amount(line.amount, bankCurrency)}</td><td>{line.direction}</td><td>{line.state}</td><td><code>{line.id}</code></td></tr>)}</tbody></table></div></div>}
      {reconciliationId && <div className="data-panel"><h3>Emparejar renglón pendiente</h3><p className="field-hint">Usá los identificadores del detalle del extracto y del movimiento interno. El servidor valida importe, sentido, moneda y consistencia antes de asociarlos.</p><form className="customer-form" onSubmit={matchReconciliationLine}><div className="form-grid"><div><label>Renglón pendiente</label><output><code>{reconciliationDetailId || "No quedan renglones pendientes"}</code></output></div><div><label>Movimiento interno compatible</label><select value={treasuryMovementId} onChange={e=>setTreasuryMovementId(e.target.value)}><option value="">Seleccionar coincidencia exacta…</option>{movementCandidates.map(m=><option key={m.id} value={m.id}>{m.date} · {m.direction} · {amount(m.amount, bankCurrency)} · {m.reference || m.type}</option>)}</select>{movementCandidates.length===0 && <small className="field-hint">No hay movimientos disponibles con coincidencia exacta.</small>}</div></div><button disabled={busy || !reconciliationDetailId || !treasuryMovementId}>Emparejar movimiento</button></form></div>}
    {error && <p className="form-error" role="alert">{error}</p>}{message && <p className="success-note" role="status">{message}</p>}
  </section>;
}
