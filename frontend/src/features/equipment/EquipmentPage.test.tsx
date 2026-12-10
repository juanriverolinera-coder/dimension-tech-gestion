import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { EquipmentPage } from "./EquipmentPage";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

const item = { id: "device-1", typeId: "type-1", typeName: "Celular", brandId: "brand-1",
  brandName: "Samsung", modelId: null, modelName: null, manufacturerModel: "Galaxy",
  color: "Negro", capacity: "128 GB", serialNumber: "123456781234567", notes: null };
const customer = { id: "customer-1", code: "CLI-1", name: "Ana Pérez" };
const catalog = {
  types: [{ id: "type-1", name: "Celular" }],
  brands: [{ id: "brand-1", name: "Samsung" }],
  models: []
};

function renderEquipment(canEdit: boolean, conflict = false) {
  let equipment = item;
  const request = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const path = String(input);
    if (init?.method === "PUT") {
      if (conflict) return new Response(null, { status: 409 });
      equipment = { ...equipment, ...JSON.parse(String(init.body)) };
      return Response.json(equipment);
    }
    if (path.endsWith("/catalog")) return Response.json(catalog);
    if (path.endsWith("/detail")) return Response.json({
      equipment, customers: [customer],
      orders: [{ id: "order-1", number: "ORD-123", receivedAt: "2026-12-09T10:00:00Z",
        status: "En reparación", branch: "Caseros", customer }]
    });
    return Response.json([equipment]);
  });
  vi.stubGlobal("fetch", request);
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(<QueryClientProvider client={queryClient}>
    <EquipmentPage permissions={canEdit ? ["equipos.ver", "equipos.editar"] : ["equipos.ver"]}
      onBack={() => undefined} />
  </QueryClientProvider>);
  return request;
}

async function openEquipment() {
  fireEvent.click(await screen.findByRole("button", { name: "Samsung Galaxy" }));
  return within(await screen.findByRole("region", { name: "Ficha de Samsung Galaxy" }));
}

describe("ficha de equipos", () => {
  it("abre un resultado buscado por IMEI y muestra su historial con acceso de solo lectura", async () => {
    const request = renderEquipment(false);
    fireEvent.change(screen.getByLabelText("Buscar por marca, modelo, IMEI o número de serie"),
      { target: { value: item.serialNumber } });
    fireEvent.click(screen.getByRole("button", { name: "Buscar" }));
    const record = await openEquipment();

    expect(request).toHaveBeenCalledWith(expect.stringContaining(`search=${item.serialNumber}`), expect.anything());
    expect(record.getByText("Celular")).toBeInTheDocument();
    expect(record.getByText(item.serialNumber)).toBeInTheDocument();
    expect(record.getByText("Negro")).toBeInTheDocument();
    expect(record.getAllByText("En reparación")).toHaveLength(2);
    expect(record.getByText("ORD-123")).toBeInTheDocument();
    expect(record.getByText("Ana Pérez · CLI-1")).toBeInTheDocument();
    expect(record.queryByRole("button", { name: "Editar equipo" })).not.toBeInTheDocument();
  });

  it("guarda solo tras confirmar y actualiza la ficha", async () => {
    const request = renderEquipment(true);
    vi.stubGlobal("confirm", vi.fn().mockReturnValueOnce(false).mockReturnValue(true));
    const record = await openEquipment();
    fireEvent.click(record.getByRole("button", { name: "Editar equipo" }));
    fireEvent.change(record.getByRole("textbox", { name: "Color" }), { target: { value: "Azul" } });
    const save = record.getByRole("button", { name: "Guardar cambios" });
    fireEvent.click(save);
    expect(request).not.toHaveBeenCalledWith(expect.anything(), expect.objectContaining({ method: "PUT" }));
    fireEvent.click(save);
    expect(await screen.findByRole("status")).toHaveTextContent("actualizado correctamente");
    expect(await record.findByText("Azul")).toBeInTheDocument();
    expect(request).toHaveBeenCalledWith("/api/v1/equipment/device-1",
      expect.objectContaining({ method: "PUT", body: expect.stringContaining('"color":"Azul"') }));
  });

  it("explica el conflicto de IMEI o serie y conserva la edición", async () => {
    renderEquipment(true, true);
    vi.stubGlobal("confirm", vi.fn().mockReturnValue(true));
    const record = await openEquipment();
    fireEvent.click(record.getByRole("button", { name: "Editar equipo" }));
    const serial = record.getByRole("textbox", { name: "IMEI / número de serie" });
    fireEvent.change(serial, { target: { value: "SERIE-DUP" } });
    fireEvent.click(record.getByRole("button", { name: "Guardar cambios" }));
    expect(await record.findByRole("alert")).toHaveTextContent("Ya existe un equipo registrado con ese IMEI o número de serie.");
    expect(serial).toHaveValue("SERIE-DUP");
  });
});
