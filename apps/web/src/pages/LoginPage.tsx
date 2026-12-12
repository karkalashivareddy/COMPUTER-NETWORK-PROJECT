import { Activity, ArrowRight, Network, ShieldCheck } from "lucide-react";
import { useState } from "react";
import { Navigate, useLocation } from "react-router-dom";

import { useAuth } from "../context/AuthContext";
import { ApiRequestError } from "../lib/api";

export function LoginPage() {
  const { session, loading, authError, login } = useAuth();
  const location = useLocation();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  if (!loading && session?.authenticated) {
    const requested = (location.state as { from?: string } | null)?.from;
    const target = requested?.startsWith("/") && !requested.startsWith("//") ? requested : "/overview";
    return <Navigate to={target} replace />;
  }

  async function onSubmit(event: React.FormEvent) {
    event.preventDefault();
    setSubmitting(true);
    setError(null);
    try {
      await login(email, password);
    } catch (cause) {
      setError(cause instanceof ApiRequestError ? cause.message : "Sign-in failed. Check the backend is reachable.");
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <main className="auth-shell">
      <section className="auth-hero">
        <div className="brand">
          <div className="brand-mark" />
          <div className="brand-text">
            <strong>NetSentinel AI</strong>
            <span>Topology-aware network operations</span>
          </div>
        </div>

        <div>
          <h1 className="auth-title">
            See the fault. <em>Prove</em> the cause.
          </h1>
          <p className="auth-sub">
            AI-assisted network log analysis with topology-aware fault classification, explainable root-cause
            diagnosis and independently verified recovery. Every value in the console traces to ClickHouse, Neo4j,
            the ML service, or a declared health probe.
          </p>
          <div className="auth-features">
            <div className="auth-feature">
              <Activity size={16} />
              <span>Live / replay / simulated / offline states are visibly distinct — no silent blending.</span>
            </div>
            <div className="auth-feature">
              <Network size={16} />
              <span>Declared lab topology is separated from observed device state at the graph layer.</span>
            </div>
            <div className="auth-feature">
              <ShieldCheck size={16} />
              <span>Recovery actions are allowlisted, bounded, authorized and verified against probe evidence.</span>
            </div>
          </div>
        </div>

        <p className="tiny dim">
          NetSentinel AI · Internal lab build · Not a production deployment · Live-lab evidence is labelled where
          available.
        </p>
      </section>

      <section className="auth-aside">
        <form className="auth-card" onSubmit={onSubmit}>
          <div className="brand" style={{ padding: 0, marginBottom: 20 }}>
            <div className="brand-mark" />
            <div className="brand-text">
              <strong>Sign in</strong>
              <span>Session cookie + CSRF</span>
            </div>
          </div>

          <div className="stack">
            {authError && (
              <div className="notice warn" role="status">
                <div>
                  <strong style={{ display: "block", marginBottom: 2 }}>Authentication service unavailable</strong>
                  {authError}
                </div>
              </div>
            )}
            <div className="field">
              <label htmlFor="email">Work email</label>
              <input
                id="email"
                className="input"
                type="email"
                autoComplete="username"
                value={email}
                onChange={(event) => setEmail(event.target.value)}
                required
              />
            </div>
            <div className="field">
              <label htmlFor="password">Password</label>
              <input
                id="password"
                className="input"
                type="password"
                autoComplete="current-password"
                value={password}
                onChange={(event) => setPassword(event.target.value)}
                minLength={8}
                required
              />
            </div>

            {error && (
              <div className="notice bad" role="alert">
                <div>{error}</div>
              </div>
            )}

            <button className="btn primary" type="submit" disabled={submitting}>
              {submitting ? <span className="spinner" /> : <ArrowRight size={15} />}
              {submitting ? "Signing in…" : "Sign in to console"}
            </button>
          </div>

        </form>
      </section>
    </main>
  );
}
