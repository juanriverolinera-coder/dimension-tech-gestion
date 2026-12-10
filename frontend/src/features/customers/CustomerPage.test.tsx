import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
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

  const customer = {
    id: "customer-3", code: "CLI-33333333", firstName: "María", lastName: "López",
    documentType: "DNI", documentNumber: "33333333", email: null, phone: "1100000000", status: "ACTIVO"
  };
  const equipment = { id: "eq-1", name: "Motorola G" };

  it("abre la ficha con historial y actualiza el perfil después de confirmar", async () => {
    let current = customer;
    const fetchMock = vi.fn(async (input: RequestInfo | URL, request?: RequestInit) => {
      if (request?.method === "PATCH") {
        current = { ...current, ...JSON.parse(String(request.body)) };
        return new Response(null, { status: 204 });
      }
      return String(input).endsWith("/detail")
        ? Response.json({ customer: current, documentCountry: "UY", notes: "Llamar por la tarde",
          equipment: [equipment], orders: [{ id: "ord-1", number: "ORD-123", status: "Recibida",
            receivedAt: "2026-12-09T13:00:00Z", equipment }] })
        : Response.json([current]);
    });
    const confirm = vi.fn().mockReturnValueOnce(false).mockReturnValue(true);
    vi.stubGlobal("fetch", fetchMock);
    vi.stubGlobal("confirm", confirm);

    renderPage(["clientes.ver", "clientes.editar"]);
    fireEvent.click(await screen.findByRole("button", { name: "López, María" }));
    const record = within(await screen.findByRole("region", { name: "Ficha de María López" }));
    expect(record.getByText("DNI 33333333 UY")).toBeInTheDocument();
    expect(record.getByText("ORD-123")).toBeInTheDocument();
    expect(record.getByRole("list")).toHaveTextContent("Motorola G");
    fireEvent.click(record.getByRole("button", { name: "Editar cliente" }));
    fireEvent.change(record.getByLabelText("Teléfono"), { target: { value: "1199999999" } });
    fireEvent.change(record.getByLabelText("Observaciones"), { target: { value: "Prefiere correo" } });
    const save = record.getByRole("button", { name: "Guardar cambios" });
    fireEvent.click(save);
    expect(fetchMock).not.toHaveBeenCalledWith(expect.stringContaining("/profile"), expect.anything());
    fireEvent.click(save);
    expect(await record.findByRole("status")).toHaveTextContent("se actualizaron correctamente");
    expect(fetchMock).toHaveBeenCalledWith("/api/v1/customers/customer-3/profile", expect.objectContaining({
      method: "PATCH",
      body: JSON.stringify({ firstName: "María", lastName: "López", email: null, phone: "1199999999", notes: "Prefiere correo" })
    }));
    fireEvent.click(record.getByRole("button", { name: "Cerrar ficha" }));
    expect(screen.queryByRole("region", { name: "Ficha de María López" })).not.toBeInTheDocument();
  });

  it("permite consultar la ficha sin permiso de edición", async () => {
    vi.stubGlobal("fetch", vi.fn(async (input: RequestInfo | URL) => String(input).endsWith("/detail")
      ? Response.json({ customer, documentCountry: "AR", notes: null, equipment: [], orders: [] })
      : Response.json([customer])));
    renderPage(["clientes.ver"]);
    fireEvent.click(await screen.findByRole("button", { name: "López, María" }));
    const record = within(await screen.findByRole("region", { name: "Ficha de María López" }));
    expect(record.queryByRole("button", { name: "Editar cliente" })).not.toBeInTheDocument();
    expect(record.getByText("No hay órdenes en el historial disponible.")).toBeInTheDocument();
  });

  it("explica un documento duplicado aunque el servidor devuelva un 409 sin detalle", async () => {
    vi.stubGlobal("fetch", vi.fn()
      .mockResolvedValueOnce(Response.json([]))
      .mockResolvedValueOnce(new Response(null, { status: 409 })));
    renderPage(["clientes.ver", "clientes.crear"]);
    await screen.findByText("Clientes registrados");
    fireEvent.change(screen.getByLabelText("Nombre *"), { target: { value: "Ana" } });
    fireEvent.change(screen.getByLabelText("Apellido *"), { target: { value: "Pérez" } });
    fireEvent.change(screen.getByLabelText("Número de documento *"), { target: { value: "33333333" } });
    fireEvent.click(screen.getByRole("button", { name: "Guardar cliente" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Ya existe un cliente registrado con ese número de documento");
    expect(screen.getByLabelText("Número de documento *")).toHaveValue("33333333");
  });

  it("conserva los cambios pendientes si la edición recibe un conflicto", async () => {
    vi.stubGlobal("confirm", vi.fn().mockReturnValue(true));
    vi.stubGlobal("fetch", vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      if (init?.method === "PATCH") return new Response(null, { status: 409 });
      return String(input).endsWith("/detail")
        ? Response.json({ customer, documentCountry: "UY", notes: null, equipment: [], orders: [] })
        : Response.json([customer]);
    }));
    renderPage(["clientes.ver", "clientes.editar"]);
    fireEvent.click(await screen.findByRole("button", { name: "López, María" }));
    const record = within(await screen.findByRole("region", { name: "Ficha de María López" }));
    fireEvent.click(record.getByRole("button", { name: "Editar cliente" }));
    fireEvent.change(record.getByLabelText("Observaciones"), { target: { value: "Pendiente de guardar" } });
    fireEvent.click(record.getByRole("button", { name: "Guardar cambios" }));
    expect(await record.findByRole("alert")).toHaveTextContent("Ya existe un cliente registrado con ese número de documento");
    expect(record.getByLabelText("Observaciones")).toHaveValue("Pendiente de guardar");
  });
});
