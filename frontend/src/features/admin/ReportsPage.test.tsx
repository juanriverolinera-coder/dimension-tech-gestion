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
    fireEvent.click(screen.getByRole("button", { name: "Mes anterior" }));
    expect(from).toHaveValue("2026-11-01");
    expect(to).toHaveValue("2026-11-30");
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

  it("presenta variaciones por moneda y filtra alertas por depósito y criticidad", async () => {
    const alert = { sku: "R-1", name: "Pantalla", itemType: "REPUESTO", branchId: "caseros",
      branchName: "Caseros", depotId: "central", depotName: "Central", available: 0, minimum: 5,
      movement: 2, reserved: 1, suggestedQuantity: 5 };
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(Response.json({
      branchName: "Caseros", comparison: { from: "2026-02-01", to: "2026-02-28", metrics: [
        { metric: "Facturación", currency: "ARS", current: 150, previous: 100, delta: 50, percent: 50 },
        { metric: "Facturación", currency: "USD", current: 20, previous: 0, delta: 20, percent: null },
      ] },
      salesByCurrency: [], purchasesByCurrency: [], treasuryByCurrency: [],
      stockAlerts: [alert, { ...alert, sku: "P-1", name: "Cable", itemType: "PRODUCTO", depotId: "ventas",
        depotName: "Ventas", available: 5, suggestedQuantity: 0 }],
    })));
    render(<ReportsPage branches={[{ id: "caseros", name: "Caseros" }]} fixedBranchId="caseros" />);
    expect(await screen.findByText("Sin base anterior")).toBeInTheDocument();
    expect(screen.getByText("+50 %")).toBeInTheDocument();
    expect(screen.getByText("ARS")).toBeInTheDocument();
    expect(screen.getByText("USD")).toBeInTheDocument();
    expect(screen.getByLabelText("Sucursal")).toBeDisabled();
    expect(screen.getByText("Pantalla")).toBeInTheDocument();
    expect(screen.getByText("En el mínimo")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Depósito"), { target: { value: "ventas" } });
    expect(screen.queryByText("Pantalla")).not.toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Criticidad"), { target: { value: "out" } });
    expect(screen.getByText("No hay alertas de reposición para los filtros seleccionados.")).toBeInTheDocument();
  });

  it("explica la ausencia de movimientos y de alertas", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(Response.json({
      branchName: "Caseros", salesByCurrency: [], purchasesByCurrency: [], treasuryByCurrency: [], stockAlerts: [],
      comparison: { from: "2026-02-01", to: "2026-02-28", metrics: [
        { metric: "Órdenes ingresadas", currency: null, current: 0, previous: 0, delta: 0, percent: 0 },
      ] },
    })));
    render(<ReportsPage branches={[]} />);
    expect(await screen.findByText("No hay movimientos en los períodos comparados.")).toBeInTheDocument();
    expect(screen.getByText("No hay ventas confirmadas en el período.")).toBeInTheDocument();
    expect(screen.getByText("No hay alertas de reposición para los filtros seleccionados.")).toBeInTheDocument();
  });

  it("consulta rankings separados y permite ordenar incluyendo cero", async () => {
    const row = { sku: "REP-1", name: "Pantalla", units: 3, available: 1, minimum: 2, currency: null, amount: null };
    vi.stubGlobal("fetch", vi.fn(async (input: RequestInfo | URL) => String(input).includes("/rankings?")
      ? new Response(JSON.stringify({ consumption: [row, { ...row, sku: "REP-2", name: "Batería", units: 0 }], sales: [{ ...row, sku: "ACC-1", name: "Funda", units: 2, currency: "ARS", amount: 100 },
        { ...row, sku: "ACC-2", name: "Vidrio", units: 1, currency: "USD", amount: 5 }],
        salesTotalsByCurrency: [{ currency: "ARS", amount: 100 }, { currency: "USD", amount: 5 }] }), { status: 200, headers: { "Content-Type": "application/json" } })
      : new Response("{}", { status: 500 })));
    render(<ReportsPage branches={[]} />);
    await waitFor(() => expect(screen.getByRole("button", { name: "Generar informe" })).toBeEnabled());
    fireEvent.change(screen.getByLabelText("Tipo de informe"), { target: { value: "rankings" } });
    fireEvent.click(screen.getByRole("button", { name: "Generar informe" }));
    await screen.findByText("Consumo real de repuestos");
    expect(screen.getByText("Ventas netas")).toBeInTheDocument();
    expect(screen.getByText("Funda")).toBeInTheDocument();
    expect(screen.getByText("Ventas netas · ARS")).toBeInTheDocument();
    expect(screen.getByText("Ventas netas · USD")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Venta por moneda"), { target: { value: "USD" } });
    expect(screen.queryByText("Funda")).not.toBeInTheDocument();
    expect(screen.getByText("Vidrio")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Orden"), { target: { value: "asc" } });
    expect(screen.getAllByRole("row")[1]).toHaveTextContent("Batería");
  });
});
