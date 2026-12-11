import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { InventoryPage } from "./InventoryPage";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

describe("módulo de inventario", () => {
  it("presenta el error cuando no puede consultar sucursales", async () => {
    const fetchMock = vi.fn().mockRejectedValue(new Error("network unavailable"));
    vi.stubGlobal("fetch", fetchMock);
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });

    render(<QueryClientProvider client={client}>
      <InventoryPage permissions={["inventario.ver"]} onBack={() => undefined} />
    </QueryClientProvider>);

    expect(await screen.findByText("No se pudieron consultar las sucursales de inventario.")).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Inventario" })).toBeInTheDocument();
  });
});

it("usa el depósito de la sucursal de sesión con el selector global en Todas, aunque falle el catálogo auxiliar", async () => {
  const request = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = new URL(String(input), "http://localhost");
    if (url.pathname.endsWith("/inventory/branches")) return Response.json([
      { id: "otra", name: "Otra sucursal", code: "OTRA" },
      { id: "caseros", name: "Caseros", code: "CASEROS" },
    ]);
    if (url.pathname.endsWith("/inventory/warehouses")) {
      expect(url.searchParams.get("branchId")).toBe("caseros");
      return Response.json([{ id: "principal", name: "Depósito principal", code: "PRINCIPAL", type: "PRINCIPAL" }]);
    }
    if (url.pathname.endsWith("/inventory/catalog")) return Response.json({ message: "Catálogo auxiliar no disponible" }, { status: 500 });
    if (url.pathname.endsWith("/inventory/locations") || url.pathname.endsWith("/inventory/quarantine")) return Response.json([]);
    if (url.pathname.endsWith("/inventario/categorias")) return Response.json([{ id: "audio", nombre: "Audio" }]);
    if (url.pathname.endsWith("/inventario/productos")) {
      return Response.json({ itemId: "item", sku: "PROD-TEST", depositoId: "principal" }, { status: 201 });
    }
    return Response.json(init?.method === "POST" ? {} : { items: [], total: 0 });
  });
  vi.stubGlobal("fetch", request);
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    <InventoryPage initialBranchId="" sessionBranchId="caseros" permissions={["inventario.ver"]} isAdministrator onBack={() => {}} />
  </QueryClientProvider>);
  expect(await screen.findByLabelText("Sucursal")).toHaveValue("caseros");
  fireEvent.click(await screen.findByRole("button", { name: "Ingreso a Inventario" }));
  fireEvent.click(screen.getByRole("button", { name: "Ingresar producto / accesorio (Mostrador)" }));
  await screen.findByRole("option", { name: "Audio" });
  fireEvent.change(screen.getByLabelText("Rubro / Categoría comercial"), { target: { value: "audio" } });
  fireEvent.change(screen.getByLabelText("Nombre del producto"), { target: { value: "Auriculares" } });
  fireEvent.click(screen.getByRole("button", { name: "Guardar producto" }));
  expect(await screen.findByText("PROD-TEST")).toBeInTheDocument();
  const alta = request.mock.calls.find(([url]) => String(url).endsWith("/inventario/productos"));
  expect(JSON.parse(String(alta?.[1]?.body))).toMatchObject({ sucursalId: "caseros", depositoId: "principal" });
});
