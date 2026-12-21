"use client";

import { Button } from "@/components/ui/Button";
import { FormFieldError, FormValidation } from "@/components/ui/FormValidation";
import { useAuth } from "@/features/auth/hooks/useAuth";
import axiosInstance, { BACKEND_URL } from "@/lib/axios";
import axios from "axios";
import { Eye, EyeOff } from "lucide-react";
import Image from "next/image";
import Link from "next/link";
import { useRouter } from "next/navigation";
import React, { useEffect, useState } from "react";

type LoginFormErrors = {
  email?: string;
  password?: string;
};

const emailPattern = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

function validateLoginForm(email: string, password: string): LoginFormErrors {
  const errors: LoginFormErrors = {};
  const normalizedEmail = email.trim();

  if (!normalizedEmail) {
    errors.email = "Email is required.";
  } else if (!emailPattern.test(normalizedEmail)) {
    errors.email = "Enter a valid email address.";
  }

  if (!password) {
    errors.password = "Password is required.";
  }

  return errors;
}

export default function LoginPage() {
  const router = useRouter();
  const { login } = useAuth();

  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [formErrors, setFormErrors] = useState<LoginFormErrors>({});
  const [error, setError] = useState("");
  const [isLoading, setIsLoading] = useState(false);
  const [needsVerification, setNeedsVerification] = useState(false);

  useEffect(() => {
    const errorCode = new URLSearchParams(window.location.search).get("error");
    if (errorCode === "oauth_failed") {
      setError("Google login failed. Please try again.");
    }
  }, []);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const validationErrors = validateLoginForm(email, password);

    if (Object.keys(validationErrors).length > 0) {
      setFormErrors(validationErrors);
      setError("Please fix the highlighted fields.");
      setNeedsVerification(false);
      return;
    }

    setIsLoading(true);
    setError("");
    setFormErrors({});
    setNeedsVerification(false);

    try {
      const response = await axiosInstance.post("/auth/login", {
        email: email.trim(),
        password,
      });
      const { token, refreshToken, user } = response.data.result;

      login(token, refreshToken, user);
      router.push("/library");
    } catch (err: unknown) {
      const errorResponse = axios.isAxiosError<{
        message?: string;
        errorCode?: string;
      }>(err)
        ? err.response?.data
        : undefined;
      const message = errorResponse?.message;
      if (errorResponse?.errorCode === "EMAIL_NOT_VERIFIED") {
        setNeedsVerification(true);
      }
      const fallbackMessage =
        errorResponse?.errorCode === "EMAIL_NOT_VERIFIED"
          ? "Please verify your email before logging in."
          : "Invalid credentials. Please try again.";
      setError(message || fallbackMessage);
    } finally {
      setIsLoading(false);
    }
  };

  const handleGoogleLogin = () => {
    window.location.href = `${BACKEND_URL}/oauth2/authorization/google`;
  };

  return (
    <>
      <div className="mb-7 text-center lg:text-left space-y-1.5">
        <h1 className="text-[26px] lg:text-[28px] font-bold tracking-tight text-[#111827]">
          Sign in to ParroTalk
        </h1>
        <p className="text-[15px] text-[#4B5563]">
          <span className="lg:hidden">Dictation in the flow of light.</span>
          <span className="hidden lg:inline">Welcome back. Enter your details to continue.</span>
        </p>
      </div>

      <div className="space-y-5">
        <form onSubmit={handleSubmit} noValidate className="space-y-4">
          <FormValidation message={error}>
            {needsVerification ? (
              <Link
                href={`/check-email?email=${encodeURIComponent(email)}`}
                className="inline-flex text-[#036A3D] hover:text-[#02522F] underline underline-offset-4"
              >
                Resend verification email
              </Link>
            ) : null}
          </FormValidation>

          <div className="space-y-1.5">
            <label
              htmlFor="login-email"
              className="block text-[13px] font-medium text-[#374151]"
            >
              Email
            </label>
            <input
              id="login-email"
              type="email"
              autoComplete="email"
              value={email}
              onChange={(e) => {
                setEmail(e.target.value);
                setFormErrors((current) => ({ ...current, email: undefined }));
              }}
              placeholder="name@example.com"
              aria-invalid={Boolean(formErrors.email)}
              aria-describedby={formErrors.email ? "login-email-error" : undefined}
              className={`h-12 w-full rounded-xl bg-[#F9FAFB] border px-3.5 text-[16px] lg:text-[15px] text-[#111827] placeholder:text-[#6B7280] transition-colors focus:outline-none focus:bg-white focus:ring-2 ${
                formErrors.email
                  ? "border-red-400 focus:border-red-500 focus:ring-red-500/20"
                  : "border-[#E5E7EB] focus:border-[#036A3D] focus:ring-[#036A3D]/20"
              }`}
            />
            <FormFieldError id="login-email-error" message={formErrors.email} />
          </div>

          <div className="space-y-1.5">
            <div className="flex items-center justify-between gap-2">
              <label
                htmlFor="login-password"
                className="block text-[13px] font-medium text-[#374151]"
              >
                Password
              </label>
              <Link
                href="/forgot-password"
                className="text-[13px] font-medium text-[#036A3D] hover:text-[#02522F] transition-colors"
              >
                Forgot password?
              </Link>
            </div>
            <div className="relative">
              <input
                id="login-password"
                type={showPassword ? "text" : "password"}
                autoComplete="current-password"
                value={password}
                onChange={(e) => {
                  setPassword(e.target.value);
                  setFormErrors((current) => ({ ...current, password: undefined }));
                }}
                placeholder="••••••••"
                aria-invalid={Boolean(formErrors.password)}
                aria-describedby={formErrors.password ? "login-password-error" : undefined}
                className={`h-12 w-full rounded-xl bg-[#F9FAFB] border pl-3.5 pr-12 text-[16px] lg:text-[15px] text-[#111827] placeholder:text-[#6B7280] transition-colors focus:outline-none focus:bg-white focus:ring-2 ${
                  formErrors.password
                    ? "border-red-400 focus:border-red-500 focus:ring-red-500/20"
                    : "border-[#E5E7EB] focus:border-[#036A3D] focus:ring-[#036A3D]/20"
                }`}
              />
              <button
                type="button"
                onClick={() => setShowPassword((prev) => !prev)}
                aria-label={showPassword ? "Hide password" : "Show password"}
                className="absolute right-0.5 top-1/2 -translate-y-1/2 inline-flex h-11 w-11 items-center justify-center rounded-lg text-[#595959] hover:text-[#111827] focus:outline-none focus-visible:ring-2 focus-visible:ring-[#036A3D]"
              >
                {showPassword ? (
                  <EyeOff className="h-[18px] w-[18px]" aria-hidden="true" />
                ) : (
                  <Eye className="h-[18px] w-[18px]" aria-hidden="true" />
                )}
              </button>
            </div>
            <FormFieldError id="login-password-error" message={formErrors.password} />
          </div>

          <Button
            type="submit"
            variant="primary"
            fullWidth
            isLoading={isLoading}
            className="mt-2 h-12 rounded-xl bg-[#036A3D] hover:bg-[#025531] text-white text-[16px] font-semibold shadow-xs focus-visible:ring-[#036A3D]"
          >
            Sign In
          </Button>
        </form>

        <div className="relative py-0.5">
          <div className="absolute inset-0 flex items-center" aria-hidden="true">
            <div className="w-full border-t border-[#E5E7EB]" />
          </div>
          <div className="relative flex justify-center text-[13px]">
            <span className="bg-white px-3 text-[#595959]">or</span>
          </div>
        </div>

        <Button
          type="button"
          variant="outline"
          fullWidth
          onClick={handleGoogleLogin}
          className="h-12 rounded-xl bg-white border border-[#E5E7EB] hover:bg-[#F9FAFB] hover:border-[#D1D5DB] text-[#111827] text-[15px] font-medium shadow-none"
          leftIcon={
            <Image
              src="https://www.svgrepo.com/show/475656/google-color.svg"
              alt=""
              width={18}
              height={18}
            />
          }
        >
          Continue with Google
        </Button>

        <p className="pt-2 text-center text-[14px] text-[#4B5563]">
          Don&apos;t have an account?{" "}
          <Link
            href="/register"
            className="font-semibold text-[#036A3D] hover:text-[#02522F] underline-offset-4 hover:underline"
          >
            Sign up
          </Link>
        </p>
      </div>
    </>
  );
}
