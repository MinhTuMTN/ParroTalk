import React, { Suspense } from "react";
import { Loader2 } from "lucide-react";
import { ListeningHubPage } from "@/features/listening/components/hub/ListeningHubPage";

export default function ListeningPage() {
  return (
    <Suspense
      fallback={
        <div className="min-h-screen bg-[#F8FAF9] dark:bg-slate-950 flex items-center justify-center gap-2 text-brand-600 font-semibold">
          <Loader2 className="w-5 h-5 animate-spin" />
          Đang tải kho đề Listening...
        </div>
      }
    >
      <ListeningHubPage />
    </Suspense>
  );
}
