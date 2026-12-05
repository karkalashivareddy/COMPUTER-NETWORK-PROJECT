import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from "react";

import { api, ensureCsrf } from "../lib/api";
import type { SessionResponse } from "../lib/types";

interface AuthContextValue {
  session: SessionResponse | null;
  loading: boolean;
  login: (email: string, password: string) => Promise<SessionResponse>;
  logout: () => Promise<void>;
  refresh: () => Promise<void>;
  hasRole: (...roles: string[]) => boolean;
}

const AuthContext = createContext<AuthContextValue | null>(null);

const ANONYMOUS: SessionResponse = {
  authenticated: false,
  email: null,
  displayName: null,
  roles: [],
  message: null,
};

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<SessionResponse | null>(null);
  const [loading, setLoading] = useState(true);

  const refresh = useCallback(async () => {
    try {
      const next = await api.auth.session();
      setSession(next);
    } catch {
      setSession(ANONYMOUS);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    ensureCsrf()
      .catch(() => undefined)
      .finally(() => refresh());
  }, [refresh]);

  useEffect(() => {
    const onUnauthorized = () => setSession(ANONYMOUS);
    window.addEventListener("netsentinel:unauthorized", onUnauthorized);
    return () => window.removeEventListener("netsentinel:unauthorized", onUnauthorized);
  }, []);

  const login = useCallback(async (email: string, password: string) => {
    const next = await api.auth.login(email, password);
    await api.auth.resetCsrf().catch(() => undefined);
    setSession(next);
    return next;
  }, []);

  const logout = useCallback(async () => {
    try {
      await api.auth.logout();
    } finally {
      await api.auth.resetCsrf().catch(() => undefined);
      setSession(ANONYMOUS);
    }
  }, []);

  const hasRole = useCallback(
    (...roles: string[]) => Boolean(session?.roles?.some((role) => roles.includes(role))),
    [session],
  );

  const value = useMemo<AuthContextValue>(
    () => ({ session, loading, login, logout, refresh, hasRole }),
    [session, loading, login, logout, refresh, hasRole],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext);
  if (!context) throw new Error("useAuth must be used inside AuthProvider");
  return context;
}
