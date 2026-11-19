import { useMemo, useState, type FormEvent } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError } from "../../api/client";
import { createEquipment, updateEquipment, getEquipmentCatalog, listEquipment, type CreateEquipmentInput } from "./equipmentApi";

const initial: CreateEquipmentInput = { typeId: "", brandId: "", modelId: null, manufacturerModel: "", color: "", capacity: "", serialNumber: "", notes: "" };

export function EquipmentPage({ permissions, onBack }: { permissions: string[]; onBack(): void }) {
  const client = useQueryClient();
  const canCreate = permissions.includes("equipos.crear");
  const canEdit = permissions.includes("equipos.editar");
  const [editingId, setEditingId] = useState<string | null>(null);
  const [searchInput, setSearchInput] = useState("");
  const [search, setSearch] = useState("");
  const [form, setForm] = useState(initial);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const catalog = useQuery({ queryKey: ["equipment-catalog"], queryFn: getEquipmentCatalog });
  const equipment = useQuery({ queryKey: ["equipment", search], queryFn: () => listEquipment(search) });
  const models = useMemo(() => catalog.data?.models.filter((model) => model.brandId === form.brandId) ?? [], [catalog.data, form.brandId]);
  const create = useMutation({
    mutationFn: ({ id, input }: { id: string | null; input: CreateEquipmentInput }) => id ? updateEquipment(id, input) : createEquipment(input),
    onSuccess: async (item) => { setForm(initial); setEditingId(null); setError(""); setNotice(`Equipo ${item.brandName} ${item.modelName ?? item.manufacturerModel ?? ""} ${editingId ? "actualizado" : "registrado"}.`); await client.invalidateQueries({ queryKey: ["equipment"] }); },
    onError: (reason) => setError(reason instanceof ApiError ? reason.message : "No se pudo registrar el equipo.")
  });
  function update<K extends keyof CreateEquipmentInput>(key: K, value: CreateEquipmentInput[K]) { setForm((old) => ({ ...old, [key]: value })); }
  function submitSearch(event: FormEvent) { event.preventDefault(); setSearch(searchInput.trim()); }
  function submit(event: FormEvent) { event.preventDefault(); setError(""); setNotice(""); create.mutate({ id: editingId, input: form }); }

  return <section className="workspace-page">
    <div className="workspace-heading"><div><p className="eyebrow">OPERACIÓN · DISPOSITIVOS</p><h1>Equipos</h1><p className="muted">Catálogo de dispositivos y datos de identificación.</p></div><button className="button-secondary" onClick={onBack}>Volver al resumen</button></div>
    <form className="search-bar" onSubmit={submitSearch}><label htmlFor="equipment-search">Buscar por marca, modelo o número de serie</label><div className="search-controls"><input id="equipment-search" value={searchInput} onChange={(e) => setSearchInput(e.target.value)} maxLength={120} placeholder="Ej.: Samsung, iPhone o IMEI/serie"/><button>Buscar</button></div></form>
    {(canCreate || canEdit) && <details className="customer-create" open><summary>{editingId ? "Editar equipo" : "Registrar equipo"}</summary>
      {catalog.isPending ? <p className="empty-state">Cargando catálogos…</p> : catalog.isError ? <p className="form-error">No se pudieron cargar los catálogos de equipos.</p> :
      <form className="customer-form" onSubmit={submit}><div className="form-grid">
        <div><label htmlFor="equipment-type">Tipo *</label><select id="equipment-type" required value={form.typeId} onChange={(e) => update("typeId", e.target.value)}><option value="">Seleccionar</option>{catalog.data?.types.map((x) => <option key={x.id} value={x.id}>{x.name}</option>)}</select></div>
        <div><label htmlFor="equipment-brand">Marca *</label><select id="equipment-brand" required value={form.brandId} onChange={(e) => { update("brandId", e.target.value); update("modelId", null); }}><option value="">Seleccionar</option>{catalog.data?.brands.map((x) => <option key={x.id} value={x.id}>{x.name}</option>)}</select></div>
        <div><label htmlFor="equipment-model">Modelo</label><select id="equipment-model" value={form.modelId ?? ""} onChange={(e) => update("modelId", e.target.value || null)}><option value="">Sin modelo de catálogo</option>{models.map((x) => <option key={x.id} value={x.id}>{x.name}{x.variant ? ` · ${x.variant}` : ""}</option>)}</select></div>
        <div><label htmlFor="equipment-manufacturer-model">Modelo / variante libre</label><input id="equipment-manufacturer-model" maxLength={160} value={form.manufacturerModel} onChange={(e) => update("manufacturerModel", e.target.value)}/></div>
        <div><label htmlFor="equipment-color">Color</label><input id="equipment-color" maxLength={48} value={form.color} onChange={(e) => update("color", e.target.value)}/></div>
        <div><label htmlFor="equipment-capacity">Capacidad</label><input id="equipment-capacity" maxLength={32} value={form.capacity} onChange={(e) => update("capacity", e.target.value)}/></div>
        <div><label htmlFor="equipment-serial">IMEI / número de serie</label><input id="equipment-serial" maxLength={100} value={form.serialNumber} onChange={(e) => update("serialNumber", e.target.value)}/></div>
        <div><label htmlFor="equipment-notes">Observaciones</label><input id="equipment-notes" value={form.notes} onChange={(e) => update("notes", e.target.value)}/></div>
      </div>{error && <p className="form-error" role="alert">{error}</p>}<button disabled={create.isPending || !catalog.data?.types.length || !catalog.data?.brands.length}>{create.isPending ? "Guardando…" : editingId ? "Guardar cambios" : "Guardar equipo"}</button></form>}
    </details>}
    {notice && <p className="success-note" role="status">{notice}</p>}
    {equipment.isPending && <p className="empty-state">Cargando equipos…</p>}
    {equipment.isError && <p className="form-error" role="alert">{equipment.error instanceof ApiError ? equipment.error.message : "No se pudieron cargar los equipos."}</p>}
    {equipment.data && <div className="data-panel"><div className="data-panel-heading"><strong>Equipos registrados</strong><span>{equipment.data.length} resultados</span></div>
      {equipment.data.length === 0 ? <p className="empty-state">No hay equipos que coincidan con la búsqueda.</p> : <div className="table-scroll"><table className="data-table"><thead><tr><th>Dispositivo</th><th>Tipo</th><th>Identificación</th><th>Características</th>{canEdit && <th>Acciones</th>}</tr></thead><tbody>{equipment.data.map((x) => <tr key={x.id}><td><strong>{x.brandName} {x.modelName ?? x.manufacturerModel ?? ""}</strong><small>{x.color ?? "Color no indicado"}</small></td><td>{x.typeName}</td><td>{x.serialNumber ?? "Sin IMEI/serie"}</td><td>{[x.capacity].filter(Boolean).join(" · ") || "—"}</td>{canEdit && <td><button type="button" className="button-secondary compact" onClick={() => { setEditingId(x.id); setForm({ typeId: x.typeId, brandId: x.brandId, modelId: x.modelId, manufacturerModel: x.manufacturerModel ?? "", color: x.color ?? "", capacity: x.capacity ?? "", serialNumber: x.serialNumber ?? "", notes: x.notes ?? "" }); setError(""); setNotice(""); }}>Editar</button></td>}</tr>)}</tbody></table></div>}
    </div>}
  </section>;
}
