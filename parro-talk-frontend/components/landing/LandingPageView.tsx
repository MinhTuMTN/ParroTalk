"use client";

import { useAuth } from "@/features/auth/hooks/useAuth";
import {
  ArrowRight,
  BookmarkCheck,
  Check,
  ChevronDown,
  Clock,
  Highlighter,
  Menu,
  Play,
  Sparkles,
  Volume2,
  X,
} from "lucide-react";
import Image from "next/image";
import Link from "next/link";
import { useState } from "react";
import { AuthAction } from "./AuthAction";
import { MobileBottomNav } from "./MobileBottomNav";
import {
  LANDING_COPY,
  type LandingLang,
  type SkillId,
} from "./landingContent";

function SkillShowcasePreview({ skillId, lang }: { skillId: SkillId; lang: LandingLang }) {
  switch (skillId) {
    case "dictation":
      return (
        <div className="rounded-2xl border border-black/[0.06] bg-[#F5F7F6] p-5 sm:p-6 space-y-4">
          <div className="flex items-center justify-between gap-3">
            <div className="flex items-center gap-3">
              <span className="inline-flex h-10 w-10 items-center justify-center rounded-full bg-[#036A3D] text-white shrink-0">
                <Play className="h-4 w-4 fill-current ml-0.5" aria-hidden="true" />
              </span>
              <div>
                <p className="text-[14px] font-semibold text-[#111827]">
                  TED-Ed · The flow of light
                </p>
                <p className="text-[12px] text-[#595959]">0.85x · Loop Sentence #4</p>
              </div>
            </div>
            <span className="rounded-full bg-white px-3 py-1 text-[12px] font-semibold text-[#036A3D] border border-black/[0.06]">
              98% Accuracy
            </span>
          </div>

          <div className="flex items-center gap-1 h-7 px-1" aria-hidden="true">
            {[10, 18, 14, 24, 16, 22, 12, 26, 18, 12, 20, 15, 22, 11, 17, 13, 19, 14, 10, 15, 12, 18].map(
              (h, i) => (
                <span
                  key={i}
                  style={{ height: `${h}px` }}
                  className={`w-1 rounded-full ${i < 13 ? "bg-[#036A3D]" : "bg-[#C2DFCD]"}`}
                />
              )
            )}
          </div>

          <div className="rounded-xl bg-white p-4 border border-black/[0.05] space-y-2.5">
            <p className="text-[12px] font-medium text-[#595959]">
              {lang === "vi" ? "Câu bạn vừa gõ:" : "Your dictation:"}
            </p>
            <p className="text-[15px] leading-relaxed text-[#111827] font-medium">
              Light travels in{" "}
              <span className="rounded bg-[#EAF3ED] px-1.5 py-0.5 text-[#036A3D] font-semibold">
                continuous waves
              </span>{" "}
              across empty space.
            </p>
          </div>
        </div>
      );

    case "listening":
      return (
        <div className="rounded-2xl border border-black/[0.06] bg-[#F5F7F6] p-5 sm:p-6 space-y-4">
          <div className="flex items-center justify-between gap-3 border-b border-black/[0.06] pb-3">
            <div className="flex items-center gap-2 text-[13px] font-semibold text-[#111827]">
              <Volume2 className="h-4 w-4 text-[#036A3D]" aria-hidden="true" />
              <span>IELTS Listening · Part 3</span>
            </div>
            <span className="inline-flex items-center gap-1.5 rounded-full bg-white px-2.5 py-1 text-[12px] font-semibold text-[#374151] border border-black/[0.06] tabular-nums">
              <Clock className="h-3.5 w-3.5 text-[#036A3D]" aria-hidden="true" />
              28:40
            </span>
          </div>

          <div className="space-y-2.5">
            <div className="rounded-xl bg-white p-3.5 border border-black/[0.05] space-y-2">
              <p className="text-[13px] font-semibold text-[#111827]">
                Q21. What did the tutor suggest changing first?
              </p>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 text-[13px]">
                <div className="rounded-lg border border-[#036A3D] bg-[#EAF3ED]/70 px-3 py-2 font-semibold text-[#036A3D] flex items-center justify-between">
                  <span>A. Research methodology</span>
                  <Check className="h-3.5 w-3.5" aria-hidden="true" />
                </div>
                <div className="rounded-lg border border-[#E5E7EB] bg-[#F9FAFB] px-3 py-2 text-[#4B5563]">
                  B. Sample size
                </div>
              </div>
            </div>

            <div className="rounded-xl bg-white/80 px-3.5 py-2.5 border border-black/[0.04] text-[12px] text-[#4B5563]">
              <span className="font-semibold text-[#036A3D]">Transcript 01:42:</span>{" "}
              &ldquo;Before collecting more data, let&apos;s refine the methodology first.&rdquo;
            </div>
          </div>
        </div>
      );

    case "reading":
      return (
        <div className="rounded-2xl border border-black/[0.06] bg-[#F5F7F6] p-5 sm:p-6 grid sm:grid-cols-2 gap-3.5">
          <div className="rounded-xl bg-white p-4 border border-black/[0.05] space-y-2.5">
            <div className="flex items-center justify-between text-[11px] font-semibold text-[#036A3D]">
              <span>PASSAGE 2 · PARAGRAPH B</span>
              <Highlighter className="h-3.5 w-3.5" aria-hidden="true" />
            </div>
            <p className="text-[13px] leading-relaxed text-[#374151]">
              Modern studios increasingly{" "}
              <mark className="rounded bg-[#FEF3C7] px-1 text-[#111827]">
                prioritize natural daylight
              </mark>{" "}
              to reduce energy consumption and improve occupant focus.
            </p>
            <div className="rounded-lg bg-[#EAF3ED] px-2.5 py-1.5 text-[11px] font-medium text-[#036A3D]">
              Note: Evidence for Q14 (True)
            </div>
          </div>

          <div className="rounded-xl bg-white p-4 border border-black/[0.05] space-y-2.5">
            <p className="text-[12px] font-semibold text-[#111827]">
              Q14. Daylighting lowers artificial energy use.
            </p>
            <div className="space-y-1.5 text-[12px]">
              <div className="rounded-lg border border-[#036A3D] bg-[#EAF3ED]/70 px-3 py-1.5 font-semibold text-[#036A3D]">
                TRUE
              </div>
              <div className="rounded-lg border border-[#E5E7EB] px-3 py-1.5 text-[#595959]">
                FALSE
              </div>
              <div className="rounded-lg border border-[#E5E7EB] px-3 py-1.5 text-[#595959]">
                NOT GIVEN
              </div>
            </div>
          </div>
        </div>
      );

    case "writing":
      return (
        <div className="rounded-2xl border border-black/[0.06] bg-[#F5F7F6] p-5 sm:p-6 space-y-3.5">
          <div className="flex items-center justify-between gap-2">
            <span className="inline-flex items-center gap-1.5 text-[13px] font-semibold text-[#111827]">
              <Sparkles className="h-4 w-4 text-[#036A3D]" aria-hidden="true" />
              Task 2 · Target Band 7.5
            </span>
            <div className="inline-flex rounded-full bg-white p-0.5 border border-black/[0.06] text-[11px] font-semibold">
              <span className="rounded-full bg-[#036A3D] px-2.5 py-0.5 text-white">Suggestion</span>
              <span className="px-2.5 py-0.5 text-[#595959]">Guidance</span>
            </div>
          </div>

          <div className="rounded-xl bg-white p-4 border border-black/[0.05] space-y-3">
            <div className="text-[13px] text-[#6B7280] line-through">
              Many people think remote work is very good for big cities.
            </div>
            <div className="text-[14px] font-medium leading-relaxed text-[#111827] border-l-2 border-[#036A3D] pl-3">
              Widespread remote work can{" "}
              <span className="text-[#036A3D] font-semibold">alleviate urban congestion</span>{" "}
              while offering employees greater flexibility.
            </div>
          </div>

          <div className="flex items-center gap-2 text-[12px] text-[#4B5563]">
            <span className="rounded-md bg-white px-2 py-1 border border-black/[0.05] font-medium">
              Lexical Resource ↑
            </span>
            <span className="rounded-md bg-white px-2 py-1 border border-black/[0.05] font-medium">
              Cohesion ↑
            </span>
          </div>
        </div>
      );

    case "vocab":
      return (
        <div className="rounded-2xl border border-black/[0.06] bg-[#F5F7F6] p-5 sm:p-6 space-y-3.5">
          <div className="rounded-xl bg-white p-4 border border-black/[0.05] space-y-3">
            <div className="flex items-start justify-between gap-2">
              <div>
                <div className="flex items-baseline gap-2">
                  <span className="text-[18px] font-bold text-[#111827]">articulate</span>
                  <span className="text-[13px] text-[#595959]">/ɑːrˈtɪkjələt/</span>
                </div>
                <span className="text-[11px] font-semibold text-[#036A3D]">verb · adjective</span>
              </div>
              <span className="inline-flex items-center gap-1 rounded-full bg-[#EAF3ED] px-2.5 py-1 text-[11px] font-semibold text-[#036A3D]">
                <BookmarkCheck className="h-3.5 w-3.5" aria-hidden="true" />
                Saved
              </span>
            </div>

            <p className="text-[13px] leading-relaxed text-[#374151]">
              To express ideas clearly and effectively in speech or academic writing.
            </p>

            <div className="flex flex-wrap gap-1.5">
              <span className="rounded-full bg-[#F5F7F6] px-2.5 py-1 text-[12px] font-medium text-[#111827] border border-black/[0.05]">
                articulate clearly
              </span>
              <span className="rounded-full bg-[#F5F7F6] px-2.5 py-1 text-[12px] font-medium text-[#111827] border border-black/[0.05]">
                well-articulated view
              </span>
            </div>
          </div>
        </div>
      );
  }
}

export function LandingPageView() {
  const { user, isAuthenticated, logout } = useAuth();
  const [lang, setLang] = useState<LandingLang>("vi");
  const [activeSkillId, setActiveSkillId] = useState<SkillId>("dictation");
  const [openFaqIndex, setOpenFaqIndex] = useState<number | null>(0);
  const [isMobileMenuOpen, setIsMobileMenuOpen] = useState(false);

  const copy = LANDING_COPY[lang];
  const activeSkill =
    copy.skills.find((s) => s.id === activeSkillId) ?? copy.skills[0];

  return (
    <div className="min-h-screen bg-white text-[#111827] font-sans selection:bg-[#C4ECCD] selection:text-[#036A3D] pb-20 md:pb-0">
      {/* Floating Liquid Glass Header */}
      <header className="sticky top-0 z-50 w-full border-b border-black/[0.06] bg-white/82 backdrop-blur-xl">
        <nav
          aria-label="Main navigation"
          className="mx-auto flex max-w-[1360px] items-center justify-between gap-4 px-5 py-3 sm:px-8 lg:px-12"
        >
          <Link
            href="/"
            aria-label="ParroTalk home"
            className="inline-flex items-center focus:outline-none focus-visible:ring-2 focus-visible:ring-[#036A3D] rounded-lg"
          >
            <Image
              src="/logo_long.png"
              alt="ParroTalk"
              width={180}
              height={48}
              className="h-9 sm:h-10 w-auto object-contain"
              priority
            />
          </Link>

          <div className="hidden items-center gap-7 md:flex">
            <a
              href="#features"
              className="text-[14px] font-medium text-[#4B5563] transition-colors hover:text-[#036A3D]"
            >
              {copy.nav.features}
            </a>
            <Link
              href="/library"
              className="text-[14px] font-medium text-[#4B5563] transition-colors hover:text-[#036A3D]"
            >
              {copy.nav.lessons}
            </Link>
            <Link
              href="/vocabulary/lookup"
              className="text-[14px] font-medium text-[#4B5563] transition-colors hover:text-[#036A3D]"
            >
              {copy.nav.vocabulary}
            </Link>
            <a
              href="#faq"
              className="text-[14px] font-medium text-[#4B5563] transition-colors hover:text-[#036A3D]"
            >
              {copy.nav.faq}
            </a>
          </div>

          <div className="flex items-center gap-3">
            {/* Bilingual VI | EN Switcher */}
            <div
              role="group"
              aria-label="Language switcher"
              className="inline-flex items-center rounded-full border border-black/[0.08] bg-[#F5F7F6] p-0.5"
            >
              {(["vi", "en"] as const).map((code) => {
                const isSelected = lang === code;
                return (
                  <button
                    key={code}
                    type="button"
                    onClick={() => setLang(code)}
                    aria-pressed={isSelected}
                    className={`min-h-[30px] rounded-full px-2.5 text-[12px] font-semibold uppercase transition-all duration-200 focus:outline-none focus-visible:ring-2 focus-visible:ring-[#036A3D] ${
                      isSelected
                        ? "bg-white text-[#111827] shadow-xs"
                        : "text-[#595959] hover:text-[#111827]"
                    }`}
                  >
                    {code}
                  </button>
                );
              })}
            </div>

            <div className="hidden md:flex items-center">
              <AuthAction
                user={user}
                isAuthenticated={isAuthenticated}
                logout={logout}
                lang={lang}
              />
            </div>

            <button
              type="button"
              className="inline-flex h-11 w-11 items-center justify-center rounded-xl border border-[#E5E7EB] bg-white text-[#111827] md:hidden focus:outline-none focus-visible:ring-2 focus-visible:ring-[#036A3D]"
              aria-label="Toggle navigation menu"
              aria-expanded={isMobileMenuOpen}
              onClick={() => setIsMobileMenuOpen((prev) => !prev)}
            >
              {isMobileMenuOpen ? <X size={20} /> : <Menu size={20} />}
            </button>
          </div>
        </nav>

        {isMobileMenuOpen && (
          <div className="border-t border-black/[0.06] bg-white px-5 py-4 md:hidden space-y-3">
            <div className="grid grid-cols-2 gap-1">
              <a
                href="#features"
                onClick={() => setIsMobileMenuOpen(false)}
                className="flex min-h-11 items-center rounded-xl px-3 text-[15px] font-medium text-[#111827] hover:bg-[#F5F7F6]"
              >
                {copy.nav.features}
              </a>
              <Link
                href="/library"
                onClick={() => setIsMobileMenuOpen(false)}
                className="flex min-h-11 items-center rounded-xl px-3 text-[15px] font-medium text-[#111827] hover:bg-[#F5F7F6]"
              >
                {copy.nav.lessons}
              </Link>
              <Link
                href="/vocabulary/lookup"
                onClick={() => setIsMobileMenuOpen(false)}
                className="flex min-h-11 items-center rounded-xl px-3 text-[15px] font-medium text-[#111827] hover:bg-[#F5F7F6]"
              >
                {copy.nav.vocabulary}
              </Link>
              <a
                href="#faq"
                onClick={() => setIsMobileMenuOpen(false)}
                className="flex min-h-11 items-center rounded-xl px-3 text-[15px] font-medium text-[#111827] hover:bg-[#F5F7F6]"
              >
                {copy.nav.faq}
              </a>
            </div>
            <div className="border-t border-[#E5E7EB] pt-3">
              <AuthAction
                user={user}
                isAuthenticated={isAuthenticated}
                logout={logout}
                lang={lang}
                compact
                onItemClick={() => setIsMobileMenuOpen(false)}
              />
            </div>
          </div>
        )}
      </header>

      {/* Section 1: Hero (Full-Bleed Sage-to-White Wash) */}
      <section className="w-full bg-gradient-to-b from-[#EAF3ED]/70 via-[#F5F7F6]/60 to-white pt-12 pb-16 sm:pt-16 sm:pb-20 lg:pt-20 lg:pb-24">
        <div className="mx-auto max-w-[1360px] px-5 sm:px-8 lg:px-12 space-y-12 lg:space-y-14">
          <div className="mx-auto max-w-3xl text-center space-y-5">
            <p className="inline-flex items-center rounded-full bg-[#EAF3ED] px-3.5 py-1 text-[13px] font-semibold text-[#036A3D]">
              {copy.hero.eyebrow}
            </p>
            <h1 className="text-[32px] sm:text-[44px] lg:text-[54px] font-bold tracking-tight text-[#111827] leading-[1.12]">
              {copy.hero.title}
            </h1>
            <p className="mx-auto max-w-2xl text-[16px] sm:text-[18px] leading-relaxed text-[#4B5563]">
              {copy.hero.subtitle}
            </p>

            <div className="flex flex-col sm:flex-row items-center justify-center gap-3 pt-2">
              <Link
                href="/library"
                className="inline-flex h-12 w-full sm:w-auto items-center justify-center gap-2 rounded-xl bg-[#036A3D] hover:bg-[#025531] px-7 text-[16px] font-semibold text-white shadow-xs transition-colors focus:outline-none focus-visible:ring-2 focus-visible:ring-[#036A3D] focus-visible:ring-offset-2"
              >
                {copy.hero.primaryCta}
                <ArrowRight className="h-4 w-4" aria-hidden="true" />
              </Link>
              <Link
                href="/register"
                className="inline-flex h-12 w-full sm:w-auto items-center justify-center rounded-xl border border-[#E5E7EB] bg-white hover:bg-[#F9FAFB] px-7 text-[16px] font-medium text-[#111827] transition-colors focus:outline-none focus-visible:ring-2 focus-visible:ring-[#036A3D] focus-visible:ring-offset-2"
              >
                {copy.hero.secondaryCta}
              </Link>
            </div>
          </div>

          {/* Interactive 5-in-1 Showcase Window */}
          <div className="mx-auto max-w-[1280px] rounded-[24px] border border-black/[0.07] bg-white shadow-[0_24px_60px_-20px_rgba(3,106,61,0.14)] overflow-hidden">
            {/* macOS-style Window Top Bar + 5-Skill Segmented Switcher */}
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 border-b border-black/[0.06] bg-[#F9FAFB] px-4 py-3 sm:px-6">
              <div className="hidden sm:flex items-center gap-2" aria-hidden="true">
                <span className="h-3 w-3 rounded-full bg-[#E5E7EB]" />
                <span className="h-3 w-3 rounded-full bg-[#E5E7EB]" />
                <span className="h-3 w-3 rounded-full bg-[#E5E7EB]" />
              </div>

              <div
                role="tablist"
                aria-label="ParroTalk 5 skills preview"
                className="flex items-center gap-1.5 overflow-x-auto pb-1 sm:pb-0"
              >
                {copy.skills.map((skill) => {
                  const isActive = skill.id === activeSkill.id;
                  return (
                    <button
                      key={skill.id}
                      type="button"
                      role="tab"
                      aria-selected={isActive}
                      onClick={() => setActiveSkillId(skill.id)}
                      className={`shrink-0 min-h-[36px] rounded-full px-4 py-1.5 text-[13px] font-semibold transition-all duration-300 ease-[cubic-bezier(0.32,0.72,0,1)] focus:outline-none focus-visible:ring-2 focus-visible:ring-[#036A3D] ${
                        isActive
                          ? "bg-[#036A3D] text-white shadow-xs"
                          : "text-[#4B5563] hover:bg-white hover:text-[#111827]"
                      }`}
                    >
                      {skill.name}
                    </button>
                  );
                })}
              </div>

              <Link
                href={activeSkill.href}
                className="hidden lg:inline-flex items-center gap-1 text-[13px] font-semibold text-[#036A3D] hover:text-[#02522F]"
              >
                {copy.bento.exploreCta}
                <ArrowRight className="h-3.5 w-3.5" aria-hidden="true" />
              </Link>
            </div>

            {/* Active Skill Interactive Workspace View (No static illustration, 5 distinct UIs) */}
            <div
              key={activeSkill.id}
              className="grid lg:grid-cols-12 items-center gap-8 p-6 sm:p-8 lg:p-10 transition-opacity duration-300 ease-[cubic-bezier(0.32,0.72,0,1)] motion-reduce:transition-none"
            >
              {/* Left: Editorial Skill Details */}
              <div className="lg:col-span-5 flex flex-col items-start text-left space-y-4">
                <span className="inline-flex items-center rounded-full bg-[#EAF3ED] px-3 py-1 text-[12px] font-semibold text-[#036A3D]">
                  {activeSkill.badge}
                </span>
                <h2 className="text-[24px] sm:text-[28px] font-bold tracking-tight text-[#111827] leading-snug">
                  {activeSkill.headline}
                </h2>
                <p className="text-[15px] leading-relaxed text-[#4B5563]">
                  {activeSkill.description}
                </p>
                <ul className="space-y-2 pt-1">
                  {activeSkill.highlights.map((item) => (
                    <li key={item} className="flex items-center gap-2.5 text-[14px] font-medium text-[#111827]">
                      <span className="inline-flex h-5 w-5 items-center justify-center rounded-full bg-[#EAF3ED] text-[#036A3D]">
                        <Check className="h-3 w-3" aria-hidden="true" />
                      </span>
                      {item}
                    </li>
                  ))}
                </ul>
                <div className="pt-2">
                  <Link
                    href={activeSkill.href}
                    className="inline-flex min-h-11 items-center gap-1.5 rounded-xl bg-[#036A3D] hover:bg-[#025531] px-5 text-[14px] font-semibold text-white transition-colors"
                  >
                    {copy.bento.exploreCta}
                    <ArrowRight className="h-4 w-4" aria-hidden="true" />
                  </Link>
                </div>
              </div>

              {/* Right: Tailored Interactive Preview per Skill */}
              <div className="lg:col-span-7">
                <SkillShowcasePreview skillId={activeSkill.id} lang={lang} />
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* Section 2: 12-Column Asymmetric Bento Grid (Full-Bleed #F5F7F6) */}
      <section id="features" className="w-full bg-[#F5F7F6] py-16 sm:py-20 lg:py-24">
        <div className="mx-auto max-w-[1360px] px-5 sm:px-8 lg:px-12 space-y-10">
          <div className="max-w-2xl space-y-2.5">
            <p className="text-[13px] font-semibold text-[#036A3D]">
              {copy.bento.eyebrow}
            </p>
            <h2 className="text-[28px] sm:text-[36px] font-bold tracking-tight text-[#111827]">
              {copy.bento.title}
            </h2>
            <p className="text-[16px] text-[#4B5563]">
              {copy.bento.subtitle}
            </p>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-12 gap-5 lg:gap-6">
            {copy.skills.map((skill, idx) => {
              const colSpan =
                idx === 0
                  ? "lg:col-span-7"
                  : idx === 1
                  ? "lg:col-span-5"
                  : "lg:col-span-4";
              const isLarge = idx < 2;

              return (
                <Link
                  key={skill.id}
                  href={skill.href}
                  className={`group ${colSpan} rounded-[22px] border border-black/[0.06] bg-white p-6 sm:p-8 flex flex-col justify-between gap-6 transition-all duration-300 ease-[cubic-bezier(0.32,0.72,0,1)] hover:border-[#036A3D]/30 hover:shadow-[0_16px_40px_-16px_rgba(3,106,61,0.14)] focus:outline-none focus-visible:ring-2 focus-visible:ring-[#036A3D]`}
                >
                  <div className="space-y-2">
                    <span className="inline-flex items-center rounded-full bg-[#EAF3ED] px-3 py-1 text-[12px] font-semibold text-[#036A3D]">
                      {skill.badge}
                    </span>
                    <h3 className="text-[20px] sm:text-[22px] font-bold tracking-tight text-[#111827] group-hover:text-[#036A3D] transition-colors">
                      {skill.name}
                    </h3>
                    <p className="text-[15px] leading-relaxed text-[#4B5563]">
                      {skill.description}
                    </p>
                  </div>

                  <div className="flex items-end justify-between gap-4 pt-2">
                    <span className="inline-flex items-center gap-1.5 text-[14px] font-semibold text-[#036A3D]">
                      {copy.bento.exploreCta}
                      <ArrowRight
                        className="h-4 w-4 transition-transform duration-300 group-hover:translate-x-1 motion-reduce:transform-none"
                        aria-hidden="true"
                      />
                    </span>
                    <div
                      className={`relative shrink-0 rounded-2xl bg-[#EAF3ED] ${
                        isLarge ? "h-28 w-28 sm:h-32 sm:w-32" : "h-24 w-24"
                      }`}
                    >
                      <Image
                        src={skill.image}
                        alt=""
                        fill
                        sizes="128px"
                        className="object-contain p-2.5 mix-blend-multiply"
                      />
                    </div>
                  </div>
                </Link>
              );
            })}
          </div>
        </div>
      </section>

      {/* Section 3: FAQ Accordion (Full-Bleed #FFFFFF) */}
      <section id="faq" className="w-full bg-white py-16 sm:py-20">
        <div className="mx-auto max-w-[1360px] px-5 sm:px-8 lg:px-12">
          <div className="mx-auto max-w-3xl space-y-8">
            <div className="text-center space-y-2">
              <p className="text-[13px] font-semibold text-[#036A3D]">
                {copy.faq.eyebrow}
              </p>
              <h2 className="text-[28px] sm:text-[34px] font-bold tracking-tight text-[#111827]">
                {copy.faq.title}
              </h2>
            </div>

            <div className="divide-y divide-black/[0.06] rounded-[20px] border border-black/[0.06] bg-[#F5F7F6] px-6">
              {copy.faq.items.map((item, idx) => {
                const isOpen = openFaqIndex === idx;
                return (
                  <div key={item.question} className="py-1">
                    <button
                      type="button"
                      aria-expanded={isOpen}
                      onClick={() => setOpenFaqIndex(isOpen ? null : idx)}
                      className="flex min-h-14 w-full items-center justify-between gap-4 py-3 text-left text-[15px] sm:text-[16px] font-semibold text-[#111827] focus:outline-none focus-visible:ring-2 focus-visible:ring-[#036A3D] rounded-lg"
                    >
                      <span>{item.question}</span>
                      <ChevronDown
                        className={`h-5 w-5 shrink-0 text-[#595959] transition-transform duration-200 ${
                          isOpen ? "rotate-180" : ""
                        }`}
                        aria-hidden="true"
                      />
                    </button>
                    {isOpen && (
                      <p className="pb-4 text-[15px] leading-relaxed text-[#4B5563]">
                        {item.answer}
                      </p>
                    )}
                  </div>
                );
              })}
            </div>
          </div>
        </div>
      </section>

      {/* Section 4: Final CTA (Full-Bleed #EAF3ED) */}
      <section className="w-full bg-[#EAF3ED] py-16 sm:py-20">
        <div className="mx-auto max-w-[1360px] px-5 sm:px-8 lg:px-12 text-center space-y-5">
          <h2 className="text-[28px] sm:text-[38px] font-bold tracking-tight text-[#111827]">
            {copy.finalCta.title}
          </h2>
          <p className="mx-auto max-w-xl text-[16px] text-[#3E4941]">
            {copy.finalCta.subtitle}
          </p>
          <div className="pt-1">
            <Link
              href="/library"
              className="inline-flex h-12 items-center justify-center gap-2 rounded-xl bg-[#036A3D] hover:bg-[#025531] px-8 text-[16px] font-semibold text-white shadow-xs transition-colors focus:outline-none focus-visible:ring-2 focus-visible:ring-[#036A3D] focus-visible:ring-offset-2"
            >
              {copy.finalCta.button}
              <ArrowRight className="h-4 w-4" aria-hidden="true" />
            </Link>
          </div>
          <p className="text-[13px] font-medium text-[#3E4941]/90">
            {copy.finalCta.pwaNote}
          </p>
        </div>
      </section>

      {/* Minimal Apple-Style Footer (Full-Bleed #FFFFFF) */}
      <footer className="w-full border-t border-black/[0.06] bg-white py-10">
        <div className="mx-auto max-w-[1360px] px-5 sm:px-8 lg:px-12 flex flex-col md:flex-row items-start md:items-center justify-between gap-6">
          <div className="space-y-1.5">
            <Link href="/" className="inline-flex items-center">
              <Image
                src="/logo_long.png"
                alt="ParroTalk"
                width={150}
                height={40}
                className="h-8 w-auto object-contain"
              />
            </Link>
            <p className="text-[13px] text-[#595959]">{copy.footer.tagline}</p>
          </div>

          <div className="flex flex-wrap items-center gap-x-6 gap-y-2 text-[13px] font-medium text-[#4B5563]">
            <Link href="/library" className="hover:text-[#036A3D] transition-colors">
              Dictation
            </Link>
            <Link href="/listening" className="hover:text-[#036A3D] transition-colors">
              Listening
            </Link>
            <Link href="/reading" className="hover:text-[#036A3D] transition-colors">
              Reading
            </Link>
            <Link href="/writing" className="hover:text-[#036A3D] transition-colors">
              Writing
            </Link>
            <Link href="/vocabulary/lookup" className="hover:text-[#036A3D] transition-colors">
              Vocabulary
            </Link>
            <a href="mailto:info@parrotalk.fun" className="hover:text-[#036A3D] transition-colors">
              {copy.footer.contact}
            </a>
          </div>

          <p className="text-[12px] text-[#6B7280]">{copy.footer.copyright}</p>
        </div>
      </footer>

      <MobileBottomNav />
    </div>
  );
}
