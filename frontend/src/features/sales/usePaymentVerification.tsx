import { publicText } from "../../lib/publicText";
import { useState } from "react";

export type DestinationAccount = {
  paymentMethodId: string; accountId: string; name: string; code: string; currency: string;
};

export function usePaymentVerification(account: DestinationAccount | undefined, amount: number, context: unknown[], busy: boolean, channel: "bank" | "qr" = "bank") {
  const qr = channel === "qr";
  const key = JSON.stringify([account?.accountId, amount, ...context]);
  const [check, setCheck] = useState({ key, reference: "", verified: false });
  if (check.key !== key) setCheck({ key, reference: "", verified: false });
  if (!(amount > 0)) return { error: "", fields: null };
  if (!account) {
    const error = qr ? "Configurá una cuenta de destino para Mercado Pago / QR en esta sucursal y moneda."
      : "Configurá una cuenta bancaria de destino para esta moneda antes de cobrar.";
    return { error, fields: <p role="alert">{error}</p> };
  }
  return {
    error: check.verified ? "" : qr ? "Confirmá la acreditación QR para continuar." : "Confirmá la acreditación bancaria para continuar.",
    confirmation: { accountId: account.accountId, verified: check.verified, reference: check.reference.trim() || null },
    fields: <fieldset className="form-span" disabled={busy}>
      <legend>{qr ? "Acreditación QR en mostrador" : "Transferencia bancaria"}</legend>
      <p>Cuenta de destino · <strong>{account.name} ({publicText(account.code)}) · {account.currency}</strong></p>
      <label>{qr ? "N.º de operación / comprobante Mercado Pago" : "Referencia / N.º de operación"} (opcional)
        <input maxLength={128} value={check.reference}
          onChange={e => setCheck({ key, reference: e.target.value, verified: false })} />
      </label>
      <label className="check-label"><input type="checkbox" required checked={check.verified}
        onChange={e => setCheck({ ...check, verified: e.target.checked })} />
        {qr ? "Verifiqué el ingreso del pago QR en Mercado Pago" : "Verifiqué el ingreso del dinero en la cuenta bancaria"}
      </label>
    </fieldset>
  };
}
