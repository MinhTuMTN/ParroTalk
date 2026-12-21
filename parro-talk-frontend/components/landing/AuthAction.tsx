"use client";

import { Button } from "@/components/ui/Button";
import { LogOut, Shield, User as UserIcon } from "lucide-react";
import Link from "next/link";
import { useEffect, useRef, useState } from "react";

export type AuthUser = {
  fullName?: string | null;
  role?: string | null;
};

export interface AuthActionProps {
  user?: AuthUser | null;
  isAuthenticated: boolean;
  logout: () => void;
  /** Optional UI language for guest links */
  lang?: "vi" | "en";
  /** When true, renders stacked full-width buttons suitable for mobile menus */
  compact?: boolean;
  /** Optional callback triggered when an item is clicked (e.g. closing mobile drawer) */
  onItemClick?: () => void;
}

export function AuthAction({
  user,
  isAuthenticated,
  logout,
  lang = "vi",
  compact = false,
  onItemClick,
}: AuthActionProps) {
  const [isOpen, setIsOpen] = useState(false);
  const menuRef = useRef<HTMLDivElement | null>(null);

  // Close dropdown on outside click
  useEffect(() => {
    if (!isOpen) return;

    const handleClickOutside = (event: MouseEvent) => {
      if (menuRef.current && !menuRef.current.contains(event.target as Node)) {
        setIsOpen(false);
      }
    };

    document.addEventListener("mousedown", handleClickOutside);
    return () => document.removeEventListener("mousedown", handleClickOutside);
  }, [isOpen]);

  const handleLogout = () => {
    logout();
    setIsOpen(false);
    onItemClick?.();
  };

  const handleLinkClick = () => {
    setIsOpen(false);
    onItemClick?.();
  };

  // --- 1. GUEST STATE (NOT AUTHENTICATED) ---
  if (!isAuthenticated) {
    const signInLabel = lang === "en" ? "Sign in" : "Đăng nhập";
    const signUpLabel = lang === "en" ? "Get Started" : "Bắt đầu học";

    if (compact) {
      return (
        <div className="grid gap-2">
          <Link
            href="/login"
            onClick={onItemClick}
            className="flex h-11 w-full items-center justify-center rounded-xl border border-[#E5E7EB] bg-white text-sm font-medium text-[#111827]"
          >
            {signInLabel}
          </Link>
          <Link
            href="/register"
            onClick={onItemClick}
            className="flex h-11 w-full items-center justify-center rounded-xl bg-[#036A3D] hover:bg-[#025531] text-sm font-semibold text-white transition-colors"
          >
            {signUpLabel}
          </Link>
        </div>
      );
    }

    return (
      <div className="flex items-center gap-2.5">
        <Link
          href="/login"
          className="px-3 py-2 text-[14px] font-medium text-[#374151] transition-colors hover:text-[#036A3D]"
        >
          {signInLabel}
        </Link>
        <Link
          href="/register"
          className="inline-flex h-10 items-center justify-center rounded-xl bg-[#036A3D] hover:bg-[#025531] px-4 text-[14px] font-semibold text-white transition-colors shadow-xs"
        >
          {signUpLabel}
        </Link>
      </div>
    );
  }

  // --- 2. AUTHENTICATED STATE - MOBILE (COMPACT) ---
  if (compact) {
    return (
      <div className="grid gap-2">
        {user?.role === "ADMIN" && (
          <Link
            href="/admin"
            onClick={handleLinkClick}
            className="flex items-center gap-2 rounded-xl bg-emerald-50 px-4 py-2.5 text-sm font-bold text-emerald-800"
          >
            <Shield size={16} /> Trang Admin
          </Link>
        )}
        <Button
          variant="ghost"
          size="sm"
          fullWidth
          onClick={handleLogout}
          leftIcon={<LogOut size={16} />}
          className="justify-start rounded-xl bg-rose-50 px-4 py-2.5 text-sm font-bold text-rose-600 hover:bg-rose-100 hover:text-rose-700"
        >
          Đăng xuất
        </Button>
      </div>
    );
  }

  // --- 3. AUTHENTICATED STATE - DESKTOP (DROPDOWN MENU) ---
  return (
    <div className="relative" ref={menuRef}>
      <button
        type="button"
        onClick={() => setIsOpen((prev) => !prev)}
        className="flex items-center gap-2 rounded-xl border border-slate-200 bg-white px-3 py-1.5 shadow-sm transition hover:border-emerald-300"
      >
        <span className="flex h-8 w-8 items-center justify-center rounded-full bg-emerald-100 text-xs font-black uppercase text-emerald-800">
          {user?.fullName?.charAt(0) || <UserIcon size={14} />}
        </span>
        <span className="max-w-28 truncate text-sm font-bold text-slate-700">
          {user?.fullName || "Tài khoản"}
        </span>
      </button>

      {isOpen && (
        <div className="absolute right-0 mt-2 w-52 rounded-2xl border border-slate-200 bg-white p-1.5 shadow-xl shadow-slate-900/10">
          {user?.role === "ADMIN" && (
            <Link
              href="/admin"
              onClick={handleLinkClick}
              className="flex items-center gap-2.5 rounded-xl px-3 py-2.5 text-sm font-bold text-emerald-800 hover:bg-emerald-50"
            >
              <Shield size={16} /> Trang Admin
            </Link>
          )}
          <Button
            variant="ghost"
            size="sm"
            fullWidth
            onClick={handleLogout}
            leftIcon={<LogOut size={16} />}
            className="justify-start rounded-xl px-3 py-2.5 text-sm font-bold text-rose-600 hover:bg-rose-50 hover:text-rose-700"
          >
            Đăng xuất
          </Button>
        </div>
      )}
    </div>
  );
}
