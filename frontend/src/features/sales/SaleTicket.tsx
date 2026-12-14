import { useEffect, useRef, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { ApiError, apiRequest } from "../../api/client";
import { SaleInvoiceForm, type InvoiceType } from "./SaleInvoiceForm";
import ticketCss from "./saleTicket.css?raw";
import "./saleTicket.css";

type Header = {
  number: string; state: string; total: number; currency: string; confirmedAt: string; timeZone: string;
  customer: string; branch: string; address: string | null; phone: string | null;
  commercialName: string | null; legalName: string | null; cuit: string | null; footer: string | null;
};
type Fiscal = { type: string; number: number; cae: string; expiresOn: string; issuedOn: string;
  pointOfSale: number; issuerCuit: string; environment: string };
type Ticket = { header: Header; lines: { description: string; sku: string; quantity: number; unitPrice: number; subtotal: number }[];
  payments: { name: string; amount: number }[]; fiscal: Fiscal | null };
type DaySale = Pick<Header, "number" | "state" | "total" | "currency" | "confirmedAt" | "customer"> & { id: string };

const amount = (value: number, currency: string) =>
  new Intl.NumberFormat("es-AR", { style: "currency", currency, currencyDisplay: currency === "ARS" ? "symbol" : "code" }).format(value).replace(/^\$(?=\d)/, "$ ");

function copyTemplate(ticket: Ticket) {
  const { header, fiscal, lines, payments } = ticket;
  const official = fiscal && /^(produc(cion|tion)|prod)$/i.test(fiscal.environment);
  const invoiceTypes: Record<string, string> = { "1": "A", "6": "B", "11": "C", "51": "M" };
  const type = fiscal && (invoiceTypes[fiscal.type] ?? fiscal.type);
  return <article className="sale-ticket">
    <header><h3>{header.commercialName ?? header.branch}</h3>
      {header.legalName && <div>{header.legalName}</div>}
      <div>{header.branch}{header.address ? ` · ${header.address}` : ""}</div>
      {header.phone && <div>{header.phone}</div>}
      {(fiscal?.issuerCuit || header.cuit) && <div>CUIT {fiscal?.issuerCuit ?? header.cuit}</div>}
    </header>
    <p><strong>{official ? `Factura ${type}` : "Comprobante interno de venta"}</strong> · {header.number}</p>
    <p>{new Intl.DateTimeFormat("es-AR", { dateStyle: "short", timeStyle: "short", timeZone: header.timeZone })
      .format(new Date(header.confirmedAt))} · {header.state}</p>
    <p>Cliente: {header.customer}</p>
    {fiscal && <section>
      {!official && <p>Comprobante fiscal de prueba · {fiscal.environment}</p>}
      <p>Factura {type} {String(fiscal.pointOfSale).padStart(5, "0")}-{String(fiscal.number).padStart(8, "0")}</p>
      <p>Emisión {fiscal.issuedOn} · CAE {fiscal.cae} · Vence {fiscal.expiresOn}</p>
    </section>}
    <table><thead><tr><th>Artículo</th><th>Importe</th></tr></thead>
      <tbody>{lines.map((line, index) => <tr key={index}>
        <td><div className="sale-ticket-item">{line.quantity} x {line.description}</div></td>
        <td className="sale-ticket-item-total">{amount(line.subtotal, header.currency)}</td>
      </tr>)}</tbody>
    </table>
    <p className="sale-ticket-total"><strong>Total {amount(header.total, header.currency)}</strong></p>
    <h4>Medios de pago</h4>
    <ul>{payments.map(payment => <li key={payment.name}>{payment.name} · {amount(payment.amount, header.currency)}</li>)}</ul>
    {!official && <p>Comprobante sin validez fiscal.</p>}
    {header.footer && <footer>{header.footer}</footer>}
  </article>;
}

export function SaleTicketDialog({ saleId, invoiceType, onClose }: { saleId: string; invoiceType?: InvoiceType; onClose(): void }) {
  const query = useQuery({ queryKey: ["sale-ticket", saleId],
    queryFn: ({ signal }) => apiRequest<Ticket>(`/sales/${encodeURIComponent(saleId)}/ticket`, { signal }), retry: false });
  const dialog = useRef<HTMLDialogElement>(null);
  const preview = useRef<HTMLDivElement>(null);
  const frame = useRef<HTMLIFrameElement>(null);
  const [format, setFormat] = useState("80");
  const [printError, setPrintError] = useState("");
  useEffect(() => {
    if (dialog.current?.showModal) dialog.current.showModal();
    else dialog.current?.setAttribute("open", "");
  }, []);

  function print() {
    const doc = frame.current?.contentDocument;
    const win = frame.current?.contentWindow;
    const content = preview.current?.firstElementChild;
    if (!doc || !win || !content) return;
    try {
      const style = doc.createElement("style");
      style.textContent = `${ticketCss}
        body { margin: 0; width: ${format === "80" ? 74 : 188}mm; font-family: Arial,sans-serif; }
        .sale-ticket { padding: 0; max-width: none; }`;
      doc.head.replaceChildren(style);
      doc.body.replaceChildren(doc.importNode(content, true));
      const height = Math.max(50, Math.ceil(doc.body.getBoundingClientRect().height * 25.4 / 96) + 7);
      style.textContent += format === "80"
        ? `@page { size: 80mm ${height}mm; margin: 3mm; }`
        : "@page { size: A4; margin: 11mm; }";
      setPrintError("");
      win.print();
    } catch {
      setPrintError("No se pudo preparar el documento de impresión.");
    }
  }

  return <dialog ref={dialog} className="sale-ticket-dialog" aria-label="Ticket de venta"
    onCancel={event => { event.preventDefault(); onClose(); }}>
    <div className="data-panel-heading"><h2>Ticket de venta</h2>
      <button type="button" className="button-secondary" onClick={onClose}>Cerrar ticket</button></div>
    {query.isPending && <p role="status">Preparando comprobante…</p>}
    {query.isError && <><p role="alert">{query.error instanceof ApiError ? query.error.message : "No se pudo cargar el comprobante."}</p>
      <button type="button" onClick={() => void query.refetch()}>Reintentar comprobante</button></>}
    {query.data && <>
      {invoiceType && !query.data.fiscal && <SaleInvoiceForm total={Number(query.data.header.total)} saleId={saleId} type={invoiceType}
        onAuthorized={() => void query.refetch()} />}
      <div ref={preview}>{copyTemplate(query.data)}</div>
      <div className="action-row">
        <label>Formato de impresión <select value={format} onChange={event => setFormat(event.target.value)}>
          <option value="80">Térmica de 80 mm</option><option value="A4">Hoja A4</option>
        </select></label>
        <button type="button" onClick={print}>Imprimir ticket / factura</button>
      </div>
    </>}
    {printError && <p role="alert">{printError}</p>}
    <iframe ref={frame} className="sale-ticket-frame" title="Documento del ticket de venta" aria-hidden="true" tabIndex={-1} />
  </dialog>;
}

export function TodaySales({ branchId, onTicket }: { branchId: string; onTicket(id: string): void }) {
  const [page, setPage] = useState(0);
  const query = useQuery({ queryKey: ["today-sales", branchId, page],
    queryFn: ({ signal }) => apiRequest<{ sales: DaySale[]; hasNext: boolean }>(
      `/sales/today?branchId=${encodeURIComponent(branchId)}&page=${page}`, { signal }), retry: false });
  return <section className="data-panel" aria-label="Ventas del día">
    <h2>Ventas del día</h2>
    {query.isPending && <p role="status">Cargando ventas…</p>}
    {query.isError && <p role="alert">{query.error instanceof ApiError ? query.error.message : "No se pudieron cargar las ventas."}</p>}
    {query.data?.sales.length === 0 && <p>No hay ventas confirmadas hoy en esta sucursal.</p>}
    {query.data && query.data.sales.length > 0 && <div className="table-scroll"><table className="data-table">
      <thead><tr><th>Venta</th><th>Cliente</th><th>Estado</th><th>Total</th><th>Comprobante</th></tr></thead>
      <tbody>{query.data.sales.map(sale => <tr key={sale.id}><td>{sale.number}</td><td>{sale.customer}</td>
        <td>{sale.state}</td><td>{amount(sale.total, sale.currency)}</td>
        <td><button type="button" className="button-secondary" onClick={() => onTicket(sale.id)}>Reimprimir {sale.number}</button></td>
      </tr>)}</tbody>
    </table></div>}
    <div className="action-row">
      {page > 0 && <button type="button" onClick={() => setPage(page - 1)}>Anterior</button>}
      {query.data?.hasNext && <button type="button" onClick={() => setPage(page + 1)}>Siguiente</button>}
    </div>
  </section>;
}
