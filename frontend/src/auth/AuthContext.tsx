import { createContext, useCallback, useContext, useMemo, useState, type ReactNode } from "react";
import { apiRequest, clearAccessToken, setAccessToken } from "../api/client";

type LoginResult = {
  accessToken: string;
  sessionId: string;
  expiresAt: string;
  mustChangeCredential: boolean;
};

type AuthState = {
  email: string;
  mustChangeCredential: boolean;
  permissions: string[];
};

type AuthContextValue = AuthState & {
  authenticated: boolean;
  login(email: string, password: string): Promise<void>;
  logout(): Promise<void>;
  changePassword(currentPassword: string, newPassword: string): Promise<void>;
};

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState<AuthState | null>(null);

  const login = useCallback(async (email: string, password: string) => {
    const result = await apiRequest<LoginResult>("/auth/login", {
      method: "POST",
      body: JSON.stringify({ email, password })
    });
    if (!result.accessToken) throw new Error("El servidor no devolvió una sesión válida.");
    setAccessToken(result.accessToken);
    try {
      const permissions = result.mustChangeCredential
        ? []
        : await apiRequest<string[]>("/auth/me/permissions");
      setState({ email, mustChangeCredential: result.mustChangeCredential, permissions });
    } catch (error) {
      clearAccessToken();
      throw error;
    }
  }, []);

  const logout = useCallback(async () => {
    try {
      await apiRequest<void>("/auth/logout", { method: "POST" });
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
    const permissions = await apiRequest<string[]>("/auth/me/permissions");
    setState((current) => current
      ? { ...current, mustChangeCredential: false, permissions }
      : current);
  }, []);

  const value = useMemo<AuthContextValue>(() => ({
    authenticated: state !== null,
    email: state?.email ?? "",
    mustChangeCredential: state?.mustChangeCredential ?? false,
    permissions: state?.permissions ?? [],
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
