import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { OrdersPage } from "./OrdersPage";
import { createOrder, uploadReceptionAttachment } from "./orderApi";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

function renderPage(permissions: string[]) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  return render(<QueryClientProvider client={client}>
    <OrdersPage permissions={permissions} onBack={() => undefined} />
  </QueryClientProvider>);
}

const catalog = {
  branches: [{ id: "branch-1", code: "CAS", name: "Caseros", timeZone: "America/Argentina/Buenos_Aires" }],
  statuses: [{ id: "status-1", code: "RECIBIDA", name: "Recibida", finalState: false }]
};
const order = {
  id: "order-1", number: "OT-CAS-2026-000001", year: 2026, sequence: 1,
  branchId: "branch-1", customerId: "customer-1", equipmentId: "equipment-1",
  statusId: "status-1", statusCode: "RECIBIDA", priority: "NORMAL", intakeChannel: "MOSTRADOR",
  receivedAt: "2026-11-19T10:00:00Z", promisedAt: null, notes: null
};
const reception = {
  order: {
    id: "order-1", number: order.number, receivedAt: order.receivedAt, promisedAt: null,
    priority: "NORMAL", channel: "MOSTRADOR", notes: null, statusCode: "RECIBIDA", statusName: "Recibida",
    branchName: "Caseros", receivedByFirstName: "Técnico", receivedByLastName: "Recepción", customerFirstName: "Ana", customerLastName: "Pérez", customerPhone: "1112345678",
    customerEmail: null, brandName: "Samsung", modelName: "A54", color: "Negro", capacity: "128 GB",
    serialNumber: "IMEI-TEST", declaredFault: "No enciende", declaredHistory: null, accessories: "Funda",
    lockPatternDeclared: false, diagnosticConsent: true, dataConsent: true, conditionsVersion: "RECEPCION-1"
  },
  receivedItems: [{ id: "item-1", type: "ACCESORIO", description: "Funda", quantity: 1, condition: "BUENO", notes: null }],
  physicalConditions: [{ id: "condition-1", zone: "PANTALLA", condition: "SIN_DANOS", detail: null, recordedAt: "2026-11-19T10:01:00Z" }],
  attachments: [{ id: "file-1", name: "frente.jpg", mimeType: "image/jpeg", sizeBytes: 1024, checksum: "abc", category: "FOTO", description: null, uploadedAt: "2026-11-19T10:02:00Z" }],
  statusHistory: [{ statusCode: "RECIBIDA", statusName: "Recibida", reason: "ALTA_RECEPCION", occurredAt: "2026-11-19T10:00:00Z" }]
};

describe("recepción de órdenes", () => {
  it("no consulta catálogos ni expone acciones sin permisos de órdenes", () => {
    const fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
    renderPage([]);
    expect(screen.getByRole("heading", { name: "Órdenes de reparación" })).toBeInTheDocument();
    expect(fetchMock).not.toHaveBeenCalled();
    expect(screen.queryByRole("searchbox")).not.toBeInTheDocument();
  });

  it("permite consultar la ficha y comprobante sin mostrar acciones de edición", async () => {
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(new Response(JSON.stringify(catalog), { status: 200, headers: { "Content-Type": "application/json" } }))
      .mockResolvedValueOnce(new Response(JSON.stringify(["ordenes.ver"]), { status: 200, headers: { "Content-Type": "application/json" } }))
      .mockResolvedValueOnce(new Response(JSON.stringify([order]), { status: 200, headers: { "Content-Type": "application/json" } }))
      .mockResolvedValueOnce(new Response(JSON.stringify(reception), { status: 200, headers: { "Content-Type": "application/json" } }))
      .mockResolvedValueOnce(new Response(JSON.stringify({ products: [], warehouses: [] }), { status: 200, headers: { "Content-Type": "application/json" } }))
      .mockResolvedValueOnce(new Response(JSON.stringify([]), { status: 200, headers: { "Content-Type": "application/json" } }));
    vi.stubGlobal("fetch", fetchMock);

    renderPage(["ordenes.ver"]);
    fireEvent.click(await screen.findByRole("button", { name: "Abrir ficha" }));

    expect(await screen.findByRole("heading", { name: /Comprobante de recepción/ })).toBeInTheDocument();
    expect(screen.getByText("No enciende")).toBeInTheDocument();
    expect(screen.getByText("Recepción, Técnico")).toBeInTheDocument();
    expect(screen.getByText(/frente\.jpg.*image\/jpeg/)).toBeInTheDocument();
    expect(screen.getByText("frente.jpg · FOTO · 1.0 KB")).toBeInTheDocument();
    expect(screen.queryByText("Elementos y accesorios recibidos")).not.toBeInTheDocument();
    const permissionRequest = fetchMock.mock.calls.find(([url]) => String(url).includes("/auth/me/permissions?branchId=branch-1"));
    const receptionRequest = fetchMock.mock.calls.find(([url]) => String(url).includes("/orders/order-1/reception"));
    expect(permissionRequest).toBeDefined();
    expect(receptionRequest).toBeDefined();
  });

  it("abre la orden con cliente, equipo y sucursal después de elegir un equipo", async () => {
    const permissions = ["ordenes.crear", "ordenes.ver", "clientes.ver", "equipos.ver"];
    const customer = { id: order.customerId, firstName: "Ana", lastName: "Pérez", documentNumber: "32123456", phone: null, email: null };
    const device = { id: order.equipmentId, name: "Samsung A54", serialNumber: "ABC-123" };
    const fetchMock = vi.fn(async (url: string) => {
      const value = url.includes("/orders/catalog") ? catalog
        : url.includes("/auth/me/permissions") ? permissions
        : url.includes("/reception/search") ? [{ customer, equipment: [device], orders: [{ ...order, status: "Recibida" }] }]
        : url.endsWith("/orders") ? order : [];
      return new Response(JSON.stringify(value), { headers: { "Content-Type": "application/json" } });
    });
    vi.stubGlobal("fetch", fetchMock);
    renderPage(permissions);
    fireEvent.change(await screen.findByRole("searchbox"), { target: { value: "ABC 123" } });
    expect(await screen.findByText(/OT-CAS-2026-000001/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Samsung A54 · ABC-123" }));
    expect(screen.getByRole("heading", { name: "Nueva orden de reparación" })).toBeInTheDocument();
    expect(screen.getByText("Ana Pérez · Samsung A54 · ABC-123")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Falla declarada por el cliente *"), { target: { value: "No enciende" } });
    fireEvent.click(screen.getByLabelText("Autoriza diagnóstico *"));
    fireEvent.click(screen.getByLabelText("Acepta condiciones de tratamiento de datos *"));
    fireEvent.click(screen.getByRole("button", { name: "Confirmar recepción" }));
    await waitFor(() => expect(fetchMock).toHaveBeenCalledWith("/api/v1/orders",
      expect.objectContaining({ method: "POST", body: expect.any(String) })));
    const request = (fetchMock.mock.calls as unknown as [string, RequestInit][]).find(([url, init]) =>
      url.endsWith("/orders") && init.method === "POST");
    expect(JSON.parse(String(request?.[1].body))).toMatchObject({
      branchId: order.branchId, customerId: customer.id, equipmentId: device.id
    });
  });

  it("conserva el alta rápida ante un conflicto y abre la orden al corregirlo", async () => {
    const permissions = ["ordenes.crear", "ordenes.ver", "clientes.ver", "equipos.ver", "clientes.crear", "equipos.crear"];
    const equipmentCatalog = { types: [{ id: "type-1", name: "Celular" }], brands: [{ id: "brand-1", name: "Samsung" }] };
    let attempts = 0;
    const fetchMock = vi.fn(async (url: string) => {
      let status = 200;
      let value: unknown = [];
      if (url.includes("/orders/catalog")) value = catalog;
      if (url.includes("/auth/me/permissions")) value = permissions;
      if (url.includes("/equipment/catalog")) value = equipmentCatalog;
      if (url.endsWith("/reception/registrations")) {
        attempts += 1;
        status = attempts === 1 ? 409 : 201;
        value = attempts === 1 ? { message: "Ya existe un equipo registrado con ese IMEI o número de serie." } : {
          branchId: order.branchId, customer: { id: order.customerId, firstName: "Ana", lastName: "Pérez" },
          equipment: { id: order.equipmentId, name: "Samsung A54", serialNumber: "ABC-456" }
        };
      }
      return new Response(JSON.stringify(value), { status, headers: { "Content-Type": "application/json" } });
    });
    vi.stubGlobal("fetch", fetchMock);
    renderPage(permissions);
    fireEvent.change(await screen.findByRole("searchbox"), { target: { value: "32123456" } });
    fireEvent.click(await screen.findByRole("button", { name: "Dar de alta cliente y equipo" }));
    await screen.findByRole("option", { name: "Samsung" });
    for (const [label, value] of Object.entries({
      Nombre: "Ana", Apellido: "Pérez", DNI: "32123456", "Tipo de equipo": "type-1",
      Marca: "brand-1", Modelo: "A54", "IMEI o serie": "ABC-123"
    })) fireEvent.change(screen.getByLabelText(label), { target: { value } });
    const save = screen.getByRole("button", { name: "Guardar y continuar a la orden" });
    fireEvent.click(save);
    expect(await screen.findByRole("alert")).toHaveTextContent(/Ya existe un equipo/);
    expect(screen.getByLabelText("Nombre")).toHaveValue("Ana");
    fireEvent.change(screen.getByLabelText("IMEI o serie"), { target: { value: "ABC-456" } });
    fireEvent.click(save);
    expect(await screen.findByRole("heading", { name: "Nueva orden de reparación" })).toBeInTheDocument();
    expect(screen.getByText("Ana Pérez · Samsung A54 · ABC-456")).toBeInTheDocument();
    expect(attempts).toBe(2);
  });

  it("reutiliza la clave idempotente al reintentar una recepción fallida", async () => {
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(new Response(JSON.stringify({ message: "Reintento" }), {
        status: 503, headers: { "Content-Type": "application/json" }
      }))
      .mockResolvedValueOnce(new Response(JSON.stringify(order), {
        status: 201, headers: { "Content-Type": "application/json" }
      }));
    vi.stubGlobal("fetch", fetchMock);
    const input = {
      branchId: "branch-1", customerId: "customer-1", equipmentId: "equipment-1",
      initialStatusId: "status-1", priority: "NORMAL", intakeChannel: "MOSTRADOR",
      promisedAt: null, declaredFault: "No enciende", declaredHistory: "", accessories: "",
      lockPatternDeclared: false, diagnosticConsent: true, dataConsent: true,
      conditionsVersion: "RECEPCION-1", generalNotes: ""
    };
    await expect(createOrder(input, "stable-intake-key-001")).rejects.toThrow();
    await createOrder(input, "stable-intake-key-001");
    const firstKey = new Headers(fetchMock.mock.calls[0][1].headers).get("Idempotency-Key");
    const retryKey = new Headers(fetchMock.mock.calls[1][1].headers).get("Idempotency-Key");
    expect(firstKey).toMatch(/^[0-9a-f-]{36}$/i);
    expect(retryKey).toBe(firstKey);
  });

  it("envía archivos como multipart sin forzar Content-Type JSON", async () => {
    const fetchMock = vi.fn().mockResolvedValueOnce(new Response(JSON.stringify({
      id: "file-2", name: "foto.png", mimeType: "image/png", sizeBytes: 512,
      checksum: "def", category: "FOTO", description: null, uploadedAt: "2026-11-19T10:03:00Z"
    }), { status: 201, headers: { "Content-Type": "application/json" } }));
    vi.stubGlobal("fetch", fetchMock);
    const file = new File(["image"], "foto.png", { type: "image/png" });

    await uploadReceptionAttachment("order-1", file);

    const request = fetchMock.mock.calls[0][1] as RequestInit;
    expect(request.body).toBeInstanceOf(FormData);
    expect(new Headers(request.headers).has("Content-Type")).toBe(false);
  });
});
