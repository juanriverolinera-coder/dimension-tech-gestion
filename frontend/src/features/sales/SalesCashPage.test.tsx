import { SaleInvoiceForm } from "./SaleInvoiceForm";
import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { SalesCashPage } from "./SalesCashPage";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

describe("módulo de ventas y caja", () => {
  it("elige la caja y el POS principales, y presenta los medios estándar para ventas", async () => {
    const paymentMethods = [
      ["cash", "EFECTIVO", "Efectivo"], ["transfer", "TRANSFERENCIA", "Transferencia bancaria"],
      ["debit", "DEBITO", "Tarjeta de débito"], ["credit", "CREDITO", "Tarjeta de crédito"],
      ["qr", "MERCADO_PAGO_QR", "Mercado Pago / QR"],
    ].map(([id, code, name]) => ({ id, code, name, requiresConfirmation: id === "qr" }));
    const request = vi.fn(async (url: string, init?: RequestInit) => {
      if (url.endsWith("/inventory/branches")) return Response.json([{ id: "cas", name: "Caseros", code: "CAS" }]);
      if (url.includes("/cash/catalog")) return Response.json({
        boxes: [{ id: "extra", code: "CJ-2", name: "Otra caja" }, { id: "main", code: "PRINCIPAL-01", name: "Caja principal" }],
        positions: [{ id: "extra-pos", boxId: "main", code: "POS-2", name: "Otro puesto" },
          { id: "main-pos", boxId: "main", code: "PRINCIPAL", name: "Puesto POS principal" }],
        openSessions: [], paymentMethods,
      });
      if (url.endsWith("/cash/sessions") && init?.method === "POST") {
        expect(JSON.parse(String(init.body))).toMatchObject({ boxId: "main", posId: "main-pos", initialFund: 0 });
        return Response.json({ id: "session", number: "CAJ-000001", boxId: "main", posId: "main-pos", state: "ABIERTA",
          initialFund: 0, currency: "ARS", theoreticalCash: 0 });
      }
      if (url.includes("/inventory/catalog")) return Response.json({ warehouses: [], products: [] });
      return Response.json([]);
    });
    vi.stubGlobal("fetch", request);
    render(<QueryClientProvider client={new QueryClient()}>
      <SalesCashPage permissions={["ventas.crear", "caja.ver", "caja.abrir"]} onBack={() => undefined} initialSection="cash" />
    </QueryClientProvider>);
    await screen.findByRole("option", { name: /Caja 1 \(Principal\)/ });
    expect(screen.getByLabelText("Caja")).toHaveValue("main");
    expect(within(screen.getByLabelText("Caja")).getByRole("option", { name: "Caja 2" })).toBeInTheDocument();
    expect(within(screen.getByLabelText("Caja")).queryByText(/PRINCIPAL-01/)).not.toBeInTheDocument();
    expect(screen.getByLabelText("Puesto POS")).toHaveValue("main-pos");
    fireEvent.click(screen.getByRole("button", { name: "Abrir caja" }));
    expect(await screen.findByText("Sesión de caja abierta.")).toBeInTheDocument();
    expect(screen.getByText("Comprobante de caja CAJ-000001")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /Ventas y devoluciones|Ventas de mostrador|Ventas/ }));
    const primary = screen.getByLabelText("Medio de pago principal");
    expect(primary).toHaveValue("cash");
    expect(within(primary).getByRole("option", { name: /Mercado Pago/ })).toBeInTheDocument();
    const additional = screen.getByLabelText("Medio adicional");
    expect(within(additional).getByRole("option", { name: /Tarjeta de débito/ })).toBeInTheDocument();
    expect(within(additional).queryByRole("option", { name: /Mercado Pago/ })).not.toBeInTheDocument();
  });

  it("autoselecciona la caja y el depósito únicos y cobra el total con débito", async () => {
    const request = vi.fn(async (url: string, init?: RequestInit) => {
      if (url.endsWith("/inventory/branches")) return Response.json([{ id: "cas", name: "Caseros", code: "CAS" }]);
      if (url.includes("/inventory/catalog")) return Response.json({ warehouses: [{ id: "dep", name: "Principal", code: "DP" }],
        products: [{ id: "prod", name: "Auricular", sku: "AUR-001", currency: "ARS", salePrice: 90000 }] });
      if (url.includes("/cash/catalog")) return Response.json({ boxes: [], positions: [],
        openSessions: [{ id: "session", number: "CAJ-000001", boxCode: "CJ", posCode: "POS", currency: "ARS" }],
        paymentMethods: [{ id: "cash", code: "EFECTIVO", name: "Efectivo" },
          { id: "debit", code: "DEBITO", name: "Tarjeta de débito" }] });
      if (url.endsWith("/sales") && init?.method === "POST") {
        return Response.json({ message: "Venta capturada para la prueba" }, { status: 409 });
      }
      return Response.json([]);
    });
    vi.stubGlobal("fetch", request);
    render(<QueryClientProvider client={new QueryClient()}>
      <SalesCashPage permissions={["ventas.crear"]} onBack={() => undefined} />
    </QueryClientProvider>);
    await screen.findByRole("option", { name: /CAJ-000001/ });
    expect(screen.getByLabelText("Sesión de caja abierta")).toHaveValue("session");
    fireEvent.change(screen.getByLabelText("Producto"), { target: { value: "AUR-001" } });
    fireEvent.keyDown(screen.getByLabelText("Producto"), { key: "Enter" });
    fireEvent.click(screen.getByRole("button", { name: "Agregar artículo al carrito" }));
    fireEvent.change(screen.getByLabelText("Medio adicional"), { target: { value: "debit" } });
    fireEvent.change(screen.getByLabelText("Importe adicional"), { target: { value: "40000" } });
    fireEvent.click(screen.getByRole("button", { name: "Agregar pago adicional" }));
    expect(screen.getByLabelText("Importe del medio principal")).toHaveValue(50000);
    fireEvent.change(screen.getByLabelText("Medio de pago principal"), { target: { value: "debit" } });
    expect(screen.getByLabelText("Importe del medio principal")).toHaveValue(90000);
    const confirm = screen.getByRole("button", { name: "Confirmar venta y cobro" });
    expect(confirm).toBeEnabled();
    fireEvent.click(confirm);
    await screen.findByText("Venta capturada para la prueba");
    const [, submitted] = request.mock.calls.find(([url, init]) => url.endsWith("/sales") && init?.method === "POST")!;
    expect(JSON.parse(String(submitted?.body))).toMatchObject({
      cashSessionId: "session", warehouseId: "dep", payments: [{ paymentMethodId: "debit", amount: 90000 }]
    });
  });

  it("cobra a Consumidor Final, renueva la clave e imprime desde el historial", async () => {
    const keys: string[] = [];
    const customers: unknown[] = [];
    const invoices: unknown[] = [];
    let arcaEnabled = false;
    const detailId = "4c73cdd1-538d-481f-a51e-0ec9e59f2aa3";
    const posted = { id: "v1", number: "V-CA01", state: "CONFIRMADA", currency: "ARS", total: 100,
      lines: [{ id: detailId, description: "Funda", sku: "PROD-01", quantity: 1, subtotal: 100 }] };
    const ticket = {
      header: { ...posted, confirmedAt: "2026-12-12T12:00:00Z", timeZone: "America/Argentina/Buenos_Aires",
        branch: "Caseros", address: "San Martín 42", legalName: "Dimensión Tech SA", commercialName: "Dimensión Tech",
        cuit: "30111222333", customer: "Consumidor Final" },
      lines: [{ description: "Auricular Inalámbrico Puxida C73 Blanco", sku: "PROD-00112233445566778899AABBCCDDEEFF", quantity: 1, unitPrice: 100, subtotal: 100 }],
      payments: [{ name: "Efectivo", amount: 100 }],
      fiscal: null,
    };
    const request = vi.fn(async (url: string, init?: RequestInit) => {
      if (url.endsWith("/inventory/branches")) return Response.json([{ id: "cas", name: "Caseros", code: "CAS" }]);
      if (url.includes("/inventory/catalog")) return Response.json({ warehouses: [{ id: "dep", name: "Principal", code: "DP" }],
        products: [{ id: "prod", sku: "PROD-01", name: "Funda", salePrice: 100, currency: "ARS" }] });
      if (url.includes("/cash/catalog")) return Response.json({ boxes: [], positions: [],
        openSessions: [{ id: "cash-session", boxCode: "CJ", posCode: "POS", currency: "ARS" }],
        paymentMethods: [{ id: "efectivo", code: "EFECTIVO", name: "Efectivo", requiresConfirmation: false }] });
      if (url.includes("/sales/today")) return Response.json({ sales: keys.length >= 2 ? [ticket.header] : [], hasNext: false });
      if (url.endsWith("/sales") && init?.method === "POST") {
        const payload = JSON.parse(String(init.body));
        keys.push(payload.idempotencyKey);
        customers.push(payload.customerId);
        if (keys.length === 1) return Response.json({ message: "Stock disponible insuficiente para completar la venta" }, { status: 409 });
        return Response.json(posted, { status: 201 });
      }
      if (url.includes("/sales/invoice-availability")) return Response.json({ enabled: arcaEnabled });
      if (url.endsWith("/sales/v1/invoice")) {
        invoices.push(JSON.parse(String(init?.body)));
        return Response.json({ status: "AUTORIZADO" });
      }
      if (url.endsWith("/sales/v1/ticket")) return Response.json(invoices.length ? {
        ...ticket, fiscal: { type: "11", number: 1, cae: "12345678901234", expiresOn: "2026-12-22",
          issuedOn: "2026-12-12", pointOfSale: 3, issuerCuit: "30111222333", environment: "homologacion" }
      } : ticket);
      if (url.includes("/sales/by-number?branchId=cas&number=V-CA01")) return Response.json({ id: posted.id });
      if (url.endsWith("/sales/v1")) return Response.json(posted);

      return Response.json([]);
    });
    vi.stubGlobal("fetch", request);
    render(<QueryClientProvider client={new QueryClient()}>
      <SalesCashPage permissions={["ventas.ver", "ventas.crear"]} onBack={() => undefined} initialSection="sales" />
    </QueryClientProvider>);
    await screen.findByRole("option", { name: /Caja · POS POS/ });
    fireEvent.change(screen.getByLabelText("Sesión de caja abierta"), { target: { value: "cash-session" } });
    expect(screen.getByLabelText("Cliente (opcional)")).toHaveDisplayValue("Consumidor Final");
    const fillCart = () => {
      fireEvent.change(screen.getByLabelText("Producto"), { target: { value: "PROD-01" } });
      fireEvent.keyDown(screen.getByLabelText("Producto"), { key: "Enter" });
      fireEvent.click(screen.getByRole("button", { name: "Agregar artículo al carrito" }));
      fireEvent.change(screen.getByLabelText("Importe del medio principal"), { target: { value: "100" } });
    };
    fillCart();
    const receiptType = screen.getByLabelText("Tipo de comprobante a emitir");
    expect(receiptType).toHaveDisplayValue("Ticket / Comprobante interno");
    fireEvent.change(receiptType, { target: { value: "C" } });
    expect(await screen.findByText(/ARCA aún no está habilitado/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Confirmar venta y cobro" })).toBeDisabled();
    fireEvent.change(receiptType, { target: { value: "TICKET" } });
    const confirm = screen.getByRole("button", { name: "Confirmar venta y cobro" });
    fireEvent.click(confirm);
    const error = await screen.findByText("Stock disponible insuficiente para completar la venta");
    expect(error.nextElementSibling).toBe(confirm);
    fireEvent.click(confirm);
    const modal = within(await screen.findByRole("dialog", { name: "Ticket de venta" }));
    const print = await modal.findByRole("button", { name: "Imprimir ticket / factura" });
    const frame = modal.getByTitle("Documento del ticket de venta") as HTMLIFrameElement;
    const browserPrint = vi.fn();
    frame.contentWindow!.print = browserPrint;
    fireEvent.click(print);
    expect(browserPrint).toHaveBeenCalledOnce();
    expect(frame.contentDocument?.head).toHaveTextContent(/size: 80mm \d+mm/);
    expect(frame.contentDocument?.body).toHaveTextContent("Consumidor Final");
    expect(frame.contentDocument?.body).toHaveTextContent("Efectivo");
    expect(frame.contentDocument?.body).toHaveTextContent("1 x Auricular Inalámbrico Puxida C73 Blanco");
    expect(frame.contentDocument?.body).not.toHaveTextContent("PROD-00112233445566778899AABBCCDDEEFF");
    expect(frame.contentDocument?.body.querySelector(".sale-ticket-item-total")).toHaveTextContent("$ 100,00");
    expect(frame.contentDocument?.body).toHaveTextContent("Dimensión Tech SA");
    fireEvent.change(modal.getByLabelText("Formato de impresión"), { target: { value: "A4" } });
    fireEvent.click(print);
    expect(frame.contentDocument?.head).toHaveTextContent("size: A4");
    fireEvent.click(modal.getByRole("button", { name: "Cerrar ticket" }));
    expect(screen.getByText("El carrito está vacío.")).toBeInTheDocument();
    expect(screen.getByLabelText("Número de venta")).toHaveValue("V-CA01");
    expect(screen.queryByText(detailId, { exact: false })).not.toBeInTheDocument();
    expect(screen.queryByPlaceholderText(/UUID/)).not.toBeInTheDocument();
    const search = screen.getByLabelText("Número de venta").closest("form")!;
    fireEvent.click(within(search).getByRole("button", { name: "Consultar" }));
    await waitFor(() => expect(request.mock.calls.some(([url]) => url.includes("/sales/by-number?branchId=cas&number=V-CA01"))).toBe(true));
    fireEvent.click(await screen.findByRole("button", { name: "Reimprimir V-CA01" }));
    fireEvent.click(within(await screen.findByRole("dialog", { name: "Ticket de venta" }))
      .getByRole("button", { name: "Cerrar ticket" }));
    fillCart();
    arcaEnabled = true;
    fireEvent.change(receiptType, { target: { value: "C" } });
    await waitFor(() => expect(confirm).toBeEnabled());
    fireEvent.click(confirm);
    const fiscalModal = within(await screen.findByRole("dialog", { name: "Ticket de venta" }));
    fireEvent.click(await fiscalModal.findByRole("button", { name: "Emitir factura electrónica" }));
    expect(await fiscalModal.findByText(/Comprobante fiscal de prueba/)).toBeInTheDocument();
    expect(invoices).toEqual([{ type: "C", documentType: "99", documentNumber: "0", receiverVatCondition: 5, vatId: null }]);
    expect(keys).toHaveLength(3);
    expect(keys[0]).toBe(keys[1]);
    expect(keys[2]).not.toBe(keys[1]);
    expect(customers).toEqual([null, null, null]);
  });

  it("presenta el error de sucursales en lugar de dejar el módulo sin contexto", async () => {
    const fetchMock = vi.fn().mockRejectedValue(new Error("network unavailable"));
    vi.stubGlobal("fetch", fetchMock);
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });

    render(<QueryClientProvider client={client}>
      <SalesCashPage permissions={["ventas.ver", "caja.ver"]} onBack={() => undefined} initialSection="cash" />
    </QueryClientProvider>);

    expect(await screen.findByText("No se pudieron consultar las sucursales de operación.")).toHaveAttribute("role", "alert");
    expect(screen.getByRole("heading", { name: "Ventas y caja" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Caja y cierres" })).toHaveClass("active");
  });
});

async function checkout(method: string, linked = true, configured = true, diagnostic?: string) {
    const sale = { id: "sale", number: "V-QR", state: "CONFIRMADA", currency: "ARS", total: 90000,
      lines: [{ id: "line", description: "Auricular", sku: "AUR-001", quantity: 1, unitPrice: 90000, subtotal: 90000 }] };
    const request = vi.fn(async (url: string, init?: RequestInit) => {
      if (url.endsWith("/inventory/branches")) return Response.json([{ id: "cas", name: "Caseros", code: "CAS" }]);
      if (url.includes("/inventory/catalog")) return Response.json({ warehouses: [{ id: "dep", name: "Principal", code: "DP" }],
        products: [{ id: "prod", name: "Auricular", sku: "AUR-001", currency: "ARS", salePrice: 90000 }] });
      if (url.includes("/cash/catalog")) return Response.json({ boxes: [], positions: [],
        openSessions: [{ id: "session", number: "CAJ-000001", boxId: "main", boxCode: "CJ", posCode: "POS", currency: "ARS" }],
        pointTerminals: linked ? [{ boxId: "other", terminalId: "OTHER" }, { boxId: "main", terminalId: "NCD300235653", paymentMethodId: "mp" }] : [],
        qrAccounts: configured ? [{ accountId: "wallet", paymentMethodId: "qr", name: "MP Caseros", code: "MP1", currency: "ARS" }] : [],
        transferAccounts: [{ accountId: "bank", paymentMethodId: "bank-pay", name: "Banco principal", code: "CTA", currency: "ARS" }],
        paymentMethods: [{ id: "credit", code: "CREDITO", name: "Crédito" },
          { id: "qr", code: "MERCADO_PAGO_QR", provider: "MERCADO_PAGO", requiresConfirmation: true, name: "Mercado Pago / QR" },
          { id: "bank-pay", code: "TRANSFERENCIA", name: "Transferencia bancaria" },
          { id: "cash", code: "EFECTIVO", name: "Efectivo" },
          { id: "debit", code: "DEBITO", name: "Tarjeta de débito" }] });
      if ((url.endsWith("/sales") && init?.method === "POST") || url.endsWith("/sales/sale")) return Response.json(sale);
      if (url.includes("/sales/invoice-availability")) return Response.json({ enabled: true });
      if (url.endsWith("/point-payments")) return Response.json({ saleId: sale.id, operationId: "op", diagnostic, state: diagnostic ? "RECHAZADA" : "PENDIENTE_CONFIRMACION" });
      if (url.endsWith("/point-payments/op")) return Response.json({ saleId: sale.id, saleNumber: sale.number,
        amount: sale.total, currency: sale.currency, diagnostic, state: diagnostic ? "RECHAZADA" : "CONFIRMADA", updatedAt: "2026-12-12T12:00:00Z" });
      if (url.endsWith("/sales/sale/ticket")) return Response.json({
        header: { ...sale, confirmedAt: "2026-12-12T12:00:00Z", timeZone: "America/Argentina/Buenos_Aires",
          branch: "Caseros", address: "San Martín 42", legalName: "Dimensión Tech SA", commercialName: "Dimensión Tech",
          cuit: "30111222333", customer: "Consumidor Final" },
        lines: sale.lines, payments: [{ name: method, amount: sale.total }], fiscal: null
      });
      return Response.json([]);
    });
    vi.stubGlobal("fetch", request);
    render(<QueryClientProvider client={new QueryClient()}>
      <SalesCashPage permissions={["ventas.crear"]} onBack={() => undefined} />
    </QueryClientProvider>);
    await screen.findByRole("option", { name: /CAJ-000001/ });
    expect(screen.getByLabelText("Sesión de caja abierta")).toHaveValue("session");
    fireEvent.change(screen.getByLabelText("Producto"), { target: { value: "AUR-001" } });
    fireEvent.keyDown(screen.getByLabelText("Producto"), { key: "Enter" });
    fireEvent.click(screen.getByRole("button", { name: "Agregar artículo al carrito" }));
    fireEvent.change(screen.getByLabelText("Medio de pago principal"), { target: { value: method } });
    return async (path: string) => {
      await waitFor(() => expect(request.mock.calls.some(([url, init]) => url.endsWith(path) && init?.method === "POST")).toBe(true));
      return JSON.parse(String(request.mock.calls.find(([url, init]) => url.endsWith(path) && init?.method === "POST")?.[1]?.body));
    };
}

it.each(["debit", "credit"])("ofrece el Point de la caja para %s y permite posnet manual", async method => {
  const posted = await checkout(method);
  const toggle = screen.getByLabelText("Registrar cobro con posnet externo");
  fireEvent.click(toggle);
  expect(screen.getByText("Confirmar venta y cobro")).toBeEnabled();
  fireEvent.click(screen.getByLabelText(/Enviar cobro al Point vinculado/));
  fireEvent.click(screen.getByText("Cobrar con Point (NCD300235653)"));
  expect(await posted("/point-payments")).toMatchObject({
    expectedTerminalId: "NCD300235653", cashSessionId: "session", paymentMethodId: "mp", expectedAmount: 90000
  });
});

it("exige verificar el ingreso en la cuenta de destino para el importe actual", async () => {
  const posted = await checkout("bank-pay");
  const submit = screen.getByText("Confirmar venta y cobro");
  expect(submit).toBeDisabled();
  expect(screen.getByText(/Banco principal/)).toBeInTheDocument();
  const check = screen.getByLabelText("Verifiqué el ingreso del dinero en la cuenta bancaria");
  fireEvent.click(check);
  expect(submit).toBeEnabled();
  fireEvent.click(screen.getByText("Agregar artículo al carrito"));
  expect(check).not.toBeChecked();
  fireEvent.change(screen.getByLabelText(/Referencia .*operación/), { target: { value: "OP123" } });
  fireEvent.click(check);
  fireEvent.click(submit);
  expect((await posted("/sales")).payments[0].transfer).toEqual({ verified: true, accountId: "bank", reference: "OP123" });
});

it("requiere identificar al receptor de factura C desde el umbral inclusive", () => {
  render(<QueryClientProvider client={new QueryClient()}>
    <SaleInvoiceForm saleId="sale" type="C" total={10000000} onAuthorized={() => undefined} />
  </QueryClientProvider>);
  expect(screen.queryByText("Consumidor Final sin documento")).toBeNull();
  expect(screen.getByLabelText("Documento del receptor")).toHaveValue("96");
  expect(screen.getByLabelText("Número de documento")).toBeRequired();
});

it.each([true, false])("cierra QR verificado y habilita Factura C con Point vinculado = %s", async linked => {
  const posted = await checkout("qr", linked);
  if (linked) fireEvent.click(screen.getByLabelText("Confirmar acreditación QR en mostrador"));
  expect(screen.getByText(/MP Caseros/)).toBeInTheDocument();
  const submit = screen.getByText("Confirmar venta y cobro");
  expect(submit).toBeDisabled();
  const check = screen.getByLabelText("Verifiqué el ingreso del pago QR en Mercado Pago");
  fireEvent.click(check);
  expect(submit).toBeEnabled();
  fireEvent.change(screen.getByLabelText(/N.º de operación .*Mercado Pago/), { target: { value: " 9876 " } });
  expect(check).not.toBeChecked();
  fireEvent.click(check);
  fireEvent.change(screen.getByLabelText("Tipo de comprobante a emitir"), { target: { value: "C" } });
  await waitFor(() => expect(submit).toBeEnabled());
  fireEvent.click(submit);
  expect((await posted("/sales")).payments).toEqual([{ paymentMethodId: "qr", amount: 90000,
    qr: { accountId: "wallet", verified: true, reference: "9876" } }]);
  expect(await screen.findByText("Emitir factura electrónica")).toBeEnabled();
  expect(vi.mocked(fetch).mock.calls.some(([url]) => String(url).endsWith("/point-payments"))).toBe(false);
});

it("envía QR al Point de la caja y abre el ticket tras la confirmación", async () => {
  const posted = await checkout("qr");
  fireEvent.click(screen.getByText("Cobrar QR con Point (NCD300235653)"));
  expect(await posted("/point-payments")).toMatchObject({
    expectedTerminalId: "NCD300235653", cashSessionId: "session", paymentMethodId: "mp", expectedAmount: 90000
  });
  expect(await screen.findByRole("dialog", { name: "Ticket de venta" })).toBeInTheDocument();
  expect(vi.mocked(fetch).mock.calls.some(([url]) => String(url).endsWith("/sales"))).toBe(false);
});

it("bloquea QR manual sin cuenta configurada", async () => {
  await checkout("qr", false, false);
  expect(screen.getByText("Confirmar venta y cobro")).toBeDisabled();
  expect(screen.getByRole("alert")).toHaveTextContent("Configurá una cuenta de destino");
});

it.each(["credit", "debit"])("registra %s con posnet externo aunque haya Point", async method => {
  const posted = await checkout(method);
  fireEvent.click(screen.getByLabelText("Registrar cobro con posnet externo"));
  fireEvent.click(screen.getByText("Confirmar venta y cobro"));
  expect((await posted("/sales")).payments).toEqual([{ paymentMethodId: method, amount: 90000 }]);
});

it("permite QR sin comprobante y exige volver a verificar al cambiar el importe", async () => {
  const posted = await checkout("qr", false);
  const check = screen.getByLabelText("Verifiqué el ingreso del pago QR en Mercado Pago");
  fireEvent.click(check);
  fireEvent.click(screen.getByText("Agregar artículo al carrito"));
  expect(check).not.toBeChecked();
  fireEvent.click(check);
  fireEvent.click(screen.getByText("Confirmar venta y cobro"));
  expect((await posted("/sales")).payments[0]).toMatchObject({
    amount: 180000, qr: { accountId: "wallet", verified: true, reference: null }
  });
});

it.each(["qr", "debit", "credit"])("muestra el rechazo de Point sobre el botón de %s", async method => {
  const reason = "Mercado Pago · HTTP 400 · invalid_device_id · Terminal desconectada";
  await checkout(method, true, true, reason);
  const submit = screen.getByRole("button", { name: /Cobrar .*con Point/ });
  fireEvent.click(submit);
  const error = await screen.findByRole("alert");
  expect(error).toHaveTextContent(reason);
  expect(error.nextElementSibling).toBe(submit);
  expect(screen.queryByText(/Solicitud enviada a Mercado Pago Point/)).toBeNull();
});
