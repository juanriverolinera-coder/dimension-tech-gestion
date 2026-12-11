import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, expect, it } from "vitest";
import { DashboardCharts } from "./DashboardCharts";

afterEach(cleanup);

it("renderiza gráficas de líneas, anillos y barras con datos vacíos", () => {
  render(<DashboardCharts from="2026-01-01" to="2026-01-31" alerts={[]} data={{
    revenue: [], states: [], branches: [], technicians: [], balances: [], ordersActive: 0, ordersDelivered: 0,
  }} />);
  expect(screen.getByRole("img", { name: "Facturación diaria en ARS" })).toBeInTheDocument();
  expect(screen.getByRole("img", { name: "Facturación diaria en USD" })).toBeInTheDocument();
  expect(screen.getAllByRole("img", { name: "Total: 0" })).toHaveLength(2);
  expect(screen.getByRole("heading", { name: "Actividad por sucursal" })).toBeInTheDocument();
  expect(screen.getAllByText("0 · 0 %")).toHaveLength(3);
});
