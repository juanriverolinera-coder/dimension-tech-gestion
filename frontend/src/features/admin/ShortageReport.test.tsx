import { afterEach, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { ShortageReport } from "./ShortageReport";

afterEach(() => { cleanup(); vi.unstubAllGlobals(); });

it("cuenta cada OT y producto una vez y evita repetir una compra ya cubierta", async () => {
  const row = { branchId: "caseros", warehouseId: "d", productId: "p", orderId: "ot", orderNumber: "OT-1",
    requestId: "sc", sku: "MOD", productName: "Módulo", required: 1, available: 0, incoming: 1, missing: 0 };
  const fetchMock = vi.fn(async () => Response.json([
    row, { ...row, orderId: "ot2", orderNumber: "OT-2", requestId: "sc2", incoming: 0, missing: 1 },
    { ...row, productId: "other", requestId: "sc3", sku: "BAT", productName: "Batería" },
  ]));
  vi.stubGlobal("fetch", fetchMock);
  const onPurchase = vi.fn();
  render(<QueryClientProvider client={new QueryClient()}>
    <ShortageReport branchId="caseros" onPurchase={onPurchase} />
  </QueryClientProvider>);
  expect(await screen.findByText("2 órdenes afectadas")).toBeVisible();
  expect(screen.getByText("2 repuestos faltantes")).toBeVisible();
  expect(fetchMock).toHaveBeenCalledWith(expect.stringContaining("/admin/reports/shortages?branchId=caseros"), expect.anything());
  fireEvent.click(screen.getByText("Ver faltantes"));
  fireEvent.click(screen.getByRole("button", { name: "Ir a Compras" }));
  expect(onPurchase).toHaveBeenCalledWith(expect.objectContaining({ requestId: "sc2", missing: 1 }));
});

it("oculta el aviso sin faltantes", async () => {
  vi.stubGlobal("fetch", vi.fn(async () => Response.json([])));
  const client = new QueryClient();
  render(<QueryClientProvider client={client}><ShortageReport branchId="" /></QueryClientProvider>);
  await waitFor(() => expect(client.getQueryData(["dashboard-shortages", ""])).toEqual([]));
  expect(screen.queryByRole("alert")).not.toBeInTheDocument();
});
