# Stage 9B Bow Release Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the original Minecraft 26.2 bow release use one server-authoritative MyGO hidden direction without duplicate release, arrows, costs, or markers.

**Architecture:** Add an exact release transaction beside the existing primary/secondary transactions, route the client release through the shared end-tick FIFO, execute vanilla release once inside `AimActionContext`, and rotate matching projectile directions in one common Mixin. Protocol/capability registration is integrated only after the leaf wire, state and runtime tests are green.

**Tech Stack:** Java 25, Fabric API networking, Sponge Mixin/MixinExtras, JUnit 5, Gradle Loom.

## Global Constraints

- Target exactly Minecraft Java Edition 26.2, Fabric Loader 0.19.3 and Java 25.
- Do not launch Minecraft, `runClient` or `runServer`.
- Only exact vanilla `BowItem` is APPLY in this stage; all other release-use items remain complete BYPASS.
- Protocol becomes major 1 / minor 2; require `RELEASE_USE`, do not advertise `PROJECTILE_USE`.
- One physical release consumes one global actionId and calls local/client and server vanilla release at most once each.
- Only actual standard projectile rotations produce one white marker; low charge/no ammo/errors produce no marker.
- Do not mutate player yaw/pitch, projectile power, uncertainty or existing multi-projectile angle differences.
- Follow RED → verify failure → minimal GREEN for every production behavior.

The wire/state interfaces are fixed before implementation:

```java
enum ReleaseUseOutcome {
    FIRED, NOT_FIRED, REJECTED_ACTION, REJECTED_STATE, INTERNAL_ERROR
}

record ReleaseUseAttemptC2S(
        long sessionSeed, long actionId, long moveSeq,
        long configRevision, long authorityEpoch,
        float clickYaw, float clickPitch
) implements CustomPacketPayload {}

record ReleaseUseResultS2C(
        long actionId, long moveSeq, long configRevision, long authorityEpoch,
        ReleaseUseOutcome outcome, boolean replayed, long expectedNextActionId,
        int projectileCount, double sampledSlope, double offsetX, double offsetY,
        double directionX, double directionY, double directionZ
) implements CustomPacketPayload {}
```

---

### Task 1: Release wire, validation and state

**Files:**
- Create: `src/main/java/dev/reasonix/mygo/protocol/ReleaseUseOutcome.java`
- Create: `src/main/java/dev/reasonix/mygo/protocol/payload/ReleaseUseAttemptC2S.java`
- Create: `src/main/java/dev/reasonix/mygo/protocol/payload/ReleaseUseResultS2C.java`
- Create: `src/main/java/dev/reasonix/mygo/protocol/server/ServerReleaseUseSession.java`
- Create: `src/client/java/dev/reasonix/mygo/client/protocol/ClientReleaseUseState.java`
- Test: `src/test/java/dev/reasonix/mygo/protocol/ReleaseUsePayloadTest.java`
- Test: `src/test/java/dev/reasonix/mygo/protocol/server/ServerReleaseUseSessionTest.java`
- Test: `src/test/java/dev/reasonix/mygo/client/protocol/ClientReleaseUseStateTest.java`

**Interfaces:**
- Produces: payload shapes and exact pending/cache APIs used by Tasks 3 and 4.
- `ServerReleaseUseSession.cached(request)`, `cache(request, result)`, `clear()`.
- `ClientReleaseUseState.remember(request)`, `accept(result, runtimeSnapshot)`, `forget(request)`, boundary/session clear.

- [ ] **Step 1: Write failing payload shape tests**

Test literal wire round trips for action `7`, move `11`, revision `3`, epoch `4`; reject negative identities, non-unit resolved directions, `FIRED` with zero projectiles, `NOT_FIRED` with nonzero projectiles, and technical outcomes with a non-empty aim body.

- [ ] **Step 2: Run RED**

Run: `./gradlew.bat test --tests "*ReleaseUsePayloadTest" --rerun-tasks --no-daemon --console=plain`

Expected: compile failure because the three release wire types do not exist.

- [ ] **Step 3: Implement the minimal wire types**

Use stable enum wire ids `FIRED=0`, `NOT_FIRED=1`, `REJECTED_ACTION=2`, `REJECTED_STATE=3`, `INTERNAL_ERROR=4`. Resolved results validate unit direction within `1e-6` and `hypot(offsetX, offsetY) <= sampledSlope + 1e-12`; technical results require zero projectile count and an empty aim body.

- [ ] **Step 4: Run payload GREEN**

Run the command from Step 2 and require exit code 0.

- [ ] **Step 5: Write failing exact state tests**

Cover fresh pending, exact accept, replay accept only once, wrong action/move/revision/epoch not consuming pending, 64-entry server cache eviction, and boundary/session clear.

- [ ] **Step 6: Implement the minimal client/server state**

Use bounded insertion-order maps with `ProtocolLimits.ACTION_REPLAY_WINDOW`; equality must include every request identity field.

- [ ] **Step 7: Run state GREEN and commit**

Run: `./gradlew.bat test --tests "*ReleaseUse*StateTest" --tests "*ReleaseUsePayloadTest" --rerun-tasks --no-daemon --console=plain`

Commit: `feat: add release-use transaction core`

### Task 2: Projectile observation and rotation hook

**Files:**
- Modify: `src/main/java/dev/reasonix/mygo/aim/AimActionContext.java`
- Create: `src/main/java/dev/reasonix/mygo/mixin/ProjectileMixin.java`
- Modify: `src/main/resources/mygo.mixins.json`
- Modify: `src/test/java/dev/reasonix/mygo/aim/AimActionContextTest.java`
- Create: `src/test/java/dev/reasonix/mygo/aim/ProjectileDirectionHookTest.java`

**Interfaces:**
- Produces: `AimActionContext.Scope.projectileRotationCount()`.
- `rotateProjectileDirection(owner, original)` increments the current matching frame exactly once per call and returns the rigidly rotated direction.

- [ ] **Step 1: Write failing context count tests**

Cover zero before calls, increments for matching owner, no increment for null/wrong owner, nested-frame independent counts, and reads only from the opening thread/current scope.

- [ ] **Step 2: Run RED**

Run: `./gradlew.bat test --tests "*AimActionContextTest" --rerun-tasks --no-daemon --console=plain`

Expected: compile failure for the missing scope count API.

- [ ] **Step 3: Implement count with existing generation safety**

Store the counter on the frame context, increment only after owner/current-frame validation, and expose a scope read that enforces opening thread, unclosed scope and current chain generation.

- [ ] **Step 4: Run context GREEN**

Run the command from Step 2 and require all existing lifecycle tests plus new count tests to pass.

- [ ] **Step 5: Write failing pure hook adapter tests**

Extract a package-visible helper that accepts projectile owner and direction, then assert identity pass-through without context, owner mismatch pass-through, matching rigid rotation, zero direction preservation and multi-vector angle preservation.

- [ ] **Step 6: Add the common Projectile Mixin**

At the single 26.2 `Projectile.shoot(DDDFF)` base-direction call before uncertainty, replace only direction components through the helper; keep power and uncertainty untouched. Register `ProjectileMixin` in `mygo.mixins.json` with `require=1`.

- [ ] **Step 7: Compile, test and commit**

Run: `./gradlew.bat test --tests "*AimActionContextTest" --tests "*ProjectileDirectionHookTest" --rerun-tasks --no-daemon --console=plain`

Run: `./gradlew.bat compileJava compileClientJava --rerun-tasks --no-daemon --console=plain`

Commit: `feat: rotate scoped projectile directions`

### Task 3: Client bow release router

**Files:**
- Create: `src/client/java/dev/reasonix/mygo/client/ReleaseUsePolicy.java`
- Create: `src/client/java/dev/reasonix/mygo/client/ClientReleaseUseController.java`
- Create: `src/client/java/dev/reasonix/mygo/client/protocol/ClientReleaseUseLog.java`
- Create: `src/client/java/dev/reasonix/mygo/client/mixin/MultiPlayerGameModeReleaseMixin.java`
- Modify: `src/client/resources/mygo.client.mixins.json`
- Test: `src/test/java/dev/reasonix/mygo/client/ReleaseUsePolicyTest.java`
- Test: `src/test/java/dev/reasonix/mygo/client/protocol/ClientReleaseUseControllerTest.java`
- Test: `src/test/java/dev/reasonix/mygo/client/protocol/ClientReleaseUseLogTest.java`

**Interfaces:**
- Consumes: Task 1 payload/state and `ClientActionDispatcher`.
- Produces: `route(Player): boolean`, `receive(ReleaseUseResultS2C)`, lifecycle clear methods.

- [ ] **Step 1: Write failing policy tests**

Lock APPLY only for exact vanilla `BowItem`, active use, FULL, ready authority and both `RELEASE_USE`/`ACTION_AUTHORITY_SYNC`; subclasses and all non-bows BYPASS.

- [ ] **Step 2: Run RED, implement policy, run GREEN**

Run: `./gradlew.bat test --tests "*ReleaseUsePolicyTest" --rerun-tasks --no-daemon --console=plain`

- [ ] **Step 3: Write failing controller transaction tests**

Cover click-time yaw/pitch capture, end-tick snapshot/reserve, remember→send→commit order, pre-send exact rollback, post-send authority invalidation, local release once, result identity, FIRED marker once, no marker for all other outcomes, and boundary reset.

- [ ] **Step 4: Implement controller and structured log**

Log `MYGO_RELEASE v=1 event=SENT/RESULT` with stable no-space fields. The Mixin injects after selected-slot sync and before the unique raw release send; route true cancels vanilla after local release was performed once by the controller.

- [ ] **Step 5: Run GREEN and compile client**

Run: `./gradlew.bat test --tests "*ClientReleaseUse*" --tests "*ReleaseUsePolicyTest" --rerun-tasks --no-daemon --console=plain`

Run: `./gradlew.bat compileClientJava --rerun-tasks --no-daemon --console=plain`

- [ ] **Step 6: Commit**

Commit: `feat: route vanilla bow release on client`

### Task 4: Server release executor and raw guard

**Files:**
- Create: `src/main/java/dev/reasonix/mygo/protocol/server/ServerReleaseAimResolver.java`
- Create: `src/main/java/dev/reasonix/mygo/protocol/server/MyGoServerReleaseUseRuntime.java`
- Modify: `src/main/java/dev/reasonix/mygo/mixin/ServerGamePacketListenerImplMixin.java`
- Test: `src/test/java/dev/reasonix/mygo/protocol/server/ServerReleaseAimResolverTest.java`
- Test: `src/test/java/dev/reasonix/mygo/protocol/server/MyGoServerReleaseUseRuntimeTest.java`

**Interfaces:**
- Consumes: Task 1 wire/state, Task 2 context count, `ServerAccuracySession.resolveActionAccuracy`.
- Produces: `register()`, `shouldSuppressRawRelease(listener, packet)`, boundary/disconnect clear.

- [ ] **Step 1: Write failing aim resolver tests**

Cover randomization enabled/disabled, current-tick refinement, request moveSeq floor, server yaw/pitch authority and invalid snapshot/boundary rejection without raycasting.

- [ ] **Step 2: Implement the no-ray release resolver and run GREEN**

Return `ResolvedAimOffset`, authoritative `AimViewBasis` and identity snapshot in one immutable record; do not duplicate PRNG or accuracy math.

- [ ] **Step 3: Write failing runtime tests**

Cover fresh single release, replay no duplicate, gap/stale/state rejection, low charge/no ammo `NOT_FIRED`, one/multiple context observations, exception cleanup, exact bow policy and raw release suppression/BYPASS.

- [ ] **Step 4: Implement runtime and guard**

Admission precedes execution; fresh execution occurs once in try-with-resources. Cache every terminal outcome. On internal failure clear use state and return one cached terminal result. Mixin guard runs after `PacketUtils.ensureRunningOnSameThread` and treats only `RELEASE_USE_ITEM`.

- [ ] **Step 5: Run GREEN and compile common/client**

Run: `./gradlew.bat test --tests "*ServerRelease*" --tests "*MyGoServerReleaseUseRuntimeTest" --rerun-tasks --no-daemon --console=plain`

Run: `./gradlew.bat compileJava compileClientJava --rerun-tasks --no-daemon --console=plain`

- [ ] **Step 6: Commit**

Commit: `feat: execute authoritative bow release`

### Task 5: Protocol and lifecycle integration

**Files:**
- Modify: `src/main/java/dev/reasonix/mygo/protocol/MyGoProtocol.java`
- Modify: `src/main/java/dev/reasonix/mygo/protocol/ProtocolCapabilities.java`
- Modify: `src/main/java/dev/reasonix/mygo/protocol/MyGoPayloadTypes.java`
- Modify: `src/main/java/dev/reasonix/mygo/protocol/MyGoHandshake.java`
- Modify: `src/main/java/dev/reasonix/mygo/protocol/server/MyGoServerProtocol.java`
- Modify: `src/main/java/dev/reasonix/mygo/protocol/server/MyGoServerAccuracyRuntime.java`
- Modify: `src/main/java/dev/reasonix/mygo/MyGo.java`
- Modify: `src/client/java/dev/reasonix/mygo/client/MyGoClient.java`
- Modify: `src/client/java/dev/reasonix/mygo/client/protocol/MyGoClientProtocol.java`
- Modify: protocol/handshake/payload/runtime tests covering these files.

**Interfaces:**
- Consumes all prior tasks.
- Produces one registered, lifecycle-clean Stage 9B feature.

- [ ] **Step 1: Write failing protocol/capability tests**

Assert minor `2`, Stage 9 offered/required sets, current client rejecting gameplay-enabled old Stage 8 server, old client rejected by new server, and `PROJECTILE_USE` absent.

- [ ] **Step 2: Integrate capability and payload registration**

Introduce `STAGE9_BOW` and `STAGE9_REQUIRED`; include `RELEASE_USE`, retain every Stage 8 bit, leave `PROJECTILE_USE` clear.

- [ ] **Step 3: Wire initialization and lifecycle**

Register codecs before receivers, then server runtime. Construct client controller/state once, add result receiver, and clear release state at every existing configuration/play/boundary reset point.

- [ ] **Step 4: Run targeted integration GREEN**

Run: `./gradlew.bat test --tests "*ProtocolCapabilitiesTest" --tests "*MyGoHandshakeTest" --tests "*PayloadCodecTest" --tests "*ClientRuntimeStateTest" --tests "*ReleaseUse*" --rerun-tasks --no-daemon --console=plain`

- [ ] **Step 5: Run full regression and commit**

Run: `./gradlew.bat test --no-daemon --console=plain`

Commit: `feat: enable authoritative vanilla bow release`
