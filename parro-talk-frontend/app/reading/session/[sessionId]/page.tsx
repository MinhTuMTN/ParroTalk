"use client";

import React from "react";
import { useParams } from "next/navigation";
import { ReadingExamRoom } from "@/features/reading/components/exam/ReadingExamRoom";

export default function ReadingSessionPage() {
  const params = useParams();
  const sessionId = Array.isArray(params.sessionId)
    ? params.sessionId[0]
    : params.sessionId;

  if (!sessionId) {
    return null;
  }

  return <ReadingExamRoom sessionId={sessionId} />;
}
