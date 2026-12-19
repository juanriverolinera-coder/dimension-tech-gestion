import { publicText } from "../../lib/publicText";
import { QuickEquipment } from "../equipment/QuickEquipment";
import { useState, type FormEvent } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError } from "../../api/client";
import { createCustomer, getCustomerDetail, listCustomers, updateCustomerProfile,
  type CreateCustomerInput, type CustomerProfile } from "./customerApi";

const emptyForm: CreateCustomerInput = {
  firstName: "",
  lastName: "",
  documentType: "DNI",
  documentNumber: "",
  documentCountry: "AR",
  email: "",
  phone: ""
};

function customerError(error: unknown, fallback: string) {
  if (!(error instanceof ApiError)) return fallback;
  if (error.status === 409) return "Ya existe un cliente registrado con ese número de documento.";
  if (error.status === 403) return "No tenés permiso para realizar esta operación.";
  return error.message;
}

function CustomerRecord({ id, canEdit, canCreateEquipment, onClose }: { id: string; canEdit: boolean; canCreateEquipment: boolean; onClose(): void }) {
  const queryClient = useQueryClient();
  const queryKey = ["customer-detail", id];
  const detail = useQuery({ queryKey, queryFn: () => getCustomerDetail(id) });
  const [newEquipment, setNewEquipment] = useState(false);
  const [profile, setProfile] = useState<CustomerProfile | null>(null);
  const [notice, setNotice] = useState("");
  const save = useMutation({
    mutationFn: (input: CustomerProfile) => updateCustomerProfile(id, input),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey }),
        queryClient.invalidateQueries({ queryKey: ["customers"] })
      ]);
      setProfile(null);
      setNotice("Los datos del cliente se actualizaron correctamente.");
    }
  });

  function updateField(key: keyof CustomerProfile, value: string) {
    setProfile((current) => current && { ...current, [key]: value });
  }

  const data = detail.data;
  const customer = data?.customer;
  return <section className="data-panel" aria-labelledby="customer-record-heading">
    <div className="data-panel-heading">
      <h2 id="customer-record-heading">{customer ? `Ficha de ${customer.firstName} ${customer.lastName}` : "Ficha del cliente"}</h2>
      <button type="button" className="button-secondary compact" disabled={save.isPending} onClick={onClose}>Cerrar ficha</button>
    </div>
    {detail.isPending && <p>Cargando ficha…</p>}
    {detail.isError && <p role="alert" className="form-error">{customerError(detail.error, "No se pudo cargar la ficha.")}</p>}
    {notice && <p role="status" className="success-note">{notice}</p>}
    {data && customer && <>
      <dl>
        <dt>Código</dt><dd>{publicText(customer.code)}</dd>
        <dt>Documento</dt><dd>{customer.documentType} {customer.documentNumber} {data.documentCountry}</dd>
        <dt>Estado</dt><dd>{customer.status}</dd>
        <dt>Teléfono</dt><dd>{customer.phone || "Sin teléfono"}</dd>
        <dt>Correo electrónico</dt><dd>{customer.email || "Sin correo"}</dd>
        <dt>Observaciones</dt><dd>{data.notes || "Sin observaciones"}</dd>
      </dl>
      {canEdit && (profile ? <form className="customer-form" onSubmit={(event) => {
        event.preventDefault();
        if (window.confirm(`¿Guardar los cambios de ${customer.firstName} ${customer.lastName}?`)) save.mutate(profile);
      }}>
        <div className="form-grid">
          <label>Nombre <input required maxLength={120} value={profile.firstName} onChange={(e) => updateField("firstName", e.target.value)} /></label>
          <label>Apellido <input required maxLength={120} value={profile.lastName} onChange={(e) => updateField("lastName", e.target.value)} /></label>
          <label>Teléfono <input maxLength={32} value={profile.phone} onChange={(e) => updateField("phone", e.target.value)} /></label>
          <label>Correo electrónico <input type="email" maxLength={254} value={profile.email} onChange={(e) => updateField("email", e.target.value)} /></label>
          <label>Observaciones <textarea maxLength={2000} value={profile.notes} onChange={(e) => updateField("notes", e.target.value)} /></label>
        </div>
        {save.isError && <p role="alert" className="form-error">{customerError(save.error, "No se pudieron guardar los cambios.")}</p>}
        <button type="submit" disabled={save.isPending}>{save.isPending ? "Guardando…" : "Guardar cambios"}</button>
        <button type="button" className="button-secondary" disabled={save.isPending} onClick={() => setProfile(null)}>Cancelar edición</button>
      </form> : <button type="button" className="button-secondary" onClick={() => {
        save.reset();
        setNotice("");
        setProfile({ firstName: customer.firstName, lastName: customer.lastName,
          email: customer.email ?? "", phone: customer.phone ?? "", notes: data.notes ?? "" });
      }}>Editar cliente</button>)}
      <h3>Equipos asociados</h3>
      {data.equipment.length ? <ul>{data.equipment.map((item) => <li key={item.id}>{item.name}</li>)}</ul>
        : <p>No hay equipos asociados.</p>}
      {canCreateEquipment && (newEquipment ? <QuickEquipment customerId={id} onCancel={() => setNewEquipment(false)}
        onCreated={() => {
          setNewEquipment(false);
          setNotice("Equipo registrado y asociado al cliente.");
          void queryClient.invalidateQueries({ queryKey });
          void queryClient.invalidateQueries({ queryKey: ["equipment-for-order"] });
          void queryClient.invalidateQueries({ queryKey: ["equipment"] });
        }} /> : <button type="button" onClick={() => setNewEquipment(true)}>+ Nuevo equipo</button>)}
      <h3>Historial de órdenes</h3>
      {data.orders.length ? <div className="table-scroll"><table className="data-table">
        <thead><tr><th>Orden</th><th>Fecha de recepción</th><th>Equipo</th><th>Estado</th></tr></thead>
        <tbody>{data.orders.map((order) => <tr key={order.id}>
          <td>{order.number}</td><td>{new Date(order.receivedAt).toLocaleDateString("es-AR")}</td>
          <td>{order.equipment.name}</td><td>{order.status}</td>
        </tr>)}</tbody>
      </table></div> : <p>No hay órdenes en el historial disponible.</p>}
    </>}
  </section>;
}

export function CustomerPage({
  permissions,
  onBack
}: {
  permissions: string[];
  onBack(): void;
}) {
  const queryClient = useQueryClient();
  const canCreate = permissions.includes("clientes.crear");
  const canEdit = permissions.includes("clientes.editar");
  const [selectedCustomerId, setSelectedCustomerId] = useState<string | null>(null);
  const [searchInput, setSearchInput] = useState("");
  const [search, setSearch] = useState("");
  const [form, setForm] = useState<CreateCustomerInput>(emptyForm);
  const [formError, setFormError] = useState("");
  const [notice, setNotice] = useState("");

  const customersQuery = useQuery({
    queryKey: ["customers", search],
    queryFn: () => listCustomers(search)
  });

  const createMutation = useMutation({
    mutationFn: createCustomer,
    onSuccess: async (customer) => {
      setForm(emptyForm);
      setFormError("");
      setNotice(`Cliente ${publicText(customer.code)} registrado correctamente.`);
      await queryClient.invalidateQueries({ queryKey: ["customers"] });
    },
    onError: (error) => {
      setFormError(customerError(error, "No se pudo registrar el cliente."));
    }
  });

  function submitSearch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSearch(searchInput.trim());
  }

  function submitCustomer(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setFormError("");
    setNotice("");
    createMutation.mutate(form);
  }

  function updateField<K extends keyof CreateCustomerInput>(key: K, value: CreateCustomerInput[K]) {
    setForm((current) => ({ ...current, [key]: value }));
  }

  return (
    <section className="workspace-page">
      <div className="workspace-heading">
        <div>
          <p className="eyebrow">OPERACIÓN · PERSONAS</p>
          <h1>Clientes</h1>
          <p className="muted">Consulta y alta de clientes registrados en el sistema central.</p>
        </div>
        <button className="button-secondary" onClick={onBack}>Volver al resumen</button>
      </div>

      <form className="search-bar" onSubmit={submitSearch}>
        <label htmlFor="customer-search">Buscar por nombre, documento, teléfono o código</label>
        <div className="search-controls">
          <input id="customer-search" value={searchInput} onChange={(event) => setSearchInput(event.target.value)}
            placeholder="Ej.: DNI, apellido o CLI-…" maxLength={120} />
          <button type="submit">Buscar</button>
        </div>
      </form>

      {canCreate && (
        <details className="customer-create" open>
          <summary>Registrar nuevo cliente</summary>
          <form onSubmit={submitCustomer} className="customer-form">
            <div className="form-grid">
              <div><label htmlFor="customer-first-name">Nombre *</label><input id="customer-first-name" required maxLength={120}
                value={form.firstName} onChange={(event) => updateField("firstName", event.target.value)} /></div>
              <div><label htmlFor="customer-last-name">Apellido *</label><input id="customer-last-name" required maxLength={120}
                value={form.lastName} onChange={(event) => updateField("lastName", event.target.value)} /></div>
              <div><label htmlFor="customer-document-type">Tipo de documento *</label>
                <select id="customer-document-type" value={form.documentType} onChange={(event) => updateField("documentType", event.target.value)}>
                  <option value="DNI">DNI</option><option value="CUIT">CUIT</option><option value="PASAPORTE">Pasaporte</option><option value="OTRO">Otro</option>
                </select>
              </div>
              <div><label htmlFor="customer-document-number">Número de documento *</label><input id="customer-document-number" required maxLength={32}
                value={form.documentNumber} onChange={(event) => updateField("documentNumber", event.target.value)} /></div>
              <div><label htmlFor="customer-email">Correo electrónico</label><input id="customer-email" type="email" maxLength={254}
                value={form.email} onChange={(event) => updateField("email", event.target.value)} /></div>
              <div><label htmlFor="customer-phone">Teléfono</label><input id="customer-phone" maxLength={32}
                value={form.phone} onChange={(event) => updateField("phone", event.target.value)} /></div>
            </div>
            {formError && <p className="form-error" role="alert">{formError}</p>}
            <button type="submit" disabled={createMutation.isPending}>
              {createMutation.isPending ? "Guardando…" : "Guardar cliente"}
            </button>
          </form>
        </details>
      )}

      {selectedCustomerId && <CustomerRecord canCreateEquipment={permissions.includes("equipos.crear")} key={selectedCustomerId} id={selectedCustomerId} canEdit={canEdit}
        onClose={() => setSelectedCustomerId(null)} />}
      {notice && <p className="success-note" role="status">{notice}</p>}
      {customersQuery.isPending && <p className="empty-state">Cargando clientes…</p>}
      {customersQuery.isError && <p className="form-error" role="alert">
        {customersQuery.error instanceof ApiError ? customersQuery.error.message : "No se pudieron cargar los clientes."}
      </p>}
      {customersQuery.data && (
        <div className="data-panel">
          <div className="data-panel-heading"><strong>Clientes registrados</strong><span>{customersQuery.data.length} resultados</span></div>
          {customersQuery.data.length === 0
            ? <p className="empty-state">No hay clientes que coincidan con la búsqueda.</p>
            : <div className="table-scroll"><table className="data-table">
              <thead><tr><th>Cliente</th><th>Documento</th><th>Contacto</th><th>Estado</th></tr></thead>
              <tbody>{customersQuery.data.map((customer) => (
                <tr key={customer.id}>
                  <td><button type="button" className="button-secondary compact" onClick={() => setSelectedCustomerId(customer.id)}>
                    {customer.lastName}, {customer.firstName}
                  </button><small>{publicText(customer.code)}</small></td>
                  <td>{customer.documentType} {customer.documentNumber}</td>
                  <td>{customer.phone || "—"}<small>{customer.email || "Sin correo"}</small></td>
                  <td><span className={customer.status === "ACTIVO" ? "status-pill active" : "status-pill"}>{customer.status}</span></td>
                </tr>
              ))}</tbody>
            </table></div>}
        </div>
      )}
    </section>
  );
}
