import {
  Activity,
  Bot,
  ChevronRight,
  Cpu,
  FileText,
  FlaskConical,
  LayoutDashboard,
  LogOut,
  Menu,
  Network,
  Radio,
  Server,
  Settings,
  ShieldAlert,
  Wrench,
  X,
} from "lucide-react";
import { useState } from "react";
import { NavLink, Outlet, useLocation } from "react-router-dom";

import { useAuth } from "../context/AuthContext";
import { useStream } from "../context/StreamContext";
import { relativeTime } from "../lib/format";
import { ModeBadge } from "./ui";

interface NavItem {
  to: string;
  label: string;
  icon: typeof LayoutDashboard;
  end?: boolean;
  admin?: boolean;
}

const NAV: { label: string; items: NavItem[] }[] = [
  {
    label: "Observe",
    items: [
      { to: "/", label: "Overview", icon: LayoutDashboard, end: true },
      { to: "/topology", label: "Topology", icon: Network },
      { to: "/devices", label: "Devices", icon: Server },
      { to: "/telemetry", label: "Telemetry", icon: Activity },
      { to: "/stream", label: "Live stream", icon: Radio },
    ],
  },
  {
    label: "Respond",
    items: [
      { to: "/incidents", label: "Incidents", icon: ShieldAlert },
      { to: "/diagnosis", label: "Diagnosis", icon: FlaskConical },
      { to: "/recovery", label: "Recovery", icon: Wrench },
    ],
  },
  {
    label: "Intelligence",
    items: [
      { to: "/copilot", label: "Copilot", icon: Bot },
      { to: "/reports", label: "Reports", icon: FileText },
      { to: "/models", label: "Models", icon: Cpu },
    ],
  },
  {
    label: "Govern",
    items: [{ to: "/admin", label: "Administration", icon: Settings, admin: true }],
  },
];

const TITLES: { match: RegExp; title: string; subtitle: string }[] = [
  { match: /^\/$/, title: "Operations overview", subtitle: "Authoritative health, incidents and telemetry" },
  { match: /^\/topology/, title: "Topology", subtitle: "Declared design versus observed state" },
  { match: /^\/devices\/[^/]+/, title: "Device detail", subtitle: "Interfaces, routing, peers and configuration" },
  { match: /^\/devices/, title: "Devices", subtitle: "Inventory from the Neo4j topology graph" },
  { match: /^\/telemetry/, title: "Telemetry", subtitle: "ClickHouse-normalized events, metrics and probes" },
  { match: /^\/stream/, title: "Live event stream", subtitle: "Server-sent events with bounded replay" },
  { match: /^\/incidents\/[^/]+/, title: "Incident detail", subtitle: "Evidence, diagnosis, timeline and recovery" },
  { match: /^\/incidents/, title: "Incidents", subtitle: "Lifecycle, ownership and evidence" },
  { match: /^\/diagnosis/, title: "Diagnosis", subtitle: "Hybrid rule + ML classification with explanations" },
  { match: /^\/recovery/, title: "Recovery", subtitle: "Allowlisted, bounded and independently verified actions" },
  { match: /^\/copilot/, title: "Operations copilot", subtitle: "Deterministic retrieval over stored records" },
  { match: /^\/reports/, title: "Reports", subtitle: "Evidence exports and experiment provenance" },
  { match: /^\/models/, title: "Model operations", subtitle: "ML artifacts, readiness and measured metrics" },
  { match: /^\/admin/, title: "Administration", subtitle: "Audit trail, users and lab status" },
];

export function Layout() {
  const { session, logout } = useAuth();
  const stream = useStream();
  const location = useLocation();
  const [open, setOpen] = useState(false);

  const meta = TITLES.find((entry) => entry.match.test(location.pathname)) ?? {
    title: "NetSentinel AI",
    subtitle: "Network operations console",
  };

  const streamLabel =
    stream.state === "CONNECTED"
      ? "Stream connected"
      : stream.state === "CONNECTING"
        ? "Connecting"
        : stream.state === "RECONNECTING"
          ? "Reconnecting"
          : stream.state === "UNAVAILABLE"
            ? "Stream unavailable"
            : "Stream idle";

  return (
    <div className="shell">
      <aside className={`sidebar ${open ? "open" : ""}`}>
        <div className="brand">
          <div className="brand-mark" />
          <div className="brand-text">
            <strong>NetSentinel AI</strong>
            <span>Network operations</span>
          </div>
          <button
            className="btn ghost icon"
            style={{ marginLeft: "auto" }}
            onClick={() => setOpen(false)}
            aria-label="Close navigation"
            type="button"
          >
            <X size={16} />
          </button>
        </div>

        <nav style={{ display: "flex", flexDirection: "column", gap: 6, overflowY: "auto" }}>
          {NAV.map((group) => {
            const items = group.items.filter((item) => !item.admin || session?.roles.includes("ADMIN"));
            if (items.length === 0) return null;
            return (
              <div className="nav-group" key={group.label}>
                <div className="nav-label">{group.label}</div>
                {items.map((item) => (
                  <NavLink
                    key={item.to}
                    to={item.to}
                    end={item.end}
                    className={({ isActive }) => `nav-link ${isActive ? "active" : ""}`}
                    onClick={() => setOpen(false)}
                  >
                    <item.icon size={16} />
                    <span>{item.label}</span>
                  </NavLink>
                ))}
              </div>
            );
          })}
        </nav>

        <div className="sidebar-footer">
          <div className="row between">
            <span className="tiny dim">Signed in</span>
            <span className="tiny mono">{session?.email ?? "—"}</span>
          </div>
          <div className="row" style={{ gap: 5 }}>
            {(session?.roles ?? []).map((role) => (
              <span className="pill" key={role} style={{ fontSize: 9.5 }}>
                {role}
              </span>
            ))}
          </div>
          <button className="btn ghost small" onClick={() => void logout()} type="button">
            <LogOut size={14} /> Sign out
          </button>
        </div>
      </aside>

      <div className="main">
        <header className="topbar">
          <button
            className="btn ghost icon"
            onClick={() => setOpen((value) => !value)}
            aria-label="Toggle navigation"
            type="button"
            style={{ display: "none" }}
            id="nav-toggle"
          >
            <Menu size={18} />
          </button>
          <div className="topbar-title">
            <h1>{meta.title}</h1>
            <span>{meta.subtitle}</span>
          </div>
          <div className="topbar-actions">
            <span className="pill" title={streamLabel}>
              <span className={`connection-dot ${stream.state.toLowerCase()}`} />
              {streamLabel}
            </span>
            {stream.lastEventAt && (
              <span className="tiny dim" title={stream.lastEventAt}>
                Last event {relativeTime(stream.lastEventAt)}
              </span>
            )}
            <ModeBadge mode="LIVE" label="Session" />
            <span className="pill" title="Data freshness is shown per record">
              <ChevronRight size={11} />
              {session?.displayName ?? session?.email ?? "Anonymous"}
            </span>
          </div>
        </header>
        <main className="content">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
