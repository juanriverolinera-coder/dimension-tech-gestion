import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { AdminPage } from "./AdminPage";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

describe("administración central Web", () => {
  it("carga los catálogos y permite navegar por sucursales, empleados, dispositivos y puestos", async () => {
    const payloads: Record<string, unknown> = {
      "/admin/organizations": [{ id: "org-1", name: "Dimensión Tech" }],
      "/admin/branches": [{ id: "branch-1", code: "CAS", name: "Caseros", status: "ACTIVO", employeeCount: 2, deviceCount: 3 }],
      "/admin/employees": [{ employeeId: "emp-1", personId: "person-1", userId: "user-1", name: "Empleado Prueba", employeeCode: "LEG-1", email: "empleado@example.test", status: "ACTIVO", branchId: "branch-1", branchName: "Caseros", positionId: "position-1", positionName: "Recepción" }],
      "/admin/devices": [],
      "/admin/positions": [{ id: "position-1", code: "position-1", name: "Recepción", areaName: "Atención", roleCode: "RECEPCION", roleName: "Recepción" }],
      "/admin/areas": [{ id: "area-1", name: "Atención" }],
      "/admin/roles": [{ id: "role-1", code: "RECEPCION", name: "Recepción" }],
      "/admin/indicators": [{ branchId: "branch-1", branchName: "Caseros", openOrders: 4, overdueOrders: 1, salesToday: 7, openCashSessions: 1, lowStockProducts: 2 }]
    };
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      const path = Object.keys(payloads).find((candidate) => url.endsWith(candidate));
      return new Response(JSON.stringify(path ? payloads[path] : {}), {
        status: path ? 200 : 404,
        headers: { "Content-Type": "application/json" }
      });
    });
    vi.stubGlobal("fetch", fetchMock);

    render(<AdminPage isAdministrator onBack={() => undefined} />);
    await waitFor(() => expect(screen.getByRole("heading", { name: "Panel de control" })).toBeInTheDocument());
    expect(screen.queryByRole("button", { name: "Configuración" })).not.toBeInTheDocument();
    expect(screen.getByText("Órdenes abiertas")).toBeInTheDocument();
    expect(screen.getByText("Actividad por sucursal")).toBeInTheDocument();
    expect(screen.getByRole("img", { name: /Caseros: 4 órdenes abiertas/ })).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Empleados" }));
    expect(screen.getByRole("heading", { name: "Alta de empleado y acceso" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Abrir ficha de Empleado Prueba" }));
    expect(screen.getByRole("heading", { name: "Ficha del empleado: Empleado Prueba" })).toBeInTheDocument();
    expect(screen.getByRole("region", { name: "Ficha de Empleado Prueba" })).toHaveTextContent("LEG-1");
    fireEvent.click(screen.getByRole("button", { name: "Cerrar ficha" }));
    expect(screen.queryByRole("heading", { name: "Ficha del empleado: Empleado Prueba" })).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Dispositivos" }));
    expect(screen.getByRole("heading", { name: "Vincular una terminal" })).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Puestos" }));
    expect(screen.getByRole("heading", { name: "Crear puesto laboral" })).toBeInTheDocument();
    expect(screen.getByText("Recepción", { selector: "strong" })).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledTimes(8);
  });

  it.each([true, false])("muestra la acción según el permiso de administrador (%s)", async (isAdministrator) => {
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.endsWith("/unlock")) return new Response(null, { status: 204 });
      const payload = url.endsWith("/admin/employees") ? [
        { employeeId: "emp-1", personId: "person-1", userId: "user-1", name: "Ana Pérez", employeeCode: "LEG-1", status: "ACTIVO" }
      ] : [];
      return Response.json(payload);
    });
    const confirm = vi.fn().mockReturnValueOnce(false).mockReturnValueOnce(true);
    vi.stubGlobal("fetch", fetchMock);
    vi.stubGlobal("confirm", confirm);
    render(<AdminPage isAdministrator={isAdministrator} onBack={() => undefined} />);

    fireEvent.click(screen.getByRole("button", { name: "Empleados" }));
    fireEvent.click(await screen.findByRole("button", { name: "Abrir ficha de Ana Pérez" }));
    const ficha = within(screen.getByRole("region", { name: "Ficha de Ana Pérez" }));
    if (!isAdministrator) {
      expect(ficha.queryByRole("button", { name: "Desbloquear cuenta" })).not.toBeInTheDocument();
      expect(confirm).not.toHaveBeenCalled();
      return;
    }

    const unlock = ficha.getByRole("button", { name: "Desbloquear cuenta" });
    expect(ficha.getByRole("button", { name: "Restablecer credencial" })).toBeInTheDocument();
    fireEvent.click(unlock);
    expect(confirm).toHaveBeenCalledWith(expect.stringContaining("¿Desbloquear la cuenta de Ana Pérez?"));
    expect(fetchMock).not.toHaveBeenCalledWith(expect.stringContaining("/unlock"), expect.anything());

    fireEvent.click(unlock);
    expect(await screen.findByRole("status")).toHaveTextContent("Cuenta de Ana Pérez desbloqueada");
    expect(fetchMock).toHaveBeenCalledWith("/api/v1/admin/employees/emp-1/unlock",
      expect.objectContaining({ method: "POST" }));
    expect(fetchMock).not.toHaveBeenCalledWith(expect.stringContaining("/reset-credential"), expect.anything());
  });

  it.each([true, false])("muestra la ficha y aplica los permisos de terminal (%s)", async (isAdministrator) => {
    let revoked = false;
    const registeredAt = "2026-12-01T13:00:00Z";
    const lastSeenAt = "2026-12-09T16:15:00Z";
    const device = { id: "terminal-1", name: "Notebook Taller", assignedEmployeeId: "persona", assignedEmployeeName: "Luis Gómez", platform: "WEB", confidence: "CONFIABLE",
      employeeName: "Ana Pérez", branchId: "branch-1", branchName: "Caseros", branchCode: "CASEROS",
      workstationCode: "TALLER_TECNICO", registeredAt, lastSeenAt };
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.endsWith("/admin/branches")) {
        return Response.json([{ id: "branch-1", code: "CASEROS", name: "Caseros", status: "ACTIVO" }]);
      }
      if (url.endsWith("/admin/devices")) return Response.json([{ ...device, revoked }]);
      if (url.endsWith("/admin/device-pairings")) {
        return Response.json({ code: "REEMPLAZO123", expiresAt: "2026-12-09T17:00:00Z" }, { status: 201 });
      }
      if (url.endsWith("/revoke") || url.endsWith("/reactivate")) {
        revoked = url.endsWith("/revoke");
        return new Response(null, { status: 204 });
      }
      return Response.json([]);
    });
    const confirm = vi.fn().mockReturnValueOnce(false).mockReturnValue(true);
    vi.stubGlobal("fetch", fetchMock);
    vi.stubGlobal("confirm", confirm);
    render(<AdminPage isAdministrator={isAdministrator} onBack={() => undefined} />);

    fireEvent.click(screen.getByRole("button", { name: "Dispositivos" }));
    fireEvent.click(await screen.findByRole("button", { name: "Abrir ficha de Notebook Taller" }));
    const getFicha = () => within(screen.getByRole("region", { name: "Ficha de Notebook Taller" }));
    expect(screen.getAllByText("Luis Gómez")).toHaveLength(2);
    const ficha = getFicha();
    for (const value of ["WEB", "Caseros · CASEROS", "Taller técnico", "Ana Pérez", "CONFIABLE",
      new Date(registeredAt).toLocaleString("es-AR"), new Date(lastSeenAt).toLocaleString("es-AR")]) {
      expect(ficha.getByText(value)).toBeInTheDocument();
    }
    if (!isAdministrator) {
      expect(ficha.queryByRole("button", { name: /Revocar|Reactivar|Generar código/ })).not.toBeInTheDocument();
      return;
    }

    const revoke = ficha.getByRole("button", { name: "Revocar dispositivo" });
    fireEvent.click(revoke);
    expect(confirm).toHaveBeenCalledWith(expect.stringContaining("Se cerrarán las sesiones"));
    expect(fetchMock).not.toHaveBeenCalledWith(expect.stringContaining("/revoke"), expect.anything());

    fireEvent.click(revoke);
    await screen.findByRole("button", { name: "Reactivar dispositivo" });
    expect(getFicha().getByText("REVOCADO")).toBeInTheDocument();
    expect(screen.getByRole("status")).toHaveTextContent("Dispositivo revocado");
    expect(fetchMock).toHaveBeenCalledWith("/api/v1/admin/devices/terminal-1/revoke",
      expect.objectContaining({ method: "POST" }));

    fireEvent.click(getFicha().getByRole("button", { name: "Generar código de reemplazo" }));
    expect(await screen.findByText("REEMPLAZO123")).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith("/api/v1/admin/device-pairings", expect.objectContaining({
      method: "POST", body: JSON.stringify({ branchId: "branch-1", workstationCode: "TALLER_TECNICO" })
    }));
    const reactivate = await screen.findByRole("button", { name: "Reactivar dispositivo" });
    await waitFor(() => expect(reactivate).toBeEnabled());

    fireEvent.click(reactivate);
    await screen.findByRole("button", { name: "Revocar dispositivo" });
    expect(screen.getByRole("status")).toHaveTextContent("Dispositivo reactivado");
    expect(fetchMock).toHaveBeenCalledWith("/api/v1/admin/devices/terminal-1/reactivate",
      expect.objectContaining({ method: "POST" }));
    fireEvent.click(getFicha().getByRole("button", { name: "Cerrar ficha" }));
    expect(screen.queryByRole("region", { name: "Ficha de Notebook Taller" })).not.toBeInTheDocument();
  });
});

it("cambia y quita el titular de un celular desde Terminales registradas", async () => {
  const cambios: unknown[] = [];
  const empleados = [
    { employeeId: "a", name: "Ana", employeeCode: "L1", status: "ACTIVO", branchId: "caseros" },
    { employeeId: "b", name: "Pablo", employeeCode: "L2", status: "ACTIVO", branchId: "caseros" },
    { employeeId: "c", name: "Otra sucursal", status: "ACTIVO", branchId: "otra" },
    { employeeId: "d", name: "Baja", status: "INACTIVO", branchId: "caseros" }
  ];
  vi.stubGlobal("fetch", vi.fn(async (url: string, init: RequestInit) => {
    if (url.endsWith("/admin/devices")) return Response.json([{ id: "moto", name: "motorola moto g42",
      branchId: "caseros", assignedEmployeeId: "a", assignedEmployeeName: "Ana", employeeName: "Ana" }]);
    if (url.endsWith("/admin/employees")) return Response.json(empleados);
    if (url.endsWith("/rrhh/equipo")) {
      const payload = JSON.parse(String(init.body));
      cambios.push(payload);
      return payload.empleadoId ? Response.json({ empleadoId: "b", nombres: "Pablo", apellidos: "Pérez", equipo: { terminalId: "moto" } })
        : new Response(null, { status: 204 });
    }
    return Response.json([]);
  }));
  render(<AdminPage isAdministrator sections={["devices"]} onBack={vi.fn()} />);
  const selector = await screen.findByLabelText("Empleado asignado a motorola moto g42");
  expect(selector).toHaveValue("a");
  expect(within(selector).getAllByRole("option")).toHaveLength(3);
  fireEvent.change(selector, { target: { value: "b" } });
  await waitFor(() => expect(selector).toHaveValue("b"));
  fireEvent.change(selector, { target: { value: "" } });
  await waitFor(() => expect(selector).toHaveValue(""));
  expect(cambios).toEqual([
    { sucursalId: "caseros", empleadoId: "b", titularAnteriorId: "a", terminalId: "moto" },
    { sucursalId: "caseros", empleadoId: null, titularAnteriorId: "b", terminalId: "moto" }
  ]);
});
