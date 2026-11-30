import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { ProcurementTreasuryPage } from "./ProcurementTreasuryPage";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

describe("módulo de compras y tesorería", () => {
  it("oculta tesorería y cuentas bancarias a usuarios sin privilegios administrativos", async () => {
    const fetchMock = vi.fn().mockRejectedValue(new Error("network unavailable"));
    vi.stubGlobal("fetch", fetchMock);
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });

    render(<QueryClientProvider client={client}>
      <ProcurementTreasuryPage permissions={["compras.ver"]} isAdministrator={false} onBack={() => undefined} initialSection="treasury" />
    </QueryClientProvider>);

    expect(await screen.findByText("No se pudieron consultar las sucursales para compras y proveedores.")).toHaveAttribute("role", "alert");
    expect(screen.getByRole("heading", { name: "Compras y proveedores" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Tesorería y conciliación" })).not.toBeInTheDocument();
    expect(screen.queryByText("Registrar cuenta bancaria")).not.toBeInTheDocument();
    expect(fetchMock.mock.calls.some(([url]) => String(url).includes("/treasury/accounts"))).toBe(false);
  });
});
