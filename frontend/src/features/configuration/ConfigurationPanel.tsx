import { useRef, useState, type FormEvent } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, apiRequest } from "../../api/client";
import { BrandingSettings, DocumentBrand, DocumentFooter } from "../branding/Branding";

type Version = {
  versionCode: number; versionName: string; notes: string; mandatory: boolean;
  publishedAt: string; sizeBytes: number;
};
type Company = { legalName: string | null; cuit: string | null };
type Branch = { id: string; name: string; address: string | null; phone: string | null; hours: string | null };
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

export function ConfigurationPanel({ initial = "fiscal", branchTools }: {
  initial?: typeof tabs[number][0]; branchTools?: React.ReactNode;
}) {
  const [tab, setTab] = useState(initial);
  return <>
    <h1>Configuración</h1>
    <nav className="module-tabs" aria-label="Secciones de configuración">
      {tabs.map(([id, label]) => <button type="button" key={id} className={tab === id ? "tab active" : "tab"}
        aria-pressed={tab === id} onClick={() => setTab(id)}>{label}</button>)}
    </nav>
    {tab === "fiscal" && <CommerceSettings />}
    {tab === "sucursales" && <><CommerceSettings branches />{branchTools}</>}
    {tab === "logos" && <PrintSettings />}
    {tab === "android" && <AndroidReleaseSettings />}
  </>;
}

function CommerceSettings({ branches = false }: { branches?: boolean }) {
  const query = useQuery({ queryKey: commerceKey, queryFn: () => apiRequest<Commerce>(commercePath), gcTime: 0 });
  return <section className="data-panel" aria-label="Datos del comercio">
    <h2>{branches ? "Contacto por sucursal" : "Datos del comercio"}</h2>
    {query.isPending && <p role="status">Cargando datos del comercio…</p>}
    {query.isError && <p role="alert">{message(query.error, "No se pudieron cargar los datos del comercio.")}</p>}
    {query.data && (branches
      ? query.data.branches.map(branch => <CommerceForm branch={branch} key={branch.id} />)
      : <CommerceForm company={query.data.company} key="company" />)}
  </section>;
}

function CommerceForm({ company, branch }: { company?: Company; branch?: Branch }) {
  const client = useQueryClient();
  const [saved, setSaved] = useState(false);
  const save = useMutation({
    mutationFn: (fields: FormData) => apiRequest<Commerce>(branch ? `${commercePath}/branches/${branch.id}` : commercePath, {
      method: "PUT", body: JSON.stringify(Object.fromEntries(fields)),
    }),
    onSuccess: async () => {
      setSaved(true);
      await client.invalidateQueries({ queryKey: commerceKey });
    },
  });
  return <form className="customer-form" onSubmit={event => {
    event.preventDefault(); setSaved(false); save.mutate(new FormData(event.currentTarget));
  }}>
    {branch && <h4>{branch.name}</h4>}
    <div className="form-grid">
      {branch ? <>
        <label>Dirección <input name="address" maxLength={180} defaultValue={branch.address ?? ""} /></label>
        <label>Horarios <textarea name="hours" maxLength={500} defaultValue={branch.hours ?? ""} /></label>
        <label>Teléfono <input name="phone" type="tel" maxLength={32} defaultValue={branch.phone ?? ""} /></label>
      </> : <>
        <label>Razón social <input name="legalName" maxLength={150} required defaultValue={company?.legalName ?? ""} /></label>
        <label>CUIT de la empresa <input name="cuit" inputMode="numeric" maxLength={15} required defaultValue={company?.cuit ?? ""} /></label>
      </>}
    </div>
    <button type="submit" disabled={save.isPending}>{branch ? `Guardar contacto de ${branch.name}` : "Guardar datos del comercio"}</button>
    {saved && <p role="status">Datos guardados.</p>}
    {save.isError && <p role="alert">{message(save.error, "No se pudieron guardar los datos.")}</p>}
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
