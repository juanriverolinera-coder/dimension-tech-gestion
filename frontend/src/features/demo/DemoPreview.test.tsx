import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { DemoPreview } from "./DemoPreview";

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("demostración navegable de Dimensión Tech", () => {
  it("permite recorrer el tablero, abrir una orden y preparar su impresión", () => {
    const print = vi.spyOn(window, "print").mockImplementation(() => undefined);
    render(<DemoPreview />);

    expect(screen.getByRole("heading", { name: "Panel de control" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /Ver orden de ejemplo/ }));
    expect(screen.getByText("OT-2026-00428")).toBeInTheDocument();
    expect(screen.getByText("María Fernández")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /Imprimir orden/ }));
    expect(print).toHaveBeenCalledTimes(1);
  });

  it("muestra el inventario y los informes de ejemplo", () => {
    render(<DemoPreview />);
    fireEvent.click(screen.getByRole("button", { name: /Inventario/ }));
    expect(screen.getByRole("heading", { name: "Inventario" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /Informes y estadísticas/ }));
    expect(screen.getByRole("heading", { name: "Informes y estadísticas" })).toBeInTheDocument();
  });
});
