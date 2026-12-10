import { afterEach, describe, expect, it } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { DemoPreview } from "./DemoPreview";

afterEach(cleanup);

describe("demostración navegable de Dimensión Tech", () => {
  it("muestra el tablero en cero y las órdenes vacías", () => {
    render(<DemoPreview />);
    expect(screen.getByRole("heading", { name: "Panel de control" })).toBeInTheDocument();
    expect(screen.getAllByText("0")).toHaveLength(3);
    expect(screen.getByText("No hay órdenes registradas.")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Órdenes de reparación" }));
    expect(screen.getByText("No hay órdenes registradas.")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /ejemplo/i })).not.toBeInTheDocument();
  });

  it("muestra stock, importes y rankings vacíos", () => {
    render(<DemoPreview />);
    fireEvent.click(screen.getByRole("button", { name: "Inventario" }));
    expect(screen.getAllByText("0")).toHaveLength(2);
    expect(screen.getByText("No hay artículos registrados.")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Informes y estadísticas" }));
    expect(screen.getAllByText(/\$\s*0,00/)).toHaveLength(3);
    expect(screen.getByText("No hay movimientos para mostrar.")).toBeInTheDocument();
  });
});
