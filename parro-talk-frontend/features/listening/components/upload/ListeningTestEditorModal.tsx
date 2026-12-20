"use client";

import React, { useEffect, useState } from "react";
import { Crosshair, Loader2, MapPin, Save, Trash2, UploadCloud, X } from "lucide-react";
import { listeningService } from "../../services/listeningService";
import type {
  ListeningDiagramAssetDto,
  ListeningStructureVerificationDto,
  ListeningTestDetailDto,
} from "../../types/listening";

interface ListeningTestEditorModalProps {
  testId: string | null;
  onClose: () => void;
  onSaved: (updated: ListeningStructureVerificationDto) => void;
}

export function ListeningTestEditorModal({
  testId,
  onClose,
  onSaved,
}: ListeningTestEditorModalProps) {
  const [detail, setDetail] = useState<ListeningTestDetailDto | null>(null);
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [activeTab, setActiveTab] = useState<"PARTS" | "HOTSPOTS" | "ANSWERS">("PARTS");
  const [selectedPartNum, setSelectedPartNum] = useState(1);
  const [selectedDiagramId, setSelectedDiagramId] = useState<string | null>(null);
  const [selectedQuestionForHotspot, setSelectedQuestionForHotspot] = useState<number>(1);
  const [uploadingDiagram, setUploadingDiagram] = useState(false);

  useEffect(() => {
    if (!testId) {
      setDetail(null);
      setSelectedDiagramId(null);
      return;
    }
    setLoading(true);
    setError(null);
    listeningService
      .getTestDetail(testId, true)
      .then((res) => {
        setDetail(res);
        const firstPart = res.parts[0]?.partNumber ?? 1;
        setSelectedPartNum(firstPart);
        setSelectedDiagramId(res.parts[0]?.diagrams?.[0]?.id ?? null);
        const firstQ = res.questionGroups[0]?.questions[0]?.questionNumber ?? 1;
        setSelectedQuestionForHotspot(firstQ);
      })
      .catch(() => setError("Không thể tải chi tiết đề Listening."))
      .finally(() => setLoading(false));
  }, [testId]);

  if (!testId) return null;

  const currentPart =
    detail?.parts.find((p) => p.partNumber === selectedPartNum) ?? detail?.parts[0];
  const currentDiagram: ListeningDiagramAssetDto | undefined =
    currentPart?.diagrams?.find((d) => d.id === selectedDiagramId) ?? currentPart?.diagrams?.[0];
  const allQuestionNumbers =
    detail?.questionGroups
      .filter((g) => g.partNumber === currentPart?.partNumber)
      .flatMap((g) => g.questions.map((q) => q.questionNumber))
      .sort((a, b) => a - b) ?? [];

  const handleSave = async () => {
    if (!detail) return;
    setSaving(true);
    setError(null);
    try {
      const updated = await listeningService.updateTest(detail.id, {
        title: detail.title,
        audioMode: detail.audioMode,
        audioUrl: detail.audioUrl ?? undefined,
        audioDurationSeconds: detail.audioDurationSeconds,
        category: detail.category ?? undefined,
        cefrLevel: detail.cefrLevel ?? undefined,
        parts: detail.parts,
        questionGroups: detail.questionGroups,
        answerKey: detail.answerKey ?? [],
      });
      onSaved(updated);
      onClose();
    } catch {
      setError("Lưu thay đổi thất bại. Vui lòng thử lại.");
    } finally {
      setSaving(false);
    }
  };

  const handleUploadDiagram = async (file: File | null) => {
    if (!file || !detail || !currentPart) return;
    setUploadingDiagram(true);
    setError(null);
    try {
      const diag = await listeningService.uploadDiagramImage(
        detail.id,
        currentPart.partNumber,
        file,
        file.name
      );
      setSelectedDiagramId(diag.id);
      setDetail({
        ...detail,
        parts: detail.parts.map((p) =>
          p.partNumber === currentPart.partNumber
            ? { ...p, diagrams: [diag, ...(p.diagrams ?? [])] }
            : p
        ),
        questionGroups: detail.questionGroups.map((g) =>
          g.partNumber === currentPart.partNumber &&
          (g.questionType === "MAP_PLAN_DIAGRAM_LABELLING" ||
            g.questionType === "FLOW_CHART_COMPLETION") &&
          !g.diagramAssetId
            ? { ...g, diagramAssetId: diag.id }
            : g
        ),
      });
    } catch {
      setError("Không thể tải ảnh bản đồ / sơ đồ.");
    } finally {
      setUploadingDiagram(false);
    }
  };

  const handleDiagramClick = (e: React.MouseEvent<HTMLDivElement>) => {
    if (!detail || !currentPart || !currentDiagram) return;
    const rect = e.currentTarget.getBoundingClientRect();
    const xPercent = Math.round(((e.clientX - rect.left) / rect.width) * 1000) / 10;
    const yPercent = Math.round(((e.clientY - rect.top) / rect.height) * 1000) / 10;

    const existingHotspots = currentDiagram.hotspots ?? [];
    const nextHotspots = [
      ...existingHotspots.filter((h) => h.questionNumber !== selectedQuestionForHotspot),
      {
        questionNumber: selectedQuestionForHotspot,
        xPercent: Math.max(2, Math.min(98, xPercent)),
        yPercent: Math.max(2, Math.min(98, yPercent)),
        widthPercent: 18,
        label: `Q${selectedQuestionForHotspot}`,
      },
    ].sort((a, b) => a.questionNumber - b.questionNumber);

    setDetail({
      ...detail,
      parts: detail.parts.map((p) =>
        p.partNumber === currentPart.partNumber
          ? {
              ...p,
              diagrams: p.diagrams.map((d) =>
                d.id === currentDiagram.id ? { ...d, hotspots: nextHotspots } : d
              ),
            }
          : p
      ),
    });
  };

  const removeHotspot = (qNum: number) => {
    if (!detail || !currentPart || !currentDiagram) return;
    setDetail({
      ...detail,
      parts: detail.parts.map((p) =>
        p.partNumber === currentPart.partNumber
          ? {
              ...p,
              diagrams: p.diagrams.map((d) =>
                d.id === currentDiagram.id
                  ? { ...d, hotspots: d.hotspots.filter((h) => h.questionNumber !== qNum) }
                  : d
              ),
            }
          : p
      ),
    });
  };

  return (
    <div
      className="fixed inset-0 z-50 bg-slate-950/65 backdrop-blur-sm flex items-center justify-center p-4"
      role="dialog"
      aria-modal="true"
    >
      <div className="bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-700 shadow-2xl w-full max-w-4xl max-h-[92vh] flex flex-col">
        <div className="px-6 py-4 border-b border-slate-100 dark:border-slate-800 flex items-center justify-between">
          <h2 className="text-lg font-extrabold text-slate-900 dark:text-slate-100">
            Chỉnh sửa đề Listening &amp; Tọa độ Map / Hotspot
          </h2>
          <button
            type="button"
            onClick={onClose}
            aria-label="Đóng"
            className="p-2 rounded-xl text-slate-400 hover:text-slate-700 dark:hover:text-slate-200"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        <div className="flex-1 overflow-y-auto p-6 space-y-5">
          {loading ? (
            <div className="flex items-center justify-center py-12 gap-2 text-brand-600 font-bold">
              <Loader2 className="w-5 h-5 animate-spin" /> Đang tải...
            </div>
          ) : !detail ? (
            <p className="text-sm text-rose-600">{error || "Không tìm thấy đề."}</p>
          ) : (
            <>
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                <div className="sm:col-span-2">
                  <label className="text-xs font-bold block mb-1">Tiêu đề đề thi</label>
                  <input
                    value={detail.title}
                    onChange={(e) => setDetail({ ...detail, title: e.target.value })}
                    className="w-full px-3 py-2 rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-sm"
                  />
                </div>
                <div>
                  <label className="text-xs font-bold block mb-1">Audio Duration (giây)</label>
                  <input
                    type="number"
                    min={0}
                    value={detail.audioDurationSeconds}
                    onChange={(e) =>
                      setDetail({ ...detail, audioDurationSeconds: Math.max(0, Number(e.target.value) || 0) })
                    }
                    className="w-full px-3 py-2 rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-sm"
                  />
                </div>
              </div>

              <div className="flex gap-2 border-b border-slate-200 dark:border-slate-800 pb-2">
                {(
                  [
                    { id: "PARTS", label: "Audio & Mốc Part" },
                    { id: "HOTSPOTS", label: "Map / Diagram Hotspots" },
                    { id: "ANSWERS", label: "Đáp án (Answer Key)" },
                  ] as const
                ).map((t) => (
                  <button
                    key={t.id}
                    type="button"
                    onClick={() => setActiveTab(t.id)}
                    className={`px-3.5 py-1.5 rounded-xl text-xs font-bold ${
                      activeTab === t.id
                        ? "bg-brand-600 text-white"
                        : "bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300"
                    }`}
                  >
                    {t.label}
                  </button>
                ))}
              </div>

              {activeTab === "PARTS" && (
                <div className="space-y-3">
                  {detail.parts.map((part, idx) => (
                    <div
                      key={part.partNumber}
                      className="p-4 rounded-2xl border border-slate-200 dark:border-slate-700 space-y-2.5"
                    >
                      <p className="text-xs font-extrabold text-brand-700 dark:text-emerald-300">
                        Part {part.partNumber}
                      </p>
                      <div className="grid grid-cols-1 sm:grid-cols-4 gap-2">
                        <input
                          value={part.title}
                          placeholder="Tiêu đề Part"
                          onChange={(e) => {
                            const nextParts = [...detail.parts];
                            nextParts[idx] = { ...part, title: e.target.value };
                            setDetail({ ...detail, parts: nextParts });
                          }}
                          className="sm:col-span-2 px-3 py-1.5 rounded-lg border text-xs bg-white dark:bg-slate-950"
                        />
                        <input
                          type="number"
                          placeholder="Start (s)"
                          value={part.audioStartSec ?? ""}
                          onChange={(e) => {
                            const nextParts = [...detail.parts];
                            nextParts[idx] = {
                              ...part,
                              audioStartSec: e.target.value === "" ? null : Number(e.target.value),
                            };
                            setDetail({ ...detail, parts: nextParts });
                          }}
                          className="px-3 py-1.5 rounded-lg border text-xs bg-white dark:bg-slate-950"
                        />
                        <input
                          type="number"
                          placeholder="End (s)"
                          value={part.audioEndSec ?? ""}
                          onChange={(e) => {
                            const nextParts = [...detail.parts];
                            nextParts[idx] = {
                              ...part,
                              audioEndSec: e.target.value === "" ? null : Number(e.target.value),
                            };
                            setDetail({ ...detail, parts: nextParts });
                          }}
                          className="px-3 py-1.5 rounded-lg border text-xs bg-white dark:bg-slate-950"
                        />
                      </div>
                      <input
                        value={part.audioUrl ?? ""}
                        placeholder="URL file audio riêng cho Part (hoặc dùng chung Audio gốc)"
                        onChange={(e) => {
                          const nextParts = [...detail.parts];
                          nextParts[idx] = { ...part, audioUrl: e.target.value };
                          setDetail({ ...detail, parts: nextParts });
                        }}
                        className="w-full px-3 py-1.5 rounded-lg border text-xs bg-white dark:bg-slate-950"
                      />
                    </div>
                  ))}
                </div>
              )}

              {activeTab === "HOTSPOTS" && currentPart && (
                <div className="space-y-4">
                  <div className="flex flex-wrap items-center justify-between gap-3">
                    <div className="flex items-center gap-2">
                      <select
                        value={selectedPartNum}
                        onChange={(e) => {
                          const nextPart = Number(e.target.value);
                          setSelectedPartNum(nextPart);
                          const pObj = detail.parts.find((p) => p.partNumber === nextPart);
                          setSelectedDiagramId(pObj?.diagrams?.[0]?.id ?? null);
                        }}
                        className="px-3 py-1.5 rounded-lg border text-xs font-bold bg-white dark:bg-slate-950"
                      >
                        {detail.parts.map((p) => (
                          <option key={p.partNumber} value={p.partNumber}>
                            Part {p.partNumber}
                          </option>
                        ))}
                      </select>
                      {currentPart.diagrams && currentPart.diagrams.length > 1 && (
                        <select
                          aria-label="Chọn sơ đồ / bản đồ"
                          value={currentDiagram?.id ?? ""}
                          onChange={(e) => setSelectedDiagramId(e.target.value)}
                          className="px-3 py-1.5 rounded-lg border text-xs font-bold bg-white dark:bg-slate-950 max-w-[180px]"
                        >
                          {currentPart.diagrams.map((d, idx) => (
                            <option key={d.id} value={d.id}>
                              {d.caption || `Sơ đồ ${idx + 1}`}
                            </option>
                          ))}
                        </select>
                      )}
                      <select
                        aria-label="Chọn câu đặt Hotspot"
                        value={selectedQuestionForHotspot}
                        onChange={(e) => setSelectedQuestionForHotspot(Number(e.target.value))}
                        className="px-3 py-1.5 rounded-lg border text-xs font-bold bg-white dark:bg-slate-950"
                      >
                        {(allQuestionNumbers.length > 0 ? allQuestionNumbers : [1, 2, 3, 4, 5]).map((n) => (
                          <option key={n} value={n}>
                            Đặt vị trí Q{n}
                          </option>
                        ))}
                      </select>
                    </div>
                    <label className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-slate-900 text-white text-xs font-bold cursor-pointer hover:bg-slate-800">
                      {uploadingDiagram ? (
                        <Loader2 className="w-3.5 h-3.5 animate-spin" />
                      ) : (
                        <UploadCloud className="w-3.5 h-3.5" />
                      )}
                      Tải ảnh Map / Diagram
                      <input
                        type="file"
                        accept="image/*"
                        className="hidden"
                        onChange={(e) => handleUploadDiagram(e.target.files?.[0] ?? null)}
                      />
                    </label>
                  </div>

                  {!currentDiagram ? (
                    <p className="text-xs text-slate-500 p-6 border border-dashed rounded-2xl text-center">
                      Part {currentPart.partNumber} chưa có hình Map / Diagram. Tải ảnh lên để click chấm vị trí ô kéo-thả (Hotspot).
                    </p>
                  ) : (
                    <div className="space-y-3">
                      <p className="text-xs text-slate-600 dark:text-slate-300 flex items-center gap-1.5">
                        <Crosshair className="w-4 h-4 text-sky-600" />
                        Chọn số câu bên trên rồi <strong>click trực tiếp lên ảnh</strong> để đặt ô kéo-thả cho Q{selectedQuestionForHotspot}.
                      </p>
                      <div
                        onClick={handleDiagramClick}
                        data-testid="hotspot-picker-canvas"
                        className="relative inline-block w-full cursor-crosshair border rounded-2xl overflow-hidden bg-white"
                      >
                        {/* eslint-disable-next-line @next/next/no-img-element */}
                        <img
                          src={currentDiagram.imageDataUrl}
                          alt={currentDiagram.caption || "Diagram hotspot editor"}
                          className="w-full h-auto block select-none"
                          draggable={false}
                        />
                        {(currentDiagram.hotspots ?? []).map((hs) => (
                          <div
                            key={hs.questionNumber}
                            style={{ left: `${hs.xPercent}%`, top: `${hs.yPercent}%` }}
                            onClick={(ev) => ev.stopPropagation()}
                            className="absolute -translate-x-1/2 -translate-y-1/2 px-2 py-1 rounded-lg bg-sky-600 text-white text-[11px] font-extrabold shadow-lg flex items-center gap-1"
                          >
                            <MapPin className="w-3 h-3" /> Q{hs.questionNumber}
                            <button
                              type="button"
                              onClick={() => removeHotspot(hs.questionNumber)}
                              aria-label={`Xóa hotspot Q${hs.questionNumber}`}
                              className="hover:text-rose-200"
                            >
                              <Trash2 className="w-3 h-3" />
                            </button>
                          </div>
                        ))}
                      </div>
                    </div>
                  )}
                </div>
              )}

              {activeTab === "ANSWERS" && (
                <div className="space-y-2 max-h-80 overflow-y-auto">
                  {(detail.answerKey ?? []).map((ans, idx) => (
                    <div key={ans.questionNumber} className="flex items-center gap-2 text-xs">
                      <span className="w-10 font-extrabold">Q{ans.questionNumber}</span>
                      <input
                        value={ans.correctAnswer}
                        onChange={(e) => {
                          const next = [...(detail.answerKey ?? [])];
                          next[idx] = { ...ans, correctAnswer: e.target.value };
                          setDetail({ ...detail, answerKey: next });
                        }}
                        className="flex-1 px-2.5 py-1.5 rounded-lg border bg-white dark:bg-slate-950"
                      />
                    </div>
                  ))}
                  {(!detail.answerKey || detail.answerKey.length === 0) && (
                    <p className="text-xs text-slate-500">Chưa có đáp án. Hãy dán đáp án hoặc dùng AI tạo ở màn hình xác nhận.</p>
                  )}
                </div>
              )}

              {error && <p className="text-xs text-rose-600">{error}</p>}
            </>
          )}
        </div>

        <div className="px-6 py-4 border-t border-slate-100 dark:border-slate-800 flex justify-end gap-2.5">
          <button
            type="button"
            onClick={onClose}
            className="px-4 py-2 rounded-xl text-sm font-semibold text-slate-600 hover:bg-slate-100 dark:hover:bg-slate-800"
          >
            Hủy
          </button>
          <button
            type="button"
            disabled={saving || loading || !detail}
            onClick={handleSave}
            className="inline-flex items-center gap-2 px-5 py-2 rounded-xl text-sm font-bold bg-brand-600 hover:bg-brand-700 text-white disabled:opacity-60"
          >
            {saving ? <Loader2 className="w-4 h-4 animate-spin" /> : <Save className="w-4 h-4" />}
            Lưu thay đổi
          </button>
        </div>
      </div>
    </div>
  );
}
