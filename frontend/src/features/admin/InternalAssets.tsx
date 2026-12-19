import { publicText } from "../../lib/publicText";
import { useEffect, useState, type FormEvent } from "react";
import { apiRequest } from "../../api/client";

type Branch = { id: string; name: string };
const categories = { MOBILIARIO: "Mobiliario", EQUIPO_PERSONAL: "Equipo de uso del personal", OTRO: "Otro" };
type Asset = { id: string; code: string; name: string; category: keyof typeof categories };

export function InternalAssets({ branches, selectedBranch }: { branches: Branch[]; selectedBranch: string }) {
  const [branch, setBranch] = useState(selectedBranch || branches[0]?.id || "");
  const [assets, setAssets] = useState<Asset[]>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");

  useEffect(() => {
    if (!branch) return;
    const controller = new AbortController();
    void apiRequest<Asset[]>(`/admin/internal-assets?${new URLSearchParams({ branchId: branch })}`, {
      signal: controller.signal,
    }).then(rows => { if (!controller.signal.aborted) setAssets(rows); },
      reason => { if (!controller.signal.aborted) setError(reason.message); });
    return () => controller.abort();
  }, [branch]);

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const fields = new FormData(form);
    setBusy(true);
    setError("");
    setNotice("");
    try {
      const saved = await apiRequest<Asset>("/admin/internal-assets", { method: "POST", body: JSON.stringify({
        branchId: branch, code: fields.get("code"), name: fields.get("name"), category: fields.get("category"),
      }) });
      setAssets(rows => [...(rows ?? []), saved].sort((a, b) => a.code.localeCompare(b.code)));
      form.reset();
      setNotice("Activo registrado.");
    } catch (reason) { setError(reason instanceof Error ? reason.message : "No se pudo registrar el activo."); }
    finally { setBusy(false); }
  }

  return <section className="data-panel dt-brand-fields">
    <h2>Activos internos</h2>
    <label>Sucursal del activo<select value={branch} disabled={busy} onChange={event => {
      setAssets(undefined); setError(""); setNotice(""); setBranch(event.target.value);
    }}><option value="">Seleccionar</option>{branches.map(row => <option key={row.id} value={row.id}>{row.name}</option>)}</select></label>
    {error && <p role="alert" className="form-error">{error}</p>}
    {notice && <p role="status" className="success-note">{notice}</p>}
    {branch && <form onSubmit={save} className="form-grid">
      <label>Código<input name="code" required maxLength={40} /></label>
      <label>Nombre<input name="name" required maxLength={120} /></label>
      <label>Categoría<select name="category">{Object.entries(categories).map(([key, label]) =>
        <option key={key} value={key}>{label}</option>)}</select></label>
      <button disabled={busy || !assets}>Registrar activo</button>
    </form>}
    {assets?.length ? <div className="table-scroll"><table className="data-table">
      <thead><tr><th>Código</th><th>Nombre</th><th>Categoría</th></tr></thead>
      <tbody>{assets.map(asset => <tr key={asset.id}><td>{publicText(asset.code)}</td><td>{asset.name}</td><td>{categories[asset.category]}</td></tr>)}</tbody>
    </table></div> : branch && assets ? <p className="empty-state">No hay activos internos registrados.</p> : branch && !error &&
      <p role="status">Cargando activos internos…</p>}
  </section>;
}
