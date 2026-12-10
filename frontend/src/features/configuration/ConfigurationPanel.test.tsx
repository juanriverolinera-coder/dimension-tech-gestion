import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { afterEach, expect, it, vi } from "vitest";
import { AndroidReleaseSettings } from "./ConfigurationPanel";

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
