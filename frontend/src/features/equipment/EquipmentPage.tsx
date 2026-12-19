import { publicText } from "../../lib/publicText";
import { QuickCatalog } from "./QuickCatalog";
import { NewEquipmentType } from "./QuickEquipment";
import { useMemo, useState, type FormEvent } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError } from "../../api/client";
import { createEquipment, updateEquipment, getEquipmentCatalog, getEquipmentDetail, listEquipment, type CreateEquipmentInput, type Equipment } from "./equipmentApi";

const initial: CreateEquipmentInput = { typeId: "", brandId: "", modelId: null, manufacturerModel: "", color: "", capacity: "", serialNumber: "", notes: "" };

const equipmentName = (item: Equipment) => [item.brandName, item.modelName ?? item.manufacturerModel].filter(Boolean).join(" ");

export function EquipmentPage({ permissions, onBack }: { permissions: string[]; onBack(): void }) {
  const client = useQueryClient();
  const canCreate = permissions.includes("equipos.crear");
  const canEdit = permissions.includes("equipos.editar");
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [editingId, setEditingId] = useState<string | null>(null);
  const [searchInput, setSearchInput] = useState("");
  const [search, setSearch] = useState("");
  const [form, setForm] = useState(initial);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const catalog = useQuery({ queryKey: ["equipment-catalog"], queryFn: getEquipmentCatalog });
  const equipment = useQuery({ queryKey: ["equipment", search], queryFn: () => listEquipment(search) });
  const detail = useQuery({
    queryKey: ["equipment-detail", selectedId],
    queryFn: () => getEquipmentDetail(selectedId!),
    enabled: selectedId !== null
  });
  const item = detail.data?.equipment;
  const models = useMemo(() => catalog.data?.models.filter((model) => model.brandId === form.brandId) ?? [], [catalog.data, form.brandId]);
  const create = useMutation({
    mutationFn: ({ id, input }: { id: string | null; input: CreateEquipmentInput }) => id ? updateEquipment(id, input) : createEquipment(input),
    onSuccess: async (saved, { id }) => {
      setForm(initial);
      setEditingId(null);
      setError("");
      setNotice(`Equipo ${equipmentName(saved)} ${id ? "actualizado" : "registrado"} correctamente.`);
      await Promise.all([
        client.invalidateQueries({ queryKey: ["equipment"] }),
        client.invalidateQueries({ queryKey: ["equipment-detail", saved.id] })
      ]);
    },
    onError: (reason) => setError(reason instanceof ApiError && reason.status === 409
      ? "Ya existe un equipo registrado con ese IMEI o número de serie."
      : reason instanceof ApiError ? reason.message : "No se pudieron guardar los datos del equipo.")
  });
  function update<K extends keyof CreateEquipmentInput>(key: K, value: CreateEquipmentInput[K]) { setForm((old) => ({ ...old, [key]: value })); }
  function submitSearch(event: FormEvent) { event.preventDefault(); setSearch(searchInput.trim()); }
  function submit(event: FormEvent) {
    event.preventDefault();
    if (editingId && (!canEdit || !window.confirm("¿Guardar los cambios de este equipo?"))) return;
    if (!editingId && !canCreate) return;
    setError("");
    setNotice("");
    create.mutate({ id: editingId, input: form });
  }

  function resetEditor() {
    setEditingId(null);
    setForm(initial);
    setError("");
  }

  function openRecord(id: string | null) {
    if (create.isPending) return;
    resetEditor();
    setNotice("");
    setSelectedId(id);
  }

  function beginEdit(device: Equipment) {
    setEditingId(device.id);
    setNotice("");
    setError("");
    setForm({ typeId: device.typeId, brandId: device.brandId, modelId: device.modelId,
      manufacturerModel: device.manufacturerModel ?? "", color: device.color ?? "", capacity: device.capacity ?? "",
      serialNumber: device.serialNumber ?? "", notes: device.notes ?? "" });
  }

  const equipmentForm = catalog.isPending ? <p className="empty-state">Cargando catálogos…</p> : catalog.isError ? <p className="form-error">No se pudieron cargar los catálogos de equipos.</p> :
      <form className="customer-form" onSubmit={submit}><div className="form-grid">
        <div><label htmlFor="equipment-type">Tipo *</label><select id="equipment-type" required value={form.typeId} onChange={(e) => update("typeId", e.target.value)}><option value="">Seleccionar</option>{catalog.data?.types.map((x) => <option key={x.id} value={x.id}>{x.name}</option>)}</select>{canCreate && catalog.data && <NewEquipmentType onSelect={id => update("typeId", id)} />}</div>
        <div><label htmlFor="equipment-brand">Marca *</label><select id="equipment-brand" required value={form.brandId} onChange={(e) => { update("brandId", e.target.value); update("modelId", null); }}><option value="">Seleccionar</option>{catalog.data?.brands.map((x) => <option key={x.id} value={x.id}>{x.name}</option>)}</select>{canCreate && <QuickCatalog select={id => { update("brandId", id); update("modelId", null); }} />}</div>
        <div><label htmlFor="equipment-model">Modelo</label><select id="equipment-model" value={form.modelId ?? ""} onChange={(e) => update("modelId", e.target.value || null)}><option value="">Sin modelo de catálogo</option>{models.map((x) => <option key={x.id} value={x.id}>{x.name}{x.variant ? ` · ${x.variant}` : ""}</option>)}</select>{canCreate && <QuickCatalog brandId={form.brandId} select={id => update("modelId", id)} />}</div>
        <div><label htmlFor="equipment-manufacturer-model">Modelo / variante libre</label><input id="equipment-manufacturer-model" maxLength={160} value={form.manufacturerModel} onChange={(e) => update("manufacturerModel", e.target.value)}/></div>
        <div><label htmlFor="equipment-color">Color</label><input id="equipment-color" maxLength={48} value={form.color} onChange={(e) => update("color", e.target.value)}/></div>
        <div><label htmlFor="equipment-capacity">Capacidad</label><input id="equipment-capacity" maxLength={32} value={form.capacity} onChange={(e) => update("capacity", e.target.value)}/></div>
        <div><label htmlFor="equipment-serial">IMEI / número de serie</label><input id="equipment-serial" maxLength={100} value={form.serialNumber} onChange={(e) => update("serialNumber", e.target.value)}/></div>
        <div><label htmlFor="equipment-notes">Observaciones</label><input id="equipment-notes" value={form.notes} onChange={(e) => update("notes", e.target.value)}/></div>
      </div>{error && <p className="form-error" role="alert">{error}</p>}<button disabled={create.isPending || !catalog.data?.types.length || !catalog.data?.brands.length}>{create.isPending ? "Guardando…" : editingId ? "Guardar cambios" : "Guardar equipo"}</button>{editingId && <button type="button" className="button-secondary"
        disabled={create.isPending} onClick={resetEditor}>Cancelar edición</button>}</form>;

  return <section className="workspace-page">
    <div className="workspace-heading"><div><p className="eyebrow">OPERACIÓN · DISPOSITIVOS</p><h1>Equipos</h1><p className="muted">Catálogo de dispositivos y datos de identificación.</p></div><button className="button-secondary" onClick={onBack}>Volver al resumen</button></div>
    <form className="search-bar" onSubmit={submitSearch}>
      <label htmlFor="equipment-search">Buscar por marca, modelo, IMEI o número de serie</label>
      <div className="search-controls"><input id="equipment-search" value={searchInput} onChange={(e) => setSearchInput(e.target.value)} maxLength={120} placeholder="Ej.: Samsung, iPhone o IMEI/serie" /><button>Buscar</button></div>
    </form>
    {canCreate && !editingId && <details className="customer-create" open><summary>Registrar equipo</summary>{equipmentForm}</details>}
    {selectedId && <section className="data-panel" aria-labelledby="equipment-detail-heading">
      <div className="data-panel-heading">
        <h2 id="equipment-detail-heading">{item ? `Ficha de ${equipmentName(item)}` : "Ficha del equipo"}</h2>
        <button type="button" className="button-secondary compact" disabled={create.isPending} onClick={() => openRecord(null)}>Cerrar ficha</button>
      </div>
      {detail.isPending && <p>Cargando ficha…</p>}
      {detail.isError && <p role="alert" className="form-error">No se pudo cargar la ficha del equipo.</p>}
      {item && detail.data && <>
        <dl>
          <dt>Marca</dt><dd>{item.brandName}</dd>
          <dt>Modelo</dt><dd>{item.modelName ?? item.manufacturerModel ?? "Sin modelo registrado"}</dd>
          <dt>Tipo de equipo</dt><dd>{item.typeName}</dd>
          <dt>IMEI / número de serie</dt><dd>{item.serialNumber ?? "No disponible"}</dd>
          <dt>Color</dt><dd>{item.color ?? "Sin color registrado"}</dd>
          <dt>Capacidad</dt><dd>{item.capacity ?? "Sin capacidad registrada"}</dd>
          <dt>Estado de la última orden visible</dt><dd>{detail.data.orders[0]?.status ?? "Sin órdenes visibles"}</dd>
          <dt>Observaciones</dt><dd>{item.notes ?? "Sin observaciones"}</dd>
        </dl>
        {canEdit && (editingId ? equipmentForm : <button type="button" className="button-secondary"
          disabled={create.isPending} onClick={() => beginEdit(item)}>Editar equipo</button>)}
        <h3>Clientes asociados por órdenes</h3>
        {detail.data.customers.length ? <ul>{detail.data.customers.map((customer) =>
          <li key={customer.id}>{customer.name ? `${customer.name} · ${publicText(customer.code)}` : publicText(customer.code)}</li>)}</ul>
          : <p>No hay clientes en el historial disponible.</p>}
        <h3>Historial de órdenes de reparación</h3>
        {detail.data.orders.length ? <div className="table-scroll"><table className="data-table">
          <thead><tr><th>Orden</th><th>Recepción</th><th>Sucursal</th><th>Cliente</th><th>Estado</th></tr></thead>
          <tbody>{detail.data.orders.map((order) => <tr key={order.id}>
            <td>{order.number}</td><td>{new Date(order.receivedAt).toLocaleDateString("es-AR")}</td>
            <td>{order.branch}</td><td>{order.customer.name ?? publicText(order.customer.code)}</td><td>{order.status}</td>
          </tr>)}</tbody>
        </table></div> : <p>No hay órdenes en el historial disponible.</p>}
      </>}
    </section>}
    {notice && <p className="success-note" role="status">{notice}</p>}
    {equipment.isPending && <p className="empty-state">Cargando equipos…</p>}
    {equipment.isError && <p className="form-error" role="alert">{equipment.error instanceof ApiError ? equipment.error.message : "No se pudieron cargar los equipos."}</p>}
    {equipment.data && <div className="data-panel"><div className="data-panel-heading"><strong>Equipos registrados</strong><span>{equipment.data.length} resultados</span></div>
      {equipment.data.length === 0 ? <p className="empty-state">No hay equipos que coincidan con la búsqueda.</p> : <div className="table-scroll"><table className="data-table"><thead><tr><th>Dispositivo</th><th>Tipo</th><th>Identificación</th><th>Características</th></tr></thead><tbody>
        {equipment.data.map((device) => <tr key={device.id}>
          <td><button type="button" className="button-secondary compact" disabled={create.isPending}
            onClick={() => openRecord(device.id)}>{equipmentName(device)}</button><small>{device.color ?? "Color no indicado"}</small></td>
          <td>{device.typeName}</td><td>{device.serialNumber ?? "Sin IMEI/serie"}</td><td>{device.capacity ?? "—"}</td>
        </tr>)}</tbody></table></div>}
    </div>}
  </section>;
}
