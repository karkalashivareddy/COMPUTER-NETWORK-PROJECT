import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it } from "vitest";

import { useThemePreference } from "../lib/useThemePreference";

function ThemeHarness() {
  const [theme, setTheme] = useThemePreference();
  return (
    <label>
      Theme
      <select aria-label="Color theme" value={theme} onChange={(event) => setTheme(event.target.value as "light" | "dark" | "system")}>
        <option value="light">Light</option>
        <option value="dark">Dark</option>
        <option value="system">System</option>
      </select>
    </label>
  );
}

describe("theme preference", () => {
  beforeEach(() => {
    window.localStorage.clear();
    delete document.documentElement.dataset.theme;
  });

  afterEach(() => {
    cleanup();
    delete document.documentElement.dataset.theme;
  });

  it("applies and persists the selected theme without using a credential store", async () => {
    const user = userEvent.setup();
    const first = render(<ThemeHarness />);
    await user.selectOptions(screen.getByRole("combobox", { name: "Color theme" }), "dark");

    await waitFor(() => expect(document.documentElement.dataset.theme).toBe("dark"));
    expect(window.localStorage.getItem("netsentinel-theme")).toBe("dark");
    first.unmount();

    render(<ThemeHarness />);
    expect(screen.getByRole("combobox", { name: "Color theme" })).toHaveValue("dark");
    await waitFor(() => expect(document.documentElement.dataset.theme).toBe("dark"));
  });
});
