# MyGO 无停顿连续挖掘实施计划

> 规格来源：`docs/superpowers/specs/2026-08-11-seamless-continuous-mining-design.md`
>
> 执行约束：严格 RED→GREEN；不启动 Minecraft、`runClient` 或 `runServer`；不覆盖工作树中无关改动；每批结束更新 `DEVELOPMENT_PROGRESS.md`。当前仓库没有干净提交基线，因此本计划不自动创建 Git commit。

**目标：** 普通生存模式成功挖掉一个 MyGO 方块后，在下一目标可用的第一个客户端 tick 内预测启动下一块；不等待原版 5 tick、旧 END 或新 permit RTT，同时保留服务器最终纠正权。

**架构：** 在现有 primary attempt/permit + vanilla START/STOP/ABORT 上增加 exact predecessor wire identity、服务器一次性 predecessor tombstone、客户端至多一块的 speculative mining。共享 action FIFO 和 authority epoch保持不变。

**技术栈：** Java 25、Fabric 26.2、Mixin、Fabric Networking、JUnit 5、Gradle Wrapper。

## Task 1：冻结 wire、capability 与兼容门禁

**Files**

- Modify: `src/main/java/dev/reasonix/mygo/protocol/ActionCapability.java`
- Modify: `src/main/java/dev/reasonix/mygo/protocol/ActionSettlementOutcome.java`
- Modify: `src/main/java/dev/reasonix/mygo/protocol/ProtocolCapabilities.java`
- Modify: `src/main/java/dev/reasonix/mygo/protocol/MyGoProtocol.java`
- Modify: `src/main/java/dev/reasonix/mygo/protocol/payload/PrimaryActionAttemptC2S.java`
- Modify: `src/main/java/dev/reasonix/mygo/protocol/payload/PrimaryActionResultS2C.java`
- Modify: all production/test constructor call sites reported by `rg "new PrimaryActionAttemptC2S" src`
- Test: `src/test/java/dev/reasonix/mygo/protocol/PrimaryActionPayloadTest.java`
- Test: `src/test/java/dev/reasonix/mygo/protocol/SecondaryUsePayloadTest.java`
- Test: `src/test/java/dev/reasonix/mygo/protocol/ProtocolCapabilitiesTest.java`
- Test: `src/test/java/dev/reasonix/mygo/protocol/MyGoHandshakeTest.java`

**RED**

1. Add codec round-trip tests for `predecessorActionId = -1` and a valid earlier actionId.
2. Add invalid-shape tests: INITIAL with predecessor, predecessor >= actionId, value < -1.
3. Add stable wire-ID tests for the three unresolved primary-only outcomes.
4. Add validation proving the new outcomes use the empty technical body and are rejected by secondary payloads.
5. Add capability/handshake test proving Stage 8 requires `MINING_PIPELINE` and an older capability set cannot negotiate FULL.

Run and observe failure:

```powershell
.\gradlew.bat test --rerun-tasks --tests "*PrimaryActionPayloadTest" --tests "*SecondaryUsePayloadTest" --tests "*ProtocolCapabilitiesTest" --tests "*MyGoHandshakeTest"
```

**GREEN**

1. Append `MINING_PIPELINE` at capability bit 10; never renumber existing bits.
2. Append the three outcome wire IDs; mark them `hasResolvedAim=false`.
3. Add `NO_PREDECESSOR=-1` and the request field/validation/codec.
4. Bump protocol minor and require the capability in Stage 8 advertised/required sets.
5. Update constructor call sites with `NO_PREDECESSOR` unless the test explicitly covers pipeline.

Re-run the exact targeted command until green, then run:

```powershell
.\gradlew.bat compileJava compileClientJava --rerun-tasks
```

## Task 2：服务器 predecessor 状态与一次性 claim

**Files**

- Create: `src/main/java/dev/reasonix/mygo/protocol/server/MiningPredecessorAdmission.java`
- Create: `src/main/java/dev/reasonix/mygo/protocol/server/ServerMiningPredecessorState.java`
- Modify: `src/main/java/dev/reasonix/mygo/protocol/server/ServerPrimaryActionSession.java`
- Test: create `src/test/java/dev/reasonix/mygo/protocol/server/ServerMiningPredecessorStateTest.java`
- Test: modify `src/test/java/dev/reasonix/mygo/protocol/server/ServerPrimaryActionSessionTest.java`

**RED**

1. `busyDoesNotClaimAndExactEndAllowsOneRetry`.
2. `rightClickActionIdsDoNotEvictWaitingPredecessor` using at least 64 intervening global IDs.
3. `firstActionAfterBrokenClaimsRegardlessOfBlockMissOrRegionOutcome`.
4. `sameRequestReplayIsIdempotentButDifferentActionCannotReuseClaim`.
5. `retryAndMismatchConsumeTheNewActionButDoNotClaimTheOldRecord`.
6. `authorityBoundaryClearsBusyLatchAndTombstone`.

Run and observe failure:

```powershell
.\gradlew.bat test --rerun-tasks --tests "*ServerMiningPredecessorStateTest" --tests "*ServerPrimaryActionSessionTest"
```

**GREEN**

Implement a bounded per-session state with at most one last mining predecessor plus one exact busy latch. Keep it independent from the 64-entry global replay LRU. Expose narrow methods for: active-busy check, terminal END recording, ACCEPT_NEW gate/claim, replay-safe inspection, and authority/session clear.

## Task 3：客户端纯流水线状态机

**Files**

- Create: `src/client/java/dev/reasonix/mygo/client/protocol/ClientPrimaryMiningPipelineState.java`
- Create: `src/test/java/dev/reasonix/mygo/client/protocol/ClientPrimaryMiningPipelineStateTest.java`
- Modify only if needed: `src/client/java/dev/reasonix/mygo/client/protocol/ClientPrimaryActionState.java`
- Test: `src/test/java/dev/reasonix/mygo/client/protocol/ClientPrimaryActionStateTest.java`

**RED**

1. Survival completion arms once; completion tick cannot reuse stale hit.
2. Creative/failure/natural unfinished target switch never arm or clear vanilla delay.
3. Old lease plus one pending action request may coexist; two mining permits may not.
4. Exact old END can mark predecessor done without clearing speculative successor.
5. Sent request cancellation retains identity until terminal RESULT.
6. BUSY waits arbitrary ticks without resend; wrong END does nothing; exact END releases exactly one retry.
7. RESULT-before-END accepted BLOCK fails closed.
8. Speculative instant break cannot advance to a third block before its own RESULT and END.
9. Boundary/reset clear every identity.

Run and observe failure:

```powershell
.\gradlew.bat test --rerun-tasks --tests "*ClientPrimaryMiningPipelineStateTest" --tests "*ClientPrimaryActionStateTest"
```

**GREEN**

Implement full-identity states and event results without Minecraft classes. Do not put `ItemStack`, `Minecraft`, `BlockPos` or networking calls into this class.

## Task 4：可测试的发送/预测协调器与 accessor

**Files**

- Create: `src/client/java/dev/reasonix/mygo/client/PrimaryPipelineDispatchPort.java`
- Create: `src/client/java/dev/reasonix/mygo/client/PrimaryPipelineDispatchCoordinator.java`
- Create: `src/test/java/dev/reasonix/mygo/client/PrimaryPipelineDispatchCoordinatorTest.java`
- Modify: `src/client/java/dev/reasonix/mygo/client/mixin/MultiPlayerGameModeAccessor.java`
- Modify if required: `src/client/resources/mygo.client.mixins.json`

**RED**

Using a fake port, lock exact side-effect order:

```text
reserve → remember → send attempt → commit → vanilla START
```

Cover reserve/remember/send failures, the post-send START-failure path, exact ABORT, and the rule that a sent ID is never reused. Add accessor contract compile coverage for reading the current destroy target and setting `destroyDelay`.

Run and observe failure:

```powershell
.\gradlew.bat test --rerun-tasks --tests "*PrimaryPipelineDispatchCoordinatorTest"
```

**GREEN**

Implement the narrow coordinator. Keep actual local hidden-ray prediction in the client adapter, reusing `HiddenAimResolver` and `MinecraftHiddenRaycaster`; do not duplicate random math.

## Task 5：服务端 runtime 接线

**Files**

- Modify: `src/main/java/dev/reasonix/mygo/protocol/server/MyGoServerPrimaryActionRuntime.java`
- Modify: `src/main/java/dev/reasonix/mygo/protocol/server/ServerPrimaryActionSession.java`
- Test: `src/test/java/dev/reasonix/mygo/protocol/server/MyGoServerPrimaryActionRuntimeTest.java`

**RED**

1. Replay returns cached BUSY even after predecessor later ends.
2. Only `ACCEPT_NEW` evaluates/claims predecessor; BUSY/RETRY/MISMATCH still advance global sequence and cache terminal result.
3. Active block already air is ended as BROKEN before gating the new attempt.
4. Delayed/non-air old lease returns BUSY and cannot install permit.
5. Failure END/retry cannot be bypassed by a successor.
6. Accepted attempt installs pending permit before the following raw START guard checks it.
7. Position mismatch, face-only mismatch and exact START/ABORT paths each execute once.

Run and observe failure:

```powershell
.\gradlew.bat test --rerun-tasks --tests "*MyGoServerPrimaryActionRuntimeTest" --tests "*ServerMiningPredecessorStateTest"
```

**GREEN**

Preserve the existing order: authority/session lookup → global action admission → replay return or ACCEPT_NEW → predecessor gate → hidden resolve/permit. Cache every terminal result. Record END tombstones from the single existing `endMining` path so every end reason is covered once.

## Task 6：客户端 controller 接线

**Files**

- Modify: `src/client/java/dev/reasonix/mygo/client/ClientPrimaryActionController.java`
- Modify: `src/client/java/dev/reasonix/mygo/client/protocol/ClientPrimaryActionState.java`
- Modify: `src/client/java/dev/reasonix/mygo/client/protocol/ClientPrimaryActionLog.java`
- Test: `src/test/java/dev/reasonix/mygo/client/protocol/ClientPrimaryActionLogTest.java`
- Test: state/coordinator tests from Tasks 3–4

**RED**

1. Exact success clears destroy delay only in ordinary survival.
2. Next valid tick queues one predecessor-bound HELD attempt.
3. Local BLOCK prediction starts after send/commit and is continued with the locked offset.
4. Matching RESULT promotes without a second START.
5. Old END never stops a different speculative destroy target.
6. Different position aborts prediction then uses server permit once; same position/different face discards permit and retries with a new ID.
7. BUSY/RETRY/MISMATCH feedback and retry semantics match the spec.
8. Release/tool/view/boundary cleanup retains sent identity but cannot revive late permit.
9. Speculative successor that finishes early waits for its own RESULT/END.

**GREEN**

Integrate the state and coordinator into `routeContinuation`, `flushOne`, RESULT, END and cleanup paths. Keep ordinary initial attack, unfinished target switch, creative and BYPASS branches byte-for-byte behaviorally unchanged where possible.

Run:

```powershell
.\gradlew.bat test --rerun-tasks --tests "*ClientPrimary*" --tests "*PrimaryPipeline*"
.\gradlew.bat compileClientJava --rerun-tasks
```

## Task 7：结构化日志、回归与文档进度

**Files**

- Modify: `src/client/java/dev/reasonix/mygo/client/protocol/ClientPrimaryActionLog.java`
- Modify: `TESTING_GUIDE.md`
- Modify: `DEVELOPMENT_PROGRESS.md`
- Modify: `DEVELOPMENT_PLAN.md`
- Modify if player-visible wording changes: `README.md`

Keep machine-readable `pipeline`, `predecessor`, `outcome`, `target` and full `SENT / RESULT / MINING_END` identities. The current candidate does not emit a separate client-prediction target; document that RESULT target, END order and the visible symptom are used together. Document both allowed normal orderings and the BUSY no-spam invariant. Clearly state that survival continuous throughput intentionally increases while creative remains vanilla-limited.

Run all targeted primary/right-click regressions, then the full suite:

```powershell
.\gradlew.bat test --rerun-tasks --tests "*Primary*" --tests "*Secondary*" --tests "*ActionDispatcher*" --tests "*Protocol*"
.\gradlew.bat test --rerun-tasks
```

Record suites/tests/failures from the generated XML, not from memory.

## Task 8：构建、归档、安装与交付

1. Verify Minecraft is closed with a read-only process check.
2. Run:

```powershell
.\gradlew.bat clean build
```

3. Locate the non-sources JAR, record exact size and SHA-256.
4. Archive the currently installed JAR to the project release archive before replacing it.
5. Copy the new candidate into `<MYGO_TEST_INSTANCE>\mods` only after confirming the game remains closed.
6. Verify installed hash equals build hash and only one active MyGO gameplay JAR remains.
7. Update `DEVELOPMENT_PROGRESS.md` with build, archive, install and remaining real-machine unknowns.

Do not launch the game. Hand off a short visual test:

- survival: hold left through at least 8 identical blocks;
- unfinished target switch regression;
- creative 10-block rate regression;
- release/tool/air cleanup;
- ordinary entity left click and Stage 7A right click.
