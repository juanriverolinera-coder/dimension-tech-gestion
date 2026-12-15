import { EquipmentDrawing } from "./EquipmentDrawing";
import { DiagnosticSheet } from "./DiagnosticSheet";
import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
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
  it("crea cliente y equipo asociados y los selecciona sin perder la recepción", async () => {
    const permissions = ["ordenes.ver", "ordenes.crear", "clientes.crear", "equipos.crear"];
    let completeRequest: FormData | undefined;
    let rejected = false;
    const keys: (string | null)[] = [];
    const request = vi.fn(async (url: string, init?: RequestInit) => {
      if (url.endsWith("/orders/catalog")) return Response.json(catalog);
      if (url.includes("/auth/me/permissions")) return Response.json(permissions);
      if (url.endsWith("/equipment/catalog")) return Response.json({
        types: [{ id: "tipo", name: "Tablet" }], brands: [{ id: "marca", name: "Samsung" }], models: [],
      });
      if (url.endsWith("/customers") && init?.method === "POST") return Response.json({
        id: "customer-1", code: "CLI-01", firstName: "Ana", lastName: "Pérez",
      });
      if (url.endsWith("/equipment/customers/customer-1") && init?.method === "POST") return Response.json({
        id: "equipment-1", brandName: "Samsung", manufacturerModel: "Galaxy Tab",
      });
      if (url.endsWith("/orders/reception") && init?.method === "POST") {
        completeRequest = init.body as FormData;
        keys.push(new Headers(init.headers).get("Idempotency-Key"));
        if (!rejected) {
          rejected = true;
          return Response.json({ message: "La foto no tiene un formato válido." }, { status: 415 });
        }
        return Response.json(order);
      }
      if (url.endsWith("/spare-parts/catalog")) return Response.json({ products: [], warehouses: [] });
      if (url.endsWith("/payments")) return Response.json({ state: "SIN_PRESUPUESTO" });
      if (url.endsWith("/order-1/reception/unlock")) return Response.json({ type: "PATRON", pattern: [1, 2, 3, 6] });
      if (url.endsWith("/order-1/reception")) return Response.json({
        inspection: { checks: { CAMARA_FRONTAL: "REGULAR" }, estimate: 9000.50, deposit: 1200.75, unlockType: "PATRON" },
        ...reception, order: { ...reception.order, diagram: "NOTEBOOK" },
        physicalConditions: [{ id: "marca", zone: "FRENTE", condition: "HUMEDAD", detail: "Humedad en la esquina", x: 500, y: 500 }],
      });
      return Response.json([]);
    });
    vi.stubGlobal("fetch", request);
    renderPage(permissions);
    await waitFor(() => expect(screen.getByRole("button", { name: "Generar orden de recepción" })).toBeEnabled());
    fireEvent.change(screen.getByLabelText("Falla declarada por el cliente *"), { target: { value: "No enciende" } });
    expect(screen.getByRole("button", { name: "+ Nuevo equipo" })).toBeDisabled();
    fireEvent.click(screen.getByRole("button", { name: "+ Nuevo cliente" }));
    const customer = within(screen.getByRole("form", { name: "Nuevo cliente" }));
    fireEvent.change(customer.getByLabelText("Nombre"), { target: { value: "Ana" } });
    fireEvent.change(customer.getByLabelText("Apellido"), { target: { value: "Pérez" } });
    fireEvent.change(customer.getByLabelText("Número de documento"), { target: { value: "12345678" } });
    fireEvent.click(customer.getByRole("button", { name: "Registrar cliente" }));
    expect(await screen.findByRole("option", { name: /Pérez, Ana/ })).toBeInTheDocument();
    expect(screen.getByLabelText("Cliente *")).toHaveValue("customer-1");
    fireEvent.click(screen.getByRole("button", { name: "+ Nuevo equipo" }));
    const equipment = within(screen.getByRole("form", { name: "Nuevo equipo del cliente" }));
    await equipment.findByRole("option", { name: "Tablet" });
    fireEvent.change(equipment.getByLabelText("Tipo de equipo"), { target: { value: "tipo" } });
    fireEvent.change(equipment.getByLabelText("Marca"), { target: { value: "marca" } });
    fireEvent.change(equipment.getByLabelText("Modelo / variante libre"), { target: { value: "Galaxy Tab" } });
    fireEvent.click(equipment.getByRole("button", { name: "Registrar equipo" }));
    expect(await screen.findByRole("option", { name: /Galaxy Tab/ })).toBeInTheDocument();
    expect(screen.getByLabelText("Equipo *")).toHaveValue("equipment-1");
    expect(screen.getByLabelText("Falla declarada por el cliente *")).toHaveValue("No enciende");
    fireEvent.click(screen.getByLabelText("Autoriza diagnóstico *"));
    fireEvent.click(screen.getByLabelText("Acepta condiciones de tratamiento de datos *"));
    fireEvent.click(screen.getByRole("button", { name: "+ Agregar elemento recibido" }));
    fireEvent.change(screen.getByLabelText("Descripción del elemento 1"), { target: { value: "Cargador" } });
    fireEvent.change(screen.getByLabelText("Silueta"), { target: { value: "NOTEBOOK" } });
    fireEvent.change(screen.getByLabelText("Tipo de daño"), { target: { value: "HUMEDAD" } });
    const front = screen.getByRole("button", { name: "Marcar daño en Frente" });
    vi.spyOn(front, "getBoundingClientRect").mockReturnValue(new DOMRect(20, 10, 200, 100));
    fireEvent.click(front, { clientX: 70, clientY: 85, detail: 1 });
    for (const name of ["Dorso", "Lateral izquierdo", "Lateral derecho", "Superior", "Inferior"]) {
      fireEvent.click(screen.getByRole("button", { name: `Marcar daño en ${name}` }));
    }
    fireEvent.click(screen.getByRole("button", { name: "Marcar daño en Frente" }));
    fireEvent.click(screen.getByRole("button", { name: "Quitar marca 7" }));
    fireEvent.change(screen.getByLabelText("Nota de marca 1"), { target: { value: "Humedad en la esquina" } });
    fireEvent.change(screen.getByLabelText("Dato de desbloqueo"), { target: { value: "PATRON" } });
    for (const point of [1, 2, 3, 6]) fireEvent.click(screen.getByRole("button", { name: `Punto ${point}` }));
    fireEvent.click(screen.getByLabelText("El cliente autoriza registrar el desbloqueo para el diagnóstico"));
    expect(document.querySelectorAll(".odr-row input[type=radio]")).toHaveLength(90);
    const good = screen.getByLabelText("Cámaras frontales · Bien");
    fireEvent.click(good);
    expect(good).toBeChecked();
    fireEvent.click(good);
    expect(good).not.toBeChecked();
    fireEvent.click(screen.getByLabelText("Cámaras frontales · Regular"));
    fireEvent.change(screen.getByLabelText("Información adicional"), { target: { value: "Lente opaca" } });
    fireEvent.change(screen.getByLabelText("Presupuesto estimado (ARS)"), { target: { value: "9000.50" } });
    fireEvent.change(screen.getByLabelText("Anticipo / seña declarada (ARS)"), { target: { value: "1200.75" } });
    expect(screen.getByLabelText("Tomar foto con la cámara")).toHaveAttribute("capture", "environment");
    fireEvent.change(screen.getByLabelText(/Agregar fotos/), { target: { files: [new File(["foto"], "equipo.png", { type: "image/png" })] } });
    fireEvent.click(screen.getByRole("button", { name: "Generar orden de recepción" }));
    expect(await screen.findByText("La foto no tiene un formato válido.")).toBeInTheDocument();
    expect(screen.getByLabelText("Descripción del elemento 1")).toHaveValue("Cargador");
    expect(screen.getByText("equipo.png")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Generar orden de recepción" }));
    expect(await screen.findByText(/recibida correctamente/)).toBeInTheDocument();
    const payload = JSON.parse(await new Promise<string>((resolve, reject) => {
      const reader = new FileReader();
      reader.onload = () => resolve(String(reader.result));
      reader.onerror = () => reject(reader.error);
      reader.readAsText(completeRequest!.get("data") as Blob);
    }));
    expect(payload.order).toMatchObject({ customerId: "customer-1", equipmentId: "equipment-1",
      declaredFault: "No enciende", diagnosticConsent: true, dataConsent: true });
    expect(payload.diagram).toBe("NOTEBOOK");
    expect(payload.inspection).toEqual({
      checks: { CAMARA_FRONTAL: "REGULAR" }, additionalInfo: "Lente opaca", estimate: "9000.50", deposit: "1200.75",
      unlockConsent: true, unlock: { type: "PATRON", pattern: [1, 2, 3, 6] },
    });
    expect(payload.items).toEqual([expect.objectContaining({ description: "Cargador", quantity: 1 })]);
    expect(payload.marks.map((mark: { view: string }) => mark.view))
      .toEqual(["FRENTE", "DORSO", "IZQUIERDO", "DERECHO", "SUPERIOR", "INFERIOR"]);
    expect(payload.marks[0]).toMatchObject({ damage: "HUMEDAD", x: 250, y: 750, note: "Humedad en la esquina" });
    expect(completeRequest!.getAll("photos")).toHaveLength(1);
    expect(keys[0]).toBeTruthy();
    expect(keys).toEqual([keys[0], keys[0]]);
    expect(await screen.findByText(/Frente · Humedad · Humedad en la esquina/)).toBeInTheDocument();
    const receipt = document.querySelector(".reception-print");
    expect(receipt?.querySelector(".receipt-inspection > .odr-checklist + .odr-frame")).toBeInTheDocument();
    expect(receipt?.querySelectorAll(".reception-view")).toHaveLength(6);
    expect(receipt?.querySelectorAll(".reception-marker")).toHaveLength(1);
    const voucher = within(receipt as HTMLElement);
    expect(voucher.getByLabelText("Cámaras frontales · Regular")).toHaveTextContent("◉");
    expect(voucher.queryByLabelText("Patrón de desbloqueo")).not.toBeInTheDocument();
    fireEvent.click(voucher.getByRole("button", { name: "Mostrar desbloqueo" }));
    const pattern = await voucher.findByLabelText("Patrón de desbloqueo");
    expect(pattern.closest(".no-print")).not.toBeNull();
    fireEvent.click(voucher.getByLabelText("Incluir el patrón en esta impresión"));
    expect(pattern.closest(".no-print")).toBeNull();
    fireEvent.change(screen.getByLabelText("Formato"), { target: { value: "ticket" } });
    expect(receipt).toHaveAttribute("data-paper", "ticket");
  });

  it("reproduce el diagnóstico y la X numerada en la coordenada del teléfono", () => {
    const onMark = vi.fn();
    const { rerender, container } = render(<EquipmentDrawing diagram="MOVIL" marks={[]} onMark={onMark} />);
    const front = screen.getByRole("button", { name: "Marcar daño en Frente" });
    vi.spyOn(front, "getBoundingClientRect").mockReturnValue(new DOMRect(10, 20, 128, 160));
    fireEvent.click(front, { clientX: 98, clientY: 60, detail: 1 });
    expect(onMark).toHaveBeenCalledWith("FRENTE", 600, 250);
    rerender(<>
      <DiagnosticSheet value={{ checks: { ACELEROMETRO: "MALO" }, additionalInfo: "Sin respuesta", estimate: null, deposit: null }} />
      <EquipmentDrawing diagram="MOVIL" marks={[{ view: "FRENTE", x: 600, y: 250, damage: "ROTO", note: "" }]} />
    </>);
    expect(screen.getByLabelText("Acelerómetro · Malo")).toHaveTextContent("◉");
    expect(screen.getByText(/Sin respuesta/)).toBeInTheDocument();
    expect(container.querySelector(".reception-marker")).toHaveAttribute("transform", "translate(72 20)");
    expect(container.querySelector(".reception-marker text")).toHaveTextContent("1");
    expect(screen.queryByRole("button")).toBeNull();
  });

  it("no consulta catálogos ni expone acciones sin permisos de órdenes", () => {
    const fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
    renderPage([]);
    expect(screen.getByRole("heading", { name: "Órdenes de reparación" })).toBeInTheDocument();
    expect(fetchMock).not.toHaveBeenCalled();
    expect(screen.queryByText("Registrar recepción de equipo")).not.toBeInTheDocument();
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
    expect(screen.getByRole("region", { name: "Ficha de recepción" })).toHaveFocus();
    fireEvent.click(screen.getByRole("button", { name: "Seguimiento" }));
    expect(screen.getByText("Historial de estados")).toBeVisible();
    fireEvent.click(screen.getByRole("button", { name: "Impresión" }));
    expect(screen.getByRole("button", { name: "Imprimir comprobante" })).toBeEnabled();
    expect(screen.getByRole("button", { name: "Imprimir etiqueta del equipo" })).toBeEnabled();
    fireEvent.click(screen.getByRole("button", { name: "Cerrar ficha" }));
    expect(screen.getByRole("button", { name: "Abrir ficha" })).toBeVisible();
    const permissionRequest = fetchMock.mock.calls.find(([url]) => String(url).includes("/auth/me/permissions?branchId=branch-1"));
    const receptionRequest = fetchMock.mock.calls.find(([url]) => String(url).includes("/orders/order-1/reception"));
    expect(permissionRequest).toBeDefined();
    expect(receptionRequest).toBeDefined();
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
