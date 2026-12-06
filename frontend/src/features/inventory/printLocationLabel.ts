import type { InventoryLocation } from "./inventoryApi";

export type LabelPaper = "A4" | "LABEL_70_40" | "LABEL_50_30";
export type LabelSettings = { paper: LabelPaper; copies: number };

export const labelPaperOptions: { value: LabelPaper; label: string }[] = [
  { value: "LABEL_70_40", label: "Etiqueta 70 × 40 mm" },
  { value: "LABEL_50_30", label: "Etiqueta 50 × 30 mm" },
  { value: "A4", label: "Hoja A4" }
];

export function printLocationLabel(location: InventoryLocation, settings: LabelSettings): boolean {
  const page = window.open("", "_blank");
  if (!page) return false;
  const paper = settings.paper === "A4" ? "A4" : settings.paper === "LABEL_50_30" ? "50mm 30mm" : "70mm 40mm";
  const copies = Math.min(50, Math.max(1, Math.floor(settings.copies) || 1));
  const doc = page.document;
  doc.title = "Etiqueta de ubicación - Dimensión Tech";
  const style = doc.createElement("style");
  style.textContent = `@page { size: ${paper}; margin: ${settings.paper === "A4" ? "10mm" : "2mm"}; }
    body { font-family: Arial, sans-serif; color: #111; margin: 0; }
    .label { box-sizing: border-box; padding: 2mm; border: 1px solid #777; margin-bottom: 3mm;
      break-inside: avoid; page-break-inside: avoid; overflow-wrap: anywhere; }
    .brand { font-size: 10pt; font-weight: bold; }
    .location { font-size: 14pt; font-weight: bold; margin: 2mm 0 1mm; }
    .detail { font-size: 9pt; margin: 1mm 0; }
    .identifier { font-family: monospace; font-size: 8pt; margin-top: 2mm; }
    @media print { .label { border: 0; } }`;
  doc.head.appendChild(style);
  for (let i = 0; i < copies; i++) {
    const label = doc.createElement("section");
    label.className = "label";
    for (const [className, value] of [
      ["brand", "DIMENSIÓN TECH · INVENTARIO"],
      ["location", location.locationCode],
      ["detail", location.locationName],
      ["detail", `${location.branchCode} · ${location.sku}`],
      ["detail", location.productName],
      ["identifier", location.qrPayload]
    ]) {
      const line = doc.createElement("div");
      line.className = className;
      line.textContent = value;
      label.appendChild(line);
    }
    doc.body.appendChild(label);
  }
  page.focus();
  page.print();
  return true;
}
