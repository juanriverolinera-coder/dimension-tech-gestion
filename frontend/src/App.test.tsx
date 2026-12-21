import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import App from "./App";
import { AuthProvider } from "./auth/AuthContext";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

function renderApp() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } }
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <AuthProvider><App /></AuthProvider>
    </QueryClientProvider>
  );
}

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  localStorage.removeItem("dimension-tech-web-device");
});

describe("inicio de sesión web", () => {
  it("lleva el módulo sin stock desde la alerta hasta la compra vinculada, con aprobación previa", async () => {
    let approved = false;
    const row = {
      branchId: "caseros", branch: "Caseros", warehouseId: "principal", warehouse: "Depósito central",
      orderId: "ot", orderNumber: "OT-001", equipment: "Samsung A54", sku: "MOD-54", productId: "module",
      productName: "Módulo OLED", requestId: "sc", requestState: "PENDIENTE",
      required: 2, available: 0, incoming: 0, missing: 2,
    };
    const request = { ...row, requirementId: "req", requestNumber: "SC-001", requestedQuantity: 2, remainingQuantity: 2 };
    const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      if (url.endsWith("/auth/login")) return Response.json({
        accessToken: "admin-test", mustChangeCredential: false, permissions: ["compras.crear", "compras.aprobar"],
        workContext: { isAdministrator: true, branchName: "Administración central" },
      });
      if (url.endsWith("/admin/reports/shortages")) return Response.json([row]);
      if (url.includes("/admin/reports")) return Response.json({}, { status: 503 });
      if (url.endsWith("/inventory/branches")) return Response.json([{ id: "otra", name: "Otra" }, { id: "caseros", name: "Caseros" }]);
      if (url.endsWith("/inventory/catalog?branchId=caseros")) return Response.json({
        products: [{ id: "otro", name: "Otro" }, { id: "module", sku: "MOD-54", name: "Módulo OLED" }], warehouses: [],
      });
      if (url.endsWith("/suppliers")) return Response.json([{ id: "prov", name: "Proveedor", code: "P1" }]);
      if (url.endsWith("/purchase-requests?branchId=caseros")) return Response.json(approved ? [] : [request]);
      if (url.endsWith("/purchase-requests/approved-spare-parts?branchId=caseros")) return Response.json(approved ? [request] : []);
      if (url.endsWith("/spare-parts/req/purchase-decision") && init?.method === "POST") approved = true;
      if (url.endsWith("/purchases")) return Response.json({ id: "oc", number: "OC-123", state: "BORRADOR", total: 24000, currency: "ARS", lines: [] });
      return Response.json([]);
    });
    vi.stubGlobal("fetch", fetchMock);
    renderApp();
    fireEvent.change(screen.getByLabelText("Correo electrónico"), { target: { value: "admin@example.test" } });
    fireEvent.change(screen.getByLabelText("Contraseña"), { target: { value: "Password123!" } });
    const submit = screen.getByRole("button", { name: "Ingresar al sistema" });
    await waitFor(() => expect(submit).toBeEnabled());
    fireEvent.click(submit);
    expect(await screen.findByText("1 orden afectada")).toBeVisible();
    expect(screen.getByText("1 repuesto faltante")).toBeVisible();
    fireEvent.click(screen.getByRole("button", { name: "Ver faltantes" }));
    const detail = screen.getByRole("row", { name: /MOD-54/ });
    expect(detail).toHaveTextContent("OT-001");
    expect(detail).toHaveTextContent("Samsung A54");
    expect(Array.from(detail.querySelectorAll("td")).slice(3, 7).map(cell => cell.textContent)).toEqual(["2", "0", "0", "2"]);
    fireEvent.click(screen.getByRole("button", { name: "Ir a Compras" }));
    const approval = await screen.findByRole("button", { name: "Aprobar solicitud" });
    const create = screen.getByRole("button", { name: "Crear orden" });
    expect(create).toBeDisabled();
    expect(screen.getByLabelText("Cantidad a comprar")).toHaveValue(2);
    expect(fetchMock.mock.calls.some(([url]) => String(url).endsWith("/purchases"))).toBe(false);
    fireEvent.click(approval);
    await waitFor(() => expect(create).toBeEnabled());
    expect(screen.getByLabelText("Producto a comprar")).toHaveValue("MOD-54 · Módulo OLED");
    expect(screen.getByLabelText("Solicitud de repuesto")).toHaveValue("sc");
    fireEvent.change(screen.getByLabelText("Costo unitario ARS"), { target: { value: "12000" } });
    fireEvent.click(create);
    await waitFor(() => expect(fetchMock.mock.calls.some(([url]) => String(url).endsWith("/purchases"))).toBe(true));
    await screen.findByDisplayValue("OC-123");
    const payload = fetchMock.mock.calls.find(([url]) => String(url).endsWith("/purchases"))?.[1]?.body;
    expect(JSON.parse(String(payload))).toMatchObject({
      branchId: "caseros", purchaseRequestId: "sc", lines: [{ productId: "module", quantity: 2 }],
    });
  });

  it("abre el informe gerencial desde el panel principal y separa sus accesos del mostrador", async () => {
    const fetchMock = vi.fn(async (request: RequestInfo | URL) => {
      const url = String(request);
      if (url.endsWith("/auth/login")) return Response.json({
        accessToken: "admin-test", mustChangeCredential: false,
        permissions: ["clientes.ver", "inventario.ver", "configuracion.administrar"],
        workContext: { isAdministrator: true, branchName: "Administración central" },
      });
      if (url.endsWith("/admin/branches")) return Response.json([]);
      if (url.endsWith("/admin/reports/shortages")) return Response.json([]);
      if (url.includes("/admin/reports/visuals?")) return Response.json({
        revenue: [{ day: "2026-01-01", currency: "ARS", amount: 140 }],
        states: [{ label: "En reparación", count: 3 }, { label: "Recibida", count: 1 }],
        branches: [{ label: "Caseros", count: 4 }], technicians: [], balances: [], ordersActive: 4, ordersDelivered: 1,
      });
      if (url.includes("/admin/reports?")) return Response.json({
        branchName: "Todas las sucursales", ordersReceived: 4, from: "2026-01-01", to: "2026-01-02", salesByCurrency: [],
        purchasesByCurrency: [], treasuryByCurrency: [], stockAlerts: [],
      });
      return Response.json({});
    });
    vi.stubGlobal("fetch", fetchMock);
    renderApp();
    fireEvent.change(screen.getByLabelText("Correo electrónico"), { target: { value: "admin@example.test" } });
    fireEvent.change(screen.getByLabelText("Contraseña"), { target: { value: "Password123!" } });
    const submit = screen.getByRole("button", { name: "Ingresar al sistema" });
    await waitFor(() => expect(submit).toBeEnabled());
    fireEvent.click(submit);
    expect(await screen.findByRole("heading", { name: "Dashboard" })).toBeInTheDocument();
    expect(await screen.findByText("Todas las sucursales", { selector: "p" })).toBeInTheDocument();
    expect(await screen.findByRole("img", { name: "Facturación diaria en ARS" })).toBeInTheDocument();
    expect(screen.getByText("Órdenes activas").parentElement).toHaveTextContent("4");
    expect(screen.getByText("Órdenes entregadas").parentElement).toHaveTextContent("1");
    expect(screen.queryByText("Generador de informes")).not.toBeInTheDocument();
    expect(await screen.findByRole("img", { name: "Facturación diaria en ARS" })).toBeInTheDocument();
    expect(screen.getByText("3 · 75 %")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Equipos (Notebooks y Teléfonos operativos)" })).toBeInTheDocument();
    const config = screen.getByText("Configuración", { selector: "summary" });
    expect(config.closest("details")).toHaveAttribute("open");
    for (const name of ["Comercio y Sucursales", "Logos e Identidad", "Impresoras y Comprobantes", "App Android (APK)"]) {
      expect(screen.getByRole("button", { name })).toBeEnabled();
    }
    expect(fetchMock.mock.calls.some(([url]) => String(url).includes("/auth/me/"))).toBe(false);
    expect(screen.queryByRole("button", { name: "Resumen" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Clientes" })).not.toBeInTheDocument();
    const scopeRequests = fetchMock.mock.calls.filter(([url]) => String(url).includes("/admin/reports"));
    expect(scopeRequests.every(([url]) => !String(url).includes("branchId="))).toBe(true);
    fireEvent.click(screen.getByRole("button", { name: "Informes" }));
    expect(screen.getByText("Generador de informes")).toBeInTheDocument();

  });

  it("autentica, consulta permisos y muestra solo módulos autorizados", async () => {
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(new Response(JSON.stringify({
        accessToken: "token-de-prueba",
        sessionId: "session-id",
        expiresAt: "2026-11-20T12:00:00Z",
        mustChangeCredential: false
      }), { status: 200, headers: { "Content-Type": "application/json" } }))
      .mockResolvedValueOnce(new Response(JSON.stringify(["clientes.ver", "ventas.ver", "caja.ver"]), {
        status: 200, headers: { "Content-Type": "application/json" }
      }))
      .mockResolvedValueOnce(new Response(JSON.stringify({
        isAdministrator: false, branchId: "branch-1", branchName: "Caseros",
        positionId: "position-1", positionName: "Recepción",
        roleCode: "RECEPCION", roleName: "Recepción", workstationTitle: "Recepción"
      }), { status: 200, headers: { "Content-Type": "application/json" } }));
    vi.stubGlobal("fetch", fetchMock);

    renderApp();
    fireEvent.change(screen.getByLabelText("Correo electrónico"), { target: { value: "admin@example.test" } });
    fireEvent.change(screen.getByLabelText("Contraseña"), { target: { value: "Password123!" } });
    fireEvent.change(await screen.findByLabelText("Código de vinculación del equipo (solo empleados)"), { target: { value: "PAIRING12345" } });
    fireEvent.click(screen.getByRole("button", { name: "Ingresar al sistema" }));

    await waitFor(() => expect(screen.getByRole("heading", { name: "Recepción" })).toBeInTheDocument());
    expect(screen.getByText(/Puesto asignado:/)).toHaveTextContent("Recepción");
    expect(screen.getByLabelText("Sucursal activa")).toHaveDisplayValue("Caseros");
    expect(screen.queryByLabelText("Cambiar puesto de trabajo")).not.toBeInTheDocument();
    expect(screen.queryByText("Cambiar de área")).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Mi Legajo" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Panel gerencial/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "RRHH / Personal" })).not.toBeInTheDocument();
    const menu = screen.getByRole("navigation", { name: "Módulos del puesto activo" });
    expect(menu).toHaveTextContent("Ventas");
    expect(menu).toHaveTextContent("Caja y cobros");
    const customerEntry = screen.getAllByRole("button", { name: /Clientes/ })[0];
    expect(customerEntry).toBeInTheDocument();
    expect(screen.queryByText("Inventario")).not.toBeInTheDocument();
    fireEvent.click(customerEntry);
    expect(screen.getByRole("heading", { name: "Clientes" })).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledTimes(4);
    fireEvent.click(screen.getByRole("button", { name: "Volver al resumen" }));
    fireEvent.click(screen.getAllByRole("button", { name: /Clientes/ })[0]);
    expect(screen.getByRole("heading", { name: "Clientes" })).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledTimes(4);

    expect(fetchMock.mock.calls[1][1].headers.get("Authorization")).toBe("Bearer token-de-prueba");
    const loginPayload = JSON.parse(fetchMock.mock.calls[0][1].body as string);
    expect(loginPayload.pairingCode).toBe("PAIRING12345");
    expect(loginPayload.deviceFingerprint).toBeTruthy();
    expect(loginPayload.devicePlatform).toBe("WEB");
  });

  it("no habilita módulos si el puesto asignado no coincide con un puesto operativo conocido", async () => {
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(new Response(JSON.stringify({
        accessToken: "token-de-prueba",
        sessionId: "session-id",
        expiresAt: "2026-11-20T12:00:00Z",
        mustChangeCredential: false
      }), { status: 200, headers: { "Content-Type": "application/json" } }))
      .mockResolvedValueOnce(new Response(JSON.stringify(["clientes.ver"]), {
        status: 200, headers: { "Content-Type": "application/json" }
      }))
      .mockResolvedValueOnce(new Response(JSON.stringify({
        isAdministrator: false, branchId: "branch-1", branchName: "Caseros",
        positionId: "position-unknown", positionName: "Puesto sin catálogo",
        roleCode: "ROLE_UNKNOWN", roleName: "Perfil sin catálogo",
        workstationTitle: "Puesto sin catálogo"
      }), { status: 200, headers: { "Content-Type": "application/json" } }));
    vi.stubGlobal("fetch", fetchMock);

    renderApp();
    fireEvent.change(screen.getByLabelText("Correo electrónico"), { target: { value: "empleado@example.test" } });
    fireEvent.change(screen.getByLabelText("Contraseña"), { target: { value: "Password123!" } });
    fireEvent.change(await screen.findByLabelText("Código de vinculación del equipo (solo empleados)"), { target: { value: "PAIRING12345" } });
    fireEvent.click(screen.getByRole("button", { name: "Ingresar al sistema" }));

    expect(await screen.findByText(/El puesto asignado no coincide con un puesto operativo habilitado/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Clientes/ })).not.toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledTimes(3);
  });

  it("abre RRHH para Gerencia usando su sucursal asignada", async () => {
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(Response.json({ accessToken: "token-gerencia", mustChangeCredential: false }))
      .mockResolvedValueOnce(Response.json([]))
      .mockResolvedValueOnce(Response.json({
        isAdministrator: false, branchId: "caseros", branchName: "Caseros",
        positionName: "Gerencia", roleCode: "GERENCIA", workstationTitle: "Gerencia",
      }))
      .mockResolvedValueOnce(Response.json([]))
      .mockResolvedValueOnce(Response.json({ branchName: "Caseros", salesByCurrency: [], purchasesByCurrency: [], treasuryByCurrency: [] }));
    vi.stubGlobal("fetch", fetchMock);

    renderApp();
    fireEvent.change(screen.getByLabelText("Correo electrónico"), { target: { value: "gerencia@example.test" } });
    fireEvent.change(screen.getByLabelText("Contraseña"), { target: { value: "Password123!" } });
    fireEvent.change(await screen.findByLabelText(/Código de vinculación del equipo/), { target: { value: "PAIRING12345" } });
    fireEvent.click(screen.getByRole("button", { name: "Ingresar al sistema" }));
    fireEvent.click(await screen.findByRole("button", { name: "RRHH / Personal" }));
    expect(await screen.findByText("No hay empleados que coincidan con la búsqueda.")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Mi Legajo" })).not.toBeInTheDocument();
    expect(fetchMock.mock.calls[3][0]).toBe("/api/v1/rrhh/empleados?sucursalId=caseros");
    fireEvent.click(screen.getByRole("button", { name: "Panel gerencial" }));
    expect(await screen.findByText("Generador de informes")).toBeInTheDocument();
    expect(screen.getByLabelText("Sucursal")).toBeDisabled();
    expect(String(fetchMock.mock.calls[4][0])).toContain("branchId=caseros");
    expect(screen.queryByRole("button", { name: "Panel gerencial y administración" })).not.toBeInTheDocument();
  });

  it("habilita los cuatro accesos con los permisos efectivos del puesto al ingresar", async () => {
    vi.stubGlobal("fetch", vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.endsWith("/auth/login")) return Response.json({
        accessToken: "token-supervision", mustChangeCredential: false,
        permissions: ["configuracion.administrar"],
        workContext: { isAdministrator: false, branchId: "caseros", branchName: "Caseros",
          positionName: "Administración y supervisión", roleCode: "RECEPCION", workstationTitle: "Recepción" },
      });
      if (url.endsWith("/configuration/commerce")) return Response.json({
        company: { commercialName: "Comercio de prueba" }, branches: [],
      });
      return Response.json({});
    }));
    renderApp();
    fireEvent.change(screen.getByLabelText("Correo electrónico"), { target: { value: "supervision@example.invalid" } });
    fireEvent.change(screen.getByLabelText("Contraseña"), { target: { value: "Password123!" } });
    fireEvent.change(await screen.findByLabelText(/Código de vinculación del equipo/), { target: { value: "PAIRING12345" } });
    fireEvent.click(screen.getByRole("button", { name: "Ingresar al sistema" }));
    const comercio = await screen.findByRole("button", { name: "Comercio y Sucursales" });
    for (const name of ["Comercio y Sucursales", "Logos e Identidad", "Impresoras y Comprobantes", "App Android (APK)"]) {
      expect(screen.getByRole("button", { name })).toBeEnabled();
    }
    expect(screen.queryByRole("button", { name: "Dashboard" })).not.toBeInTheDocument();
    fireEvent.click(comercio);
    expect(await screen.findByLabelText("Nombre comercial")).toHaveValue("Comercio de prueba");
  });

  it("presenta el cambio obligatorio de contraseña sin consultar permisos", async () => {
    const fetchMock = vi.fn().mockResolvedValueOnce(new Response(JSON.stringify({
      accessToken: "token-temporal",
      sessionId: "session-id",
      expiresAt: "2026-11-20T12:00:00Z",
      mustChangeCredential: true
    }), { status: 200, headers: { "Content-Type": "application/json" } }));
    vi.stubGlobal("fetch", fetchMock);

    render(<AuthProvider><App /></AuthProvider>);
    fireEvent.change(screen.getByLabelText("Correo electrónico"), { target: { value: "admin@example.test" } });
    fireEvent.change(screen.getByLabelText("Contraseña"), { target: { value: "Temporary123!" } });
    fireEvent.change(await screen.findByLabelText("Código de vinculación del equipo (solo empleados)"), { target: { value: "PAIRING12345" } });
    fireEvent.click(screen.getByRole("button", { name: "Ingresar al sistema" }));

    await waitFor(() => expect(screen.getByRole("heading", { name: "Actualizá tu contraseña" })).toBeInTheDocument());
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("oculta el código en una terminal reconocida y envía solo las credenciales y su identificación", async () => {
    localStorage.setItem("dimension-tech-web-device", "terminal-de-prueba");
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(Response.json({ recognized: true }))
      .mockResolvedValueOnce(Response.json({ message: "Credenciales incorrectas." }, { status: 401 }));
    vi.stubGlobal("fetch", fetchMock);
    renderApp();

    const link = await screen.findByRole("button", { name: "Vincular otro dispositivo" });
    expect(screen.queryByLabelText(/Código de vinculación del equipo/)).not.toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Correo electrónico"), { target: { value: "empleado@example.test" } });
    fireEvent.change(screen.getByLabelText("Contraseña"), { target: { value: "Incorrecta" } });
    fireEvent.click(screen.getByRole("button", { name: "Ingresar al sistema" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Credenciales incorrectas.");
    expect(JSON.parse(fetchMock.mock.calls[1][1].body)).toMatchObject({
      deviceFingerprint: "terminal-de-prueba", pairingCode: null
    });
    fireEvent.click(link);
    expect(screen.getByLabelText(/Código de vinculación del equipo/)).toBeInTheDocument();
  });

  it("solicita el código si el servidor desconoce o revocó la terminal guardada", async () => {
    localStorage.setItem("dimension-tech-web-device", "terminal-no-autorizada");
    vi.stubGlobal("fetch", vi.fn().mockResolvedValueOnce(Response.json({ recognized: false })));
    renderApp();
    expect(await screen.findByLabelText(/Código de vinculación del equipo/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Vincular otro dispositivo" })).not.toBeInTheDocument();
  });
});
