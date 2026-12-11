import { createContext, useContext, useEffect, useState, useRef, type Dispatch, type SetStateAction, type FormEvent, type ReactNode } from "react";
import { apiRequest, resolveApiPath } from "../../api/client";

export type Branding = {
  commercialName: string; slogan: string; receiptFooter: string;
  darkLogoUrl: string | null; lightLogoUrl: string | null;
};
export const defaultBranding: Branding = {
  commercialName: "DIMENSIÓN TECH", slogan: "TECNOLOGÍA SIN LÍMITES", receiptFooter: "",
  darkLogoUrl: null, lightLogoUrl: null,
};
const endpoint = "/api/config/branding";
const Context = createContext<{ branding: Branding; setBranding: Dispatch<SetStateAction<Branding>> }>({
  branding: defaultBranding, setBranding: () => {},
});

export function BrandingProvider({ children }: { children: ReactNode }) {
  const [branding, setBranding] = useState(defaultBranding);
  useEffect(() => {
    const controller = new AbortController();
    void apiRequest<Branding>(endpoint, { signal: controller.signal }).then(
      value => { if (!controller.signal.aborted) setBranding(value); }, () => {},
    );
    return () => controller.abort();
  }, []);
  return <Context.Provider value={{ branding, setBranding }}>{children}</Context.Provider>;
}

export const useBranding = () => useContext(Context);

type Variant = "dark" | "light";
const variants = { dark: "Logo Principal (Fondo Oscuro)", light: "Logo Alternativo (Fondo Claro)" };
const logoUrl = (brand: Branding, variant: Variant) => variant === "dark" ? brand.darkLogoUrl : brand.lightLogoUrl;

export function BrandLogo({ variant = "dark", preview }: { variant?: Variant; preview?: string }) {
  const { branding } = useBranding();
  const url = logoUrl(branding, variant);
  const src = preview || (url?.startsWith(`${endpoint}/logos/`) ? resolveApiPath(url) : "");
  const [failed, setFailed] = useState("");
  return <span className={`dt-logo dt-logo-${variant}`}>
    {src && failed !== src ? <img src={src} alt={branding.commercialName} onError={() => setFailed(src)} />
      : <strong>{branding.commercialName}</strong>}
  </span>;
}

export function DocumentBrand() {
  return <div className="dt-document-brand"><BrandLogo variant="light" /></div>;
}
export function DocumentFooter() {
  const { branding } = useBranding();
  return branding.receiptFooter ? <footer className="dt-document-footer">{branding.receiptFooter}</footer> : null;
}

export function PrintableDocument({ children, label }: { children: ReactNode; label: string }) {
  const documentRef = useRef<HTMLDivElement>(null);
  async function print() {
    const source = documentRef.current;
    if (!source || document.querySelector(".dt-print-copy")) return;
    const copy = source.cloneNode(true) as HTMLDivElement;
    copy.classList.add("dt-print-copy");
    document.body.append(copy);
    const remove = () => copy.remove();
    window.addEventListener("afterprint", remove, { once: true });
    await Promise.all(Array.from(copy.querySelectorAll("img"), img => img.decode().catch(() => {})));
    window.print();
  }
  return <>
    <div ref={documentRef}><DocumentBrand />{children}<DocumentFooter /></div>
    <button type="button" className="button-secondary" onClick={() => void print()}>{label}</button>
  </>;
}

function LogoUpload({ variant }: { variant: Variant }) {
  const { setBranding } = useBranding();
  const [file, setFile] = useState<File>();
  const [preview, setPreview] = useState("");
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState<{ success: boolean; message: string }>();
  useEffect(() => {
    if (!file) return;
    const objectUrl = URL.createObjectURL(file);
    setPreview(objectUrl);
    return () => URL.revokeObjectURL(objectUrl);
  }, [file]);

  async function upload(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!file) return;
    setBusy(true);
    setNotice(undefined);
    try {
      const body = new FormData();
      body.set("archivo", file);
      const updated = await apiRequest<Branding>(`${endpoint}/logos/${variant}`, { method: "PUT", body });
      setBranding(current => variant === "dark" ? { ...current, darkLogoUrl: updated.darkLogoUrl }
        : { ...current, lightLogoUrl: updated.lightLogoUrl });
      setFile(undefined);
      setNotice({ success: true, message: "Logotipo actualizado." });
    } catch (error) {
      setNotice({ success: false, message: error instanceof Error ? error.message : "No se pudo guardar el logotipo." });
    } finally { setBusy(false); }
  }

  return <form className="data-panel dt-logo-form" onSubmit={upload}>
    <h3>{variants[variant]}</h3>
    <div className={`dt-logo-preview ${variant}`}><BrandLogo variant={variant} preview={file ? preview : undefined} /></div>
    <label>{`Archivo de ${variants[variant]}`}<input type="file" accept="image/png,image/svg+xml,image/webp,.png,.svg,.webp" disabled={busy}
      onChange={event => {
        const selected = event.target.files?.[0];
        setNotice(undefined);
        if (selected && selected.size > 2 * 1024 * 1024) {
          event.target.value = "";
          setFile(undefined);
          setNotice({ success: false, message: "El logotipo supera el límite de 2 MB." });
        } else setFile(selected);
      }} /></label>
    <button type="submit" disabled={!file || busy}>{busy ? "Guardando…" : "Guardar logotipo"}</button>
    {notice && <p role={notice.success ? "status" : "alert"} className={notice.success ? "form-success" : "form-error"}>{notice.message}</p>}
  </form>;
}

export function BrandingSettings({ mode = "all" }: { mode?: "all" | "identity" | "receipt" }) {
  const { branding, setBranding } = useBranding();
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState<{ success: boolean; message: string }>();
  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    setBusy(true);
    setNotice(undefined);
    try {
      const { commercialName, slogan, receiptFooter } = await apiRequest<Branding>(endpoint, { method: "PUT", body: JSON.stringify({
        commercialName: data.get("commercialName") ?? branding.commercialName, slogan: data.get("slogan") ?? branding.slogan,
        receiptFooter: data.get("receiptFooter") ?? branding.receiptFooter,
      }) });
      setBranding(current => ({ ...current, commercialName, slogan, receiptFooter }));
      setNotice({ success: true, message: "Datos de marca guardados." });
    } catch (error) {
      setNotice({ success: false, message: error instanceof Error ? error.message : "No se pudieron guardar los datos de marca." });
    } finally { setBusy(false); }
  }
  return <section aria-label={mode === "receipt" ? "Comprobantes" : "Identidad y Marca"}>
    <form className="data-panel dt-brand-fields" onSubmit={save} key={JSON.stringify([branding.commercialName, branding.slogan, branding.receiptFooter])}>
      <h2>{mode === "receipt" ? "Comprobantes" : "Identidad y Marca"}</h2>
      {mode !== "receipt" && <>
      <label>Nombre comercial<input name="commercialName" required maxLength={120} defaultValue={branding.commercialName} /></label>
      <label>Eslogan<input name="slogan" maxLength={160} defaultValue={branding.slogan} /></label></>}
      {mode !== "identity" && <label>Pie de comprobante<textarea name="receiptFooter" maxLength={1000} defaultValue={branding.receiptFooter} /></label>}
      <button type="submit" disabled={busy}>{mode === "receipt" ? "Guardar pie de comprobante" : "Guardar datos de marca"}</button>
      {notice && <p role={notice.success ? "status" : "alert"} className={notice.success ? "form-success" : "form-error"}>{notice.message}</p>}
    </form>
    {mode !== "receipt" && <><p className="field-hint">Formatos PNG, SVG estático o WebP. Hasta 2 MB por variante.</p>
    <div className="dt-logo-grid"><LogoUpload variant="dark" /><LogoUpload variant="light" /></div></>}
  </section>;
}
