import { useMutation } from "@tanstack/react-query";
import { ApiError } from "../../api/client";
import { createCustomer, type Customer } from "./customerApi";

export function QuickCustomer({ onCreated, onCancel }: { onCreated(customer: Customer): void; onCancel(): void }) {
  const create = useMutation({
    mutationFn: (data: FormData) => {
      const value = (key: string) => String(data.get(key) ?? "").trim();
      return createCustomer({
        firstName: value("name"), lastName: value("lastName"), documentNumber: value("document"),
        documentType: value("type"), documentCountry: value("country"), phone: value("phone"), email: value("email"),
      });
    },
    onSuccess: onCreated,
  });
  return <form className="customer-form" aria-label="Nuevo cliente" onSubmit={event => {
    event.preventDefault();
    if (!create.isPending) create.mutate(new FormData(event.currentTarget));
  }}>
    <fieldset className="form-grid" disabled={create.isPending}>
      <label>Nombre <input name="name" required maxLength={120} /></label>
      <label>Apellido <input name="lastName" required maxLength={120} /></label>
      <label>Tipo de documento <select name="type"><option>DNI</option><option>CUIT</option><option>PASAPORTE</option><option>OTRO</option></select></label>
      <label>Número de documento <input name="document" required maxLength={32} /></label>
      <label>País del documento <input name="country" defaultValue="AR" required pattern="[A-Za-z]{2}" maxLength={2} /></label>
      <label>Teléfono <input name="phone" type="tel" maxLength={32} /></label>
      <label>Correo electrónico <input name="email" type="email" maxLength={254} /></label>
    </fieldset>
    {create.isError && <p role="alert">{create.error instanceof ApiError ? create.error.message : "No se pudo registrar el cliente."}</p>}
    <button disabled={create.isPending}>Registrar cliente</button>
    <button type="button" className="button-secondary" disabled={create.isPending} onClick={onCancel}>Cancelar cliente</button>
  </form>;
}
