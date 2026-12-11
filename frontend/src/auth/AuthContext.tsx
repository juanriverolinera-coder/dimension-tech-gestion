import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from "react";
import { apiRequest, clearAccessToken, setAccessToken, setUnauthorizedHandler } from "../api/client";

type LoginResult = {
  accessToken: string;
  sessionId: string;
  expiresAt: string;
  mustChangeCredential: boolean;
  permissions?: string[];
  workContext?: WorkContext | null;
};

type WorkContext = {
  isAdministrator: boolean;
  branchId: string | null;
  branchName: string;
  positionId: string | null;
  positionName: string;
  roleCode: string | null;
  roleName: string;
  workstationTitle: string;
};

type AuthState = {
  email: string;
  mustChangeCredential: boolean;
  permissions: string[];
  workContext: WorkContext | null;
};

type AuthContextValue = AuthState & {
  authenticated: boolean;
  login(email: string, password: string, pairingCode?: string): Promise<void>;
  logout(): Promise<void>;
  changePassword(currentPassword: string, newPassword: string): Promise<void>;
};

const fingerprintKey = "dimension-tech-web-device";

export async function isWebTerminalRecognized(): Promise<boolean> {
  const deviceFingerprint = window.localStorage.getItem(fingerprintKey);
  if (!deviceFingerprint) return false;
  const status = await apiRequest<{ recognized: boolean }>("/auth/terminal-status", {
    method: "POST",
    signal: AbortSignal.timeout(5000),
    body: JSON.stringify({ deviceFingerprint, devicePlatform: "WEB" })
  });
  return status.recognized === true;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState<AuthState | null>(null);

  useEffect(() => {
    setUnauthorizedHandler(() => setState(null));
    return () => setUnauthorizedHandler(null);
  }, []);

  const login = useCallback(async (email: string, password: string, pairingCode = "") => {
    let deviceFingerprint = window.localStorage.getItem(fingerprintKey);
    if (!deviceFingerprint) {
      deviceFingerprint = window.crypto?.randomUUID?.()
        ?? Array.from(window.crypto.getRandomValues(new Uint8Array(32)),
          (byte) => byte.toString(16).padStart(2, "0")).join("");
      window.localStorage.setItem(fingerprintKey, deviceFingerprint);
    }
    const result = await apiRequest<LoginResult>("/auth/login", {
      method: "POST",
      body: JSON.stringify({
        email, password, deviceFingerprint, deviceName: "Navegador Web",
        devicePlatform: "WEB", pairingCode: pairingCode.trim() || null
      })
    });
    if (!result.accessToken) throw new Error("El servidor no devolvió una sesión válida.");
    setAccessToken(result.accessToken);
    try {
      const [permissions, workContext] = result.mustChangeCredential
        ? [[], null] as [string[], null]
        : result.permissions && result.workContext
          ? [result.permissions, result.workContext] as const
          : await Promise.all([
              apiRequest<string[]>("/auth/me/permissions"),
              apiRequest<WorkContext>("/auth/me/context")
            ]);
      setState({ email, mustChangeCredential: result.mustChangeCredential, permissions, workContext });
    } catch (error) {
      clearAccessToken();
      throw error;
    }
  }, []);

  const logout = useCallback(async () => {
    try {
      await apiRequest<void>("/auth/logout", { method: "POST" });
    } catch {
      // La sesión local se cierra incluso si el servidor no está disponible.
    } finally {
      clearAccessToken();
      setState(null);
    }
  }, []);

  const changePassword = useCallback(async (currentPassword: string, newPassword: string) => {
    await apiRequest<void>("/auth/change-password", {
      method: "POST",
      body: JSON.stringify({ currentPassword, newPassword })
    });
    try {
      const [permissions, workContext] = await Promise.all([
        apiRequest<string[]>("/auth/me/permissions"),
        apiRequest<WorkContext>("/auth/me/context")
      ]);
      setState((current) => current
        ? { ...current, mustChangeCredential: false, permissions, workContext }
        : current);
    } catch (error) {
      // El cambio de clave fue confirmado por el servidor. Un fallo posterior al
      // consultar permisos no debe confundirse con un fallo del cambio de clave.
      // El usuario puede iniciar sesión con la nueva clave en el mismo equipo.
      clearAccessToken();
      setState(null);
      throw new Error("La contraseña se actualizó correctamente, pero no se pudo cargar el puesto. Ingresá nuevamente con la contraseña nueva.");
    }
  }, []);

  const value = useMemo<AuthContextValue>(() => ({
    authenticated: state !== null,
    email: state?.email ?? "",
    mustChangeCredential: state?.mustChangeCredential ?? false,
    permissions: state?.permissions ?? [],
    workContext: state?.workContext ?? null,
    login,
    logout,
    changePassword
  }), [state, login, logout, changePassword]);

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext);
  if (!context) throw new Error("useAuth debe utilizarse dentro de AuthProvider");
  return context;
}
