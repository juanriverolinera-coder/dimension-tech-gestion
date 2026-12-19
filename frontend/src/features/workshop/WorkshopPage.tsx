import { publicText } from "../../lib/publicText";
import { PrintableDocument } from "../branding/Branding";
import { useState } from "react";
import { SparePartsPanel } from "../spare-parts/SparePartsPanel";
import { WorkshopCustodyPanel } from "./WorkshopCustodyPanel";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, apiRequest } from "../../api/client";
import {
  orderCatalog, ordersForBranch, employeesForBranch, listInterventions, createIntervention,
  assignEmployee, startIntervention, pauseIntervention, completeIntervention, listQuality,
  createQuality, recordQuality, finalizeQuality, tariffsForBranch, getBudget, createBudget,
  authorizeBudget, approveQualityException, type Intervention, type QualityControl
} from "./workshopApi";

export function WorkshopPage({ permissions, onBack }: { permissions: string[]; onBack(): void }) {
  const client = useQueryClient();
  const canLoadCatalog = ["ordenes.ver", "intervenciones.ver", "intervenciones.crear"].some(code => permissions.includes(code));
  const catalog = useQuery({ queryKey: ["workshop-catalog"], queryFn: orderCatalog, enabled: canLoadCatalog });
  const [branchId, setBranchId] = useState("");
  const [orderId, setOrderId] = useState("");
  const [interventionType, setInterventionType] = useState("DIAGNOSTICO");
  const [description, setDescription] = useState("");
  const [employeeByIntervention, setEmployeeByIntervention] = useState<Record<string, string>>({});
  const [notes, setNotes] = useState("");
  const [qualityNotes, setQualityNotes] = useState<Record<string, string>>({});
  const [qualityExceptionReasons, setQualityExceptionReasons] = useState<Record<string, string>>({});
  const [selectedTestResults, setSelectedTestResults] = useState<Record<string, string>>({});
  const [tariffDetailId, setTariffDetailId] = useState("");
  const [quantity, setQuantity] = useState("1");
  const [conditions, setConditions] = useState("");
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [busyAction, setBusyAction] = useState(false);

  const branches = catalog.data?.branches ?? [];
  const activeBranch = branchId || branches[0]?.id || "";
  const branchPermissions = useQuery({
    queryKey: ["workshop-permissions", activeBranch],
    queryFn: () => apiRequest<string[]>(`/auth/me/permissions?branchId=${encodeURIComponent(activeBranch)}`),
    enabled: Boolean(activeBranch)
  });
  const effectivePermissions = activeBranch ? branchPermissions.data ?? [] : permissions;
  const hasPermission = (code: string) => effectivePermissions.includes(code);
  const orders = useQuery({ queryKey: ["workshop-orders", activeBranch], queryFn: () => ordersForBranch(activeBranch), enabled: Boolean(activeBranch) && branchPermissions.isSuccess && hasPermission("intervenciones.ver") });
  const activeOrder = orderId || orders.data?.[0]?.id || "";
  const interventions = useQuery({ queryKey: ["interventions", activeOrder], queryFn: () => listInterventions(activeOrder), enabled: Boolean(activeOrder) && hasPermission("intervenciones.ver") });
  const employees = useQuery({ queryKey: ["intervention-employees", activeBranch], queryFn: () => employeesForBranch(activeBranch), enabled: Boolean(activeBranch) && hasPermission("intervenciones.asignar") });
  const quality = useQuery({ queryKey: ["quality", activeOrder], queryFn: () => listQuality(activeOrder), enabled: Boolean(activeOrder) && hasPermission("calidad.ver") });
  const tariffs = useQuery({ queryKey: ["tariffs", activeBranch], queryFn: () => tariffsForBranch(activeBranch), enabled: Boolean(activeBranch) && hasPermission("presupuestos.crear") });
  const budget = useQuery({ queryKey: ["budget", activeOrder], queryFn: () => getBudget(activeOrder), enabled: Boolean(activeOrder) && hasPermission("presupuestos.ver"), retry: false });

  const refresh = async () => {
    await Promise.all([
      client.invalidateQueries({ queryKey: ["interventions", activeOrder] }),
      client.invalidateQueries({ queryKey: ["inventory-reservations", activeOrder] }),
      client.invalidateQueries({ queryKey: ["inventory-custodies", activeOrder] }),
      client.invalidateQueries({ queryKey: ["order-spare-parts", activeOrder] }),
      client.invalidateQueries({ queryKey: ["quality", activeOrder] }),
      client.invalidateQueries({ queryKey: ["budget", activeOrder] })
    ]);
  };
  const run = async (action: () => Promise<unknown>, success: string) => {
    setError(""); setNotice("");
    if (busyAction) return;
    setBusyAction(true);
    try { await action(); await refresh(); setNotice(success); }
    catch (reason) { setError(reason instanceof ApiError ? reason.message : "No se pudo completar la operación."); }
    finally { setBusyAction(false); }
  };

  const createInterventionMutation = useMutation({
    mutationFn: () => createIntervention(activeOrder, { type: interventionType, description, priority: "NORMAL" }),
    onSuccess: async () => { setDescription(""); setNotice("Intervención creada."); await refresh(); },
    onError: (reason) => setError(reason instanceof ApiError ? reason.message : "No se pudo crear la intervención.")
  });
  const createQualityMutation = useMutation({
    mutationFn: () => createQuality(activeOrder, null),
    onSuccess: async () => { setNotice("Control de calidad creado con la lista vigente de pruebas."); await refresh(); },
    onError: (reason) => setError(reason instanceof ApiError ? reason.message : "No se pudo crear el control.")
  });
  const currentTariff = tariffs.data?.find((item) => item.defaultTariff && item.currentVersion) ?? tariffs.data?.find((item) => item.currentVersion);
  const tariffDetails = currentTariff?.currentVersion?.details.filter((item) => item.active) ?? [];

  return <section className="workspace-page">
    <div className="workspace-heading"><div><p className="eyebrow">OPERACIÓN · TALLER</p><h1>Seguimiento técnico</h1><p className="muted">Intervenciones, presupuestos y controles de calidad por orden.</p></div><button className="button-secondary" onClick={onBack}>Volver al resumen</button></div>
    {catalog.isPending && <p className="empty-state">Cargando sucursales autorizadas…</p>}
    {catalog.isError && <p className="form-error">No se pudo cargar el catálogo de sucursales.</p>}
    {branchPermissions.isError && <p className="form-error">No se pudieron verificar los permisos para la sucursal seleccionada.</p>}
    {orders.isError && <p className="form-error">{orders.error instanceof ApiError ? orders.error.message : "No se pudo cargar la cola del taller."}</p>}
    {activeBranch && branchPermissions.isPending && <p className="empty-state">Verificando permisos de la sucursal…</p>}
    {catalog.data && <div className="data-panel">
      <div className="form-grid">
        <div><label htmlFor="workshop-branch">Sucursal</label><select id="workshop-branch" value={activeBranch} onChange={(e) => { setBranchId(e.target.value); setOrderId(""); }}><option value="">Seleccionar</option>{branches.map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}</select></div>
        <div><label htmlFor="workshop-order">Orden</label><select id="workshop-order" value={activeOrder} onChange={(e) => setOrderId(e.target.value)}><option value="">Seleccionar orden</option>{orders.data?.map((o) => <option key={o.id} value={o.id}>{o.number} · {o.statusCode}</option>)}</select></div>
      </div>
    </div>}
    {activeBranch && orders.isPending && <p className="empty-state">Cargando cola del taller…</p>}
    {!activeOrder && !orders.isPending && <p className="empty-state">No hay órdenes pendientes de taller para esta sucursal.</p>}
    {activeOrder && <>
      <SparePartsPanel branch={activeBranch} orderId={activeOrder} origin="TALLER" canCreate={hasPermission("intervenciones.crear")} canApprove={hasPermission("compras.aprobar")} canReserve={hasPermission("inventario.reservar")} interventions={interventions.data ?? []} />
      {hasPermission("inventario.ver") && <WorkshopCustodyPanel
        orderId={activeOrder}
        interventions={interventions.data ?? []}
        canWithdraw={hasPermission("inventario.consumir")}
        canRelease={hasPermission("inventario.liberar")}
      />}
      {hasPermission("intervenciones.crear") && <div className="customer-create" style={{ marginTop: 16 }}>
        <strong>Crear intervención</strong><form className="customer-form" onSubmit={(e) => { e.preventDefault(); createInterventionMutation.mutate(); }}>
          <div className="form-grid"><div><label htmlFor="intervention-type">Tipo</label><select id="intervention-type" value={interventionType} onChange={(e) => setInterventionType(e.target.value)}><option>DIAGNOSTICO</option><option>REPARACION</option><option>MICROELECTRONICA</option><option>PRUEBAS</option></select></div>
            <div className="form-span"><label htmlFor="intervention-description">Descripción del trabajo *</label><textarea id="intervention-description" required value={description} onChange={(e) => setDescription(e.target.value)}/></div></div>
          <button disabled={createInterventionMutation.isPending || !description.trim() || !activeOrder}>Crear intervención</button>
        </form>
      </div>}
      <div className="data-panel"><div className="data-panel-heading"><strong>Intervenciones</strong><span>{interventions.data?.length ?? 0}</span></div>
        {interventions.isPending && <p className="empty-state">Cargando intervenciones…</p>}
        {interventions.isError && <p className="form-error">{interventions.error instanceof ApiError ? interventions.error.message : "No se pudieron cargar las intervenciones."}</p>}
        {!interventions.isPending && interventions.data?.length === 0 && <p className="empty-state">La orden todavía no tiene intervenciones registradas.</p>}
        {interventions.data?.map((item: Intervention) => <div className="operation-row" key={item.id}>
          <div><strong>{item.type} · {item.state}</strong><p>{item.description}</p>
            <p className="muted">Técnicos: {item.participants.filter(person => !person.unassignedAt).map(person => `${person.lastName}, ${person.firstName} (${person.function})`).join(" · ") || "Sin asignar"}</p>
            <details><summary>Historial de trabajo · {item.workPeriods.length} períodos</summary><ul>{item.workPeriods.map((period, index) => <li key={index}>{period.lastName}, {period.firstName} · {new Date(period.startedAt).toLocaleString("es-AR")} → {period.finishedAt ? new Date(period.finishedAt).toLocaleString("es-AR") : "En curso"}{period.reason ? ` · ${period.reason}` : ""}</li>)}</ul></details>
          </div>
          <div className="operation-actions">
            {hasPermission("intervenciones.asignar") && item.state !== "COMPLETADA" && <><select aria-label="Técnico asignado" value={employeeByIntervention[item.id] ?? ""} onChange={(e) => setEmployeeByIntervention((v) => ({ ...v, [item.id]: e.target.value }))}><option value="">Seleccionar técnico</option>{employees.data?.map((x) => <option key={x.id} value={x.id}>{x.lastName}, {x.firstName} · {x.employeeNumber}</option>)}</select>{employees.isError && <small className="form-error">No se pudo cargar el catálogo de técnicos.</small>}<button className="button-secondary compact" onClick={() => void run(() => assignEmployee(item.id, employeeByIntervention[item.id]), "Técnico asignado.")} disabled={!employeeByIntervention[item.id] || busyAction || item.participants.some(person => person.employeeId === employeeByIntervention[item.id] && !person.unassignedAt)}>Asignar</button></>}
            {hasPermission("intervenciones.trabajar") && item.state === "PENDIENTE" && <button className="button-secondary compact" onClick={() => void run(() => startIntervention(item.id), "Intervención iniciada.")} disabled={busyAction}>Iniciar</button>}
            {hasPermission("intervenciones.trabajar") && item.state === "PAUSADA" && <button className="button-secondary compact" onClick={() => void run(() => startIntervention(item.id), "Intervención reanudada.")} disabled={busyAction}>Reanudar</button>}
            {hasPermission("intervenciones.trabajar") && item.state === "EN_CURSO" && <button className="button-secondary compact" onClick={() => void run(() => pauseIntervention(item.id, "Pausa operativa"), "Intervención pausada.")} disabled={busyAction}>Pausar</button>}
            {hasPermission("intervenciones.trabajar") && ["EN_CURSO", "PAUSADA"].includes(item.state) && <button className="button-secondary compact" onClick={() => void run(() => completeIntervention(item.id, notes), "Intervención completada.")} disabled={busyAction}>Completar</button>}
          </div>
        </div>)}
        {hasPermission("intervenciones.trabajar") && <div className="search-bar"><label htmlFor="work-notes">Nota de cierre / pausa</label><input id="work-notes" value={notes} onChange={(e) => setNotes(e.target.value)} maxLength={500}/></div>}
      </div>

      {hasPermission("presupuestos.crear") && <div className="customer-create" style={{ marginTop: 16 }}>
        <strong>Presupuesto de mano de obra</strong>
        {tariffs.isPending ? <p className="empty-state">Cargando tarifas vigentes…</p> : tariffs.isError ? <p className="form-error">No se pudo consultar la tarifa autorizada.</p> : <>
          <p className="muted">{currentTariff ? `${currentTariff.name} · ${currentTariff.currentVersion?.currency}` : "No hay tarifa vigente disponible."}</p>
          <form className="customer-form" onSubmit={(e) => { e.preventDefault(); if (currentTariff) void run(() => createBudget(activeOrder, currentTariff.id, tariffDetailId, Number(quantity), conditions), "Nueva versión de presupuesto creada."); }}>
            <div className="form-grid"><div><label htmlFor="budget-work">Trabajo tarifado</label><select id="budget-work" value={tariffDetailId} onChange={(e) => setTariffDetailId(e.target.value)}><option value="">Seleccionar trabajo</option>{tariffDetails.map((d) => <option key={d.id} value={d.id}>{d.workCode} · {d.description} · {d.amount.toLocaleString("es-AR", { style: "currency", currency: currentTariff?.currentVersion?.currency ?? "ARS" })}</option>)}</select></div>
              <div><label htmlFor="budget-quantity">Cantidad</label><input id="budget-quantity" type="number" min="0.0001" step="0.0001" value={quantity} onChange={(e) => setQuantity(e.target.value)}/></div>
              <div className="form-span"><label htmlFor="budget-conditions">Condiciones</label><textarea id="budget-conditions" value={conditions} onChange={(e) => setConditions(e.target.value)}/></div></div>
            <button disabled={!currentTariff || !tariffDetailId || Number(quantity) <= 0 || busyAction}>Crear versión de presupuesto</button>
          </form>
        </>}
      </div>}
      {hasPermission("presupuestos.ver") && <div className="data-panel"><div className="data-panel-heading"><strong>Presupuesto vigente</strong><span>{budget.data?.status ?? "Sin presupuesto"}</span></div>
        {budget.isError && budget.error instanceof ApiError && budget.error.status === 404 ? <p className="empty-state">Todavía no hay presupuesto registrado para esta orden.</p> : budget.isError ? <p className="form-error">{budget.error instanceof ApiError ? budget.error.message : "No se pudo consultar el presupuesto."}</p> : budget.data && <><PrintableDocument label="Imprimir presupuesto"><p><strong>{budget.data.number} · versión {budget.data.version}</strong></p><h2>{budget.data.total.toLocaleString("es-AR", { style: "currency", currency: budget.data.currency })}</h2><ul>{budget.data.lines.map((line, i) => <li key={i}>{line.description} · {line.quantity} × {line.price}</li>)}</ul></PrintableDocument>
          {hasPermission("presupuestos.autorizar") && budget.data.status !== "AUTORIZADO" && <div className="operation-actions"><button onClick={() => void run(() => authorizeBudget(budget.data!.id, budget.data!.versionId, true), "Presupuesto autorizado.")} disabled={busyAction}>Autorizar</button><button className="button-secondary" onClick={() => void run(() => authorizeBudget(budget.data!.id, budget.data!.versionId, false), "Presupuesto rechazado.")} disabled={busyAction}>Rechazar</button></div>}
        </>}
      </div>}

      {hasPermission("calidad.crear") && <div className="customer-create" style={{ marginTop: 16 }}><strong>Control de calidad</strong><p className="muted">Crea el control con el catálogo de pruebas activo en el servidor.</p><button onClick={() => createQualityMutation.mutate()} disabled={createQualityMutation.isPending || (hasPermission("calidad.ver") && quality.isPending) || Boolean(quality.data?.some(control => !control.finishedAt))}>Iniciar control pre-entrega</button></div>}
      {hasPermission("calidad.ver") && <div className="data-panel"><div className="data-panel-heading"><strong>Controles de calidad</strong><span>{quality.data?.length ?? 0}</span></div>
        {quality.isError && <p className="form-error">{quality.error instanceof ApiError ? quality.error.message : "No se pudieron cargar los controles de calidad."}</p>}
        {quality.data?.map((control: QualityControl) => <div className="quality-control" key={control.id}><div className="data-panel-heading"><strong>{control.type} · {control.result}</strong><span>{control.finishedAt ? "Finalizado" : "Pendiente"}</span></div>
          {control.results.map((test) => <div className="quality-test" key={test.id}><div><strong>{test.name}{test.mandatory ? " *" : ""}</strong><small>{publicText(test.code)} · {test.result}</small></div>
            {hasPermission("calidad.registrar") && !control.finishedAt && <div className="operation-actions"><select aria-label={`Resultado ${test.name}`} value={selectedTestResults[test.id] ?? ""} onChange={(e) => setSelectedTestResults((v) => ({ ...v, [test.id]: e.target.value }))}><option value="">Seleccionar resultado</option><option value="APROBADO">Aprobado</option><option value="FALLIDO">Fallido</option><option value="NO_APLICA">No aplica</option></select><input aria-label={`Observaciones ${test.name}`} value={qualityNotes[test.id] ?? test.notes ?? ""} onChange={(e) => setQualityNotes((v) => ({ ...v, [test.id]: e.target.value }))} placeholder="Observaciones"/><button className="button-secondary compact" onClick={() => void run(() => recordQuality(control.id, test.id, selectedTestResults[test.id], qualityNotes[test.id] ?? ""), "Resultado registrado.")} disabled={!selectedTestResults[test.id]}>Guardar</button></div>}
          </div>)}
          {(() => {
            const failedMandatory = control.results.some(test => test.mandatory && ["FALLIDO", "NO_APLICA"].includes(test.result));
            return <>
              {!control.finishedAt && failedMandatory && <p className="field-hint">Hay pruebas obligatorias fallidas. Al finalizar, el control quedará rechazado y requerirá una excepción autorizada o una nueva revisión.</p>}
              {hasPermission("calidad.finalizar") && !control.finishedAt && <button onClick={() => void run(() => finalizeQuality(control.id), failedMandatory ? "Control finalizado como rechazado." : "Control finalizado como aprobado.")}> {failedMandatory ? "Finalizar como rechazado" : "Finalizar como aprobado"} </button>}
              {control.finishedAt && control.result === "RECHAZADO" && hasPermission("calidad.excepcion") && <>
                <label>Motivo de excepción autorizada<input value={qualityExceptionReasons[control.id] ?? ""} onChange={event => setQualityExceptionReasons(current => ({ ...current, [control.id]: event.target.value }))} maxLength={500}/></label>
                <button className="button-secondary" disabled={!qualityExceptionReasons[control.id]?.trim() || busyAction}
                  onClick={() => void run(async () => {
                    await approveQualityException(control.id, qualityExceptionReasons[control.id].trim());
                    setQualityExceptionReasons(current => { const next = { ...current }; delete next[control.id]; return next; });
                  }, "Excepción de calidad aprobada y auditada.")}>Aprobar excepción</button>
              </>}
            </>;
          })()}
        </div>)}
      </div>}
    </>}
    {error && <p className="form-error" role="alert">{error}</p>}{notice && <p className="success-note" role="status">{notice}</p>}
  </section>;
}
