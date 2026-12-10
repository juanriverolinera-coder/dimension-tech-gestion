import { describe, expect, it } from "vitest";
import { canShowDemo } from "./demoAccess";

describe("demo access", () => {
  it("rejects direct demo URLs in production", () => {
    for (const search of ["?demo=1", "?demo=1&other=2", "?demo=%31", ""]) {
      expect(canShowDemo(false, search)).toBe(false);
    }
  });
  it("allows only explicit demo opt-in during development", () => {
    expect(canShowDemo(true, "?demo=1")).toBe(true);
    expect(canShowDemo(true, "")).toBe(false);
    expect(canShowDemo(true, "?demo=0")).toBe(false);
  });
});
