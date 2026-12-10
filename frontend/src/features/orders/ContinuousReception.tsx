import { useEffect, useState, type FormEvent } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, apiRequest } from "../../api/client";
import { getEquipmentCatalog } from "../equipment/equipmentApi";

type Customer = {
  id: string; firstName: string; lastName: string; documentNumber: string;
  phone: string | null; email: string | null;
};
type Device = { id: string; name: string; serialNumber: string | null };
type Match = {
  customer: Customer; equipment: Device[];
  orders: { id: string; number: string; status: string; receivedAt: string }[];
};
export type ReceptionSelection = { branchId: string; customer: Customer; equipment: Device };
const fullName = (customer: Customer) => `${customer.firstName} ${customer.lastName}`;

export function ContinuousReception({ branchId, permissions, onSelect }: {
  branchId: string; permissions: string[]; onSelect(selection: ReceptionSelection): void;
}) {
  const queryClient = useQueryClient();
  const [input, setInput] = useState("");
  const [query, setQuery] = useState("");
  const [equipmentType, setEquipmentType] = useState("");
  const [registration, setRegistration] = useState<Customer | "new" | null>(null);
  const canAddDevice = permissions.includes("equipos.crear");
  useEffect(() => {
    const timer = window.setTimeout(() => setQuery(input.trim()), 250);
    return () => window.clearTimeout(timer);
  }, [input]);
  const searching = input.trim().replace(/[\s-]/g, "").length >= 2;
  const settled = searching && query === input.trim();
  const results = useQuery({
    queryKey: ["continuous-reception", branchId, query],
    enabled: settled,
    queryFn: ({ signal }) => apiRequest<Match[]>(`/reception/search?${new URLSearchParams({ branchId, q: query })}`, { signal }),
    gcTime: 0,
    retry: false,
  });
  const catalog = useQuery({
    queryKey: ["equipment-catalog"], queryFn: getEquipmentCatalog, enabled: registration !== null,
  });
  const save = useMutation({
    mutationFn: (form: FormData) => {
      const field = (name: string) => String(form.get(name) ?? "").trim();
      return apiRequest<ReceptionSelection>("/reception/registrations", {
        method: "POST",
        body: JSON.stringify({
          branchId,
          customerId: registration === "new" ? null : registration?.id,
          customer: registration === "new" ? {
            firstName: field("firstName"), lastName: field("lastName"), documentType: "DNI",
            documentNumber: field("documentNumber"), documentCountry: "AR",
            phone: field("phone"), email: field("email"),
          } : null,
          equipment: {
            typeId: field("typeId"), brandId: field("brandId"), manufacturerModel: field("model"),
            serialNumber: field("serialNumber"), color: field("color"),
          },
        }),
      });
    },
    onSuccess: (selection) => {
      void queryClient.invalidateQueries({ queryKey: ["continuous-reception", branchId] });
      setRegistration(null);
      onSelect(selection);
    },
  });
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    save.mutate(new FormData(event.currentTarget));
  }
  return <section className="data-panel continuous-reception" aria-label="Recepción continua">
    <h2>Recepción continua</h2>
    <label htmlFor="reception-search">DNI, teléfono, nombre o IMEI/número de serie</label>
    <input id="reception-search" type="search" value={input} maxLength={120} disabled={save.isPending}
      onChange={(event) => { setInput(event.target.value); setRegistration(null); save.reset(); }} />
    {searching && (!settled || results.isFetching) && <p role="status">Buscando…</p>}
    {settled && results.isError && <p role="alert">{results.error instanceof ApiError ? results.error.message : "No se pudo completar la búsqueda."}</p>}
    {settled && !results.isFetching && results.data?.length === 0 && <>
      <p>No encontramos clientes o equipos con esa búsqueda.</p>
      {canAddDevice && permissions.includes("clientes.crear") && <button type="button" disabled={save.isPending}
        onClick={() => { setRegistration("new"); setEquipmentType(""); save.reset(); }}>Dar de alta cliente y equipo</button>}
    </>}
    {settled && results.data?.map(({ customer, equipment, orders }) => <article className="reception-match" key={customer.id}>
      <h3>{fullName(customer)}</h3>
      <p>{[customer.documentNumber, customer.phone, customer.email].filter(Boolean).join(" · ")}</p>
      <div className="reception-devices">{equipment.map((device) => <button type="button" className="button-secondary reception-device" disabled={save.isPending}
        key={device.id} onClick={() => onSelect({ branchId, customer, equipment: device })}>
        {device.name}{device.serialNumber && ` · ${device.serialNumber}`}
      </button>)}</div>
      {orders.length > 0 && <ul aria-label="Órdenes recientes">{orders.map((order) =>
        <li key={order.id}>{order.number} · {order.status} · {new Date(order.receivedAt).toLocaleDateString("es-AR")}</li>
      )}</ul>}
      {canAddDevice && <button type="button" className="button-secondary" disabled={save.isPending}
        onClick={() => { setRegistration(customer); setEquipmentType(""); save.reset(); }}>Agregar equipo a {fullName(customer)}</button>}
    </article>)}
    {registration && <form className="customer-form" key={registration === "new" ? "new" : registration.id} onSubmit={submit}>
      <h3>{registration === "new" ? "Alta de cliente y equipo" : `Nuevo equipo para ${fullName(registration)}`}</h3>
      {catalog.isPending && <p role="status">Cargando catálogo de equipos…</p>}
      {catalog.isError && <p role="alert">No se pudo cargar el catálogo de equipos.</p>}
      <fieldset disabled={save.isPending || !catalog.data} className="form-grid">
        {registration === "new" && <>
          <label>Nombre <input name="firstName" maxLength={120} required /></label>
          <label>Apellido <input name="lastName" maxLength={120} required /></label>
          <label>DNI <input name="documentNumber" maxLength={32} required /></label>
          <label>Teléfono <input name="phone" type="tel" maxLength={32} /></label>
          <label>Correo <input name="email" type="email" maxLength={254} /></label>
        </>}
        <label>Tipo de equipo <select name="typeId" value={equipmentType} onChange={(e) => setEquipmentType(e.target.value)} required><option value="">Seleccionar</option>
          {catalog.data?.types.map((type) => <option key={type.id} value={type.id}>{type.name}</option>)}</select></label>
        <label>Marca <select name="brandId" required><option value="">Seleccionar</option>
          {catalog.data?.brands.map((brand) => <option key={brand.id} value={brand.id}>{brand.name}</option>)}</select></label>
        <label>Modelo <input name="model" maxLength={160} required /></label>
        <label>IMEI o serie <input name="serialNumber" required={catalog.data?.types.some((type) => type.id === equipmentType && type.requiresImei)} maxLength={100} /></label>
        <label>Color <input name="color" maxLength={48} /></label>
        <button type="submit">{save.isPending ? "Guardando…" : "Guardar y continuar a la orden"}</button>
      </fieldset>
      {save.isError && <p role="alert">{save.error instanceof ApiError ? save.error.message : "No se pudo completar el alta."}</p>}
      <button type="button" className="button-secondary" disabled={save.isPending} onClick={() => setRegistration(null)}>Cancelar</button>
    </form>}
  </section>;
}
