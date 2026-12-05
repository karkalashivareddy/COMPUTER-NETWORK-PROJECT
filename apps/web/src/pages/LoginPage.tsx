import { Activity, ArrowRight, Network, ShieldCheck } from "lucide-react";
import { useState } from "react";
import { Navigate, useLocation } from "react-router-dom";

import { useAuth } from "../context/AuthContext";
import { ApiRequestError } from "../lib/api";

export function LoginPage() {
  const { session, loading, login } = useAuth();
  const location = useLocation();
  const [email, setEmail] = useState("admin@netsentinel.local");
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  if (!loading && session?.authenticated) {
    const target = (location.state as { from?: string } | null)?.from ?? "/";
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
    <div className="auth-shell">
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

          <div className="auth-hint">
            <strong style={{ color: "var(--text-muted)" }}>Development seed</strong>
            <br />
            When <code>NETSENTINEL_DEV_SEED=true</code> and the graph is empty, the backend seeds four accounts:
            <br />
            <code>admin@</code>, <code>operator@</code>, <code>analyst@</code>, <code>viewer@netsentinel.local</code>.
            <br />
            The password is the value of <code>NETSENTINEL_BOOTSTRAP_ADMIN_PASSWORD</code>. It is never rendered from
            the server.
          </div>
        </form>
      </section>
    </div>
  );
}
