import { useQuery, useQueryClient } from "@tanstack/react-query";
import { cashBoxLabels } from "../cash/cashLabels";
import { MercadoPagoSettings } from "./MercadoPagoSettings";
import { BranchPaymentRouting, type Routing } from "../configuration/BranchPaymentRouting";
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
type BranchOption = { id: string; code: string; name: string; status: string };
type CashBoxOption = { id: string; code: string; name: string; currency: string; state: string };
type CashCatalog = { boxes: CashBoxOption[] };
type TerminalPage = { terminals: Terminal[]; total: number; offset: number; limit: number };
type Assignment = { id: string; branchId: string; boxId: string; terminalId: string; model: string; operatingMode: string | null; state: string; active: boolean };
type Settlement = { reportId: string; totalLines: number; matchedLines: number; observedLines: number; state: string; replayed: boolean };
type FiscalPointOption = { configurationId: string; configurationEnvironment: string; configurationState: string; fiscalPointId: string; pointOfSale: number; pointEnvironment: string; active: boolean };
type FiscalCatalogEntry = { id: number; description: string; validFrom: string | null; validTo: string | null; voucherClass: string | null };
type IssuanceResult = { fiscalDocumentId: string; voucherNumber: number; status: string; payloadHash?: string; cae: string | null; caeDueDate: string | null; environment?: string; pointOfSale?: number; voucherType?: string; errorCode?: string | null; detailError?: string | null; lastArcaResult?: string | null; requestedAt?: string | null; finishedAt?: string | null };
type FiscalReference = {
  id: string; saleNumber: string | null; pointOfSale: number; voucherNumber: number | null;
  cae: string | null; voucherType: string; status: string; environment: string;
};

const fiscalNumber = (point: number, number: number) =>
  `${String(point).padStart(5, "0")}-${String(number).padStart(8, "0")}`;

type SettlementDetail = { lineNumber: number; sourceId: string | null; orderId: string | null; externalReference: string | null; description: string | null; grossAmount: number; mpFee: number; netCredit: number; netDebit: number; state: string; note: string | null };

function formatDate(value?: string | null) { return value ? new Date(value).toLocaleString("es-AR") : "—"; }

function messageOf(error: unknown): string {
  return error instanceof ApiError ? error.message : error instanceof Error ? error.message : "No se pudo completar la operación.";
}

export function IntegrationsPage() {
  const queryClient = useQueryClient();
  const [arca, setArca] = useState<ArcaConfig | null>(null);
  const [fiscalPoints, setFiscalPoints] = useState<FiscalPointOption[]>([]);
  const [fiscalCatalogs, setFiscalCatalogs] = useState({ ivaRates: [] as FiscalCatalogEntry[], taxTypes: [] as FiscalCatalogEntry[], receiverConditions: [] as FiscalCatalogEntry[] });
  const [emissionForm, setEmissionForm] = useState({ configurationId: "", fiscalPointId: "", pointOfSale: "", idempotencyKey: "", voucherJson: "" });
  const [issuance, setIssuance] = useState<IssuanceResult | null>(null);
  const [fiscalInput, setFiscalInput] = useState("");
  const [fiscalSearch, setFiscalSearch] = useState("");
  const [selectedFiscalId, setSelectedFiscalId] = useState("");
  const references = useQuery({
    queryKey: ["arca-fiscal-references", fiscalSearch],
    queryFn: ({ signal }) => apiRequest<FiscalReference[]>(`/arca/fiscal-issuances?reference=${encodeURIComponent(fiscalSearch)}`, { signal }),
    retry: false
  });
  const fiscalSelection = references.data?.some(item => item.id === selectedFiscalId) ? selectedFiscalId
    : references.data?.length === 1 ? references.data[0].id : "";
  const [form, setForm] = useState({ cuitEmisor: "", razonSocial: "", condicionIva: "", puntoVenta: "1", domicilioFiscal: "", ambiente: "HOMOLOGACION" });
  const [certificate, setCertificate] = useState<File | null>(null);
  const [privateKey, setPrivateKey] = useState<File | null>(null);
  const [terminals, setTerminals] = useState<Terminal[]>([]);
  const [assignments, setAssignments] = useState<Assignment[]>([]);
  const [branches, setBranches] = useState<BranchOption[]>([]);
  const [selectedBranchId, setSelectedBranchId] = useState("");
  const [boxes, setBoxes] = useState<CashBoxOption[]>([]);
  const boxLabels = cashBoxLabels(boxes);
  const [selectedBoxId, setSelectedBoxId] = useState("");
  const [manual, setManual] = useState(false);
  const [serial, setSerial] = useState("");
  const validSerial = /^[a-zA-Z0-9_-][a-zA-Z0-9_.-]*$/.test(serial.trim());
  const [model, setModel] = useState("");
  const [methodId, setMethodId] = useState("");
  const [accountId, setAccountId] = useState("");
  const routing = useQuery({
    queryKey: ["payment-routing", selectedBranchId],
    queryFn: () => apiRequest<Routing>(`/configuration/commerce/branches/${selectedBranchId}/payment-routing`),
    enabled: manual && !!selectedBranchId
  });
  const methods = routing.data?.methods.filter(method => method.point) ?? [];
  const method = methods.find(item => item.id === methodId) ?? methods[0];
  const account = accountId || method?.accountId || "";
  const visibleTerminals = [
    ...terminals,
    ...assignments.filter(a => !terminals.some(t => t.id === a.terminalId))
      .map(a => ({ id: a.terminalId, model: a.model, operatingMode: a.operatingMode, posId: null }))
  ];
  const [boxError, setBoxError] = useState("");
  const [settlement, setSettlement] = useState({ reportReference: "", fileName: "", currency: "ARS", periodStart: "", periodEnd: "", csvContent: "" });
  const [lastImport, setLastImport] = useState<Settlement | null>(null);
  const [settlementDetails, setSettlementDetails] = useState<SettlementDetail[]>([]);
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
        domicilioFiscal: config.domicilioFiscal ?? "", ambiente: config.ambiente });
      try {
        const options = await apiRequest<FiscalPointOption[]>("/arca/fiscal-configurations");
        setFiscalPoints(options);
        setEmissionForm(current => {
          const selected = options.find(option => option.fiscalPointId === current.fiscalPointId) ?? options[0];
          return selected ? { ...current, configurationId: selected.configurationId,
            fiscalPointId: selected.fiscalPointId, pointOfSale: String(selected.pointOfSale) } : current;
        });
      } catch { setFiscalPoints([]); }
      try {
        const [ivaRates, taxTypes, receiverConditions] = await Promise.all([
          apiRequest<FiscalCatalogEntry[]>("/arca/catalogs/iva-rates"),
          apiRequest<FiscalCatalogEntry[]>("/arca/catalogs/tax-types"),
          apiRequest<FiscalCatalogEntry[]>("/arca/catalogs/receiver-vat-conditions")
        ]);
        setFiscalCatalogs({ ivaRates, taxTypes, receiverConditions });
      } catch { setFiscalCatalogs({ ivaRates: [], taxTypes: [], receiverConditions: [] }); }
    } catch (reason) { setError(messageOf(reason)); }
    finally { setLoading(false); }
  }, []);

  const refreshPoint = useCallback(async (showError = true): Promise<boolean> => {
    try {
      const branchRows = await apiRequest<BranchOption[]>("/admin/branches");
      setBranches(branchRows);
      setSelectedBranchId(current => current || branchRows.find(branch => branch.status.toUpperCase().startsWith("ACTIV"))?.id || "");
      const [page, linked] = await Promise.allSettled([
        apiRequest<TerminalPage>("/point-terminals?offset=0&limit=50"),
        apiRequest<Assignment[]>("/point-terminals/assignments")
      ]);
      if (linked.status === "rejected") throw linked.reason;
      setAssignments(linked.value);
      if (page.status === "rejected") {
        setTerminals([]);
        if (showError) setError(messageOf(page.reason));
        return false;
      }
      setTerminals(page.value.terminals);
      return true;
    } catch (reason) { setTerminals([]); setAssignments([]); if (showError) setError(messageOf(reason)); return false; }
  }, []);

  useEffect(() => { void refresh(); void refreshPoint(false); }, [refresh, refreshPoint]);
  useEffect(() => {
    if (!selectedBranchId) { setBoxes([]); setSelectedBoxId(""); return; }
    let active = true;
    setBoxError("");
    void apiRequest<CashCatalog>(`/cash/catalog?branchId=${encodeURIComponent(selectedBranchId)}`)
      .then(catalog => {
        if (!active) return;
        setBoxes(catalog.boxes);
        setSelectedBoxId(current => catalog.boxes.some(box => box.id === current) ? current : catalog.boxes[0]?.id ?? "");
      })
      .catch(reason => { if (active) { setBoxes([]); setSelectedBoxId(""); setBoxError(messageOf(reason)); } });
    return () => { active = false; };
  }, [selectedBranchId]);

  async function run(action: () => Promise<void>, success: string) {
    setBusy(true); setError(""); setNotice("");
    try { await action(); await refresh(); if (success) setNotice(success); }
    catch (reason) { setError(messageOf(reason)); }
    finally { setBusy(false); }
  }

  async function saveArca(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    await run(async () => {
      await apiRequest("/admin/integrations/arca/configuration", { method: "PUT", body: JSON.stringify({
        cuitEmisor: form.cuitEmisor.trim(), razonSocial: form.razonSocial.trim(),
        condicionIva: form.condicionIva.trim(), puntoVenta: Number(form.puntoVenta),
        domicilioFiscal: form.domicilioFiscal.trim(), ambiente: form.ambiente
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
    }, "");
  }

  async function toggleIssuance(enable: boolean) {
    await run(async () => {
      await apiRequest(`/admin/integrations/arca/issuance/${enable ? "enable" : "disable"}`, { method: "POST" });
    }, enable ? "Emisión habilitada en el entorno verificado." : "Emisión fiscal deshabilitada.");
  }

  async function issueFiscal(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    let voucher: Record<string, unknown>;
    try {
      const parsed: unknown = JSON.parse(emissionForm.voucherJson);
      if (typeof parsed !== "object" || parsed === null || Array.isArray(parsed)) throw new Error();
      voucher = parsed as Record<string, unknown>;
    } catch {
      setError("El detalle fiscal debe ser un objeto JSON válido.");
      return;
    }
    const idempotencyKey = emissionForm.idempotencyKey.trim() || crypto.randomUUID();
    voucher.idempotencyReference = idempotencyKey;
    voucher.pointOfSale = Number(emissionForm.pointOfSale);
    voucher.voucherNumber = 0;
    setEmissionForm(current => ({ ...current, idempotencyKey }));
    await run(async () => {
      const result = await apiRequest<IssuanceResult>("/arca/fiscal-issuances", {
        method: "POST",
        body: JSON.stringify({
          configurationId: emissionForm.configurationId,
          fiscalPointId: emissionForm.fiscalPointId,
          arcaPointOfSale: Number(emissionForm.pointOfSale),
          idempotencyKey,
          voucher
        })
      });
      setIssuance(result);
      const detail = await apiRequest<IssuanceResult>(`/arca/fiscal-issuances/${encodeURIComponent(result.fiscalDocumentId)}`);
      setIssuance(detail);
      setFiscalInput("");
      setFiscalSearch("");
      setSelectedFiscalId(result.fiscalDocumentId);
      void queryClient.invalidateQueries({ queryKey: ["arca-fiscal-references"] });
    }, "Solicitud fiscal procesada. Consultá el estado antes de repetir cualquier emisión.");
  }

  async function lookupFiscal(recover: boolean) {
    const id = fiscalSelection;
    if (!id) return;
    await run(async () => {
      if (recover) {
        await apiRequest<IssuanceResult>(`/arca/fiscal-issuances/${encodeURIComponent(id)}/recover`, { method: "POST" });
      }
      const result = await apiRequest<IssuanceResult>(`/arca/fiscal-issuances/${encodeURIComponent(id)}`);
      setIssuance(result);
    }, recover ? "Recuperación consultada en ARCA." : "Resultado fiscal actualizado.");
  }

  async function loadTerminals() {
    setBusy(true); setError(""); setNotice("");
    try {
      if (await refreshPoint()) setNotice("Listado de terminales actualizado desde Mercado Pago.");
    } finally { setBusy(false); }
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

  async function registerManual(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!method || !account || busy) return;
    await run(async () => {
      const linked = await apiRequest<Assignment>("/point-terminals/manual", {
        method: "POST", body: JSON.stringify({
          terminalId: serial.trim(), model: model.trim(), branchId: selectedBranchId,
          boxId: selectedBoxId, methodId: method.id, accountId: account
        })
      });
      setAssignments(current => [...current.filter(a => a.terminalId !== linked.terminalId), linked]);
      void queryClient.invalidateQueries({ queryKey: ["payment-routing", selectedBranchId] });
      setManual(false); setSerial(""); setModel(""); setAccountId(""); setMethodId("");
    }, "Terminal Point registrada y vinculada a la caja.");
  }

  async function link(terminalId: string) {
    if (!selectedBranchId || !selectedBoxId) return;
    await run(async () => {
      await apiRequest(`/point-terminals/${encodeURIComponent(terminalId)}/link`, {
        method: "POST", body: JSON.stringify({ branchId: selectedBranchId, boxId: selectedBoxId })
      });
      if (!(await refreshPoint())) throw new Error("La terminal se vinculó, pero no se pudo actualizar el listado.");
    }, "Terminal Point vinculada a la sucursal y caja seleccionadas.");
  }

  async function unlink(terminalId: string) {
    await run(async () => {
      await apiRequest(`/point-terminals/${encodeURIComponent(terminalId)}/link`, { method: "DELETE" });
      if (!(await refreshPoint())) throw new Error("La terminal se desvinculó, pero no se pudo actualizar el listado.");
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
        <p className="field-hint">Guardar datos reinicia las verificaciones. Probá la conexión del entorno elegido antes de activar la emisión.</p>
        <div className="form-grid">
          <div><strong>Estado:</strong> {arca?.estado ?? "INCOMPLETA"}</div>
          <div><strong>Ambiente:</strong> {arca?.ambiente ?? "HOMOLOGACION"}</div>
          <div><strong>Certificado:</strong> {arca?.certificadoVerificado ? "Verificado" : "Pendiente"}</div>
          <div><strong>Clave:</strong> {arca?.claveVerificada ? "Verificada" : "Pendiente"}</div>
          <div><strong>WSAA:</strong> {arca?.wsaaVerificado ? "Conectado" : "Sin verificar"}</div>
          <div><strong>WSFEv1:</strong> {arca?.wsfev1Verificado ? "Conectado" : "Sin verificar"}</div>
          <div><strong>Emisión:</strong> {arca?.emisionHabilitada ? "Habilitada" : "Bloqueada"}</div>
          <div><strong>Renovación pendiente:</strong> {arca?.renovacionPendiente ? "Sí" : "No"}</div>
        </div>
        <form className="customer-form" onSubmit={saveArca}><div className="form-grid">
          <label>CUIT emisor<input required inputMode="numeric" minLength={11} maxLength={11} value={form.cuitEmisor} onChange={e => setForm({...form,cuitEmisor:e.target.value})}/></label>
          <label>Razón social<input required maxLength={160} value={form.razonSocial} onChange={e => setForm({...form,razonSocial:e.target.value})}/></label>
          <label>Condición frente al IVA<select required value={form.condicionIva} onChange={e => setForm({...form,condicionIva:e.target.value})}>
            <option value="">Seleccionar condición</option><option>Responsable Inscripto</option><option>Monotributo</option>
            {form.condicionIva && !["Responsable Inscripto", "Monotributo"].includes(form.condicionIva) && <option>{form.condicionIva}</option>}
          </select></label>
          <label>Entorno ARCA<select value={form.ambiente} onChange={e => setForm({...form,ambiente:e.target.value})}>
            <option value="HOMOLOGACION">Homologación / Pruebas</option><option value="PRODUCCION">Producción</option>
          </select></label>
          <label>Punto de venta<input required type="number" min="1" max="99998" value={form.puntoVenta} onChange={e => setForm({...form,puntoVenta:e.target.value})}/></label>
          <label>Domicilio fiscal<input required maxLength={240} value={form.domicilioFiscal} onChange={e => setForm({...form,domicilioFiscal:e.target.value})}/></label>
        </div><button type="submit" disabled={busy}>Guardar datos fiscales</button></form>
        <div className="form-grid">
          <label>Certificado X.509 (PEM)<input type="file" accept=".pem,.crt,.cer" onChange={e => setCertificate(e.target.files?.[0] ?? null)}/></label>
          <label>Clave privada (PEM)<input type="file" accept=".pem,.key" onChange={e => setPrivateKey(e.target.files?.[0] ?? null)}/></label>
        </div>
        <div className="button-row">
          <button type="button" disabled={busy || !certificate || !privateKey} onClick={() => void uploadCredentials()}>Cargar credenciales</button>
          <button type="button" className="button-secondary" disabled={busy || !form.cuitEmisor} onClick={() => void verifyArca()}>Probar conexión con ARCA</button>
          <button type="button" role="switch" aria-checked={arca?.emisionHabilitada ?? false}
            disabled={busy || (!arca?.emisionHabilitada && (!arca?.certificadoVerificado || !arca?.claveVerificada
              || !arca?.wsaaVerificado || !arca?.wsfev1Verificado || arca?.renovacionPendiente))}
            onClick={() => {
              if (!arca?.emisionHabilitada && arca?.ambiente === "PRODUCCION"
                && !window.confirm("¿Activar la emisión fiscal real en producción?")) return;
              void toggleIssuance(!arca?.emisionHabilitada);
            }}>{arca?.emisionHabilitada ? "Desactivar ARCA" : "Activar ARCA"}</button>
        </div>
        <p className="field-hint">Las credenciales se guardan en el almacén seguro de la instalación.</p>
      </div>

      <div className="data-panel">
        <h2>ARCA · Emisión y consulta de comprobantes</h2>
        <p className="field-hint">La numeración la reserva el servidor; si una respuesta queda incierta, se recupera consultando el mismo comprobante, nunca reenviando a ciegas la emisión.</p>
        <form className="customer-form" onSubmit={issueFiscal}>
          <div className="form-grid">
            <label>Configuración y punto de venta fiscal
              <select required value={emissionForm.fiscalPointId} onChange={event => {
                const selected = fiscalPoints.find(option => option.fiscalPointId === event.target.value);
                setEmissionForm(current => ({ ...current, idempotencyKey: "", fiscalPointId: event.target.value,
                  configurationId: selected?.configurationId ?? "", pointOfSale: selected ? String(selected.pointOfSale) : "" }));
              }}>
                <option value="">Seleccionar configuración fiscal</option>
                {fiscalPoints.map(option => <option key={option.fiscalPointId} value={option.fiscalPointId}>
                  PV {String(option.pointOfSale).padStart(5, "0")} · {option.pointEnvironment} · {option.configurationState}
                </option>)}
              </select>
            </label>

          </div>
          <label>Datos del comprobante (JSON)
            <textarea required rows={12} value={emissionForm.voucherJson}
              onChange={event => setEmissionForm(current => ({ ...current, idempotencyKey: "", voucherJson: event.target.value }))}
              placeholder={`{
  "concept": 1,
  "voucherType": 0,
  "issueDate": "AAAA-MM-DD",
  "currency": "CÓDIGO_MONEDA_ARCA",
  "exchangeRate": 1,
  "voucherClass": "REEMPLAZAR",
  "receiverTaxCondition": "código ARCA",
  "receiverDocumentType": "código ARCA",
  "receiverDocumentNumber": "documento del receptor",
  "netAmount": 10000,
  "nonTaxedAmount": 0,
  "exemptAmount": 0,
  "taxAmount": 0,
  "otherTaxAmount": 0,
  "totalAmount": 10000,
  "lines": [{ "description": "Descripción real", "quantity": 1, "unitPrice": 0, "taxableBase": 0, "taxAmount": 0, "ivaRateId": 0 }]
}`}/>
          </label>
          <p className="field-hint">El JSON debe respetar los códigos vigentes de ARCA. La clave de idempotencia, el punto de venta y el número correlativo se completan desde el formulario/servidor. No ingreses importes ni condición fiscal estimados.</p>
          <div className="form-grid">
            <div><strong>Condiciones IVA receptor</strong><p className="field-hint">{fiscalCatalogs.receiverConditions.map(item => `${item.id}: ${item.description}`).join(" · ") || "Catálogo no disponible"}</p></div>
            <div><strong>Alícuotas IVA</strong><p className="field-hint">{fiscalCatalogs.ivaRates.map(item => `${item.id}: ${item.description}`).join(" · ") || "Catálogo no disponible"}</p></div>
            <div><strong>Tipos de tributo</strong><p className="field-hint">{fiscalCatalogs.taxTypes.map(item => `${item.id}: ${item.description}`).join(" · ") || "Catálogo no disponible"}</p></div>
          </div>
          <button type="submit" disabled={busy || !emissionForm.configurationId || !emissionForm.fiscalPointId || !emissionForm.pointOfSale || !emissionForm.voucherJson.trim() || !arca?.emisionHabilitada || !arca?.certificadoVerificado || !arca?.claveVerificada || !arca?.wsaaVerificado || !arca?.wsfev1Verificado || arca?.renovacionPendiente}>Emitir comprobante fiscal</button>
        </form>
        <form className="search-controls" onSubmit={event => {
          event.preventDefault();
          setSelectedFiscalId("");
          setIssuance(null);
          if (fiscalSearch === fiscalInput.trim()) void references.refetch();
          else setFiscalSearch(fiscalInput.trim());
        }}>
          <label>Número de venta, comprobante o CAE
            <input value={fiscalInput} maxLength={40} onChange={event => setFiscalInput(event.target.value)}
              placeholder="V-8ABE310A o 00001-00000001" />
          </label>
          <button disabled={busy || references.isFetching}>Buscar comprobantes</button>
        </form>
        {references.isError && <p role="alert">No se pudieron buscar los comprobantes fiscales.</p>}
        {references.data?.length === 0 && <p role="status">No se encontraron comprobantes fiscales.</p>}
        <div className="search-controls">
          <label>{fiscalSearch ? "Comprobantes encontrados" : "Comprobantes recientes"}
            <select value={fiscalSelection}
              onChange={event => { setSelectedFiscalId(event.target.value); setIssuance(null); }}
              disabled={busy || references.isFetching || !references.data?.length}>
              <option value="">Seleccionar comprobante</option>
              {references.data?.map(item => <option key={item.id} value={item.id}>
                {[item.saleNumber, item.voucherNumber === null ? "Sin numerar" : fiscalNumber(item.pointOfSale, item.voucherNumber),
                  `Tipo ${item.voucherType}`, item.environment, item.status, item.cae && `CAE ${item.cae}`].filter(Boolean).join(" · ")}
              </option>)}
            </select>
          </label>
          <button type="button" className="button-secondary" disabled={busy || references.isFetching || !fiscalSelection}
            onClick={() => void lookupFiscal(false)}>Consultar resultado</button>
          <button type="button" disabled={busy || references.isFetching || !fiscalSelection}
            onClick={() => void lookupFiscal(true)}>Recuperar estado en ARCA</button>
        </div>
        {issuance && <div className="sale-summary">
          <div><small>Estado</small><strong>{issuance.status}</strong></div>
          <div><small>Comprobante</small><strong>{issuance.pointOfSale && issuance.voucherNumber ? fiscalNumber(issuance.pointOfSale, issuance.voucherNumber) : "Sin numerar"}</strong></div>
          <div><small>CAE</small><strong>{issuance.cae ?? "Pendiente"}</strong></div>
          <div><small>Vencimiento CAE</small><strong>{issuance.caeDueDate ?? "—"}</strong></div>
          <div><small>Punto de venta / tipo</small><strong>{issuance.pointOfSale ?? "—"} / {issuance.voucherType ?? "—"}</strong></div>
          <div><small>Ambiente</small><strong>{issuance.environment ?? "—"}</strong></div>
          <div><small>Resultado ARCA</small><strong>{issuance.lastArcaResult ?? "—"}</strong></div>
          <div><small>Solicitud</small><strong>{formatDate(issuance.requestedAt)}</strong></div>
          <div><small>Respuesta final</small><strong>{formatDate(issuance.finishedAt)}</strong></div>
        </div>}
        {issuance?.errorCode && <p className="form-error">Código ARCA: {issuance.errorCode} · {issuance.detailError ?? "Sin detalle adicional."}</p>}
      </div>

      <MercadoPagoSettings onEnabled={() => void refreshPoint(false)} />
      <div className="data-panel">
        <h2>Mercado Pago Point · Terminales</h2>
        <p className="field-hint">Activá Mercado Pago para descubrir y vincular terminales de la cuenta y del entorno seleccionados. Si cambiás de entorno, volvé a vincular las terminales a sus cajas.</p>
        <button type="button" className="button-secondary" disabled={busy} onClick={() => void loadTerminals()}>Actualizar terminales</button>
        <button type="button" className="button-secondary" aria-expanded={manual} disabled={busy}
          onClick={() => { setManual(!manual); setMethodId(""); setAccountId(""); }}>
          {manual ? "Cancelar registro" : "+ Registrar terminal manualmente"}
        </button>
        <div className="form-grid">
          <label>Sucursal para vincular
            <select value={selectedBranchId} disabled={busy} onChange={event => {
              setSelectedBranchId(event.target.value); setSelectedBoxId(""); setBoxes([]); setMethodId(""); setAccountId("");
            }}>
              <option value="">Seleccionar sucursal</option>
              {branches.filter(branch => branch.status.toUpperCase().startsWith("ACTIV")).map(branch => <option key={branch.id} value={branch.id}>{branch.name} · {branch.code}</option>)}
            </select>
          </label>
          <label>Caja de la sucursal
            <select value={selectedBoxId} onChange={event => setSelectedBoxId(event.target.value)} disabled={busy || !boxes.length}>
              <option value="">Seleccionar caja</option>
              {boxes.map(box => <option key={box.id} value={box.id}>{boxLabels.get(box.id)} · {box.currency}</option>)}
            </select>
          </label>
        </div>
        {manual && <form onSubmit={registerManual}>
          <p className="field-hint">Si Mercado Pago no muestra la terminal, ingresá el ID completo. Verificá que esté en modo integrado. La cuenta se aplica a todos los cobros de ese medio en la sucursal.</p>
          <div className="form-grid">
            <label>ID / Número de serie de la terminal
              <input required maxLength={128} placeholder="PAX_A910__…" value={serial} onChange={e => setSerial(e.target.value)} />
            </label>
            <label>Modelo
              <input required list="point-models" maxLength={48} value={model} onChange={e => setModel(e.target.value)} />
              <datalist id="point-models"><option value="Point Smart" /><option value="Point Pro" /><option value="Point Air" /></datalist>
            </label>
            {methods.length > 1 && <label>Medio de pago
              <select value={method?.id} onChange={e => { setMethodId(e.target.value); setAccountId(""); }}>
                {methods.map(item => <option key={item.id} value={item.id}>{item.name}</option>)}
              </select>
            </label>}
            <label>Cuenta de tesorería
              <select required value={account} onChange={e => setAccountId(e.target.value)}>
                <option value="" disabled>Seleccionar cuenta</option>
                {routing.data?.accounts.map(item => <option key={item.id} value={item.id}>{item.name} · {item.code}</option>)}
              </select>
            </label>
          </div>
          {routing.isError && <p role="alert">{messageOf(routing.error)}</p>}
          {routing.data && (!method || !routing.data.accounts.length) && <p role="alert">Configurá un medio Mercado Pago con confirmación y una cuenta activa en ARS.</p>}
          {serial.trim() && !validSerial && <p role="alert">Revisá el ID de la terminal. Usá letras, números, guiones y puntos.</p>}
          <button disabled={busy || !selectedBoxId || !method || !routing.data?.accounts.some(a => a.id === account)
            || !model.trim() || !validSerial}>Registrar y vincular</button>
        </form>}
        {!manual && selectedBranchId && <BranchPaymentRouting key={selectedBranchId} branchId={selectedBranchId} mercadoPagoOnly />}
        {boxError && <p className="form-error">{boxError}</p>}
        <div className="table-scroll"><table className="data-table"><thead><tr><th>Terminal</th><th>Modelo</th><th>POS</th><th>Modo</th><th>Vinculación</th><th>Acción</th></tr></thead><tbody>
          {visibleTerminals.map(t => {
            const linked = assignments.find(a => a.terminalId === t.id);
            const branch = branches.find(b => b.id === linked?.branchId);
            const box = linked && boxLabels.get(linked.boxId);
            return <tr key={t.id}>
              <td>{t.id}</td><td>{t.model}</td><td>{t.posId ?? "—"}</td><td>{t.operatingMode ?? "—"}</td>
              <td>{linked ? [branch?.name ?? "Sucursal vinculada", box].filter(Boolean).join(" · ") : "Sin vincular"}</td>
              <td>{linked
                ? <button type="button" className="button-secondary compact" disabled={busy}
                    onClick={() => void unlink(t.id)}>Desvincular</button>
                : <button type="button" className="button-secondary compact" disabled={busy || !selectedBranchId || !selectedBoxId}
                    onClick={() => void link(t.id)}>Vincular a caja</button>}</td>
            </tr>;
          })}
          {visibleTerminals.length === 0 && <tr><td colSpan={6}>No hay terminales disponibles o la cuenta todavía no está configurada.</td></tr>}
        </tbody></table></div>
      </div>

      <div className="data-panel">
        <h2>Mercado Pago · Importar liquidación</h2>
        <p className="field-hint">Importá el CSV descargado desde Mercado Pago para comparar liquidaciones y operaciones registradas. El archivo no se envía a una API externa.</p>
        <form className="customer-form" onSubmit={importSettlement}><div className="form-grid">
          <label>Referencia del informe<input required maxLength={160} value={settlement.reportReference} onChange={e=>setSettlement({...settlement,reportReference:e.target.value})}/></label>
          <label>Nombre del archivo<input maxLength={240} value={settlement.fileName} onChange={e=>setSettlement({...settlement,fileName:e.target.value})}/></label>
          <label>Seleccionar CSV<input type="file" accept=".csv,text/csv" onChange={async e=>{const input=e.currentTarget;const file=input.files?.[0];if(!file)return;if(file.size>5000000){setError("El CSV no puede superar 5 MB.");input.value="";return;}try{const content=await file.text();setSettlement(current=>({...current,fileName:file.name,csvContent:content}));setError("");}catch{setError("No se pudo leer el archivo CSV.");}finally{input.value="";}}}/></label>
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
