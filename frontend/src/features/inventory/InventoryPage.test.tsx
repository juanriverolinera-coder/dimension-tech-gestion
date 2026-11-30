import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, render, screen } from "@testing-library/react";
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
      <InventoryPage permissions={["inventario.ver"]} isAdministrator={false} onBack={() => undefined} />
    </QueryClientProvider>);

    expect(await screen.findByText("No se pudieron consultar las sucursales de inventario.")).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Inventario" })).toBeInTheDocument();
  });
});
