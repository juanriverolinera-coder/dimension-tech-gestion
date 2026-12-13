import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, apiRequest } from "../../api/client";

type Status = { credentialsStored: boolean; verified: boolean; enabled: boolean };
const path = "/admin/integrations/mercado-pago";
const key = ["mercado-pago-installation"];

export function MercadoPagoSettings({ onEnabled }: { onEnabled(): void }) {
  const cache = useQueryClient();
  const query = useQuery({ queryKey: key, queryFn: () => apiRequest<Status>(path), retry: false });
  const save = useMutation({
    gcTime: 0,
    mutationFn: ({ suffix, method, body }: { suffix: string; method: string; body?: unknown }) =>
      apiRequest<Status>(path + suffix, { method, body: body === undefined ? undefined : JSON.stringify(body) }),
    onSuccess: (state, operation) => {
      cache.setQueryData(key, state);
      if (operation.suffix === "/enabled") onEnabled();
    }
  });
  const status = query.data;
  const error = save.error ?? query.error;
  return <section className="data-panel" aria-label="Configuración de Mercado Pago">
    <h2>Mercado Pago / Mercado Libre</h2>
    <p className="field-hint">Usá las credenciales de prueba de tu aplicación. Point procesa cobros de prueba. QR independiente y links de pago todavía requieren su integración de cobro.</p>
    {error && <p role="alert">{error instanceof ApiError ? error.message : "No se pudo configurar Mercado Pago."}</p>}
    <p role="status">{status?.enabled ? "Activo en pruebas" : status?.verified ? "Conexión verificada" : status?.credentialsStored ? "Credenciales guardadas" : "Credenciales pendientes"}</p>
    <form className="customer-form" onSubmit={event => {
      event.preventDefault();
      const form = event.currentTarget;
      const data = new FormData(form);
      save.mutate({ suffix: "/credentials", method: "PUT", body: {
        accessToken: String(data.get("accessToken")).trim(), publicKey: String(data.get("publicKey")).trim()
      } }, { onSuccess: () => { form.reset(); save.reset(); } });
    }}>
      <div className="form-grid">
        <label>Access Token<input name="accessToken" type="password" autoComplete="new-password" required maxLength={512} /></label>
        <label>Public Key<input name="publicKey" type="password" autoComplete="new-password" required maxLength={512} /></label>
      </div>
      <button disabled={save.isPending || query.isPending}>Guardar credenciales de Mercado Pago</button>
    </form>
    <div className="action-row">
      <button type="button" className="button-secondary" disabled={save.isPending || !status?.credentialsStored}
        onClick={() => save.mutate({ suffix: "/verify", method: "POST" })}>Probar conexión con Mercado Pago</button>
      <button type="button" role="switch" aria-checked={status?.enabled ?? false}
        disabled={save.isPending || (!status?.enabled && !status?.verified)}
        onClick={() => save.mutate({ suffix: "/enabled", method: "PUT", body: { enabled: !status?.enabled } })}>
        {status?.enabled ? "Desactivar Mercado Pago" : "Activar Mercado Pago"}
      </button>
    </div>
  </section>;
}
