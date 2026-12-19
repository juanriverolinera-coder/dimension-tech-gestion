import { expect, it } from "vitest";
import { ApiError } from "../api/client";
import { publicText } from "./publicText";

it("oculta claves de registros y conserva números comerciales y series externas", () => {
  const id = "72cc4881-1234-4321-bbbb-123456789abc";
  expect(publicText("OC-819 · " + id)).toBe("OC-819 · —");
  expect(publicText("REP-" + id.replaceAll("-", ""))).toBe("REP-—");
  expect(new ApiError(409, "Orden " + id + " cerrada").message).toBe("Orden — cerrada");
  expect(publicText("NEWLAND_N950__NCD300235653")).toBe("NEWLAND_N950__NCD300235653");
});
