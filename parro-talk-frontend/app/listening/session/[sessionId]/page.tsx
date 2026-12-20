"use client";

import React from "react";
import { useParams } from "next/navigation";
import { ListeningExamRoom } from "@/features/listening/components/exam/ListeningExamRoom";

export default function ListeningSessionPage() {
  const params = useParams();
  const sessionId = Array.isArray(params.sessionId)
    ? params.sessionId[0]
    : params.sessionId;

  if (!sessionId) {
    return null;
  }

  return <ListeningExamRoom sessionId={sessionId} />;
}
