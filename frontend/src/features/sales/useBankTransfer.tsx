import { useState } from "react";

export type TransferAccount = {
  paymentMethodId: string; accountId: string; name: string; code: string; currency: string;
};

export function useBankTransfer(account: TransferAccount | undefined, amount: number, context: unknown[], busy: boolean) {
  const key = JSON.stringify([account?.accountId, amount, ...context]);
  const [check, setCheck] = useState({ key, reference: "", verified: false });
  if (check.key !== key) setCheck({ key, reference: "", verified: false });
  if (!(amount > 0)) return { error: "", fields: null };
  if (!account) {
    const error = "Configurá una cuenta bancaria de destino para esta moneda antes de cobrar.";
    return { error, fields: <p role="alert">{error}</p> };
  }
  return {
    error: check.verified ? "" : "Confirmá la acreditación bancaria para continuar.",
    confirmation: { accountId: account.accountId, verified: check.verified, reference: check.reference.trim() || null },
    fields: <fieldset className="form-span" disabled={busy}>
      <legend>Transferencia bancaria</legend>
      <p>Cuenta de destino · <strong>{account.name} ({account.code}) · {account.currency}</strong></p>
      <label>Referencia / N.º de operación (opcional)
        <input maxLength={128} value={check.reference}
          onChange={e => setCheck({ key, reference: e.target.value, verified: false })} />
      </label>
      <label><input type="checkbox" required checked={check.verified}
        onChange={e => setCheck({ ...check, verified: e.target.checked })} />
        Verifiqué el ingreso del dinero en la cuenta bancaria
      </label>
    </fieldset>
  };
}
