import { useCallback, useEffect, useState, type FormEvent } from "react";
import { ApiError, apiRequest } from "../../api/client";

type ArcaConfig = {
  cuitEmisor: string | null; razonSocial: string | null; condicionIva: string | null;
  puntoVenta: number | null; domicilioFiscal: string | null; ambiente: string;
  certificadoNumeroSerie: string | null; certificadoValidoHasta: string | null;
  certificadoVerificado: boolean; claveVerificada: boolean; wsaaVerificado: boolean;
  wsfev1Verificado: boolean; estado: string; emisionHabilitada: boolean;
  ultimaVerificacionEn: string | null; renovacionPendiente: boolean;
  certificadoPendienteNumeroSerie: string | null; certificadoPendienteValidoHasta: string | null;
};
type Terminal = { id: string; model: string; posId: string | null; storeId: string | null; externalPosId: string | null; operatingMode: string };
type TerminalPage = { terminals: Terminal[]; total: number; offset: number; limit: number };
type Assignment = { id: string; branchId: string; boxId: string; terminalId: string; model: string; operatingMode: string; state: string; active: boolean };
type Settlement = { reportId: string; totalLines: number; matchedLines: number; observedLines: number; state: string; replayed: boolean };\ntype SettlementDetail = { lineNumber: number; sourceId: string | null; orderId: string | null; externalReference: string | null; description: string | null; grossAmount: number; mpFee: number; netCredit: number; netDebit: number; state: string; note: string | null };

function messageOf(error: unknown): string {
  return error instanceof ApiError ? error.message : error instanceof Error ? error.message : "No se pudo completar la operación.";
}

export function IntegrationsPage() {
  const [arca, setArca] = useState<ArcaConfig | null>(null);
  const [form, setForm] = useState({ cuitEmisor: "", razonSocial: "", condicionIva: "", puntoVenta: "1", domicilioFiscal: "" });
  const [certificate, setCertificate] = useState<File | null>(null);
  const [privateKey, setPrivateKey] = useState<File | null>(null);
  const [terminals, setTerminals] = useState<Terminal[]>([]);
  const [assignments, setAssignments] = useState<Assignment[]>([]);
  const [settlement, setSettlement] = useState({ reportReference: "", fileName: "", currency: "ARS", periodStart: "", periodEnd: "", csvContent: "" });
  const [lastImport, setLastImport] = useState<Settlement | null>(null);\n  const [settlementDetails, setSettlementDetails] = useState<SettlementDetail[]>([]);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");

  const refresh = useCallback(async () => {
    setLoading(true); setError("");
    try {
      const config = await apiRequest<ArcaConfig>("/admin/integrations/arca/configuration");
      setArca(config);
      setForm({ cuitEmisor: config.cuitEmisor ?? "", razonSocial: config.razonSocial ?? "",
        condicionIva: config.condicionIva ?? "", puntoVenta: String(config.puntoVenta ?? 1),
        domicilioFiscal: config.domicilioFiscal ?? "" });
    } catch (reason) { setError(messageOf(reason)); }
    finally { setLoading(false); }
  }, []);

  const refreshPoint = useCallback(async () => {
    try {
      const [page, linked] = await Promise.all([
        apiRequest<TerminalPage>("/point-terminals?offset=0&limit=50"),
        apiRequest<Assignment[]>("/point-terminals/assignments")
      ]);
      setTerminals(page.terminals); setAssignments(linked);
    } catch (reason) { setError(messageOf(reason)); }
  }, []);

  useEffect(() => { void refresh(); void refreshPoint(); }, [refresh, refreshPoint]);

  async function run(action: () => Promise<void>, success: string) {
    setBusy(true); setError(""); setNotice("");
    try { await action(); setNotice(success); await refresh(); }
    catch (reason) { setError(messageOf(reason)); }
    finally { setBusy(false); }
  }

  async function saveArca(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    await run(async () => {
      await apiRequest("/admin/integrations/arca/configuration", { method: "PUT", body: JSON.stringify({
        cuitEmisor: form.cuitEmisor.trim(), razonSocial: form.razonSocial.trim(),
        condicionIva: form.condicionIva.trim(), puntoVenta: Number(form.puntoVenta),
        domicilioFiscal: form.domicilioFiscal.trim()
      }) });
    }, "Datos fiscales guardados. La conexión y la emisión siguen bloqueadas hasta completar las verificaciones.");
  }

  async function uploadCredentials() {
    if (!certificate || !privateKey) return;
    await run(async () => {
      const body = new FormData(); body.append("certificate", certificate); body.append("privateKey", privateKey);
      await apiRequest("/admin/integrations/arca/credentials", { method: "POST", body });
      setCertificate(null); setPrivateKey(null);
    }, "Credenciales cargadas como renovación pendiente. Todavía deben verificarse contra ARCA.");
  }

  async function verifyArca() {
    await run(async () => {
      const result = await apiRequest<{ message?: string; status?: string }>("/admin/integrations/arca/verify", { method: "POST" });
      setNotice(result.message ?? "Verificación remota completada.");
    }, "Verificación de ARCA procesada.");
  }

  async function toggleIssuance(enable: boolean) {
    await run(async () => {
      await apiRequest(`/admin/integrations/arca/issuance/${enable ? "enable" : "disable"}`, { method: "POST" });
    }, enable ? "Emisión habilitada únicamente en homologación." : "Emisión fiscal deshabilitada.");
  }

  async function loadTerminals() {
    setBusy(true); setError(""); setNotice("");
    try { await refreshPoint(); setNotice("Listado de terminales actualizado desde Mercado Pago."); }
    finally { setBusy(false); }
  }

  async function importSettlement(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    await run(async () => {
      const result = await apiRequest<Settlement>("/point-settlements/imports", { method: "POST", body: JSON.stringify({
        ...settlement, periodStart: new Date(settlement.periodStart).toISOString(),
        periodEnd: new Date(settlement.periodEnd).toISOString()
      }) });
      setLastImport(result);
    }, "Archivo de liquidación importado. Revisá los registros conciliados y pendientes.");
  }

  async function unlink(terminalId: string) {
    await run(async () => {
      await apiRequest(`/point-terminals/${encodeURIComponent(terminalId)}/link`, { method: "DELETE" });
      await refreshPoint();
    }, "Terminal desvinculada.");
  }

  return <section className="workspace-page">
    <div className="workspace-heading"><div><p className="eyebrow">SERVICIOS EXTERNOS</p><h1>Integraciones fiscales y de cobro</h1>
      <p className="muted">El sistema administra la configuración y el seguimiento. La comunicación con ARCA y Mercado Pago se realiza mediante sus servicios API.</p></div></div>
    {error && <p className="form-error" role="alert">{error}</p>}
    {notice && <p className="success-note" role="status">{notice}</p>}
    {loading ? <div className="empty-state">Consultando configuración…</div> : <>
      <div className="data-panel">
        <h2>ARCA · Datos del emisor</h2>
        <p className="field-hint">La instalación opera en homologación. Guardar datos reinicia las verificaciones y mantiene deshabilitada la emisión.</p>
        <div className="form-grid">
          <div><strong>Estado:</strong> {arca?.estado ?? "INCOMPLETA"}</div>
          <div><strong>Ambiente:</strong> {arca?.ambiente ?? "HOMOLOGACION"}</div>
          <div><strong>Certificado:</strong> {arca?.certificadoVerificado ? "Verificado" : "Pendiente"}</div>
          <div><strong>Clave:</strong> {arca?.claveVerificada ? "Verificada" : "Pendiente"}</div>
          <div><strong>WSAA:</strong> {arca?.wsaaVerificado ? "Conectado" : "Sin verificar"}</div>
          <div><strong>WSFEv1:</strong> {arca?.wsfev1Verificado ? "Conectado" : "Sin verificar"}</div>
          <div><strong>Emisión:</strong> {arca?.emisionHabilitada ? "Habilitada en homologación" : "Bloqueada"}</div>
          <div><strong>Renovación pendiente:</strong> {arca?.renovacionPendiente ? "Sí" : "No"}</div>
        </div>
        <form className="customer-form" onSubmit={saveArca}><div className="form-grid">
          <label>CUIT emisor<input required inputMode="numeric" minLength={11} maxLength={11} value={form.cuitEmisor} onChange={e => setForm({...form,cuitEmisor:e.target.value})}/></label>
          <label>Razón social<input required maxLength={160} value={form.razonSocial} onChange={e => setForm({...form,razonSocial:e.target.value})}/></label>
          <label>Condición frente al IVA<input required maxLength={40} value={form.condicionIva} onChange={e => setForm({...form,condicionIva:e.target.value})}/></label>
          <label>Punto de venta<input required type="number" min="1" max="99998" value={form.puntoVenta} onChange={e => setForm({...form,puntoVenta:e.target.value})}/></label>
          <label>Domicilio fiscal<input required maxLength={240} value={form.domicilioFiscal} onChange={e => setForm({...form,domicilioFiscal:e.target.value})}/></label>
        </div><button type="submit" disabled={busy}>Guardar datos fiscales</button></form>
        <div className="form-grid">
          <label>Certificado X.509 (PEM)<input type="file" accept=".pem,.crt,.cer" onChange={e => setCertificate(e.target.files?.[0] ?? null)}/></label>
          <label>Clave privada (PEM)<input type="file" accept=".pem,.key" onChange={e => setPrivateKey(e.target.files?.[0] ?? null)}/></label>
        </div>
        <div className="button-row">
          <button type="button" disabled={busy || !certificate || !privateKey} onClick={() => void uploadCredentials()}>Cargar credenciales</button>
          <button type="button" className="button-secondary" disabled={busy || !form.cuitEmisor} onClick={() => void verifyArca()}>Verificar con ARCA</button>
          <button type="button" className="button-secondary" disabled={busy || !arca?.emisionHabilitada} onClick={() => void toggleIssuance(false)}>Bloquear emisión</button>
          <button type="button" disabled={busy || !arca?.certificadoVerificado || !arca?.wsaaVerificado || !arca?.wsfev1Verificado || arca?.renovacionPendiente} onClick={() => void toggleIssuance(true)}>Habilitar homologación</button>
        </div>
        <p className="field-hint">Las credenciales nunca se vuelven a mostrar. La habilitación solo permite pruebas en homologación; no activa producción.</p>
      </div>

      <div className="data-panel">
        <h2>Mercado Pago Point · Terminales</h2>
        <p className="field-hint">La consulta obtiene las terminales desde la cuenta configurada. La vinculación a sucursal y caja requiere una cuenta Point activa en sandbox y se administra de forma controlada.</p>
        <button type="button" className="button-secondary" disabled={busy} onClick={() => void loadTerminals()}>Actualizar terminales</button>
        <div className="table-scroll"><table className="data-table"><thead><tr><th>Terminal</th><th>Modelo</th><th>POS</th><th>Modo</th><th>Vinculación</th><th>Acción</th></tr></thead><tbody>
          {terminals.map(t => { const linked = assignments.find(a => a.terminalId === t.id); return <tr key={t.id}><td>{t.id}</td><td>{t.model}</td><td>{t.posId ?? "—"}</td><td>{t.operatingMode}</td><td>{linked ? `Sucursal ${linked.branchId} · Caja ${linked.boxId}` : "Sin vincular"}</td><td>{linked ? <button type="button" className="button-secondary compact" disabled={busy} onClick={() => void unlink(t.id)}>Desvincular</button> : "—"}</td></tr>; })}
          {terminals.length === 0 && <tr><td colSpan={6}>No hay terminales disponibles o la cuenta todavía no está configurada.</td></tr>}
        </tbody></table></div>
      </div>

      <div className="data-panel">
        <h2>Mercado Pago · Importar liquidación</h2>
        <p className="field-hint">Importá el CSV descargado desde Mercado Pago para comparar liquidaciones y operaciones registradas. El archivo no se envía a una API externa.</p>
        <form className="customer-form" onSubmit={importSettlement}><div className="form-grid">
          <label>Referencia del informe<input required maxLength={160} value={settlement.reportReference} onChange={e=>setSettlement({...settlement,reportReference:e.target.value})}/></label>
          <label>Nombre del archivo<input maxLength={240} value={settlement.fileName} onChange={e=>setSettlement({...settlement,fileName:e.target.value})}/></label>
          <label>Moneda<select value={settlement.currency} onChange={e=>setSettlement({...settlement,currency:e.target.value})}><option>ARS</option><option>USD</option><option>BRL</option><option>UYU</option></select></label>
          <label>Desde<input required type="datetime-local" value={settlement.periodStart} onChange={e=>setSettlement({...settlement,periodStart:e.target.value})}/></label>
          <label>Hasta<input required type="datetime-local" value={settlement.periodEnd} onChange={e=>setSettlement({...settlement,periodEnd:e.target.value})}/></label>
        </div><label>Contenido CSV<textarea required rows={7} maxLength={5000000} value={settlement.csvContent} onChange={e=>setSettlement({...settlement,csvContent:e.target.value})}/></label>
        <button type="submit" disabled={busy || !settlement.csvContent.trim()}>Importar y conciliar</button></form>
        {lastImport && <div className="data-panel"><h3>Resultado de la última importación</h3><p>Estado: {lastImport.state} · {lastImport.replayed ? "Importación repetida (sin duplicar)" : "Importación nueva"}</p><p>Filas: {lastImport.totalLines} · Conciliadas: {lastImport.matchedLines} · Observadas: {lastImport.observedLines}</p><button type="button" className="button-secondary" disabled={busy} onClick={async()=>{setBusy(true);setError("");try{setSettlementDetails(await apiRequest<SettlementDetail[]>(`/point-settlements/reports/${lastImport.reportId}/details`));}catch(reason){setError(messageOf(reason));}finally{setBusy(false);}}}>Ver detalle</button>{settlementDetails.length>0 && <div className="table-scroll"><table className="data-table"><thead><tr><th>Línea</th><th>Referencia</th><th>Bruto</th><th>Neto acreditado</th><th>Neto debitado</th><th>Estado</th><th>Observación</th></tr></thead><tbody>{settlementDetails.map(d=><tr key={d.lineNumber}><td>{d.lineNumber}</td><td>{d.externalReference ?? d.sourceId ?? d.orderId ?? "—"}</td><td>{d.grossAmount}</td><td>{d.netCredit}</td><td>{d.netDebit}</td><td>{d.state}</td><td>{d.note ?? "—"}</td></tr>)}</tbody></table></div>}</div>}
      </div>
    </>}
  </section>;
}
