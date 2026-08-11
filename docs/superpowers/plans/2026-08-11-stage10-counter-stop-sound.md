# Stage 10 Counter-Stop Sound Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Play one subtle local sound only when server-observed reverse control beats a no-input natural-stop ghost by at least one tick.

**Architecture:** Keep the existing visible-snap detector unchanged. Add a separate pure success detector, a per-connection server sampler/event sender, and a client dedupe/playback controller. Integrate the optional capability after detector and payload tests are green.

**Tech Stack:** Java 25, Fabric networking/lifecycle events, Minecraft client sound manager, JUnit 5.

## Global Constraints

- Use P=0.34 and R=0.36 from the active server AccuracyProfile.
- Use processed world-coordinate movement intent, never physical W/A/S/D.
- Natural stop, same-tick threshold entry, collision, force, air, vehicle, slow movement and unknown physics never sound.
- Keep `CounterStopDetector` and current precision snap behavior unchanged.
- Sound is server-authoritative, local-only, and disabled outside FULL.
- Use `minecraft:ui.button.click`, base volume 0.35 and pitch 1.80.
- Do not launch Minecraft or claim player-visible acceptance.
- Follow RED → verify failure → minimal GREEN for every production behavior.

The pure detector and event interfaces are fixed before implementation:

```java
enum CounterStopSuccess { NONE, SUCCESS }

record CounterStopSoundSample(
        long serverTick,
        double velocityX, double velocityZ,
        double worldInputX, double worldInputZ,
        boolean eligible, boolean selfPropelled,
        boolean horizontalCollision, boolean externalImpulse,
        double groundFrictionMultiplier
) {}

record CounterStopSuccessS2C(
        long configRevision,
        long authorityEpoch,
        long successSequence
) implements CustomPacketPayload {}
```

---

### Task 1: Pure ghost detector

**Files:**
- Create: `src/main/java/dev/reasonix/mygo/accuracy/CounterStopSoundSample.java`
- Create: `src/main/java/dev/reasonix/mygo/accuracy/CounterStopSuccessDetector.java`
- Create: `src/main/java/dev/reasonix/mygo/accuracy/CounterStopSuccess.java`
- Test: `src/test/java/dev/reasonix/mygo/accuracy/CounterStopSuccessDetectorTest.java`

**Interfaces:**
- Produces: `CounterStopSuccess update(sample, profile)` and `reset()`.
- `CounterStopSuccess` values: `NONE` and `SUCCESS`.

- [ ] **Step 1: Write failing table tests**

Use literal 20 TPS samples for natural stop, W→S, A→D, diagonal, perpendicular, zero input, same-tick ghost, grass-like `0.546`, ice-like `0.8918`, collision, impulse, airborne, mounted/unsupported, slow movement and boundary reset.

- [ ] **Step 2: Run RED**

Run: `./gradlew.bat test --tests "*CounterStopSuccessDetectorTest" --rerun-tasks --no-daemon --console=plain`

- [ ] **Step 3: Implement minimal hysteresis/ghost state**

Track previous velocity/input eligibility and enum phase. Arm only from self-propelled aligned input above R. At first reverse sample advance ghost from previous speed by the supplied friction, then compare. Fail closed on every invalid flag/value.

- [ ] **Step 4: Run GREEN and mutation-check branches**

Re-run Step 2; verify tests would fail if same-tick were accepted, collision ignored, or friction hardcoded.

- [ ] **Step 5: Commit**

Commit: `feat: detect authoritative counter-stop success`

### Task 2: Event wire and client acceptance

**Files:**
- Create: `src/main/java/dev/reasonix/mygo/protocol/payload/CounterStopSuccessS2C.java`
- Create: `src/client/java/dev/reasonix/mygo/client/protocol/ClientCounterStopSoundState.java`
- Create: `src/client/java/dev/reasonix/mygo/client/ClientCounterStopSoundController.java`
- Test: `src/test/java/dev/reasonix/mygo/protocol/CounterStopSoundPayloadTest.java`
- Test: `src/test/java/dev/reasonix/mygo/client/protocol/ClientCounterStopSoundStateTest.java`
- Test: `src/test/java/dev/reasonix/mygo/client/ClientCounterStopSoundControllerTest.java`

**Interfaces:**
- Payload fields: positive revision/epoch and nonnegative `successSequence`.
- Client state accepts only current ready authority and strictly increasing sequence; boundary/session clear.
- Controller receives a sound-play port so tests exercise gating without Minecraft audio mocks.

- [ ] **Step 1: Write and verify failing payload/state tests**

Run: `./gradlew.bat test --tests "*CounterStopSound*Test" --rerun-tasks --no-daemon --console=plain`

- [ ] **Step 2: Implement payload, state and playback gate**

Gate on FULL, capability, authority ready, appearance enabled, sound enabled and volume >0. The production adapter plays one UI click at `0.35 * configuredVolume`, pitch `1.80`.

- [ ] **Step 3: Run GREEN and commit**

Run the Step 1 command and `./gradlew.bat compileClientJava --rerun-tasks --no-daemon --console=plain`.

Commit: `feat: add counter-stop success event client`

### Task 3: Server physics capture and runtime

**Files:**
- Create: `src/main/java/dev/reasonix/mygo/protocol/server/MyGoServerCounterStopSoundRuntime.java`
- Modify: `src/main/java/dev/reasonix/mygo/protocol/server/MyGoServerAccuracyRuntime.java`
- Test: `src/test/java/dev/reasonix/mygo/protocol/server/MyGoServerCounterStopSoundRuntimeTest.java`

**Interfaces:**
- Produces: `register()`, `invalidateForAuthorityBoundary(listener)`, `clearForDisconnect(listener)`.
- Uses one PacketContext-owned detector and per-epoch sequence.

- [ ] **Step 1: Write failing capture/runtime tests**

Cover exact below-foot friction multiplier, horizontal collision, hurt/external impulse fail-closed, one event per success, no event without negotiated capability/channel, reset on authority and no duplicate END tick sample.

- [ ] **Step 2: Implement server runtime**

Run after canonical movement acceptance at END_SERVER_TICK. Reuse support and processed input; do not update on action preview. Catch per-player runtime exceptions, reset detector and rate-limit logs rather than failing the server tick.

- [ ] **Step 3: Run GREEN and commit**

Run: `./gradlew.bat test --tests "*CounterStopSuccessDetectorTest" --tests "*MyGoServerCounterStopSoundRuntimeTest" --rerun-tasks --no-daemon --console=plain`

Commit: `feat: emit server counter-stop success`

### Task 4: Capability, registration and lifecycle integration

**Files:**
- Modify: `src/main/java/dev/reasonix/mygo/protocol/ProtocolCapabilities.java`
- Modify: `src/main/java/dev/reasonix/mygo/protocol/MyGoPayloadTypes.java`
- Modify: `src/main/java/dev/reasonix/mygo/MyGo.java`
- Modify: `src/client/java/dev/reasonix/mygo/client/MyGoClient.java`
- Modify: `src/client/java/dev/reasonix/mygo/client/protocol/MyGoClientProtocol.java`
- Modify: associated capability/payload/lifecycle tests.

**Interfaces:**
- Advertise `COUNTER_STOP_SOUND`; do not add it to the Stage 9 required set.

- [ ] **Step 1: Write failing capability and lifecycle tests**

Assert advertised optional sound bit, required-set independence, receiver registration shape, old/duplicate event rejection and all boundary clears.

- [ ] **Step 2: Integrate codec, runtimes and lifecycle**

Register payload before receivers; add server runtime after accuracy runtime; build one client state/controller and pass it through every protocol reset/boundary path.

- [ ] **Step 3: Run targeted then full tests**

Run: `./gradlew.bat test --tests "*CounterStop*" --tests "*ProtocolCapabilitiesTest" --tests "*PayloadCodecTest" --rerun-tasks --no-daemon --console=plain`

Run: `./gradlew.bat test --no-daemon --console=plain`

- [ ] **Step 4: Commit**

Commit: `feat: enable counter-stop success sound`
