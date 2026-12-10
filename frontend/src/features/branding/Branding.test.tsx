import { afterEach, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { clearAccessToken, setAccessToken } from "../../api/client";
import { BrandLogo, BrandingProvider, BrandingSettings, DocumentBrand, DocumentFooter, defaultBranding } from "./Branding";

afterEach(() => {
  cleanup();
  clearAccessToken();
  vi.unstubAllGlobals();
});

it("usa el nombre configurado hasta que se carga un archivo oficial", async () => {
  vi.stubGlobal("fetch", vi.fn().mockResolvedValue(Response.json({ ...defaultBranding, commercialName: "Marca oficial" })));
  render(<BrandingProvider><BrandLogo /></BrandingProvider>);
  expect(await screen.findByText("Marca oficial")).toBeInTheDocument();
  expect(screen.queryByRole("img")).not.toBeInTheDocument();
});

it("previsualiza, sube y actualiza las dos variantes y los datos de comprobante", async () => {
  let branding = { ...defaultBranding };
  const fetchMock = vi.fn(async (path: string, init?: RequestInit) => {
    if (init?.method !== "PUT") return Response.json(branding);
    expect(new Headers(init.headers).get("Authorization")).toBe("Bearer identidad");
    if (path.endsWith("/dark") || path.endsWith("/light")) {
      const variant = path.endsWith("/dark") ? "dark" : "light";
      expect((init.body as FormData).get("archivo")).toBeInstanceOf(File);
      branding = { ...branding, [`${variant}LogoUrl`]: `${path}?v=cargado` };
    } else branding = { ...branding, ...JSON.parse(String(init.body)) };
    return Response.json(branding);
  });
  class TestURL extends URL {
    static createObjectURL = vi.fn(() => "blob:archivo-cargado");
    static revokeObjectURL = vi.fn();
  }
  vi.stubGlobal("URL", TestURL);
  vi.stubGlobal("fetch", fetchMock);
  setAccessToken("identidad");
  render(<BrandingProvider>
    <section aria-label="Cabecera"><BrandLogo /></section>
    <section aria-label="Comprobante"><DocumentBrand /><DocumentFooter /></section>
    <BrandingSettings />
  </BrandingProvider>);
  for (const [label, variant, region] of [
    [/Archivo de Logo Principal/, "dark", "Cabecera"],
    [/Archivo de Logo Alternativo/, "light", "Comprobante"],
  ] as const) {
    const input = screen.getByLabelText(label);
    fireEvent.change(input, { target: { files: [new File(["test"], `${variant}.png`, { type: "image/png" })] } });
    const form = input.closest("form")!;
    expect(within(form).getByRole("img")).toHaveAttribute("src", "blob:archivo-cargado");
    fireEvent.submit(form);
    expect(await within(form).findByText("Logotipo actualizado.")).toBeInTheDocument();
    expect(within(screen.getByRole("region", { name: region })).getByRole("img"))
      .toHaveAttribute("src", `/api/config/branding/logos/${variant}?v=cargado`);
  }
  fireEvent.change(screen.getByLabelText("Pie de comprobante"), { target: { value: "Garantía y contacto" } });
  fireEvent.click(screen.getByRole("button", { name: "Guardar datos de marca" }));
  expect(await within(screen.getByRole("region", { name: "Comprobante" })).findByText("Garantía y contacto")).toBeInTheDocument();
});
