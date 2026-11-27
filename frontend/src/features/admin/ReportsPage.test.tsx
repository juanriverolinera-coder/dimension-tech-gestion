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
      ordersOpen: 12, ordersOverdue: 3, salesCount: 41, salesRevenue: 2845000,
      averageTicket: 69390.24, lowStockProducts: 14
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
    await waitFor(() => expect(screen.getByText("Todas las sucursales")).toBeInTheDocument());
    expect(screen.getByText("48")).toBeInTheDocument();
    expect(screen.getByText(/2\\.845\\.000/)).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText("Sucursal"), { target: { value: "branch-1" } });
    fireEvent.click(screen.getByRole("button", { name: "Generar informe" }));
    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2));
    expect(requestedUrls[1]).toContain("branchId=branch-1");
  });
});
