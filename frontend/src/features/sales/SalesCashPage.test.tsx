import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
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
        return Response.json({ id: "session", boxId: "main", posId: "main-pos", state: "ABIERTA",
          initialFund: 0, currency: "ARS", theoreticalCash: 0 });
      }
      if (url.includes("/inventory/catalog")) return Response.json({ warehouses: [], products: [] });
      return Response.json([]);
    });
    vi.stubGlobal("fetch", request);
    render(<QueryClientProvider client={new QueryClient()}>
      <SalesCashPage permissions={["ventas.crear", "caja.ver", "caja.abrir"]} onBack={() => undefined} initialSection="cash" />
    </QueryClientProvider>);
    await screen.findByRole("option", { name: /Caja principal/ });
    expect(screen.getByLabelText("Caja")).toHaveValue("main");
    expect(screen.getByLabelText("Puesto POS")).toHaveValue("main-pos");
    fireEvent.click(screen.getByRole("button", { name: "Abrir caja" }));
    expect(await screen.findByText("Sesión de caja abierta.")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /Ventas y devoluciones|Ventas de mostrador|Ventas/ }));
    const primary = screen.getByLabelText("Medio de pago principal");
    expect(primary).toHaveValue("cash");
    expect(within(primary).getByRole("option", { name: /Mercado Pago/ })).toBeInTheDocument();
    const additional = screen.getByLabelText("Medio adicional");
    expect(within(additional).getByRole("option", { name: /Tarjeta de débito/ })).toBeInTheDocument();
    expect(within(additional).queryByRole("option", { name: /Mercado Pago/ })).not.toBeInTheDocument();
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
