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
});

describe("inicio de sesión web", () => {
  it("autentica, consulta permisos y muestra solo módulos autorizados", async () => {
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
        positionId: "position-1", positionName: "Recepción",
        roleCode: "RECEPCION", roleName: "Recepción", workstationTitle: "Recepción"
      }), { status: 200, headers: { "Content-Type": "application/json" } }));
    vi.stubGlobal("fetch", fetchMock);

    renderApp();
    fireEvent.change(screen.getByLabelText("Correo electrónico"), { target: { value: "admin@example.test" } });
    fireEvent.change(screen.getByLabelText("Contraseña"), { target: { value: "Password123!" } });
    fireEvent.change(screen.getByLabelText("Código de vinculación del equipo (solo empleados)"), { target: { value: "PAIRING12345" } });
    fireEvent.click(screen.getByRole("button", { name: "Ingresar al sistema" }));

    await waitFor(() => expect(screen.getByRole("heading", { name: "Recepción" })).toBeInTheDocument());
    expect(screen.getByText(/Puesto asignado:/)).toHaveTextContent("Recepción");
    expect(screen.getByText("Caseros")).toBeInTheDocument();
    expect(screen.queryByLabelText("Cambiar puesto de trabajo")).not.toBeInTheDocument();
    expect(screen.queryByText("Cambiar de área")).not.toBeInTheDocument();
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

  it("habilita todos los módulos administrativos aunque el catálogo de permisos no incluya un comodín", async () => {
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(new Response(JSON.stringify({
        accessToken: "token-admin",
        sessionId: "session-admin",
        expiresAt: "2026-11-20T12:00:00Z",
        mustChangeCredential: false
      }), { status: 200, headers: { "Content-Type": "application/json" } }))
      .mockResolvedValueOnce(new Response(JSON.stringify([]), {
        status: 200, headers: { "Content-Type": "application/json" }
      }))
      .mockResolvedValueOnce(new Response(JSON.stringify({
        isAdministrator: true, branchId: null, branchName: "Todas las sucursales",
        positionId: null, positionName: "Administrador",
        roleCode: "ADMIN", roleName: "Administrador",
        workstationTitle: "Administración y supervisión"
      }), { status: 200, headers: { "Content-Type": "application/json" } }));
    vi.stubGlobal("fetch", fetchMock);

    renderApp();
    fireEvent.change(screen.getByLabelText("Correo electrónico"), { target: { value: "admin@example.test" } });
    fireEvent.change(screen.getByLabelText("Contraseña"), { target: { value: "Password123!" } });
    fireEvent.click(screen.getByRole("button", { name: "Ingresar al sistema" }));

    expect(await screen.findByRole("button", { name: /Tesorería/ })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Inventario/ })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Compras/ })).toBeInTheDocument();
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
    fireEvent.change(screen.getByLabelText("Código de vinculación del equipo (solo empleados)"), { target: { value: "PAIRING12345" } });
    fireEvent.click(screen.getByRole("button", { name: "Ingresar al sistema" }));

    expect(await screen.findByText(/El puesto asignado no coincide con un puesto operativo habilitado/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Clientes/ })).not.toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledTimes(3);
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
    fireEvent.change(screen.getByLabelText("Código de vinculación del equipo (solo empleados)"), { target: { value: "PAIRING12345" } });
    fireEvent.click(screen.getByRole("button", { name: "Ingresar al sistema" }));

    await waitFor(() => expect(screen.getByRole("heading", { name: "Actualizá tu contraseña" })).toBeInTheDocument());
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });
});
