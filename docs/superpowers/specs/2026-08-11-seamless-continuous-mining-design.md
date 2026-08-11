# MyGO 无停顿连续挖掘预测设计

## 结论与证据边界

阶段 8 的首次实机结果已经确认：同一方块开始后可以稳定锁定；方块尚未挖完时，按住左键移动鼠标换目标也没有新增延迟。异常只在普通生存模式成功挖掉一块后出现，下一块会空等一段时间才重新开始。

代码链能够解释该现象：Minecraft 26.2 在本地完成方块时写入 `destroyDelay = 5`；MyGO 还会串行等待旧 lease 的 `PrimaryMiningEndedS2C`，再发送下一枚 `PrimaryActionAttemptC2S` 并等待 permit。现有日志没有捕获到该次连续挖掘的 `MINING_END`，因此下面的时间分解是强代码证据，而不是已经由本次日志逐包证明的事实：

```text
max(原版 5 tick, STOP 到旧 lease END 的确认时间)
+ 下一枚 HELD attempt 到 permit 的往返
```

用户已经明确选择“最无感、玩家感觉不到停顿”的方向。本设计因此不只消除 MyGO 额外等待，还会在限定路径中取消原版生存模式自带的 5 tick 连挖间隔，并对下一块做客户端预测 START。这会提高连续挖掘吞吐，属于明确的玩法节奏变化，不伪装成纯粹恢复原版。

目标是：正常单人世界或低延迟服务器中，下一块在成为有效目标的第一个客户端 tick 内开始本地裂纹与挖掘，不等待旧 END，也不等待新 RESULT。服务器仍有最终决定权；高延迟、服务端 delayed destroy 或双端射线不一致时允许回滚，是否真正“无感”最终只由实机验收决定。

## 范围

本轮只改变以下情况：

- `FULL` 模式；
- 普通生存模式，非 `instabuild`；
- MyGO 已接管的普通左键物品；
- 当前 MyGO lease 对应的方块已在客户端预测中变为空气；
- 玩家仍按住左键；
- 下一次更新后的中心命中是另一个可挖的非空气方块。

以下行为不变：

- 方块尚未挖完时移动鼠标换目标；
- MISS、框外、普通动作拒绝及其既有节奏；
- 创造模式的原版 5 tick 限速；
- `PIERCING_WEAPON / STAB / ATTACK_RANGE` 的完整原版 BYPASS；
- 右键、authority、全局 actionId、replay 与服务器防绕过规则。

本轮不会承诺高延迟服务器也绝对零停顿；它只保证正常匹配路径不再人为串行等待。服务器纠正优先于连续感。

## 协议变更

为避免把所有 `REJECTED_ACTION` 猜成“旧 lease 还忙”，流水线身份必须进入 wire，而不是只挂一个本地布尔值。

`PrimaryActionAttemptC2S` 新增：

- `predecessorActionId`：普通动作使用 `NO_PREDECESSOR = -1`；成功完成旧块后发起的下一块 attempt 填旧 lease 的 actionId。

`ActionSettlementOutcome` 追加三个 primary-only、`hasResolvedAim = false` 的 terminal outcome：

- `REJECTED_PREDECESSOR_BUSY`：精确旧 lease 仍 active/delayed；
- `REJECTED_PREDECESSOR_RETRY`：旧 lease 以非正常完成原因结束，或仍处于服务端 retry gate；
- `REJECTED_PREDECESSOR_MISMATCH`：旧身份不存在、跨 epoch 或不是允许的一次性因果前驱。

三者使用 `PrimaryActionResultS2C.technical(...)` 的空 aim body：`branch=NONE`、slope/offset/direction全零、`hit=none`。它们绝不能伪装成现有、必须携带完整射线的 `REJECTED_ACTION`。新 attempt字段和 outcome wire ID纳入 codec、payload validation、replay cache及协议 minor/capability门禁；secondary result明确拒绝这三个primary-only outcome。旧客户端不能在声明Stage 8能力后静默按旧wire连接。

## 客户端状态

客户端新增一个依赖较少、可纯测试的流水线状态机。它保存完整身份，不用裸布尔值：

```text
NONE
  -> WAITING_OLD_END(exact old lease, tool, old block)
  -> PREDECESSOR_DONE(exact old lease tombstone, end reason, retry)
  -> PIPELINED_REQUEST(exact old lease, exact new request,
                       optional speculative target, swing already shown)
  -> ACTIVE_SUCCESSOR(exact new lease)
```

`WAITING_OLD_END` 和 `PREDECESSOR_DONE` 都可以进入 `PIPELINED_REQUEST`：前者覆盖客户端先发新 attempt、后收到旧 END；后者覆盖旧 END 已在下一次 flush 前到达。流水线 request始终携带同一个 exact predecessor身份。

重要不变量：

- 服务器和 `ClientPrimaryActionState` 任何时刻仍只有一枚 accepted mining lease；
- 旧 active lease 可以与一枚普通 pending action request 并存，但不能与第二枚 `pendingMining` permit 并存；
- 新 BLOCK result 只有在旧 END 已精确清除旧 lease 后才能安装 permit；
- 最多一枚流水线 request；高延迟等待期间不会每 tick重发；
- 旧 END 只能清旧 lease，绝不能因为 `gameMode.isDestroying()` 为真就误停正在预测的新块。

为满足最后一条，client accessor 需要读取当前原版 destroy target，并只对身份匹配的目标调用 `stopDestroyBlock`。

## 正常路径

### 1. 旧块本地完成

普通持续挖掘完成时，`MultiPlayerGameMode.continueDestroyBlock` 已发出原版 `STOP_DESTROY_BLOCK`；一击即碎也可能在原版 START 内直接完成，因此实现不能假设所有成功路径都有 STOP。

当且仅当 exact owned lease 的旧方块已在客户端变为空气且本地不再破坏它时：

1. 把旧 lease 移入 `WAITING_OLD_END`；
2. 通过窄 setter 将本地 `destroyDelay` 清零；
3. 不在同一 tick 使用可能仍指向旧块的 `Minecraft.hitResult`；
4. 不发送额外 ABORT，不改变服务器可能仍在处理的 delayed old block；
5. 不建立第二套全局 cooldown。

这个 setter 只允许上述普通生存成功路径调用；创造、失败、普通换目标和 BYPASS 都必须保持原值。

### 2. 下一 tick 排入一次预测 attempt

下一次 `continueAttack` 到达时，同时满足以下条件才排入一枚 `HELD_MINING_ATTEMPT`：

- 左键仍按住；
- 槽位与完整 `ItemStack` 身份未变；
- 当前中心命中是非空气方块；
- 新 `BlockPos` 与旧 lease 不同；
- 没有另一枚 queued / in-flight / speculative successor。

普通 held swing 这一 tick只出现一次；预测、RESULT 和 busy retry 不再额外补挥手。

### 3. `END_CLIENT_TICK` 发送并本地预测

共享动作 FIFO 在 flush 时：

1. 使用最新服务器精度快照 reserve 新 actionId/token；
2. 用现有 `HiddenAimResolver + MinecraftHiddenRaycaster` 在客户端做一次本地隐藏射线预测；
3. 同步主手槽；
4. 记住 request；
5. 先发送 `PrimaryActionAttemptC2S`，发送返回后 commit actionId；
6. 若本地预测为框内 BLOCK，立刻对预测的 `BlockPos + face` 调一次原版 `startDestroyBlock`，由它发送 raw START；
7. 保存 speculative target，之后只对这个目标继续本地裂纹，不重新随机。

同一连接的必要 C2S 顺序是：

```text
旧块的 START/STOP 完成包（前一 tick 或更早）
→ 新块 PrimaryActionAttemptC2S
→ 新块 vanilla START
```

attempt 发送失败时不得开始本地预测，也不得消费 actionId。attempt 已发送但本地 START 失败、玩家松手或工具/视角失效时，发送一次 exact raw ABORT；服务器按 FIFO 在 permit 之后处理它。

一旦 attempt 的发送调用正常返回，客户端就必须 commit actionId；此后即使 speculative START 返回 false，也只能用 ABORT/RESULT 对账，绝不能回滚已上网的 actionId。

完整副作用顺序冻结为：

```text
reserve → remember → send attempt → commit → speculative vanilla START
```

`send` 前任一步失败都不能上网或START；`send` 抛出时 exact forget + cancel reservation。`send` 已返回后，commit必须是客户端主线程上的非抛出 exact不变量；若该不变量被破坏，立即把 action authority标为 UNSYNCED并 fail closed，绝不能复用可能已经上网的actionId。

首版只有本地预测得到框内 BLOCK时才发送带predecessor的流水线attempt。本地预测为MISS、ENTITY、框外或无法解析时不发送、不消费actionId，保留旧身份并等待精确END；之后回到既有普通held门槛。不能为了视觉连续而发送一个没有exact speculative target的请求。

## 服务端准入与包顺序

服务器接收带 predecessor 的 attempt 时，先完成新 actionId 的既有 admission，再原子处理旧身份并结算新动作：

1. 若 exact predecessor 仍 active，但其真实方块已经为空气，先按正常 `BROKEN` 结束并发送旧 END；
2. 若 exact predecessor 仍 active/delayed 且方块未完成，返回 `REJECTED_PREDECESSOR_BUSY`，不安装新 permit；
3. 若 predecessor 已以 `BROKEN` 且 retry=0结束，允许正常解析新隐藏射线；
4. 若 predecessor 以其他原因结束或 retry 尚未到期，返回 `REJECTED_PREDECESSOR_RETRY`；
5. 身份、epoch、revision 或因果前驱关系不成立时返回 fail-closed 的 `REJECTED_PREDECESSOR_MISMATCH`。

所有上述分支都必须先经过既有 `ServerAccuracySession.admitAction`。只要新 attempt 的 actionId合法到达，BUSY、RETRY、MISMATCH和普通动作拒绝也会消费序号并缓存 terminal RESULT；否则客户端已经 commit 后的下一次重试会被服务端误判为 sequence gap。replay只返回同一缓存结果，不再次 claim predecessor或执行动作。

服务器另存至多一枚 `LastMiningPredecessor`，不把它和全局 action replay LRU混为同一个淘汰窗口。记录包含actionId、epoch/revision、end reason、retry-until tick、successor claim；未被claim的记录一直保留到一次合法claim、下一枚mining lease取代它或authority/session boundary，因此等待期间插入64次右键也不会把它挤掉。已claim记录至少保留到相关RESULT离开既有replay cache，保证replay判定稳定。

由于左右键共享全局 actionId，因果前驱不要求数值相邻；只要求 predecessor确为该连接同 epoch内最近一枚尚未被新 mining successor消费的挖掘 lease，且新 actionId严格更大。状态转移冻结为：

| `admitAction` 结果 / predecessor gate | actionId | predecessor记录 | RESULT |
| --- | --- | --- | --- |
| replay | 不再推进 | 不改变 | 直接返回原缓存 |
| ACCEPT_NEW + old仍busy | 已消费 | 不claim；建立/保留exact busy latch直到END/boundary | `REJECTED_PREDECESSOR_BUSY` |
| ACCEPT_NEW + retry未到 | 已消费 | 不claim | `REJECTED_PREDECESSOR_RETRY` |
| ACCEPT_NEW + mismatch | 已消费 | 不改变 | `REJECTED_PREDECESSOR_MISMATCH` |
| ACCEPT_NEW + BROKEN/retry0 gate通过 | 已消费 | 在解析新射线前原子claim给该actionId | 后续BLOCK/MISS/REGION/普通拒绝均为该action的正常terminal结果 |

通过gate后即使新射线是MISS/框外，也不允许另一actionId再次引用旧predecessor；之后的普通held retry使用 `NO_PREDECESSOR`并服从既有cooldown。BUSY latch独立于全局replay LRU，只由exact旧END或authority/session boundary释放。

- `REJECTED_PREDECESSOR_BUSY` 不 claim tombstone，因为旧 lease尚未结束；exact END后允许一枚新 actionId重试。
- 第一个通过 `BROKEN + retry=0` gate 的新 mining action原子 claim tombstone，不论其隐藏射线最终是 BLOCK、MISS还是框外。
- 同 request replay幂等返回；另一个 actionId再次引用已 claim tombstone必须得到 `REJECTED_PREDECESSOR_MISMATCH`。

正常匹配时，服务器先处理 attempt、安装 pending permit并发送 RESULT，再处理紧随其后的 raw START。raw START 仍必须精确匹配服务器算出的 `BlockPos + face`，否则照常 ACK、方块纠正并拒绝。客户端预测永远不能绕过服务器隐藏射线、框内范围、距离、工具或权限检查。

## S2C 对账矩阵

### 旧 END

- 只接受 exact predecessor；错 actionId/epoch/revision 不改变任何新状态。
- `BROKEN + retry=0` 打开正常 successor 结算。
- 其他 reason 或 retry>0 会取消 queued/speculative successor、对新目标做 exact 本地 stop/ABORT，并保留既有失败 cooldown。
- 如果客户端此时正在破坏 speculative successor，旧 END 不得无条件调用 `stopDestroyBlock`。

### 新 BLOCK RESULT

- 若服务器 BLOCK 与本地 speculative `BlockPos + face` 完全一致、旧 END 已正常完成且玩家/工具/视角仍合法：消费 result、安装并 promote 新 lease，不再次调用 START。
- 若 BLOCK 的位置不同：停止本地预测并对旧预测位置发ABORT；该ABORT不会匹配服务器的新permit。随后仅在旧END正常、当前仍按住且当前视角仍允许时，才按服务器permit调用现有START路径。
- 若位置相同但face不同：对该位置发送ABORT会按现有guard取消服务器permit，因此本次permit明确作废；停止/ABORT预测后不发送corrected START，下一合法tick使用新actionId重新判定。首版不增加绕过prediction sequence的本地强制换face路径。
- 若 BLOCK RESULT 早于旧 END 到达，按协议不变量 fail closed，不能同时安装第二 lease。

### 流水线拒绝

- `REJECTED_PREDECESSOR_BUSY`：停止 speculative target，不显示红叉、不加 miss cooldown、不重复挥手；锁存 exact旧 lease，并在其 END 前不再发送 attempt。旧 lease 精确正常 END 后，下一合法 tick只重试一次，使用新 actionId和当时速度重新采样。
- `REJECTED_PREDECESSOR_RETRY`：停止 successor并服从旧 END/retry，不做自动抢跑。
- `REJECTED_PREDECESSOR_MISMATCH`：作为技术性 fail-closed 处理并记录日志，不静默无限重试。
- 普通 `REJECTED_ACTION` 仍保留现有反馈，绝不能因“这是 HELD”就全部隐藏。

### 玩家状态变化

- 松手：尚未发送的 queued successor直接作废；已发送的 in-flight request保留到terminal RESULT但标记为禁止激活，并停止/ABORT其 speculative target；不对已经本地完成且已发 START/STOP 的旧 predecessor额外 ABORT，继续等其精确 END。
- 换槽、换工具、转向空气或别的方块：取消 successor；服务器继续按现有校验结束旧 lease。新目标必须重新取新 token。
- authority、传送、换维、重生、断线：清 dispatcher、predecessor tombstone引用、queued/in-flight/speculative/current lease 和本地裂纹；服务端仍先取消 primary再旋转 authority。
- speculative block 在 RESULT 前已经本地挖完：不得继续流水到第三块；最多停在该结果/END边界，防止高延迟下无限客户端超前。

这里的“取消已发送 in-flight”只表示标记为不再激活并停止/ABORT speculative target；不能从 pending request map删除它。terminal RESULT仍必须按完整身份消费并缓存为 canceled settlement，防止迟到 BLOCK permit复活。只有尚未 flush 的 queued request可以直接作废。

### speculative successor 先完成

高延迟下，新块可能在 RESULT 到达前已被本地瞬间破坏，或已走完 START→STOP。此时客户端保留该 request与 speculative target，但绝不排第三块：

- RESULT 为匹配 BLOCK时，先安装/promote新 lease；若本地 target已为空气或不再 destroying，立即把它记为新的 `WAITING_OLD_END`，不重复START/STOP。
- 同一连接上已发送的包保持 `attempt B → START B → optional STOP B`；服务器随后发 `RESULT B → optional END B`，客户端按完整身份归并。
- RESULT拒绝或目标不匹配时只做一次纠正；若 RESULT接受 BLOCK，第三块必须再等 B 的 exact END；若 RESULT终止且未形成 lease，则消费该 RESULT和既有失败节奏后才能重试。任何情况下都不能仅凭本地 B 变空气排第三块。

## 玩家可见语义

- 正常低延迟路径中，旧块消失后的第一个有效 tick就开始下一块的本地裂纹，不等待固定 0.25 秒，也不等待新 permit 往返。
- 每个新方块仍获得新 actionId、新 token，并按开始那一刻的真实速度重新随机。
- 当前块从开始到结束仍锁定原 offset；移动不会让裂纹每 tick换位置。
- 此模式的普通生存连续挖掘会比原版快最多 5 tick/块，这是用户选择的玩法效果。
- 高延迟、服务器 delayed、权限拒绝或双端射线不一致时，服务器可以纠正并产生真实等待；等待期间不得刷红叉、重复挥手、重复 SENT 或幽灵裂纹。

## TDD 与验证矩阵

先抽出 dependency-light 的 `ClientPrimaryMiningPipelineState`，以完整 lease/request 身份输入事件并输出窄动作；另抽一个可注入 fake 的 `PrimaryPipelineDispatchPort/Coordinator` 承载 reserve、remember、send、commit、vanilla START/ABORT。纯状态测试证明身份转换，coordinator测试证明真实副作用顺序；先写 RED，再改控制器。

至少覆盖：

1. `survivalCompletionClearsDelayAndArmsExactlyOnePipeline`：普通生存成功完成清零 delay；完成当 tick不抢旧 hit；下一合法 tick恰好一枚。
2. `creativeAndNonCompletionNeverClearDelayOrPipeline`：创造、失败、普通未完成换目标保持现状。
3. `instantBreakAtStartAlsoArmsPipeline`：只发 START的一击即碎也进入同一成功边界。
4. `attemptIsSentBeforeSpeculativeVanillaStart`：严格验证 attempt→raw START顺序；send失败不START、不commit。
5. `sentAttemptCommitsEvenWhenSpeculativeStartFails`：send已返回后START失败仍消费actionId并只发一次ABORT。
6. `matchingResultPromotesWithoutSecondStart`：旧 END → 匹配 BLOCK RESULT只 promote，不重复START。
7. `oldEndCannotStopSpeculativeSuccessor`：旧 END不会误停新 destroy target。
8. `mismatchedPredictionIsAbortedAndCorrectedOnce`：位置或face不符时只回滚一次。
9. `busyResultConsumesActionThenWaitsWithoutSpam`：序号推进；任意 N tick内无红叉、miss、额外挥手或额外SENT；64次右键也不淘汰busy latch；错END不释放；exact END后只重试一次。
10. `predecessorClaimIsOneShotButReplayIsIdempotent`：首个通过gate的action claim；同request replay稳定；另一action复用旧tombstone拒绝。
11. `failedPredecessorCannotBeBypassedBySuccessor`：TARGET_LOST/TOOL_CHANGED/retry gate拒绝流水线START。
12. `releaseCancelsOnlySuccessor`：松手不篡改已完成旧块的 delayed结果。
13. `toolViewAndAuthorityBoundariesClearExactState`：所有清理不串 actionId/lease。
14. `speculativeInstantBreakWaitsForItsOwnResultAndEnd`：RESULT前最多预测一块，RESULT→END能闭合新lease且不重复STOP。
15. 新 wire codec/非法字段/replay/tombstone淘汰/协议兼容门禁。
16. 全局左右动作序列、普通非流水线左键、创造、BYPASS、右键 Stage 7A 的完整回归。
17. 全量测试、`clean build`、common/client source-set检查、JAR哈希、归档与安装校验。

服务端需另有窄顺序测试或结构化集成日志，证明同一连接的 custom attempt 已安装 pending permit之后，紧随其后的 raw START才进入 guard；仅验证客户端调用顺序不足以关闭调度风险。

## 日志与实机完成标准

F3日志使用机器可解析的 `pipeline`、`predecessor`、`outcome`、`target` 与 `SENT / RESULT / MINING_END` 完整身份。当前候选没有单独输出客户端预测目标；预测是否一致需要由服务器RESULT目标、END顺序和肉眼现象联合判断。正常路径允许下列两种顺序；区别只在旧 END 是否赶在下一次 client flush 前到达：

```text
MINING_END old(BROKEN) → SENT new(predecessor=old)
                       → RESULT new(BLOCK)

SENT new(predecessor=old) → MINING_END old(BROKEN)
                          → RESULT new(BLOCK)
```

任何 BLOCK permit安装前必须已经接受 exact旧 END；同一server connection上旧END必须先于新RESULT发出。busy路径中，`REJECTED_PREDECESSOR_BUSY`到exact END之间必须没有额外SENT。

用户无需肉眼计 tick：

1. 普通生存站定，按住左键连续挖至少 8 个相同方块；任意成功块后不应再出现稳定约 0.25 秒的固定空拍。
2. 挖掘中移动，只要新的隐藏判定仍接受目标，连续衔接不应比站定路径多出固定等待；随机框外拒绝不算回归。
3. 方块未挖完时挪鼠标换目标保持当前已验收手感。
4. 创造模式连续破坏至少 10 块，仍保持原版限速，不能每 tick连破。
5. 松手、换工具和转向空气立即清新裂纹，不远程继续挖掘。
6. 回归普通实体左击与阶段 7A 普通右键。

没有受控高延迟环境时，高延迟项只能记录为“自动状态测试通过、玩家验收未知”。实机通过前只能称为“无停顿连续挖掘候选”。
