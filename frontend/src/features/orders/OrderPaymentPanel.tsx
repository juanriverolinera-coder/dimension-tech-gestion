import { publicText } from "../../lib/publicText";
import { cashBoxLabels, cashSessionLabel } from "../cash/cashLabels";
import { useEffect, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, apiRequest } from "../../api/client";

type CashCatalog = {
  boxes?: { id: string; code: string }[];
  openSessions: { id: string; number?: string; boxId: string; posId: string; boxCode: string; posCode: string; currency: string }[];
  paymentMethods: { id: string; code: string; name: string; provider: string | null; requiresConfirmation: boolean; affectsPhysicalCash: boolean }[];
};
type OrderPaymentLine = {
  id: string; amount: number; currency: string; reference: string;
  confirmedAt: string | null; paymentMethod: string;
};
type OrderPaymentSummary = {
  orderId: string; documentId: string | null; documentNumber: string | null;
  currency: string | null; total: number; paid: number; outstanding: number;
  state: string; payments: OrderPaymentLine[];
};
type OrderPaymentResult = { operationId: string; replayed: boolean; summary: OrderPaymentSummary };

function money(amount: number, currency: string | null) {
  if (!currency) return amount.toFixed(2);
  try { return new Intl.NumberFormat("es-AR", { style: "currency", currency }).format(amount); }
  catch { return `${currency} ${amount.toFixed(2)}`; }
}

export function OrderPaymentPanel({ orderId, branchId, permissions }: {
  orderId: string; branchId: string; permissions: string[];
}) {
  const client = useQueryClient();
  const canRead = permissions.includes("ventas.ver") || permissions.includes("ventas.crear");
  const canCollect = permissions.includes("ventas.crear") && permissions.includes("caja.ver");
  const summary = useQuery({
    queryKey: ["order-payment-summary", orderId],
    queryFn: () => apiRequest<OrderPaymentSummary>(`/orders/${encodeURIComponent(orderId)}/payments`),
    enabled: Boolean(orderId) && canRead
  });
  const cashCatalog = useQuery({
    queryKey: ["order-payment-catalog", branchId],
    queryFn: () => apiRequest<CashCatalog>(`/cash/catalog?branchId=${encodeURIComponent(branchId)}`),
    enabled: Boolean(branchId) && canCollect
  });
  const [cashSessionId, setCashSessionId] = useState("");
  const [paymentMethodId, setPaymentMethodId] = useState("");
  const [amount, setAmount] = useState("");
  const [idempotencyKey, setIdempotencyKey] = useState(() => crypto.randomUUID());
  const [notice, setNotice] = useState("");
  const [error, setError] = useState("");

  const methods = (cashCatalog.data?.paymentMethods ?? []).filter(method => !method.requiresConfirmation && !/MERCADO_PAGO|MERCADOPAGO|POINT/i.test(`${method.provider ?? ""} ${method.code}`));
  useEffect(() => {
    const sessions = cashCatalog.data?.openSessions ?? [];
    if (!sessions.some(session => session.id === cashSessionId)) setCashSessionId(sessions[0]?.id ?? "");
    const availableMethods = (cashCatalog.data?.paymentMethods ?? []).filter(method => !method.requiresConfirmation && !/MERCADO_PAGO|MERCADOPAGO|POINT/i.test(`${method.provider ?? ""} ${method.code}`));
    if (!availableMethods.some(method => method.id === paymentMethodId)) setPaymentMethodId(availableMethods[0]?.id ?? "");
  }, [cashCatalog.data, cashSessionId, paymentMethodId]);
  useEffect(() => {
    setAmount("");
    setNotice("");
    setError("");
    setIdempotencyKey(crypto.randomUUID());
  }, [orderId]);
  useEffect(() => {
    if (summary.data && summary.data.outstanding > 0) {
      setAmount(current => current.trim() ? current : String(summary.data!.outstanding));
    }
  }, [summary.data?.outstanding]);

  const collect = useMutation({
    mutationFn: () => apiRequest<OrderPaymentResult>(`/orders/${encodeURIComponent(orderId)}/payments`, {
      method: "POST",
      body: JSON.stringify({
        cashSessionId, paymentMethodId, amount: Number(amount), idempotencyKey
      })
    }),
    onSuccess: async result => {
      setNotice(result.replayed ? "Se recuperó el cobro ya registrado." : "Cobro aplicado a la cuenta de la orden.");
      setError("");
      setIdempotencyKey(crypto.randomUUID());
      setAmount("");
      await client.invalidateQueries({ queryKey: ["order-payment-summary", orderId] });
    },
    onError: reason => {
      setNotice("");
      setError(reason instanceof ApiError ? reason.message : "No se pudo registrar el cobro. Reintentá con los mismos datos.");
    }
  });

  if (!canRead) return null;
  return <section className="data-panel">
    <h3>Señas y cobros de la reparación</h3>
    {summary.isLoading && <p className="field-hint">Consultando cuenta de la orden…</p>}
    {summary.isError && <p className="form-error">No se pudo consultar el saldo de la orden.</p>}
    {summary.data?.state === "SIN_PRESUPUESTO" && <p className="field-hint">El saldo de cobro se habilita cuando el presupuesto vigente queda autorizado por el cliente.</p>}
    {summary.data?.state === "SIN_CARGO" && <p className="success-note">El presupuesto vigente fue autorizado y no tiene importe pendiente de cobro.</p>}
    {summary.data && summary.data.documentId && <>
      <div className="sale-summary">
        <div><small>Presupuesto / deuda</small><strong>{summary.data.documentNumber}</strong></div>
        <div><small>Total autorizado</small><strong>{money(summary.data.total, summary.data.currency)}</strong></div>
        <div><small>Pagado</small><strong>{money(summary.data.paid, summary.data.currency)}</strong></div>
        <div><small>Saldo pendiente</small><strong>{money(summary.data.outstanding, summary.data.currency)}</strong></div>
        <div><small>Estado</small><strong>{summary.data.state}</strong></div>
      </div>
      {cashCatalog.isError && canCollect && <p className="form-error">No se pudieron cargar las cajas abiertas y los medios de pago de esta sucursal.</p>}
      {summary.data.outstanding > 0 && canCollect && <>
        <div className="form-grid">
          <label>Sesión de caja abierta
            <select value={cashSessionId} onChange={event => setCashSessionId(event.target.value)} disabled={!cashCatalog.data?.openSessions.length}>
              <option value="">Seleccionar sesión</option>
              {(cashCatalog.data?.openSessions ?? []).map(session => <option key={session.id} value={session.id}>
                {cashSessionLabel(session, cashBoxLabels(cashCatalog.data?.boxes ?? []))}
              </option>)}
            </select>
          </label>
          <label>Medio de pago
            <select value={paymentMethodId} onChange={event => setPaymentMethodId(event.target.value)} disabled={!methods.length}>
              <option value="">Seleccionar medio</option>
              {methods.map(method => <option key={method.id} value={method.id}>{method.name}</option>)}
            </select>
          </label>
          <label>Importe de la seña / cobro
            <input type="number" min="0.01" max={summary.data.outstanding} step="0.01" value={amount}
              onChange={event => setAmount(event.target.value)} />
          </label>
        </div>
        <p className="field-hint">Clave idempotente: <code>{idempotencyKey}</code>. Si se interrumpe la respuesta, reintentá sin cambiar el importe ni el medio de pago.</p>
        <button type="button" disabled={collect.isPending || !cashSessionId || !paymentMethodId
          || !Number.isFinite(Number(amount)) || Number(amount) <= 0 || Math.abs(Number(amount) * 100 - Math.round(Number(amount) * 100)) > 0.0000001 || Number(amount) > summary.data.outstanding}
          onClick={() => { setError(""); setNotice(""); collect.mutate(); }}>
          {collect.isPending ? "Registrando cobro…" : "Registrar seña / cobro"}
        </button>
        {!cashCatalog.isLoading && !(cashCatalog.data?.openSessions.length) && <p className="field-hint">No hay una sesión de caja abierta en esta sucursal.</p>}
        {!cashCatalog.isLoading && methods.length === 0 && <p className="field-hint">No hay medios internos habilitados. Los medios que requieren confirmación externa deben cobrarse desde su circuito integrado.</p>}
      </>}
      {summary.data.outstanding === 0 && <p className="success-note">La cuenta de la orden está totalmente cancelada.</p>}
      {summary.data.outstanding > 0 && <p className="field-hint">Si la entrega se autoriza con saldo pendiente, el importe queda registrado en la cuenta corriente del cliente.</p>}
      {summary.data.payments.length > 0 && <div className="table-wrap">
        <table><thead><tr><th>Fecha</th><th>Medio</th><th>Referencia</th><th>Importe</th></tr></thead>
          <tbody>{summary.data.payments.map(payment => <tr key={payment.id}>
            <td>{payment.confirmedAt ? new Date(payment.confirmedAt).toLocaleString("es-AR") : "—"}</td>
            <td>{payment.paymentMethod}</td><td>{publicText(payment.reference)}</td>
            <td>{money(payment.amount, payment.currency)}</td>
          </tr>)}</tbody>
        </table>
      </div>}
    </>}
    {notice && <p className="success-note">{notice}</p>}
    {error && <p className="form-error" role="alert">{error}</p>}
    {canCollect && <p className="field-hint">Mercado Pago Point requiere confirmación externa y se opera desde Ventas y Caja; no se registra manualmente como cobrado aquí.</p>}
  </section>;
}
