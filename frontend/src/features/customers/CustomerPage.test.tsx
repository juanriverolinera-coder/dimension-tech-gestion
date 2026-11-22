import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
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

  it("actualiza un cliente mediante el endpoint PUT autorizado y refresca el listado", async () => {
    const customer = {
      id: "customer-3",
      code: "CLI-33333333",
      firstName: "María",
      lastName: "López",
      documentType: "DNI",
      documentNumber: "33333333",
      email: null,
      phone: "1100000000",
      status: "ACTIVO"
    };
    const updated = { ...customer, phone: "1199999999" };
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(new Response(JSON.stringify([customer]), { status: 200, headers: { "Content-Type": "application/json" } }))
      .mockResolvedValueOnce(new Response(JSON.stringify(updated), { status: 200, headers: { "Content-Type": "application/json" } }))
      .mockResolvedValueOnce(new Response(JSON.stringify([updated]), { status: 200, headers: { "Content-Type": "application/json" } }));
    vi.stubGlobal("fetch", fetchMock);

    renderPage(["clientes.ver", "clientes.editar"]);
    await screen.findByText("López, María");
    fireEvent.click(screen.getByRole("button", { name: "Editar" }));
    fireEvent.change(screen.getByLabelText("Teléfono"), { target: { value: "1199999999" } });
    fireEvent.click(screen.getByRole("button", { name: "Guardar cambios" }));

    expect(await screen.findByText("1199999999")).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledTimes(3);
    expect(fetchMock.mock.calls[1][0]).toContain("/api/v1/customers/customer-3");
    expect(fetchMock.mock.calls[1][1].method).toBe("PUT");
    expect(JSON.parse(fetchMock.mock.calls[1][1].body)).toMatchObject({
      firstName: "María",
      lastName: "López",
      documentNumber: "33333333",
      phone: "1199999999"
    });
  });

});
