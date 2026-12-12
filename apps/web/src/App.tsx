import { lazy, Suspense } from "react";
import { Link, Navigate, Route, Routes, useLocation } from "react-router-dom";

import { Layout } from "./components/Layout";
import { LoadingState } from "./components/ui";
import { useAuth } from "./context/AuthContext";
import { HomePage } from "./pages/HomePage";
import { LoginPage } from "./pages/LoginPage";
const AdminPage = lazy(() => import("./pages/AdminPage").then((module) => ({ default: module.AdminPage })));
const CopilotPage = lazy(() => import("./pages/CopilotPage").then((module) => ({ default: module.CopilotPage })));
const DeviceDetailPage = lazy(() => import("./pages/DeviceDetailPage").then((module) => ({ default: module.DeviceDetailPage })));
const DevicesPage = lazy(() => import("./pages/DevicesPage").then((module) => ({ default: module.DevicesPage })));
const DiagnosisPage = lazy(() => import("./pages/DiagnosisPage").then((module) => ({ default: module.DiagnosisPage })));
const IncidentDetailPage = lazy(() => import("./pages/IncidentDetailPage").then((module) => ({ default: module.IncidentDetailPage })));
const IncidentsPage = lazy(() => import("./pages/IncidentsPage").then((module) => ({ default: module.IncidentsPage })));
const ModelsPage = lazy(() => import("./pages/ModelsPage").then((module) => ({ default: module.ModelsPage })));
const OverviewPage = lazy(() => import("./pages/OverviewPage").then((module) => ({ default: module.OverviewPage })));
const RecoveryPage = lazy(() => import("./pages/RecoveryPage").then((module) => ({ default: module.RecoveryPage })));
const ReportsPage = lazy(() => import("./pages/ReportsPage").then((module) => ({ default: module.ReportsPage })));
const StreamPage = lazy(() => import("./pages/StreamPage").then((module) => ({ default: module.StreamPage })));
const TelemetryPage = lazy(() => import("./pages/TelemetryPage").then((module) => ({ default: module.TelemetryPage })));
const TopologyPage = lazy(() => import("./pages/TopologyPage").then((module) => ({ default: module.TopologyPage })));

function RequireAuth({ children }: { children: React.ReactNode }) {
  const { session, loading } = useAuth();
  const location = useLocation();

  if (loading) return <LoadingState label="Restoring your session…" />;
  if (!session?.authenticated) {
    return <Navigate to="/login" replace state={{ from: `${location.pathname}${location.search}` }} />;
  }
  return <>{children}</>;
}

export function NotFoundPage() {
  return (
    <section className="not-found" aria-labelledby="not-found-title">
      <span className="not-found-code" aria-hidden="true">404</span>
      <h2 id="not-found-title">That route is not available</h2>
      <p>The address may have changed, or this page is not part of the current workspace.</p>
      <Link className="btn primary" to="/overview">Return to overview</Link>
    </section>
  );
}

export function App() {
  return (
    <Suspense fallback={<LoadingState label="Opening workspace…" />}>
    <Routes>
      <Route path="/" element={<HomePage />} />
      <Route path="/login" element={<LoginPage />} />
      <Route
        element={
          <RequireAuth>
            <Layout />
          </RequireAuth>
        }
      >
        <Route path="/overview" element={<OverviewPage />} />
        <Route path="/topology" element={<TopologyPage />} />
        <Route path="/devices" element={<DevicesPage />} />
        <Route path="/devices/:id" element={<DeviceDetailPage />} />
        <Route path="/telemetry" element={<TelemetryPage />} />
        <Route path="/stream" element={<StreamPage />} />
        <Route path="/incidents" element={<IncidentsPage />} />
        <Route path="/incidents/:id" element={<IncidentDetailPage />} />
        <Route path="/diagnosis" element={<DiagnosisPage />} />
        <Route path="/recovery" element={<RecoveryPage />} />
        <Route path="/copilot" element={<CopilotPage />} />
        <Route path="/reports" element={<ReportsPage />} />
        <Route path="/models" element={<ModelsPage />} />
        <Route path="/admin" element={<AdminPage />} />
        <Route path="*" element={<NotFoundPage />} />
      </Route>
    </Routes>
    </Suspense>
  );
}
