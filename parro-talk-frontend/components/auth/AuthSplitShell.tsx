"use client";

import Image from "next/image";
import Link from "next/link";
import { usePathname } from "next/navigation";
import React, { useEffect, useState } from "react";

type ShowcaseFeature = {
  id: string;
  label: string;
  caption: string;
  image: string;
};

const SHOWCASE_FEATURES: ShowcaseFeature[] = [
  {
    id: "dictation",
    label: "Dictation",
    caption: "Sharpen your ear with real videos, smart looping, and instant accuracy feedback.",
    image: "/images/auth/feature-dictation.jpg",
  },
  {
    id: "listening",
    label: "Listening",
    caption: "Practice full IELTS Listening tests in an authentic exam interface with instant review.",
    image: "/images/auth/feature-listening.jpg",
  },
  {
    id: "reading",
    label: "Reading",
    caption: "Read IELTS passages actively—highlight evidence, take notes, and look up words inline.",
    image: "/images/auth/feature-reading.jpg",
  },
  {
    id: "writing",
    label: "Writing",
    caption: "Refine your essays with AI guidance and targeted rewrites tailored to your target band.",
    image: "/images/auth/feature-writing.jpg",
  },
  {
    id: "vocab",
    label: "Vocabulary lookup",
    caption: "Explore meanings, collocations, and AI context—then save words to your personal lists.",
    image: "/images/auth/feature-vocab.jpg",
  },
];

export function AuthSplitShell({ children }: { children: React.ReactNode }) {
  const pathname = usePathname();
  const isSplitRoute = pathname === "/login" || pathname === "/register";

  const [featureIndex, setFeatureIndex] = useState(0);
  const [isShowcasePaused, setIsShowcasePaused] = useState(false);

  useEffect(() => {
    if (!isSplitRoute || isShowcasePaused) {
      return;
    }

    const prefersReducedMotion = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    if (prefersReducedMotion) {
      return;
    }

    const timer = window.setInterval(() => {
      setFeatureIndex((prev) => (prev + 1) % SHOWCASE_FEATURES.length);
    }, 3500);

    return () => {
      window.clearInterval(timer);
    };
  }, [isSplitRoute, isShowcasePaused]);

  if (!isSplitRoute) {
    return <>{children}</>;
  }

  const activeFeature = SHOWCASE_FEATURES[featureIndex];
  const transitionClass =
    pathname === "/register" ? "animate-auth-enter-right" : "animate-auth-enter-left";

  return (
    <div className="min-h-dvh lg:h-dvh lg:overflow-hidden bg-white lg:grid lg:grid-cols-2 font-sans text-[#111827]">
      {/* Persistent Desktop Left Showcase Panel */}
      <aside className="hidden lg:flex flex-col justify-between bg-[#EAF3ED] p-8 xl:p-10 relative overflow-hidden">
        <div className="relative z-10">
          <Link
            href="/"
            className="inline-flex items-center focus:outline-none focus-visible:ring-2 focus-visible:ring-[#036A3D] rounded-lg"
          >
            <Image
              src="/logo_long.png"
              alt="ParroTalk"
              width={240}
              height={64}
              className="h-12 xl:h-14 w-auto object-contain"
              priority
            />
          </Link>
        </div>

        <div className="relative z-10 mx-auto w-full max-w-[440px] flex flex-col items-center text-center space-y-4 xl:space-y-5">
          <div className="relative w-56 h-56 xl:w-72 xl:h-72">
            <Image
              key={activeFeature.id}
              src={activeFeature.image}
              alt={`${activeFeature.label} illustration`}
              fill
              sizes="320px"
              className="object-contain mix-blend-multiply transition-opacity duration-500 ease-[cubic-bezier(0.32,0.72,0,1)] motion-reduce:transition-none"
              priority
            />
          </div>

          <div
            key={activeFeature.id}
            className="space-y-1.5 min-h-[60px] transition-opacity duration-500 ease-[cubic-bezier(0.32,0.72,0,1)] motion-reduce:transition-none"
          >
            <h2 className="text-[24px] font-bold tracking-tight text-[#111827]">
              {activeFeature.label}
            </h2>
            <p className="text-[15px] text-[#3E4941]">
              {activeFeature.caption}
            </p>
          </div>

          <div className="flex flex-wrap items-center justify-center gap-2">
            {SHOWCASE_FEATURES.map((feature, idx) => {
              const isActive = idx === featureIndex;
              return (
                <button
                  key={feature.id}
                  type="button"
                  onClick={() => {
                    setFeatureIndex(idx);
                    setIsShowcasePaused(true);
                  }}
                  className={`rounded-full px-3.5 py-1.5 text-[13px] font-medium transition-all duration-300 ease-[cubic-bezier(0.32,0.72,0,1)] focus:outline-none focus-visible:ring-2 focus-visible:ring-[#036A3D] ${
                    isActive
                      ? "bg-[#036A3D] text-white shadow-xs"
                      : "bg-white/70 text-[#3E4941] hover:bg-white"
                  }`}
                >
                  {feature.label}
                </button>
              );
            })}
          </div>
        </div>

        <div className="relative z-10 h-6" aria-hidden="true" />
      </aside>

      {/* Right Auth Form Panel with Directional Transition */}
      <main className="flex min-h-dvh lg:h-dvh lg:overflow-y-auto flex-col justify-between px-6 py-5 sm:px-8 lg:px-12 lg:py-6 bg-white overflow-x-hidden">
        <div className="hidden lg:block" aria-hidden="true" />

        <div key={pathname} className={`mx-auto w-full max-w-[400px] my-auto ${transitionClass}`}>
          <div className="mb-4 flex justify-center lg:hidden">
            <Image
              src="/logo_long.png"
              alt="ParroTalk"
              width={200}
              height={56}
              className="h-11 w-auto object-contain"
              priority
            />
          </div>

          {children}
        </div>

        <footer className="mt-4 lg:mt-5 text-center space-y-1">
          <div className="flex flex-wrap items-center justify-center gap-x-3 gap-y-1 text-[13px] text-[#595959]">
            <Link href="#" className="hover:text-[#111827] transition-colors">
              Privacy Policy
            </Link>
            <span aria-hidden="true">·</span>
            <Link href="#" className="hover:text-[#111827] transition-colors">
              Terms of Service
            </Link>
            <span aria-hidden="true">·</span>
            <Link href="#" className="hover:text-[#111827] transition-colors">
              Help Center
            </Link>
          </div>
          <p className="text-[12px] text-[#6B7280]">© 2026 ParroTalk</p>
        </footer>
      </main>
    </div>
  );
}
