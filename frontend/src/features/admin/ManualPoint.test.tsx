import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { afterEach, expect, it, vi } from "vitest";
import { IntegrationsPage } from "./IntegrationsPage";
import { SalesCashPage } from "../sales/SalesCashPage";

afterEach(() => { cleanup(); vi.unstubAllGlobals(); });

it("registra Point sin descubrimiento, conserva la vinculación y cobra desde Caja 1", async () => {
  const branch = "cas", box = "principal", method = "mp", account = "ars";
  const session = "session", warehouse = "dep", product = "prod";
  const boxes = [{ id: box, code: "PRINCIPAL-01", currency: "ARS" }];
  const paymentMethods = [{ id: method, name: "Mercado Pago Point", code: "MERCADO_PAGO_POINT",
    provider: "MERCADO_PAGO", requiresConfirmation: true }];
  const linked = { branchId: branch, boxId: box, terminalId: "PAX_A910__001", model: "Point Smart" };
  let saved = false;
  const request = vi.fn(async (url: string, init?: RequestInit) => {
    if (url.includes("arca/configuration")) return Response.json({ ambiente: "HOMOLOGACION" });
    if (url.endsWith("/branches")) return Response.json([{ id: branch, code: "CAS", name: "Caseros", status: "ACTIVA" }]);
    if (url.includes("/cash/catalog")) return Response.json({ boxes, positions: [], paymentMethods,
      openSessions: [{ id: session, number: "CAJ-000001", boxId: box, boxCode: boxes[0].code, posCode: "POS", currency: "ARS" }] });
    if (url.includes("/inventory/catalog")) return Response.json({ warehouses: [{ id: warehouse, name: "Principal", code: "DP" }],
      products: [{ id: product, name: "Accesorio Point", sku: "POINT-001", currency: "ARS", salePrice: 40000 }] });
    if (url.includes("point-terminals?")) return Response.json({ terminals: [] });
    if (url.endsWith("/payment-routing")) return Response.json({ methods: [{ id: method, point: true }],
      accounts: [{ id: account, name: "Cuenta Point", code: "ARS" }] });
    if (url.endsWith("/point-terminals/manual") && init?.method === "POST") {
      saved = true;
      return Response.json(linked, { status: 201 });
    }
    if (url.endsWith("/assignments")) return Response.json(saved ? [{ ...linked, id: "assignment", state: "MANUAL" }] : []);
    if (url.endsWith("/manual/assignment") && init?.method === "PUT") {
      return Response.json({ ...linked, id: "assignment", state: "MANUAL", terminalId: JSON.parse(String(init.body)).terminalId });
    }
    if (url.endsWith("/point-payments") && init?.method === "POST") return Response.json({ operationId: "op", saleId: "sale" }, { status: 202 });
    if (url.endsWith("/point-payments/op")) return Response.json({ state: "PENDIENTE_CONFIRMACION", amount: 40000, currency: "ARS" });
    return Response.json([]);
  });
  vi.stubGlobal("fetch", request);
  const client = new QueryClient();
  const page = render(<QueryClientProvider client={client}><IntegrationsPage /></QueryClientProvider>);
  await screen.findByRole("option", { name: "Caja 1 (Principal) · ARS" });
  fireEvent.click(screen.getByText("+ Registrar terminal manualmente"));
  const change = (label: string, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } });
  await screen.findByRole("option", { name: /Cuenta Point/ });
  change("Cuenta de tesorería", account);
  change("Modelo", linked.model);
  change("ID / Número de serie de la terminal", "   ");
  expect(screen.getByText("Registrar y vincular")).toBeDisabled();
  change("ID / Número de serie de la terminal", " " + linked.terminalId + " ");
  fireEvent.click(screen.getByText("Registrar y vincular"));
  await screen.findByText(linked.terminalId);
  const body = (path: string) => JSON.parse(String(request.mock.calls.find(([url]) => url.endsWith(path))?.[1]?.body));
  expect(body("/point-terminals/manual")).toEqual({ ...linked, methodId: method, accountId: account });
  fireEvent.click(screen.getByText("Actualizar terminales"));
  await screen.findByText("Listado de terminales actualizado desde Mercado Pago.");
  expect(screen.getByText("Caseros · Caja 1 (Principal)")).toBeInTheDocument();
  expect(screen.getByText("Desvincular")).toBeInTheDocument();
  fireEvent.click(screen.getByText("Editar ID"));
  change("ID completo de la terminal", "NEWLAND_N950__NCD300235653");
  fireEvent.click(screen.getByText("Guardar ID"));
  expect(await screen.findByText("NEWLAND_N950__NCD300235653")).toBeInTheDocument();
  expect(body("/manual/assignment")).toEqual({ terminalId: "NEWLAND_N950__NCD300235653" });
  page.unmount();
  render(<QueryClientProvider client={client}>
    <SalesCashPage permissions={["ventas.crear"]} onBack={() => undefined} />
  </QueryClientProvider>);
  await screen.findByRole("option", { name: /CAJ-000001.*Caja 1/ });
  change("Producto", "Accesorio Point");
  fireEvent.click(await screen.findByRole("option", { name: /Accesorio Point/ }));
  fireEvent.click(screen.getByText("Agregar artículo al carrito"));
  change("Medio de pago principal", method);
  fireEvent.click(screen.getByText("Confirmar venta y cobro"));
  await waitFor(() => expect(body("/point-payments")).toMatchObject({
    cashSessionId: session, warehouseId: warehouse, paymentMethodId: method, expectedAmount: 40000
  }));
  await screen.findByText(/Solicitud enviada a Mercado Pago Point/);
});
