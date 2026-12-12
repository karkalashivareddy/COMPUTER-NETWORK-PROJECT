import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from "react";

import { api, ApiRequestError, ensureCsrf } from "../lib/api";
import type { SessionResponse } from "../lib/types";

interface AuthContextValue {
  session: SessionResponse | null;
  loading: boolean;
  authError: string | null;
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

function isSessionResponse(value: unknown): value is SessionResponse {
  return (
    typeof value === "object" &&
    value !== null &&
    typeof (value as SessionResponse).authenticated === "boolean" &&
    Array.isArray((value as SessionResponse).roles)
  );
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<SessionResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [sessionError, setSessionError] = useState<string | null>(null);
  const [csrfError, setCsrfError] = useState<string | null>(null);

  const refresh = useCallback(async () => {
    try {
      const next = await api.auth.session();
      if (!isSessionResponse(next)) throw new Error("Invalid session response");
      setSession(next);
      setSessionError(null);
    } catch (cause) {
      setSession(ANONYMOUS);
      setSessionError(cause instanceof ApiRequestError && cause.status === 401 ? null : "The authentication service is unavailable. Session status could not be verified.");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void refresh();
    void ensureCsrf()
      .then(() => setCsrfError(null))
      .catch(() => setCsrfError("The sign-in security service is unavailable. Submitting the form will retry it."));
  }, [refresh]);

  useEffect(() => {
    const onUnauthorized = () => setSession(ANONYMOUS);
    window.addEventListener("netsentinel:unauthorized", onUnauthorized);
    return () => window.removeEventListener("netsentinel:unauthorized", onUnauthorized);
  }, []);

  const login = useCallback(async (email: string, password: string) => {
    await ensureCsrf();
    setCsrfError(null);
    const next = await api.auth.login(email, password);
    if (!isSessionResponse(next)) throw new Error("The authentication service returned an invalid session response.");
    await api.auth.resetCsrf().catch(() => undefined);
    setSession(next);
    setSessionError(null);
    setCsrfError(null);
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
    () => ({ session, loading, authError: csrfError ?? sessionError, login, logout, refresh, hasRole }),
    [session, loading, csrfError, sessionError, login, logout, refresh, hasRole],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext);
  if (!context) throw new Error("useAuth must be used inside AuthProvider");
  return context;
}
