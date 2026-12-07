"use client";

import React, { useRef, useState } from "react";
import { GripVertical } from "lucide-react";

interface ResizableSplitPaneProps {
  left: React.ReactNode;
  right: React.ReactNode;
  splitRatio: number;
  onChangeSplitRatio: (ratio: number) => void;
  borderClass: string;
  mobilePane?: "PASSAGE" | "QUESTIONS";
  onChangeMobilePane?: (pane: "PASSAGE" | "QUESTIONS") => void;
}

export function ResizableSplitPane({
  left,
  right,
  splitRatio,
  onChangeSplitRatio,
  borderClass,
  mobilePane: controlledMobilePane,
  onChangeMobilePane,
}: ResizableSplitPaneProps) {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const [internalMobilePane, setInternalMobilePane] = useState<"PASSAGE" | "QUESTIONS">("PASSAGE");
  const mobilePane = controlledMobilePane ?? internalMobilePane;
  const setMobilePane = onChangeMobilePane ?? setInternalMobilePane;

  const startDrag = (e: React.MouseEvent) => {
    e.preventDefault();
    const onMove = (moveEvent: MouseEvent) => {
      if (!containerRef.current) return;
      const rect = containerRef.current.getBoundingClientRect();
      if (rect.width <= 0) return;
      const raw = (moveEvent.clientX - rect.left) / rect.width;
      const clamped = Math.max(0.3, Math.min(0.7, raw));
      onChangeSplitRatio(Number(clamped.toFixed(3)));
    };
    const onUp = () => {
      window.removeEventListener("mousemove", onMove);
      window.removeEventListener("mouseup", onUp);
    };
    window.addEventListener("mousemove", onMove);
    window.addEventListener("mouseup", onUp);
  };

  const leftPct = `${Math.round(splitRatio * 1000) / 10}%`;
  const rightPct = `${Math.round((1 - splitRatio) * 1000) / 10}%`;

  return (
    <div ref={containerRef} className="flex-1 min-h-0 flex flex-col lg:flex-row overflow-hidden">
      {/* Mobile Pane Switcher */}
      <div className={`lg:hidden flex border-b ${borderClass} shrink-0`}>
        <button
          type="button"
          onClick={() => setMobilePane("PASSAGE")}
          className={`flex-1 py-2 text-xs font-extrabold ${
            mobilePane === "PASSAGE"
              ? "bg-brand-600 text-white"
              : "opacity-75"
          }`}
        >
          Bài đọc (Passage)
        </button>
        <button
          type="button"
          onClick={() => setMobilePane("QUESTIONS")}
          className={`flex-1 py-2 text-xs font-extrabold ${
            mobilePane === "QUESTIONS"
              ? "bg-brand-600 text-white"
              : "opacity-75"
          }`}
        >
          Câu hỏi (Questions)
        </button>
      </div>

      {/* Left Pane: Passage */}
      <div
        style={{ flexBasis: leftPct }}
        className={`min-h-0 overflow-y-auto lg:block lg:shrink-0 lg:grow-0 ${
          mobilePane === "PASSAGE" ? "flex-1 block" : "hidden"
        }`}
      >
        {left}
      </div>

      {/* Draggable Divider (Desktop) */}
      <div
        role="separator"
        aria-orientation="vertical"
        onMouseDown={startDrag}
        title="Kéo để điều chỉnh độ rộng 2 cột"
        className={`hidden lg:flex w-2.5 cursor-col-resize items-center justify-center border-x ${borderClass} hover:bg-brand-500/20 select-none shrink-0 transition-colors`}
      >
        <GripVertical className="w-3.5 h-3.5 opacity-50" />
      </div>

      {/* Right Pane: Questions */}
      <div
        style={{ flexBasis: rightPct }}
        className={`min-h-0 overflow-y-auto lg:block lg:flex-1 ${
          mobilePane === "QUESTIONS" ? "flex-1 block" : "hidden"
        }`}
      >
        {right}
      </div>
    </div>
  );
}
