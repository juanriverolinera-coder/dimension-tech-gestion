import { publicText } from "../../lib/publicText";
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError } from "../../api/client";
import {
  custodiesForOrder, reservationsForOrder, releaseReservation,
  resolveCustody, withdrawReservation
} from "../inventory/inventoryApi";
import type { Intervention } from "./workshopApi";

export function WorkshopCustodyPanel({ orderId, interventions, canWithdraw, canRelease }: {
  orderId: string;
  interventions: Intervention[];
  canWithdraw: boolean;
  canRelease: boolean;
}) {
  const client = useQueryClient();
  const [interventionByReservation, setInterventionByReservation] = useState<Record<string, string>>({});
  const [withdrawalQuantity, setWithdrawalQuantity] = useState<Record<string, string>>({});
  const [withdrawalReason, setWithdrawalReason] = useState<Record<string, string>>({});
  const [releaseReason, setReleaseReason] = useState<Record<string, string>>({});
  const [resolutionQuantity, setResolutionQuantity] = useState<Record<string, string>>({});
  const [resolutionReason, setResolutionReason] = useState<Record<string, string>>({});
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");

  const reservations = useQuery({
    queryKey: ["inventory-reservations", orderId],
    queryFn: () => reservationsForOrder(orderId)
  });
  const custodies = useQuery({
    queryKey: ["inventory-custodies", orderId],
    queryFn: () => custodiesForOrder(orderId)
  });

  const refresh = async () => {
    await Promise.all([
      client.invalidateQueries({ queryKey: ["inventory-reservations", orderId] }),
      client.invalidateQueries({ queryKey: ["inventory-custodies", orderId] }),
      client.invalidateQueries({ queryKey: ["order-spare-parts", orderId] }),
      client.invalidateQueries({ queryKey: ["stock"] })
    ]);
  };
  const reportError = (reason: unknown, fallback: string) => {
    setNotice("");
    setError(reason instanceof ApiError ? reason.message : fallback);
  };

  const withdraw = useMutation({
    mutationFn: ({ id, interventionId, quantity, reason }: { id: string; interventionId: string; quantity: number; reason: string }) =>
      withdrawReservation(id, interventionId, quantity, reason),
    onSuccess: async () => {
      setError(""); setNotice("Retiro físico registrado. El repuesto quedó bajo custodia del taller.");
      await refresh();
    },
    onError: (reason) => reportError(reason, "No se pudo registrar el retiro físico.")
  });
  const resolve = useMutation({
    mutationFn: ({ id, action, quantity, reason }: { id: string; action: "CONSUMIR" | "DEVOLVER" | "CUARENTENA"; quantity: number; reason: string }) =>
      resolveCustody(id, action, quantity, reason),
    onSuccess: async (_result, variables) => {
      setError("");
      setNotice(variables.action === "CONSUMIR"
        ? "Consumo definitivo registrado sin descontar el stock por segunda vez."
        : variables.action === "DEVOLVER"
          ? "Repuesto devuelto físicamente al almacenamiento."
          : "Unidad defectuosa bloqueada en cuarentena; el requerimiento se recalculó según el stock utilizable y el faltante real.");
      await refresh();
    },
    onError: (reason) => reportError(reason, "No se pudo resolver la custodia.")
  });
  const release = useMutation({
    mutationFn: ({ id, reason }: { id: string; reason: string }) => releaseReservation(id, reason),
    onSuccess: async () => {
      setError(""); setNotice("Saldo nunca retirado: reserva liberada administrativamente.");
      await refresh();
    },
    onError: (reason) => reportError(reason, "No se pudo liberar la reserva.")
  });

  return <section className="data-panel" style={{ marginTop: 16 }}>
    <div className="data-panel-heading"><strong>Retiro físico y custodia de repuestos</strong></div>
    <p className="muted">Reservado es una asignación administrativa. El retiro registra la salida física; después cada unidad se consume, se devuelve al depósito o se envía a cuarentena.</p>
    {reservations.isPending && <p className="empty-state">Cargando reservas…</p>}
    {reservations.isError && <p className="form-error">No se pudieron cargar las reservas.</p>}
    {reservations.data?.map((item) => {
      const interventionId = item.interventionId ?? interventionByReservation[item.id] ?? "";
      const quantity = Number(withdrawalQuantity[item.id] ?? "1");
      const reason = withdrawalReason[item.id] ?? "";
      const releaseWhy = releaseReason[item.id] ?? "";
      return <article className="operation-row" key={item.id}>
        <div className="operation-row-main">
          <strong>Reserva · {item.state}</strong>
          <p className="muted">Cantidad: {item.quantity} · Reservado sin retirar: {item.remainingQuantity} · Retirado total: {item.withdrawnQuantity}</p>
          <p className="muted">En custodia: {item.custodyPendingQuantity} · Consumido: {item.consumedQuantity} · Devuelto: {item.returnedQuantity} · Cuarentena: {item.quarantineQuantity} · Liberado: {item.releasedQuantity}</p>
          {item.remainingQuantity > 0 && item.state === "activa" && canWithdraw && <div className="form-grid">
            <div><label htmlFor={`withdraw-intervention-${item.id}`}>Intervención para el retiro</label>
              <select id={`withdraw-intervention-${item.id}`} value={interventionId} disabled={Boolean(item.interventionId)}
                onChange={(e) => setInterventionByReservation((v) => ({ ...v, [item.id]: e.target.value }))}>
                <option value="">Seleccionar intervención</option>
                {interventions.filter((x) => !["COMPLETADA", "CANCELADA"].includes(x.state)).map((x) => <option key={x.id} value={x.id}>{x.type} · {x.description}</option>)}
              </select>
            </div>
            <div><label htmlFor={`withdraw-qty-${item.id}`}>Cantidad a retirar</label>
              <input id={`withdraw-qty-${item.id}`} type="number" min="0.0001" step="0.0001" max={item.remainingQuantity}
                value={withdrawalQuantity[item.id] ?? "1"} onChange={(e) => setWithdrawalQuantity((v) => ({ ...v, [item.id]: e.target.value }))}/>
            </div>
            <div className="form-span"><label htmlFor={`withdraw-reason-${item.id}`}>Motivo del retiro</label>
              <input id={`withdraw-reason-${item.id}`} value={reason} onChange={(e) => setWithdrawalReason((v) => ({ ...v, [item.id]: e.target.value }))} placeholder="Retiro para intervención"/>
            </div>
            <div className="form-span"><button type="button" disabled={withdraw.isPending || !interventionId || !Number.isFinite(quantity) || quantity <= 0 || quantity > item.remainingQuantity || !reason.trim()}
              onClick={() => withdraw.mutate({ id: item.id, interventionId, quantity, reason: reason.trim() })}>Retirar al taller</button></div>
          </div>}
          {item.remainingQuantity > 0 && item.state === "activa" && canRelease && <div className="form-grid">
            <div className="form-span"><label htmlFor={`release-reason-${item.id}`}>Motivo para liberar solo el saldo no retirado</label>
              <input id={`release-reason-${item.id}`} value={releaseWhy} onChange={(e) => setReleaseReason((v) => ({ ...v, [item.id]: e.target.value }))}/>
            </div>
            <div className="form-span"><button type="button" className="button-secondary" disabled={release.isPending || !releaseWhy.trim()}
              onClick={() => release.mutate({ id: item.id, reason: releaseWhy.trim() })}>Liberar saldo no retirado</button></div>
          </div>}
        </div>
      </article>;
    })}
    <div className="data-panel-heading" style={{ marginTop: 16 }}><strong>Unidades retiradas bajo custodia</strong></div>
    {custodies.isPending && <p className="empty-state">Cargando custodias…</p>}
    {custodies.isError && <p className="form-error">No se pudieron cargar las custodias.</p>}
    {!custodies.isPending && custodies.data?.length === 0 && <p className="empty-state">Todavía no hay retiros físicos.</p>}
    {custodies.data?.map((item) => {
      const quantity = Number(resolutionQuantity[item.id] ?? String(item.pendingQuantity));
      const reason = resolutionReason[item.id] ?? "";
      return <article className="operation-row" key={item.id}>
        <div className="operation-row-main">
          <strong>{item.productName} · {publicText(item.sku)} · {item.state}</strong>
          <p className="muted">Retirado: {item.withdrawnQuantity} · Pendiente: {item.pendingQuantity} · Consumido: {item.consumedQuantity} · Devuelto: {item.returnedQuantity} · Cuarentena: {item.quarantineQuantity}</p>
          <p className="muted">Intervención: {interventions.find((x) => x.id === item.interventionId)?.description ?? "Intervención anterior"}</p>
          {item.pendingQuantity > 0 && canWithdraw && <div className="form-grid">
            <div><label htmlFor={`custody-qty-${item.id}`}>Cantidad a resolver</label>
              <input id={`custody-qty-${item.id}`} type="number" min="0.0001" step="0.0001" max={item.pendingQuantity}
                value={resolutionQuantity[item.id] ?? String(item.pendingQuantity)} onChange={(e) => setResolutionQuantity((v) => ({ ...v, [item.id]: e.target.value }))}/>
            </div>
            <div className="form-span"><label htmlFor={`custody-reason-${item.id}`}>Motivo / observación</label>
              <input id={`custody-reason-${item.id}`} value={reason} onChange={(e) => setResolutionReason((v) => ({ ...v, [item.id]: e.target.value }))} placeholder="Instalado, no utilizado o defectuoso"/>
            </div>
            <div className="form-span">
              <div className="inline-actions">
                <button type="button" disabled={resolve.isPending || !Number.isFinite(quantity) || quantity <= 0 || quantity > item.pendingQuantity || !reason.trim()}
                  onClick={() => resolve.mutate({ id: item.id, action: "CONSUMIR", quantity, reason: reason.trim() })}>Consumir</button>
                <button type="button" className="button-secondary" disabled={resolve.isPending || !Number.isFinite(quantity) || quantity <= 0 || quantity > item.pendingQuantity || !reason.trim()}
                  onClick={() => resolve.mutate({ id: item.id, action: "DEVOLVER", quantity, reason: reason.trim() })}>Devolver al depósito</button>
                <button type="button" className="button-secondary" disabled={resolve.isPending || !Number.isFinite(quantity) || quantity <= 0 || quantity > item.pendingQuantity || !reason.trim()}
                  onClick={() => resolve.mutate({ id: item.id, action: "CUARENTENA", quantity, reason: reason.trim() })}>Defectuoso / cuarentena</button>
              </div>
            </div>
          </div>}
        </div>
      </article>;
    })}
    {error && <p className="form-error" role="alert">{error}</p>}
    {notice && <p className="success-note" role="status">{notice}</p>}
  </section>;
}
