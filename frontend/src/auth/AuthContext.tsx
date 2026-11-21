import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from "react";
import { apiRequest, clearAccessToken, setAccessToken, setUnauthorizedHandler } from "../api/client";

type LoginResult = {
  accessToken: string;
  sessionId: string;
  expiresAt: string;
  mustChangeCredential: boolean;
};

type WorkContext = {
  isAdministrator: boolean;
  branchId: string | null;
  branchName: string | null;
  positionId?: string | null;
  positionName?: string | null;
  roleCode: string | null;
  roleName: string | null;
  workstationTitle: string | null;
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

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState<AuthState | null>(null);

  useEffect(() => {
    setUnauthorizedHandler(() => setState(null));
    return () => setUnauthorizedHandler(null);
  }, []);

  const login = useCallback(async (email: string, password: string, pairingCode?: string) => {
    const storageKey = "dimension-tech-device-fingerprint";
    let deviceFingerprint = window.localStorage.getItem(storageKey);
    if (!deviceFingerprint) {
      const bytes = new Uint8Array(16);
      window.crypto.getRandomValues(bytes);
      deviceFingerprint = Array.from(bytes, (value) => value.toString(16).padStart(2, "0")).join("");
      window.localStorage.setItem(storageKey, deviceFingerprint);
    }
    const result = await apiRequest<LoginResult>("/auth/login", {
      method: "POST",
      body: JSON.stringify({
        email,
        password,
        deviceFingerprint,
        deviceName: window.navigator.userAgent.slice(0, 100),
        devicePlatform: "WEB",
        pairingCode: pairingCode?.trim() || null
      })
    });
    if (!result.accessToken) throw new Error("El servidor no devolvió una sesión válida.");
    setAccessToken(result.accessToken);
    try {
      const permissions = result.mustChangeCredential
        ? []
        : await apiRequest<string[]>("/auth/me/permissions");
      const workContext = result.mustChangeCredential
        ? null
        : await apiRequest<WorkContext>("/auth/me/context");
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
    } catch {
      // La contraseña ya cambió en el servidor: se fuerza un nuevo login en lugar de repetir la clave provisional.
      clearAccessToken();
      setState(null);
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
