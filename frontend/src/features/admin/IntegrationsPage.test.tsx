import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { afterEach, expect, it, vi } from "vitest";
import { IntegrationsPage } from "./IntegrationsPage";

afterEach(() => { cleanup(); vi.unstubAllGlobals(); });

it("consulta un comprobante por número comercial y muestra la caja sin su código interno", async () => {
  const internal = "3eef85fd-267c-4608-a353-8b98406904c1";
  const boxCode = "PRINCIPAL-55d1b170e9334a";
  vi.stubGlobal("fetch", vi.fn(async (url: string) => {
    if (url.includes("arca/configuration")) return Response.json({ ambiente: "HOMOLOGACION" });
    if (url.endsWith("/admin/branches")) return Response.json([{ id: "suc", code: "CAS", name: "Caseros", status: "ACTIVA" }]);
    if (url.includes("/cash/catalog")) return Response.json({ boxes: [
      { id: "b1", code: boxCode, currency: "ARS" }, { id: "b2", code: "CAJA-ABCDEF", currency: "ARS" }
    ] });
    if (url.includes("point-terminals?")) return Response.json({ terminals: [] });
    if (url.includes("reference=V-8ABE310A")) return Response.json([{ id: internal, saleNumber: "V-8ABE310A",
      pointOfSale: 1, voucherNumber: 1, voucherType: "6", environment: "HOMOLOGACION", status: "AUTORIZADO" }]);
    if (url.endsWith(internal)) return Response.json({ fiscalDocumentId: internal, pointOfSale: 1,
      voucherNumber: 1, status: "AUTORIZADO" });
    return Response.json([]);
  }));
  render(<QueryClientProvider client={new QueryClient()}><IntegrationsPage /></QueryClientProvider>);
  const box = await screen.findByLabelText("Caja de la sucursal");
  expect(await within(box).findByRole("option", { name: "Caja 1 (Principal) · ARS" })).toBeInTheDocument();
  expect(within(box).getByRole("option", { name: "Caja 2 · ARS" })).toBeInTheDocument();
  expect(screen.getByLabelText("Comprobantes recientes")).toBeInTheDocument();
  expect(screen.queryByText(/Datos del comprobante .*JSON/)).not.toBeInTheDocument();
  expect(screen.queryByText(/Catálogo no disponible/)).not.toBeInTheDocument();
  expect(vi.mocked(fetch).mock.calls.some(([url]) => /arca\/(catalogs|fiscal-configurations)/.test(String(url)))).toBe(false);
  const reference = screen.getByLabelText("Número de venta, comprobante o CAE");
  fireEvent.change(reference, { target: { value: "V-8ABE310A" } });
  fireEvent.click(screen.getByRole("button", { name: "Buscar comprobantes" }));
  expect(await screen.findByRole("option", { name: /V-8ABE310A.*00001-00000001/ })).toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: "Consultar resultado" }));
  expect(await screen.findByText("00001-00000001")).toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: "Recuperar estado en ARCA" }));
  expect(await screen.findByText("Recuperación consultada en ARCA.")).toBeInTheDocument();
  expect(fetch).toHaveBeenCalledWith(expect.stringContaining(`/arca/fiscal-issuances/${internal}/recover`),
    expect.objectContaining({ method: "POST" }));
  expect(screen.queryByText(internal)).not.toBeInTheDocument();
  expect(screen.queryByText(boxCode)).not.toBeInTheDocument();
  expect(screen.queryByPlaceholderText(/UUID/)).not.toBeInTheDocument();
});

it("muestra el diagnóstico del servidor al probar la conexión con ARCA", async () => {
  const message = "WSFEv1 · 10016 · Punto de venta inexistente en Homologación";
  vi.stubGlobal("fetch", vi.fn(async (url: string) => {
    if (url.endsWith("/arca/configuration")) return Response.json({ ambiente: "HOMOLOGACION", cuitEmisor: "20111111112" });
    if (url.endsWith("/arca/verify")) return Response.json({ message }, { status: 502 });
    if (url.includes("point-terminals?")) return Response.json({ terminals: [] });
    return Response.json([]);
  }));
  render(<QueryClientProvider client={new QueryClient()}><IntegrationsPage /></QueryClientProvider>);
  fireEvent.click(await screen.findByRole("button", { name: "Probar conexión con ARCA" }));
  expect(await screen.findByText(message)).toBeInTheDocument();
});
