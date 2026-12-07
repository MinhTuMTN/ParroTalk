"use client";

import { useAuth } from "@/features/auth/hooks/useAuth";
import { useUserSettings } from "@/features/settings/hooks/useUserSettings";
import { getSettingsCopy } from "@/features/settings/types";
import {
  BarChart3,
  BrainCircuit,
  Boxes,
  FileText,
  KeyRound,
  LayoutDashboard,
  LogOut,
  PanelLeftClose,
  PanelLeftOpen,
  Settings,
  Tags,
  UsersRound,
  BookType,
  Layers,
  GraduationCap
} from "lucide-react";
import Image from "next/image";
import Link from "next/link";
import { usePathname } from "next/navigation";

type SidebarProps = {
  collapsed: boolean;
  onToggle: () => void;
  isMobileMenuOpen?: boolean;
  onMobileClose?: () => void;
};

type SidebarItem = {
  icon: typeof LayoutDashboard;
  label: string;
  path?: string;
  active?: boolean;
  disabled?: boolean;
};

export default function Sidebar({
  collapsed,
  onToggle,
  isMobileMenuOpen,
  onMobileClose,
}: SidebarProps) {
  const pathname = usePathname();
  const { logout } = useAuth();
  const { settings } = useUserSettings();
  const navCopy = getSettingsCopy(settings.uiLanguage).nav;
  const isMobileOpen = isMobileMenuOpen ?? !collapsed;

  const menuItems: SidebarItem[] = [
    {
      icon: LayoutDashboard,
      label: "Dashboard",
      path: "/admin",
      active: pathname === "/admin",
    },
    {
      icon: FileText,
      label: "Lessons",
      path: "/admin/lessons",
      active: pathname.startsWith("/admin/lessons"),
    },
    {
      icon: Layers,
      label: "Library Sections",
      path: "/admin/library/sections",
      active:
        pathname.startsWith("/admin/library/sections") ||
        pathname.startsWith("/admin/sections"),
    },
    {
      icon: UsersRound,
      label: "Users",
      path: "/admin/users",
      active: pathname.startsWith("/admin/users"),
    },
    {
      icon: Boxes,
      label: "Categories",
      path: "/admin/categories",
      active: pathname.startsWith("/admin/categories"),
    },
    {
      icon: Tags,
      label: "Tags",
      path: "/admin/tags",
      active: pathname.startsWith("/admin/tags"),
    },
    {
      icon: BookType,
      label: "Vocabularies",
      path: "/admin/vocabularies",
      active: pathname.startsWith("/admin/vocabularies"),
    },
    {
      icon: GraduationCap,
      label: "IELTS Prompts",
      path: "/admin/ielts-writing",
      active: pathname.startsWith("/admin/ielts-writing"),
    },
    {
      icon: KeyRound,
      label: "AI API Keys",
      path: "/admin/ai-keys",
      active: pathname.startsWith("/admin/ai-keys"),
    },
    {
      icon: BrainCircuit,
      label: "AI Usage",
      path: "/admin/ai-usage",
      active: pathname.startsWith("/admin/ai-usage"),
    },
    {
      icon: BarChart3,
      label: "Reports",
      path: "/admin/reports",
      active: pathname.startsWith("/admin/reports"),
    },
    {
      icon: Settings,
      label: navCopy.settings,
      path: "/settings",
      active: pathname.startsWith("/settings"),
    },
  ];

  return (
    <aside
      className={`fixed inset-y-0 left-0 top-0 z-[70] flex h-screen flex-col border-r border-gray-100 dark:border-slate-800 bg-white dark:bg-slate-900 shadow-2xl transition-all duration-300 lg:sticky lg:shadow-none ${isMobileOpen ? "translate-x-0" : "-translate-x-full"
        } ${collapsed ? "lg:w-20" : "lg:w-64"
        } w-[280px] sm:w-[320px] lg:translate-x-0`
      }
    >
      <div className={`p-6 ${collapsed ? "flex flex-col items-center" : ""}`}>
        <div
          className={`mb-10 flex ${collapsed ? "flex-col items-center gap-4" : "items-center justify-between"
            }`}
        >
          <Link href="/library" className="outline-none">
            {collapsed ? (
              <div className="relative h-14 w-14">
                <Image
                  src="/logo.png"
                  alt="ParroTalk Logo"
                  fill
                  sizes="56px"
                  priority
                  className="object-contain"
                />
              </div>
            ) : (
              <div className="relative h-16 w-44">
                <Image
                  src="/logo_long.png"
                  alt="ParroTalk Logo"
                  fill
                  sizes="176px"
                  priority
                  className="object-contain object-left"
                />
              </div>
            )}
          </Link>

          <button
            onClick={onToggle}
            className="hidden rounded-xl p-2 text-gray-400 dark:text-slate-400 transition-all hover:bg-gray-100 dark:hover:bg-slate-800 active:scale-90 lg:flex"
            aria-label={collapsed ? "Expand sidebar" : "Collapse sidebar"}
          >
            {collapsed ? <PanelLeftOpen size={20} /> : <PanelLeftClose size={20} />}
          </button>

          <button
            onClick={onMobileClose ?? onToggle}
            className="rounded-xl p-2 text-gray-400 dark:text-slate-400 transition-all hover:bg-gray-100 dark:hover:bg-slate-800 active:scale-90 lg:hidden"
            aria-label="Close sidebar"
          >
            <PanelLeftClose size={20} />
          </button>
        </div>

        <nav className={`flex flex-col gap-2 ${collapsed ? "items-center" : ""}`}>
          {menuItems.map((item) =>
            item.path ? (
              <Link
                key={item.path}
                href={item.path}
                prefetch={false}
                title={collapsed ? item.label : ""}
                onClick={onMobileClose}
                className={`group relative flex items-center gap-4 rounded-xl px-3 py-2.5 font-bold transition-all ${item.active
                  ? "bg-emerald-50 text-emerald-700 dark:bg-emerald-950/60 dark:text-emerald-300"
                  : "text-slate-500 dark:text-slate-400 hover:bg-emerald-50 dark:hover:bg-emerald-950/40 hover:text-emerald-700 dark:hover:text-emerald-300"
                  } ${collapsed ? "h-10 w-10 justify-center p-0" : ""}`}
              >
                <item.icon size={20} className="shrink-0" />
                {!collapsed && <span className="text-sm">{item.label}</span>}
              </Link>
            ) : (
              <button
                key={item.label}
                type="button"
                disabled={item.disabled}
                title={collapsed ? item.label : ""}
                className={`flex items-center gap-4 rounded-xl px-3 py-2.5 font-bold text-slate-400 dark:text-slate-500 ${collapsed ? "h-10 w-10 justify-center p-0" : ""
                  }`}
              >
                <item.icon size={20} className="shrink-0" />
                {!collapsed && <span className="text-sm">{item.label}</span>}
              </button>
            ),
          )}
        </nav>
      </div>

      <div className={`mt-auto flex flex-col gap-4 p-6 ${collapsed ? "items-center" : ""}`}>
        <button
          type="button"
          onClick={logout}
          className={`
            flex items-center gap-4 font-bold text-gray-400 dark:text-slate-400 transition-all hover:text-red-500 dark:hover:text-red-400 ${collapsed ? "h-10 w-10 justify-center" : "px-4 py-2 text-sm"
            }`}
        >
          <LogOut size={20} className="shrink-0" />
          {!collapsed && navCopy.logout}
        </button>
      </div>
    </aside>
  );
}

