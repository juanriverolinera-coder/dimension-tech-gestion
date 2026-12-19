import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { InventarioB2Panel } from "./InventarioB2Panel";
import { IngresoInventario } from "./IngresoInventario";

afterEach(() => { cleanup(); vi.unstubAllGlobals(); });

const depositos = [{ id: "dep-1", name: "Principal", code: "D1", type: "principal" }];
const sucursalId = "suc-1";
const item = { itemId: "item-1", sku: "REP-123", nombre: "Pantalla OLED", tipoItem: "REPUESTO",
  modeloCompatible: "Modelo 5", ubicacionGaveta: "G-1", sucursalNombre: "Caseros",
  stockDisponible: 5, stockCuarentena: 0 };
const etiqueta = { ...item, qrImageBase64: "dGVzdA==", qrPayload: "DT-INV|SUC:suc-1|SKU:REP-123",
  formatosImpresion: [{ formato: "TERMICA_50X25", margenMm: 0, columnas: 1, filas: 1 }, { formato: "A4", margenMm: 5, columnas: 4, filas: 11 }] };

function setup(administrator = true) {
  let current = item;
  let rejectNext = false;
  const request = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = new URL(String(input), "http://localhost");
    const path = url.pathname;
    if (path.endsWith("/categorias/comerciales")) {
      return Response.json({ id: "nuevo-rubro", nombre: "Fundas", codigo: "COM-1" }, { status: 201 });
    }
    if (init?.method === "POST") {
      const data = JSON.parse(String(init.body));
      if (path.endsWith("/repuestos") || path.endsWith("/productos")) {
        return Response.json({ itemId: item.itemId, sku: path.endsWith("repuestos") ? "REP-NUEVO" : "PROD-NUEVO", depositoId: "dep-1" }, { status: 201 });
      }
      if (rejectNext) {
        rejectNext = false;
        return Response.json({ message: "No hay suficiente stock disponible" }, { status: 409 });
      }
      const enviar = path.endsWith("/cuarentena");
      const devolver = path.endsWith("/devoluciones");
      current = {
        ...current,
        stockDisponible: current.stockDisponible + (enviar ? -data.cantidad : data.aprobarReingreso ? data.cantidad : 0),
        stockCuarentena: current.stockCuarentena + (enviar || devolver ? data.cantidad : -data.cantidad)
      };
      return Response.json(current);
    }
    if (path.endsWith("/categorias")) return Response.json([{ id: "cat-1", nombre: "Categoría inicial", codigo: "C1" }]);
    if (path.endsWith("/etiqueta-qr")) return Response.json(etiqueta);
    if (path.endsWith("/escanear")) {
      return url.searchParams.get("codigo") === "QR-OTRA-SUCURSAL"
        ? Response.json({ message: "El código QR corresponde a otra sucursal" }, { status: 400 })
        : Response.json(current);
    }
    if (path.endsWith("/movimientos")) return Response.json({ items: [{
      id: "mov-1", sku: item.sku, tipoMovimiento: "BAJA_RMA", cantidad: 1, motivo: "Inspección",
      referenciaExterna: "ORD-5", usuarioId: "usuario-1", creadoEn: "2026-12-10T12:00:00Z"
    }], total: 1 });
    return Response.json({ items: [current], total: 1 });
  });
  vi.stubGlobal("fetch", request);
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(<QueryClientProvider client={client}><InventarioB2Panel
    sucursalId={sucursalId} depositos={depositos} esAdministrador={administrator} puedeAjustar
  /></QueryClientProvider>);
  return { request, rejectNext: () => { rejectNext = true; } };
}

function fill(label: string, value: string) {
  fireEvent.change(screen.getByLabelText(label), { target: { value } });
}

describe("Inventario B2 web", () => {
  it("envía repuesto y producto por separado y ofrece imprimir el SKU recién creado", async () => {
    const { request } = setup();
    fireEvent.click(screen.getByRole("button", { name: "Ingreso a Inventario" }));
    fireEvent.click(screen.getByRole("button", { name: "Ingresar repuesto (Taller)" }));
    await screen.findByRole("option", { name: "Categoría inicial" });
    fill("Nombre del repuesto", "Pantalla nueva");
    fill("Categoría de repuesto", "cat-1");
    fill("Modelo compatible", "Modelo 5");
    fill("Descripción", "Incluye marco");
    fill("Costo unitario", "1250");
    fill("Código de barras fabricante", "77912345");
    fireEvent.click(screen.getByRole("button", { name: "Guardar repuesto" }));
    expect(await screen.findByText("REP-NUEVO")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Imprimir etiqueta QR" })).toBeInTheDocument();
    const part = request.mock.calls.find(([url]) => String(url).endsWith("/repuestos"));
    expect(JSON.parse(String(part?.[1]?.body))).toMatchObject({
      sucursalId, depositoId: "dep-1", categoriaId: "cat-1", modeloCompatible: "Modelo 5",
      costoUnitario: 1250, monedaCosto: "ARS", descripcion: "Incluye marco", codigoBarrasFabricante: "77912345"
    });

    fireEvent.click(screen.getByRole("button", { name: "Ingresar producto / accesorio (Mostrador)" }));
    fill("Nombre del producto", "Funda");
    expect(screen.queryByLabelText("Categoría de repuesto")).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "+ Agregar nuevo" }));
    fill("Nombre del rubro", "Fundas");
    fireEvent.click(screen.getByRole("button", { name: "Guardar rubro" }));
    expect(await screen.findByRole("option", { name: "Fundas" })).toBeInTheDocument();
    expect(screen.getByLabelText("Rubro / Categoría comercial")).toHaveValue("nuevo-rubro");
    fill("Marca", "Marca comercial");
    fill("Modelo", "Modelo 12");
    fill("Color", "Azul");
    fill("Código de barras fabricante", "7612345");
    fill("Precio de venta USD", "2.50");
    expect(screen.queryByLabelText("Modelo compatible")).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Guardar producto" }));
    expect(await screen.findByText("PROD-NUEVO")).toBeInTheDocument();
    const product = request.mock.calls.find(([url]) => String(url).endsWith("/productos"));
    expect(JSON.parse(String(product?.[1]?.body))).toMatchObject({
      nombre: "Funda", rubroId: "nuevo-rubro", marca: "Marca comercial", modelo: "Modelo 12", color: "Azul",
      codigoBarrasFabricante: "7612345", precioVentaUsd: 2.5,
    });
    expect(JSON.parse(String(product?.[1]?.body))).not.toHaveProperty("categoriaId");
  });

  it("avisa si no hay depósito y selecciona el principal cuando llega el catálogo", async () => {
    vi.stubGlobal("fetch", vi.fn(async () => Response.json([{ id: "cat-1", nombre: "Categoría inicial", codigo: "C1" }])));
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    const form = (options: typeof depositos) => <QueryClientProvider client={client}>
      <IngresoInventario tipo="REPUESTO" sucursalId={sucursalId} depositos={options} esAdministrador onCreated={vi.fn()} />
    </QueryClientProvider>;
    const view = render(form([]));
    expect(screen.getByRole("alert")).toHaveTextContent(/no tiene un depósito operativo activo/);
    expect(screen.getByRole("button", { name: "Guardar repuesto" })).toBeDisabled();
    view.rerender(form([{ id: "dep-2", name: "Secundario", code: "D2", type: "LOCAL" }, ...depositos]));
    await screen.findByRole("option", { name: "Categoría inicial" });
    expect(screen.getByLabelText("Depósito")).toHaveValue("dep-1");
    view.rerender(form(depositos));
    expect(screen.getByText("Principal")).toBeInTheDocument();
    expect(screen.queryByRole("combobox", { name: "Depósito" })).toBeNull();
    expect(screen.getByRole("button", { name: "Guardar repuesto" })).toBeEnabled();
  });

  it("muestra los dos saldos de productos y transfiere desde el depósito", async () => {
    const stock = { ...item, tipoItem: "PRODUCTO", nombre: "Cargador", stockSalon: 2, stockDeposito: 3 };
    const fetchMock = vi.fn(async (url: string, init?: RequestInit) => {
      if (init?.method === "POST") {
        expect(url).toContain("/transferencias-internas");
        expect(JSON.parse(String(init.body))).toEqual({ sucursalId, depositoId: "dep-1", haciaSalon: true, cantidad: 1 });
        return Response.json({ movimientoId: "mov" });
      }
      return Response.json({ items: String(url).includes("tipoItem=PRODUCTO") ? [stock] : [], total: 1 });
    });
    vi.stubGlobal("fetch", fetchMock);
    render(<QueryClientProvider client={new QueryClient()}><InventarioB2Panel sucursalId={sucursalId}
      depositos={depositos} esAdministrador puedeAjustar /></QueryClientProvider>);
    fireEvent.click(screen.getByRole("button", { name: "Productos (Venta al público)" }));
    const row = (await screen.findByText("Cargador")).closest("tr")!;
    expect(within(row).getByText("Salón de Ventas").parentElement).toHaveTextContent("2");
    expect(within(row).getByText("Depósito").parentElement).toHaveTextContent("3");
    expect(within(row).getByText("Total disponible").parentElement).toHaveTextContent("5");
    fireEvent.click(within(row).getByRole("button", { name: "Transferencia interna" }));
    fireEvent.change(screen.getByLabelText("Cantidad"), { target: { value: "1" } });
    fireEvent.click(screen.getByRole("button", { name: "Confirmar transferencia" }));
    expect(await screen.findByText("Transferencia interna registrada.")).toBeInTheDocument();
  });

  it("oculta el alta y el costo unitario sin rol de administración", async () => {
    setup(false);
    await screen.findByText("Pantalla OLED");
    expect(screen.queryByRole("button", { name: "Ingreso a Inventario" })).not.toBeInTheDocument();
    const view = render(<QueryClientProvider client={new QueryClient()}>
      <IngresoInventario tipo="REPUESTO" sucursalId={sucursalId} depositos={depositos} esAdministrador={false} onCreated={vi.fn()} />
    </QueryClientProvider>);
    expect(within(view.container).queryByLabelText("Costo unitario")).not.toBeInTheDocument();
  });

  it("registra cuarentena, devolución y ambas resoluciones y muestra errores e historial", async () => {
    const { request, rejectNext } = setup();
    await screen.findByText("Pantalla OLED");
    expect(screen.getByRole("button", { name: "Resolver cuarentena" })).toBeDisabled();
    rejectNext();
    fireEvent.click(screen.getByRole("button", { name: "Enviar a cuarentena" }));
    fill("Motivo", "Por revisar");
    fill("Referencia de venta u orden", "ORD-5");
    fireEvent.click(screen.getByRole("button", { name: "Confirmar movimiento" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("No hay suficiente stock disponible");
    fireEvent.click(screen.getByRole("button", { name: "Confirmar movimiento" }));
    await screen.findByText(/envío a cuarentena registrado/);

    fireEvent.click(screen.getByRole("button", { name: "Registrar devolución" }));
    fill("Motivo", "Devolución del cliente");
    fireEvent.click(screen.getByRole("button", { name: "Confirmar movimiento" }));
    await screen.findByText(/devolución registrada en cuarentena/);

    for (const [option, success] of [["reingresar", /reingreso aprobado/], ["baja", /baja definitiva RMA registrada/]] as const) {
      await waitFor(() => expect(screen.getByRole("button", { name: "Resolver cuarentena" })).toBeEnabled());
      fireEvent.click(screen.getByRole("button", { name: "Resolver cuarentena" }));
      fill("Motivo", "Inspección");
      fill("Resolución", option);
      fireEvent.click(screen.getByRole("button", { name: "Confirmar movimiento" }));
      await screen.findByText(success);
    }
    const resolutions = request.mock.calls.filter(([url]) => String(url).endsWith("/resolver"));
    expect(resolutions.map(([, options]) => JSON.parse(String(options?.body)).aprobarReingreso)).toEqual([true, false]);
    fireEvent.click(screen.getByRole("button", { name: "Movimientos de cuarentena" }));
    expect(await screen.findByText("Baja definitiva RMA")).toBeInTheDocument();
    expect(screen.getByText("ORD-5")).toBeInTheDocument();
    expect(screen.queryByText("usuario-1")).not.toBeInTheDocument();
  });

  it("escanea con la sucursal seleccionada y mantiene el mensaje del backend", async () => {
    const { request } = setup();
    fill("QR, SKU o código de barras", "QR-OTRA-SUCURSAL");
    fireEvent.click(screen.getByRole("button", { name: "Escanear / Validar QR" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("El código QR corresponde a otra sucursal");
    fill("QR, SKU o código de barras", "REP-123");
    fireEvent.click(screen.getByRole("button", { name: "Escanear / Validar QR" }));
    expect(await screen.findByRole("region", { name: "Ficha escaneada" })).toHaveTextContent("Pantalla OLED");
    expect(request).toHaveBeenCalledWith("/api/v1/inventario/escanear?sucursalId=suc-1&depositoId=dep-1&codigo=REP-123",
      expect.anything());
  });

  it("descarga la foto del catálogo por la API y permite ampliarla", async () => {
    const objectUrl = URL.createObjectURL;
    URL.createObjectURL = vi.fn(() => "blob:foto-producto");
    URL.revokeObjectURL ??= vi.fn();
    const request = vi.fn(async (input: string) => input.includes("/foto?")
      ? new Response("foto", { headers: { "Content-Type": "image/png" } })
      : Response.json({ items: [{ ...item, tipoItem: "PRODUCTO", sku: "PROD-100", nombre: "Funda",
          sucursalId, fotoVersion: "v1" }], total: 1 }));
    vi.stubGlobal("fetch", request);
    try {
      render(<QueryClientProvider client={new QueryClient()}><InventarioB2Panel
        sucursalId={sucursalId} depositos={depositos} esAdministrador puedeAjustar
      /></QueryClientProvider>);
      fireEvent.click(await screen.findByRole("button", { name: "Ampliar foto de Funda" }));
      expect(within(screen.getByRole("dialog", { name: "Foto de Funda" })).getByRole("img", { name: "Funda" }))
        .toHaveAttribute("src", "blob:foto-producto");
      expect(request).toHaveBeenCalledWith("/api/v1/inventario/item-1/foto?sucursalId=suc-1", expect.anything());
    } finally {
      URL.createObjectURL = objectUrl;
    }
  });

  it("previsualiza el QR en etiqueta térmica y en planchas A4 y llama a imprimir", async () => {
    setup();
    const print = vi.fn();

    fireEvent.click(await screen.findByRole("button", { name: "Imprimir QR" }));
    const modal = screen.getByRole("dialog", { name: "Imprimir etiqueta QR" });
    expect(await within(modal).findByText("Etiqueta térmica · 50 × 25 mm")).toBeInTheDocument();
    const preview = within(modal).getByLabelText("Vista previa de etiquetas");
    expect(within(preview).getByRole("img", { name: "QR de REP-123" })).toHaveAttribute("src", "data:image/png;base64,dGVzdA==");
    const frame = within(modal).getByTitle("Documento de etiquetas QR") as HTMLIFrameElement;
    frame.contentWindow!.print = print;
    fireEvent.click(within(modal).getByRole("button", { name: "Imprimir" }));
    await waitFor(() => expect(print).toHaveBeenCalledOnce());
    expect(frame.contentDocument?.head).toHaveTextContent("size: 50mm 25mm; margin: 0mm");
    expect(frame.contentDocument?.body).toHaveTextContent(/dimensión tech/i);
    fill("Formato de etiqueta", "A4");
    fill("Cantidad de etiquetas", "45");
    expect(within(modal).getByText("Plancha A4 · 4 columnas · 11 filas por hoja")).toBeInTheDocument();
    expect(preview.querySelectorAll(".b2-hoja-a4")).toHaveLength(2);

    fireEvent.click(within(modal).getByRole("button", { name: "Imprimir" }));
    await waitFor(() => expect(print).toHaveBeenCalledTimes(2));
    expect(frame.contentDocument?.head).toHaveTextContent("size: A4; margin: 5mm");
    expect(frame.contentDocument?.body.querySelectorAll(".b2-hoja-a4")).toHaveLength(2);
  });
});


it("muestra la tabla vacía, selecciona el depósito principal y permite iniciar el alta", async () => {
  vi.stubGlobal("fetch", vi.fn(async (input: RequestInfo | URL) => String(input).includes("/categorias")
    ? Response.json([{ id: "cat-1", nombre: "Categoría inicial", codigo: "C1" }])
    : Response.json({ items: [], total: 0 })));
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    <InventarioB2Panel sucursalId={sucursalId} depositos={[
      { id: "auxiliar", name: "Auxiliar", type: "AUXILIAR", code: "AUX" }, ...depositos,
    ]} esAdministrador puedeAjustar />
  </QueryClientProvider>);
  expect(await screen.findByRole("table")).toBeInTheDocument();
  expect(screen.getByLabelText("Filtrar por depósito")).toHaveValue("dep-1");
  fireEvent.click(screen.getByRole("button", { name: "+ Alta de producto o repuesto" }));
  await waitFor(() => expect(screen.getByRole("button", { name: "Guardar repuesto" })).toBeEnabled());
});

it("confirma la baja y permite consultar y reactivar discontinuados", async () => {
  const { request } = setup();
  fireEvent.click(await screen.findByRole("button", { name: /Dar de baja/ }));
  expect(request.mock.calls.some(([url]) => String(url).endsWith("/estado"))).toBe(false);
  fireEvent.click(within(screen.getByRole("dialog")).getByText("Confirmar"));
  await screen.findByText("Ítem discontinuado.");
  fireEvent.click(screen.getByText("Discontinuados"));
  fireEvent.click(await screen.findByText("Reactivar"));
  fireEvent.click(within(screen.getByRole("dialog")).getByText("Confirmar"));
  await screen.findByText("Ítem reactivado.");
  expect(request.mock.calls.filter(([url]) => String(url).endsWith("/estado"))
    .map(([, init]) => JSON.parse(String(init?.body)))).toEqual([
      { sucursalId, discontinuar: true }, { sucursalId, discontinuar: false }
    ]);
});

it("no ofrece la baja a operadores", async () => {
  setup(false);
  await screen.findByText(item.nombre);
  expect(screen.queryByText(/Dar de baja|Discontinuados/)).toBeNull();
});
