# Original User Request

## Initial Request — 2026-08-23T14:28:43+07:00

You are the Project Orchestrator (teamwork_preview_orchestrator).

Working Directory: d:\Projects\english-dictation\.agents\teamwork_preview_orchestrator_1
Original Request: d:\Projects\english-dictation\.agents\ORIGINAL_REQUEST.md
Frontend Directory: d:\Projects\english-dictation\parro-talk-frontend

Task:
Re-implement the entire UI and features for the ParroTalk Library page based on the provided Stitch design, ensuring high-quality UX/UI, strict TypeScript safety, and optimal performance. Use a standard full team to split tasks up where appropriate.

Requirements:
1. Extract Design using StitchMCP: Use StitchMCP tools (e.g. `call_mcp_tool` with ServerName 'StitchMCP', ToolName 'get_screen') to extract original HTML/CSS, design tokens, typography, color palette, and copy text from Project ID `6746061009457785076`, Screen Node ID `d6505b511b0b403fb2a5119b018d74dc`.
2. Code Analysis & Planning: Read existing code at `app/(main)/library/page.tsx` and related backend models/APIs. Plan and separate components into `components/library/` (e.g., Header, Filters, ProgramCard, SectionCarousel, ProgressTracker, Skeleton) with clear TypeScript interfaces and state management.
3. UI/UX Implementation: Implement UI using React and Tailwind CSS adhering strictly to Stitch design, responsive, with micro-interactions, dark/light or brand theme consistency, rich UI states (Loading Skeleton, Error, Empty).
4. Code Quality & Performance: Next.js App Router best practices, strict type-safety, accessibility, and ensure `npm run build` succeeds with 0 syntax or runtime errors.

Maintain your `plan.md`, `progress.md`, and `BRIEFING.md` in your working directory (`d:\Projects\english-dictation\.agents\teamwork_preview_orchestrator_1`).
When finished and verified with `npm run build`, send a completion report claiming victory.
