import { publicText } from "../../lib/publicText";
import { QuickFinance } from "../configuration/QuickFinance";
import { QuickAdd, QuickStock } from "../QuickAdd";
import { QuickCustomer } from "../customers/QuickCustomer";
import { usePaymentVerification, type DestinationAccount } from "./usePaymentVerification";
import { cashBoxLabels, cashSessionLabel } from "../cash/cashLabels";
import type { InvoiceType } from "./SaleInvoiceForm";
import { SaleTicketDialog, TodaySales } from "./SaleTicket";
import { PrintableDocument } from "../branding/Branding";
import { useEffect, useState, type FormEvent } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, apiRequest } from "../../api/client";
import { clearIdempotencyKey, getIdempotencyKey } from "../../lib/idempotency";
import { listCustomers, type Customer } from "../customers/customerApi";
import { inventoryBranches, inventoryCatalog } from "../inventory/inventoryApi";

type SaleLine = { id: string; productId: string; description: string; sku: string; quantity: number; price: number; subtotal: number };
type Sale = { id: string; number: string; state: string; total: number; currency: string; lines: SaleLine[] };
type PointPaymentStart = { diagnostic?: string; saleId: string; operationId: string; externalReference: string; providerOrderId: string | null; amount: number; currency: string; state: string };
type PointPaymentStatus = { diagnostic?: string; operationId: string; saleId: string; saleNumber: string; saleState: string; state: string; providerOrderId: string | null; amount: number; currency: string; updatedAt: string };
type CustomerCredit = { id: string; documentNumber: string; issueDate: string; originalAmount: number; netApplied: number; availableAmount: number; currency: string };
type CashSession = { id: string; number?: string; boxId: string; posId: string; state: string; initialFund: number; currency: string; theoreticalCash: number };
type CashCatalog = {
  pointTerminals?: { boxId: string; terminalId: string; paymentMethodId: string | null }[];
  qrAccounts?: DestinationAccount[];
  transferAccounts?: DestinationAccount[];
  branchId: string;
  boxes: { id: string; code: string; name: string; currency: string; state: string }[];
  positions: { id: string; boxId: string; code: string; name: string }[];
  paymentMethods: { id: string; code: string; name: string; provider: string | null; requiresConfirmation: boolean; affectsPhysicalCash: boolean }[];
  openSessions: { id: string; number?: string; boxId: string; posId: string; boxCode: string; posCode: string; currency: string }[];
};

function isExternalPaymentMethod(method: { code: string; provider?: string | null; requiresConfirmation: boolean }): boolean {
  return method.requiresConfirmation || /MERCADO_PAGO|MERCADOPAGO|POINT/i.test(`${method.provider ?? ""} ${method.code}`);
}

type PaymentCountInput = { paymentMethodId: string; amount: number };

const money = (value: number, currency = "ARS") => new Intl.NumberFormat("es-AR", { style: "currency", currency }).format(value);

export function SalesCashPage({ permissions, onBack, initialSection, cashOnly = false }: { cashOnly?: boolean; permissions: string[]; onBack(): void; initialSection?: "sales" | "cash" }) {
  const queryClient = useQueryClient();
  const [ticketId, setTicketId] = useState("");
  const [invoiceType, setInvoiceType] = useState<InvoiceType | "TICKET">("TICKET");
  const [invoiceSelections, setInvoiceSelections] = useState<Record<string, InvoiceType>>({});
  const [saleError, setSaleError] = useState("");
  const canViewSales = !cashOnly && (permissions.includes("ventas.ver") || permissions.includes("ventas.crear"));
  const canViewCash = permissions.includes("caja.ver");
  const [section, setSection] = useState<"sales" | "cash">(initialSection ?? (canViewSales ? "sales" : "cash"));
  useEffect(() => { if (initialSection) setSection(initialSection); }, [initialSection]);
  const branchQuery = useQuery({ queryKey: ["inventory-branches"], queryFn: inventoryBranches });
  const [selectedBranchId, setSelectedBranchId] = useState("");
  const branchId = selectedBranchId || branchQuery.data?.[0]?.id || "";
  const invoiceAvailability = useQuery({
    queryKey: ["sale-invoice-availability", branchId],
    queryFn: () => apiRequest<{ enabled: boolean; environment?: string }>(`/sales/invoice-availability?branchId=${encodeURIComponent(branchId)}`),
    enabled: Boolean(branchId) && canViewSales && invoiceType !== "TICKET" && permissions.includes("ventas.crear"),
    retry: false
  });
  const catalog = useQuery({ queryKey: ["inventory-catalog", branchId], queryFn: () => inventoryCatalog(branchId), enabled: Boolean(branchId) && canViewSales });
  const customerQuery = useQuery({ queryKey: ["customers-for-sales"], queryFn: () => listCustomers(""), enabled: canViewSales });
  const cashCatalog = useQuery({ queryKey: ["cash-catalog", branchId], queryFn: () => apiRequest<CashCatalog>(`/cash/catalog?branchId=${encodeURIComponent(branchId)}`), enabled: Boolean(branchId) && (permissions.includes("caja.ver") || canViewSales) });
  const [customerId, setCustomerId] = useState("");
  const [createdCustomers, setCreatedCustomers] = useState<Customer[]>([]);
  const customerOptions = [...createdCustomers, ...(customerQuery.data ?? []).filter(c => !createdCustomers.some(newCustomer => newCustomer.id === c.id))];
  const [warehouseId, setWarehouseId] = useState("");
  const [productId, setProductId] = useState("");
  const [quantity, setQuantity] = useState("1");
  const [cartLines, setCartLines] = useState<{ productId: string; quantity: number }[]>([]);
  const [selectedCashSessionId, setCashSessionId] = useState("");
  const [paymentMethodId, setPaymentMethodId] = useState("");
  const [paymentAmount, setPaymentAmount] = useState("");
  const [creditDocumentId, setCreditDocumentId] = useState("");
  const [creditAmount, setCreditAmount] = useState("");
  const [additionalMethodId, setAdditionalMethodId] = useState("");
  const [additionalAmount, setAdditionalAmount] = useState("");
  const [additionalPayments, setAdditionalPayments] = useState<{ paymentMethodId: string; amount: number }[]>([]);
  const [sale, setSale] = useState<Sale | null>(null);
  const [saleLookupId, setSaleLookupId] = useState("");
  const [refundDetailId, setRefundDetailId] = useState("");
  const [refundQty, setRefundQty] = useState("1");
  const [refundReason, setRefundReason] = useState("");
  const [refundType, setRefundType] = useState("MISMO_MEDIO");
  const [exchangePaymentMethodId, setExchangePaymentMethodId] = useState("");
  const [exchangeDifference, setExchangeDifference] = useState("");
  const [paymentCounts, setPaymentCounts] = useState<Record<string, string>>({});
  const [replacementProductId, setReplacementProductId] = useState("");
  const [replacementQty, setReplacementQty] = useState("1");
  const [boxId, setBoxId] = useState("");
  const [posId, setPosId] = useState("");
  const [initialFund, setInitialFund] = useState("0");
  const [session, setSession] = useState<CashSession | null>(null);
  const [movementAmount, setMovementAmount] = useState("");
  const [movementDirection, setMovementDirection] = useState("entrada");
  const [movementReason, setMovementReason] = useState("");
  const [countedCash, setCountedCash] = useState("");
  const [differenceReason, setDifferenceReason] = useState("");
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [pointFailure, setPointFailure] = useState<{ id: string; reason: string } | null>(null);
  const [pointOperationId, setPointOperationId] = useState("");
  const [pointIdempotencyKey, setPointIdempotencyKey] = useState(() => crypto.randomUUID());
  const [pointCancelIdempotencyKey, setPointCancelIdempotencyKey] = useState(() => crypto.randomUUID());
  const [pointLookupId, setPointLookupId] = useState("");
  const pointPaymentQuery = useQuery({
    queryKey: ["point-payment-status", pointOperationId],
    queryFn: () => apiRequest<PointPaymentStatus>(`/point-payments/${encodeURIComponent(pointOperationId)}`),
    enabled: Boolean(pointOperationId),
    refetchInterval: query => ["CONFIRMADA", "RECHAZADA", "CANCELADA"].includes(query.state.data?.state ?? "") ? false : 2500
  });
  useEffect(() => {
    if (pointPaymentQuery.data?.state === "CONFIRMADA") {
      void apiRequest<Sale>(`/sales/${pointPaymentQuery.data.saleId}`)
        .then(confirmedSale => { setSale(confirmedSale); setSaleLookupId(confirmedSale.number); })
        .catch(reason => setSaleError(reason instanceof Error ? reason.message : "El cobro se confirmó, pero no se pudo actualizar la venta."));
    }
  }, [pointPaymentQuery.data?.state, pointPaymentQuery.data?.saleId]);
  useEffect(() => {
    if (pointPaymentQuery.data?.state === "CONFIRMADA") {
      resetSaleDraft();
      setTicketId(pointPaymentQuery.data.saleId);
      void queryClient.invalidateQueries({ queryKey: ["today-sales", branchId] });
    }
  }, [pointPaymentQuery.data?.state, pointPaymentQuery.data?.saleId, branchId, queryClient]);
  useEffect(() => {
    if (["CONFIRMADA", "RECHAZADA", "CANCELADA"].includes(pointPaymentQuery.data?.state ?? "")) {
      setMessage("");
      setPointIdempotencyKey(crypto.randomUUID());
      setPointCancelIdempotencyKey(crypto.randomUUID());
    }
  }, [pointPaymentQuery.data?.state]);
  const warehouses = catalog.data?.warehouses ?? [];
  const activeWarehouse = warehouses.find(warehouse => warehouse.id === warehouseId)?.id
    ?? (warehouses.length === 1 ? warehouses[0].id : "");
  const openSessions = cashCatalog.data?.openSessions ?? [];
  const cashSessionId = openSessions.find(openSession => openSession.id === selectedCashSessionId)?.id
    ?? (openSessions.length === 1 ? openSessions[0].id : "");
  const activeCustomer = customerId;
  const methods = cashCatalog.data?.paymentMethods ?? [];
  const activeMethod = methods.find(method => method.id === paymentMethodId)?.id
    ?? methods.find(method => method.code === "EFECTIVO")?.id ?? methods[0]?.id ?? "";
  const activeSessionCurrency = cashCatalog.data?.openSessions.find(s => s.id === cashSessionId)?.currency ?? "";
  const saleProducts = catalog.data?.products.filter(p => p.salePrice != null
    && (!activeSessionCurrency || p.currency === activeSessionCurrency)) ?? [];
  const activeProduct = saleProducts.some(p => p.id === productId) ? productId : "";
  const customerCreditsQuery = useQuery({
    queryKey: ["customer-available-credits", activeCustomer, cashSessionId],
    queryFn: () => apiRequest<CustomerCredit[]>(`/sales/customers/${encodeURIComponent(activeCustomer)}/credits?cashSessionId=${encodeURIComponent(cashSessionId)}`),
    enabled: Boolean(activeCustomer && cashSessionId && activeSessionCurrency && permissions.includes("ventas.crear"))
  });
  const selectedCredit = customerCreditsQuery.data?.find(credit => credit.id === creditDocumentId) ?? null;
  const selectedProduct = saleProducts.find(product => product.id === activeProduct);
  const estimatedSaleTotal = Math.round(cartLines.reduce((sum, line) => {
    const product = saleProducts.find(candidate => candidate.id === line.productId);
    return sum + (product?.salePrice == null ? 0 : Number(product.salePrice) * line.quantity);
  }, 0) * 100) / 100;
  const appliedCreditAmount = creditDocumentId ? Number(creditAmount) : 0;
  const expectedPaymentDue = Math.max(0, Math.round((estimatedSaleTotal - appliedCreditAmount) * 100) / 100);
  const pointTerminal = ["CONFIRMADA", "RECHAZADA", "CANCELADA"].includes(pointPaymentQuery.data?.state ?? "");
  const pointDiagnostic = ["CONFIRMADA", "PENDIENTE_CONFIRMACION"].includes(pointPaymentQuery.data?.state ?? "") ? undefined
    : pointPaymentQuery.data?.diagnostic || (pointFailure?.id === pointOperationId ? pointFailure.reason : undefined);
  const pointBlocking = Boolean(pointOperationId) && (!pointPaymentQuery.data || !pointTerminal);
  const invalidCredit = creditDocumentId !== "" && (!selectedCredit || appliedCreditAmount <= 0
    || Math.round(appliedCreditAmount * 100) / 100 !== appliedCreditAmount
    || appliedCreditAmount > selectedCredit.availableAmount || appliedCreditAmount > estimatedSaleTotal);
  const additionalCents = additionalPayments.reduce((sum, payment) => sum + Math.round(payment.amount * 100), 0);
  const dueCents = Math.round(expectedPaymentDue * 100);
  const primaryAmount = paymentAmount === "" ? Math.max(0, dueCents - additionalCents) / 100 : Number(paymentAmount);
  const sessionBox = openSessions.find(s => s.id === cashSessionId)?.boxId;
  const methodCode = methods.find(m => m.id === activeMethod)?.code;
  const isQr = methodCode === "MERCADO_PAGO_QR";
  const linkedPoint = sessionBox && activeSessionCurrency === "ARS" && dueCents > 0
    && (isQr || methodCode === "DEBITO" || methodCode === "CREDITO")
    ? cashCatalog.data?.pointTerminals?.find(t => t.boxId === sessionBox) : undefined;
  const [manualPayment, setManualPayment] = useState(false);
  useEffect(() => setManualPayment(false), [cashSessionId, activeMethod, linkedPoint?.terminalId]);
  const selectedPoint = manualPayment || !linkedPoint?.paymentMethodId ? undefined : linkedPoint;
  const manualQr = isQr && !selectedPoint && dueCents > 0;
  const qrAccount = cashCatalog.data?.qrAccounts?.find(a => a.paymentMethodId === activeMethod && a.currency === activeSessionCurrency);
  const qr = usePaymentVerification(qrAccount, manualQr ? primaryAmount : 0,
    [cashSessionId, activeMethod, cartLines, activeCustomer], busy || pointBlocking, "qr");
  const transferId = methods.find(m => m.code === "TRANSFERENCIA")?.id;
  const bank = cashCatalog.data?.transferAccounts?.find(a => a.paymentMethodId === transferId && a.currency === activeSessionCurrency);
  const transferAmount = activeMethod === transferId ? primaryAmount
    : additionalPayments.find(p => p.paymentMethodId === transferId)?.amount ?? 0;
  const transfer = usePaymentVerification(bank, dueCents > 0 ? transferAmount : 0,
    [cashSessionId, activeMethod, cartLines, activeCustomer], busy);
  const exchangeTransfer = usePaymentVerification(bank, exchangePaymentMethodId === transferId ? Number(exchangeDifference) : 0,
    [cashSessionId, sale?.id, refundDetailId, refundQty, replacementProductId, replacementQty], busy);
  const invalidPayments = dueCents > 0 && (!activeMethod || !Number.isFinite(primaryAmount) || primaryAmount <= 0
    || Math.round(primaryAmount * 100) + additionalCents !== dueCents);
  const invoiceWarning = invoiceType === "TICKET" ? ""
    : invoiceAvailability.isFetching ? "Consultando disponibilidad de ARCA…"
    : invoiceAvailability.isError ? "No se pudo consultar ARCA. Reintentá o elegí Ticket / Comprobante interno."
    : !invoiceAvailability.data?.enabled ? "ARCA aún no está habilitado en Configuración. Elegí Ticket / Comprobante interno."
    : activeSessionCurrency && activeSessionCurrency !== "ARS" ? "La facturación de mostrador requiere una sesión en pesos." : "";
  const saleValidation = pointBlocking ? "Hay un cobro Point en curso."
    : !cashSessionId || !activeWarehouse ? "Seleccioná una sesión de caja abierta y un depósito."
    : invalidCredit ? "El importe del saldo a favor debe ser positivo y no superar el disponible ni el total de la venta."
    : invalidPayments ? `Los medios de pago deben sumar ${money(expectedPaymentDue, activeSessionCurrency || "ARS")}.`
    : selectedPoint && (additionalPayments.length || appliedCreditAmount > 0) ? "Point requiere el total. Para combinar medios elegí la opción de mostrador o posnet externo."
    : qr.error || transfer.error;
  const boxes = cashCatalog.data?.boxes ?? [];
  const boxLabels = cashBoxLabels(boxes);
  const positions = cashCatalog.data?.positions ?? [];
  const activeBox = boxes.find(box => box.id === boxId)?.id
    ?? boxes.find(box => box.code.startsWith("PRINCIPAL-"))?.id
    ?? boxes.find(box => positions.some(pos => pos.boxId === box.id))?.id ?? boxes[0]?.id ?? "";
  const boxPositions = positions.filter(pos => pos.boxId === activeBox);
  const activePos = boxPositions.find(pos => pos.id === posId)?.id
    ?? boxPositions.find(pos => pos.code === "PRINCIPAL")?.id ?? boxPositions[0]?.id ?? "";

  function resetSaleDraft() {
    setManualPayment(false);
    setCartLines([]);
    setProductId("");
    setQuantity("1");
    setPaymentMethodId("");
    setPaymentAmount("");
    setAdditionalPayments([]);
    setAdditionalMethodId("");
    setAdditionalAmount("");
    setCreditDocumentId("");
    setCreditAmount("");
    setSaleError("");
    setInvoiceType("TICKET");
  }

  async function run<T>(action: () => Promise<T>, success: string, onError = setError): Promise<T | undefined> {
    setBusy(true); setError(""); setMessage("");
    try { const result = await action(); setMessage(success); return result; }
    catch (e) { onError(e instanceof ApiError ? e.message : "No se pudo completar la operación."); return undefined; }
    finally { setBusy(false); }
  }

  async function createSale(event: FormEvent) {
    event.preventDefault();
    setSaleError("");
    if (busy || saleValidation) return;
    if (invoiceWarning) { setSaleError(invoiceWarning); return; }
    if (cartLines.length === 0) { setSaleError("Agregá al menos un artículo al carrito."); return; }
    if (pointBlocking) { setSaleError("Hay un cobro Point pendiente o sin resultado confirmado. Consultá esa misma operación antes de iniciar otra venta."); return; }
    const creditValue = creditDocumentId ? Number(creditAmount) : 0;
    if (creditDocumentId && (!activeCustomer || !selectedCredit || !Number.isFinite(creditValue) || creditValue <= 0
      || Math.round(creditValue * 100) / 100 !== creditValue
      || creditValue > selectedCredit.availableAmount || creditValue > estimatedSaleTotal)) {
      setSaleError("El importe del saldo a favor debe ser positivo y no superar el disponible ni el total de la venta."); return;
    }
    const amountDue = Math.max(0, Math.round((estimatedSaleTotal - creditValue) * 100) / 100);
    const payments = amountDue > 0 ? [{ paymentMethodId: activeMethod, amount: primaryAmount }, ...additionalPayments] : [];
    if ((amountDue > 0 && (!activeMethod || payments.some(p => !p.paymentMethodId || !Number.isFinite(Number(p.amount)) || Number(p.amount) <= 0)
      || new Set(payments.map(p => p.paymentMethodId)).size !== payments.length
      || Math.round(payments.reduce((sum, payment) => sum + Number(payment.amount), 0) * 100) / 100 !== amountDue))
      || (amountDue === 0 && additionalPayments.length > 0)) {
      setSaleError(`Los medios de pago deben sumar exactamente ${money(amountDue, activeSessionCurrency)} después de aplicar el saldo a favor.`); return;
    }
    const pointPayment = payments.find(payment => {
      const method = cashCatalog.data?.paymentMethods.find(candidate => candidate.id === payment.paymentMethodId);
      if (manualQr && payment.paymentMethodId === activeMethod) return false;
      return Boolean(method && /MERCADO_PAGO|MERCADOPAGO|POINT/i.test(`${method.provider ?? ""} ${method.code}`));
    });
    if (selectedPoint || pointPayment) {
      if (payments.length !== 1 || creditValue > 0 || (pointPayment && pointPayment.paymentMethodId !== activeMethod)
        || Math.round(Number(primaryAmount) * 100) / 100 !== amountDue) {
        setSaleError("Mercado Pago Point debe cubrir el importe completo en una sola operación. Los pagos mixtos y saldos a favor con Point requieren un circuito específico.");
        return;
      }
      const pointResult = await run(() => apiRequest<PointPaymentStart>("/point-payments", {
        method: "POST",
        body: JSON.stringify({
          cashSessionId, warehouseId: activeWarehouse, customerId: activeCustomer || null,
          paymentMethodId: selectedPoint?.paymentMethodId ?? activeMethod, expectedTerminalId: selectedPoint?.terminalId,
          expectedAmount: amountDue, idempotencyKey: pointIdempotencyKey,
          lines: cartLines
        })
      }), "Solicitud enviada a Mercado Pago Point. La venta y el stock quedan pendientes de confirmación.", setSaleError);
      if (pointResult) {
        if (pointResult.diagnostic || ["RECHAZADA", "CANCELADA", "RESULTADO_INCIERTO"].includes(pointResult.state)) {
          setMessage("");
          setPointFailure({ id: pointResult.operationId, reason: pointResult.diagnostic ||
            "Mercado Pago no confirmó el cobro. Consultá la operación antes de repetirlo." });
        } else setPointFailure(null);
        if (invoiceType !== "TICKET") setInvoiceSelections(current => ({ ...current, [pointResult.saleId]: invoiceType }));
        setPointOperationId(pointResult.operationId);
        setPointLookupId("");
        setSale(null);
        setSaleLookupId("");
      }
      return;
    }
    const salePayload = {
      cashSessionId, warehouseId: activeWarehouse, customerId: activeCustomer || null,
      paymentMethodId: payments.length === 1 ? payments[0].paymentMethodId : null,
      lines: cartLines,
      payments: payments.map(p => {
        if (manualQr && p.paymentMethodId === activeMethod) return { ...p, qr: qr.confirmation };
        return p.paymentMethodId === transferId ? { ...p, transfer: transfer.confirmation } : p;
      }),
      creditDocumentId: creditDocumentId || null,
      creditAmount: creditDocumentId ? creditValue : null
    };
    const saleKey = getIdempotencyKey("sales.create", salePayload);
    const result = await run(() => apiRequest<Sale>("/sales", {
      method: "POST", body: JSON.stringify({ ...salePayload, idempotencyKey: saleKey })
    }), "Venta registrada. El servidor confirmó stock, saldo a favor y cobro.", setSaleError);
    if (result) {
      if (invoiceType !== "TICKET") setInvoiceSelections(current => ({ ...current, [result.id]: invoiceType }));
      clearIdempotencyKey("sales.create", salePayload);
      setPointOperationId("");
      resetSaleDraft();
      setSale(result);
      setSaleLookupId(result.number);
      setTicketId(result.id);
      void queryClient.invalidateQueries({ queryKey: ["today-sales", branchId] });
      if (activeCustomer) void customerCreditsQuery.refetch();
    }
  }

  async function loadSale(event: FormEvent) {
    event.preventDefault();
    const result = await run(async () => {
      const query = new URLSearchParams({ branchId, number: saleLookupId.trim() });
      const match = await apiRequest<{ id: string }>(`/sales/by-number?${query}`);
      return apiRequest<Sale>(`/sales/${encodeURIComponent(match.id)}`);
    }, "Venta consultada.");
    if (result) setSale(result);
  }

  async function loadPoint() {
    const query = new URLSearchParams({ branchId, number: pointLookupId.trim() });
    const result = await run(() => apiRequest<PointPaymentStatus>(`/point-payments/by-sale-number?${query}`),
      "Cobro Point consultado.");
    if (result) setPointOperationId(result.operationId);
  }

  async function cancelPointPayment() {
    if (!pointOperationId) return;
    const result = await run(() => apiRequest<{ operationId: string; providerOrderId: string | null; state: string }>(
      `/point-payments/${encodeURIComponent(pointOperationId)}/cancel`,
      { method: "POST", body: JSON.stringify({ idempotencyKey: pointCancelIdempotencyKey, reason: "Cancelación solicitada desde caja" }) }
    ), "Solicitud de cancelación enviada a Mercado Pago Point.");
    if (result) await pointPaymentQuery.refetch();
  }

  async function refund() {
    if (!sale) return;
    const payload = {
      refundType, reason: refundReason, cashSessionId: cashSessionId || null,
      lines: [{ saleDetailId: refundDetailId, quantity: Number(refundQty), productCondition: "BUENO" }]
    };
    const key = getIdempotencyKey("sales.refund", { saleId: sale.id, ...payload });
    const result = await run(() => apiRequest(`/sales/${sale.id}/returns`, {
      method: "POST", body: JSON.stringify({ ...payload, idempotencyKey: key })
    }), "Devolución registrada con trazabilidad de stock y reintegro.");
    if (result) clearIdempotencyKey("sales.refund", { saleId: sale.id, ...payload });
  }

  async function exchange() {
    if (!sale || exchangeTransfer.error) return;
    const payload = {
      cashSessionId, warehouseId: activeWarehouse, reason: refundReason,
      returnLines: [{ saleDetailId: refundDetailId, quantity: Number(refundQty), productCondition: "BUENO" }],
      replacementLines: [{ productId: replacementProductId, quantity: Number(replacementQty) }],
      payments: Number(exchangeDifference) > 0 ? [{ paymentMethodId: exchangePaymentMethodId, amount: Number(exchangeDifference), transfer: exchangeTransfer.confirmation }] : []
    };
    const key = getIdempotencyKey("sales.exchange", { saleId: sale.id, ...payload });
    const result = await run(() => apiRequest(`/sales/${sale.id}/exchanges`, {
      method: "POST", body: JSON.stringify({ ...payload, idempotencyKey: key })
    }), "Cambio registrado. El servidor calculó la compensación.");
    if (result) setExchangeDifference("");
    if (result) clearIdempotencyKey("sales.exchange", { saleId: sale.id, ...payload });
  }

  async function openCash(event: FormEvent) {
    event.preventDefault();
    const result = await run(() => apiRequest<CashSession>("/cash/sessions", { method: "POST", body: JSON.stringify({ boxId: activeBox, posId: activePos, initialFund: Number(initialFund) }) }), "Sesión de caja abierta.");
    if (result) { setSession(result); setCashSessionId(result.id); await cashCatalog.refetch(); }
  }

  async function loadCash(event: FormEvent) {
    event.preventDefault();
    const result = await run(() => apiRequest<CashSession>(`/cash/sessions/${cashSessionId.trim()}`), "Sesión de caja consultada.");
    if (result) setSession(result);
  }

  async function cashMovement(event: FormEvent) {
    event.preventDefault();
    if (!session) return;
    const payload = { amount: Number(movementAmount), direction: movementDirection, reason: movementReason };
    const key = getIdempotencyKey("cash.movement", { sessionId: session.id, ...payload });
    const result = await run(() => apiRequest(`/cash/sessions/${session.id}/movements`, {
      method: "POST", body: JSON.stringify({ ...payload, idempotencyKey: key })
    }), "Movimiento de caja registrado.");
    if (result) clearIdempotencyKey("cash.movement", { sessionId: session.id, ...payload });
    const refreshed = await apiRequest<CashSession>(`/cash/sessions/${session.id}`).catch(() => null);
    if (refreshed) setSession(refreshed);
  }

  async function closeCash(event: FormEvent) {
    event.preventDefault();
    if (!session) return;
    const counts: PaymentCountInput[] = Object.entries(paymentCounts).filter(([, value]) => value.trim() !== "")
      .map(([paymentMethodId, value]) => ({ paymentMethodId, amount: Number(value) }));
    const cash = cashCatalog.data?.paymentMethods.find(method => method.code === "EFECTIVO");
    if (counts.length && !counts.some(row => row.paymentMethodId === cash?.id)) {
      if (!cash || countedCash.trim() === "") { setError("Ingresá el recuento de efectivo."); return; }
      counts.push({ paymentMethodId: cash.id, amount: Number(countedCash) });
    }
    const result = await run(() => apiRequest<CashSession>(`/cash/sessions/${session.id}/close`, { method: "POST", body: JSON.stringify({
      countedCash: counts.length ? null : Number(countedCash),
      differenceReason: differenceReason || null,
      paymentCounts: counts.length ? counts : null
    }) }), "Cierre de caja realizado.");
    if (result) { setSession(result); setPaymentCounts({}); await cashCatalog.refetch(); }
  }

  return <section className="workspace-page">
    <div className="workspace-heading"><div><p className="eyebrow">OPERACIÓN · MOSTRADOR</p><h1>{cashOnly ? "Caja y cierres" : "Ventas y caja"}</h1><p className="muted">{cashOnly ? "Sesiones, movimientos y cierres de caja." : "Ventas, cobros, devoluciones, cambios, movimientos y cierres con validación central."}</p>
    {branchQuery.isError && <p className="form-error" role="alert">No se pudieron consultar las sucursales de operación.</p>}
    {canViewSales && catalog.isError && <p className="form-error" role="alert">No se pudo cargar el catálogo de productos para ventas.</p>}
    {canViewSales && customerQuery.isError && <p className="form-error" role="alert">No se pudieron consultar los clientes para ventas.</p>}
    {(permissions.includes("caja.ver") || canViewSales) && cashCatalog.isError && <p className="form-error" role="alert">No se pudo cargar el catálogo de cajas y medios de pago.</p>}
      <div className="form-grid"><div><label>Sucursal de operación</label><select value={branchId} onChange={e => { setSelectedBranchId(e.target.value); setInvoiceType("TICKET"); setPointOperationId(""); setWarehouseId(""); setProductId(""); setCartLines([]); setQuantity("1"); setCashSessionId(""); setCreditDocumentId(""); setCreditAmount(""); setPaymentMethodId(""); setPaymentAmount(""); setAdditionalPayments([]); setAdditionalMethodId(""); setAdditionalAmount(""); setSale(null); setTicketId(""); setSaleError(""); setSaleLookupId(""); setRefundDetailId(""); setBoxId(""); setPosId(""); setSession(null); setPaymentCounts({}); setMessage(""); setError(""); }} disabled={!branchQuery.data?.length || busy}><option value="">Seleccionar sucursal</option>{branchQuery.data?.map(b => <option key={b.id} value={b.id}>{b.name} · {publicText(b.code)}</option>)}</select></div></div>
    </div><button className="button-secondary" onClick={onBack}>Volver al resumen</button></div>
    {!cashOnly && <div className="module-tabs">{canViewSales && <button className={section === "sales" ? "tab active" : "tab"} onClick={() => setSection("sales")}>Ventas, cobros y cambios</button>}{canViewCash && <button className={section === "cash" ? "tab active" : "tab"} onClick={() => setSection("cash")}>Caja y cierres</button>}</div>}
    {section === "sales" && <>
      {permissions.includes("ventas.crear") && <div className="data-panel"><h2>Nueva venta</h2><p className="muted">La venta se confirma en una única operación transaccional. La misma solicitud conserva su clave al reintentar; una operación confirmada libera la clave para la siguiente.</p>
        <form className="customer-form" onSubmit={createSale}>
          <div className="form-grid">
            <div><label htmlFor="sale-cash-session">Sesión de caja abierta</label><select id="sale-cash-session" required value={cashSessionId} onChange={e => { setCashSessionId(e.target.value); setCartLines([]); setProductId(""); setQuantity("1"); setCreditDocumentId(""); setCreditAmount(""); }}><option value="">Seleccionar sesión</option>{cashCatalog.data?.openSessions.map(s => <option key={s.id} value={s.id}>{cashSessionLabel(s, boxLabels)}</option>)}</select></div>
            <div><label htmlFor="sale-customer">Cliente (opcional)</label><select id="sale-customer" value={activeCustomer} onChange={e => { setCustomerId(e.target.value); setCreditDocumentId(""); setCreditAmount(""); }}><option value="">Consumidor Final</option>{customerOptions.map(c => <option key={c.id} value={c.id}>{c.lastName}, {c.firstName} · {publicText(c.code)}</option>)}</select>{permissions.includes("clientes.crear") && <QuickAdd title="Nuevo cliente">{close =>
              <QuickCustomer onCancel={close} onCreated={customer => {
                setCreatedCustomers(current => [customer, ...current]); void customerQuery.refetch();
                setCustomerId(customer.id); setCreditDocumentId(""); setCreditAmount(""); close();
              }} />
            }</QuickAdd>}</div>
            <div><label htmlFor="sale-warehouse">Depósito</label><select id="sale-warehouse" value={activeWarehouse} onChange={e => setWarehouseId(e.target.value)}><option value="">Seleccionar depósito</option>{catalog.data?.warehouses.map(w => <option key={w.id} value={w.id}>{w.name} · {publicText(w.code)}</option>)}</select></div>
            <div><label htmlFor="sale-product">Producto</label><select id="sale-product" value={activeProduct} onChange={e => setProductId(e.target.value)}><option value="">Seleccionar producto</option>{saleProducts.map(p => <option key={p.id} value={p.id}>{publicText(p.sku)} · {p.name} · {money(Number(p.salePrice), p.currency || "ARS")}</option>)}</select><QuickStock branch={branchId} spare={false} currency={activeSessionCurrency || "ARS"} select={setProductId} /></div>
            <div><label>Cantidad</label><input type="number" min="0.0001" step="0.0001" required value={quantity} onChange={e => setQuantity(e.target.value)}/></div>
            <div className="form-span"><button type="button" className="button-secondary" disabled={busy || !activeProduct || !selectedProduct || !Number.isFinite(Number(quantity)) || Number(quantity) <= 0} onClick={() => { const qty = Number(quantity); setCartLines(rows => { const existing = rows.find(line => line.productId === activeProduct); return existing ? rows.map(line => line.productId === activeProduct ? { ...line, quantity: line.quantity + qty } : line) : [...rows, { productId: activeProduct, quantity: qty }]; }); setQuantity("1"); }}>Agregar artículo al carrito</button>
              {cartLines.length === 0 ? <p className="field-hint">El carrito está vacío.</p> : cartLines.map(line => { const product = saleProducts.find(p => p.id === line.productId); return <div className="supplier-row" key={line.productId}><span>{product?.sku} · {product?.name} × {line.quantity} · {money(Number(product?.salePrice ?? 0) * line.quantity, (product?.currency ?? activeSessionCurrency) || "ARS")}</span><button type="button" className="button-secondary" disabled={busy} onClick={() => setCartLines(rows => rows.filter(item => item.productId !== line.productId))}>Quitar</button></div>; })}
            </div>
            <div className="form-span"><label>Saldo a favor disponible</label>
              <select disabled={!activeCustomer} value={creditDocumentId} onChange={e => { setCreditDocumentId(e.target.value); setCreditAmount(""); }}>
                <option value="">No aplicar saldo a favor</option>
                {customerCreditsQuery.data?.map(credit => <option key={credit.id} value={credit.id}>
                  {credit.documentNumber} · Disponible {money(credit.availableAmount, credit.currency)} · {credit.issueDate}
                </option>)}
              </select>
              {customerCreditsQuery.isLoading && <p className="field-hint">Consultando saldos a favor…</p>}
              {customerCreditsQuery.isError && <p className="field-hint">No se pudieron consultar los saldos a favor. Revisá cliente y sesión de caja.</p>}
              {!customerCreditsQuery.isLoading && !customerCreditsQuery.isError && customerCreditsQuery.data?.length === 0
                && <p className="field-hint">Este cliente no tiene saldos a favor disponibles en {activeSessionCurrency || "la moneda de la caja"}.</p>}
            </div>
            {selectedCredit && <div><label>Importe a aplicar del saldo a favor</label>
              <input type="number" min="0.01" max={selectedCredit.availableAmount} step="0.01" value={creditAmount}
                onChange={e => setCreditAmount(e.target.value)} />
              <p className="field-hint">Disponible: {money(selectedCredit.availableAmount, selectedCredit.currency)}</p>
            </div>}
            {creditDocumentId && <div><label>Saldo restante a cobrar</label><strong>{money(expectedPaymentDue, activeSessionCurrency || "ARS")}</strong></div>}
            <div><label htmlFor="primary-payment-method">Medio de pago principal</label><select id="primary-payment-method" required={expectedPaymentDue > 0} disabled={expectedPaymentDue === 0} value={activeMethod} onChange={e => {
              const method = e.target.value;
              setPaymentMethodId(method);
              setSaleError("");
              if (Math.round(primaryAmount * 100) === dueCents || additionalPayments.some(p => p.paymentMethodId === method)) {
                setAdditionalPayments([]);
                setPaymentAmount("");
              }
              if (additionalMethodId === method) { setAdditionalMethodId(""); setAdditionalAmount(""); }
            }}><option value="">Seleccionar medio</option>{cashCatalog.data?.paymentMethods.map(m => <option key={m.id} value={m.id}>{m.name} · {publicText(m.code)}</option>)}</select></div>
            {linkedPoint && <fieldset className="form-span" disabled={busy || pointBlocking}>
              <legend>Cómo cobrar</legend>
              <label className="check-label"><input type="radio" name="payment-route"
                disabled={!linkedPoint.paymentMethodId} checked={Boolean(selectedPoint)}
                onChange={() => { setManualPayment(false); setSaleError(""); }} />
                {isQr ? "Enviar cobro QR" : "Enviar cobro"} al Point vinculado ({linkedPoint.terminalId})
              </label>
              <label className="check-label"><input type="radio" name="payment-route" checked={!selectedPoint}
                onChange={() => { setManualPayment(true); setSaleError(""); }} />
                {isQr ? "Confirmar acreditación QR en mostrador" : "Registrar cobro con posnet externo"}
              </label>
              {!linkedPoint.paymentMethodId && <p>Para enviar al Point, configurá la cuenta de Mercado Pago de esta sucursal.</p>}
              {selectedPoint && isQr && <p>Elegí QR en la terminal. La venta se cerrará cuando Mercado Pago confirme el pago.</p>}
            </fieldset>}
            {qr.fields}
            {transfer.fields}
            <div><label htmlFor="sale-payment-amount">Importe del medio principal</label><input id="sale-payment-amount" type="number" min="0.01" step="0.01" required={expectedPaymentDue > 0} disabled={expectedPaymentDue === 0} value={paymentAmount || (expectedPaymentDue > 0 ? primaryAmount.toFixed(2) : "")} onChange={e => setPaymentAmount(e.target.value)}/></div>
            <div><label htmlFor="secondary-payment-method">Medio adicional</label><select id="secondary-payment-method" value={additionalMethodId} onChange={e => setAdditionalMethodId(e.target.value)}><option value="">Agregar otro medio…</option>{cashCatalog.data?.paymentMethods.filter(m => !isExternalPaymentMethod(m) && m.id !== activeMethod && !additionalPayments.some(p => p.paymentMethodId === m.id)).map(m => <option key={m.id} value={m.id}>{m.name} · {publicText(m.code)}</option>)}</select></div>
            <div><label htmlFor="sale-extra-payment-amount">Importe adicional</label><input id="sale-extra-payment-amount" type="number" min="0.01" step="0.01" value={additionalAmount} onChange={e => setAdditionalAmount(e.target.value)}/></div>
            <div className="form-span"><button type="button" className="button-secondary" disabled={!additionalMethodId || Number(additionalAmount) <= 0 || busy} onClick={() => { setAdditionalPayments(rows => [...rows, { paymentMethodId: additionalMethodId, amount: Number(additionalAmount) }]); setAdditionalMethodId(""); setAdditionalAmount(""); }}>Agregar pago adicional</button>
              {additionalPayments.map((p, index) => <div className="supplier-row" key={p.paymentMethodId}><span>{cashCatalog.data?.paymentMethods.find(m => m.id === p.paymentMethodId)?.name ?? "Medio"} · {money(p.amount)}</span><button type="button" className="button-secondary" onClick={() => setAdditionalPayments(rows => rows.filter((_, i) => i !== index))}>Quitar</button></div>)}
            </div>
          </div>
          <p className="field-hint">Total estimado: {money(estimatedSaleTotal, activeSessionCurrency || "ARS")} · Saldo a favor: {money(appliedCreditAmount, activeSessionCurrency || "ARS")} · A cobrar: {money(expectedPaymentDue, activeSessionCurrency || "ARS")}</p>
          <label>Tipo de comprobante a emitir<select value={invoiceType} disabled={busy || pointBlocking}
            onChange={event => { setInvoiceType(event.target.value as InvoiceType | "TICKET"); setSaleError(""); }}>
            <option value="TICKET">Ticket / Comprobante interno</option>
            <option value="A">Factura electrónica A</option><option value="B">Factura electrónica B</option>
            <option value="C">Factura electrónica C</option>
          </select></label>
          {invoiceWarning && <p className="field-hint" role="status">{invoiceWarning}</p>}
          {invoiceType !== "TICKET" && !invoiceWarning && invoiceAvailability.data?.environment === "HOMOLOGACION" &&
            <p className="field-hint">ARCA está activo en homologación. El comprobante será de prueba.</p>}
          {invoiceAvailability.isError && invoiceType !== "TICKET" && <button type="button" className="button-secondary"
            onClick={() => void invoiceAvailability.refetch()}>Reintentar consulta de ARCA</button>}
          {saleError && <p className="form-error" role="alert">{saleError}</p>}
          {!saleError && cartLines.length > 0 && saleValidation && <p className="field-hint">{saleValidation}</p>}
          {!saleError && pointDiagnostic && (selectedPoint || isQr || pointBlocking || methodCode === "MERCADO_PAGO_POINT") &&
            <p className="form-error" role="alert">Último cobro Point · {pointDiagnostic}</p>}
          <button disabled={busy || cartLines.length === 0 || Boolean(saleValidation || invoiceWarning)}>{selectedPoint ? `Cobrar${isQr ? " QR" : ""} con Point (${selectedPoint.terminalId})` : "Confirmar venta y cobro"}</button>
        </form>
      </div>}
      <div className="data-panel">
        <h2>Mercado Pago Point · Estado del cobro</h2>
        <p className="field-hint">Si la respuesta se interrumpe, consultá primero el estado del cobro con el número de venta.</p>
        <div className="search-controls">
          <input value={pointLookupId} onChange={event => setPointLookupId(event.target.value)} aria-label="Número de venta para buscar cobro Point" placeholder="Número de venta"/>
          <button type="button" className="button-secondary" disabled={busy || !branchId || !pointLookupId.trim()} onClick={() => void loadPoint()}>Consultar / recuperar estado</button>
          <button type="button" className="button-secondary" disabled={!pointOperationId || pointPaymentQuery.isFetching} onClick={() => void pointPaymentQuery.refetch()}>Actualizar</button>
        </div>
        {pointPaymentQuery.isLoading && <p>Consultando el estado de la terminal…</p>}
        {pointPaymentQuery.isError && <p className="form-error" role="alert">No se pudo consultar el estado. La operación no debe repetirse; volvé a consultar esta misma referencia.</p>}
        {pointPaymentQuery.data && <>
          <div className="sale-summary">
            <div><small>Estado del cobro</small><strong>{pointPaymentQuery.data.state}</strong></div>
            <div><small>Venta</small><strong>{pointPaymentQuery.data.saleNumber}</strong></div>
            <div><small>Importe</small><strong>{money(pointPaymentQuery.data.amount, pointPaymentQuery.data.currency)}</strong></div>
          </div>
          <p className="field-hint">Última actualización: {new Date(pointPaymentQuery.data.updatedAt).toLocaleString("es-AR")}</p>
          {["PENDIENTE_CONFIRMACION", "RESULTADO_INCIERTO"].includes(pointPaymentQuery.data.state)
            && pointPaymentQuery.data.providerOrderId && <button type="button" className="button-secondary" disabled={busy}
              onClick={() => void cancelPointPayment()}>Solicitar cancelación en terminal</button>}
          {pointDiagnostic && <p className="field-hint">{pointDiagnostic}</p>}
          {pointPaymentQuery.data.state === "CONFIRMADA" && <p className="success-note">Pago confirmado por Mercado Pago. La venta ya puede consultarse y continuar con su circuito fiscal.</p>}
          {["RECHAZADA", "CANCELADA"].includes(pointPaymentQuery.data.state)
            && <p className="field-hint">El cobro no fue confirmado. Consultá el registro antes de iniciar una nueva operación.</p>}
        </>}
      </div>
      {permissions.includes("ventas.ver") && branchId && <TodaySales key={branchId} branchId={branchId} onTicket={setTicketId} />}
      {ticketId && <SaleTicketDialog key={ticketId} saleId={ticketId} invoiceType={invoiceSelections[ticketId]} onClose={() => setTicketId("")} />}
      {permissions.includes("ventas.ver") && <div className="data-panel"><h2>Consultar venta</h2><form className="search-controls" onSubmit={loadSale}><input required value={saleLookupId} onChange={e => setSaleLookupId(e.target.value)} aria-label="Número de venta" placeholder="Número de venta"/><button disabled={busy}>Consultar</button></form>
        {sale && <><button type="button" className="button-secondary" onClick={() => setTicketId(sale.id)}>Abrir ticket de venta</button><div className="sale-summary"><div><small>Comprobante interno</small><strong>{sale.number}</strong></div><div><small>Estado</small><strong>{sale.state}</strong></div><div><small>Total</small><strong>{money(sale.total, sale.currency)}</strong></div></div>
          <div className="table-scroll"><table className="data-table"><thead><tr><th>Artículo</th><th>SKU</th><th>Cantidad</th><th>Subtotal</th></tr></thead><tbody>{sale.lines.map(line => <tr key={line.id}><td>{line.description}</td><td>{publicText(line.sku)}</td><td>{line.quantity}</td><td>{money(line.subtotal, sale.currency)}</td></tr>)}</tbody></table></div>
          {permissions.includes("ventas.crear") && <div className="form-grid return-grid">
            <div><label>Detalle a devolver / cambiar</label><select value={refundDetailId} onChange={e => setRefundDetailId(e.target.value)}><option value="">Seleccionar artículo</option>{sale.lines.map(line => <option key={line.id} value={line.id}>{line.description} · {publicText(line.sku)}</option>)}</select></div>
            <div><label>Cantidad</label><input type="number" min="0.0001" step="0.0001" value={refundQty} onChange={e => setRefundQty(e.target.value)}/></div>
            <div><label>Motivo</label><input value={refundReason} onChange={e => setRefundReason(e.target.value)} required/></div>
            <div><label>Tipo de reintegro</label><select value={refundType} onChange={e => setRefundType(e.target.value)}><option value="MISMO_MEDIO">Mismo medio de pago</option><option value="SALDO_FAVOR">Saldo a favor</option></select></div>
            {refundType === "MISMO_MEDIO" && <p className="field-hint form-span">Importante: el sistema registra el egreso, pero no envía dinero al banco ni al proveedor de pago. Si el reintegro es por transferencia u otro medio externo, realizalo y verificá el comprobante antes de registrar la devolución. Para efectivo, entregá primero el importe al cliente.</p>}
            {refundType === "SALDO_FAVOR" && <p className="field-hint form-span">Se genera crédito en la cuenta corriente del cliente. No se entrega efectivo ni se registra un movimiento de tesorería.</p>}
            <div><label>Sesión de caja para reintegro o cambio</label><select value={cashSessionId} onChange={e => setCashSessionId(e.target.value)}><option value="">Seleccionar sesión abierta</option>{cashCatalog.data?.openSessions.map(s => <option key={s.id} value={s.id}>{cashSessionLabel(s, boxLabels)}</option>)}</select></div>
            {permissions.includes("ventas.crear") && <button disabled={busy || !refundDetailId || !refundReason.trim() || (refundType === "MISMO_MEDIO" && !cashSessionId)} onClick={e => { e.preventDefault(); void refund(); }}>Registrar devolución</button>}
            {permissions.includes("ventas.crear") && <><div><label>Producto de reemplazo</label><select value={replacementProductId} onChange={e => setReplacementProductId(e.target.value)}><option value="">Seleccionar reemplazo</option>{catalog.data?.products.map(p => <option key={p.id} value={p.id}>{publicText(p.sku)} · {p.name}</option>)}</select><QuickStock branch={branchId} select={setReplacementProductId} /></div><div><label>Cantidad de reemplazo</label><input type="number" min="0.0001" step="0.0001" value={replacementQty} onChange={e => setReplacementQty(e.target.value)}/></div><div><label>Medio de pago de la diferencia</label><select value={exchangePaymentMethodId} onChange={e => setExchangePaymentMethodId(e.target.value)}><option value="">Seleccionar medio</option>{cashCatalog.data?.paymentMethods.map(m => <option key={m.id} value={m.id}>{m.name} · {publicText(m.code)}</option>)}</select></div><div><label>Diferencia a cobrar</label><input type="number" min="0" step="0.01" value={exchangeDifference} onChange={e => setExchangeDifference(e.target.value)}/></div>{exchangeTransfer.fields}<button className="button-secondary" disabled={busy || Boolean(exchangeTransfer.error) || !refundDetailId || !replacementProductId || !refundReason.trim() || !cashSessionId || (Number(exchangeDifference) > 0 && !exchangePaymentMethodId)} onClick={e => { e.preventDefault(); void exchange(); }}>Registrar cambio</button></>}
          </div>}
        </>}
      </div>}
    </>}
    {section === "cash" && canViewCash && <>
      {permissions.includes("caja.abrir") && <div className="data-panel"><h2>Abrir sesión de caja</h2><p className="muted">Seleccioná una caja y un puesto POS habilitados para la sucursal.</p><form className="customer-form" onSubmit={openCash}><div className="form-grid"><div><label htmlFor="opening-box">Caja</label><select id="opening-box" required value={activeBox} onChange={e => { setBoxId(e.target.value); setPosId(""); }}>{cashCatalog.data?.boxes.map(b => <option key={b.id} value={b.id}>{boxLabels.get(b.id)}</option>)}</select><QuickFinance branch={branchId} kind="box" select={id => { setBoxId(id); setPosId(""); }} /></div><div><label htmlFor="opening-pos">Puesto POS</label><select id="opening-pos" required value={activePos} onChange={e => setPosId(e.target.value)}>{cashCatalog.data?.positions.filter(p => p.boxId === activeBox).map(p => <option key={p.id} value={p.id}>{p.name}</option>)}</select><QuickFinance branch={branchId} kind="position" box={activeBox} select={setPosId} /></div><div><label>Fondo inicial</label><input type="number" min="0" step="0.01" required value={initialFund} onChange={e => setInitialFund(e.target.value)}/></div></div><button disabled={busy || !activeBox || !activePos}>Abrir caja</button></form></div>}
      <div className="data-panel"><h2>Sesión activa</h2><form className="search-controls" onSubmit={loadCash}><select required value={cashSessionId} onChange={e => setCashSessionId(e.target.value)}><option value="">Seleccionar sesión abierta</option>{cashCatalog.data?.openSessions.map(s => <option key={s.id} value={s.id}>{cashSessionLabel(s, boxLabels)}</option>)}</select><button disabled={busy || !cashSessionId}>Consultar sesión</button></form>
        {session && <><PrintableDocument label="Imprimir comprobante de caja"><h3>Comprobante de caja {session.number}</h3><div className="sale-summary"><div><small>Estado</small><strong>{session.state}</strong></div><div><small>Fondo inicial</small><strong>{money(session.initialFund, session.currency)}</strong></div><div><small>Saldo teórico</small><strong>{money(session.theoreticalCash, session.currency)}</strong></div></div></PrintableDocument>
          {session.state === "ABIERTA" && permissions.includes("caja.movimiento") && <form className="customer-form" onSubmit={cashMovement}><h3>Movimiento manual</h3><div className="form-grid"><div><label>Sentido</label><select value={movementDirection} onChange={e => setMovementDirection(e.target.value)}><option value="entrada">Entrada</option><option value="salida">Salida</option></select></div><div><label>Importe</label><input type="number" min="0.01" step="0.01" required value={movementAmount} onChange={e => setMovementAmount(e.target.value)}/></div><div className="form-span"><label>Motivo obligatorio</label><input required value={movementReason} onChange={e => setMovementReason(e.target.value)}/></div></div><button disabled={busy}>Registrar movimiento</button></form>}
          {session.state === "ABIERTA" && permissions.includes("caja.cerrar") && <form className="customer-form" onSubmit={closeCash}><h3>Cierre y arqueo</h3><div className="form-grid"><div><label>Efectivo contado</label><input type="number" min="0" step="0.01" required value={countedCash} onChange={e => setCountedCash(e.target.value)}/></div><div><label>Motivo de diferencia (si existe)</label><input value={differenceReason} onChange={e => setDifferenceReason(e.target.value)}/></div>{cashCatalog.data?.paymentMethods.filter(method => method.code !== "EFECTIVO").map(method =>
            <label key={method.id}>Recuento de {method.name}<input type="number" min="0" step="0.01"
              value={paymentCounts[method.id] ?? ""} onChange={event => {
                const value = event.target.value;
                setPaymentCounts(current => ({ ...current, [method.id]: value }));
              }} /></label>)}</div><p className="field-hint">Si hubo cobros por más de un medio, declaralos todos en el recuento; el servidor compara cada saldo teórico y exige motivo ante diferencias.</p><button disabled={busy}>Cerrar sesión</button></form>}
        </>}
      </div>
    </>}
    {error && <p className="form-error" role="alert">{error}</p>}{message && <p className="success-note" role="status">{message}</p>}
  </section>;
}
