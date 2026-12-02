type StoredKey = { fingerprint: string; key: string };

const memoryKeys = new Map<string, StoredKey>();

function fingerprint(payload: unknown): string {
  return JSON.stringify(payload) ?? "undefined";
}

function fingerprintKey(value: string): string {
  let hash = 2166136261;
  for (let index = 0; index < value.length; index += 1) {
    hash ^= value.charCodeAt(index);
    hash = Math.imul(hash, 16777619);
  }
  return (hash >>> 0).toString(16);
}

export function getIdempotencyKey(namespace: string, payload: unknown): string {
  const signature = fingerprint(payload);
  const storageKey = `dimension-tech:idempotency:${namespace}:${fingerprintKey(signature)}`;
  try {
    if (typeof window !== "undefined" && window.sessionStorage) {
      const raw = window.sessionStorage.getItem(storageKey);
      const current = raw ? JSON.parse(raw) as StoredKey : null;
      if (current?.fingerprint === signature && typeof current.key === "string") return current.key;
      const key = crypto.randomUUID();
      window.sessionStorage.setItem(storageKey, JSON.stringify({ fingerprint: signature, key }));
      return key;
    }
  } catch {
    // Fall through to the in-memory fallback when browser storage is unavailable.
  }
  const current = memoryKeys.get(storageKey);
  if (current?.fingerprint === signature) return current.key;
  const key = crypto.randomUUID();
  memoryKeys.set(storageKey, { fingerprint: signature, key });
  return key;
}

export function clearIdempotencyKey(namespace: string, payload: unknown): void {
  const signature = fingerprint(payload);
  const storageKey = `dimension-tech:idempotency:${namespace}:${fingerprintKey(signature)}`;
  try {
    if (typeof window !== "undefined" && window.sessionStorage) {
      const raw = window.sessionStorage.getItem(storageKey);
      const current = raw ? JSON.parse(raw) as StoredKey : null;
      if (current?.fingerprint === signature) window.sessionStorage.removeItem(storageKey);
    }
  } catch {
    // The in-memory fallback below still clears the key.
  }
  if (memoryKeys.get(storageKey)?.fingerprint === signature) memoryKeys.delete(storageKey);
}
