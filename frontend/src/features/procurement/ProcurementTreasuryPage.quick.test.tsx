import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { ProcurementTreasuryPage } from "./ProcurementTreasuryPage";

afterEach(() => { cleanup(); vi.unstubAllGlobals(); });

it("mantiene el borrador, selecciona el alta y busca órdenes sin exponer identificadores", async () => {
  const id = "72cc4881-1234-4321-bbbb-123456789abc";
  const supplier = { id, name: "Caseros", code: id, state: "ACTIVO" };
  const suppliers = [{ ...supplier, id: "old", name: "Anterior" }];
  const fetch = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = new URL(String(input), "http://localhost");
    if (url.pathname.endsWith("/branches")) return Response.json([{ id: "branch", name: "Principal" }]);
    if (url.pathname.endsWith("/catalog")) return Response.json({ products: [], warehouses: [] });
    if (url.pathname.endsWith("/suppliers")) {
      if (init?.method === "POST") { suppliers.push(supplier); return Response.json(supplier); }
      return Response.json(suppliers);
    }
    if (url.pathname.endsWith("/purchases") && url.searchParams.get("q") === "Caseros"
      && url.searchParams.get("branchId") === "branch") return Response.json([{ id, number: "OC-124" }]);
    if (url.pathname.endsWith("/purchases/" + id)) return Response.json({
      id, number: "OC-124", total: 120, currency: "ARS", lines: [{ id, description: "Pantalla", ordered: 3, received: 0 }]
    });
    return Response.json([]);
  });
  vi.stubGlobal("fetch", fetch);
  render(<QueryClientProvider client={new QueryClient()}><ProcurementTreasuryPage isAdministrator
    permissions={["compras.crear", "compras.ver", "compras.recibir"]} onBack={() => {}} /></QueryClientProvider>);
  await screen.findByText("Anterior");
  const quantity = screen.getByLabelText("Cantidad a comprar");
  fireEvent.change(quantity, { target: { value: "3" } });
  fireEvent.click(screen.getByRole("button", { name: /Agregar nuevo · Nuevo proveedor/ }));
  const modal = within(screen.getByRole("dialog"));
  fireEvent.change(modal.getByLabelText("Nombre / Razón social"), { target: { value: "Caseros" } });
  fireEvent.click(modal.getByText("Registrar proveedor"));
  await screen.findByText("Caseros");
  expect(screen.getByLabelText("Proveedor")).toHaveValue(id);
  expect(quantity).toHaveValue(3);
  expect(fetch.mock.calls.filter(([, init]) => init?.method === "POST")).toHaveLength(1);
  const search = screen.getByLabelText("Número de orden o proveedor");
  fireEvent.change(search, { target: { value: "Caseros" } });
  fireEvent.click(screen.getByText("Consultar"));
  await screen.findByText("OC-124");
  expect(search).toHaveValue("Caseros");
  expect(screen.queryByText(/id de línea/i)).toBeNull();
  expect(document.body.textContent).not.toContain(id);
  fireEvent.click(screen.getByText("Proveedores y pagos"));
  expect(screen.getAllByText("ACTIVO")).toHaveLength(2);
  expect(document.body.textContent).not.toContain(id);
});
