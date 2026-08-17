# Bow Release Failure Diagnostics Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Preserve the current fail-closed release transaction while recording the exact server execution stage and full `RuntimeException` stack for the first failing exact-vanilla-bow release.

**Architecture:** Add a small package-private execution-stage enum and failure reporter seam inside `MyGoServerReleaseUseRuntime`. The existing test-facing `execute` method remains source-compatible and delegates to a reporter-aware overload; production passes a rate-limited reporter that logs action id, player, stage, and the original throwable. No payload, capability, aim, release, cache, or fallback behavior changes.

**Tech Stack:** Java 25, Fabric 26.2, JUnit 5, Gradle/Fabric Loom.

## Global Constraints

- Do not start Minecraft or a server process.
- Do not change protocol wire shapes, capabilities, randomization, or release semantics.
- Every accepted failure still produces and caches exactly one `INTERNAL_ERROR` result.
- The first production failure within the existing 10-second rate limit must include the full throwable stack.
- Install only after the target MyGO/PCL2 instance is confirmed closed.

---

### Task 1: Stage-aware server release diagnostics

**Files:**
- Modify: `src/main/java/dev/reasonix/mygo/protocol/server/MyGoServerReleaseUseRuntime.java`
- Modify: `src/test/java/dev/reasonix/mygo/protocol/server/MyGoServerReleaseUseRuntimeTest.java`
- Modify: `DEVELOPMENT_PROGRESS.md`
- Modify: `TESTING_GUIDE.md`

**Interfaces:**
- Consumes: existing `execute(...)`, `ReleaseActor`, `logFailure(...)`, and `ServerReleaseUseSession.cache(...)` contracts.
- Produces: package-private `ReleaseExecutionStage`, `FailureReporter`, and reporter-aware `execute(...)` overload used only by production wiring and tests.

- [x] **Step 1: Write the failing stage-reporting test**

Add one literal table-driven test which injects failures at state inspection, aim resolution input, context opening, and vanilla release. Assert that each call still returns/caches `INTERNAL_ERROR`, and that the reporter receives the expected stage plus the identical exception object. The production mutation this catches is deleting or misplacing a stage assignment/reporter call.

- [x] **Step 2: Run RED**

Run:

```powershell
.\gradlew.bat test --rerun-tasks --tests '*MyGoServerReleaseUseRuntimeTest'
```

Expected: compilation failure because `ReleaseExecutionStage`, `FailureReporter`, or the reporter-aware overload does not yet exist.

- [x] **Step 3: Implement the minimal production seam**

Add stages `STATE_CHECK`, `AIM_RESOLUTION`, `CONTEXT_OPEN`, `VANILLA_RELEASE`, `SCOPE_COUNT`, `SCOPE_CLOSE`, and `RESULT_BUILD`. Update the current stage immediately before each operation. On `RuntimeException`, invoke the reporter inside its own protective `try/catch`, then keep the existing stop-use, technical-result, cache, and replay behavior. Production logging must call the existing rate-limited logger with the stage and throwable.

- [x] **Step 4: Run GREEN and mutation check**

Run the test from Step 2 and confirm success. Temporarily mislabel `VANILLA_RELEASE` as `CONTEXT_OPEN`, rerun the focused test and confirm failure, then restore and rerun GREEN.

- [x] **Step 5: Verify and review**

Run:

```powershell
.\gradlew.bat test --rerun-tasks
.\gradlew.bat compileJava compileClientJava --rerun-tasks
git diff --check
```

Request an independent read-only review of the production diff, stage coverage, fail-closed/cache invariants, and log throwable placement.

- [x] **Step 6: Build, install, and document**

Run `gradlew clean build`, verify the non-sources JAR structure/hash, confirm the target instance is closed, archive the prior installed JAR, copy the diagnostic JAR, and verify build/install hashes plus exactly one active MyGO JAR. Update the progress and testing guide to request one F3-on fully drawn stationary arrow followed by a complete game exit.
