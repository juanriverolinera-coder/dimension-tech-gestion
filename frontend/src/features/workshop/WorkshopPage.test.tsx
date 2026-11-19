import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { WorkshopPage } from "./WorkshopPage";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

function renderPage(permissions: string[]) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  return render(<QueryClientProvider client={client}>
    <WorkshopPage permissions={permissions} onBack={() => undefined} />
  </QueryClientProvider>);
}

const catalog = {
  branches: [{ id: "branch-1", code: "CAS", name: "Caseros", timeZone: "America/Argentina/Buenos_Aires" }],
  statuses: []
};
const workshopOrders = [{
  id: "order-1", number: "OT-CAS-2026-000011", statusCode: "RECIBIDA", priority: "NORMAL",
  receivedAt: "2026-11-19T10:00:00Z", promisedAt: null
}];

describe("puesto de taller técnico", () => {
  it("no consulta el backend ni muestra funciones sin permiso de taller", () => {
    const fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
    renderPage([]);
    expect(screen.getByRole("heading", { name: "Seguimiento técnico" })).toBeInTheDocument();
    expect(fetchMock).not.toHaveBeenCalled();
    expect(screen.queryByText("Crear intervención")).not.toBeInTheDocument();
  });

  it("carga la cola de órdenes usando permisos efectivos de la sucursal", async () => {
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(new Response(JSON.stringify(catalog), { status: 200, headers: { "Content-Type": "application/json" } }))
      .mockResolvedValueOnce(new Response(JSON.stringify(["intervenciones.ver"]), { status: 200, headers: { "Content-Type": "application/json" } }))
      .mockResolvedValueOnce(new Response(JSON.stringify(workshopOrders), { status: 200, headers: { "Content-Type": "application/json" } }))
      .mockResolvedValueOnce(new Response("[]", { status: 200, headers: { "Content-Type": "application/json" } }));
    vi.stubGlobal("fetch", fetchMock);

    renderPage(["intervenciones.ver"]);

    expect(await screen.findByText("OT-CAS-2026-000011 · RECIBIDA")).toBeInTheDocument();
    expect(screen.queryByText("Crear intervención")).not.toBeInTheDocument();
    expect(fetchMock.mock.calls[1][0]).toContain("/auth/me/permissions?branchId=branch-1");
    expect(fetchMock.mock.calls[2][0]).toContain("/branches/branch-1/workshop/orders");
    expect(fetchMock.mock.calls[3][0]).toContain("/orders/order-1/interventions");
  });

  it("muestra acciones de creación habilitadas por permiso de sucursal", async () => {
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(new Response(JSON.stringify(catalog), { status: 200, headers: { "Content-Type": "application/json" } }))
      .mockResolvedValueOnce(new Response(JSON.stringify(["intervenciones.ver", "intervenciones.crear"]), { status: 200, headers: { "Content-Type": "application/json" } }))
      .mockResolvedValueOnce(new Response(JSON.stringify(workshopOrders), { status: 200, headers: { "Content-Type": "application/json" } }))
      .mockResolvedValueOnce(new Response("[]", { status: 200, headers: { "Content-Type": "application/json" } }));
    vi.stubGlobal("fetch", fetchMock);

    renderPage(["intervenciones.ver"]);

    expect(await screen.findByText("Crear intervención", { selector: "strong" })).toBeInTheDocument();
    expect(screen.getByLabelText("Descripción del trabajo *")).toBeInTheDocument();
  });
});
