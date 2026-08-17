# Bow Mixin Package Isolation Fix Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Remove the illegal runtime dependency on an ordinary helper inside MyGO's defined Mixin package, while preserving all existing bow-release, aim, protocol, and fail-closed behavior.

**Architecture:** `ProjectileMixin` will call the existing public `AimActionContext.rotateProjectileDirection(...)` API directly and the redundant `ProjectileDirectionHook` will be deleted. A new compiled-output contract test will read `mygo.mixins.json` and require the defined Mixin package to contain exactly the configured Mixin/Accessor classes, preventing any ordinary helper or inner class from returning to that package.

**Tech Stack:** Java 25, Minecraft Java Edition 26.2, Fabric Loader 0.19.3, Fabric Loom 1.17.17, JUnit 5, Gradle 9.5.1.

## Global Constraints

- Do not start Minecraft, `runClient`, or `runServer`.
- Do not change protocol major/minor, payloads, capabilities, action IDs, authority, cache, replay, randomization, or fallback policy.
- Continue to modify only `Args` indexes `0..2`; preserve power and uncertainty at indexes `3..4`.
- Keep the seven-stage full-stack diagnostic until a player-visible successful arrow release is verified.
- Do not add dependencies.
- Archive the current `6A533493...603041` diagnostic JAR before installing a fix candidate.
- Automatic tests, build, and installation are not player acceptance.

---

### Task 1: Enforce Mixin-package isolation and remove the illegal helper

**Files:**
- Create: `src/test/java/dev/reasonix/mygo/mixin/MixinPackageIsolationTest.java`
- Modify: `src/main/java/dev/reasonix/mygo/mixin/ProjectileMixin.java`
- Delete: `src/test/java/dev/reasonix/mygo/mixin/ProjectileDirectionHookTest.java`

**Interfaces:**
- Consumes: `AimActionContext.rotateProjectileDirection(Object, Direction3) -> Direction3`, `mygo.mixins.json`, and compiled main `.class` output.
- Produces: `ProjectileMixin` with no ordinary helper class in `dev.reasonix.mygo.mixin`, plus a regression test that rejects every unconfigured `.class` in that defined package.

- [x] **Step 1: Write the failing compiled-package contract test**

Create `MixinPackageIsolationTest` with this structure:

```java
package dev.reasonix.mygo.mixin;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class MixinPackageIsolationTest {
    private static final Pattern PACKAGE = Pattern.compile("\\\"package\\\"\\s*:\\s*\\\"([^\\\"]+)\\\"");
    private static final Pattern MIXINS = Pattern.compile("\\\"mixins\\\"\\s*:\\s*\\[(.*?)]", Pattern.DOTALL);
    private static final Pattern STRING = Pattern.compile("\\\"([^\\\"]+)\\\"");

    @Test
    void definedMixinPackageContainsOnlyConfiguredMixinClasses() throws Exception {
        ClassLoader loader = getClass().getClassLoader();
        String config;
        try (InputStream stream = loader.getResourceAsStream("mygo.mixins.json")) {
            assertNotNull(stream, "mygo.mixins.json");
            config = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }

        String mixinPackage = capture(PACKAGE, config, "mixin package");
        String mixinBody = capture(MIXINS, config, "mixins array");
        Set<String> configured = STRING.matcher(mixinBody)
                .results()
                .map(match -> match.group(1))
                .collect(Collectors.toCollection(TreeSet::new));

        String packagePath = mixinPackage.replace('.', '/');
        URL marker = loader.getResource(packagePath + "/ProjectileMixin.class");
        assertNotNull(marker, "compiled ProjectileMixin.class");
        assertEquals("file", marker.getProtocol(), "main test output must be an exploded class directory");

        Path packageDirectory = Path.of(marker.toURI()).getParent();
        Set<String> actual;
        try (var files = Files.list(packageDirectory)) {
            actual = files
                    .map(path -> path.getFileName().toString())
                    .filter(name -> name.endsWith(".class"))
                    .map(name -> name.substring(0, name.length() - ".class".length()))
                    .collect(Collectors.toCollection(TreeSet::new));
        }

        assertEquals(configured, actual, () -> "unexpected class in defined mixin package: " + difference(actual, configured));
    }

    private static String capture(Pattern pattern, String source, String label) {
        Matcher matcher = pattern.matcher(source);
        if (!matcher.find()) {
            throw new AssertionError("missing " + label);
        }
        return matcher.group(1);
    }

    private static Set<String> difference(Set<String> actual, Set<String> configured) {
        Set<String> unexpected = new TreeSet<>(actual);
        unexpected.removeAll(configured);
        return unexpected;
    }
}
```

- [x] **Step 2: Run RED and verify the real failure**

Run:

```powershell
.\gradlew.bat test --rerun-tasks --tests '*MixinPackageIsolationTest'
```

Expected: one assertion failure whose message contains `ProjectileDirectionHook`; compilation itself must succeed. This proves the test detects the exact class that caused `IllegalClassLoadError` in the real log.

- [x] **Step 3: Apply the minimal production fix**

In `ProjectileMixin.mygo$rotateBaseDirection`, replace the helper call with:

```java
Direction3 rotated = AimActionContext.rotateProjectileDirection(
        projectile.getOwner(),
        new Direction3(args.get(0), args.get(1), args.get(2))
);
```

Delete the package-private `ProjectileDirectionHook` declaration. Delete `ProjectileDirectionHookTest.java`; its owner, rotation, count, nested-scope, and thread assertions are already covered by `AimActionContextTest` and `AimDirectionRotationTest`.

- [x] **Step 4: Run GREEN and focused semantic tests**

Run:

```powershell
.\gradlew.bat clean test --rerun-tasks --tests '*MixinPackageIsolationTest' --tests '*AimActionContextTest' --tests '*AimDirectionRotationTest' --tests '*ProjectileDirectionHookTest'
```

Expected: build success. Gradle may report no matching deleted `ProjectileDirectionHookTest`; if its exact filter makes the command fail, rerun without that final filter and record that the source file is absent. The package test must enumerate exactly `ProjectileMixin`, `ServerGamePacketListenerImplMixin`, and `ServerPlayerGameModeAccessor`.

- [x] **Step 5: Verify compile wiring and commit Task 1**

Run:

```powershell
.\gradlew.bat compileJava compileClientJava --rerun-tasks
git diff --check
```

Commit only Task 1 paths:

```powershell
git add -- src/main/java/dev/reasonix/mygo/mixin/ProjectileMixin.java src/test/java/dev/reasonix/mygo/mixin/MixinPackageIsolationTest.java src/test/java/dev/reasonix/mygo/mixin/ProjectileDirectionHookTest.java
git commit -m "fix: isolate projectile direction hook from mixin package"
```

---

### Task 2: Review, verify, build, install, and record the fix candidate

**Files:**
- Modify: `README.md`
- Modify: `DEVELOPMENT_PLAN.md`
- Modify: `DEVELOPMENT_PROGRESS.md`
- Modify: `TESTING_GUIDE.md`
- Modify: `ACTION_ENTRY_RESEARCH.md`
- Modify outside Git repository: `../AGENTS.md`
- Modify outside Git repository: `../MYGO_DESIGN_SPEC.md`

**Interfaces:**
- Consumes: Task 1 commit, focused RED/GREEN evidence, the existing seven-stage diagnostics, and the named PCL2 test instance.
- Produces: independently reviewed source, a verified/install-matched fix JAR, an archived diagnostic JAR, and one focused player test instruction.

- [x] **Step 1: Request independent read-only code review**

Review the Task 1 commit against the written spec. The reviewer must verify: no ordinary class remains in the defined Mixin package; `Args 0..2` mapping is unchanged; direct `AimActionContext` call is safe; no protocol/gameplay expansion occurred; and the package-isolation test fails if an extra class is restored.

- [x] **Step 2: Run fresh full verification**

Run:

```powershell
.\gradlew.bat clean build --no-daemon --console=plain --rerun-tasks
```

Parse every `build/test-results/test/TEST-*.xml` and record suites, tests, failures, errors, and skipped. Verify `compileJava` and `compileClientJava` executed in the build output.

- [x] **Step 3: Verify the playable JAR**

Require exactly one non-sources JAR under `build/libs`. Record its byte length and SHA-256, enumerate `jar tf`, require zero nested JARs, and re-run the common-source client-reference scan.

- [x] **Step 4: Archive and install without launching the game**

Resolve and validate these exact targets:

```text
Test instance: F:\Games\Game\MC\PCL2\.minecraft\versions\mygo测试
Installed JAR: <instance>\mods\mygo-0.1.0.jar
Archive root: C:\Users\kongd\Desktop\Agent流水线\Minecraft\模组开发\MyGO\旧版
```

Require zero target Minecraft/PCL2 processes. Copy the installed `6A533493...603041` JAR into a new dated archive directory, then copy the new playable JAR over the exact installed path. Verify built/installed hashes and sizes match and exactly one active MyGO JAR remains. Do not start Minecraft.

- [x] **Step 5: Update evidence documents**

Record:

- the `VANILLA_RELEASE`/`IllegalClassLoadError` root cause;
- the RED assertion naming `ProjectileDirectionHook`;
- the direct-call fix and package isolation invariant;
- independent review and exact automated evidence;
- final JAR/hash/archive/install evidence;
- the boundary that automatic evidence does not prove the bow works in-game.

Set the only next player step to: F3 on, fully stationary, exact vanilla bow, full draw, release once, save and completely exit; reply `修复一箭完成，游戏已关闭；看到箭` or `修复一箭完成，游戏已关闭；未看到箭`. Codex reads the log only for `SENT -> RESULT(FIRED)`, `projectileCount > 0`, and failure stacks; the player's same-shot observation supplies visible evidence. Do not request any other test until the log is inspected.

- [x] **Step 6: Run final consistency checks and commit Task 2**

Run stale-state searches for the diagnostic SHA/current one-arrow instruction, `git diff --check`, and an independent read-only documentation review. Commit repository documents only after the evidence is exact; keep sibling `AGENTS.md` and `MYGO_DESIGN_SPEC.md` as local authority files outside the repository.

### Final review evidence (2026-08-17)

- Task 1 and Task 2 implementation steps are complete. Recursive subpackage hardening commit `014f7d7dd0b30d6d73c4c2b2e176f0148c5dabb3` was scoped re-reviewed; both final findings are addressed and no new breakage was found.
- Final whole-tree verification is 83 suites / 461 tests / 0 failures / 0 errors / 0 skipped. The added regression changed only test evidence; the rebuilt playable JAR stayed byte-identical at `586,096` bytes with SHA-256 `82C147FEAE06236D56F29BCC3AA8301EC3F73E1C5197504831B4015BCC4F9CEF`, so reinstall was unnecessary.
- The only remaining player gate is the existing one-arrow step: F3 on, fully stationary, exact vanilla bow at full draw, release once, save and fully exit; reply `修复一箭完成，游戏已关闭；看到箭` or `修复一箭完成，游戏已关闭；未看到箭`. This remains a separate player-acceptance gate, not an unfinished implementation checkbox.
