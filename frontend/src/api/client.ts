import { publicText } from "../lib/publicText";
import { clearIdempotencyKey, getIdempotencyKey } from "../lib/idempotency";

export class ApiError extends Error {
  constructor(
    public readonly status: number,
    message: string,
    public readonly code?: string
  ) {
    super(publicText(message));
    this.name = "ApiError";
  }
}

const API_BASE_URL = (import.meta.env.VITE_API_BASE_URL ?? "/api/v1").replace(/\/$/, "");
let accessToken: string | null = null;
let unauthorizedHandler: (() => void) | null = null;

export function setAccessToken(token: string | null): void {
  accessToken = token;
}

export function clearAccessToken(): void {
  accessToken = null;
}

export function setUnauthorizedHandler(handler: (() => void) | null): void {
  unauthorizedHandler = handler;
}

export function hasAccessToken(): boolean {
  return accessToken !== null;
}

type ErrorPayload = {
  code?: string;
  message?: string;
  detail?: string;
  title?: string;
};

export function resolveApiPath(path: string): string {
  if (path.startsWith("/api/config/")) return API_BASE_URL.replace(/\/api\/v1$/, "") + path;
  return `${API_BASE_URL}${path.startsWith("/") ? path : `/${path}`}`;
}

export async function apiBlob(path: string, init: RequestInit = {}): Promise<Blob> {
  const headers = new Headers(init.headers);
  headers.set("Accept", "*/*");
  if (accessToken) headers.set("Authorization", `Bearer ${accessToken}`);
  let response: Response;
  try {
    response = await fetch(resolveApiPath(path), {
      ...init, headers, credentials: "same-origin"
    });
  } catch {
    throw new ApiError(0, "No se pudo conectar con el servidor. Revisá la conexión e intentá nuevamente.");
  }
  if (!response.ok) {
    const payload = await response.json().catch(() => null) as ErrorPayload | null;
    if (response.status === 401) { clearAccessToken(); unauthorizedHandler?.(); }
    throw new ApiError(response.status,
      payload?.detail ?? payload?.message ?? payload?.title ?? "No se pudo descargar el archivo",
      payload?.code);
  }
  return response.blob();
}

export async function apiRequest<T>(path: string, init: RequestInit = {}): Promise<T> {
  const headers = new Headers(init.headers);
  headers.set("Accept", "application/json");
  const isMultipart = typeof FormData !== "undefined" && init.body instanceof FormData;
  if (init.body !== undefined && !isMultipart && !headers.has("Content-Type")) {
    headers.set("Content-Type", "application/json");
  }
  if (accessToken) headers.set("Authorization", `Bearer ${accessToken}`);

  const method = (init.method ?? "GET").toUpperCase();
  let requestBody = init.body;
  let idempotencyContext: { namespace: string; payload: unknown } | null = null;
  if (method === "POST" && typeof init.body === "string"
      && (headers.get("Content-Type") ?? "").includes("application/json")) {
    try {
      const parsed = JSON.parse(init.body) as Record<string, unknown>;
      if (parsed && typeof parsed === "object" && typeof parsed.idempotencyKey === "string") {
        const { idempotencyKey: _providedKey, ...payload } = parsed;
        const namespace = `POST:${path.startsWith("/") ? path : `/${path}`}`;
        const key = getIdempotencyKey(namespace, payload);
        requestBody = JSON.stringify({ ...payload, idempotencyKey: key });
        idempotencyContext = { namespace, payload };
      }
    } catch {
      // Non-JSON request bodies keep their original behavior.
    }
  }
  if (method === "POST" && !isMultipart && !idempotencyContext && headers.has("Idempotency-Key")) {
    let payload: unknown = {};
    if (typeof requestBody === "string") {
      try { payload = JSON.parse(requestBody); } catch { payload = requestBody; }
    }
    const namespace = `POST:${path.startsWith("/") ? path : `/${path}`}`;
    const key = getIdempotencyKey(namespace, payload);
    headers.set("Idempotency-Key", key);
    idempotencyContext = { namespace, payload };
  }

  let response: Response;
  try {
    response = await fetch(resolveApiPath(path), {
      ...init,
      body: requestBody,
      headers,
      credentials: "same-origin"
    });
  } catch {
    throw new ApiError(0, "No se pudo conectar con el servidor. Revisá la conexión e intentá nuevamente.");
  }

  if (!response.ok) {
    const payload = await response.json().catch(() => null) as ErrorPayload | null;
    if (response.status === 401) {
      clearAccessToken();
      unauthorizedHandler?.();
    }
    throw new ApiError(
      response.status,
      payload?.detail ?? payload?.message ?? payload?.title ?? (response.status === 423 ? "Cuenta temporalmente bloqueada por intentos fallidos." : response.status === 401 ? "Correo o contraseña incorrectos, o sesión vencida." : response.status === 403 ? "Acceso no autorizado. Consultá a Administración." : response.status === 409 ? "Los datos ingresados entran en conflicto con un registro existente." : "No se pudo completar la operación"),
      payload?.code
    );
  }
  if (response.status === 204) {
    if (idempotencyContext) {
      clearIdempotencyKey(idempotencyContext.namespace, idempotencyContext.payload);
    }
    return undefined as T;
  }
  const result = await response.json() as T;
  if (idempotencyContext) {
    clearIdempotencyKey(idempotencyContext.namespace, idempotencyContext.payload);
  }
  return result;
}
