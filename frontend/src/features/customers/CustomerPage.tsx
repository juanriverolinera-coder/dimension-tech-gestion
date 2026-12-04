import { useState, type FormEvent } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError } from "../../api/client";
import { createCustomer, listCustomers, updateCustomer, type CreateCustomerInput } from "./customerApi";

const emptyForm: CreateCustomerInput = {
  firstName: "",
  lastName: "",
  documentType: "DNI",
  documentNumber: "",
  documentCountry: "AR",
  email: "",
  phone: ""
};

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
  const [editingCustomerId, setEditingCustomerId] = useState<string | null>(null);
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
    mutationFn: ({ id, input }: { id: string | null; input: CreateCustomerInput }) => id ? updateCustomer(id, input) : createCustomer(input),
    onSuccess: async (customer) => {
      setForm(emptyForm);
      setEditingCustomerId(null);
      setFormError("");
      setNotice(`Cliente ${customer.code} ${editingCustomerId ? "actualizado" : "registrado"} correctamente.`);
      await queryClient.invalidateQueries({ queryKey: ["customers"] });
    },
    onError: (error) => {
      setFormError(error instanceof ApiError ? error.message : "No se pudo registrar el cliente.");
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
    createMutation.mutate({ id: editingCustomerId, input: form });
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

      {(canCreate || canEdit) && (
        <details className="customer-create" open>
          <summary>{editingCustomerId ? "Editar cliente" : "Registrar nuevo cliente"}</summary>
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
              {createMutation.isPending ? "Guardando…" : editingCustomerId ? "Guardar cambios" : "Guardar cliente"}
            </button>
          </form>
        </details>
      )}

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
              <thead><tr><th>Cliente</th><th>Documento</th><th>Contacto</th><th>Estado</th>{canEdit && <th>Acciones</th>}</tr></thead>
              <tbody>{customersQuery.data.map((customer) => (
                <tr key={customer.id}>
                  <td><strong>{customer.lastName}, {customer.firstName}</strong><small>{customer.code}</small></td>
                  <td>{customer.documentType} {customer.documentNumber}</td>
                  <td>{customer.phone || "—"}<small>{customer.email || "Sin correo"}</small></td>
                  <td><span className={customer.status === "ACTIVO" ? "status-pill active" : "status-pill"}>{customer.status}</span></td>
                  {canEdit && <td><button type="button" className="button-secondary compact" onClick={() => { setEditingCustomerId(customer.id); setForm({ firstName: customer.firstName, lastName: customer.lastName, documentType: customer.documentType, documentNumber: customer.documentNumber, documentCountry: "AR", email: customer.email ?? "", phone: customer.phone ?? "" }); setFormError(""); setNotice(""); }}>Editar</button></td>}
                </tr>
              ))}</tbody>
            </table></div>}
        </div>
      )}
    </section>
  );
}
