# Parallel Feature Batch Integration Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Integrate the independently tested Stage 9B bow, Stage 10 counter-stop sound and Stage 11 CS crosshair-core branches into one automatically verified Fabric 26.2 candidate and public source history.

**Architecture:** Each feature branch owns its leaf implementation and local commits. The integration branch cherry-picks feature commits in protocol-risk order, resolves shared protocol/client initialization exactly once, then performs task-scoped reviews, a whole-branch review, clean build, documentation reconciliation and GitHub push. Installation and Minecraft runtime testing are deliberately separate.

**Tech Stack:** Git worktrees, Java 25, Fabric/Loom, Gradle, JUnit 5, GitHub CLI/git remote.

## Global Constraints

- Do not launch Minecraft, `runClient` or `runServer`.
- Do not install or replace the test-instance JAR in this batch unless the user separately authorizes installation.
- Preserve Stage 8E's “core simple test passed, complete gameplay acceptance pending” evidence boundary.
- Stage 9B may advertise/require `RELEASE_USE`; `PROJECTILE_USE` stays off.
- Stage 10 may advertise optional `COUNTER_STOP_SOUND`; it must not weaken Stage 9 required capability checks.
- Stage 11 is appearance-only and must not enter server gameplay config or capability negotiation.
- Protocol major remains 1, minor becomes 2 once; payload registration precedes receivers.
- No completion claim without fresh full tests, clean build, artifact inspection and review evidence.

---

### Task 1: Verify and ingest feature branches

**Files:** Git history only until conflicts are resolved.

- [ ] Confirm every feature branch starts at planning commit `d5352bc` and has a clean worktree.
- [ ] Read each feature report and ledger; require RED/GREEN evidence and final targeted/full commands.
- [ ] Generate a review package for each branch from `d5352bc..feature-head` and run an independent spec/quality review.
- [ ] Fix Critical/Important findings on the owning branch and re-review before cherry-pick.
- [ ] Cherry-pick Stage 11 first, Stage 9B second, Stage 10 third so config v2 lands before client constructor conflicts and protocol minor 2 lands before optional sound capability integration.

### Task 2: Resolve shared protocol and lifecycle once

**Files:**
- Modify: `src/main/java/dev/reasonix/mygo/protocol/MyGoProtocol.java`
- Modify: `src/main/java/dev/reasonix/mygo/protocol/ProtocolCapabilities.java`
- Modify: `src/main/java/dev/reasonix/mygo/protocol/MyGoPayloadTypes.java`
- Modify: `src/main/java/dev/reasonix/mygo/protocol/MyGoHandshake.java`
- Modify: `src/main/java/dev/reasonix/mygo/protocol/server/MyGoServerProtocol.java`
- Modify: `src/main/java/dev/reasonix/mygo/MyGo.java`
- Modify: `src/client/java/dev/reasonix/mygo/client/MyGoClient.java`
- Modify: `src/client/java/dev/reasonix/mygo/client/protocol/MyGoClientProtocol.java`
- Modify: corresponding tests.

- [ ] Write or retain failing integration tests proving the combined capability sets, protocol minor, required channels and every authority/session clear.
- [ ] Resolve constructors so crosshair pulse, release state/controller and sound state/controller are singletons created once and passed to all lifecycle paths.
- [ ] Require `STAGE9_REQUIRED`; advertise `COUNTER_STOP_SOUND`; keep `PROJECTILE_USE` absent.
- [ ] Register all codecs before server/client receivers and all server runtimes after configuration initialization.
- [ ] Run targeted protocol/client lifecycle tests until green.

### Task 3: Cross-feature regression and Minecraft boundary audit

**Files:** Modify only defects reproduced by a failing test.

- [ ] Run all release, counter-stop, crosshair, config, action FIFO, primary, secondary, authority and handshake suites together.
- [ ] Compile common and client with `--rerun-tasks` and verify common sources still have zero client-only imports.
- [ ] Inspect Mixin configs and 26.2 descriptors/ordinals for release and projectile hooks; require explicit `require=1` where specified.
- [ ] Verify original non-bow release, complex right click, piercing/attack-range left click and current mining pipeline retain BYPASS/apply boundaries.
- [ ] Run full `test` with zero failures/errors/skips.

### Task 4: Documentation and player test handoff

**Files:**
- Modify: `README.md`
- Modify: `DEVELOPMENT_PLAN.md`
- Modify: `DEVELOPMENT_PROGRESS.md`
- Modify: `TESTING_GUIDE.md`
- Modify: `ACTION_ENTRY_RESEARCH.md`
- Modify: `../AGENTS.md` in the authoritative sibling project after integration is final.
- Modify: `../MYGO_DESIGN_SPEC.md` in the authoritative sibling project after integration is final.

- [ ] Record exact source scope, test counts, commit ids, artifact size/hash and no-game-launch boundary.
- [ ] Mark Stage 9B/10/11 items only at the source/automated evidence actually reached; leave visual/gameplay acceptance unchecked.
- [ ] Add one concise player sequence for bow/no-arrow/low-charge/multi-arrow, natural stop versus reverse stop, four crosshair styles and existing left/right regressions.
- [ ] State that users need not transcribe F3 numbers; Codex can inspect the closed-game log after the ordered sequence.

### Task 5: Final review, clean build and public source update

**Files:** Entire branch diff from `7d1a134`.

- [ ] Generate one whole-branch review package and dispatch the most capable reviewer.
- [ ] Apply one consolidated fix wave for all Critical/Important findings, then one scoped re-review.
- [ ] Run `./gradlew.bat clean build --no-daemon --console=plain` fresh and read the full result.
- [ ] Count XML suites/tests/failures/errors/skips; inspect non-sources JAR for nested JARs/client-only common leaks; compute byte size and SHA-256.
- [ ] Fast-forward main only after review/build evidence is clean, push `origin/main`, then verify the remote commit and GitHub Actions status.
- [ ] Do not copy the JAR into the Minecraft instance and do not describe it as installed or gameplay-tested.

