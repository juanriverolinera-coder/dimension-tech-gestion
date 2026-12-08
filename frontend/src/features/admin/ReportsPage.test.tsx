import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { ReportsPage } from "./ReportsPage";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  vi.useRealTimers();
});

describe("informes de administración", () => {
  it("selecciona períodos inclusivos y conserva la edición personalizada", async () => {
    vi.useFakeTimers({ toFake: ["Date"] });
    vi.setSystemTime(new Date(2026, 11, 7, 12));
    const fetchMock = vi.fn(async (_input: RequestInfo | URL) => new Response("{}", { status: 500 }));
    vi.stubGlobal("fetch", fetchMock);
    render(<ReportsPage branches={[]} />);
    await waitFor(() => expect(screen.getByRole("button", { name: "Hoy" })).toBeEnabled());
    const from = screen.getByLabelText("Desde");
    const to = screen.getByLabelText("Hasta");
    fireEvent.click(screen.getByRole("button", { name: "Hoy" }));
    expect(from).toHaveValue("2026-12-07");
    expect(to).toHaveValue("2026-12-07");
    fireEvent.click(screen.getByRole("button", { name: "Últimos 7 días" }));
    expect(from).toHaveValue("2026-12-01");
    fireEvent.click(screen.getByRole("button", { name: "Mes actual" }));
    expect(from).toHaveValue("2026-12-01");
    fireEvent.change(from, { target: { value: "2026-11-25" } });
    expect(from).toHaveValue("2026-11-25");
    fireEvent.click(screen.getByRole("button", { name: "Generar informe" }));
    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2));
    expect(String(fetchMock.mock.calls[1]?.[0])).toContain("from=2026-11-25");
  });
  it("consulta el período seleccionado y presenta indicadores del servidor", async () => {
    const report = {
      from: "2026-11-01", to: "2026-11-27", branchId: null,
      branchName: "Todas las sucursales", ordersReceived: 48, ordersClosed: 36,
      ordersOpen: 12, ordersOverdue: 3, salesCount: 41,
      lowStockProducts: 14,
      salesByCurrency: [{ currency: "ARS", operations: 41, revenue: 2845000, averageTicket: 69390.24 }],
      purchasesByCurrency: [{ currency: "ARS", orders: 5, issuedTotal: 430000 }],
      treasuryByCurrency: [{ currency: "ARS", inflows: 2500000, outflows: 780000, net: 1720000, movements: 28 }]
    };
    const requestedUrls: string[] = [];
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      requestedUrls.push(String(input));
      return new Response(JSON.stringify(report), {
        status: 200, headers: { "Content-Type": "application/json" }
      });
    });
    vi.stubGlobal("fetch", fetchMock);

    render(<ReportsPage branches={[{ id: "branch-1", name: "Caseros" }]} />);
    await screen.findByRole("heading", { name: "Todas las sucursales" });
    const receivedOrdersMetric = screen.getByText("Órdenes ingresadas").closest("article");
    expect(receivedOrdersMetric?.textContent).toContain("48");
    expect(screen.getByText("Compras emitidas")).toBeInTheDocument();
    expect(screen.getByText("Movimientos de tesorería")).toBeInTheDocument();
    expect(screen.getByText("Total emitido")).toBeInTheDocument();
    expect(screen.getByText("Neto")).toBeInTheDocument();
    expect(screen.getByText(/2\.845\.000/)).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText("Tipo de informe"), { target: { value: "sales" } });
    expect(screen.getByText("Ventas confirmadas")).toBeInTheDocument();
    expect(screen.queryByText("Compras emitidas")).not.toBeInTheDocument();
    expect(screen.queryByText("Movimientos de tesorería")).not.toBeInTheDocument();
    expect(screen.queryByText("Resumen operativo")).not.toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Tipo de informe"), { target: { value: "treasury" } });
    expect(screen.getByText("Movimientos de tesorería")).toBeInTheDocument();
    expect(screen.queryByText("Ventas confirmadas")).not.toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Tipo de informe"), { target: { value: "general" } });

    fireEvent.change(screen.getByLabelText("Sucursal"), { target: { value: "branch-1" } });
    expect(screen.queryByRole("button", { name: "Imprimir" })).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Generar informe" }));
    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2));
    expect(requestedUrls[1]).toContain("branchId=branch-1");
  });

  it("consulta rankings separados y permite ordenar incluyendo cero", async () => {
    const row = { sku: "REP-1", name: "Pantalla", units: 3, available: 1, minimum: 2, currency: null, amount: null };
    vi.stubGlobal("fetch", vi.fn(async (input: RequestInfo | URL) => String(input).includes("/rankings?")
      ? new Response(JSON.stringify({ consumption: [row, { ...row, sku: "REP-2", name: "Batería", units: 0 }], sales: [{ ...row, sku: "ACC-1", name: "Funda", units: 2, currency: "ARS", amount: 100 }] }), { status: 200, headers: { "Content-Type": "application/json" } })
      : new Response("{}", { status: 500 })));
    render(<ReportsPage branches={[]} />);
    await waitFor(() => expect(screen.getByRole("button", { name: "Generar informe" })).toBeEnabled());
    fireEvent.change(screen.getByLabelText("Tipo de informe"), { target: { value: "rankings" } });
    fireEvent.click(screen.getByRole("button", { name: "Generar informe" }));
    await screen.findByText("Consumo real de repuestos");
    expect(screen.getByText("Ventas netas")).toBeInTheDocument();
    expect(screen.getByText("Funda")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Orden"), { target: { value: "asc" } });
    expect(screen.getAllByRole("row")[1]).toHaveTextContent("Batería");
  });
});
