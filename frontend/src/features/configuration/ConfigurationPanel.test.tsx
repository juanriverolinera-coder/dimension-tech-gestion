import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { afterEach, expect, it, vi } from "vitest";
import { MercadoPagoSettings } from "../admin/MercadoPagoSettings";
import { AndroidReleaseSettings, ConfigurationPanel } from "./ConfigurationPanel";

afterEach(() => { cleanup(); vi.unstubAllGlobals(); vi.restoreAllMocks(); });

it("muestra el estado inicial y publica el APK firmado con notas y obligatoriedad", async () => {
  const fetchMock = vi.fn()
    .mockResolvedValueOnce(new Response(null, { status: 204 }))
    .mockResolvedValueOnce(new Response(JSON.stringify({
      versionCode: 3, versionName: "0.3.0", notes: "Mejoras de recepción", mandatory: true,
    }), { status: 201, headers: { "Content-Type": "application/json" } }));
  vi.stubGlobal("fetch", fetchMock);
  vi.spyOn(window, "confirm").mockReturnValue(true);
  render(<QueryClientProvider client={new QueryClient()}><AndroidReleaseSettings /></QueryClientProvider>);
  expect(await screen.findByText("Todavía no se publicó una versión.")).toBeInTheDocument();
  fireEvent.change(screen.getByLabelText("Código de versión"), { target: { value: "3" } });
  fireEvent.change(screen.getByLabelText("Nombre de versión"), { target: { value: "0.3.0" } });
  fireEvent.change(screen.getByLabelText("Notas de versión"), { target: { value: "Mejoras de recepción" } });
  fireEvent.click(screen.getByLabelText("Actualización obligatoria"));
  const input = screen.getByLabelText("APK firmado");
  const apk = new File(["bytes"], "firmado.apk");
  fireEvent.change(input, { target: { files: [apk] } });
  fireEvent.submit(input.closest("form")!);
  expect(await screen.findByText("Versión publicada correctamente.")).toBeInTheDocument();
  expect(screen.getByText("0.3.0")).toBeInTheDocument();
  expect(screen.getByText("Mejoras de recepción")).toBeInTheDocument();
  await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2));
  const body = fetchMock.mock.calls[1][1].body as FormData;
  expect(body.get("mandatory")).toBe("true");
  expect(body.get("versionCode")).toBe("3");
  expect((body.get("apk") as File).name).toBe("firmado.apk");
});


it("reúne los cuatro ajustes y muestra los horarios en la pestaña Sucursales", async () => {
  vi.stubGlobal("fetch", vi.fn(async () => Response.json({
    company: { legalName: "Dimensión Tech", cuit: "30712345671" },
    branches: [{ id: "caseros", name: "Caseros", address: "Calle 123", phone: null, hours: "Lunes a viernes" }],
  })));
  render(<QueryClientProvider client={new QueryClient()}><ConfigurationPanel /></QueryClientProvider>);
  expect(await screen.findByLabelText("Razón social")).toHaveValue("Dimensión Tech");
  expect(screen.getByRole("button", { name: "Identidad y Datos Fiscales" })).toHaveAttribute("aria-pressed", "true");
  expect(screen.getByRole("button", { name: "Logos" })).toBeInTheDocument();
  expect(screen.getByRole("button", { name: "App Móvil (Android)" })).toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: "Sucursales" }));
  expect(await screen.findByLabelText("Horarios")).toHaveValue("Lunes a viernes");
  expect(screen.queryByLabelText("Razón social")).toBeNull();
});

it("guarda el comercio y permite crear y editar una sucursal desde Configuración", async () => {
  const company = { legalName: "Empresa anterior", commercialName: "Marca anterior", cuit: "30712345671" };
  const branches: Record<string, unknown>[] = [];
  vi.stubGlobal("fetch", vi.fn(async (url: string, init: RequestInit) => {
    if (url.endsWith("/admin/organizations")) return Response.json([{ id: "org", name: "Dimensión Tech" }]);
    if (url.endsWith("/admin/branches") && init.method === "POST") {
      branches.push({ ...JSON.parse(String(init.body)), id: "caseros", status: "SUSPENDIDO" });
      return Response.json({ id: "caseros" }, { status: 201 });
    }
    if (url.endsWith("/branches/caseros") && init.method === "PUT") {
      Object.assign(branches[0], JSON.parse(String(init.body)));
    } else if (init.method === "PUT") {
      Object.assign(company, JSON.parse(String(init.body)));
      company.cuit = company.cuit.replaceAll("-", "");
    }
    return Response.json({ company, branches });
  }));
  render(<QueryClientProvider client={new QueryClient()}><ConfigurationPanel manageBranches /></QueryClientProvider>);
  const change = (input: HTMLElement, value: string) => fireEvent.change(input, { target: { value } });
  change(await screen.findByLabelText("Razón social"), "Empresa nueva SA");
  change(screen.getByLabelText("CUIT de la empresa"), "30-71234567-1");
  change(screen.getByLabelText("Nombre comercial"), "Marca nueva");
  fireEvent.click(screen.getByRole("button", { name: "Guardar datos del comercio" }));
  expect(await screen.findByText("Datos guardados.")).toBeInTheDocument();
  expect(company).toEqual({ legalName: "Empresa nueva SA", commercialName: "Marca nueva", cuit: "30712345671" });
  expect(screen.getByLabelText("CUIT de la empresa")).toHaveValue("30712345671");

  fireEvent.click(screen.getByRole("button", { name: "Sucursales" }));
  fireEvent.click(await screen.findByRole("button", { name: "+ Nueva sucursal" }));
  const create = within(screen.getByRole("form", { name: "Nueva sucursal" }));
  await create.findByRole("option", { name: "Dimensión Tech" });
  change(create.getByLabelText("Organización"), "org");
  change(create.getByLabelText("Código de sucursal"), "CASEROS");
  change(create.getByLabelText("Nombre de sucursal"), "Caseros");
  change(create.getByLabelText("Dirección"), "Calle 123");
  change(create.getByLabelText("Teléfono"), "1145670123");
  change(create.getByLabelText("Horarios"), "Lunes a viernes");
  fireEvent.click(create.getByRole("button", { name: "Crear sucursal" }));
  expect(await screen.findByText(/Sucursal creada/)).toBeInTheDocument();

  const edit = within(await screen.findByRole("form", { name: "Editar sucursal Caseros" }));
  expect(edit.getByLabelText("Teléfono")).toHaveValue("1145670123");
  change(edit.getByLabelText("Horarios"), "Sábado por la mañana");
  fireEvent.click(edit.getByRole("button", { name: "Guardar sucursal" }));
  expect(await edit.findByText("Datos guardados.")).toBeInTheDocument();
  expect(branches[0]).toMatchObject({ organizationId: "org", address: "Calle 123", hours: "Sábado por la mañana" });
});

it("abre la quinta pestaña y comprueba Mercado Pago sin volver a mostrar credenciales", async () => {
  const request = vi.fn(async (url: string) => {
    if (url.endsWith("/credentials")) return Response.json({ credentialsStored: true, verified: false, enabled: false, environment: "production" });
    if (url.endsWith("/verify")) return Response.json({ credentialsStored: true, verified: true, enabled: false, environment: "production" });
    if (url.endsWith("/enabled")) return Response.json({ credentialsStored: true, verified: true, enabled: true, environment: "production" });
    return Response.json({ credentialsStored: false, verified: false, enabled: false, environment: "production" });
  });
  vi.stubGlobal("fetch", request);
  render(<QueryClientProvider client={new QueryClient()}><ConfigurationPanel initial="integrations"
    branchTools={<MercadoPagoSettings onEnabled={() => undefined} />} /></QueryClientProvider>);
  expect(screen.getByRole("button", { name: /Integraciones/ })).toHaveAttribute("aria-pressed", "true");
  const save = await screen.findByRole("button", { name: "Guardar credenciales de Mercado Pago" });
  await waitFor(() => expect(save).toBeEnabled());
  const token = screen.getByLabelText("Access Token");
  expect(token).toHaveAttribute("type", "password");
  fireEvent.change(screen.getByLabelText("Entorno"), { target: { value: "sandbox" } });
  fireEvent.change(token, { target: { value: "APP_USR-prueba" } });
  expect(screen.getByLabelText("Entorno")).toHaveValue("sandbox");
  fireEvent.change(screen.getByLabelText("Entorno"), { target: { value: "production" } });
  fireEvent.change(token, { target: { value: "APP_USR-acceso-sintetico" } });
  fireEvent.change(screen.getByLabelText("Public Key"), { target: { value: "APP_USR-publica-sintetica" } });
  expect(screen.getByLabelText("Entorno")).toHaveValue("production");
  fireEvent.click(save);
  expect(await screen.findByText("Credenciales guardadas")).toBeInTheDocument();
  expect(token).toHaveValue("");
  expect(screen.getByRole("switch", { name: "Activar Mercado Pago" })).toBeEnabled();
  fireEvent.click(screen.getByRole("button", { name: "Probar conexión con Mercado Pago" }));
  expect(await screen.findByText("Conexión verificada")).toBeInTheDocument();
  fireEvent.click(screen.getByRole("switch", { name: "Activar Mercado Pago" }));
  await waitFor(() => expect(screen.getByRole("switch", { name: "Desactivar Mercado Pago" })).toBeChecked());
  expect(screen.getByText("Activo en producción")).toBeInTheDocument();
});
