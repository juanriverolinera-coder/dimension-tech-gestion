import { afterEach, describe, expect, it } from "vitest";
import { clearIdempotencyKey, getIdempotencyKey } from "./idempotency";

describe("request idempotency keys", () => {
  afterEach(() => { if (typeof window !== "undefined") window.sessionStorage.clear(); });

  it("reuses the same key for the same pending payload", () => {
    const payload = { saleId: "sale-1", amount: 1250 };
    expect(getIdempotencyKey("sale-refund", payload))
      .toBe(getIdempotencyKey("sale-refund", payload));
  });

  it("generates a different key when the payload changes", () => {
    const firstPayload = { amount: 1250 };
    const secondPayload = { amount: 1300 };
    const first = getIdempotencyKey("sale-refund", firstPayload);
    const second = getIdempotencyKey("sale-refund", secondPayload);
    expect(second).not.toBe(first);
    expect(getIdempotencyKey("sale-refund", firstPayload)).toBe(first);
  });

  it("releases the key only after a successful operation", () => {
    const payload = { orderId: "order-1", amount: 500 };
    const first = getIdempotencyKey("order-payment", payload);
    clearIdempotencyKey("order-payment", payload);
    expect(getIdempotencyKey("order-payment", payload)).not.toBe(first);
  });
});
