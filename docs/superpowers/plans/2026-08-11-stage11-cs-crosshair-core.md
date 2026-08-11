# Stage 11 CS Crosshair Core Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the vanilla crosshair with a configurable CS-style renderer while preserving gameplay authority and the existing fallback/attack indicator behavior.

**Architecture:** Add a pure config/layout layer, migrate client JSON to v2, render layout commands from the existing projection-aware movement gap plus a short action pulse, then expose the core fields in the existing vanilla-component appearance screen. Minecraft rendering stays a thin adapter.

**Tech Stack:** Java 25 records/enums, Gson, Minecraft 26.2 HUD extraction API, JUnit 5.

## Global Constraints

- CS appearance is client-only and must never affect hidden randomization or server authority.
- `csCrosshairEnabled=false` preserves the current vanilla-spread behavior byte-for-byte where practical.
- `csCrosshairEnabled=true` fully replaces vanilla crosshair but preserves the vanilla attack indicator.
- Config format becomes v2 with safe v0→v1→v2 and v1→v2 migrations.
- Style 2/3/4/5 semantics and exact defaults/ranges come from the paired design spec.
- Style 5 responds only to authoritative action pulse, not movement.
- Do not implement free-form color editor, independent menu entry or gameplay hot reload in this batch.
- Do not launch Minecraft; visual acceptance remains pending.
- Follow RED → verify failure → minimal GREEN for every production behavior.

The configuration/layout interfaces are fixed before implementation:

```java
enum CsCrosshairStyle {
    STYLE_2_SPLIT, STYLE_3_DYNAMIC, STYLE_4_STATIC, STYLE_5_LEGACY
}

record CsCrosshairConfig(
        CsCrosshairStyle style,
        double length, double thickness, double gap,
        boolean tStyle, boolean centerDot, double centerDotSize,
        int colorArgb, boolean outline, double outlineThickness
) {}

List<CsCrosshairRect> CsCrosshairLayout.compute(
        int viewportWidth, int viewportHeight,
        int centerX, int centerY,
        CsCrosshairConfig config,
        CrosshairGapMath.ProjectedGap movementGap,
        double legacyPulsePixels
);
```

---

### Task 1: Config model and v2 migration

**Files:**
- Create: `src/main/java/dev/reasonix/mygo/config/CsCrosshairStyle.java`
- Create: `src/main/java/dev/reasonix/mygo/config/CsCrosshairConfig.java`
- Modify: `src/main/java/dev/reasonix/mygo/config/ClientAppearanceConfig.java`
- Modify: `src/main/java/dev/reasonix/mygo/config/ConfigFormat.java`
- Modify: `src/main/java/dev/reasonix/mygo/config/MyGoConfigJson.java`
- Modify: `src/test/java/dev/reasonix/mygo/config/ConfigModelsTest.java`
- Modify: `src/test/java/dev/reasonix/mygo/config/MyGoConfigJsonTest.java`

**Interfaces:**
- Produces validated `CsCrosshairConfig.defaults()` and `ClientAppearanceConfig.csCrosshair()`.

- [ ] **Step 1: Write failing model tests**

Assert every literal default and reject non-finite/out-of-range length, thickness, gap, dot size and outline thickness plus null style.

- [ ] **Step 2: Run RED and implement minimal records**

Run: `./gradlew.bat test --tests "*ConfigModelsTest" --rerun-tasks --no-daemon --console=plain`

- [ ] **Step 3: Write failing migration tests**

Use literal v0 and v1 JSON fixtures. Assert client defaults are inserted, existing appearance values preserved, gameplay shape preserved except version, v2 round-trip exact, unknown style/wrong type rejected.

- [ ] **Step 4: Implement v2 migration and run GREEN**

Run: `./gradlew.bat test --tests "*ConfigModelsTest" --tests "*MyGoConfigJsonTest" --rerun-tasks --no-daemon --console=plain`

- [ ] **Step 5: Commit**

Commit: `feat: add CS crosshair configuration v2`

### Task 2: Pure layout and action pulse

**Files:**
- Create: `src/main/java/dev/reasonix/mygo/crosshair/CsCrosshairRect.java`
- Create: `src/main/java/dev/reasonix/mygo/crosshair/CsCrosshairLayout.java`
- Create: `src/client/java/dev/reasonix/mygo/client/feedback/ClientCrosshairPulseState.java`
- Test: `src/test/java/dev/reasonix/mygo/crosshair/CsCrosshairLayoutTest.java`
- Test: `src/test/java/dev/reasonix/mygo/client/feedback/ClientCrosshairPulseStateTest.java`

**Interfaces:**
- `CsCrosshairLayout.compute(viewportWidth, viewportHeight, centerX, centerY, config, projectedGap, legacyPulsePixels)` returns immutable ordered fill commands.
- Pulse state accepts `(epoch, actionId, nowNanos)`, dedupes, and returns a linearly decayed `0..6` pixel value for 0.12 seconds.

- [ ] **Step 1: Write failing literal geometry tests**

For center `(50,40)`, length 4, thickness 1, gap 3 and movement gap `(6,8)`, hand-derive arm rectangles for all four styles. Add T, dot, outline, negative gap, odd/even thickness, clipping and overflow cases.

- [ ] **Step 2: Run RED**

Run: `./gradlew.bat test --tests "*CsCrosshairLayoutTest" --rerun-tasks --no-daemon --console=plain`

- [ ] **Step 3: Implement deterministic layout and run GREEN**

Keep style switching outside projection math. Emit outline commands before color commands and clip each rectangle to the viewport.

- [ ] **Step 4: Write RED/GREEN pulse tests**

Cover initial 6px, half-life linear value 3px at 0.06s, zero at 0.12s, dedupe, wrong epoch, boundary and session reset.

- [ ] **Step 5: Commit**

Commit: `feat: add CS crosshair layout core`

### Task 3: HUD renderer and feedback integration

**Files:**
- Modify: `src/client/java/dev/reasonix/mygo/client/VanillaSpreadCrosshair.java`
- Modify: `src/client/java/dev/reasonix/mygo/client/feedback/ClientActionFeedbackController.java`
- Modify: `src/client/java/dev/reasonix/mygo/client/MyGoClient.java`
- Modify: `src/client/java/dev/reasonix/mygo/client/protocol/MyGoClientProtocol.java`
- Create: `src/test/java/dev/reasonix/mygo/client/CrosshairRenderModeTest.java`
- Modify: `src/test/java/dev/reasonix/mygo/client/feedback/ClientActionFeedbackControllerTest.java`

**Interfaces:**
- Renderer consumes current `ClientAccuracyController`, runtime appearance and pulse state.
- Feedback controller records a valid authoritative action pulse independently of marker preference, then conditionally records marker.

- [ ] **Step 1: Write failing render-mode tests**

Extract a pure decision that distinguishes VANILLA_ORIGINAL, VANILLA_SPREAD and CS_CUSTOM for appearance disabled, CS enabled, spectator/third person/F3 crosshair and projection failure.

- [ ] **Step 2: Implement CS draw adapter**

Use existing `CrosshairGapMath.project`, compute layout, and draw ARGB rectangles. Preserve current original/spread branches and call the existing attack-indicator renderer after custom CS draw.

- [ ] **Step 3: Write failing feedback pulse independence test**

Prove a valid authoritative action triggers Style 5 pulse even when action marker display is disabled, while invalid authority triggers neither pulse nor marker.

- [ ] **Step 4: Implement integration and run GREEN**

Run: `./gradlew.bat test --tests "*Crosshair*" --tests "*ClientActionFeedbackControllerTest" --rerun-tasks --no-daemon --console=plain`

Run: `./gradlew.bat compileClientJava --rerun-tasks --no-daemon --console=plain`

- [ ] **Step 5: Commit**

Commit: `feat: render configurable CS crosshair`

### Task 4: Appearance menu core controls

**Files:**
- Modify: `src/client/java/dev/reasonix/mygo/client/ClientAppearanceConfigScreen.java`
- Create: `src/client/java/dev/reasonix/mygo/client/ClientAppearanceDraft.java`
- Modify: `src/client/resources/assets/mygo/lang/en_us.json`
- Modify: `src/client/resources/assets/mygo/lang/zh_cn.json`
- Create: `src/test/java/dev/reasonix/mygo/client/ClientAppearanceDraftTest.java`

**Interfaces:**
- Exposes CS enable/style/length/thickness/gap/T/dot/outline plus counter-stop sound enable/volume.

- [ ] **Step 1: Write failing draft preservation tests**

Extract package-visible `ClientAppearanceDraft` with `from(config)`, field-specific `with...` methods and `toConfig()`. Assert changing one CS field preserves frame, marker, sound and every other CS field; reset uses v2 defaults; cancel restores original.

- [ ] **Step 2: Implement scrollable/basic controls**

Use existing Minecraft buttons/sliders only. Range/step: length 0.5 in 0.5 steps, thickness 1 in integer steps, gap 1 in integer steps, sound volume 0.05 steps. Rebuild widgets after style/toggle changes while preserving draft.

- [ ] **Step 3: Add bilingual plain-language labels**

State that CS Style 5 reacts to actions, not movement; color remains JSON-only in this batch. Do not claim gameplay settings hot reload.

- [ ] **Step 4: Run tests/compile and commit**

Run: `./gradlew.bat test --tests "*Config*" --tests "*Crosshair*" --rerun-tasks --no-daemon --console=plain`

Run: `./gradlew.bat compileClientJava --rerun-tasks --no-daemon --console=plain`

Commit: `feat: expose CS crosshair core settings`

### Task 5: Crosshair regression

**Files:**
- Modify only defects exposed by regression tests.

- [ ] **Step 1: Run focused regression**

Run: `./gradlew.bat test --tests "*Crosshair*" --tests "*Config*" --tests "*ActionFeedback*" --rerun-tasks --no-daemon --console=plain`

- [ ] **Step 2: Run full suite and both compilers**

Run: `./gradlew.bat test compileJava compileClientJava --rerun-tasks --no-daemon --console=plain`

- [ ] **Step 3: Commit any test-driven fixes**

Commit: `test: cover CS crosshair core integration`
