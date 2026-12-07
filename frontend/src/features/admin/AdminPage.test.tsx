import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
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

    render(<AdminPage onBack={() => undefined} />);
    await waitFor(() => expect(screen.getByRole("heading", { name: "Panel de control" })).toBeInTheDocument());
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
});
