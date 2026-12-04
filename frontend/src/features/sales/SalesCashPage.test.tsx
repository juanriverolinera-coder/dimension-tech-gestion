import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { SalesCashPage } from "./SalesCashPage";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

describe("módulo de ventas y caja", () => {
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
