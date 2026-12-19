import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { afterEach, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { clearAccessToken, setAccessToken } from "../../api/client";
import { MiLegajoPage, RrhhPage } from "./RrhhPage";

const empleado = {
  empleadoId: "e1", sucursalId: "caseros", nombres: "Lucía", apellidos: "Torres", legajo: "L-01",
  fechaIngreso: "2026-01-01", puesto: "Recepción", estadoLaboral: "ACTIVO",
};
const createdAt = "2026-12-10T10:30:00Z";
const legajo = { empleadoId: "e1", numeroLegajo: "L-01", dniCuil: "30123456", fechaIngreso: "2026-01-01",
  puesto: "Recepción", estadoLaboral: "ACTIVO", createdAt, updatedAt: createdAt };
const licencia = { id: "licencia-1", estado: "PENDIENTE", tipoLicencia: "VACACIONES",
  fechaInicio: "2026-12-12", fechaFin: "2026-12-13", diasTotales: 2, createdAt };
const adjunto = { id: "doc", tipoDocumento: "CONTRATO", nombreArchivo: "contrato.pdf", createdAt };
const ficha = { empleado, legajo, historial: [], licencias: [licencia], adjuntos: [adjunto] };

const click = (name: string) => fireEvent.click(screen.getByRole("button", { name }));
const field = (name: string, value: string) => fireEvent.change(screen.getByLabelText(name), { target: { value } });

afterEach(() => {
  cleanup();
  clearAccessToken();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

it("abre la ficha al seleccionar y gestiona legajo, historial, licencias y adjuntos", async () => {
  const confirm = vi.spyOn(window, "confirm").mockReturnValueOnce(false).mockReturnValue(true);
  const fetchMock = vi.fn(async (url: string, init: RequestInit) => {
    expect(new Headers(init.headers).get("Authorization")).toBe("Bearer rrhh-token");
    switch (url.replace("/api/v1", "")) {
      case "/admin/branches": return Response.json([{ id: "caseros", code: "CASEROS", name: "Caseros", status: "ACTIVO" }]);
      case "/rrhh/empleados?sucursalId=caseros": return Response.json([empleado, {
        ...empleado, empleadoId: "e2", nombres: "Pablo", apellidos: "Gil", puesto: "Taller", legajo: "L-02",
      }]);
      case "/rrhh/empleados/e1": return Response.json(ficha);
      case "/rrhh/empleados/e1/ficha-base": {
        expect(init.method).toBe("PUT");
        const datos = JSON.parse(String(init.body));
        expect(datos).toMatchObject({ nombreCompleto: "Lucía Torres", cuil: "27301234561", banco: "Banco de prueba" });
        return Response.json(datos);
      }
      case "/rrhh/empleados/e1/adjuntos?tipoDocumento=OTRO&carpeta=DESARROLLO&claseDocumental=Recibo+de+sueldo&fechaDocumento=2026-11-30":
        expect(((init.body as FormData).get("archivo") as File).name).toBe("recibo.pdf");
        return Response.json({ ...adjunto, id: "recibo", nombreArchivo: "recibo.pdf",
          carpeta: "DESARROLLO", claseDocumental: "Recibo de sueldo", fechaDocumento: "2026-11-30" });
      case "/rrhh/empleados/e1/legajo": {
        expect(init.method).toBe("PUT");
        const datos = JSON.parse(String(init.body));
        if (datos.numeroLegajo === "DUP") return Response.json({ message: "Ya existe ese número de legajo" }, { status: 409 });
        expect(datos).toMatchObject({ numeroLegajo: "L-03", direccion: "Av. San Martín 123" });
        return Response.json({ ...legajo, ...datos, updatedAt: "2026-12-10T11:00:00Z" });
      }
      case "/rrhh/empleados/e1/historial":
        expect(init.method).toBe("POST");
        return Response.json({ id: "evento", ...JSON.parse(String(init.body)), createdAt });
      case "/rrhh/empleados/e1/licencias":
        return Response.json({ ...licencia, id: "nueva", ...JSON.parse(String(init.body)) });
      case "/rrhh/licencias/licencia-1/estado":
        expect(init.method).toBe("PATCH");
        expect(JSON.parse(String(init.body))).toEqual({ estado: "APROBADA" });
        return Response.json({ ...licencia, estado: "APROBADA" });
      case "/rrhh/licencias/nueva/estado":
        expect(JSON.parse(String(init.body))).toEqual({ estado: "RECHAZADA" });
        return Response.json({ ...licencia, id: "nueva", tipoLicencia: "PERSONAL", estado: "RECHAZADA" });
      case "/rrhh/empleados/e1/adjuntos?tipoDocumento=CONTRATO&observacion=Original":
        expect(init.body).toBeInstanceOf(FormData);
        expect(((init.body as FormData).get("archivo") as File).name).toBe("alta.pdf");
        expect(new Headers(init.headers).has("Content-Type")).toBe(false);
        return Response.json({ ...adjunto, id: "nuevo-doc", nombreArchivo: "alta.pdf" });
      case "/rrhh/adjuntos/nuevo-doc":
        expect(init.method).toBe("DELETE");
        return new Response(null, { status: 204 });
      default: return Response.json({ message: url }, { status: 404 });
    }
  });
  setAccessToken("rrhh-token");
  vi.stubGlobal("fetch", fetchMock);
  render(<RrhhPage onBack={vi.fn()} />);
  await screen.findByRole("button", { name: /Lucía Torres/ });
  field("Buscar por nombre, puesto o legajo", "lucia");
  expect(screen.queryByRole("button", { name: /Pablo Gil/ })).not.toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: /Lucía Torres.*Activo/ }));
  expect(await screen.findByRole("heading", { name: "Ficha Laboral" })).toBeInTheDocument();
  field("Dirección", "Av. San Martín 123");
  field("Número de legajo", "DUP");
  click("Guardar legajo");
  expect(await screen.findByRole("alert")).toHaveTextContent("Ya existe ese número de legajo");
  expect(screen.getByLabelText("Dirección")).toHaveValue("Av. San Martín 123");
  field("Número de legajo", "L-03");
  click("Guardar legajo");
  expect(await screen.findByText("Legajo guardado.")).toBeInTheDocument();

  click("Ficha Base");
  expect(screen.getByLabelText("Nombre completo")).toHaveValue("Lucía Torres");
  field("CUIL", "27301234561");
  field("Banco", "Banco de prueba");
  click("Guardar ficha base");
  expect(await screen.findByText("Ficha base guardada.")).toBeInTheDocument();

  click("Historial Laboral");
  field("Título", "Cambio de jornada");
  field("Fecha del evento", "2026-12-10");
  click("Agregar evento");
  expect(await screen.findByText("Cambio de jornada")).toBeInTheDocument();

  click("Licencias y Ausencias");
  click("Aprobar");
  expect(await screen.findByText("Licencia aprobada.")).toBeInTheDocument();
  field("Tipo de licencia", "PERSONAL");
  field("Fecha de inicio", "2026-12-12");
  field("Fecha de fin", "2026-12-11");
  click("Agregar licencia");
  expect(await screen.findByRole("alert")).toHaveTextContent("fecha de fin");
  field("Fecha de fin", "2026-12-13");
  click("Agregar licencia");
  expect(await screen.findByText("Licencia registrada.")).toBeInTheDocument();
  click("Rechazar");
  expect(screen.getByRole("button", { name: "Rechazar" })).toBeInTheDocument();
  click("Rechazar");
  expect(await screen.findByText("Licencia rechazada.")).toBeInTheDocument();

  click("Documentación Adjunta");
  field("Tipo de documento", "CONTRATO");
  field("Observación", "Original");
  fireEvent.change(screen.getByLabelText(/Archivo PDF/), { target: { files: [new File(["%PDF"], "alta.pdf")] } });
  fireEvent.submit(screen.getByRole("button", { name: "Subir adjunto" }).closest("form")!);
  expect(await screen.findByText("alta.pdf")).toBeInTheDocument();
  click("Eliminar alta.pdf");
  expect(await screen.findByText("Adjunto eliminado.")).toBeInTheDocument();
  expect(screen.queryByText("alta.pdf")).not.toBeInTheDocument();
  expect(confirm).toHaveBeenCalledTimes(3);
  click("Desarrollo Laboral");
  field("Fecha del documento", "2026-11-30");
  fireEvent.change(screen.getByLabelText(/Archivo PDF/), { target: { files: [new File(["%PDF"], "recibo.pdf")] } });
  fireEvent.submit(screen.getByRole("button", { name: "Subir adjunto" }).closest("form")!);
  expect(await screen.findByText("recibo.pdf")).toBeInTheDocument();
  expect(screen.getByText("Recibo de sueldo · 30/11/2026")).toBeInTheDocument();
  expect(screen.queryByText("contrato.pdf")).not.toBeInTheDocument();

});

it("muestra Mi Legajo sin acciones de escritura y descarga con la sesión A2", async () => {
  const fetchMock = vi.fn(async (url: string, init: RequestInit) => {
    expect(new Headers(init.headers).get("Authorization")).toBe("Bearer rrhh-token");
    expect(init.credentials).toBe("same-origin");
    if (url.endsWith("/mi-ficha")) return Response.json(ficha);
    expect(url).toMatch(/\/rrhh\/adjuntos\/doc\/descargar$/);
    return new Response("%PDF", { headers: { "Content-Type": "application/pdf" } });
  });
  const crearUrl = vi.fn(() => "blob:contrato");
  class TestURL extends URL {
    static createObjectURL = crearUrl;
    static revokeObjectURL = vi.fn();
  }
  vi.stubGlobal("URL", TestURL);
  const descargar = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(function (this: HTMLAnchorElement) {
    expect(this.download).toBe("contrato.pdf");
  });
  vi.stubGlobal("fetch", fetchMock);
  setAccessToken("rrhh-token");
  const { container } = render(<MiLegajoPage onBack={vi.fn()} />);
  expect(await screen.findByText("30123456")).toBeInTheDocument();
  click("Historial Laboral");
  click("Licencias y Ausencias");
  expect(screen.getByText(/2 días · Pendiente/)).toBeInTheDocument();
  click("Documentación Adjunta");
  click("Descargar contrato.pdf");
  expect(await screen.findByText("Descarga iniciada.")).toBeInTheDocument();
  expect(descargar).toHaveBeenCalledOnce();
  expect(crearUrl).toHaveBeenCalledOnce();
  for (const nombre of ["Datos de Legajo", "Historial Laboral", "Licencias y Ausencias", "Documentación Adjunta"]) {
    click(nombre);
    expect(within(container).queryByRole("button", { name: /guardar|agregar|eliminar|editar|subir|aprobar|rechazar/i }))
      .not.toBeInTheDocument();
  }
  expect(fetchMock).toHaveBeenCalledTimes(2);
});

it("explica que falta el legajo sin intentar cargar otros empleados", async () => {
  const fetchMock = vi.fn().mockResolvedValue(Response.json({ ...ficha, legajo: null }));
  vi.stubGlobal("fetch", fetchMock);
  render(<MiLegajoPage onBack={vi.fn()} />);
  expect(await screen.findByText("Administración todavía no cargó el legajo laboral.")).toBeInTheDocument();
  expect(fetchMock).toHaveBeenCalledOnce();
});

const notebook = { id: "d1", name: "Notebook Taller", branchId: "caseros", workstationCode: "TALLER_TECNICO", deviceType: "NOTEBOOK" };

it("da de alta un empleado desde Personal y abre la ficha creada", async () => {
  const fetchMock = vi.fn(async (url: string, init: RequestInit) => {
    if (url.endsWith("/admin/devices")) return Response.json([notebook,
      { ...notebook, id: "d2", name: "Otra sucursal", branchId: "otra" },
      { ...notebook, id: "d3", name: "Revocada", revoked: true },
      { ...notebook, id: "d4", name: "Ocupada", assignedEmployeeId: "e2" }]);
    if (url.endsWith("/admin/positions?incluirSinPerfil=true")) return Response.json([
      { id: "p1", name: "Limpieza", roleCode: null },
      { id: "p2", name: "Taller", roleCode: "TALLER_TECNICO" },
    ]);
    if (url.endsWith("/employees") && init.method === "POST") {
      expect(JSON.parse(String(init.body))).toMatchObject({ nombres: "Lucía", apellidos: "Torres",
        dni: "30123456", sucursalId: "caseros", equipo: { terminalId: "d1" }, puestoId: "p1", requiereAcceso: false, puestosAdicionales: ["p2"], fichaBase: { cuil: "27301234561", email: null } });
      return Response.json({ employeeId: "e1" });
    }
    if (url.endsWith("/rrhh/empleados/e1")) return Response.json({ ...ficha, historial: [], adjuntos: [], legajo: null });
    if (url.includes("/rrhh/empleados?")) return Response.json([empleado]);
    return Response.json({}, { status: 404 });
  });
  vi.stubGlobal("fetch", fetchMock);
  render(<RrhhPage permiteAlta sucursalAsignada="caseros" onBack={vi.fn()} />);
  click("+ Nuevo empleado");
  await screen.findByRole("option", { name: /Limpieza/ });
  field("Nombres", "Lucía");
  field("Apellidos", "Torres");
  field("DNI", "30123456");
  field("CUIL", "27301234561");
  field("Puesto principal", "p1");
  fireEvent.click(screen.getByRole("checkbox", { name: "Taller" }));
  expect(screen.getByRole("checkbox", { name: /Requiere acceso al sistema/ })).not.toBeChecked();
  await screen.findByRole("option", { name: "Notebook Taller · Notebook · Taller técnico" });
  expect(screen.queryByRole("option", { name: /Otra sucursal|Revocada|Ocupada/ })).toBeNull();
  field("Equipo vinculado", "d1");
  click("Dar de alta empleado");
  expect(await screen.findByRole("heading", { name: "Ficha Laboral" })).toBeInTheDocument();
  expect(screen.getByText("Lucía Torres · L-01")).toBeInTheDocument();
});


it("edita un empleado desde la única ficha y actualiza su nombre en el listado", async () => {
  vi.spyOn(window, "confirm").mockReturnValue(true);
  let enviados: unknown;
  let rechazar = true;
  vi.stubGlobal("fetch", vi.fn(async (url: string, init: RequestInit) => {
    const titular = { ...empleado, equipo: { terminalId: "d1", nombre: notebook.name, tipo: "NOTEBOOK", puestoFisico: notebook.workstationCode } };
    if (url.endsWith("/admin/devices")) return Response.json([{ ...notebook, assignedEmployeeId: "e1" }]);
    if (url.includes("/rrhh/empleados?")) return Response.json([titular]);
    if (url.endsWith("/admin/positions?incluirSinPerfil=true")) return Response.json([
      { id: "p1", name: "Recepción", roleCode: "RECEPCION" },
      { id: "p2", name: "Taller", roleCode: "TALLER_TECNICO" },
    ]);
    if (url.endsWith("/rrhh/empleados/e1") && init.method === "PUT") {
      const datos = JSON.parse(String(init.body));
      enviados = datos;
      if (rechazar) {
        rechazar = false;
        return Response.json({ message: "El puesto ya no está activo" }, { status: 409 });
      }
      return Response.json({ ...ficha, empleado: { ...empleado, nombres: datos.nombres }, puestoId: "p1",
        fichaBase: { dni: datos.dni }, requiereAcceso: datos.requiereAcceso,
        credencial: { email: datos.email, temporaryCredential: "clave-temporal-prueba" } });
    }
    return Response.json({ ...ficha, empleado: titular, puestoId: "p1", fichaBase: { dni: "30123456" } });
  }));
  render(<QueryClientProvider client={new QueryClient()}>
    <RrhhPage sucursalAsignada="caseros" permiteAlta onBack={vi.fn()} />
  </QueryClientProvider>);
  fireEvent.click(await screen.findByRole("button", { name: "Ver / Editar ficha" }));
  const editor = within(await screen.findByRole("form", { name: "Editar datos del empleado" }));
  await waitFor(() => expect(editor.getByLabelText("Puesto principal")).toBeEnabled());
  expect(editor.getByLabelText("Equipo vinculado")).toHaveValue("d1");
  fireEvent.change(editor.getByLabelText("Equipo vinculado"), { target: { value: "" } });
  expect(editor.getByLabelText("Puesto principal")).toHaveValue("p1");
  fireEvent.change(editor.getByLabelText("Puesto principal"), { target: { value: "p2" } });
  fireEvent.change(editor.getByLabelText("Nombres"), { target: { value: "Luciana" } });
  fireEvent.click(editor.getByRole("checkbox", { name: /Requiere acceso al sistema/ }));
  fireEvent.change(editor.getByLabelText("Correo electrónico"), { target: { value: "luciana@example.invalid" } });
  fireEvent.click(editor.getByRole("button", { name: "Guardar datos del empleado" }));
  expect(await editor.findByRole("alert")).toHaveTextContent("El puesto ya no está activo");
  expect(editor.getByLabelText("Nombres")).toHaveValue("Luciana");
  expect(editor.getByText("Perfil de permisos: TALLER_TECNICO")).toBeInTheDocument();
  fireEvent.click(editor.getByRole("button", { name: "Guardar datos del empleado" }));
  expect(await screen.findByText("Datos del empleado actualizados.")).toBeInTheDocument();
  expect(enviados).toHaveProperty("equipo", {});
  expect(enviados).toMatchObject({ nombres: "Luciana", apellidos: "Torres", dni: "30123456", puestoId: "p2", requiereAcceso: true });
  expect(screen.getByText("clave-temporal-prueba")).toBeInTheDocument();
  expect(screen.getByRole("button", { name: /Luciana Torres/ })).toBeInTheDocument();
});

it("genera el código en el alta y guarda la referencia sin enviar el código en la ficha", async () => {
  let body: unknown;
  vi.stubGlobal("fetch", vi.fn(async (url: string, init: RequestInit) => {
    if (url.includes("/admin/positions")) return Response.json([{ id: "p", name: "Taller", roleCode: "TALLER_TECNICO" }]);
    if (url.endsWith("/admin/device-pairings")) {
      expect(JSON.parse(String(init.body))).toMatchObject({ branchId: "caseros", deviceType: "NOTEBOOK", workstationCode: "TALLER_TECNICO" });
      return Response.json({ pairingId: "pair", code: "TEMP-123", expiresAt: createdAt });
    }
    if (url.endsWith("/employees")) {
      body = JSON.parse(String(init.body));
      return Response.json({ employeeId: "e1" });
    }
    if (url.endsWith("/rrhh/empleados/e1")) return Response.json(ficha);
    return Response.json([]);
  }));
  render(<RrhhPage permiteAlta sucursalAsignada="caseros" onBack={vi.fn()} />);
  click("+ Nuevo empleado");
  await screen.findByRole("option", { name: "Taller" });
  field("Nombres", "Ana");
  field("Apellidos", "Pérez");
  field("DNI", "32123456");
  field("Puesto principal", "p");
  field("Correo electrónico", "ana@example.com");
  field("Tipo de equipo nuevo", "NOTEBOOK");
  field("Puesto físico del equipo nuevo", "TALLER_TECNICO");
  click("+ Asignar / Generar código para equipo nuevo");
  expect(await screen.findByText("TEMP-123")).toBeInTheDocument();
  expect(screen.getByLabelText("Nombres")).toHaveValue("Ana");
  click("Dar de alta empleado");
  await waitFor(() => expect(body).toMatchObject({ equipo: { vinculacionId: "pair" } }));
  expect(JSON.stringify(body)).not.toContain("TEMP-123");
});

it("asigna al abrir la ficha existente y genera un código desde Gestión de acceso", async () => {
  const cambios: unknown[] = [];
  let titular: string | null = null;
  vi.stubGlobal("fetch", vi.fn(async (url: string, init: RequestInit) => {
    if (url.includes("/rrhh/empleados?")) return Response.json([empleado]);
    if (url.endsWith("/rrhh/empleados/e1")) return Response.json(ficha);
    if (url.endsWith("/admin/employees")) return Response.json([{
      employeeId: "e1", name: "Lucía Torres", branchId: "caseros", status: "ACTIVO", employeeCode: "L-01"
    }]);
    if (url.endsWith("/admin/devices")) return Response.json([{ ...notebook, assignedEmployeeId: titular }]);
    if (url.endsWith("/admin/device-pairings")) return Response.json({ pairingId: "pair", code: "TEMPORAL", expiresAt: createdAt });
    if (url.endsWith("/rrhh/equipo") && init.method === "PUT") {
      const cambio = JSON.parse(String(init.body));
      cambios.push(cambio);
      titular = cambio.terminalId ? "e1" : null;
      return Response.json({ ...empleado, equipo: { terminalId: cambio.terminalId, nombre: titular ? notebook.name : null,
        tipo: titular ? "NOTEBOOK" : "CELULAR", pendiente: !titular, puestoFisico: "TALLER_TECNICO" } });
    }
    return Response.json([]);
  }));
  render(<RrhhPage sucursalAsignada="caseros" permiteAlta onBack={vi.fn()} />);
  fireEvent.click(await screen.findByRole("button", { name: /Lucía Torres/ }));
  await screen.findByRole("option", { name: /Notebook Taller/ });
  const selector = screen.getByLabelText("Equipo vinculado");
  fireEvent.change(selector, { target: { value: "d1" } });
  await waitFor(() => expect(selector).toHaveValue("d1"));
  expect(cambios[0]).toMatchObject({ empleadoId: "e1", sucursalId: "caseros", terminalId: "d1" });
  expect(screen.getByRole("button", { name: /Lucía Torres/ })).toHaveTextContent("Notebook Taller");
  fireEvent.click(screen.getByText("Cuenta de acceso"));
  const gestion = within(await screen.findByRole("region", { name: "Ficha de Lucía Torres" }));
  expect(gestion.getByLabelText("Equipo vinculado")).toHaveValue("d1");
  const tabla = within(screen.getByRole("columnheader", { name: "Terminal / Equipo asignado" }).closest("table")!);
  fireEvent.click(tabla.getByText("Vincular equipo nuevo"));
  fireEvent.click(tabla.getByRole("button", { name: /Generar código para equipo nuevo/ }));
  expect(await tabla.findByText("TEMPORAL")).toBeInTheDocument();
  expect(cambios[1]).toMatchObject({ empleadoId: "e1", vinculacionId: "pair" });
  expect(selector).toHaveValue("pendiente");
});
