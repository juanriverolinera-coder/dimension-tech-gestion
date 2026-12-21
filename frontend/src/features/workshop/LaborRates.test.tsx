import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { LaborBudget, LaborRates } from "./LaborRates";

afterEach(() => { cleanup(); vi.unstubAllGlobals(); });

function setup(view: React.ReactNode) {
  const writes: {url: string; body: unknown}[] = [];
  const lists = ["PARTICULAR", "TALLER_LOCAL"].map((code, i) => ({
    id: code, code, name: i ? "Taller/Local" : "Particular", defaultTariff: !!i,
    currentVersion: {id: "v" + i, currency: "ARS", details: [
      {id: "d" + i, workCode: "MOD", description: "Cambio de módulo", amount: i ? 150 : 200, active: true},
      {id: "x" + i, workCode: "MOD2", description: "Módulo discontinuado", amount: 12, active: false}
    ]}
  }));
  vi.stubGlobal("fetch", vi.fn(async (url: string, init: RequestInit) => {
    if (init.method === "PUT" || init.method === "POST") {
      writes.push({url, body: JSON.parse(String(init.body))});
      if (url.includes("budgets")) return Response.json({number: "P-OT-1", version: 2});
      return Response.json(lists);
    }
    return Response.json(lists);
  }));
  render(<QueryClientProvider client={new QueryClient()}>{view}</QueryClientProvider>);
  return writes;
}
const change = (label: string, value: string) => fireEvent.change(screen.getByLabelText(label), {target: {value}});

it("guarda importes diferenciados para un trabajo nuevo en Administración", async () => {
  const writes = setup(<LaborRates />);
  fireEvent.click(await screen.findByText("+ Agregar nuevo"));
  change("Código corto", "CAM");
  change("Descripción", "Cambio de cámara");
  change("Particular (ARS)", "180");
  change("Taller / Local (ARS)", "100");
  fireEvent.click(screen.getByText("Guardar servicio"));
  await waitFor(() => expect(writes[0]?.body).toMatchObject([
    {tariffId: "PARTICULAR", amount: "180", workCode: "CAM", active: true},
    {tariffId: "TALLER_LOCAL", amount: "100", workCode: "CAM", active: true}
  ]));
});

it("edita y desactiva únicamente el precio elegido", async () => {
  const writes = setup(<LaborRates />);
  const label = "Particular · Cambio de módulo";
  await screen.findByLabelText(label);
  change(label, "222");
  fireEvent.click(screen.getByLabelText("Activo " + label));
  fireEvent.click(screen.getByLabelText("Guardar " + label));
  await waitFor(() => expect(writes[0]?.body).toMatchObject([
    {tariffId: "PARTICULAR", versionId: "v0", detailId: "d0", amount: "222", active: false}
  ]));
});

it("busca sin tildes, omite inactivos y envía el detalle de la tarifa seleccionada", async () => {
  const writes = setup(<LaborBudget branch="s" order="ot" admin={false} />);
  await screen.findByLabelText("Buscar mano de obra");
  expect(screen.queryByText("+ Agregar nuevo")).toBeNull();
  change("Buscar mano de obra", "MODULO");
  expect(screen.queryByText(/discontinuado/)).toBeNull();
  fireEvent.click(screen.getByRole("button", {name: /Cambio de módulo/}));
  expect(screen.getByLabelText("Precio unitario")).toHaveValue("ARS 150,00");
  change("Tarifa del cliente", "PARTICULAR");
  expect(screen.getByLabelText("Descripción del trabajo")).toHaveValue("Cambio de módulo");
  expect(screen.getByLabelText("Precio unitario")).toHaveValue("ARS 200,00");
  fireEvent.click(screen.getByText("Crear versión de presupuesto"));
  await screen.findByText(/P-OT-1/);
  expect(writes[0]).toMatchObject({url: expect.stringContaining("/orders/ot/budgets/versions/current"),
    body: {tariffId: "PARTICULAR", lines: [{type: "MANO_OBRA", tariffDetailId: "d0", quantity: 1}]}});
});
