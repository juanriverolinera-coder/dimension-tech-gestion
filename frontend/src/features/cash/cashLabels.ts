type Box = { id: string; code?: string };

const isPrincipal = (code?: string) => /^PRINCIPAL(?:-|$)/i.test(code ?? "");

export function cashBoxLabels(boxes: readonly Box[]) {
  const ordered = [...boxes].sort((a, b) =>
    Number(isPrincipal(b.code)) - Number(isPrincipal(a.code)) || (a.code ?? a.id).localeCompare(b.code ?? b.id, "es-AR"));
  return new Map(ordered.map((box, index) => [
    box.id, `Caja ${index + 1}${isPrincipal(box.code) ? " (Principal)" : ""}`
  ]));
}

type Session = { boxId: string; boxCode: string; posCode: string; currency: string; number?: string };

export function cashSessionLabel(session: Session, labels: ReadonlyMap<string, string>) {
  const cashBox = labels.get(session.boxId) ?? (isPrincipal(session.boxCode) ? "Caja 1 (Principal)" : "Caja");
  const pos = /^PRINCIPAL-[0-9a-f]+$/i.test(session.posCode) ? "Principal" : session.posCode;
  return [session.number, cashBox, `POS ${pos}`, session.currency].filter(Boolean).join(" · ");
}
