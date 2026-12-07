import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { ReportsPage } from "./ReportsPage";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

describe("informes de administración", () => {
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
});
