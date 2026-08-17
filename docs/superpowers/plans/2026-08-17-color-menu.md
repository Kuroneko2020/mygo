# Stage 11A Color Menu Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add precise in-game `#AARRGGBB` editing and live preview for the CS body, CS outline, target frame, accepted marker, and rejected marker colors without changing gameplay authority.

**Architecture:** A Minecraft-independent codec and editor state own strict text validation and the last legal color. Client config migrates sequentially to v3 to add `CsCrosshairConfig.outlineColorArgb`; the existing immutable appearance draft remains the only legal preview/save value. `ClientAppearanceConfigScreen` adapts five persistent editor states to `EditBox` rows and a checkerboard swatch, while existing HUD/world renderers continue consuming the runtime appearance snapshot.

**Tech Stack:** Java 25 records, Gson, Minecraft 26.2/Fabric GUI and render extraction APIs, JUnit 5, Gradle 9.5.1.

## Global Constraints

- Accept exactly `#[0-9A-Fa-f]{8}`; do not trim, infer alpha, accept `0x`, or silently repair input.
- Format every legal value as uppercase, zero-padded `#AARRGGBB`; `AA=00` is legal.
- Keep JSON colors as exact signed 32-bit integers; never encode them as strings.
- Upgrade both configuration documents sequentially from v2 to v3. Client v2 gains an opaque-black CS outline; gameplay v2 changes only `formatVersion`.
- This plan does not edit protocol classes, but config v3 must ship atomically with the paired Stage 9C-1 protocol `1.3` / `TRIDENT_RELEASE` plan because the shared format also appears in gameplay handshake JSON. Never merge, build, install, or advertise this v3 color candidate independently against protocol `1.2`.
- Do not change payload shapes, revision behavior, randomization, target-region rules, or runtime modes.
- A legal edit updates the immutable draft and live client appearance immediately. An illegal edit changes only raw screen text and disables Done.
- Done saves the complete legal draft atomically. Cancel, Esc, external screen replacement, and save failure restore the complete opening snapshot.
- Reset previews complete v3 defaults but does not replace the opening rollback snapshot.
- Colors remain editable when their corresponding feature is disabled.
- Do not add a standalone menu entry, gameplay hot reload, a color picker, channel sliders, or unrelated advanced settings.
- Preserve the original attack indicator and all existing third-person, spectator, hidden-HUD, and F3 fallback rules.
- Do not add dependencies or launch Minecraft, `runClient`, or `runServer`.
- Automatic tests/build prove only the source candidate; alpha appearance and rollback remain player acceptance.

The cross-task interfaces are fixed as follows:

```java
public final class ArgbHexCodec {
    public static String format(int argb);
    public static int parse(String text);
}

public record CsCrosshairConfig(
        CsCrosshairStyle style,
        double length,
        double thickness,
        double gap,
        boolean tStyle,
        boolean centerDot,
        double centerDotSize,
        int colorArgb,
        boolean outline,
        int outlineColorArgb,
        double outlineThickness
) {}

record ArgbEditorState(
        String rawText,
        int lastValidArgb,
        java.util.Optional<Error> error
) {
    enum Error { INVALID_FORMAT }
    record EditResult(ArgbEditorState state, java.util.OptionalInt acceptedArgb) {}

    static ArgbEditorState fromArgb(int argb);
    EditResult edit(String replacement);
    boolean valid();
}
```

---

### Task 1: Strict ARGB text codec

**Files:**
- Create: `src/main/java/dev/reasonix/mygo/config/ArgbHexCodec.java`
- Create: `src/test/java/dev/reasonix/mygo/config/ArgbHexCodecTest.java`

**Interfaces:**
- Produces: `ArgbHexCodec.format(int) -> String` and `ArgbHexCodec.parse(String) -> int` for Tasks 3 and 4.
- Throws: `IllegalArgumentException("ARGB color must match #AARRGGBB")` for every invalid or null input.

- [ ] **Step 1: Write the failing codec tests**

Add tests with these literal expectations:

```java
@Test
void formatsEveryBoundaryAsNineUppercaseCharacters() {
    assertEquals("#00000000", ArgbHexCodec.format(0x00000000));
    assertEquals("#7FFFFFFF", ArgbHexCodec.format(0x7FFFFFFF));
    assertEquals("#80000000", ArgbHexCodec.format(0x80000000));
    assertEquals("#FFFFFFFF", ArgbHexCodec.format(0xFFFFFFFF));
    assertEquals("#0012AB0F", ArgbHexCodec.format(0x0012AB0F));
}

@Test
void parsesLowercaseAndPreservesAllThirtyTwoBits() {
    assertEquals(0x0012AB0F, ArgbHexCodec.parse("#0012ab0f"));
    assertEquals(Integer.MIN_VALUE, ArgbHexCodec.parse("#80000000"));
    assertEquals(-1, ArgbHexCodec.parse("#FFFFFFFF"));
}
```

Use a parameterized test over this exact invalid set: `null`, `""`, `"#"`, `"#112233"`, `"#0112233"`, `"#001122334"`, `"00112233"`, `"0x00112233"`, `" #00112233"`, `"#00112233 "`, `"#00112G33"`, and `"#00112233extra"`. Assert the exact exception message.

- [ ] **Step 2: Run RED**

Run:

```powershell
.\gradlew.bat test --tests '*ArgbHexCodecTest' --rerun-tasks --no-daemon --console=plain
```

Expected: `compileTestJava` fails because `ArgbHexCodec` does not exist.

- [ ] **Step 3: Implement the codec**

Use one anchored pattern and unsigned parsing:

```java
package dev.reasonix.mygo.config;

import java.util.Locale;
import java.util.regex.Pattern;

public final class ArgbHexCodec {
    private static final Pattern EXACT = Pattern.compile("#[0-9A-Fa-f]{8}");
    private static final String ERROR = "ARGB color must match #AARRGGBB";

    private ArgbHexCodec() {
    }

    public static String format(int argb) {
        return String.format(Locale.ROOT, "#%08X", Integer.toUnsignedLong(argb));
    }

    public static int parse(String text) {
        if (text == null || !EXACT.matcher(text).matches()) {
            throw new IllegalArgumentException(ERROR);
        }
        return (int) Long.parseUnsignedLong(text.substring(1), 16);
    }
}
```

- [ ] **Step 4: Run GREEN and commit**

```powershell
.\gradlew.bat test --tests '*ArgbHexCodecTest' --rerun-tasks --no-daemon --console=plain
git diff --check
git add -- src/main/java/dev/reasonix/mygo/config/ArgbHexCodec.java src/test/java/dev/reasonix/mygo/config/ArgbHexCodecTest.java
git commit -m "feat: add strict ARGB text codec"
```

---

### Task 2: Config v3 migration and configurable CS outline rendering

**Files:**
- Modify: `src/main/java/dev/reasonix/mygo/config/ConfigFormat.java`
- Modify: `src/main/java/dev/reasonix/mygo/config/CsCrosshairConfig.java`
- Modify: `src/main/java/dev/reasonix/mygo/config/MyGoConfigJson.java`
- Modify: `src/main/java/dev/reasonix/mygo/crosshair/CsCrosshairLayout.java`
- Modify: `src/client/java/dev/reasonix/mygo/client/ClientAppearanceDraft.java`
- Modify: `src/test/java/dev/reasonix/mygo/config/ConfigModelsTest.java`
- Modify: `src/test/java/dev/reasonix/mygo/config/MyGoConfigJsonTest.java`
- Modify: `src/test/java/dev/reasonix/mygo/config/MyGoConfigFileTest.java`
- Modify: `src/test/java/dev/reasonix/mygo/client/ClientAppearanceDraftTest.java`
- Modify: `src/test/java/dev/reasonix/mygo/crosshair/CsCrosshairLayoutTest.java`

**Interfaces:**
- Consumes: v0, v1, and v2 gameplay/client JSON.
- Produces: current v3 records and JSON, with `outlineColorArgb` between `outline` and `outlineThickness` in the Java record and encoded object.
- Produces: `CsCrosshairLayout.compute` outline commands colored with `config.outlineColorArgb()` and emitted before body commands.

- [ ] **Step 1: Write failing v3 model, migration, and layout tests**

Make these assertions before production edits:

```java
assertEquals(3, ConfigFormat.CURRENT_VERSION);
assertEquals(0xFF000000, CsCrosshairConfig.defaults().outlineColorArgb());
```

Add a literal v2 client document containing all existing CS fields except `outlineColorArgb`, plus non-default `frameColor`, `acceptedMarkerColor`, and `rejectedMarkerColor`. Assert `sourceFormatVersion()==2`, `migrated()==true`, final version `3`, all old values unchanged, and outline color `0xFF000000`.

Add a literal v2 gameplay document and compare parsed JSON after migration: only `formatVersion` changes from `2` to `3`. Retain explicit v0→v1→v2→v3 and v1→v2→v3 tests.

For a v3 client document, independently replace `outlineColorArgb` with missing, `null`, `1.5`, `"-1"`, `2147483648`, and `-2147483649`; every case must throw `MyGoConfigException`. Round-trip `0x00000000`, `0x80000000`, and `0xFFFFFFFF` without bit loss.

Change the outline layout expectation to a configured translucent value:

```java
private static final int OUTLINE_COLOR = 0x40123456;

assertEquals(OUTLINE_COLOR, commands.getFirst().argb());
assertEquals(COLOR, commands.get(commands.size() / 2).argb());
```

Keep the existing assertions that outline commands precede body commands and `outline=false` emits no outline commands.

- [ ] **Step 2: Run RED**

```powershell
.\gradlew.bat test --tests '*ConfigModelsTest' --tests '*MyGoConfigJsonTest' --tests '*CsCrosshairLayoutTest' --rerun-tasks --no-daemon --console=plain
```

Expected: compilation fails on the absent `outlineColorArgb` accessor and the current version remains `2`.

- [ ] **Step 3: Add the v3 model and update every constructor site**

Set `ConfigFormat.CURRENT_VERSION = 3`. Add `int outlineColorArgb` after `boolean outline`; defaults use `0xFF000000`.

Update every `CsCrosshairConfig` constructor invocation in these exact files so the new argument is never dropped:

```text
src/client/java/dev/reasonix/mygo/client/ClientAppearanceDraft.java
src/main/java/dev/reasonix/mygo/config/MyGoConfigJson.java
src/test/java/dev/reasonix/mygo/client/ClientAppearanceDraftTest.java
src/test/java/dev/reasonix/mygo/config/ConfigModelsTest.java
src/test/java/dev/reasonix/mygo/config/MyGoConfigJsonTest.java
src/test/java/dev/reasonix/mygo/crosshair/CsCrosshairLayoutTest.java
```

Copy operations use `source.outlineColorArgb()`; new fixtures use their named literal. Change version-specific test names/assertions from v2 to v3, change the unsupported model version from `3` to `4`, and change unversioned test regexes in `MyGoConfigJsonTest` and `MyGoConfigFileTest` from literal version `2` to `3`.

- [ ] **Step 4: Implement the exact sequential migration**

Encode/decode `outlineColorArgb` as an integer. Keep the v1→v2 shape truly v2 by removing the new member before inserting a default CS object, then add the v2→v3 branch:

```java
if (sourceVersion == 1) {
    if (documentKind == DocumentKind.CLIENT_APPEARANCE
            && !root.has("csCrosshair")) {
        JsonObject versionTwoCrosshair = encodeCsCrosshair(CsCrosshairConfig.defaults());
        versionTwoCrosshair.remove("outlineColorArgb");
        root.add("csCrosshair", versionTwoCrosshair);
    }
    root.addProperty("formatVersion", 2);
    return 2;
}
if (sourceVersion == 2) {
    if (documentKind == DocumentKind.CLIENT_APPEARANCE) {
        JsonObject crosshair = readObject(root, "csCrosshair");
        addIfAbsent(
                crosshair,
                "outlineColorArgb",
                CsCrosshairConfig.defaults().outlineColorArgb()
        );
    }
    root.addProperty("formatVersion", 3);
    return 3;
}
```

Do not replace an existing null or wrong-typed member: `JsonObject.has` must leave it for strict v3 decoding to reject.

- [ ] **Step 5: Replace the hard-coded outline color and run GREEN**

Delete `CsCrosshairLayout.OUTLINE_ARGB`. Pass `config.outlineColorArgb()` to every expanded outline command; leave geometry, clipping, order, and body color untouched.

```powershell
.\gradlew.bat test --tests '*Config*' --tests '*CsCrosshairLayoutTest' --tests '*MyGoHandshakeTest' --tests '*PayloadCodecTest' --rerun-tasks --no-daemon --console=plain
.\gradlew.bat compileJava compileClientJava --rerun-tasks --no-daemon --console=plain
git diff --check
git add -- src/main/java/dev/reasonix/mygo/config src/main/java/dev/reasonix/mygo/crosshair/CsCrosshairLayout.java src/client/java/dev/reasonix/mygo/client/ClientAppearanceDraft.java src/test/java/dev/reasonix/mygo/config src/test/java/dev/reasonix/mygo/client/ClientAppearanceDraftTest.java src/test/java/dev/reasonix/mygo/crosshair/CsCrosshairLayoutTest.java
git commit -m "feat: migrate appearance colors to config v3"
```

---

### Task 3: Immutable color draft updates and invalid intermediate editor state

**Files:**
- Create: `src/client/java/dev/reasonix/mygo/client/ArgbEditorState.java`
- Create: `src/test/java/dev/reasonix/mygo/client/ArgbEditorStateTest.java`
- Modify: `src/client/java/dev/reasonix/mygo/client/ClientAppearanceDraft.java`
- Modify: `src/test/java/dev/reasonix/mygo/client/ClientAppearanceDraftTest.java`

**Interfaces:**
- Consumes: `ArgbHexCodec` and v3 appearance records.
- Produces: `ArgbEditorState.fromArgb`, `edit`, and `valid` exactly as declared above.
- Produces: `ClientAppearanceDraft.withCsColor(int)`, `withCsOutlineColor(int)`, `withFrameColor(int)`, `withAcceptedMarkerColor(int)`, and `withRejectedMarkerColor(int)`.

- [ ] **Step 1: Write failing editor-state tests**

Cover these transitions:

```java
ArgbEditorState initial = ArgbEditorState.fromArgb(0x80112233);
assertEquals("#80112233", initial.rawText());
assertTrue(initial.valid());

ArgbEditorState.EditResult invalid = initial.edit("#8011");
assertEquals("#8011", invalid.state().rawText());
assertEquals(0x80112233, invalid.state().lastValidArgb());
assertEquals(ArgbEditorState.Error.INVALID_FORMAT, invalid.state().error().orElseThrow());
assertTrue(invalid.acceptedArgb().isEmpty());

ArgbEditorState.EditResult legal = invalid.state().edit("#00abcdef");
assertEquals(0x00ABCDEF, legal.acceptedArgb().orElseThrow());
assertEquals("#00abcdef", legal.state().rawText());
assertEquals(0x00ABCDEF, legal.state().lastValidArgb());
assertTrue(legal.state().valid());
```

Feed a sequence of eight incomplete strings followed by one valid string and count non-empty `acceptedArgb`; require exactly one. Assert `fromArgb(legal.lastValidArgb())` canonicalizes it to uppercase, which is the Reset/reopen/save-failure path.

- [ ] **Step 2: Run RED, then implement `ArgbEditorState`**

```powershell
.\gradlew.bat test --tests '*ArgbEditorStateTest' --rerun-tasks --no-daemon --console=plain
```

Implementation rules:

```java
static ArgbEditorState fromArgb(int argb) {
    return new ArgbEditorState(ArgbHexCodec.format(argb), argb, Optional.empty());
}

EditResult edit(String replacement) {
    try {
        int parsed = ArgbHexCodec.parse(replacement);
        return new EditResult(
                new ArgbEditorState(replacement, parsed, Optional.empty()),
                OptionalInt.of(parsed)
        );
    } catch (IllegalArgumentException exception) {
        return new EditResult(
                new ArgbEditorState(
                        Objects.requireNonNullElse(replacement, ""),
                        lastValidArgb,
                        Optional.of(Error.INVALID_FORMAT)
                ),
                OptionalInt.empty()
        );
    }
}

boolean valid() {
    return error.isEmpty();
}
```

The record compact constructor requires non-null `rawText` and `error`; it does not reparse an invalid raw value.

- [ ] **Step 3: Write failing field-isolation and composition tests**

Starting from the existing `nonDefaultAppearance()`, call all five setters with distinct bit patterns. Assert each call changes only its target and that the composed result retains style, geometry, toggles, widths, durations, sound, and the four other colors. Assert `reset()` returns all five v3 defaults and `cancelledConfig()` remains the original after edits and Reset.

- [ ] **Step 4: Implement draft setters and run GREEN**

Every `CsCrosshairConfig` copy preserves both body and outline colors unless its matching setter is called. Expand the private `withAppearance` helper to accept `frameColor`, `acceptedMarkerColor`, and `rejectedMarkerColor`; every existing caller passes the current value, while the matching setter passes its replacement.

```powershell
.\gradlew.bat test --tests '*ArgbEditorStateTest' --tests '*ClientAppearanceDraftTest' --rerun-tasks --no-daemon --console=plain
git diff --check
git add -- src/client/java/dev/reasonix/mygo/client/ArgbEditorState.java src/client/java/dev/reasonix/mygo/client/ClientAppearanceDraft.java src/test/java/dev/reasonix/mygo/client/ArgbEditorStateTest.java src/test/java/dev/reasonix/mygo/client/ClientAppearanceDraftTest.java
git commit -m "feat: add transactional appearance color editing"
```

---

### Task 4: Five in-game color rows, checkerboard preview, and bilingual errors

**Files:**
- Modify: `src/client/java/dev/reasonix/mygo/client/ClientAppearanceConfigScreen.java`
- Modify: `src/client/resources/assets/mygo/lang/en_us.json`
- Modify: `src/client/resources/assets/mygo/lang/zh_cn.json`
- Create: `src/test/java/dev/reasonix/mygo/client/ColorMenuResourceContractTest.java`

**Interfaces:**
- Consumes: the five draft setters and five `ArgbEditorState` instances.
- Produces: five always-editable `EditBox` groups, each with a translated label, 32-character input ceiling, checkerboard swatch, last-valid ARGB overlay, and field-local error.
- Produces: `doneButton.active == allColorEditorsValid()`.

- [ ] **Step 1: Write the failing bilingual resource contract**

Load both language JSON resources and require nonblank strings for these keys:

```text
mygo.config.appearance.cs.color
mygo.config.appearance.cs.outline_color
mygo.config.appearance.frame_color
mygo.config.appearance.accepted_marker_color
mygo.config.appearance.rejected_marker_color
mygo.config.appearance.color_error
```

Require both `color_error` strings to contain literal `#AARRGGBB`. Require the old `mygo.config.appearance.cs.color_note` key to be absent after the implementation.

- [ ] **Step 2: Run RED and add exact translations**

```powershell
.\gradlew.bat test --tests '*ColorMenuResourceContractTest' --rerun-tasks --no-daemon --console=plain
```

Use these texts:

```json
"mygo.config.appearance.cs.color": "CS Crosshair Color",
"mygo.config.appearance.cs.outline_color": "CS Outline Color",
"mygo.config.appearance.frame_color": "Target Frame Color",
"mygo.config.appearance.accepted_marker_color": "Accepted Marker Color",
"mygo.config.appearance.rejected_marker_color": "Rejected Marker Color",
"mygo.config.appearance.color_error": "Must be #AARRGGBB (AA is opacity)"
```

```json
"mygo.config.appearance.cs.color": "CS 准心主体颜色",
"mygo.config.appearance.cs.outline_color": "CS 准心边框颜色",
"mygo.config.appearance.frame_color": "方块有效区框线颜色",
"mygo.config.appearance.accepted_marker_color": "操作成功标记颜色",
"mygo.config.appearance.rejected_marker_color": "操作失败标记颜色",
"mygo.config.appearance.color_error": "必须是 #AARRGGBB（AA 为透明度）"
```

Rename the existing outline toggle labels to `CS Outline` / `CS 准心边框`; delete the JSON-only color note from both resources and from the screen.

- [ ] **Step 3: Add persistent screen-local editor state**

Use a private enum with this order:

```java
private enum ColorField {
    CS_BODY,
    CS_OUTLINE,
    FRAME,
    ACCEPTED_MARKER,
    REJECTED_MARKER
}
```

Add `EnumMap<ColorField, ArgbEditorState> colorEditors`, `EnumMap<ColorField, ColorEditorWidgets> colorWidgets`, `Button doneButton`, and an optional `ColorFocusSnapshot(field, cursor, highlight)` that survives widget rebuilds. Initialize `colorEditors` once in the constructor from `manager.current()`; never recreate it in `init()`.

At the start of `init()`, clear only `colorWidgets`. Insert rows in this exact semantic order:

1. CS body after gap and before T-style.
2. CS outline immediately after the outline toggle.
3. Frame after frame width.
4. Accepted marker then rejected marker immediately after marker duration.

Every row remains active even if CS, outline, frame, or marker display is off.

- [ ] **Step 4: Wire legal preview, illegal isolation, focus preservation, and transactions**

Create each `EditBox` with `setMaxLength(32)`, call `setValue(state.rawText())` before installing its responder, and keep a `ColorEditorWidgets` record containing input, swatch, and preallocated error widget.

The responder follows this exact branch:

```java
ArgbEditorState.EditResult result = colorEditors.get(field).edit(rawText);
colorEditors.put(field, result.state());
updateColorWidgets(field);
if (result.acceptedArgb().isPresent()) {
    int argb = result.acceptedArgb().getAsInt();
    draft = switch (field) {
        case CS_BODY -> draft.withCsColor(argb);
        case CS_OUTLINE -> draft.withCsOutlineColor(argb);
        case FRAME -> draft.withFrameColor(argb);
        case ACCEPTED_MARKER -> draft.withAcceptedMarkerColor(argb);
        case REJECTED_MARKER -> draft.withRejectedMarkerColor(argb);
    };
    preview();
}
doneButton.active = allColorEditorsValid();
```

The error widget always reserves its layout height and toggles `visible`; its message is the localized `color_error`. The swatch retains `lastValidArgb`, draws four opaque alternating checker cells first, overlays the ARGB color second, and draws a red border when invalid or a neutral border when valid. Implement it as a private `AbstractWidget` using `GuiGraphicsExtractor.fill` and `outline`; narration adds the row label as `NarratedElementType.TITLE`.

Before `super.rebuildWidgets()`, map `getFocused()` back to a current color input and capture its field, `getCursorPosition()`, and `getHighlightPos()`. After rebuilding, call `setInitialFocus` on the corresponding new input, clamp both indexes to the rebuilt raw-text length, then restore them with `setCursorPosition(...)` and `setHighlightPos(...)`. Clear the snapshot after restoration and whenever Reset or save-failure rollback regenerates canonical text. This preserves raw state, caret, selection, and color-field focus across toggle rebuilds and resize without restoring stale focus when the user actually clicked another widget.

`addFooter()` assigns `doneButton` and initializes its active state. `saveAndClose()` returns without saving if any editor is invalid. Reset replaces the draft with v3 defaults, rebuilds all five states through `ArgbEditorState.fromArgb`, clears errors, previews once, and preserves `draft.cancelledConfig()`. Save failure restores the original draft, regenerates all five canonical original texts, rolls back the runtime, keeps the page open, and shows the existing full save-failure message. Existing Cancel/Esc/`removed()` logic remains the single complete rollback path.

- [ ] **Step 5: Compile and run focused GREEN**

```powershell
.\gradlew.bat test --tests '*Argb*' --tests '*ClientAppearanceDraftTest' --tests '*ColorMenuResourceContractTest' --tests '*Crosshair*' --rerun-tasks --no-daemon --console=plain
.\gradlew.bat compileClientJava --rerun-tasks --no-daemon --console=plain
git diff --check
git add -- src/client/java/dev/reasonix/mygo/client/ClientAppearanceConfigScreen.java src/client/resources/assets/mygo/lang/en_us.json src/client/resources/assets/mygo/lang/zh_cn.json src/test/java/dev/reasonix/mygo/client/ColorMenuResourceContractTest.java
git commit -m "feat: expose appearance colors in Mod Menu"
```

---

### Task 5: Regression gates, alpha evidence, project records, and build candidate

**Files:**
- Modify: `README.md`
- Modify: `DEVELOPMENT_PLAN.md`
- Modify: `DEVELOPMENT_PROGRESS.md`
- Modify: `TESTING_GUIDE.md`
- Modify outside the Git repository: `../MYGO_DESIGN_SPEC.md`
- Modify outside the Git repository: `../AGENTS.md`

**Interfaces:**
- Consumes: Tasks 1–4 commits and the existing Stage 9B/10/11 regression suite.
- Produces: a verified source/build candidate and an exact Stage 11A player test sequence; it does not produce player acceptance.

- [ ] **Step 1: Audit render consumers and authority boundaries**

Verify by source diff that:

- CS body/center dot consume `colorArgb`; CS outline consumes only `outlineColorArgb`.
- `BlockTargetFrame` still sends `frameColor` through `VertexConsumer.setColor(int)` on `RenderTypes.lines()`.
- `ActionFeedbackHud` still sends accepted/rejected colors directly to GUI fills.
- `runtime.applyAppearance` remains client-local and this color work changes no authority behavior outside config format/JSON.
- This plan leaves `MyGoProtocol`, payload classes, capability bits, and revision code untouched; the paired trident plan owns protocol 1.3 and the atomic Stage 9C required bundle.

Record that integer flow is automatic evidence, while actual `00/80/FF` blending for the 3D line pipeline remains an explicit player gate; do not claim alpha rendering from integer equality alone.

- [ ] **Step 2: Run fresh full verification**

```powershell
.\gradlew.bat clean build --rerun-tasks --no-daemon --console=plain
```

Parse all JUnit XML and require zero failures, errors, and skipped tests, with no regression below the pre-Stage-11A baseline of 83 suites / 461 tests:

```powershell
[xml[]]$reports = Get-ChildItem 'build\test-results\test\TEST-*.xml' | ForEach-Object { [xml](Get-Content -Raw $_.FullName) }
$totals = [pscustomobject]@{
    Suites = $reports.Count
    Tests = ($reports | ForEach-Object { [int]$_.testsuite.tests } | Measure-Object -Sum).Sum
    Failures = ($reports | ForEach-Object { [int]$_.testsuite.failures } | Measure-Object -Sum).Sum
    Errors = ($reports | ForEach-Object { [int]$_.testsuite.errors } | Measure-Object -Sum).Sum
    Skipped = ($reports | ForEach-Object { [int]$_.testsuite.skipped } | Measure-Object -Sum).Sum
}
$totals
if ($totals.Suites -lt 83 -or $totals.Tests -lt 461 -or $totals.Failures -ne 0 -or $totals.Errors -ne 0 -or $totals.Skipped -ne 0) { throw 'Stage 11A verification gate failed' }
```

Confirm the build output shows both `compileJava` and `compileClientJava` executed successfully.

- [ ] **Step 3: Verify the playable JAR without installing or launching**

```powershell
$jars = @(Get-ChildItem 'build\libs\*.jar' | Where-Object { $_.Name -notmatch '-sources\.jar$' })
if ($jars.Count -ne 1) { throw "Expected one playable JAR, found $($jars.Count)" }
$jar = $jars[0]
$hash = Get-FileHash -Algorithm SHA256 $jar.FullName
$entries = @(& jar tf $jar.FullName)
$nested = @($entries | Where-Object { $_ -match '\.jar$' })
if ($nested.Count -ne 0) { throw "Playable JAR contains nested JARs: $($nested -join ', ')" }
[pscustomobject]@{ Path=$jar.FullName; Bytes=$jar.Length; Sha256=$hash.Hash; Entries=$entries.Count; NestedJars=$nested.Count }
```

Also run `git diff --check` and the existing common-source client-reference scan used by the latest integration record. Do not copy to the test instance in this task; the integration owner installs the combined color/trident batch only after both plans pass.

- [ ] **Step 4: Update exact project records**

Make these concrete changes:

- `README.md`: replace “format v2 / colors JSON-only” with “format v3 / five precise menu colors implemented”; retain standalone-entry, hot-reload, visual-matrix, and player-acceptance gaps.
- `DEVELOPMENT_PLAN.md`: check the five-color menu item; keep unrelated advanced parameters and standalone entry unchecked.
- `DEVELOPMENT_PROGRESS.md`: append the v3 migration, codec/editor invariants, focused/full commands, actual XML totals, JAR bytes/hash, and the boundary that alpha/rollback are unaccepted until the player test.
- `TESTING_GUIDE.md`: remove the JSON-only instruction and add the seven-step player sequence from the paired design: five distinct alpha colors; invalid/incomplete/overlong input; Cancel/Esc/external replacement; Reset-then-Cancel and Reset-then-Done; reopen/restart persistence; `#00112233/#80112233/#FF112233` alpha comparison; outline/fallback/randomization regression.
- `../MYGO_DESIGN_SPEC.md`: add a dated Stage 11A decision section documenting v3, the five fields, strict text format, preview/save/rollback rules, and exclusions.
- `../AGENTS.md`: update only the minimal current-stage/next-gate summary and point detailed evidence back to `DEVELOPMENT_PROGRESS.md` and `TESTING_GUIDE.md`.

For worktrees, `../MYGO_DESIGN_SPEC.md` and `../AGENTS.md` mean the canonical sibling files under `Minecraft/模组开发/MyGO`, not the `.codex-work` parent. Preserve historical evidence instead of rewriting old test claims.

- [ ] **Step 5: Commit repository records and hand off player gates**

```powershell
git add -- README.md DEVELOPMENT_PLAN.md DEVELOPMENT_PROGRESS.md TESTING_GUIDE.md
git commit -m "docs: record Stage 11A color menu candidate"
git status --short
```

The final handoff must state separately: source/tests/build status, whether the combined JAR was installed by the integration owner, and unverified player-visible behavior. Do not call Stage 11A player-complete until the user confirms all five rendered colors, `00/80/FF` alpha (especially the 3D frame), invalid-input isolation, complete rollback, persistence, and fallback regressions.
