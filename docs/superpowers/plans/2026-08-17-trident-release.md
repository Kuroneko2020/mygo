# Stage 9C-1 Vanilla Trident Release Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Extend the existing server-authoritative `RELEASE_USE` transaction to exact vanilla non-Riptide trident throws on Minecraft 26.2 without duplicating release logic or changing vanilla trident side effects.

**Architecture:** Add one common `BOW / TRIDENT_THROW / BYPASS` classifier used by the existing client release boundary and server runtime/raw guard. Negotiate `TRIDENT_RELEASE` at bit 11 under protocol `1.3`, while reusing the unchanged payloads, global FIFO/action ID, accuracy resolver, replay cache, `AimActionContext`, and `ProjectileMixin`.

**Tech Stack:** Java 25, Minecraft 26.2, Fabric Loader 0.19.3, Fabric API 0.156.0+26.2, Loom 1.17.17, Sponge Mixin, JUnit 5, Gradle 9.5.1, PowerShell.

## Global Constraints

- Do not add dependencies, launch Minecraft, call `runClient`, or call `runServer`.
- Support only exact `BowItem.class` and exact non-Riptide `TridentItem.class`. Subclasses, mod items, crossbows, instant projectiles, food, shields, and Riptide remain complete `BYPASS`.
- Classify tridents with the side-effect-free presence check `EnchantmentHelper.has(stack, EnchantmentEffectComponents.TRIDENT_SPIN_ATTACK_STRENGTH)`. Any spin effect is conservative `BYPASS`; only an exact trident with no such effect is `TRIDENT_THROW`.
- Never call `EnchantmentHelper.getTridentSpinAttackStrength` during classification: it consumes entity RNG before vanilla evaluates the effect and can change vanilla behavior.
- Do not reimplement charge, break threshold, durability, consumption, creative pickup, sound, statistics, owner, Loyalty, Channeling, Impaling, power `2.5F`, or uncertainty `1.0F`; those remain side effects of one server `player.releaseUsingItem()` call.
- Bow/trident use-time slowdown remains real movement for accuracy; never compensate it.
- Protocol is major `1`, minor `3`; `TRIDENT_RELEASE` is bit 11. Gameplay-enabled `FULL` atomically requires `STAGE9_REQUIRED + TRIDENT_RELEASE`. `COUNTER_STOP_SOUND` stays optional; `PROJECTILE_USE` stays absent.
- Do not add item kind, hand, enchantment, charge, durability, or environment fields to either release payload.
- One physical release uses one global `ActionKind.RELEASE_USE` ID, one FIFO slot, at most one client local release, and at most one server vanilla release.
- Only owner-matching calls reaching the existing `Projectile.shoot(DDDFF)` hook count toward `FIRED`; every non-`FIRED` outcome and every bypass produces no new marker.
- Follow RED -> named failure -> minimal GREEN. Tests/build/install are not player or dedicated-server acceptance.

## File and Interface Map

Create:

- `src/main/java/dev/reasonix/mygo/protocol/ReleaseUseKind.java`
- `src/main/java/dev/reasonix/mygo/protocol/ReleaseUseItemClassifier.java`
- `src/test/java/dev/reasonix/mygo/protocol/ReleaseUseItemClassifierTest.java`

Modify protocol/client/server files already owning the bow vertical slice; do not add another payload, dispatcher, cache, action kind, or Mixin. The new common API is:

```java
public enum ReleaseUseKind { BOW, TRIDENT_THROW, BYPASS }

public final class ReleaseUseItemClassifier {
	public static ReleaseUseKind classify(LivingEntity user);
	static ReleaseUseKind classifyShape(
			Class<?> runtimeItemClass,
			boolean usingItem,
			boolean hasTridentSpinAttackStrengthEffect
	);
}
```

`ReleaseUseKind` is internal and never serialized. Existing release payload fields, identifiers, codecs, outcome wire IDs, and `ActionKind.RELEASE_USE` remain byte-contract boundaries.

---

### Task 1: Protocol 1.3 and atomic trident capability

**Files:**

- Modify: `src/main/java/dev/reasonix/mygo/protocol/ActionCapability.java:4-16`
- Modify: `src/main/java/dev/reasonix/mygo/protocol/ProtocolCapabilities.java:47-69`
- Modify: `src/main/java/dev/reasonix/mygo/protocol/MyGoProtocol.java:9-20`
- Modify: `src/main/java/dev/reasonix/mygo/protocol/MyGoHandshake.java:70-76`
- Modify: `src/main/java/dev/reasonix/mygo/protocol/server/MyGoServerProtocol.java:135-139`
- Modify: `src/test/java/dev/reasonix/mygo/protocol/ProtocolCapabilitiesTest.java`
- Modify: `src/test/java/dev/reasonix/mygo/protocol/MyGoHandshakeTest.java`
- Modify: `src/test/java/dev/reasonix/mygo/protocol/WireIdentityTest.java`
- Modify: `src/test/java/dev/reasonix/mygo/protocol/ReleaseUsePayloadTest.java`

**Interfaces:**

- Produces `TRIDENT_RELEASE(11)`, `STAGE9C_TRIDENT`, `STAGE9C_REQUIRED`, and `PROTOCOL_MINOR == 3`.
- Preserves the Stage 9B release wire exactly.

- [ ] **Step 1: Write RED capability, handshake, and wire-reuse tests**

Add exact assertions:

```java
assertEquals(3, MyGoProtocol.PROTOCOL_MINOR);
assertTrue(new ProtocolCapabilities(1L << 11)
		.supports(ActionCapability.TRIDENT_RELEASE));
assertFalse(new ProtocolCapabilities(1L << 10)
		.supports(ActionCapability.TRIDENT_RELEASE));
assertTrue(ProtocolCapabilities.STAGE9C_TRIDENT
		.containsAll(ProtocolCapabilities.STAGE10_COUNTER_STOP_SOUND));
assertTrue(ProtocolCapabilities.STAGE9C_REQUIRED
		.containsAll(ProtocolCapabilities.STAGE9_REQUIRED));
assertTrue(ProtocolCapabilities.STAGE9C_REQUIRED
		.supports(ActionCapability.TRIDENT_RELEASE));
assertFalse(ProtocolCapabilities.STAGE9C_REQUIRED
		.supports(ActionCapability.COUNTER_STOP_SOUND));
assertFalse(ProtocolCapabilities.STAGE9C_TRIDENT
		.supports(ActionCapability.PROJECTILE_USE));
```

In `MyGoHandshakeTest`, require both directions to reject gameplay-enabled peers that only offer/ack `STAGE10_COUNTER_STOP_SOUND`; keep disabled-gameplay old-minor `VISUAL_ONLY` accepted. In `ReleaseUsePayloadTest`, assert identifiers remain `mygo:release_use_attempt` and `mygo:release_use_result`. Reflection must return these exact record component orders:

```text
attempt: sessionSeed, actionId, moveSeq, configRevision, authorityEpoch, clickYaw, clickPitch
result: actionId, moveSeq, configRevision, authorityEpoch, outcome, replayed,
        expectedNextActionId, projectileCount, sampledSlope, offsetX, offsetY,
        directionX, directionY, directionZ
```

- [ ] **Step 2: Run RED**

```powershell
.\gradlew.bat test --rerun-tasks --no-daemon --console=plain `
  --tests '*ProtocolCapabilitiesTest' --tests '*MyGoHandshakeTest' `
  --tests '*WireIdentityTest' --tests '*ReleaseUsePayloadTest'
```

Expected: compile failure for missing `TRIDENT_RELEASE/STAGE9C_*`, or minor assertion expected `3` but actual `2`; the unchanged release-shape assertions pass.

- [ ] **Step 3: Implement minimal capability integration**

```java
MINING_PIPELINE(10),
TRIDENT_RELEASE(11);

public static final ProtocolCapabilities STAGE9C_TRIDENT =
		STAGE10_COUNTER_STOP_SOUND.with(ActionCapability.TRIDENT_RELEASE);
public static final ProtocolCapabilities STAGE9C_REQUIRED =
		STAGE9_REQUIRED.with(ActionCapability.TRIDENT_RELEASE);
```

Set minor to `3`; set client/server advertised sets to `STAGE9C_TRIDENT`; use `STAGE9C_REQUIRED` in `MyGoHandshake.validateHello` and `MyGoServerProtocol.requiredCapabilities`. Leave `isCompatible` unchanged so capability requirements, not minor equality, decide `FULL`.

- [ ] **Step 4: Run GREEN and codec/cache regression**

Run Step 2 again, then:

```powershell
.\gradlew.bat test --rerun-tasks --no-daemon --console=plain `
  --tests '*PayloadCodecTest' --tests '*ReleaseUsePayloadTest' `
  --tests '*ServerReleaseUseSessionTest' --tests '*ClientReleaseUseStateTest'
```

Expected: all selected tests pass; no payload or request-identity drift.

- [ ] **Step 5: Commit**

```powershell
git add -- src/main/java/dev/reasonix/mygo/protocol/ActionCapability.java `
  src/main/java/dev/reasonix/mygo/protocol/ProtocolCapabilities.java `
  src/main/java/dev/reasonix/mygo/protocol/MyGoProtocol.java `
  src/main/java/dev/reasonix/mygo/protocol/MyGoHandshake.java `
  src/main/java/dev/reasonix/mygo/protocol/server/MyGoServerProtocol.java `
  src/test/java/dev/reasonix/mygo/protocol/ProtocolCapabilitiesTest.java `
  src/test/java/dev/reasonix/mygo/protocol/MyGoHandshakeTest.java `
  src/test/java/dev/reasonix/mygo/protocol/WireIdentityTest.java `
  src/test/java/dev/reasonix/mygo/protocol/ReleaseUsePayloadTest.java
git diff --cached --check
git commit -m "feat: negotiate trident release capability"
```

---

### Task 2: One shared exact-item/Riptide classifier

**Files:**

- Create: `src/main/java/dev/reasonix/mygo/protocol/ReleaseUseKind.java`
- Create: `src/main/java/dev/reasonix/mygo/protocol/ReleaseUseItemClassifier.java`
- Create: `src/test/java/dev/reasonix/mygo/protocol/ReleaseUseItemClassifierTest.java`

**Interfaces:** Produces the common API from the file map. Production uses only the side-effect-free `EnchantmentHelper.has(...)` effect-presence check for an actively used exact `TridentItem`; classification bytecode must not reference `getTridentSpinAttackStrength`.

- [ ] **Step 1: Write the failing matrix**

Test exact bow -> `BOW`; exact trident without the spin effect -> `TRIDENT_THROW`; exact trident with the spin effect -> `BYPASS`; `CustomBow extends BowItem`, `CustomTrident extends TridentItem`, `Item.class`, and inactive use -> `BYPASS`; null runtime class -> `NullPointerException`.

```java
assertEquals(ReleaseUseKind.TRIDENT_THROW,
		ReleaseUseItemClassifier.classifyShape(TridentItem.class, true, false));
assertEquals(ReleaseUseKind.BYPASS,
		ReleaseUseItemClassifier.classifyShape(TridentItem.class, true, true));
assertEquals(ReleaseUseKind.BYPASS,
		ReleaseUseItemClassifier.classifyShape(CustomTrident.class, true, false));
```

Add a mutation-sensitive bytecode contract test: load `ReleaseUseItemClassifier.class` through the test classloader, decode the constant pool bytes with `ISO_8859_1`, assert it contains `TRIDENT_SPIN_ATTACK_STRENGTH`, and assert it does **not** contain `getTridentSpinAttackStrength`. This prevents a later refactor from silently reintroducing the RNG-advancing evaluator.

- [ ] **Step 2: Run RED**

```powershell
.\gradlew.bat test --rerun-tasks --no-daemon --console=plain `
  --tests '*ReleaseUseItemClassifierTest'
```

Expected: compile failure because both new types are absent.

- [ ] **Step 3: Implement the classifier**

```java
public static ReleaseUseKind classify(LivingEntity user) {
	LivingEntity checked = Objects.requireNonNull(user, "user");
	ItemStack stack = checked.getUseItem();
	Class<?> itemClass = stack.getItem().getClass();
	boolean usingItem = checked.isUsingItem();
	boolean hasSpinEffect = usingItem && itemClass == TridentItem.class
			&& EnchantmentHelper.has(
					stack,
					EnchantmentEffectComponents.TRIDENT_SPIN_ATTACK_STRENGTH
			);
	return classifyShape(itemClass, usingItem, hasSpinEffect);
}

static ReleaseUseKind classifyShape(
		Class<?> itemClass,
		boolean using,
		boolean hasSpinEffect
) {
	Class<?> checked = Objects.requireNonNull(itemClass, "runtimeItemClass");
	if (!using) return ReleaseUseKind.BYPASS;
	if (checked == BowItem.class) return ReleaseUseKind.BOW;
	if (checked != TridentItem.class || hasSpinEffect) {
		return ReleaseUseKind.BYPASS;
	}
	return ReleaseUseKind.TRIDENT_THROW;
}
```

Import `EnchantmentEffectComponents`. Do not evaluate the spin value, consume entity RNG, or inspect water/rain, passenger, charge, or durability here. An effect that vanilla could happen to evaluate to zero still intentionally bypasses MyGO.

- [ ] **Step 4: Run GREEN and compile both source sets**

```powershell
.\gradlew.bat test --rerun-tasks --no-daemon --console=plain `
  --tests '*ReleaseUseItemClassifierTest'
.\gradlew.bat compileJava compileClientJava --rerun-tasks --no-daemon --console=plain
```

Expected: pass; `rg -n 'net\.minecraft\.client|dev\.reasonix\.mygo\.client' src/main/java` has no matches.

- [ ] **Step 5: Commit**

```powershell
git add -- src/main/java/dev/reasonix/mygo/protocol/ReleaseUseKind.java `
  src/main/java/dev/reasonix/mygo/protocol/ReleaseUseItemClassifier.java `
  src/test/java/dev/reasonix/mygo/protocol/ReleaseUseItemClassifierTest.java
git diff --cached --check
git commit -m "feat: classify supported release items"
```

---

### Task 3: Route ordinary trident release through the existing client FIFO

**Files:**

- Modify: `src/client/java/dev/reasonix/mygo/client/ReleaseUsePolicy.java:1-49`
- Modify: `src/client/java/dev/reasonix/mygo/client/ClientReleaseUseController.java:27-330`
- Modify comments: `src/client/java/dev/reasonix/mygo/client/mixin/MultiPlayerGameModeReleaseMixin.java:11`
- Modify comments: `src/client/java/dev/reasonix/mygo/client/MyGoClient.java:131`
- Modify: `src/test/java/dev/reasonix/mygo/client/ReleaseUsePolicyTest.java`
- Modify: `src/test/java/dev/reasonix/mygo/client/protocol/ClientReleaseUseControllerTest.java`

**Interfaces:** Replace internal `ReleaseActor.itemClass()/usingItem()` with `releaseKind()`. Bow needs `RELEASE_USE + ACTION_AUTHORITY_SYNC`; trident additionally needs `TRIDENT_RELEASE`; bypass never takes over.

- [ ] **Step 1: Write RED policy/controller tests**

Cover:

- policy: `BOW` succeeds without the trident bit; `TRIDENT_THROW` requires it; spectator, `BYPASS`, non-`FULL`, unready authority, missing base release, or missing authority sync fail;
- two enqueued actors (`BOW`, then `TRIDENT_THROW`) flush as action IDs `0,1`, release locally once each, and use their click-time yaw/pitch;
- missing trident capability returns `false` before enqueue and leaves vanilla untouched;
- queued `TRIDENT_THROW` changed to `BYPASS` before flush sends nothing, releases nothing, and consumes no ID;
- all existing channel, FIFO-full, newest-snapshot, hand/object/component fingerprint, rollback, post-send invalidation, settlement/replay marker, and boundary tests remain.

```java
assertTrue(ReleaseUsePolicy.shouldTakeOverShape(
		ReleaseUseKind.TRIDENT_THROW, false, RuntimeMode.FULL,
		true, true, true, true));
assertFalse(ReleaseUsePolicy.shouldTakeOverShape(
		ReleaseUseKind.TRIDENT_THROW, false, RuntimeMode.FULL,
		true, true, false, true));
```

- [ ] **Step 2: Run RED**

```powershell
.\gradlew.bat test --rerun-tasks --no-daemon --console=plain `
  --tests '*ReleaseUsePolicyTest' --tests '*ClientReleaseUseControllerTest'
```

Expected: compile failure because policy/actor are still class based.

- [ ] **Step 3: Implement minimal client extension**

`ReleaseUsePolicy.shouldTakeOver(Player, Snapshot)` calls the shared classifier. Its shape gate is:

```java
return !spectator
		&& kind != ReleaseUseKind.BYPASS
		&& mode == RuntimeMode.FULL
		&& authorityReady && releaseUseCapability && authoritySyncCapability
		&& (kind != ReleaseUseKind.TRIDENT_THROW || tridentReleaseCapability);
```

`PlayerReleaseActor.releaseKind()` calls `ReleaseUseItemClassifier.classify(player)`. `takeoverEligible` reclassifies at enqueue and flush. Leave the existing `PendingRelease`, hand/object/component fingerprint, `transport.canSend`, `reserve -> remember -> send -> local release -> commit`, failure cleanup, result settlement, marker, and lifecycle code unchanged. Update bow-only Javadocs; add no Mixin or dispatcher.

- [ ] **Step 4: Run GREEN and client compilation**

```powershell
.\gradlew.bat test --rerun-tasks --no-daemon --console=plain `
  --tests '*ReleaseUsePolicyTest' --tests '*ClientReleaseUseControllerTest' `
  --tests '*ClientReleaseUseStateTest' --tests '*ClientReleaseUseLogTest' `
  --tests '*ClientActionDispatcherTest'
.\gradlew.bat compileClientJava --rerun-tasks --no-daemon --console=plain
```

Expected: pass; bow and trident share FIFO/action IDs, and no missing-capability half takeover exists.

- [ ] **Step 5: Commit**

```powershell
git add -- src/client/java/dev/reasonix/mygo/client/ReleaseUsePolicy.java `
  src/client/java/dev/reasonix/mygo/client/ClientReleaseUseController.java `
  src/client/java/dev/reasonix/mygo/client/mixin/MultiPlayerGameModeReleaseMixin.java `
  src/client/java/dev/reasonix/mygo/client/MyGoClient.java `
  src/test/java/dev/reasonix/mygo/client/ReleaseUsePolicyTest.java `
  src/test/java/dev/reasonix/mygo/client/protocol/ClientReleaseUseControllerTest.java
git diff --cached --check
git commit -m "feat: route vanilla trident release on client"
```

---

### Task 4: Execute ordinary trident throws in the existing server scope

**Files:**

- Modify: `src/main/java/dev/reasonix/mygo/protocol/server/MyGoServerReleaseUseRuntime.java:29-382`
- Verify unchanged: `src/main/java/dev/reasonix/mygo/mixin/ServerGamePacketListenerImplMixin.java:62-83`
- Verify unchanged: `src/main/java/dev/reasonix/mygo/mixin/ProjectileMixin.java`
- Modify comments: `src/main/java/dev/reasonix/mygo/protocol/payload/ReleaseUseAttemptC2S.java:8`
- Modify comments: `src/main/java/dev/reasonix/mygo/protocol/payload/ReleaseUseResultS2C.java:11`
- Modify: `src/test/java/dev/reasonix/mygo/protocol/server/MyGoServerReleaseUseRuntimeTest.java`

**Interfaces:** Replace server actor class/use methods with `releaseKind()`. Add `supportsReleaseKind(ConnectionSession, ReleaseUseKind)` and a kind-aware raw-guard shape; preserve all public runtime, payload, replay, resolver, context, and Mixin APIs.

- [ ] **Step 1: Write RED server/runtime tests**

Cover exact assertions:

- fresh `TRIDENT_THROW` with one owner-matching projectile -> `FIRED`, count 1, one vanilla release; exact replay returns cached result and does not release again;
- simulated low charge and next-damage-break paths call vanilla once, observe zero projectiles, settle `NOT_FIRED`, and retain resolved aim;
- `BYPASS` -> cached `REJECTED_STATE`, zero release;
- trident without the trident bit -> cached `REJECTED_ACTION`, zero release;
- randomization disabled still executes the authoritative transaction and `FIRED`, but offset X/Y are zero;
- trident exception -> one cached `INTERNAL_ERROR`, one cleanup stop, no leaked context;
- existing bow fresh/replay/gap/stale/multi-projectile/exception tests remain.

Raw guard matrix:

```java
assertTrue(MyGoServerReleaseUseRuntime.shouldSuppressRawReleaseShape(
		true, false, RELEASE_USE_ITEM, ReleaseUseKind.BOW));
assertTrue(MyGoServerReleaseUseRuntime.shouldSuppressRawReleaseShape(
		true, true, RELEASE_USE_ITEM, ReleaseUseKind.TRIDENT_THROW));
assertFalse(MyGoServerReleaseUseRuntime.shouldSuppressRawReleaseShape(
		true, false, RELEASE_USE_ITEM, ReleaseUseKind.TRIDENT_THROW));
assertFalse(MyGoServerReleaseUseRuntime.shouldSuppressRawReleaseShape(
		true, true, RELEASE_USE_ITEM, ReleaseUseKind.BYPASS));
assertFalse(MyGoServerReleaseUseRuntime.shouldSuppressRawReleaseShape(
		true, true, START_DESTROY_BLOCK, ReleaseUseKind.TRIDENT_THROW));
assertFalse(MyGoServerReleaseUseRuntime.shouldSuppressRawReleaseShape(
		false, true, RELEASE_USE_ITEM, ReleaseUseKind.TRIDENT_THROW));
```

- [ ] **Step 2: Run RED**

```powershell
.\gradlew.bat test --rerun-tasks --no-daemon --console=plain `
  --tests '*MyGoServerReleaseUseRuntimeTest' `
  --tests '*ReleaseUseItemClassifierTest'
```

Expected: compile failure because runtime/raw guard are still bow/class based.

- [ ] **Step 3: Implement kind-aware route and execution**

Keep `authoritativeRouteNegotiated` as `FULL + RELEASE_USE + ACTION_AUTHORITY_SYNC`. Add:

```java
static boolean supportsReleaseKind(ConnectionSession connection, ReleaseUseKind kind) {
	if (!authoritativeRouteNegotiated(connection)) return false;
	return switch (Objects.requireNonNull(kind, "kind")) {
		case BOW -> true;
		case TRIDENT_THROW -> connection.supports(ActionCapability.TRIDENT_RELEASE);
		case BYPASS -> false;
	};
}
```

The exact shape signature is `shouldSuppressRawReleaseShape(boolean negotiated, boolean tridentReleaseCapability, ServerboundPlayerActionPacket.Action action, ReleaseUseKind kind)`. The production raw guard classifies `listener.getPlayer()` and suppresses only `RELEASE_USE_ITEM` for supported `BOW`, or supported `TRIDENT_THROW` with the new bit. Keep the existing Mixin injection after `PacketUtils.ensureRunningOnSameThread` unchanged.

For a fresh admitted action: classify; `BYPASS -> REJECTED_STATE`; missing trident bit -> `REJECTED_ACTION`; otherwise resolve one server accuracy offset and invoke `actor.releaseUsingItem()` once in the existing scope. Use scope count for `FIRED/NOT_FIRED`; keep staged exception cleanup and result caching. Production actor returns `ReleaseUseItemClassifier.classify(player)`. Do not pre-check vanilla charge/durability/environment or add a trident Mixin.

- [ ] **Step 4: Run GREEN, context/hook regressions, and both compilers**

```powershell
.\gradlew.bat test --rerun-tasks --no-daemon --console=plain `
  --tests '*MyGoServerReleaseUseRuntimeTest' --tests '*ServerReleaseAimResolverTest' `
  --tests '*ServerReleaseUseSessionTest' --tests '*ReleaseUsePayloadTest' `
  --tests '*AimActionContextTest' --tests '*AimDirectionRotationTest' `
  --tests '*MixinPackageIsolationTest'
.\gradlew.bat compileJava compileClientJava --rerun-tasks --no-daemon --console=plain
```

Expected: pass; `ProjectileMixin` remains the sole hook and modifies only `Args 0..2` before vanilla uncertainty.

- [ ] **Step 5: Commit**

```powershell
git add -- src/main/java/dev/reasonix/mygo/protocol/server/MyGoServerReleaseUseRuntime.java `
  src/main/java/dev/reasonix/mygo/protocol/payload/ReleaseUseAttemptC2S.java `
  src/main/java/dev/reasonix/mygo/protocol/payload/ReleaseUseResultS2C.java `
  src/test/java/dev/reasonix/mygo/protocol/server/MyGoServerReleaseUseRuntimeTest.java
git diff --cached --check
git commit -m "feat: execute authoritative trident throws"
```

---

### Task 5: Integrated verification and independent review

**Files:** Read-only review of Tasks 1-4 plus `mygo.mixins.json` and `mygo.client.mixins.json`.

**Interfaces:** Produces a source candidate eligible for build/install. No commit unless a concrete review defect first receives a failing test and focused fix commit.

- [ ] **Step 1: Run all Stage 9C-focused tests from scratch**

```powershell
.\gradlew.bat test --rerun-tasks --no-daemon --console=plain `
  --tests '*ProtocolCapabilitiesTest' --tests '*MyGoHandshakeTest' `
  --tests '*WireIdentityTest' --tests '*PayloadCodecTest' `
  --tests '*ReleaseUse*' --tests '*AimActionContextTest' `
  --tests '*AimDirectionRotationTest' --tests '*MixinPackageIsolationTest'
```

- [ ] **Step 2: Run full regression and compilers**

```powershell
.\gradlew.bat test --rerun-tasks --no-daemon --console=plain
.\gradlew.bat compileJava compileClientJava --rerun-tasks --no-daemon --console=plain
git diff --check
```

Require zero failures/errors/skips and actual execution of both compilers. Existing right click, attack, mining, bow, sound, crosshair, config, lifecycle, replay, and package-isolation suites must remain green.

- [ ] **Step 3: Obtain read-only review with file/line evidence**

Reviewer must confirm: bit/minor/bundles exact; one shared exact-class classifier; every spin effect and every subclass bypasses; classifier uses `EnchantmentHelper.has` and contains no RNG-advancing strength evaluation; no new payload/counter/queue/cache/Mixin/algorithm; bow and trident capability rules correct; no double release or spin-effect raw suppression; vanilla is sole trident side-effect source; hook still changes only direction `0..2`; common/client and Mixin-package isolation intact.

Any finding returns to the owning task: add RED, apply minimal fix, rerun focused/full gates, and commit `fix: <named invariant>` with the actual invariant in the message.

---

### Task 6: Clean build, inspect, archive/install, and synchronize evidence

**Files:**

- Modify: `README.md`
- Modify: `DEVELOPMENT_PLAN.md`
- Modify: `DEVELOPMENT_PROGRESS.md`
- Modify: `TESTING_GUIDE.md`
- Modify: `ACTION_ENTRY_RESEARCH.md`
- Modify: `NETWORK_PROTOCOL_RESEARCH.md`
- Modify outside repo: `C:\Users\kongd\Desktop\Agent流水线\Minecraft\模组开发\MyGO\AGENTS.md`
- Modify outside repo: `C:\Users\kongd\Desktop\Agent流水线\Minecraft\模组开发\MyGO\MYGO_DESIGN_SPEC.md`
- Build: `build/libs/mygo-0.1.0.jar`
- Install: `F:\Games\Game\MC\PCL2\.minecraft\versions\mygo测试\mods\mygo-0.1.0.jar`
- Archive root: `C:\Users\kongd\Desktop\Agent流水线\Minecraft\模组开发\MyGO\旧版`

**Interfaces:** Produces one verified/install-matched candidate, a recoverable prior JAR, current documents, and a player test batch. User has said the game is closed and authorized direct implementation; still verify processes immediately before copy.

- [ ] **Step 1: Reconcile current bow evidence in all status documents**

Record separately: user saw the fixed arrow and reported moving, low-draw, and no-arrow behavior normal; logs contain `FIRED` and a moving `FIRED` with non-zero hidden offset; bow slowdown is intentionally real-speed accuracy and not a bug. Mark the obsolete one-arrow blocker complete, but keep dedicated-server/network/full ordered acceptance pending and preserve old failures/hashes as dated history.

- [ ] **Step 2: Run clean build and parse XML**

```powershell
.\gradlew.bat clean build --rerun-tasks --no-daemon --console=plain 2>&1 |
  Tee-Object -FilePath stage9c1-clean-build.log
if ($LASTEXITCODE -ne 0) { throw 'Stage 9C-1 clean build failed' }
```

Parse every `build/test-results/test/TEST-*.xml`; require at least 84 suites, more than the 461-test baseline, and aggregate failures/errors/skips all zero. `stage9c1-clean-build.log` must contain executed `> Task :compileJava` and `> Task :compileClientJava` lines, not `UP-TO-DATE` claims.

```powershell
$stage9cReports = @(Get-ChildItem build\test-results\test -Filter 'TEST-*.xml' -File)
$stage9cTotals = [ordered]@{ tests=0; failures=0; errors=0; skipped=0 }
foreach ($stage9cReport in $stage9cReports) {
  [xml]$stage9cXml = Get-Content -Raw -LiteralPath $stage9cReport.FullName
  foreach ($stage9cKey in @('tests','failures','errors','skipped')) {
    $stage9cTotals[$stage9cKey] += [int]$stage9cXml.testsuite.$stage9cKey
  }
}
if ($stage9cReports.Count -lt 84 -or $stage9cTotals.tests -le 461 -or
    $stage9cTotals.failures -ne 0 -or $stage9cTotals.errors -ne 0 -or
    $stage9cTotals.skipped -ne 0) { throw 'JUnit XML gate failed' }
$stage9cCompileLines = @(Select-String -LiteralPath stage9c1-clean-build.log `
  -Pattern '^> Task :compile(Java|ClientJava)$')
if ($stage9cCompileLines.Count -ne 2) { throw 'Compiler execution evidence missing' }
```

- [ ] **Step 3: Verify playable artifact**

```powershell
$stage9cJars = @(Get-ChildItem build\libs -Filter '*.jar' -File |
  Where-Object Name -NotMatch '-sources\.jar$')
if ($stage9cJars.Count -ne 1) { throw 'Expected one playable JAR' }
$stage9cJar = $stage9cJars[0]
$stage9cHash = Get-FileHash -Algorithm SHA256 -LiteralPath $stage9cJar.FullName
$stage9cEntries = @(& jar tf $stage9cJar.FullName)
if (@($stage9cEntries | Where-Object { $_ -match '\.jar$' }).Count -ne 0) {
  throw 'Nested JAR found'
}
$stage9cClientRefs = @(rg -n 'net\.minecraft\.client|dev\.reasonix\.mygo\.client' src/main/java)
if ($stage9cClientRefs.Count -ne 0) { throw 'Common source contains client reference' }
```

Record literal path, bytes, SHA-256, entry count, nested count 0, and common-client count 0. Require `MixinPackageIsolationTest` green.

- [ ] **Step 4: Verify shutdown, archive old install, copy and verify candidate**

```powershell
$stage9cInstance = 'F:\Games\Game\MC\PCL2\.minecraft\versions\mygo测试'
$stage9cInstalled = Join-Path $stage9cInstance 'mods\mygo-0.1.0.jar'
$stage9cArchiveRoot = 'C:\Users\kongd\Desktop\Agent流水线\Minecraft\模组开发\MyGO\旧版'
$stage9cPlayable = @(Get-ChildItem build\libs -Filter '*.jar' -File |
  Where-Object Name -NotMatch '-sources\.jar$')
if ($stage9cPlayable.Count -ne 1) { throw 'Expected one playable JAR' }
$stage9cJar = $stage9cPlayable[0]
$stage9cHash = Get-FileHash -Algorithm SHA256 -LiteralPath $stage9cJar.FullName
$stage9cBlocking = @(Get-CimInstance Win32_Process | Where-Object {
  $_.Name -ieq 'PCL2.exe' -or
  (($_.Name -match '^javaw?\.exe$') -and
   ($_.CommandLine -match 'net\.minecraft\.client\.main\.Main' -or
    $_.CommandLine -like "*$stage9cInstance*"))
})
if ($stage9cBlocking.Count -ne 0) { throw 'Minecraft/PCL2 still running' }
$stage9cOldHash = Get-FileHash -Algorithm SHA256 -LiteralPath $stage9cInstalled
$stage9cArchive = Join-Path $stage9cArchiveRoot `
  ('2026-08-17--Stage9C1安装前-' + $stage9cOldHash.Hash.Substring(0,8))
New-Item -ItemType Directory -Path $stage9cArchive -ErrorAction Stop | Out-Null
Copy-Item -LiteralPath $stage9cInstalled -Destination `
  (Join-Path $stage9cArchive 'mygo-0.1.0.jar') -ErrorAction Stop
Copy-Item -LiteralPath $stage9cJar.FullName -Destination $stage9cInstalled `
  -Force -ErrorAction Stop
$stage9cArchived = Join-Path $stage9cArchive 'mygo-0.1.0.jar'
$stage9cArchivedHash = Get-FileHash -Algorithm SHA256 -LiteralPath $stage9cArchived
$stage9cInstalledHash = Get-FileHash -Algorithm SHA256 -LiteralPath $stage9cInstalled
$stage9cInstalledInfo = Get-Item -LiteralPath $stage9cInstalled
$stage9cActive = @(Get-ChildItem (Join-Path $stage9cInstance 'mods') `
  -Filter 'mygo*.jar' -File)
if ($stage9cArchivedHash.Hash -ne $stage9cOldHash.Hash -or
    $stage9cInstalledHash.Hash -ne $stage9cHash.Hash -or
    $stage9cInstalledInfo.Length -ne $stage9cJar.Length -or
    $stage9cActive.Count -ne 1) { throw 'Archive/install verification failed' }
```

Before copy, resolve and require the instance/archive roots equal those exact authorized paths. Verify archive hash equals `$stage9cOldHash.Hash`; installed size/hash equal the built JAR; `mods` contains exactly one `mygo*.jar`. Do not delete/move the old JAR and do not start the game.

- [ ] **Step 5: Update behavior/protocol/evidence documents with literal results**

- `README.md`: current Stage 9B player evidence plus Stage 9C candidate; protocol 1.3/bit 11; ordinary/Riptide/subclass boundaries; pending player/dedicated gates.
- `DEVELOPMENT_PLAN.md`: add `9C-1 exact原版三叉戟普通投掷`; check only proven code/test/build/install items; leave player items unchecked.
- `DEVELOPMENT_PROGRESS.md`: dated commits, review, exact test totals, compilers, JAR size/hash/entries, archive/install hashes, active count, and no-launch statement.
- `TESTING_GUIDE.md`: replace the obsolete one-arrow current step with the batch below.
- `ACTION_ENTRY_RESEARCH.md`: exact `TridentItem.releaseUsing -> spawnProjectileFromRotation -> shootFromRotation -> shoot(DDDFF)` chain, classifier, Riptide bypass, one vanilla release, unchanged hook.
- `NETWORK_PROTOCOL_RESEARCH.md`: current 1.3, bit/bundles, optional sound, closed projectile use, unchanged release envelope; label older versions historical.
- external `MYGO_DESIGN_SPEC.md`: incorporate/link the dated Stage 9C-1 design.
- external `AGENTS.md`: installed candidate awaiting player evidence and Codex no-launch boundary.

Never guess totals/hashes/commit IDs. Insert command output literally. External authority files are not staged in the repository.

- [ ] **Step 6: Write the player batch without claiming success**

Order: survival stationary ordinary throw >10 ticks; moving ordinary throw with real slowdown; <10-tick release; next-damage-break trident; creative consumption/pickup; Loyalty return/components; Riptide in water/rain and invalid environment with no marker; short bow stationary/moving/low/no-arrow regression; finally F3 audit and complete exit. Logs should show ordinary `SENT -> RESULT(FIRED), projectileCount=1`, non-zero offset only when actual release accuracy is non-zero, and low charge `NOT_FIRED/projectileCount=0`.

Player reports anomalies plus `Stage9C-1按顺序测完，游戏已关闭`. Logs cannot replace visible inventory, entity, Loyalty, Riptide, sound, or marker evidence; integrated-server success cannot prove dedicated-server success.

- [ ] **Step 7: Consistency scan and documentation commit**

```powershell
rg -n 'minor 2|caps=0x7ef|下一步：只射一箭|唯一下一步.*一箭|三叉戟.*BYPASS' `
  README.md DEVELOPMENT_PLAN.md DEVELOPMENT_PROGRESS.md TESTING_GUIDE.md `
  ACTION_ENTRY_RESEARCH.md NETWORK_PROTOCOL_RESEARCH.md
git diff --check
git status --short
```

Every match must be explicitly historical or corrected. Commit repository documents only:

```powershell
git add -- README.md DEVELOPMENT_PLAN.md DEVELOPMENT_PROGRESS.md TESTING_GUIDE.md `
  ACTION_ENTRY_RESEARCH.md NETWORK_PROTOCOL_RESEARCH.md
git diff --cached --check
git commit -m "docs: record stage 9c trident candidate"
```

Do not claim player, dedicated-server, client-only, replay/disconnect, or mod-trident acceptance before separate evidence.

## Completion Gate

- Four focused implementation commits have recorded RED/GREEN evidence.
- Protocol/capability/classifier/client/server invariants above are exact; unchanged release/context/Mixin stack is verified.
- Focused/full tests and both compilers actually run and pass; independent review has no unresolved finding.
- Clean playable JAR has no nested dependency or common client leak; old install is archived; built/installed size and hash match; one active MyGO JAR remains.
- Documents distinguish bow player evidence, Stage 9C automatic/build/install evidence, and pending player/dedicated evidence.
- Codex has not launched Minecraft.

Only then hand off the Task 6 player batch; never infer its result.
