import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { MemoryRouter } from "react-router-dom";

const authBootstrap = vi.hoisted(() => ({
  session: vi.fn(),
  csrf: vi.fn(),
}));

vi.mock("../lib/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/api")>();
  return {
    ...actual,
    ensureCsrf: authBootstrap.csrf,
    api: {
      ...actual.api,
      auth: { ...actual.api.auth, session: authBootstrap.session },
    },
  };
});

import { App } from "../App";
import { AuthProvider } from "../context/AuthContext";
import { StreamProvider } from "../context/StreamContext";
import { ApiRequestError } from "../lib/api";

function renderApp(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AuthProvider>
        <StreamProvider>
          <App />
        </StreamProvider>
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe("public routes during authentication outages", () => {
  beforeEach(() => {
    authBootstrap.session.mockImplementation(() => new Promise(() => {}));
    authBootstrap.csrf.mockImplementation(() => new Promise(() => {}));
  });

  afterEach(() => {
    cleanup();
    vi.clearAllMocks();
  });

  it("renders the public landing page while session and CSRF requests are pending", () => {
    renderApp("/");
    expect(screen.getByRole("heading", { name: /see the network/i })).toBeInTheDocument();
  });

  it("renders the login form while session and CSRF requests are pending", () => {
    renderApp("/login");
    expect(screen.getByText("Sign in")).toBeInTheDocument();
    expect(screen.getByRole("main")).toBeInTheDocument();
  });

  it("keeps protected routes guarded and reports an unavailable session service", async () => {
    authBootstrap.session.mockRejectedValue(new ApiRequestError(503, "UNAVAILABLE", "busy"));
    renderApp("/overview");

    expect(await screen.findByText("Sign in")).toBeInTheDocument();
    expect(screen.getByText("Authentication service unavailable")).toBeInTheDocument();
    expect(screen.getByText(/session status could not be verified/i)).toBeInTheDocument();
  });
});
