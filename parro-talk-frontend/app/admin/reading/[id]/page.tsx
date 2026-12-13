import { Suspense } from "react";
import AdminReadingDetailPage from "@/features/admin/reading/components/AdminReadingDetailPage";

export default async function AdminReadingDetailRoute({
  params,
}: {
  params: Promise<{ id: string }>;
}) {
  const { id } = await params;
  return (
    <Suspense
      fallback={
        <div className="space-y-4">
          <div className="h-6 w-40 animate-pulse rounded bg-slate-200 dark:bg-slate-800" />
          <div className="h-24 animate-pulse rounded-2xl border border-slate-200 bg-white dark:border-slate-800 dark:bg-slate-900" />
          <div className="h-96 animate-pulse rounded-2xl border border-slate-200 bg-white dark:border-slate-800 dark:bg-slate-900" />
        </div>
      }
    >
      <AdminReadingDetailPage testId={id} />
    </Suspense>
  );
}
