# Orchestration Plan: Library UI & Backend API Implementation

## Overview
Implement backend APIs, database logic, Admin configuration, and frontend integration for the existing Library UI based on requirements R1-R4.

## Phase 0: Survey & Investigation
- Dispatch 3 Explorers:
  1. Backend Explorer: Investigate existing entities (Lesson, Category, Program, etc.), Spring Boot / DB stack, repository patterns, migration mechanism (Flyway/Liquibase/JPA), and security configuration.
  2. Frontend Explorer: Investigate existing Next.js / React frontend, Library page (`/library`), routing, admin panels, component structure, state management, and mock data.
  3. API & Test Explorer: Investigate existing API contracts, testing setup (JUnit, MockMvc, Jest/Playwright/Cypress), and security/authorization test patterns.

## Phase 1: PROJECT.md & Milestone Decomposition
- Aggregate Explorer findings into `PROJECT.md` (Feature Inventory, Architecture, Milestones, Interface Contracts, Code Layout).
- Setup E2E Test track and Implementation track.

## Phase 2: Execution of Milestones (Loop: Explorer -> Worker -> Reviewer -> Challenger -> Auditor)
- Milestone 1: DB & Entities (LibrarySection, enums, migrations, repositories)
- Milestone 2: Backend Admin APIs & Public Library API with N+1 avoidance and DTOs
- Milestone 3: Category Listing API & Search API (optimized search, pagination, filtering)
- Milestone 4: Frontend Admin UI ("Library -> Sections")
- Milestone 5: Frontend Public Library integration & Category Listing / Search Pages
- Milestone 6: E2E Testing, Security Auditing, Performance, and Code Review using `code-review-skill`

## Phase 3: Final Verification & Handover
- Verify all criteria in ORIGINAL_REQUEST.md.
- Send completion report to caller.
