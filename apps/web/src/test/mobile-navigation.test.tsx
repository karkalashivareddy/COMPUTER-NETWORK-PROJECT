import { fireEvent, render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { Layout } from "../components/Layout";

vi.mock("../context/AuthContext", () => ({
  useAuth: () => ({
    session: { authenticated: true, email: "operator@example.test", displayName: "Operator", roles: ["OPERATOR"] },
    logout: vi.fn(),
  }),
}));

vi.mock("../context/StreamContext", () => ({
  useStream: () => ({ state: "IDLE", events: [], lastEventAt: null, error: null, clear: vi.fn() }),
}));

describe("mobile console navigation", () => {
  beforeEach(() => {
    vi.spyOn(HTMLElement.prototype, "getClientRects").mockReturnValue({ length: 1 } as DOMRectList);
    window.matchMedia = vi.fn().mockImplementation((query: string) => ({
      matches: query === "(max-width: 980px)",
      media: query,
      onchange: null,
      addListener: vi.fn(),
      removeListener: vi.fn(),
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
      dispatchEvent: vi.fn(),
    }));
  });

  it("opens the drawer, traps focus at its ends, and returns focus after Escape", async () => {
    const user = userEvent.setup();
    render(
      <MemoryRouter initialEntries={["/overview"]}>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/overview" element={<h2>Overview content</h2>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );

    expect(screen.getByRole("link", { name: "Skip to main content" })).toHaveAttribute("href", "#app-main");
    expect(screen.getByRole("main")).toHaveAttribute("id", "app-main");

    const toggle = screen.getByRole("button", { name: "Open navigation" });
    await user.click(toggle);
    expect(toggle).toHaveAttribute("aria-expanded", "true");

    const close = within(screen.getByRole("complementary", { name: "Application navigation" })).getByRole("button", { name: "Close navigation" });
    expect(close).toHaveFocus();
    screen.getByRole("button", { name: /sign out/i }).focus();
    fireEvent.keyDown(window, { key: "Tab" });
    expect(close).toHaveFocus();

    fireEvent.keyDown(window, { key: "Escape" });
    expect(toggle).toHaveAttribute("aria-expanded", "false");
    expect(toggle).toHaveFocus();
  });
});
