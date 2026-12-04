import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { AdministrationPage } from "./AdministrationPage";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

describe("administración central", () => {
  it("carga sucursales, empleados, puestos y dispositivos desde la API", async () => {
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(new Response(JSON.stringify([{
        id: "branch-1", code: "CAS", name: "Sucursal Caseros", address: "Av. San Martín",
        city: "Caseros", province: "Buenos Aires", status: "ACTIVO", employeeCount: 3, deviceCount: 2
      }]), { status: 200, headers: { "Content-Type": "application/json" } }))
      .mockResolvedValueOnce(new Response(JSON.stringify([{
        employeeId: "employee-1", personId: "person-1", userId: "user-1",
        name: "Técnico de prueba", email: "tecnico@example.test", employeeCode: "DT-001",
        status: "ACTIVO", branchId: "branch-1", branchName: "Sucursal Caseros",
        positionId: "position-1", positionName: "Técnico de celulares",
        roleId: "role-1", roleName: "Perfil taller", roleCode: "TALLER_TECNICO"
      }]), { status: 200, headers: { "Content-Type": "application/json" } }))
      .mockResolvedValueOnce(new Response(JSON.stringify([{
        id: "role-1", code: "TALLER_TECNICO", name: "Perfil taller"
      }]), { status: 200, headers: { "Content-Type": "application/json" } }))
      .mockResolvedValueOnce(new Response(JSON.stringify([{
        id: "position-1", areaId: "area-1", areaName: "Taller", name: "Técnico de celulares",
        roleId: "role-1", roleName: "Perfil taller", roleCode: "TALLER_TECNICO"
      }]), { status: 200, headers: { "Content-Type": "application/json" } }))
      .mockResolvedValueOnce(new Response(JSON.stringify([{
        id: "area-1", name: "Taller"
      }]), { status: 200, headers: { "Content-Type": "application/json" } }))
      .mockResolvedValueOnce(new Response(JSON.stringify([{
        id: "org-1", name: "Dimensión Tech"
      }]), { status: 200, headers: { "Content-Type": "application/json" } }))
      .mockResolvedValueOnce(new Response(JSON.stringify([]), {
        status: 200, headers: { "Content-Type": "application/json" }
      }))
      .mockResolvedValueOnce(new Response(JSON.stringify([{
        branchId: "branch-1", branchName: "Sucursal Caseros", openOrders: 4,
        overdueOrders: 1, salesToday: 6, openCashSessions: 1, lowStockProducts: 2
      }]), { status: 200, headers: { "Content-Type": "application/json" } }));
    vi.stubGlobal("fetch", fetchMock);

    render(<AdministrationPage onBack={() => undefined} />);
    expect((await screen.findAllByText("Sucursal Caseros")).length).toBeGreaterThan(0);
    expect(screen.getByText("1 habilitadas")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Empleados y puestos" }));
    const employeeCard = (await screen.findByText("Técnico de prueba")).closest("article");
    expect(employeeCard?.textContent).toContain("Técnico de celulares");
    expect(employeeCard?.textContent).toContain("Perfil taller");

    fireEvent.click(screen.getByRole("button", { name: "Dispositivos" }));
    expect(await screen.findByText(/Todavía no hay dispositivos vinculados/)).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledTimes(8);
  });
});
