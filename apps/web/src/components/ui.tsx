import { X } from "lucide-react";
import type { ReactNode } from "react";

import { modeClass, severityClass, statusClass } from "../lib/mode";
import { titleCase } from "../lib/format";

export function Card({
  title,
  subtitle,
  actions,
  children,
  tight = false,
  className = "",
}: {
  title?: ReactNode;
  subtitle?: ReactNode;
  actions?: ReactNode;
  children: ReactNode;
  tight?: boolean;
  className?: string;
}) {
  return (
    <section className={`card ${className}`}>
      {(title || actions) && (
        <div className="card-head">
          <div>
            {title && <h2>{title}</h2>}
            {subtitle && <p>{subtitle}</p>}
          </div>
          {actions && <div className="row">{actions}</div>}
        </div>
      )}
      <div className={tight ? "card-body tight" : "card-body"}>{children}</div>
    </section>
  );
}

export function ModeBadge({ mode, label }: { mode?: string | null; label?: string }) {
  const value = (mode ?? "UNKNOWN").toUpperCase();
  return (
    <span className={`pill ${modeClass(value)}`} title={`Operating mode: ${titleCase(value)}`}>
      <span className="dot" />
      {label ?? titleCase(value)}
    </span>
  );
}

export function SeverityBadge({ severity }: { severity?: string | null }) {
  const value = (severity ?? "INFO").toUpperCase();
  return <span className={`pill ${severityClass(value)}`}>{titleCase(value)}</span>;
}

export function StatusBadge({ status, label }: { status?: string | null; label?: string }) {
  const value = (status ?? "UNKNOWN").toUpperCase();
  return <span className={`pill ${statusClass(value)}`}>{label ?? titleCase(value)}</span>;
}

export function StatCard({
  label,
  value,
  foot,
  tone = "accent",
}: {
  label: string;
  value: ReactNode;
  foot?: ReactNode;
  tone?: "accent" | "warn" | "bad" | "blue" | "violet";
}) {
  return (
    <div className={`stat ${tone === "accent" ? "" : tone}`}>
      <div className="stat-label">{label}</div>
      <div className="stat-value">{value}</div>
      {foot && <div className="stat-foot">{foot}</div>}
    </div>
  );
}

export function Notice({
  tone = "info",
  title,
  children,
}: {
  tone?: "info" | "warn" | "bad" | "good";
  title?: string;
  children: ReactNode;
}) {
  return (
    <div className={`notice ${tone}`}>
      <div>
        {title && <strong style={{ display: "block", marginBottom: 2 }}>{title}</strong>}
        {children}
      </div>
    </div>
  );
}

export function LoadingState({ label = "Loading live data…" }: { label?: string }) {
  return (
    <div className="center" style={{ padding: "46px 0", gap: 12, flexDirection: "column" }}>
      <div className="spinner" />
      <span className="dim small">{label}</span>
    </div>
  );
}

export function EmptyState({ title, children }: { title: string; children?: ReactNode }) {
  return (
    <div className="empty">
      <strong>{title}</strong>
      {children}
    </div>
  );
}

export function ErrorState({ error, onRetry }: { error: Error; onRetry?: () => void }) {
  return (
    <div className="notice bad">
      <div style={{ flex: 1 }}>
        <strong style={{ display: "block", marginBottom: 2 }}>Request failed</strong>
        {error.message}
      </div>
      {onRetry && (
        <button className="btn small" onClick={onRetry} type="button">
          Retry
        </button>
      )}
    </div>
  );
}

export function Tabs<T extends string>({
  tabs,
  value,
  onChange,
}: {
  tabs: { id: T; label: string }[];
  value: T;
  onChange: (value: T) => void;
}) {
  return (
    <div className="tabs" role="tablist">
      {tabs.map((tab) => (
        <button
          key={tab.id}
          type="button"
          role="tab"
          aria-selected={value === tab.id}
          className={`tab ${value === tab.id ? "active" : ""}`}
          onClick={() => onChange(tab.id)}
        >
          {tab.label}
        </button>
      ))}
    </div>
  );
}

export function Modal({
  title,
  onClose,
  children,
  footer,
}: {
  title: string;
  onClose: () => void;
  children: ReactNode;
  footer?: ReactNode;
}) {
  return (
    <div className="modal-backdrop" onClick={onClose} role="presentation">
      <div className="modal" onClick={(event) => event.stopPropagation()} role="dialog" aria-modal="true" aria-label={title}>
        <div className="modal-head">
          <h3>{title}</h3>
          <button className="btn ghost icon" onClick={onClose} aria-label="Close dialog" type="button">
            <X size={16} />
          </button>
        </div>
        <div className="modal-body">{children}</div>
        {footer && <div className="modal-foot">{footer}</div>}
      </div>
    </div>
  );
}

export function Field({ label, children, hint }: { label: string; children: ReactNode; hint?: ReactNode }) {
  return (
    <div className="field">
      <label>{label}</label>
      {children}
      {hint && <span className="tiny dim">{hint}</span>}
    </div>
  );
}

export function PageHeader({
  title,
  description,
  actions,
}: {
  title: string;
  description?: string;
  actions?: ReactNode;
}) {
  return (
    <div className="row between" style={{ alignItems: "flex-start" }}>
      <div>
        <h2 style={{ fontSize: 22, letterSpacing: "-0.02em" }}>{title}</h2>
        {description && (
          <p className="muted small" style={{ marginTop: 4, maxWidth: "78ch" }}>
            {description}
          </p>
        )}
      </div>
      {actions && <div className="row">{actions}</div>}
    </div>
  );
}

export function Bar({ value, tone }: { value: number; tone?: "warn" | "bad" }) {
  const width = Math.max(0, Math.min(100, value));
  return (
    <div className={`bar ${tone ?? ""}`} style={{ minWidth: 70 }}>
      <span style={{ width: `${width}%` }} />
    </div>
  );
}
