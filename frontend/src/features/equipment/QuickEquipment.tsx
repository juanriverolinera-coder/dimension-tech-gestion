import { InventarioDialog } from "../inventory/InventarioDialog";
import { QuickCatalog } from "./QuickCatalog";
import { useState, type FormEvent } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError } from "../../api/client";
import { createCustomerEquipment, createEquipmentType, getEquipmentCatalog, type Equipment, type EquipmentCatalog } from "./equipmentApi";

export function NewEquipmentType({ onSelect }: { onSelect(id: string): void }) {
  const [open, setOpen] = useState(false);
  const [name, setName] = useState("");
  const [imei, setImei] = useState(false);
  const client = useQueryClient();
  const create = useMutation({
    mutationFn: () => createEquipmentType(name.trim(), imei),
    onSuccess: (type) => {
      client.setQueryData<EquipmentCatalog>(["equipment-catalog"], current =>
        current && { ...current, types: [...current.types, type] });
      onSelect(type.id);
      setOpen(false);
      setName("");
      setImei(false);
    },
  });
  return open ? <InventarioDialog title="Nuevo tipo" busy={create.isPending} onClose={() => setOpen(false)}><div className="form-grid">
    <label>Nombre del tipo <input value={name} maxLength={80} onChange={e => setName(e.target.value)} /></label>
    <label className="check-label"><input type="checkbox" checked={imei} onChange={e => setImei(e.target.checked)} /> Requiere IMEI</label>
    <button type="button" disabled={!name.trim() || create.isPending} onClick={() => create.mutate()}>Guardar tipo</button>
    <button type="button" className="button-secondary" disabled={create.isPending} onClick={() => { create.reset(); setOpen(false); }}>Cancelar tipo</button>
    {create.isError && <p role="alert">{create.error instanceof ApiError ? create.error.message : "No se pudo guardar el tipo."}</p>}
  </div></InventarioDialog> : <button type="button" className="button-secondary compact" onClick={() => setOpen(true)}>+ Agregar nuevo</button>;
}

export function QuickEquipment({ customerId, onCreated, onCancel }: {
  customerId: string; onCreated(equipment: Equipment): void; onCancel(): void;
}) {
  const [typeId, setTypeId] = useState("");
  const [modelId, setModelId] = useState("");
  const [brandId, setBrandId] = useState("");
  const catalog = useQuery({ queryKey: ["equipment-catalog"], queryFn: getEquipmentCatalog });
  const create = useMutation({
    mutationFn: (data: FormData) => createCustomerEquipment(customerId, {
      typeId, brandId, modelId: String(data.get("modelId") ?? "") || null,
      manufacturerModel: String(data.get("model") ?? ""), serialNumber: String(data.get("serial") ?? ""),
      color: String(data.get("color") ?? ""), capacity: "", notes: "",
    }),
    onSuccess: onCreated,
  });
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (typeId && brandId && !create.isPending) create.mutate(new FormData(event.currentTarget));
  }
  return <form className="customer-form" aria-label="Nuevo equipo del cliente" onSubmit={submit}>
    <fieldset disabled={create.isPending} className="form-grid">
      <label>Tipo de equipo <select required value={typeId} onChange={e => setTypeId(e.target.value)}>
        <option value="">Seleccionar tipo</option>
        {catalog.data?.types.map(t => <option key={t.id} value={t.id}>{t.name}</option>)}
      </select></label>
      {catalog.data && <NewEquipmentType onSelect={setTypeId} />}
      <label>Marca <select required value={brandId} onChange={e => { setBrandId(e.target.value); setModelId(""); }}>
        <option value="">Seleccionar marca</option>
        {catalog.data?.brands.map(b => <option key={b.id} value={b.id}>{b.name}</option>)}
      </select></label>
      <QuickCatalog select={id => { setBrandId(id); setModelId(""); }} />
      <label>Modelo de catálogo <select name="modelId" value={modelId} onChange={e => setModelId(e.target.value)}>
        <option value="">Sin modelo de catálogo</option>
        {catalog.data?.models.filter(model => model.brandId === brandId).map(model =>
          <option key={model.id} value={model.id}>{model.name}</option>)}
      </select></label>
      <QuickCatalog brandId={brandId} select={setModelId} />
      <label>Modelo / variante libre <input name="model" maxLength={160} /></label>
      <label>IMEI / número de serie <input name="serial" maxLength={100} /></label>
      <label>Color <input name="color" maxLength={48} /></label>
    </fieldset>
    {catalog.isError && <p role="alert">No se pudo cargar el catálogo de equipos.</p>}
    {create.isError && <p role="alert">{create.error instanceof ApiError ? create.error.message : "No se pudo registrar el equipo."}</p>}
    <button disabled={!typeId || !brandId || create.isPending}>Registrar equipo</button>
    <button type="button" className="button-secondary" disabled={create.isPending} onClick={onCancel}>Cancelar equipo</button>
  </form>;
}
