import { fireEvent, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { describe, expect, it } from "vitest";

import { HomePage } from "../pages/HomePage";

describe("public product homepage", () => {
  it("explains the declared topology without presenting it as live state", () => {
    render(<MemoryRouter><HomePage /></MemoryRouter>);
    expect(screen.getByRole("heading", { name: /see the network/i })).toBeInTheDocument();
    expect(screen.getByRole("img", { name: /declared netsentinel lab topology/i })).toBeInTheDocument();
    expect(screen.getByText(/runtime state not asserted/i)).toBeInTheDocument();
    expect(screen.getByText(/runtime availability is environment-dependent/i)).toBeInTheDocument();
  });

  it("opens the small-screen navigation and closes it on Escape with focus returned", async () => {
    const user = userEvent.setup();
    render(<MemoryRouter><HomePage /></MemoryRouter>);
    const toggle = screen.getByRole("button", { name: "Open menu" });
    await user.click(toggle);
    expect(toggle).toHaveAttribute("aria-expanded", "true");
    fireEvent.keyDown(window, { key: "Escape" });
    expect(toggle).toHaveAttribute("aria-expanded", "false");
    expect(toggle).toHaveFocus();
  });
});
