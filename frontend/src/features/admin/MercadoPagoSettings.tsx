import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, apiRequest } from "../../api/client";

type Environment = "sandbox" | "production";
type Status = { credentialsStored: boolean; verified: boolean; enabled: boolean; environment: Environment };
const path = "/admin/integrations/mercado-pago";
const key = ["mercado-pago-installation"];

export function MercadoPagoSettings({ onEnabled }: { onEnabled(): void }) {
  const cache = useQueryClient();
  const [environment, setEnvironment] = useState<Environment | null>(null);
  const query = useQuery({ queryKey: key, queryFn: () => apiRequest<Status>(path), retry: false });
  const save = useMutation({
    gcTime: 0,
    mutationFn: ({ suffix, method, body }: { suffix: string; method: string; body?: unknown }) =>
      apiRequest<Status>(path + suffix, { method, body: body === undefined ? undefined : JSON.stringify(body) }),
    onSuccess: (state, operation) => {
      cache.setQueryData(key, state);
      if (operation.suffix === "/enabled" || operation.suffix === "/credentials") onEnabled();
    }
  });
  const status = query.data;
  const error = save.error ?? query.error;
  const selected = environment ?? status?.environment ?? "sandbox";
  return <section className="data-panel" aria-label="Configuración de Mercado Pago">
    <h2>Mercado Pago / Mercado Libre</h2>
    <p className="field-hint">El entorno determina qué terminales podés vincular. El cobro Point desde Ventas funciona en Sandbox.</p>
    {error && <p role="alert">{error instanceof ApiError ? error.message : "No se pudo configurar Mercado Pago."}</p>}
    <p role="status">{status?.enabled ? (status.environment === "production" ? "Activo en producción" : "Activo en pruebas") : status?.verified ? "Conexión verificada" : status?.credentialsStored ? "Credenciales guardadas" : "Credenciales pendientes"}</p>
    <form className="customer-form" onSubmit={event => {
      event.preventDefault();
      const form = event.currentTarget;
      const data = new FormData(form);
      save.mutate({ suffix: "/credentials", method: "PUT", body: {
        accessToken: String(data.get("accessToken")).trim(), publicKey: String(data.get("publicKey")).trim(), environment: selected
      } }, { onSuccess: () => { form.reset(); setEnvironment(null); save.reset(); } });
    }}>
      <div className="form-grid">
        <label>Entorno<select value={selected} onChange={event => setEnvironment(event.target.value as Environment)}>
          <option value="sandbox">Pruebas / Sandbox</option>
          <option value="production">Producción (Local real)</option>
        </select></label>
        <label>Access Token<input name="accessToken" type="password" autoComplete="new-password" required maxLength={512}
          onChange={event => {
            const token = event.target.value.trim();
            if (token.startsWith("TEST-")) setEnvironment("sandbox");
            if (token.startsWith("APP_USR-")) setEnvironment("production");
          }} /></label>
        <label>Public Key<input name="publicKey" type="password" autoComplete="new-password" required maxLength={512} /></label>
      </div>
      <button disabled={save.isPending || query.isPending}>Guardar credenciales de Mercado Pago</button>
    </form>
    {status?.credentialsStored && !status.verified && <p className="field-hint">
      Podés probar la conexión o activar Mercado Pago. La activación verifica el token si todavía está pendiente.
    </p>}
    <div className="action-row">
      <button type="button" className="button-secondary" disabled={save.isPending || !status?.credentialsStored}
        onClick={() => save.mutate({ suffix: "/verify", method: "POST" })}>Probar conexión con Mercado Pago</button>
      <button type="button" role="switch" aria-checked={status?.enabled ?? false}
        disabled={save.isPending || !status?.credentialsStored}
        onClick={() => save.mutate({ suffix: "/enabled", method: "PUT", body: { enabled: !status?.enabled } })}>
        {status?.enabled ? "Desactivar Mercado Pago" : "Activar Mercado Pago"}
      </button>
    </div>
  </section>;
}
