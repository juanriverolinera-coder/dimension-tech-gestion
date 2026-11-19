import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { CustomerPage } from "./CustomerPage";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

function renderPage(permissions: string[]) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <CustomerPage permissions={permissions} onBack={() => undefined} />
    </QueryClientProvider>
  );
}

describe("módulo de clientes", () => {
  it("consulta clientes con el endpoint real y oculta el alta sin permiso", async () => {
    const fetchMock = vi.fn().mockResolvedValueOnce(new Response(JSON.stringify([{
      id: "customer-1",
      code: "CLI-12345678",
      firstName: "Ana",
      lastName: "Pérez",
      documentType: "DNI",
      documentNumber: "12345678",
      email: null,
      phone: "1112345678",
      status: "ACTIVO"
    }]), { status: 200, headers: { "Content-Type": "application/json" } }));
    vi.stubGlobal("fetch", fetchMock);

    renderPage(["clientes.ver"]);
    expect(await screen.findByText("Pérez, Ana")).toBeInTheDocument();
    expect(screen.queryByText("Registrar nuevo cliente")).not.toBeInTheDocument();
    expect(fetchMock.mock.calls[0][0]).toContain("/api/v1/customers?limit=50");
  });

  it("registra un cliente y refresca el listado", async () => {
    const customer = {
      id: "customer-2",
      code: "CLI-87654321",
      firstName: "Luis",
      lastName: "Gómez",
      documentType: "DNI",
      documentNumber: "87654321",
      email: null,
      phone: null,
      status: "ACTIVO"
    };
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(new Response("[]", { status: 200, headers: { "Content-Type": "application/json" } }))
      .mockResolvedValueOnce(new Response(JSON.stringify(customer), { status: 201, headers: { "Content-Type": "application/json" } }))
      .mockResolvedValueOnce(new Response(JSON.stringify([customer]), { status: 200, headers: { "Content-Type": "application/json" } }));
    vi.stubGlobal("fetch", fetchMock);

    renderPage(["clientes.ver", "clientes.crear"]);
    await screen.findByText("Clientes registrados");
    fireEvent.change(screen.getByLabelText("Nombre *"), { target: { value: "Luis" } });
    fireEvent.change(screen.getByLabelText("Apellido *"), { target: { value: "Gómez" } });
    fireEvent.change(screen.getByLabelText("Número de documento *"), { target: { value: "87654321" } });
    fireEvent.click(screen.getByRole("button", { name: "Guardar cliente" }));

    expect(await screen.findByText("CLI-87654321")).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledTimes(3);
    const request = fetchMock.mock.calls[1][1];
    expect(JSON.parse(request.body)).toMatchObject({
      firstName: "Luis",
      lastName: "Gómez",
      documentType: "DNI",
      documentNumber: "87654321",
      documentCountry: "AR"
    });
  });
});
