import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { ProcurementTreasuryPage } from "./ProcurementTreasuryPage";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

describe("módulo de compras y tesorería", () => {
  it("presenta el error de sucursales al fallar la consulta inicial", async () => {
    const fetchMock = vi.fn().mockRejectedValue(new Error("network unavailable"));
    vi.stubGlobal("fetch", fetchMock);
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });

    render(<QueryClientProvider client={client}>
      <ProcurementTreasuryPage permissions={["compras.ver"]} isAdministrator={true} onBack={() => undefined} initialSection="treasury" />
    </QueryClientProvider>);

    expect(await screen.findByText("No se pudieron consultar las sucursales para compras y tesorería.")).toHaveAttribute("role", "alert");
    expect(screen.getByRole("heading", { name: "Compras y tesorería" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Tesorería y conciliación" })).toHaveClass("active");
  });
});
