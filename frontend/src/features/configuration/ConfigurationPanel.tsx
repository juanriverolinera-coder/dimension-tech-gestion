import { BranchPaymentRouting } from "./BranchPaymentRouting";
import { BranchCashSettings } from "./BranchCashSettings";
import { useRef, useState, type FormEvent } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, apiRequest } from "../../api/client";
import { BrandingSettings, DocumentBrand, DocumentFooter, useBranding } from "../branding/Branding";

type Version = {
  versionCode: number; versionName: string; notes: string; mandatory: boolean;
  publishedAt: string; sizeBytes: number;
};
type Company = { legalName: string | null; cuit: string | null; commercialName: string };
type Branch = { id: string; name: string; address: string | null; phone: string | null; hours: string | null; code: string; city: string | null; province: string | null; status: string };
type Commerce = { company: Company; branches: Branch[] };

const commercePath = "/configuration/commerce";
const versionKey = ["android-release"];
const commerceKey = ["commerce-configuration"];
const limit = 150 * 1024 * 1024;
const message = (error: unknown, fallback: string) => error instanceof ApiError ? error.message : fallback;

const tabs = [
  ["fiscal", "Identidad y Datos Fiscales"], ["sucursales", "Sucursales"],
  ["logos", "Logos"], ["android", "App Móvil (Android)"],
] as const;

export function ConfigurationPanel({ initial = "fiscal", branchTools, manageBranches = false }: {
  initial?: typeof tabs[number][0]; branchTools?: React.ReactNode; manageBranches?: boolean;
}) {
  const [tab, setTab] = useState(initial);
  const [integrationsOpen, setIntegrationsOpen] = useState(false);
  return <>
    <h1>Configuración</h1>
    <nav className="module-tabs" aria-label="Secciones de configuración">
      {tabs.map(([id, label]) => <button type="button" key={id} className={tab === id ? "tab active" : "tab"}
        aria-pressed={tab === id} onClick={() => { if (tab !== id) { setTab(id); setIntegrationsOpen(false); } }}>{label}</button>)}
    </nav>
    {tab === "fiscal" && <CommerceSettings />}
    {tab === "sucursales" && <>
      <CommerceSettings branches manageBranches={manageBranches} />
      {branchTools && <details className="data-panel" onToggle={event => setIntegrationsOpen(event.currentTarget.open)}>
        <summary>Integraciones</summary>
        {integrationsOpen && branchTools}
      </details>}
    </>}
    {tab === "logos" && <PrintSettings />}
    {tab === "android" && <AndroidReleaseSettings />}
  </>;
}

function CommerceSettings({ branches = false, manageBranches = false }: { branches?: boolean; manageBranches?: boolean }) {
  const query = useQuery({ queryKey: commerceKey, queryFn: () => apiRequest<Commerce>(commercePath), retry: false, gcTime: 0 });
  return <section className="data-panel" aria-label={branches ? "Gestión de sucursales" : "Datos del comercio"}>
    <h2>{branches ? "Gestión de sucursales" : "Datos del comercio"}</h2>
    {query.isPending && <p role="status">Cargando datos del comercio…</p>}
    {query.isError && <div role="alert">
      <p>{message(query.error, "No se pudieron cargar los datos del comercio.")}</p>
      <button type="button" className="button-secondary" onClick={() => void query.refetch()}>Reintentar carga</button>
    </div>}
    {query.data && (branches
      ? <>
        {manageBranches && <NuevaSucursal />}
        {!query.data.branches.length && <p>Todavía no hay sucursales.</p>}
        {query.data.branches.map(branch => <div key={branch.id}>
          <CommerceForm branch={branch} manageStatus={manageBranches} />
          {manageBranches && /^ACTIV[AO]$/i.test(branch.status) && <>
            <BranchCashSettings branchId={branch.id} branchName={branch.name} />
            <BranchPaymentRouting branchId={branch.id} />
          </>}
        </div>)}
      </>
      : <CommerceForm company={query.data.company} />)}
  </section>;
}

function CamposSucursal({ branch }: { branch?: Branch }) {
  return <>
    <label>Nombre de sucursal <input name="name" maxLength={100} required defaultValue={branch?.name ?? ""} /></label>
    <label>Dirección <input name="address" maxLength={180} defaultValue={branch?.address ?? ""} /></label>
    <label>Localidad <input name="city" maxLength={100} defaultValue={branch?.city ?? ""} /></label>
    <label>Provincia <input name="province" maxLength={100} defaultValue={branch?.province ?? ""} /></label>
    <label>Teléfono <input name="phone" type="tel" maxLength={32} defaultValue={branch?.phone ?? ""} /></label>
    <label>Horarios <textarea name="hours" maxLength={500} defaultValue={branch?.hours ?? ""} /></label>
  </>;
}

function NuevaSucursal() {
  const client = useQueryClient();
  const [abierta, setAbierta] = useState(false);
  const organizations = useQuery({
    queryKey: ["configuration-organizations"],
    queryFn: () => apiRequest<{ id: string; name: string }[]>("/admin/organizations"),
    enabled: abierta,
  });
  const alta = useMutation({
    mutationFn: (body: FormData) => apiRequest("/admin/branches", {
      method: "POST", body: JSON.stringify(Object.fromEntries(body)),
    }),
    onSuccess: () => {
      setAbierta(false);
      void client.invalidateQueries({ queryKey: commerceKey });
    },
  });
  return <>
    {alta.isSuccess && <p role="status">Sucursal creada. Habilitala cuando esté lista para operar.</p>}
    {!abierta ? <button type="button" onClick={() => { alta.reset(); setAbierta(true); }}>+ Nueva sucursal</button> :
      <form className="customer-form" aria-label="Nueva sucursal" onSubmit={event => {
        event.preventDefault();
        alta.mutate(new FormData(event.currentTarget));
      }}>
        <fieldset disabled={alta.isPending} className="form-grid">
          <label>Organización <select name="organizationId" required defaultValue="">
            <option value="">Seleccionar</option>
            {organizations.data?.map(org => <option key={org.id} value={org.id}>{org.name}</option>)}
          </select></label>
          <label>Código de sucursal <input name="code" maxLength={24} required /></label>
          <CamposSucursal />
        </fieldset>
        {organizations.isPending && <p role="status">Cargando organizaciones…</p>}
        {organizations.isError && <div role="alert">
          <p>No se pudieron cargar las organizaciones.</p>
          <button type="button" className="button-secondary" onClick={() => void organizations.refetch()}>Reintentar organizaciones</button>
        </div>}
        {organizations.data?.length === 0 && <p role="status">Debe existir una organización activa para dar de alta la sucursal.</p>}
        {alta.isError && <p role="alert">{message(alta.error, "No se pudo crear la sucursal.")}</p>}
        <div className="action-row">
          <button type="submit" disabled={alta.isPending || !organizations.data?.length}>Crear sucursal</button>
          <button type="button" className="button-secondary" disabled={alta.isPending} onClick={() => setAbierta(false)}>Cancelar alta</button>
        </div>
      </form>}
  </>;
}

function CommerceForm({ company, branch, manageStatus = false }: { company?: Company; branch?: Branch; manageStatus?: boolean }) {
  const client = useQueryClient();
  const { setBranding } = useBranding();
  const [notice, setNotice] = useState("");
  const [revision, setRevision] = useState(0);
  const save = useMutation({
    mutationFn: (fields: FormData) => apiRequest<Commerce>(branch ? `${commercePath}/branches/${branch.id}` : commercePath, {
      method: "PUT", body: JSON.stringify(Object.fromEntries(fields)),
    }),
    onSuccess: updated => {
      client.setQueryData(commerceKey, updated);
      if (branch) void client.invalidateQueries({ queryKey: ["admin-branches"] });
      else setBranding(current => ({ ...current, commercialName: updated.company.commercialName }));
      setRevision(current => current + 1);
      setNotice("Datos guardados.");
    },
  });
  const active = Boolean(branch && /^ACTIV[AO]$/i.test(branch.status));
  const status = useMutation({
    mutationFn: () => apiRequest(`/admin/branches/${branch?.id}/status`, {
      method: "PATCH", body: JSON.stringify({ status: active ? "SUSPENDIDO" : "ACTIVO" }),
    }),
    onSuccess: async () => {
      await Promise.all([
        client.invalidateQueries({ queryKey: commerceKey }),
        client.invalidateQueries({ queryKey: ["admin-branches"] }),
      ]);
      setNotice("Estado de sucursal actualizado.");
    },
  });
  const busy = save.isPending || status.isPending;
  return <form className="customer-form" aria-label={branch ? `Editar sucursal ${branch.name}` : "Editar datos del comercio"}
    onSubmit={event => {
      event.preventDefault();
      setNotice("");
      status.reset();
      save.mutate(new FormData(event.currentTarget));
    }}>
    {branch && <h3>{branch.name} · {branch.code} <small>{active ? "Activa" : "Suspendida"}</small></h3>}
    <fieldset key={revision} className="form-grid" disabled={busy}>
      {branch ? <CamposSucursal key={JSON.stringify(branch)} branch={branch} /> : <>
        <label>Razón social <input name="legalName" maxLength={150} required defaultValue={company?.legalName ?? ""} /></label>
        <label>CUIT de la empresa <input name="cuit" inputMode="numeric" maxLength={15} required defaultValue={company?.cuit ?? ""} /></label>
        <label>Nombre comercial <input name="commercialName" maxLength={120} required defaultValue={company?.commercialName ?? ""} /></label>
      </>}
    </fieldset>
    <div className="action-row">
      <button type="submit" disabled={busy}>{save.isPending ? "Guardando…" : branch ? "Guardar sucursal" : "Guardar datos del comercio"}</button>
      {branch && manageStatus && <button type="button" className="button-secondary" disabled={busy} onClick={() => {
        if (!window.confirm(active ? "¿Suspender esta sucursal y cerrar las sesiones de sus empleados?" : "¿Habilitar esta sucursal?")) return;
        setNotice("");
        save.reset();
        status.mutate();
      }}>{active ? "Suspender sucursal" : "Habilitar sucursal"}</button>}
    </div>
    {notice && <p role="status">{notice}</p>}
    {(save.isError || status.isError) && <p role="alert">{message(save.error ?? status.error, "No se pudieron guardar los datos.")}</p>}
  </form>;
}

export function PrintSettings() {
  const sample = useRef<HTMLElement>(null);
  function printSample() {
    if (!sample.current) return;
    const copy = sample.current.cloneNode(true) as HTMLElement;
    copy.classList.add("dt-print-copy");
    document.body.append(copy);
    try { window.print(); } finally { copy.remove(); }
  }

  return <>
    <BrandingSettings />
    <section className="data-panel">
      <h2>Impresoras</h2>
      <p>Elegí la impresora, el papel y la escala en el diálogo de impresión del navegador.</p>
      <section ref={sample}><DocumentBrand /><h3>Comprobante de prueba</h3><DocumentFooter /></section>
      <button type="button" className="button-secondary" onClick={printSample}>Imprimir prueba</button>
    </section>
  </>;
}

export function AndroidReleaseSettings() {
  const client = useQueryClient();
  const [error, setError] = useState("");
  const active = useQuery({
    queryKey: versionKey, queryFn: async () => (await apiRequest<Version | undefined>("/app/version")) ?? null,
  });
  const publish = useMutation({
    mutationFn: (body: FormData) => apiRequest<Version>("/app/releases", { method: "POST", body }),
    onSuccess: (version) => { client.setQueryData(versionKey, version); },
  });
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError("");
    const form = event.currentTarget;
    const data = new FormData(form);
    const apk = form.querySelector<HTMLInputElement>('input[name="apk"]')?.files?.[0];
    if (!apk || !/\.apk$/i.test(apk.name) || !apk.size || apk.size > limit) {
      setError("Seleccioná un APK firmado de hasta 150 MB.");
      return;
    }
    data.set("apk", apk);
    data.set("mandatory", String(data.has("mandatory")));
    if (!window.confirm("¿Publicar este APK como la nueva versión vigente?")) return;
    publish.mutate(data, { onSuccess: () => form.reset() });
  }
  return <section className="data-panel" aria-label="App Móvil (Android)">
    <h2>App Móvil (Android)</h2>
    {active.isPending && <p role="status">Consultando versión vigente…</p>}
    {active.isError && <p role="alert">{message(active.error, "No se pudo consultar la versión vigente.")}</p>}
    {active.isSuccess && (active.data ? <>
      <p>Versión vigente <strong>{active.data.versionName}</strong> · código {active.data.versionCode}
        {active.data.mandatory ? " · Actualización obligatoria" : " · Actualización opcional"}</p>
      <p style={{ whiteSpace: "pre-wrap" }}>{active.data.notes}</p>
    </> : <p>Todavía no se publicó una versión.</p>)}
    <form className="customer-form" onSubmit={submit}>
      <div className="form-grid">
        <label>Código de versión <input name="versionCode" type="number" min={(active.data?.versionCode ?? 0) + 1} max={2100000000} required /></label>
        <label>Nombre de versión <input name="versionName" maxLength={64} required /></label>
        <label className="form-span">Notas de versión <textarea name="notes" maxLength={4000} required /></label>
        <label>APK firmado <input name="apk" type="file" accept=".apk,application/vnd.android.package-archive" required /></label>
        <label className="check-label"><input name="mandatory" type="checkbox" /> Actualización obligatoria</label>
      </div>
      <button type="submit" disabled={publish.isPending}>{publish.isPending ? "Subiendo APK…" : "Publicar versión"}</button>
      {error && <p role="alert">{error}</p>}
      {publish.isError && <p role="alert">{message(publish.error, "No se pudo publicar la versión.")}</p>}
      {publish.isSuccess && <p role="status">Versión publicada correctamente.</p>}
    </form>
  </section>;
}
