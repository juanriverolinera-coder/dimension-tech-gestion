import { useState } from "react";
import { useMutation } from "@tanstack/react-query";
import { ApiError, apiRequest } from "../../api/client";

export type InvoiceType = "A" | "B" | "C";

export function SaleInvoiceForm({ saleId, type, total, onAuthorized }: {
  saleId: string; type: InvoiceType; total: number; onAuthorized(): void;
}) {
  const identify = total >= 10_000_000;
  const [documentType, setDocumentType] = useState(type === "A" ? "80" : identify ? "96" : "99");
  const issue = useMutation({
    mutationFn: (data: FormData) => apiRequest<{ status: string }>(`/sales/${encodeURIComponent(saleId)}/invoice`, {
      method: "POST",
      body: JSON.stringify({
        type, documentType, documentNumber: documentType === "99" ? "0" : data.get("documentNumber"),
        receiverVatCondition: documentType === "99" ? 5 : Number(data.get("receiverVatCondition")),
        vatId: type === "C" ? null : Number(data.get("vatId"))
      })
    }),
    onSuccess: result => { if (result.status === "AUTORIZADO") onAuthorized(); }
  });
  const rejected = issue.data?.status === "RECHAZADO";
  return <form className="customer-form" aria-label={`Factura ${type}`} onSubmit={event => {
    event.preventDefault();
    issue.mutate(new FormData(event.currentTarget));
  }}>
    <h3>Factura {type}</h3>
    <p>El cobro ya está registrado. Confirmá los datos fiscales para solicitar el CAE en el entorno fiscal configurado.</p>
    <fieldset className="form-grid" disabled={issue.isPending}>
      {identify && type !== "A" && <p>Por el importe de la venta, ingresá DNI o CUIT del comprador.</p>}
      <label>Documento del receptor<select value={documentType} onChange={event => setDocumentType(event.target.value)}>
        <option value="80">CUIT</option>
        {type !== "A" && <><option value="96">DNI</option>{!identify && <option value="99">Consumidor Final sin documento</option>}</>}
      </select></label>
      {documentType !== "99" && <>
        <label>Número de documento<input name="documentNumber" inputMode="numeric" required
          pattern={documentType === "80" ? "[0-9]{11}" : "[0-9]{7,8}"} /></label>
        <label>Condición de IVA del receptor<select name="receiverVatCondition" required defaultValue={type === "A" ? "1" : "5"}>
          {type !== "B" && documentType === "80" && <><option value="1">Responsable Inscripto</option>
          <option value="6">Monotributo</option></>}
          {type !== "A" && <><option value="5">Consumidor Final</option>{documentType === "80" && <option value="4">Exento</option>}</>}
        </select></label>
      </>}
      {type !== "C" && <label>Alícuota de IVA de toda la venta<select name="vatId" required defaultValue="">
        <option value="">Seleccionar alícuota</option><option value="5">21 %</option><option value="4">10,5 %</option>
        <option value="6">27 %</option><option value="8">5 %</option><option value="9">2,5 %</option><option value="3">0 %</option>
      </select></label>}
    </fieldset>
    {issue.isError && <p role="alert">{issue.error instanceof ApiError ? issue.error.message : "No se pudo solicitar el CAE."}</p>}
    {rejected && <p role="alert">ARCA rechazó la factura. El cobro está registrado. Consultá el rechazo en Configuración.</p>}
    {issue.data && issue.data.status !== "AUTORIZADO" && !rejected && <p role="alert">
      {issue.data.status === "NO_AUTORIZADO" ? "ARCA no autorizó el comprobante." : "La autorización todavía está pendiente."}
      {" "}Podés consultar o reintentar esta misma factura sin repetir el cobro.
    </p>}
    <button disabled={issue.isPending || rejected || issue.data?.status === "AUTORIZADO"}>
      {issue.isPending ? "Consultando ARCA…" : issue.data ? "Consultar o reintentar factura" : "Emitir factura electrónica"}
    </button>
  </form>;
}
