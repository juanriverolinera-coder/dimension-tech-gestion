// Only for presentation. Requests, option values and QR payloads keep the original keys.
export function publicText(value: string | null | undefined) {
  return value?.replace(/[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}|\b[0-9a-f]{32}\b/gi, "—") ?? "";
}
