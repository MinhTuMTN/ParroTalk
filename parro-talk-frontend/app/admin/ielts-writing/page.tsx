"use client";

import React, { useCallback, useEffect, useState } from "react";
import {
  AlertCircle,
  CheckCircle2,
  Edit3,
  Eye,
  EyeOff,
  GraduationCap,
  ImagePlus,
  Loader2,
  Plus,
  Search,
  Sparkles,
  Trash2,
  X,
} from "lucide-react";
import { adminIeltsPromptService } from "@/features/ielts-writing/services/ieltsWritingService";
import type {
  IeltsModule,
  IeltsPrompt,
  IeltsPromptCreatePayload,
  IeltsQuestionType,
  IeltsTaskType,
  IeltsVisualDataSpec,
} from "@/features/ielts-writing/types";
import {
  getQuestionTypeLabel,
  getQuestionTypesFor,
} from "@/features/ielts-writing/utils/ieltsFormatting";

export default function AdminIeltsWritingPage() {
  const [prompts, setPrompts] = useState<IeltsPrompt[]>([]);
  const [loading, setLoading] = useState(true);
  const [search, setSearch] = useState("");
  const [moduleFilter, setModuleFilter] = useState<IeltsModule | "ALL">("ALL");
  const [taskFilter, setTaskFilter] = useState<IeltsTaskType | "ALL">("ALL");
  const [error, setError] = useState<string | null>(null);

  const [modalOpen, setModalOpen] = useState(false);
  const [editing, setEditing] = useState<IeltsPrompt | null>(null);

  // Modal Form state
  const [module, setModule] = useState<IeltsModule>("ACADEMIC");
  const [taskType, setTaskType] = useState<IeltsTaskType>("TASK_1");
  const [questionType, setQuestionType] = useState<IeltsQuestionType>("LINE_GRAPH");
  const [title, setTitle] = useState("");
  const [topic, setTopic] = useState("");
  const [promptText, setPromptText] = useState("");
  const [bulletsText, setBulletsText] = useState("");
  const [expectedTone, setExpectedTone] = useState("");
  const [imageUrl, setImageUrl] = useState("");
  const [chartConfigJson, setChartConfigJson] = useState("");
  const [visualSpecJson, setVisualSpecJson] = useState("");
  const [difficultyBand, setDifficultyBand] = useState("6.5 - 7.5");
  const [isPublished, setIsPublished] = useState(true);
  const [uploadingChart, setUploadingChart] = useState(false);
  const [saving, setSaving] = useState(false);

  const loadPrompts = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await adminIeltsPromptService.listPrompts({
        module: moduleFilter === "ALL" ? undefined : moduleFilter,
        taskType: taskFilter === "ALL" ? undefined : taskFilter,
        search: search.trim() || undefined,
        page: 0,
        size: 50,
      });
      setPrompts(res.content ?? []);
    } catch {
      setError("Không thể tải danh sách đề IELTS Writing.");
    } finally {
      setLoading(false);
    }
  }, [moduleFilter, search, taskFilter]);

  useEffect(() => {
    loadPrompts();
  }, [loadPrompts]);

  const openCreateModal = () => {
    setEditing(null);
    setModule("ACADEMIC");
    setTaskType("TASK_1");
    setQuestionType("LINE_GRAPH");
    setTitle("");
    setTopic("");
    setPromptText("");
    setBulletsText("");
    setExpectedTone("");
    setImageUrl("");
    setChartConfigJson("");
    setVisualSpecJson("");
    setDifficultyBand("6.5 - 7.5");
    setIsPublished(true);
    setModalOpen(true);
  };

  const openEditModal = (p: IeltsPrompt) => {
    setEditing(p);
    setModule(p.module);
    setTaskType(p.taskType);
    setQuestionType(p.questionType);
    setTitle(p.title);
    setTopic(p.topic);
    setPromptText(p.promptText);
    setBulletsText((p.bulletPoints ?? []).join("\n"));
    setExpectedTone(p.expectedTone ?? "");
    setImageUrl(p.imageUrl ?? "");
    setChartConfigJson(p.chartConfig ? JSON.stringify(p.chartConfig, null, 2) : "");
    setVisualSpecJson(p.visualDataSpec ? JSON.stringify(p.visualDataSpec, null, 2) : "");
    setDifficultyBand(p.difficultyBand ?? "");
    setIsPublished(p.published);
    setModalOpen(true);
  };

  const handleUploadChart = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setUploadingChart(true);
    setError(null);
    try {
      const res = await adminIeltsPromptService.uploadChartImage(file, promptText);
      setImageUrl(res.imageUrl);
      if (res.visualDataSpec) {
        setVisualSpecJson(JSON.stringify(res.visualDataSpec, null, 2));
      }
    } catch {
      setError("Upload ảnh biểu đồ thất bại.");
    } finally {
      setUploadingChart(false);
    }
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    setSaving(true);
    setError(null);
    try {
      let parsedSpec: IeltsVisualDataSpec | null = null;
      if (visualSpecJson.trim()) {
        parsedSpec = JSON.parse(visualSpecJson) as IeltsVisualDataSpec;
      }
      const bullets = bulletsText
        .split("\n")
        .map((line) => line.trim())
        .filter(Boolean);

      const payload: IeltsPromptCreatePayload = {
        module,
        taskType,
        questionType,
        title: title.trim(),
        topic: topic.trim() || "General",
        promptText: promptText.trim(),
        bulletPoints: bullets.length > 0 ? bullets : undefined,
        expectedTone: expectedTone.trim() || undefined,
        imageUrl: imageUrl.trim() || undefined,
        chartConfigJson: chartConfigJson.trim() || undefined,
        visualDataSpec: parsedSpec,
        difficultyBand: difficultyBand.trim() || undefined,
        isPublished,
      };

      if (editing) {
        await adminIeltsPromptService.updatePrompt(editing.id, payload);
      } else {
        await adminIeltsPromptService.createPrompt(payload);
      }
      setModalOpen(false);
      await loadPrompts();
    } catch {
      setError("Không thể lưu đề bài (kiểm tra lại JSON Visual Spec / Chart Config nếu có nhập).");
    } finally {
      setSaving(false);
    }
  };

  const handleTogglePublish = async (p: IeltsPrompt) => {
    try {
      await adminIeltsPromptService.togglePublish(p.id, !p.published);
      await loadPrompts();
    } catch {
      setError("Không thể cập nhật trạng thái publish.");
    }
  };

  const handleDelete = async (p: IeltsPrompt) => {
    if (!window.confirm(`Xóa đề "${p.title}"?`)) return;
    try {
      await adminIeltsPromptService.deletePrompt(p.id);
      await loadPrompts();
    } catch {
      setError("Không thể xóa đề bài.");
    }
  };

  const availableTypes = getQuestionTypesFor(module, taskType);

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-3">
          <span className="flex h-10 w-10 items-center justify-center rounded-xl bg-emerald-100 text-emerald-700">
            <GraduationCap className="h-5 w-5" />
          </span>
          <div>
            <h1 className="text-xl font-black text-slate-900">IELTS Writing Prompt Bank</h1>
            <p className="text-xs text-slate-500">
              Quản lý đề Task 1 / Task 2, ảnh biểu đồ &amp; dữ liệu chuẩn Visual Spec.
            </p>
          </div>
        </div>

        <button
          type="button"
          onClick={openCreateModal}
          className="inline-flex items-center gap-1.5 rounded-xl bg-emerald-600 hover:bg-emerald-700 px-4 py-2 text-xs font-extrabold text-white cursor-pointer"
        >
          <Plus className="h-4 w-4" />
          <span>Thêm đề mới</span>
        </button>
      </div>

      {/* Filter Bar */}
      <div className="flex flex-wrap items-center gap-2.5 rounded-2xl border border-slate-200 bg-white p-3.5">
        <select
          value={moduleFilter}
          onChange={(e) => setModuleFilter(e.target.value as IeltsModule | "ALL")}
          className="rounded-xl border border-slate-200 px-3 py-1.5 text-xs font-bold"
        >
          <option value="ALL">All Modules</option>
          <option value="ACADEMIC">Academic</option>
          <option value="GENERAL_TRAINING">General Training</option>
        </select>

        <select
          value={taskFilter}
          onChange={(e) => setTaskFilter(e.target.value as IeltsTaskType | "ALL")}
          className="rounded-xl border border-slate-200 px-3 py-1.5 text-xs font-bold"
        >
          <option value="ALL">All Tasks</option>
          <option value="TASK_1">Task 1</option>
          <option value="TASK_2">Task 2</option>
        </select>

        <div className="relative flex-1 min-w-[200px]">
          <Search className="h-3.5 w-3.5 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Tìm theo tiêu đề / chủ đề..."
            className="w-full rounded-xl border border-slate-200 pl-8 pr-3 py-1.5 text-xs"
          />
        </div>
      </div>

      {error && (
        <div className="flex items-center gap-2 rounded-xl border border-rose-200 bg-rose-50 px-4 py-2.5 text-xs font-semibold text-rose-700">
          <AlertCircle className="h-4 w-4 shrink-0" />
          <span>{error}</span>
        </div>
      )}

      {/* Table */}
      <div className="overflow-x-auto rounded-2xl border border-slate-200 bg-white shadow-2xs">
        <table className="w-full text-left text-xs">
          <thead>
            <tr className="border-b border-slate-200 bg-slate-50 text-slate-600 font-extrabold">
              <th className="px-4 py-3">Tiêu đề</th>
              <th className="px-3 py-3">Module / Task</th>
              <th className="px-3 py-3">Dạng bài</th>
              <th className="px-3 py-3">Nguồn</th>
              <th className="px-3 py-3">Trạng thái</th>
              <th className="px-4 py-3 text-right">Thao tác</th>
            </tr>
          </thead>
          <tbody>
            {loading ? (
              <tr>
                <td colSpan={6} className="px-4 py-8 text-center text-slate-400">
                  Đang tải...
                </td>
              </tr>
            ) : prompts.length === 0 ? (
              <tr>
                <td colSpan={6} className="px-4 py-8 text-center text-slate-400">
                  Chưa có đề nào.
                </td>
              </tr>
            ) : (
              prompts.map((p) => (
                <tr key={p.id} className="border-b border-slate-100 hover:bg-slate-50/70">
                  <td className="px-4 py-3 font-bold text-slate-900 max-w-xs truncate">
                    {p.title}
                  </td>
                  <td className="px-3 py-3 text-slate-600">
                    {p.module} · {p.taskType}
                  </td>
                  <td className="px-3 py-3 text-slate-600">
                    {getQuestionTypeLabel(p.questionType, false)}
                  </td>
                  <td className="px-3 py-3">
                    <span className="rounded bg-slate-100 px-2 py-0.5 text-[10px] font-bold text-slate-700">
                      {p.source}
                    </span>
                  </td>
                  <td className="px-3 py-3">
                    <button
                      type="button"
                      onClick={() => handleTogglePublish(p)}
                      className={`inline-flex items-center gap-1 rounded-full px-2.5 py-0.5 text-[10px] font-extrabold cursor-pointer ${
                        p.published
                          ? "bg-emerald-100 text-emerald-800"
                          : "bg-slate-200 text-slate-600"
                      }`}
                    >
                      {p.published ? <Eye className="h-3 w-3" /> : <EyeOff className="h-3 w-3" />}
                      {p.published ? "Published" : "Hidden"}
                    </button>
                  </td>
                  <td className="px-4 py-3 text-right space-x-1.5">
                    <button
                      type="button"
                      onClick={() => openEditModal(p)}
                      className="inline-flex items-center gap-1 rounded-lg border border-slate-200 px-2 py-1 text-[11px] font-bold text-slate-700 hover:bg-slate-100 cursor-pointer"
                    >
                      <Edit3 className="h-3 w-3" />
                      <span>Sửa</span>
                    </button>
                    <button
                      type="button"
                      onClick={() => handleDelete(p)}
                      className="inline-flex items-center gap-1 rounded-lg border border-rose-200 px-2 py-1 text-[11px] font-bold text-rose-700 hover:bg-rose-50 cursor-pointer"
                    >
                      <Trash2 className="h-3 w-3" />
                      <span>Xóa</span>
                    </button>
                  </td>
                </tr>
              ))
            )}
          </tbody>
        </table>
      </div>

      {/* Create / Edit Modal */}
      {modalOpen && (
        <div
          className="fixed inset-0 z-50 bg-slate-950/60 backdrop-blur-xs flex items-center justify-center p-4"
          onClick={() => setModalOpen(false)}
        >
          <div
            className="w-full max-w-2xl max-h-[90vh] overflow-y-auto rounded-2xl bg-white p-6 space-y-4 shadow-2xl"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center justify-between border-b border-slate-100 pb-3">
              <h2 className="text-base font-extrabold text-slate-900">
                {editing ? "Chỉnh sửa đề IELTS Writing" : "Thêm đề IELTS Writing mới"}
              </h2>
              <button
                type="button"
                onClick={() => setModalOpen(false)}
                className="p-1.5 rounded-lg hover:bg-slate-100 cursor-pointer"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <form onSubmit={handleSave} className="space-y-3 text-xs">
              {error && (
                <div className="rounded-xl border border-rose-200 bg-rose-50 px-3 py-2 text-xs font-semibold text-rose-700">
                  {error}
                </div>
              )}
              <div className="grid grid-cols-3 gap-2.5">
                <select
                  value={module}
                  onChange={(e) => {
                    const nextM = e.target.value as IeltsModule;
                    setModule(nextM);
                    const nextQts = getQuestionTypesFor(nextM, taskType);
                    if (!nextQts.includes(questionType)) setQuestionType(nextQts[0]);
                  }}
                  className="rounded-xl border border-slate-200 px-3 py-2 font-bold"
                >
                  <option value="ACADEMIC">Academic</option>
                  <option value="GENERAL_TRAINING">General Training</option>
                </select>
                <select
                  value={taskType}
                  onChange={(e) => {
                    const nextT = e.target.value as IeltsTaskType;
                    setTaskType(nextT);
                    const nextQts = getQuestionTypesFor(module, nextT);
                    if (!nextQts.includes(questionType)) setQuestionType(nextQts[0]);
                  }}
                  className="rounded-xl border border-slate-200 px-3 py-2 font-bold"
                >
                  <option value="TASK_1">Task 1</option>
                  <option value="TASK_2">Task 2</option>
                </select>
                <select
                  value={questionType}
                  onChange={(e) => setQuestionType(e.target.value as IeltsQuestionType)}
                  className="rounded-xl border border-slate-200 px-3 py-2 font-bold"
                >
                  {availableTypes.map((qt) => (
                    <option key={qt} value={qt}>
                      {getQuestionTypeLabel(qt, false)}
                    </option>
                  ))}
                </select>
              </div>

              <div className="grid grid-cols-2 gap-2.5">
                <input
                  type="text"
                  required
                  value={title}
                  onChange={(e) => setTitle(e.target.value)}
                  placeholder="Tiêu đề đề bài *"
                  className="rounded-xl border border-slate-200 px-3 py-2"
                />
                <input
                  type="text"
                  value={topic}
                  onChange={(e) => setTopic(e.target.value)}
                  placeholder="Chủ đề (vd: Environment)"
                  className="rounded-xl border border-slate-200 px-3 py-2"
                />
              </div>

              <textarea
                rows={4}
                required
                value={promptText}
                onChange={(e) => setPromptText(e.target.value)}
                placeholder="Nội dung đề bài *"
                className="w-full rounded-xl border border-slate-200 px-3 py-2"
              />

              {taskType === "TASK_1" && module === "ACADEMIC" && (
                <div className="rounded-xl border border-dashed border-emerald-300 bg-emerald-50/40 p-3 space-y-2">
                  <div className="flex items-center justify-between">
                    <span className="font-bold text-slate-700 flex items-center gap-1.5">
                      <ImagePlus className="h-4 w-4 text-emerald-600" />
                      Upload ảnh biểu đồ + AI Vision trích xuất số liệu
                    </span>
                    <label className="inline-flex items-center gap-1 rounded-lg bg-emerald-600 px-3 py-1.5 text-white font-bold cursor-pointer">
                      {uploadingChart ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <Sparkles className="h-3.5 w-3.5" />}
                      <span>{uploadingChart ? "Đang đọc..." : "Upload Ảnh"}</span>
                      <input type="file" accept="image/png,image/jpeg,image/webp" onChange={handleUploadChart} className="hidden" />
                    </label>
                  </div>
                  <input
                    type="text"
                    value={imageUrl}
                    onChange={(e) => setImageUrl(e.target.value)}
                    placeholder="Image URL (Cloudinary)"
                    className="w-full rounded-lg border border-slate-200 bg-white px-2.5 py-1.5"
                  />
                  <textarea
                    rows={4}
                    value={visualSpecJson}
                    onChange={(e) => setVisualSpecJson(e.target.value)}
                    placeholder="Visual Data Spec JSON (tự điền sau khi Vision đọc ảnh)"
                    className="w-full rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 font-mono text-[11px]"
                  />
                  <textarea
                    rows={3}
                    value={chartConfigJson}
                    onChange={(e) => setChartConfigJson(e.target.value)}
                    placeholder="Chart Config JSON (tùy chọn cho interactive Recharts SVG)"
                    className="w-full rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 font-mono text-[11px]"
                  />
                </div>
              )}

              {taskType === "TASK_1" && module === "GENERAL_TRAINING" && (
                <div className="grid grid-cols-1 gap-2">
                  <textarea
                    rows={3}
                    value={bulletsText}
                    onChange={(e) => setBulletsText(e.target.value)}
                    placeholder="3 bullet points (mỗi dòng 1 ý)"
                    className="w-full rounded-xl border border-slate-200 px-3 py-2"
                  />
                  <input
                    type="text"
                    value={expectedTone}
                    onChange={(e) => setExpectedTone(e.target.value)}
                    placeholder="Expected Tone (FORMAL / SEMI_FORMAL / INFORMAL)"
                    className="rounded-xl border border-slate-200 px-3 py-2"
                  />
                </div>
              )}

              <div className="flex items-center justify-between pt-2">
                <label className="inline-flex items-center gap-2 font-bold text-slate-700 cursor-pointer">
                  <input
                    type="checkbox"
                    checked={isPublished}
                    onChange={(e) => setIsPublished(e.target.checked)}
                  />
                  <CheckCircle2 className="h-4 w-4 text-emerald-600" />
                  <span>Published</span>
                </label>

                <button
                  type="submit"
                  disabled={saving}
                  className="rounded-xl bg-emerald-600 hover:bg-emerald-700 disabled:opacity-60 px-5 py-2 font-extrabold text-white cursor-pointer"
                >
                  {saving ? "Đang lưu..." : editing ? "Cập nhật đề" : "Tạo đề mới"}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
