import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { ProcurementTreasuryPage } from "./ProcurementTreasuryPage";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

describe("módulo de compras y tesorería", () => {
  it("registra un proveedor por sus datos comerciales con código automático", async () => {
    let saved = false;
    const provider = { id: "prov", code: "PROV-ABC", name: "Distribuidora Sur", state: "ACTIVO" };
    vi.stubGlobal("fetch", vi.fn(async (input: string, init?: RequestInit) => {
      if (!input.endsWith("/suppliers")) return Response.json([]);
      if (init?.method === "POST") {
        expect(JSON.parse(String(init.body))).toMatchObject({
          name: provider.name, cuit: "30123456789", phone: "1143210000",
          email: "ventas@example.invalid", address: "San Martín 42", code: "",
        });
        saved = true;
        return Response.json(provider, { status: 201 });
      }
      return Response.json(saved ? [provider] : []);
    }));
    render(<QueryClientProvider client={new QueryClient()}>
      <ProcurementTreasuryPage permissions={["compras.ver", "compras.crear"]} isAdministrator
        onBack={() => undefined} initialSection="suppliers" />
    </QueryClientProvider>);
    Object.entries({ "Nombre / Razón social": provider.name, CUIT: "30123456789", "Teléfono": "1143210000",
      "Correo electrónico": "ventas@example.invalid", "Dirección": "San Martín 42" }).forEach(([label, value]) =>
      fireEvent.change(screen.getByLabelText(label), { target: { value } }));
    expect(screen.queryByLabelText(/ID de persona|ID de organización/)).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Registrar proveedor" }));
    expect(await screen.findByText("Proveedor registrado.")).toBeInTheDocument();
    expect(await screen.findByText(provider.name)).toBeInTheDocument();
  });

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
