import type { AnchorHTMLAttributes, ImgHTMLAttributes } from "react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import LoginPage from "@/app/(auth)/login/page";

vi.mock("next/navigation", () => ({
  useRouter: () => ({ push: vi.fn(), replace: vi.fn() }),
}));

vi.mock("next/image", () => ({
  default: ({
    fill: _fill,
    priority: _priority,
    ...props
  }: ImgHTMLAttributes<HTMLImageElement> & {
    fill?: boolean;
    priority?: boolean;
  }) => {
    void _fill;
    void _priority;
    return (
      // eslint-disable-next-line @next/next/no-img-element
      <img {...props} alt={props.alt ?? ""} />
    );
  },
}));

vi.mock("next/link", () => ({
  default: ({
    children,
    href,
    ...rest
  }: AnchorHTMLAttributes<HTMLAnchorElement> & { href: string }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));

vi.mock("@/features/auth/hooks/useAuth", () => ({
  useAuth: () => ({ login: vi.fn() }),
}));

describe("LoginPage OAuth registration_disabled handling", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    window.history.replaceState(null, "", "/login");
  });

  it("displays registration disabled message and strips error param from URL", async () => {
    window.history.replaceState(null, "", "/login?error=registration_disabled&from=oauth");
    const replaceSpy = vi.spyOn(window.history, "replaceState");

    render(<LoginPage />);

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "New user registration is currently disabled."
    );
    await waitFor(() => {
      expect(replaceSpy).toHaveBeenCalledWith(null, "", "/login?from=oauth");
    });
  });

  it("formats valid future UTC opensAt timestamp and strips error/opensAt params", async () => {
    const futureIso = new Date(Date.now() + 24 * 60 * 60 * 1000).toISOString();
    window.history.replaceState(
      null,
      "",
      `/login?error=registration_disabled&opensAt=${encodeURIComponent(futureIso)}`
    );
    const replaceSpy = vi.spyOn(window.history, "replaceState");

    render(<LoginPage />);

    const alert = await screen.findByRole("alert");
    expect(alert).toHaveTextContent(
      "New user registration is currently disabled. Registration opens at"
    );
    expect(alert).toHaveTextContent(new Date(futureIso).toLocaleString());
    await waitFor(() => {
      expect(replaceSpy).toHaveBeenCalledWith(null, "", "/login");
    });
  });

  it("falls back to generic disabled message when opensAt is malformed or in the past", async () => {
    const pastIso = new Date(Date.now() - 60 * 60 * 1000).toISOString();
    window.history.replaceState(
      null,
      "",
      `/login?error=registration_disabled&opensAt=${encodeURIComponent(pastIso)}`
    );

    const { unmount } = render(<LoginPage />);
    const pastAlert = await screen.findByRole("alert");
    expect(pastAlert).toHaveTextContent("New user registration is currently disabled.");
    expect(pastAlert).not.toHaveTextContent("Registration opens at");
    unmount();

    window.history.replaceState(
      null,
      "",
      "/login?error=registration_disabled&opensAt=1"
    );
    render(<LoginPage />);
    const invalidAlert = await screen.findByRole("alert");
    expect(invalidAlert).toHaveTextContent("New user registration is currently disabled.");
    expect(invalidAlert).not.toHaveTextContent("Registration opens at");
  });
});
