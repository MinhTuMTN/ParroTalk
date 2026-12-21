"use client";

import { Button } from "@/components/ui/Button";
import { FormFieldError, FormValidation } from "@/components/ui/FormValidation";
import axiosInstance, { BACKEND_URL } from "@/lib/axios";
import axios from "axios";
import { Eye, EyeOff } from "lucide-react";
import Image from "next/image";
import Link from "next/link";
import { useRouter } from "next/navigation";
import React, { useState } from "react";

type RegisterFormErrors = {
  fullName?: string;
  email?: string;
  password?: string;
  confirmPassword?: string;
};

const emailPattern = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const minPasswordLength = 6;

function validateRegisterForm(
  fullName: string,
  email: string,
  password: string,
  confirmPassword: string
): RegisterFormErrors {
  const errors: RegisterFormErrors = {};
  const normalizedName = fullName.trim();
  const normalizedEmail = email.trim();

  if (!normalizedName) {
    errors.fullName = "Full name is required.";
  }

  if (!normalizedEmail) {
    errors.email = "Email is required.";
  } else if (!emailPattern.test(normalizedEmail)) {
    errors.email = "Enter a valid email address.";
  }

  if (!password) {
    errors.password = "Password is required.";
  } else if (password.length < minPasswordLength) {
    errors.password = `Password must be at least ${minPasswordLength} characters.`;
  }

  if (!confirmPassword) {
    errors.confirmPassword = "Please confirm your password.";
  } else if (password && password !== confirmPassword) {
    errors.confirmPassword = "Passwords do not match.";
  }

  return errors;
}

export default function RegisterPage() {
  const router = useRouter();

  const [fullName, setFullName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [showConfirmPassword, setShowConfirmPassword] = useState(false);
  const [formErrors, setFormErrors] = useState<RegisterFormErrors>({});
  const [error, setError] = useState("");
  const [isLoading, setIsLoading] = useState(false);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const validationErrors = validateRegisterForm(fullName, email, password, confirmPassword);

    if (Object.keys(validationErrors).length > 0) {
      setFormErrors(validationErrors);
      setError("Please fix the highlighted fields.");
      return;
    }

    setIsLoading(true);
    setError("");
    setFormErrors({});

    try {
      const normalizedEmail = email.trim();
      await axiosInstance.post("/auth/register", {
        fullName: fullName.trim(),
        email: normalizedEmail,
        password,
      });
      router.push(`/check-email?email=${encodeURIComponent(normalizedEmail)}`);
    } catch (err: unknown) {
      const message = axios.isAxiosError<{ message?: string }>(err)
        ? err.response?.data?.message
        : undefined;
      setError(message || "Registration failed. Please try again.");
    } finally {
      setIsLoading(false);
    }
  };

  const handleGoogleLogin = () => {
    window.location.href = `${BACKEND_URL}/oauth2/authorization/google`;
  };

  return (
    <>
      <div className="mb-4 lg:mb-5 text-center lg:text-left space-y-1">
        <h1 className="text-[26px] lg:text-[28px] font-bold tracking-tight text-[#111827]">
          Create your account
        </h1>
        <p className="text-[14px] lg:text-[15px] text-[#4B5563]">
          Start your English dictation journey with ParroTalk.
        </p>
      </div>

      <div className="space-y-3.5">
        <form onSubmit={handleSubmit} noValidate className="space-y-3">
          <FormValidation message={error} />

          <div className="space-y-1">
            <label
              htmlFor="register-full-name"
              className="block text-[13px] font-medium text-[#374151]"
            >
              Full name
            </label>
            <input
              id="register-full-name"
              type="text"
              autoComplete="name"
              value={fullName}
              onChange={(e) => {
                setFullName(e.target.value);
                setFormErrors((current) => ({ ...current, fullName: undefined }));
              }}
              placeholder="Enter your name"
              aria-invalid={Boolean(formErrors.fullName)}
              aria-describedby={formErrors.fullName ? "register-full-name-error" : undefined}
              className={`h-11 w-full rounded-xl bg-[#F9FAFB] border px-3.5 text-[16px] lg:text-[15px] text-[#111827] placeholder:text-[#6B7280] transition-colors focus:outline-none focus:bg-white focus:ring-2 ${
                formErrors.fullName
                  ? "border-red-400 focus:border-red-500 focus:ring-red-500/20"
                  : "border-[#E5E7EB] focus:border-[#036A3D] focus:ring-[#036A3D]/20"
              }`}
            />
            <FormFieldError id="register-full-name-error" message={formErrors.fullName} />
          </div>

          <div className="space-y-1">
            <label
              htmlFor="register-email"
              className="block text-[13px] font-medium text-[#374151]"
            >
              Email
            </label>
            <input
              id="register-email"
              type="email"
              autoComplete="email"
              value={email}
              onChange={(e) => {
                setEmail(e.target.value);
                setFormErrors((current) => ({ ...current, email: undefined }));
              }}
              placeholder="name@example.com"
              aria-invalid={Boolean(formErrors.email)}
              aria-describedby={formErrors.email ? "register-email-error" : undefined}
              className={`h-11 w-full rounded-xl bg-[#F9FAFB] border px-3.5 text-[16px] lg:text-[15px] text-[#111827] placeholder:text-[#6B7280] transition-colors focus:outline-none focus:bg-white focus:ring-2 ${
                formErrors.email
                  ? "border-red-400 focus:border-red-500 focus:ring-red-500/20"
                  : "border-[#E5E7EB] focus:border-[#036A3D] focus:ring-[#036A3D]/20"
              }`}
            />
            <FormFieldError id="register-email-error" message={formErrors.email} />
          </div>

          <div className="space-y-1">
            <label
              htmlFor="register-password"
              className="block text-[13px] font-medium text-[#374151]"
            >
              Password
            </label>
            <div className="relative">
              <input
                id="register-password"
                type={showPassword ? "text" : "password"}
                autoComplete="new-password"
                value={password}
                onChange={(e) => {
                  setPassword(e.target.value);
                  setFormErrors((current) => ({ ...current, password: undefined }));
                }}
                placeholder="At least 6 characters"
                aria-invalid={Boolean(formErrors.password)}
                aria-describedby={formErrors.password ? "register-password-error" : undefined}
                className={`h-11 w-full rounded-xl bg-[#F9FAFB] border pl-3.5 pr-12 text-[16px] lg:text-[15px] text-[#111827] placeholder:text-[#6B7280] transition-colors focus:outline-none focus:bg-white focus:ring-2 ${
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
            <FormFieldError id="register-password-error" message={formErrors.password} />
          </div>

          <div className="space-y-1">
            <label
              htmlFor="register-confirm-password"
              className="block text-[13px] font-medium text-[#374151]"
            >
              Confirm password
            </label>
            <div className="relative">
              <input
                id="register-confirm-password"
                type={showConfirmPassword ? "text" : "password"}
                autoComplete="new-password"
                value={confirmPassword}
                onChange={(e) => {
                  setConfirmPassword(e.target.value);
                  setFormErrors((current) => ({ ...current, confirmPassword: undefined }));
                }}
                placeholder="••••••••"
                aria-invalid={Boolean(formErrors.confirmPassword)}
                aria-describedby={
                  formErrors.confirmPassword ? "register-confirm-password-error" : undefined
                }
                className={`h-11 w-full rounded-xl bg-[#F9FAFB] border pl-3.5 pr-12 text-[16px] lg:text-[15px] text-[#111827] placeholder:text-[#6B7280] transition-colors focus:outline-none focus:bg-white focus:ring-2 ${
                  formErrors.confirmPassword
                    ? "border-red-400 focus:border-red-500 focus:ring-red-500/20"
                    : "border-[#E5E7EB] focus:border-[#036A3D] focus:ring-[#036A3D]/20"
                }`}
              />
              <button
                type="button"
                onClick={() => setShowConfirmPassword((prev) => !prev)}
                aria-label={showConfirmPassword ? "Hide confirm password" : "Show confirm password"}
                className="absolute right-0.5 top-1/2 -translate-y-1/2 inline-flex h-11 w-11 items-center justify-center rounded-lg text-[#595959] hover:text-[#111827] focus:outline-none focus-visible:ring-2 focus-visible:ring-[#036A3D]"
              >
                {showConfirmPassword ? (
                  <EyeOff className="h-[18px] w-[18px]" aria-hidden="true" />
                ) : (
                  <Eye className="h-[18px] w-[18px]" aria-hidden="true" />
                )}
              </button>
            </div>
            <FormFieldError
              id="register-confirm-password-error"
              message={formErrors.confirmPassword}
            />
          </div>

          <Button
            type="submit"
            variant="primary"
            fullWidth
            isLoading={isLoading}
            className="mt-1 h-11 rounded-xl bg-[#036A3D] hover:bg-[#025531] text-white text-[15px] lg:text-[16px] font-semibold shadow-xs focus-visible:ring-[#036A3D]"
          >
            Create Account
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
          className="h-11 rounded-xl bg-white border border-[#E5E7EB] hover:bg-[#F9FAFB] hover:border-[#D1D5DB] text-[#111827] text-[15px] font-medium shadow-none"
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

        <p className="pt-1 text-center text-[14px] text-[#4B5563]">
          Already have an account?{" "}
          <Link
            href="/login"
            className="font-semibold text-[#036A3D] hover:text-[#02522F] underline-offset-4 hover:underline"
          >
            Sign in
          </Link>
        </p>
      </div>
    </>
  );
}
