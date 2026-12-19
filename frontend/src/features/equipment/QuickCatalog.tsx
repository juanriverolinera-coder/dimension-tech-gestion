import { useMutation, useQueryClient } from "@tanstack/react-query";
import { apiRequest, ApiError } from "../../api/client";
import { QuickAdd } from "../QuickAdd";
import type { Brand, EquipmentCatalog, Model } from "./equipmentApi";

export function QuickCatalog({ brandId, select }: { brandId?: string; select(id: string): void }) {
  const client = useQueryClient();
  const model = brandId !== undefined;
  const create = useMutation({
    mutationFn: (name: string) => apiRequest<Brand | Model>(
      model ? `/equipment/brands/${brandId}/models` : "/equipment/brands",
      { method: "POST", body: JSON.stringify({ name }) }),
    onSuccess: entry => {
      client.setQueryData<EquipmentCatalog>(["equipment-catalog"], current => current && ("brandId" in entry
        ? { ...current, models: [...current.models, entry] }
        : { ...current, brands: [...current.brands, entry] }));
      select(entry.id);
    }
  });
  if (model && !brandId) return null;
  return <QuickAdd title={model ? "Nuevo modelo" : "Nueva marca"}>{close =>
    <form className="customer-form" onSubmit={e => {
      e.preventDefault();
      create.mutate(String(new FormData(e.currentTarget).get("name")).trim(), { onSuccess: close });
    }}>
      <label>Nombre<input name="name" maxLength={100} required /></label>
      {create.isError && <p role="alert">{create.error instanceof ApiError ? create.error.message : "No se pudo guardar."}</p>}
      <button disabled={create.isPending}>Guardar</button>
    </form>}
  </QuickAdd>;
}
