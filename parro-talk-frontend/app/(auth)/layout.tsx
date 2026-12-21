import { AuthSplitShell } from "@/components/auth/AuthSplitShell";
import React from "react";

export default function AuthLayout({ children }: { children: React.ReactNode }) {
  return <AuthSplitShell>{children}</AuthSplitShell>;
}
