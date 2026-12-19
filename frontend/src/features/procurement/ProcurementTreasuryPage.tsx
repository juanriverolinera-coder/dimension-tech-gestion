import { publicText } from "../../lib/publicText";
import { QuickFinance } from "../configuration/QuickFinance";
import { QuickStock, QuickAdd } from "../QuickAdd";
import { useEffect, useState, type FormEvent } from "react";
import { useQuery } from "@tanstack/react-query";
import type { Shortage } from "../admin/ShortageReport";
import { ApiError, apiRequest } from "../../api/client";
import { inventoryBranches, inventoryCatalog } from "../inventory/inventoryApi";

type Supplier = { id: string; code: string; name: string; state: string; preferredCurrency: string };
type PurchaseLine = { id: string; productId: string; description: string; ordered: number; received: number; accepted: number; rejected: number; unitCost: number };
type Purchase = { id: string; number: string; supplierId: string; branchId: string; state: string; currency: string; total: number; lines: PurchaseLine[] };
type ApprovedSparePartRequest = { requestId: string; requestNumber: string; orderId: string; orderNumber: string; productId: string; sku: string; productName: string; remainingQuantity: number };
type PendingSparePartRequest = { requestId: string; requestNumber: string; requirementId: string; orderNumber: string; sku: string; productName: string; requestedQuantity: number; reason: string; origin: string; createdAt: string };
type Account = { id: string; branchId: string; code: string; name: string; type: string; currency: string; active: boolean };
type ReconciliationView = { id: string; state: string; difference: number; matchedCount: number; unmatchedCount: number; lines: { id: string; movementId: string | null; date: string; description: string | null; amount: number; direction: string; state: string }[] };
type MovementCandidate = { id: string; reference: string | null; date: string; amount: number; direction: string; type: string };
type Payable = { invoiceId: string; type: string; number: string; dueDate: string; currency: string; total: number; paid: number; credited: number; balance: number };
type SupplierCreditNote = { id: string; supplierId: string; supplierReturnId: string; invoiceId: string; type: string; pointOfSale: number | null; number: string; issueDate: string; currency: string; amount: number; state: string; accountDocumentId: string | null; reversalDocumentId: string | null };
type ReturnableLine = { receiptId: string; receiptNumber: string; receivedAt: string; purchaseOrderId: string; branchId: string; receiptDetailId: string; sku: string; productName: string; rejectedQuantity: number; returnedQuantity: number; remainingQuantity: number };
type SupplierQuarantineCandidate = { inventoryReturnId: string; receiptId: string; receiptNumber: string; branchId: string; productId: string; sku: string; productName: string; quantity: number; state: string; evaluationNotes: string | null };
type SupplierReturn = { id: string; number: string; state: string; reason: string; dispatchNote: string | null; supplierReference: string | null; receiptId: string; lines: { id: string; receiptDetailId: string; inventoryReturnId: string | null; quantity: number; sku: string; productName: string }[] };
const amount = (n: number, currency = "ARS") => new Intl.NumberFormat("es-AR", { style: "currency", currency }).format(n);

export function ProcurementTreasuryPage({ permissions, isAdministrator, onBack, initialSection, allowedSections, shortage }: { shortage?: Shortage; permissions: string[]; isAdministrator: boolean; onBack(): void; initialSection?: "purchases" | "suppliers" | "treasury"; allowedSections?: ("purchases" | "suppliers" | "treasury")[] }) {
  const [section, setSection] = useState<"purchases" | "suppliers" | "treasury">(initialSection ?? "purchases");
  useEffect(() => { if (initialSection) setSection(initialSection); }, [initialSection]);
  useEffect(() => { if (!isAdministrator && section === "treasury") setSection("purchases"); }, [isAdministrator, section]);
  const branches = useQuery({ queryKey: ["inventory-branches"], queryFn: inventoryBranches });
  const [selectedBranchId, setSelectedBranchId] = useState(shortage?.branchId ?? "");
  const branchId = selectedBranchId || branches.data?.[0]?.id || "";
  const catalog = useQuery({ queryKey: ["inventory-catalog", branchId], queryFn: () => inventoryCatalog(branchId), enabled: Boolean(branchId) && (permissions.includes("compras.aprobar") || permissions.includes("compras.crear")) });
  const pendingSparePartRequests = useQuery({
    queryKey: ["pending-spare-part-requests", branchId],
    queryFn: () => apiRequest<PendingSparePartRequest[]>(`/purchase-requests?branchId=${encodeURIComponent(branchId)}`),
    enabled: Boolean(branchId) && permissions.includes("compras.aprobar")
  });
  const approvedSparePartRequests = useQuery({
    queryKey: ["approved-spare-part-requests", branchId],
    queryFn: () => apiRequest<ApprovedSparePartRequest[]>(`/purchase-requests/approved-spare-parts?branchId=${encodeURIComponent(branchId)}`),
    enabled: Boolean(branchId) && permissions.includes("compras.crear")
  });
  const suppliers = useQuery({ queryKey: ["suppliers"], queryFn: () => apiRequest<Supplier[]>("/suppliers") });
  const [supplierId, setSupplierId] = useState("");
  const returnableLines = useQuery({ queryKey: ["supplier-returnable-lines", supplierId || suppliers.data?.[0]?.id], queryFn: () => apiRequest<ReturnableLine[]>(`/suppliers/${supplierId || suppliers.data?.[0]?.id}/returnable-receipt-lines`), enabled: Boolean(supplierId || suppliers.data?.[0]?.id) });
  const supplierReturns = useQuery({ queryKey: ["supplier-returns", supplierId || suppliers.data?.[0]?.id], queryFn: () => apiRequest<SupplierReturn[]>(`/suppliers/${supplierId || suppliers.data?.[0]?.id}/returns`), enabled: Boolean(supplierId || suppliers.data?.[0]?.id) });
  const supplierCreditNotes = useQuery({ queryKey: ["supplier-credit-notes", supplierId || suppliers.data?.[0]?.id], queryFn: () => apiRequest<SupplierCreditNote[]>(`/suppliers/${supplierId || suppliers.data?.[0]?.id}/credit-notes`), enabled: Boolean(supplierId || suppliers.data?.[0]?.id) && permissions.includes("compras.ver") });
  const quarantineCandidates = useQuery({ queryKey: ["supplier-quarantine-candidates", supplierId || suppliers.data?.[0]?.id], queryFn: () => apiRequest<SupplierQuarantineCandidate[]>(`/suppliers/${supplierId || suppliers.data?.[0]?.id}/quarantine-candidates`), enabled: Boolean(supplierId || suppliers.data?.[0]?.id) && permissions.includes("compras.ver") });
  const accounts = useQuery({ queryKey: ["treasury-accounts", branchId], queryFn: () => apiRequest<Account[]>(`/treasury/accounts?branchId=${encodeURIComponent(branchId)}`), enabled: Boolean(branchId) && isAdministrator });
  const [productId, setProductId] = useState(shortage?.productId ?? "");
  const [purchaseRequestId, setPurchaseRequestId] = useState(shortage?.requestId ?? "");
  const [warehouseId, setWarehouseId] = useState(shortage?.warehouseId ?? "");
  const [quantity, setQuantity] = useState(String(shortage?.missing ?? 1));
  const [source, setSource] = useState(shortage);
  const approved = approvedSparePartRequests.data?.find(item => item.requestId === purchaseRequestId);
  const pending = pendingSparePartRequests.data?.find(item => item.requestId === purchaseRequestId);
  const needsApproval = Boolean(purchaseRequestId && !approved);
  const needsReservation = Boolean(source?.orderId && source.available > 0);
  const invalidSelection = needsApproval || needsReservation || Boolean(source && (
    !catalog.data?.products.some(item => item.id === productId) ||
    !branches.data?.some(item => item.id === branchId) ||
    (approved && approved.remainingQuantity < Number(quantity))
  ));
  const [unitCost, setUnitCost] = useState("");
  const [shipping, setShipping] = useState("0");
  const [purchase, setPurchase] = useState<Purchase | null>(null);
  const [search, setSearch] = useState("");
  type Match = { id: string; number: string; supplier: string; state: string };
  const [matches, setMatches] = useState<Match[]>();
  const [receiptLineId, setReceiptLineId] = useState("");
  const [acceptedQuantity, setAcceptedQuantity] = useState("1");
  const [rejectedQuantity, setRejectedQuantity] = useState("0");
  const [deliveryNote, setDeliveryNote] = useState("");

  const [returnLineId, setReturnLineId] = useState("");
  const [returnQuantity, setReturnQuantity] = useState("1");
  const [returnReason, setReturnReason] = useState("");
  const [supplierReturnId, setSupplierReturnId] = useState("");
  const [quarantineReturnItemId, setQuarantineReturnItemId] = useState("");
  const [quarantineReturnReason, setQuarantineReturnReason] = useState("");
  const [returnDispatchNote, setReturnDispatchNote] = useState("");
  const [returnSupplierReference, setReturnSupplierReference] = useState("");
  const [creditInvoiceId, setCreditInvoiceId] = useState("");
  const [creditNoteNumber, setCreditNoteNumber] = useState("");
  const [creditNoteAmount, setCreditNoteAmount] = useState("");
  const [creditNoteDate, setCreditNoteDate] = useState(new Date().toISOString().slice(0, 10));
  const [creditNoteId, setCreditNoteId] = useState("");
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
  const activeProduct = productId ? (catalog.data?.products.some(p => p.id === productId) ? productId : "") : catalog.data?.products[0]?.id || "";
  const activeWarehouse = warehouseId || catalog.data?.warehouses[0]?.id || "";
  const selectedReturnableLine = returnableLines.data?.find(line => line.receiptDetailId === returnLineId);
  const selectedSupplierReturn = supplierReturns.data?.find(item => item.id === supplierReturnId);
  const selectedQuarantineCandidate = quarantineCandidates.data?.find(item => item.inventoryReturnId === quarantineReturnItemId);

  async function run<T>(action: () => Promise<T>, success: string): Promise<T | undefined> {
    setBusy(true); setError(""); setMessage("");
    try { const result = await action(); setMessage(success); return result; }
    catch (e) { setError(e instanceof ApiError ? e.message : "No se pudo completar la operación."); return undefined; }
    finally { setBusy(false); }
  }

  async function createPurchase(e: FormEvent) {
    e.preventDefault();
    if (invalidSelection) return;
    const result = await run(() => apiRequest<Purchase>("/purchases", { method: "POST", body: JSON.stringify({
      supplierId: activeSupplier, branchId, currency: "ARS", shipping: Number(shipping), expectedDelivery: null, notes: null,
      purchaseRequestId: purchaseRequestId || null,
      lines: [{ productId: activeProduct, quantity: Number(quantity), unitCost: Number(unitCost) }]
    }) }), "Orden de compra creada.");
    if (result) {
      setPurchase(result); setSearch(result.number ?? ""); setMatches(undefined); setReceiptLineId(result.lines[0]?.id ?? "");
      setPurchaseRequestId("");
      if (source) {
        setSource(undefined);
        setQuantity("");
        setUnitCost("");
      }
      await approvedSparePartRequests.refetch();
    }
  }
  async function findOrders(e: FormEvent) {
    e.preventDefault();
    const params = new URLSearchParams({ branchId, q: search.trim() });
    setPurchase(null);
    const rows = await run(() => apiRequest<Match[]>(`/purchases?${params}`), "");
    setMatches(rows);
    if (rows?.length === 1) await loadPurchase(rows[0].id);
  }
  async function loadPurchase(purchaseId: string) {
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
  function supplierForm(close?: () => void) {
    return <form className="customer-form" onSubmit={e => void createSupplier(e, close)}>
          <div className="form-grid">
            <label>Nombre / Razón social<input name="name" required maxLength={180} /></label>
            <label>CUIT<input name="cuit" maxLength={16} /></label>
            <label>Teléfono<input name="phone" type="tel" maxLength={32} /></label>
            <label>Correo electrónico<input name="email" type="email" maxLength={254} /></label>
            <label>Dirección<input name="address" maxLength={180} /></label>
            <label>Código interno<input name="code" maxLength={24} placeholder="Automático si se deja vacío" /></label>
          </div>
          <button disabled={busy}>Registrar proveedor</button>
        </form>;
  }
  const quickSupplier = permissions.includes("compras.crear") && <QuickAdd title="Nuevo proveedor">{close =>
    <>{supplierForm(close)}{error && <p role="alert">{error}</p>}</>
  }</QuickAdd>;
  async function createSupplier(e: FormEvent<HTMLFormElement>, close?: () => void) {
    e.preventDefault();
    const form = e.currentTarget;
    const data = Object.fromEntries(new FormData(form));
    const created = await run(() => apiRequest<Supplier>("/suppliers", { method: "POST", body: JSON.stringify(data) }),
      "Proveedor registrado.");
    if (created) {
      form.reset();
      await suppliers.refetch();
      setSupplierId(created.id);
      setReturnLineId(""); setQuarantineReturnItemId(""); setSupplierReturnId(""); setPayables([]);
      close?.();
    }
  }

  async function createSupplierReturn(e: FormEvent) {
    e.preventDefault();
    const selected = returnableLines.data?.find(line => line.receiptDetailId === returnLineId);
    if (!selected || !activeSupplier) return;
    const result = await run(() => apiRequest<SupplierReturn>(`/suppliers/${activeSupplier}/returns`, { method: "POST", body: JSON.stringify({
      receiptId: selected.receiptId, reason: returnReason.trim(), idempotencyKey: crypto.randomUUID(),
      lines: [{ receiptDetailId: selected.receiptDetailId, quantity: Number(returnQuantity), reason: returnReason.trim() }]
    }) }), "Devolución preparada. Todavía no se descontó stock vendible porque las unidades fueron rechazadas al recibir.");
    if (result) {
      setSupplierReturnId(result.id);
      setReturnReason("");
      await returnableLines.refetch();
      await supplierReturns.refetch();
    }
  }
  async function createSupplierReturnFromQuarantine(e: FormEvent) {
    e.preventDefault();
    if (!selectedQuarantineCandidate || !activeSupplier) return;
    const result = await run(() => apiRequest<SupplierReturn>(`/suppliers/${activeSupplier}/returns/quarantine`, {
      method: "POST", body: JSON.stringify({
        receiptId: selectedQuarantineCandidate.receiptId,
        reason: quarantineReturnReason.trim(),
        idempotencyKey: crypto.randomUUID(),
        inventoryReturnIds: [selectedQuarantineCandidate.inventoryReturnId]
      })
    }), "Devolución preparada. El stock sigue bloqueado en cuarentena hasta registrar el despacho.");
    if (result) {
      setSupplierReturnId(result.id);
      setQuarantineReturnReason("");
      setQuarantineReturnItemId("");
      await quarantineCandidates.refetch();
      await supplierReturns.refetch();
    }
  }
  async function dispatchSupplierReturn(e: FormEvent) {
    e.preventDefault(); if (!supplierReturnId) return;
    const result = await run(() => apiRequest<SupplierReturn>(`/suppliers/returns/${supplierReturnId}/dispatch`, {
      method: "POST", body: JSON.stringify({ dispatchNote: returnDispatchNote.trim() })
    }), "Despacho registrado. Las unidades defectuosas fueron descontadas del depósito único de la sucursal al registrar el despacho.");
    if (result) { setReturnDispatchNote(""); await supplierReturns.refetch(); }
  }
  async function confirmSupplierReturn(e: FormEvent) {
    e.preventDefault(); if (!supplierReturnId) return;
    const result = await run(() => apiRequest<SupplierReturn>(`/suppliers/returns/${supplierReturnId}/confirm`, {
      method: "POST", body: JSON.stringify({ supplierReference: returnSupplierReference.trim() })
    }), "Devolución confirmada por el proveedor.");
    if (result) { setReturnSupplierReference(""); await supplierReturns.refetch(); }
  }
  async function createSupplierCreditNote(e: FormEvent) {
    e.preventDefault();
    if (!isAdministrator) return;
    if (!activeSupplier || !selectedSupplierReturn || selectedSupplierReturn.state !== "CONFIRMADA") return;
    const invoice = payables.find(item => item.invoiceId === creditInvoiceId);
    if (!invoice || !creditNoteNumber.trim() || Number(creditNoteAmount) <= 0) return;
    const result = await run(() => apiRequest<SupplierCreditNote>(`/suppliers/${activeSupplier}/returns/${selectedSupplierReturn.id}/credit-notes`, {
      method: "POST", body: JSON.stringify({
        invoiceId: invoice.invoiceId, issueDate: creditNoteDate, pointOfSale: null,
        number: creditNoteNumber.trim(), currency: invoice.currency,
        amount: Number(creditNoteAmount), fileId: null, idempotencyKey: crypto.randomUUID()
      })
    }), "Nota de crédito registrada como pendiente de validación; todavía no modifica el saldo.");
    if (result) {
      setCreditNoteId(result.id); setCreditNoteNumber(""); setCreditNoteAmount("");
      await supplierCreditNotes.refetch();
    }
  }
  async function validateSupplierCreditNote() {
    if (!isAdministrator || !creditNoteId) return;
    const result = await run(() => apiRequest<SupplierCreditNote>(`/suppliers/credit-notes/${creditNoteId}/validate`, { method: "POST" }),
      "Nota de crédito validada y aplicada a la factura vinculada.");
    if (result) {
      setCreditNoteId(result.id);
      await supplierCreditNotes.refetch();
      if (activeSupplier) await loadAccount(activeSupplier);
    }
  }
  async function reverseSupplierCreditNote() {
    if (!isAdministrator || !creditNoteId) return;
    const result = await run(() => apiRequest<SupplierCreditNote>(`/suppliers/credit-notes/${creditNoteId}/reverse`, {
      method: "POST", headers: { "Idempotency-Key": crypto.randomUUID() }
    }), "Nota de crédito reversada. Se conservó el documento original y se creó el débito compensatorio.");
    if (result) {
      setCreditNoteId(result.id);
      await supplierCreditNotes.refetch();
      if (activeSupplier) await loadAccount(activeSupplier);
    }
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
    <div className="workspace-heading"><div><p className="eyebrow">OPERACIÓN · ABASTECIMIENTO Y FINANZAS</p><h1>{allowedSections?.includes("treasury") ? "Bancos y tesorería" : allowedSections ? "Proveedores" : "Compras y tesorería"}</h1><p className="muted">Proveedores, órdenes de compra, recepciones, cuentas por pagar, transferencias y conciliación bancaria.</p>
    {branches.isError && <p className="form-error" role="alert">No se pudieron consultar las sucursales para compras y tesorería.</p>}
    {catalog.isError && <p className="form-error" role="alert">No se pudo cargar el catálogo de productos y depósitos.</p>}
    {suppliers.isError && <p className="form-error" role="alert">No se pudieron consultar los proveedores.</p>}
    {accounts.isError && <p className="form-error" role="alert">No se pudieron consultar las cuentas de tesorería.</p>}
      <div className="form-grid"><div><label>Sucursal de operación</label><select value={branchId} onChange={e => { setSelectedBranchId(e.target.value); setSearch(""); setMatches(undefined); setPurchase(null); setSource(undefined); setPurchaseRequestId(""); setQuantity("1"); setProductId(""); setWarehouseId(""); setReceiptLineId(""); setPayables([]); setPaymentId(""); setPayInvoiceId(""); setSourceAccountId(""); setDestinationAccountId(""); setReconciliationAccountId(""); setReconciliationId(""); setReconciliationData(null); setReconciliationDetailId(""); setTreasuryMovementId(""); setMovementCandidates([]); setMessage(""); setError(""); }} disabled={!branches.data?.length || busy}><option value="">Seleccionar sucursal</option>{branches.data?.map(b => <option key={b.id} value={b.id}>{b.name} · {publicText(b.code)}</option>)}</select></div></div>
    </div><button className="button-secondary" onClick={onBack}>Volver al resumen</button></div>
    {allowedSections?.length !== 1 && <div className="module-tabs">{([
      ["purchases", "Compras y recepción"], ["suppliers", "Proveedores y pagos"], ["treasury", "Tesorería y conciliación"],
    ] as const).filter(([id]) => (id !== "treasury" || isAdministrator) && (!allowedSections || allowedSections.includes(id)))
      .map(([id, label]) => <button key={id} className={section === id ? "tab active" : "tab"} onClick={() => setSection(id)}>{label}</button>)}</div>}
    {section === "purchases" && <>
      {source && <div className="data-panel" role="status">
        <strong>{source.orderNumber ?? "Reposición"} · {publicText(source.sku)} · {source.productName}</strong>
        <p>{source.branch} · {source.warehouse} · A pedir {source.missing}</p>
        {needsReservation && <p>Reservá primero el stock disponible desde la orden y volvé a consultar el faltante.</p>}
        {needsApproval && <p>{pending ? "Aprobá la solicitud de taller antes de crear la orden." :
          "La solicitud aún no está disponible para comprar. Revisá la aprobación y el saldo pendiente."}</p>}
        {approved && approved.remainingQuantity < Number(quantity) && <p>El saldo aprobado cambió. Volvé a consultar los faltantes.</p>}
      </div>}
      {permissions.includes("compras.aprobar") && <div className="data-panel"><div className="data-panel-heading"><strong>Solicitudes de repuestos pendientes</strong><span>{pendingSparePartRequests.data?.length ?? 0}</span></div>
        {pendingSparePartRequests.isPending && <p className="empty-state">Cargando solicitudes pendientes…</p>}
        {pendingSparePartRequests.isError && <p className="form-error">No se pudieron consultar las solicitudes de compra.</p>}
        {(pending ? [pending, ...(pendingSparePartRequests.data?.filter(item => item !== pending) ?? [])] : pendingSparePartRequests.data)?.map(request => <div className="quality-control" key={request.requestId}>
          <div className="data-panel-heading"><strong>{request.requestNumber} · {request.orderNumber}</strong><span className="status-pill">PENDIENTE</span></div>
          <p><strong>{request.productName} · {publicText(request.sku)}</strong> · Cantidad: {request.requestedQuantity}</p>
          <p className="muted">Origen: {request.origin} · {request.reason}</p>
          <div className="operation-actions">
            <button type="button" disabled={busy} onClick={() => void run(async () => {
              const result = await apiRequest(`/spare-parts/${request.requirementId}/purchase-decision`, { method: "POST", body: JSON.stringify({ approved: true, reason: null }) });
              await Promise.all([pendingSparePartRequests.refetch(), approvedSparePartRequests.refetch()]);
              return result;
            }, "Solicitud de repuesto aprobada. La orden de compra todavía requiere su propia aprobación.")}>Aprobar solicitud</button>
            <button type="button" className="button-secondary" disabled={busy} onClick={() => {
              const reason = window.prompt("Motivo del rechazo");
              if (reason?.trim()) void run(async () => {
                const result = await apiRequest(`/spare-parts/${request.requirementId}/purchase-decision`, { method: "POST", body: JSON.stringify({ approved: false, reason: reason.trim() }) });
                await pendingSparePartRequests.refetch();
                return result;
              }, "Solicitud rechazada y motivo registrado.");
            }}>Rechazar</button>
          </div>
        </div>)}
      </div>}
      {permissions.includes("compras.crear") && <div className="data-panel">
        <h2>Nueva orden de compra</h2>
        <form className="customer-form" onSubmit={createPurchase}>
          <div className="form-grid">
            <label>Solicitud de repuesto aprobada (opcional)
              <select aria-label="Solicitud de repuesto" value={purchaseRequestId} onChange={event => {
                const id = event.target.value;
                const request = approvedSparePartRequests.data?.find(item => item.requestId === id);
                setSource(undefined);
                setWarehouseId("");
                setPurchaseRequestId(id);
                setProductId(request?.productId ?? "");
                setQuantity(String(request?.remainingQuantity ?? 1));
              }}>
                <option value="">Compra general / sin solicitud</option>
                {needsApproval && <option disabled value={purchaseRequestId}>{source?.orderNumber} · Sin aprobación disponible</option>}
                {approvedSparePartRequests.data?.map(request => <option key={request.requestId} value={request.requestId}>
                  {request.requestNumber} · {request.orderNumber} · {request.productName} · faltan {request.remainingQuantity}
                </option>)}
              </select>
            </label>
            <label>Proveedor
              <select value={activeSupplier} onChange={e => setSupplierId(e.target.value)}>
                {suppliers.data?.map(s => <option key={s.id} value={s.id}>{s.name}</option>)}
              </select>
            </label>
            {quickSupplier}
            <label>Producto
              <select aria-label="Producto a comprar" value={activeProduct} disabled={Boolean(purchaseRequestId)}
                onChange={e => { setSource(undefined); setProductId(e.target.value); }}>
                {catalog.data?.products.map(p => <option key={p.id} value={p.id}>{publicText(p.sku)} · {p.name}</option>)}
              </select>
            </label>
            {!purchaseRequestId && <QuickStock branch={branchId} select={id => { setSource(undefined); setProductId(id); }} />}
            <label>Cantidad
              <input type="number" min="0.0001" step="0.0001" aria-label="Cantidad a comprar" value={quantity}
                disabled={Boolean(purchaseRequestId)} onChange={e => setQuantity(e.target.value)} />
            </label>
            <label>Costo unitario ARS
              <input type="number" min="0" step="0.01" value={unitCost} required={Boolean(source)} onChange={e => setUnitCost(e.target.value)} />
            </label>
            <label>Flete
              <input type="number" min="0" step="0.01" value={shipping} onChange={e => setShipping(e.target.value)} />
            </label>
          </div>
          <button disabled={busy || invalidSelection || !activeSupplier || !branchId || !activeProduct ||
            Number(quantity) <= 0 || Number(unitCost) < 0}>Crear orden</button>
        </form>
      </div>}
      <div className="data-panel"><h2>Orden y recepción</h2><form className="search-controls" onSubmit={findOrders}>
        <input value={search} onChange={e => { setSearch(e.target.value); setMatches(undefined); }}
          placeholder="OC-… o proveedor" aria-label="Número de orden o proveedor" required />
        <button disabled={busy || !branchId || !search.trim()}>Consultar</button>
      </form>
      {matches?.length === 0 && <p>No se encontraron órdenes en esta sucursal.</p>}
      {matches && matches.length > 1 && matches.map(row => <button type="button" className="button-secondary"
        key={row.id} disabled={busy} onClick={() => void loadPurchase(row.id)}>
        {row.number} · {row.supplier} · {row.state}
      </button>)}
        {purchase && <><div className="sale-summary"><div><small>Orden</small><strong>{purchase.number}</strong></div><div><small>Estado</small><strong>{purchase.state}</strong></div><div><small>Total</small><strong>{amount(purchase.total,purchase.currency)}</strong></div></div><div className="table-scroll"><table className="data-table"><thead><tr><th>Producto</th><th>Solicitado</th><th>Recibido</th></tr></thead><tbody>{purchase.lines.map(line=><tr key={line.id}><td>{line.description}</td><td>{line.ordered}</td><td>{line.received}</td></tr>)}</tbody></table></div>
          {purchase.state !== "RECIBIDA" && permissions.includes("compras.aprobar") && <button onClick={()=>void approvePurchase()} disabled={busy}>Aprobar orden</button>}
          {permissions.includes("compras.recibir") && <form className="customer-form" onSubmit={receivePurchase}><h3>Registrar recepción parcial o total</h3><div className="form-grid"><div><label>Depósito de destino</label><select value={activeWarehouse} onChange={e=>setWarehouseId(e.target.value)}>{catalog.data?.warehouses.map(w=><option key={w.id} value={w.id}>{w.name}</option>)}</select></div><div><label>Línea de compra</label><select value={receiptLineId} onChange={e=>setReceiptLineId(e.target.value)}>{purchase.lines.map(l=><option key={l.id} value={l.id}>{l.description}</option>)}</select></div><div><label>Unidades aceptadas</label><input type="number" min="0" step="0.0001" value={acceptedQuantity} onChange={e=>setAcceptedQuantity(e.target.value)}/></div><div><label>Unidades rechazadas</label><input type="number" min="0" step="0.0001" value={rejectedQuantity} onChange={e=>setRejectedQuantity(e.target.value)}/></div><div><label>Remito del proveedor</label><input value={deliveryNote} onChange={e=>setDeliveryNote(e.target.value)}/></div></div><button disabled={busy || !receiptLineId || Number(acceptedQuantity)+Number(rejectedQuantity)<=0}>Confirmar recepción</button></form>}
        </>}
      </div>
    </>}
    {section === "suppliers" && <>
      <div className="data-panel"><h2>Proveedores</h2>{suppliers.data?.map(s=><div className="supplier-row" key={s.id}><div><strong>{s.name}</strong><small>{s.state}</small></div><button className="button-secondary" onClick={()=>{setSupplierId(s.id);void loadAccount(s.id);}}>Ver cuenta</button></div>)}</div>
      {permissions.includes("compras.crear") && <div className="data-panel"><h2>Alta de proveedor</h2>
        {supplierForm()}
      </div>}
      {permissions.includes("compras.ver") && <div className="data-panel"><h2>Devoluciones a proveedores</h2>
        <p className="muted">Solo se ofrecen unidades rechazadas en una recepción confirmada y todavía no devueltas. Estas unidades nunca ingresaron al stock vendible.</p>
        {permissions.includes("compras.recibir") && <form className="customer-form" onSubmit={createSupplierReturnFromQuarantine}>
          <h3>Preparar devolución de productos que fallaron después de ingresar al stock</h3>
          <p className="muted">Solo aparecen unidades defectuosas de proveedor en cuarentena vinculadas a una recepción confirmada. No requieren evaluación. Al preparar el documento no se modifica el stock; el descuento se realiza al registrar el despacho.</p>
          <div className="form-grid">
            <div><label>Proveedor</label><select value={activeSupplier} onChange={e=>{setSupplierId(e.target.value);setQuarantineReturnItemId("");setSupplierReturnId("");}}>{suppliers.data?.map(s=><option key={s.id} value={s.id}>{s.name}</option>)}</select>{quickSupplier}</div>
            <div><label>Unidad defectuosa en cuarentena</label><select value={quarantineReturnItemId} onChange={e=>setQuarantineReturnItemId(e.target.value)}>
              <option value="">Seleccionar unidad en cuarentena</option>
              {quarantineCandidates.data?.map(item=><option key={item.inventoryReturnId} value={item.inventoryReturnId}>{item.receiptNumber} · {publicText(item.sku)} · {item.productName} · {item.quantity} · {item.evaluationNotes ?? "Sin nota de procedencia"}</option>)}
            </select></div>
            <div><label>Motivo de devolución al proveedor</label><input value={quarantineReturnReason} onChange={e=>setQuarantineReturnReason(e.target.value)} placeholder="Ej.: falla confirmada en garantía"/></div>
          </div>
          <button disabled={busy || !selectedQuarantineCandidate || !quarantineReturnReason.trim()}>Preparar devolución desde cuarentena</button>
        </form>}
        {permissions.includes("compras.recibir") && <form className="customer-form" onSubmit={createSupplierReturn}>
          <h3>Preparar devolución</h3>
          <div className="form-grid">
            <div><label>Proveedor</label><select value={activeSupplier} onChange={e=>{setSupplierId(e.target.value);setReturnLineId("");setQuarantineReturnItemId("");setSupplierReturnId("");}}>{suppliers.data?.map(s=><option key={s.id} value={s.id}>{s.name}</option>)}</select>{quickSupplier}</div>
            <div><label>Renglón rechazado de recepción</label><select value={returnLineId} onChange={e=>setReturnLineId(e.target.value)}><option value="">Seleccionar unidad rechazada</option>{returnableLines.data?.map(line=><option key={line.receiptDetailId} value={line.receiptDetailId}>{line.receiptNumber} · {publicText(line.sku)} · {line.productName} · Disponible {line.remainingQuantity}</option>)}</select></div>
            <div><label>Cantidad a devolver</label><input type="number" min="0.0001" max={selectedReturnableLine?.remainingQuantity} step="0.0001" value={returnQuantity} onChange={e=>setReturnQuantity(e.target.value)}/></div>
            <div><label>Motivo</label><input value={returnReason} onChange={e=>setReturnReason(e.target.value)} placeholder="Ej.: producto dañado al recibir"/></div>
          </div>
          <button disabled={busy || !activeSupplier || !returnLineId || Number(returnQuantity)<=0 || Number(returnQuantity)>(selectedReturnableLine?.remainingQuantity ?? 0) || !returnReason.trim()}>Preparar devolución</button>
        </form>}
        {supplierReturns.data?.map(item=><div className="supplier-row" key={item.id}>
          <div><strong>{item.number} · {item.state}</strong><small>{item.reason} · {item.lines.map(line=>`${publicText(line.sku)} × ${line.quantity}`).join(", ")}</small></div>
          <button className="button-secondary" onClick={()=>setSupplierReturnId(item.id)}>Gestionar</button>
        </div>)}
        {selectedSupplierReturn && <div className="payment-actions"><p>Devolución seleccionada: <strong>{selectedSupplierReturn.number} · {selectedSupplierReturn.state}</strong></p>
          {isAdministrator && selectedSupplierReturn.state === "PREPARADA" && <form onSubmit={dispatchSupplierReturn}><label>Remito de salida / transporte</label><input value={returnDispatchNote} onChange={e=>setReturnDispatchNote(e.target.value)} placeholder="Número de remito o constancia de despacho"/><button disabled={busy || !returnDispatchNote.trim()}>Registrar despacho</button></form>}
          {isAdministrator && selectedSupplierReturn.state === "ENVIADA" && <form onSubmit={confirmSupplierReturn}><label>Constancia o referencia de recepción del proveedor</label><input value={returnSupplierReference} onChange={e=>setReturnSupplierReference(e.target.value)} placeholder="Acuse, nota de crédito o constancia"/><button disabled={busy || !returnSupplierReference.trim()}>Confirmar recepción del proveedor</button></form>}
          {isAdministrator && selectedSupplierReturn.state === "CONFIRMADA" && <form className="customer-form" onSubmit={createSupplierCreditNote}>
            <h3>Registrar nota de crédito del proveedor</h3>
            <p className="muted">Solo se registra cuando la devolución fue confirmada. La nota queda pendiente y no reduce la deuda hasta su validación administrativa.</p>
            <div className="form-grid">
              <div><label>Factura a acreditar</label><select value={creditInvoiceId || payables.find(p=>p.balance>0)?.invoiceId || ""} onChange={e=>setCreditInvoiceId(e.target.value)}>{payables.filter(p=>p.balance>0).map(p=><option key={p.invoiceId} value={p.invoiceId}>{p.type} {p.number} · pendiente {amount(p.balance,p.currency)}</option>)}</select></div>
              <div><label>Número de nota de crédito</label><input required value={creditNoteNumber} onChange={e=>setCreditNoteNumber(e.target.value)} maxLength={32}/></div>
              <div><label>Fecha de emisión</label><input type="date" required value={creditNoteDate} onChange={e=>setCreditNoteDate(e.target.value)}/></div>
              <div><label>Importe</label><input type="number" min="0.01" step="0.01" required value={creditNoteAmount} onChange={e=>setCreditNoteAmount(e.target.value)}/></div>
            </div>
            <button disabled={busy || !payables.some(p=>p.invoiceId===(creditInvoiceId || payables.find(x=>x.balance>0)?.invoiceId) && p.balance>0) || !creditNoteNumber.trim() || Number(creditNoteAmount)<=0}>Registrar nota pendiente</button>
          </form>}
          {creditNoteId && isAdministrator && supplierCreditNotes.data?.some(note=>note.id===creditNoteId && note.state==="PENDIENTE") && <div className="payment-actions"><p>Nota de crédito seleccionada: {supplierCreditNotes.data?.find(n => n.id === creditNoteId)?.number}</p><button className="button-secondary" onClick={()=>void validateSupplierCreditNote()} disabled={busy}>Validar y aplicar a la factura</button></div>}
          {supplierCreditNotes.data?.map(note=><div className="supplier-row" key={note.id}><div><strong>NC {note.number} · {note.state}</strong><small>{amount(note.amount,note.currency)} · devolución {supplierReturns.data?.find(r => r.id === note.supplierReturnId)?.number ?? "registrada"} · factura {payables.find(i => i.invoiceId === note.invoiceId)?.number ?? "registrada"}</small></div><button className="button-secondary" onClick={()=>setCreditNoteId(note.id)}>Seleccionar</button></div>)}
          {creditNoteId && isAdministrator && supplierCreditNotes.data?.some(note=>note.id===creditNoteId && note.state==="VALIDADA") && <div className="payment-actions"><p>La reversión recuperará el importe de la nota en la deuda de la factura. Se conservará el crédito original y se creará un débito relacionado.</p><button className="button-secondary" onClick={()=>void reverseSupplierCreditNote()} disabled={busy}>Reversar nota de crédito validada</button></div>}
        </div>}
      </div>}
            <div className="data-panel"><h2>Facturas y cuentas por pagar</h2><button className="button-secondary" onClick={()=>void loadAccount(activeSupplier)} disabled={!activeSupplier}>Consultar saldo del proveedor</button>
        {payables.map(p=><div className="supplier-row" key={p.invoiceId}><div><strong>{p.type} {p.number}</strong><small>Vence: {p.dueDate || "Sin vencimiento"} · Pagado {amount(p.paid,p.currency)} · Créditos {amount(p.credited,p.currency)} · Saldo {amount(p.balance,p.currency)}</small></div><button className="button-secondary" onClick={()=>setPayInvoiceId(p.invoiceId)}>Seleccionar factura</button></div>)}
        {permissions.includes("compras.crear") && <form className="customer-form" onSubmit={createInvoice}><h3>Registrar factura del proveedor</h3><div className="form-grid"><div><label>Tipo</label><select value={invoiceType} onChange={e=>setInvoiceType(e.target.value)}><option value="FACTURA">Factura</option><option value="TICKET">Ticket</option><option value="NOTA_CREDITO">Nota de crédito</option></select></div><div><label>Número</label><input value={invoiceNumber} onChange={e=>setInvoiceNumber(e.target.value)}/></div><div><label>Neto</label><input type="number" min="0" step="0.01" value={invoiceNet} onChange={e=>setInvoiceNet(e.target.value)}/></div><div><label>Impuestos</label><input type="number" min="0" step="0.01" value={invoiceTax} onChange={e=>setInvoiceTax(e.target.value)}/></div><div><label>Total</label><input type="number" min="0.01" step="0.01" value={invoiceTotal} onChange={e=>setInvoiceTotal(e.target.value)}/></div><div><label>Vencimiento</label><input type="date" value={invoiceDue} onChange={e=>setInvoiceDue(e.target.value)}/></div></div><button disabled={busy || !activeSupplier || Number(invoiceTotal)<=0}>Guardar factura</button></form>}
        <form className="customer-form" onSubmit={requestPayment}><h3>Solicitar pago</h3><div className="form-grid"><div><label>Importe</label><input type="number" min="0.01" step="0.01" value={payAmount} onChange={e=>setPayAmount(e.target.value)}/></div><div><label>Fecha programada</label><input type="date" value={payDate} onChange={e=>setPayDate(e.target.value)}/></div></div><button disabled={busy || !activeSupplier || Number(payAmount)<=0}>Crear solicitud</button></form>
        {paymentId && <div className="payment-actions"><p>Solicitud de pago seleccionada</p>{isAdministrator && <><button className="button-secondary" onClick={()=>void approvePayment()}>Aprobar pago</button><form onSubmit={confirmPayment}><label>Referencia externa del pago</label><input required value={externalPaymentReference} onChange={e=>setExternalPaymentReference(e.target.value)} placeholder="Comprobante bancario / transferencia"/><label>Cuenta de tesorería</label><select value={sourceAccountId} onChange={e=>setSourceAccountId(e.target.value)}>{accounts.data?.map(a=><option key={a.id} value={a.id}>{a.name} · {a.currency}</option>)}</select><QuickFinance branch={branchId} kind="account" currency={bankCurrency} select={setSourceAccountId} /><button disabled={busy || !sourceAccountId || !externalPaymentReference.trim()}>Confirmar pago</button></form><form onSubmit={applyPayment}><label>Factura seleccionada</label><select value={payInvoiceId} onChange={e=>setPayInvoiceId(e.target.value)}>{payables.map(p=><option key={p.invoiceId} value={p.invoiceId}>{p.type} {p.number} · saldo {amount(p.balance,p.currency)}</option>)}</select><label>Importe a aplicar</label><input type="number" min="0.01" step="0.01" value={applyAmount} onChange={e=>setApplyAmount(e.target.value)}/><button disabled={busy || !payInvoiceId || Number(applyAmount)<=0}>Aplicar pago</button></form></>}</div>}
      </div>
    </>}
    {section === "treasury" && isAdministrator && <>
      <div className="data-panel"><h2>Cuentas de tesorería</h2><p className="field-hint">Estas operaciones están restringidas a administradores; el backend vuelve a validar el rol antes de ejecutar cualquier movimiento.</p>{accounts.data?.map(a=><div className="supplier-row" key={a.id}><div><strong>{a.name}</strong><small>{publicText(a.code)} · {a.type} · {a.currency} · {a.active ? "Activa" : "Inactiva"}</small></div></div>)}</div>
      {isAdministrator && <div className="data-panel"><h2>Registrar cuenta bancaria</h2><form className="customer-form" onSubmit={createBankAccount}><div className="form-grid"><div><label>Código</label><input value={bankCode} onChange={e=>setBankCode(e.target.value)} required/></div><div><label>Nombre</label><input value={bankName} onChange={e=>setBankName(e.target.value)} required/></div><div><label>Moneda</label><select value={bankCurrency} onChange={e=>setBankCurrency(e.target.value)}><option>ARS</option><option>USD</option></select></div></div><button disabled={busy || !branchId}>Crear cuenta bancaria</button></form></div>}
      <div className="data-panel"><h2>Transferencia entre cuentas</h2><form className="customer-form" onSubmit={transfer}><div className="form-grid"><div><label>Cuenta origen</label><select value={sourceAccountId} onChange={e=>setSourceAccountId(e.target.value)}>{accounts.data?.map(a=><option key={a.id} value={a.id}>{a.name} · {a.currency}</option>)}</select><QuickFinance branch={branchId} kind="account" currency={bankCurrency} select={setSourceAccountId} /></div><div><label>Cuenta destino</label><select value={destinationAccountId} onChange={e=>setDestinationAccountId(e.target.value)}>{accounts.data?.map(a=><option key={a.id} value={a.id}>{a.name} · {a.currency}</option>)}</select><QuickFinance branch={branchId} kind="account" currency={bankCurrency} select={setDestinationAccountId} /></div><div><label>Importe</label><input type="number" min="0.01" step="0.01" value={transferAmount} onChange={e=>setTransferAmount(e.target.value)}/></div></div><button disabled={busy || !sourceAccountId || !destinationAccountId || sourceAccountId===destinationAccountId || Number(transferAmount)<=0}>Transferir</button></form></div>
      <div className="data-panel"><h2>Conciliación bancaria</h2><p className="muted">Cargá los movimientos del extracto. Las coincidencias exactas se emparejan automáticamente; no se cierra si quedan diferencias o renglones pendientes.</p><form className="customer-form" onSubmit={reconcile}><div className="form-grid"><div><label>Cuenta</label><select value={reconciliationAccountId} onChange={e=>setReconciliationAccountId(e.target.value)}>{accounts.data?.map(a=><option key={a.id} value={a.id}>{a.name}</option>)}</select><QuickFinance branch={branchId} kind="account" currency={bankCurrency} select={setReconciliationAccountId} /></div><div><label>Desde</label><input type="date" required value={reconStart} onChange={e=>setReconStart(e.target.value)}/></div><div><label>Hasta</label><input type="date" required value={reconEnd} onChange={e=>setReconEnd(e.target.value)}/></div><div><label>Saldo inicial</label><input type="number" step="0.01" value={openingBalance} onChange={e=>setOpeningBalance(e.target.value)}/></div><div><label>Saldo final</label><input type="number" step="0.01" value={closingBalance} onChange={e=>setClosingBalance(e.target.value)}/></div><div className="form-span"><label>Renglones del extracto (JSON)</label><textarea rows={5} value={statementLines} onChange={e=>setStatementLines(e.target.value)}/></div></div><button disabled={busy || !reconciliationAccountId}>Crear conciliación</button></form>
        {reconciliationId && <div className="supplier-row"><strong>Conciliación bancaria</strong><button className="button-secondary" onClick={()=>void closeReconciliation()} disabled={busy || (reconciliationData?.unmatchedCount ?? 0) > 0}>Intentar cierre</button></div>}
      </div>
    </>}
      {reconciliationData && <div className="data-panel"><div className="sale-summary"><div><small>Estado</small><strong>{reconciliationData.state}</strong></div><div><small>Emparejados</small><strong>{reconciliationData.matchedCount}</strong></div><div><small>Pendientes</small><strong>{reconciliationData.unmatchedCount}</strong></div></div><button className="button-secondary" onClick={()=>void refreshReconciliation()} disabled={busy}>Actualizar conciliación</button><div className="table-scroll"><table className="data-table"><thead><tr><th>Fecha</th><th>Detalle</th><th>Importe</th><th>Sentido</th><th>Estado</th></tr></thead><tbody>{reconciliationData.lines.map(line=><tr key={line.id}><td>{line.date}</td><td>{line.description || "—"}</td><td>{amount(line.amount, bankCurrency)}</td><td>{line.direction}</td><td>{line.state}</td></tr>)}</tbody></table></div></div>}
      {reconciliationId && <div className="data-panel"><h3>Emparejar renglón pendiente</h3><p className="field-hint">Elegí el movimiento que corresponde al extracto. El servidor valida importe, sentido, moneda y consistencia antes de asociarlos.</p><form className="customer-form" onSubmit={matchReconciliationLine}><div className="form-grid"><div><label>Renglón pendiente</label><output><code>{reconciliationData?.lines.find(l => l.id === reconciliationDetailId)?.description || (reconciliationDetailId ? "Movimiento sin descripción" : "No quedan renglones pendientes")}</code></output></div><div><label>Movimiento interno compatible</label><select value={treasuryMovementId} onChange={e=>setTreasuryMovementId(e.target.value)}><option value="">Seleccionar coincidencia exacta…</option>{movementCandidates.map(m=><option key={m.id} value={m.id}>{m.date} · {m.direction} · {amount(m.amount, bankCurrency)} · {publicText(m.reference || m.type)}</option>)}</select>{movementCandidates.length===0 && <small className="field-hint">No hay movimientos disponibles con coincidencia exacta.</small>}</div></div><button disabled={busy || !reconciliationDetailId || !treasuryMovementId}>Emparejar movimiento</button></form></div>}
    {error && <p className="form-error" role="alert">{error}</p>}{message && <p className="success-note" role="status">{message}</p>}
  </section>;
}
