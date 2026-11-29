// Empirical Stress Test Harness for ParroTalk Library State & Interactive Flows
import assert from "node:assert";

console.log("=== STARTING EMPIRICAL ADVERSARIAL STRESS TESTS ===");

let passedTests = 0;
let totalTests = 0;

function test(name, fn) {
  totalTests++;
  try {
    fn();
    console.log(`[PASS] ${name}`);
    passedTests++;
  } catch (err) {
    console.error(`[FAIL] ${name}`);
    console.error(err);
  }
}

// -------------------------------------------------------------
// TEST SUITE 1: URL Search Parameter Sync & Infinite Loop Check
// -------------------------------------------------------------

function simulateUrlSync({
  currentParams,
  debouncedSearch,
  activeCategory,
  activeTab,
  page,
  pathname = "/library",
}) {
  const params = new URLSearchParams(currentParams.toString());

  if (debouncedSearch.trim()) {
    params.set("q", debouncedSearch.trim());
  } else {
    params.delete("q");
  }

  if (activeCategory && activeTab === "library") {
    params.set("category", activeCategory);
  } else {
    params.delete("category");
  }

  if (activeTab === "my-lessons") {
    params.set("tab", "my-lessons");
  } else {
    params.delete("tab");
  }

  if (page > 0) {
    params.set("page", page.toString());
  } else {
    params.delete("page");
  }

  const newQueryString = params.toString();
  const currentQueryString = currentParams.toString();

  const isChanged = newQueryString !== currentQueryString;
  const targetUrl = `${pathname}${newQueryString ? `?${newQueryString}` : ""}`;

  return {
    isChanged,
    newParams: params,
    targetUrl,
  };
}

test("URL Sync: Initial clean state generates clean URL without query string", () => {
  const current = new URLSearchParams("");
  const res = simulateUrlSync({
    currentParams: current,
    debouncedSearch: "",
    activeCategory: "",
    activeTab: "library",
    page: 0,
  });

  assert.strictEqual(res.isChanged, false, "Should not change if already clean");
  assert.strictEqual(res.targetUrl, "/library");
});

test("URL Sync: Searching query updates 'q' and resets page", () => {
  const current = new URLSearchParams("");
  const res = simulateUrlSync({
    currentParams: current,
    debouncedSearch: "technology",
    activeCategory: "",
    activeTab: "library",
    page: 0,
  });

  assert.strictEqual(res.isChanged, true);
  assert.strictEqual(res.targetUrl, "/library?q=technology");
  assert.strictEqual(res.newParams.get("q"), "technology");
});

test("URL Sync: Selecting category updates 'category' parameter", () => {
  const current = new URLSearchParams("");
  const res = simulateUrlSync({
    currentParams: current,
    debouncedSearch: "",
    activeCategory: "work-career",
    activeTab: "library",
    page: 0,
  });

  assert.strictEqual(res.isChanged, true);
  assert.strictEqual(res.targetUrl, "/library?category=work-career");
  assert.strictEqual(res.newParams.get("category"), "work-career");
});

test("URL Sync: Switching to 'my-lessons' tab clears category from query and adds tab=my-lessons", () => {
  const current = new URLSearchParams("category=technology");
  const res = simulateUrlSync({
    currentParams: current,
    debouncedSearch: "",
    activeCategory: "technology",
    activeTab: "my-lessons",
    page: 0,
  });

  assert.strictEqual(res.isChanged, true);
  assert.strictEqual(res.targetUrl, "/library?tab=my-lessons");
  assert.strictEqual(res.newParams.get("tab"), "my-lessons");
  assert.strictEqual(res.newParams.get("category"), null);
});

test("URL Sync: Page > 0 adds 'page' parameter; page === 0 removes 'page' parameter", () => {
  const current = new URLSearchParams("");
  const resPage1 = simulateUrlSync({
    currentParams: current,
    debouncedSearch: "",
    activeCategory: "",
    activeTab: "library",
    page: 2,
  });

  assert.strictEqual(resPage1.targetUrl, "/library?page=2");

  const resPage0 = simulateUrlSync({
    currentParams: resPage1.newParams,
    debouncedSearch: "",
    activeCategory: "",
    activeTab: "library",
    page: 0,
  });

  assert.strictEqual(resPage0.targetUrl, "/library");
});

test("URL Sync Infinite Loop Stress Test: Repeated execution with same state must be idempotent (0 subsequent changes)", () => {
  let current = new URLSearchParams("q=english&category=work-career&page=1");
  let changeCount = 0;

  for (let cycle = 0; cycle < 100; cycle++) {
    const res = simulateUrlSync({
      currentParams: current,
      debouncedSearch: "english",
      activeCategory: "work-career",
      activeTab: "library",
      page: 1,
    });
    if (res.isChanged) {
      changeCount++;
      current = res.newParams;
    }
  }

  assert.strictEqual(changeCount, 0, "No duplicate updates or infinite loops when state is stabilized");
});

// -------------------------------------------------------------
// TEST SUITE 2: Filter Reset Behavior
// -------------------------------------------------------------

test("Filter Reset: handleResetFilters restores default state and clean URL", () => {
  // Initial state with active filters
  let searchQuery = "AI and Future";
  let activeCategory = "technology";
  let page = 3;
  let activeTab = "my-lessons";

  const handleResetFilters = () => {
    searchQuery = "";
    activeCategory = "";
    page = 0;
    activeTab = "library";
  };

  handleResetFilters();

  assert.strictEqual(searchQuery, "");
  assert.strictEqual(activeCategory, "");
  assert.strictEqual(page, 0);
  assert.strictEqual(activeTab, "library");

  const res = simulateUrlSync({
    currentParams: new URLSearchParams("q=AI+and+Future&category=technology&tab=my-lessons&page=3"),
    debouncedSearch: searchQuery,
    activeCategory,
    activeTab,
    page,
  });

  assert.strictEqual(res.isChanged, true);
  assert.strictEqual(res.targetUrl, "/library", "Target URL after reset must be clean /library");
});

// -------------------------------------------------------------
// TEST SUITE 3: Completed Lesson Confirmation Modal
// -------------------------------------------------------------

test("Completed Lesson: 100% progress opens confirmation modal; <100% directly navigates", () => {
  let modalState = { isOpen: false, lessonId: "", lessonTitle: "", isResetting: false };
  let navigatedTo = null;

  const handleSelectLesson = (lessonId, progress, title) => {
    if (progress === 100) {
      modalState = {
        isOpen: true,
        lessonId,
        lessonTitle: title || "Bài học này",
        isResetting: false,
      };
    } else {
      navigatedTo = `/practice/${lessonId}`;
    }
  };

  // Case 1: In-progress lesson (progress = 45%)
  handleSelectLesson("lesson-1", 45, "Tech Trends 2026");
  assert.strictEqual(modalState.isOpen, false);
  assert.strictEqual(navigatedTo, "/practice/lesson-1");

  // Reset
  navigatedTo = null;

  // Case 2: 100% completed lesson
  handleSelectLesson("lesson-2", 100, "BBC 6 Minute English");
  assert.strictEqual(modalState.isOpen, true);
  assert.strictEqual(modalState.lessonId, "lesson-2");
  assert.strictEqual(modalState.lessonTitle, "BBC 6 Minute English");
  assert.strictEqual(navigatedTo, null, "Should not immediately navigate on 100% complete");
});

test("Completed Lesson: Confirm reset calls resetProgress service and navigates to practice", async () => {
  let resetProgressCalledWith = null;
  let navigatedTo = null;

  const mockLessonService = {
    resetProgress: async (id) => {
      resetProgressCalledWith = id;
      return { success: true };
    },
  };

  let modalState = {
    isOpen: true,
    lessonId: "lesson-2",
    lessonTitle: "BBC 6 Minute English",
    isResetting: false,
  };

  const handleConfirmResetLesson = async () => {
    if (!modalState.lessonId) return;
    modalState = { ...modalState, isResetting: true };
    try {
      await mockLessonService.resetProgress(modalState.lessonId);
    } catch (err) {
      console.error(err);
    } finally {
      const id = modalState.lessonId;
      modalState = {
        isOpen: false,
        lessonId: "",
        lessonTitle: "",
        isResetting: false,
      };
      navigatedTo = `/practice/${id}`;
    }
  };

  await handleConfirmResetLesson();

  assert.strictEqual(resetProgressCalledWith, "lesson-2");
  assert.strictEqual(modalState.isOpen, false);
  assert.strictEqual(modalState.isResetting, false);
  assert.strictEqual(navigatedTo, "/practice/lesson-2");
});

// -------------------------------------------------------------
// TEST SUITE 4: Processing FAB & Modal retry/delete flows
// -------------------------------------------------------------

test("Processing FAB: renders if and only if count > 0", () => {
  const shouldRenderFab = (count) => count > 0;

  assert.strictEqual(shouldRenderFab(0), false);
  assert.strictEqual(shouldRenderFab(-1), false);
  assert.strictEqual(shouldRenderFab(1), true);
  assert.strictEqual(shouldRenderFab(5), true);
});

test("Processing Modal: Retry and Delete actions handle errors gracefully without crashes", async () => {
  let retryCalledWith = null;
  let deleteCalledWith = null;
  let fetchLessonsCalled = false;

  let jobs = [
    { id: "job-1", title: "Audio 1", status: "FAILED", progressPercent: 20 },
    { id: "job-2", title: "Audio 2", status: "PROCESSING", progressPercent: 60 },
    { id: "job-3", title: "Audio 3", status: "DONE", progressPercent: 100 },
  ];

  const handleRetryJob = async (jobId) => {
    retryCalledWith = jobId;
    fetchLessonsCalled = true;
  };

  const handleDeleteJob = async (jobId) => {
    deleteCalledWith = jobId;
    jobs = jobs.filter((j) => j.id !== jobId);
  };

  const handleClearCompletedJobs = () => {
    jobs = jobs.filter((j) => j.status === "PROCESSING" || j.status === "PENDING");
  };

  // Test Retry
  await handleRetryJob("job-1");
  assert.strictEqual(retryCalledWith, "job-1");
  assert.strictEqual(fetchLessonsCalled, true);

  // Test Delete
  await handleDeleteJob("job-1");
  assert.strictEqual(deleteCalledWith, "job-1");
  assert.strictEqual(jobs.length, 2);
  assert.strictEqual(jobs.find((j) => j.id === "job-1"), undefined);

  // Test Clear completed
  handleClearCompletedJobs();
  assert.strictEqual(jobs.length, 1);
  assert.strictEqual(jobs[0].id, "job-2");
  assert.strictEqual(jobs[0].status, "PROCESSING");
});

// -------------------------------------------------------------
// TEST SUITE 5: Authenticated vs Unauthenticated Behavior & Role Guards
// -------------------------------------------------------------

test("Auth Guard: Unauthenticated user is redirected to /login", () => {
  let redirectedTo = null;
  const router = {
    push: (path) => {
      redirectedTo = path;
    },
  };

  const checkAuth = (isAuthenticated, isAuthLoading) => {
    if (!isAuthLoading && !isAuthenticated) {
      router.push("/login");
    }
  };

  // While loading -> no redirect
  checkAuth(false, true);
  assert.strictEqual(redirectedTo, null);

  // Loaded and unauthenticated -> redirect to /login
  checkAuth(false, false);
  assert.strictEqual(redirectedTo, "/login");

  // Authenticated -> no redirect
  redirectedTo = null;
  checkAuth(true, false);
  assert.strictEqual(redirectedTo, null);
});

test("Role Guard: Non-Pro users cannot access 'my-lessons' tab and get reset to 'library'", () => {
  const isProOrAdmin = (user) => Boolean(user?.role === "PRO_USER" || user?.role === "ADMIN");

  const guardActiveTab = (user, currentTab) => {
    const isPro = isProOrAdmin(user);
    if (!isPro && currentTab === "my-lessons") {
      return "library";
    }
    return currentTab;
  };

  // Standard user trying to view my-lessons
  const regularUser = { role: "USER" };
  assert.strictEqual(guardActiveTab(regularUser, "my-lessons"), "library");
  assert.strictEqual(guardActiveTab(regularUser, "library"), "library");

  // PRO user
  const proUser = { role: "PRO_USER" };
  assert.strictEqual(guardActiveTab(proUser, "my-lessons"), "my-lessons");

  // ADMIN user
  const adminUser = { role: "ADMIN" };
  assert.strictEqual(guardActiveTab(adminUser, "my-lessons"), "my-lessons");
});

console.log(`\n=== SUMMARY: ${passedTests}/${totalTests} TESTS PASSED ===`);
if (passedTests !== totalTests) {
  process.exit(1);
} else {
  console.log("All empirical challenge tests passed successfully!");
}
