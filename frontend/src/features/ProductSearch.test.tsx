import { useState } from "react";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, expect, it } from "vitest";
import { ProductSearch, type SearchProduct } from "./ProductSearch";

afterEach(cleanup);
const products: SearchProduct[] = [
  { id: "1", sku: "MOD-033", name: "Módulo", brand: "Samsung", model: "A04", salePrice: 30000, availableByWarehouse: { local: 2, otro: 9 } },
  { id: "2", sku: "FUN-002", name: "Funda A04", category: "Protección", cost: 900, availableByWarehouse: {} },
  { id: "3", sku: "AUR-001", name: "Auricular", model: "A03" }
];

function Field({ label }: { label: string }) {
  const [value, select] = useState("");
  return <ProductSearch label={label} products={products} warehouse="local" value={value} onSelect={select} />;
}

it.each(["Producto", "Repuesto"])("filtra A04 por modelo o nombre y selecciona con teclado en %s", label => {
  render(<Field label={label} />);
  const field = screen.getByLabelText(label);
  fireEvent.focus(field);
  expect(screen.queryByRole("option")).toBeNull();
  fireEvent.change(field, { target: { value: "A04" } });
  expect(screen.getAllByRole("option")).toHaveLength(2);
  expect(screen.queryByText(/Auricular/)).toBeNull();
  expect(screen.getByRole("option", { name: /MOD-033/ })).toHaveTextContent(/Precio ARS 30.000,00 · Disponible: 2/);
  expect(screen.getByRole("option", { name: /FUN-002/ })).toHaveTextContent(/Costo ARS 900,00 · Disponible: 0/);
  fireEvent.keyDown(field, { key: "ArrowDown" });
  fireEvent.keyDown(field, { key: "ArrowDown" });
  fireEvent.keyDown(field, { key: "Enter" });
  expect(field).toHaveValue("FUN-002 · Funda A04");
  expect(screen.queryByRole("listbox")).toBeNull();
});

it.each([["modulo SAMSUNG", "MOD-033"], ["proteccion", "FUN-002"], ["aur-001", "AUR-001"]])(
  "selecciona por clic al buscar %s y permite reemplazar el artículo", (query, sku) => {
    render(<Field label="Producto" />);
    const field = screen.getByLabelText("Producto");
    fireEvent.change(field, { target: { value: query } });
    fireEvent.click(screen.getByRole("option"));
    expect(field).toHaveDisplayValue(new RegExp(sku));
    fireEvent.change(field, { target: { value: "otro modelo" } });
    expect(screen.getByText("Sin coincidencias")).toBeInTheDocument();
    fireEvent.keyDown(field, { key: "Escape" });
    expect(screen.queryByRole("listbox")).toBeNull();
  }
);

it("permite elegir una coincidencia más allá de la primera tanda sin abrir todo el catálogo", () => {
  const items = Array.from({ length: 120 }, (_, i) => ({ id: String(i), sku: "P-" + i, name: "Funda" }));
  let selected = "";
  render(<ProductSearch label="Producto" products={items} warehouse="" value="" onSelect={id => { selected = id; }} />);
  const field = screen.getByLabelText("Producto");
  fireEvent.change(field, { target: { value: "funda" } });
  expect(screen.getAllByRole("option").length).toBeLessThan(items.length);
  fireEvent.keyDown(field, { key: "ArrowUp" });
  fireEvent.keyDown(field, { key: "Enter" });
  expect(selected).toBe("119");
});
