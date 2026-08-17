# MyGO 26.2 Fabric 动作入口勘察

> 勘察日期：2026-08-06
> 状态：2026-08-06只读勘察已完成；第15节记录Stage8，第16节保留Stage9B形成、失败、诊断与包隔离修复历史，第17节记录当前Stage9C-1。Stage9B基础弓路径已有玩家/日志证据；HEAD`e2a0db2`的Stage9C-1/11A combined候选已构建、归档并安装。当前下一步只按`TESTING_GUIDE.md`执行combined玩家批次；源码、自动测试、安装与玩家/专服验收继续分层记录。
> 目标版本：Minecraft `26.2`、Fabric Loader `0.19.3`、Fabric API `0.156.0+26.2`、Loom `1.17.17`。

## 1. 结论摘要

MyGO 不能把 token 分配在 `AttackBlockCallback`、`UseBlockCallback` 等下游事件中。那些事件都发生在原版已经按屏幕中心 `hitResult` 分成实体、方块或物品之后，不满足“先生成隐藏准心，再决定实际目标”的设计。

需要冻结三个外层物理动作边界：

| 物理动作 | 26.2 客户端边界 | MyGO 逻辑 token 分配点 |
| --- | --- | --- |
| 一次普通左击 | `Minecraft.startAttack()` | 通过原版资格门槛后、按中心 `hitResult` 分类前 |
| 一次普通右键 use | `Minecraft.startUseItem()` | `rightClickDelay = 4` 已设置且手部可用后、进入主副手循环前 |
| 一次蓄力释放 | `MultiPlayerGameMode.releaseUsingItem(Player)` | 仅当服务端 `AimPolicy` 判定该使用阶段需要方向时 |

连续挖掘还有一个必要适配边界：当前方块完成或中断后，`Minecraft.continueAttack(boolean)` / `MultiPlayerGameMode.continueDestroyBlock(...)` 第一次进入“原版允许开始下一块”的时刻，必须回到同一个 `beginLeftAttempt`。它不是每 tick 的新 token。

投射物生成不是 token 分配点。弓、弩多重射击、三叉戟和即时投掷物必须读取已经存在的 `AimActionContext`；否则一次多弹丸会被错误地重复采样。

推荐采用“一个自定义物理动作包、一个服务端权威执行器”的结构。处于 `FULL` 且对应能力已启用时，客户端不能再发送同一动作的原版执行包，服务端也必须拒绝没有合法 MyGO 上下文的原版执行包。只在客户端取消原动作不能防止恶意客户端或双执行。

## 2. 本次证据基线

本次先由 Loom 从本机 26.2 命名后 JAR 生成源码，再逐方法核对；没有使用旧版 Minecraft 方法名推断 26.2。

生成命令（只反编译，不启动游戏）：

```powershell
.\gradlew.bat genClientOnlySourcesWithVineflower genCommonSourcesWithVineflower
```

核对文件及 SHA-256：

| 文件 | SHA-256 |
| --- | --- |
| `minecraft-clientOnly-043a8b3edf-26.2-sources.jar` | `91E090195233E3FDB49DF6A4B439BA7CB2BDAFEF7CE2B2CEC091AC25A3A56AB7` |
| `minecraft-common-043a8b3edf-26.2-sources.jar` | `A7B476745B2058B0E7210F71471D14F621EB7E10060EF8BDFB7B13898D0CF072` |
| `fabric-events-interaction-v0-5.2.7+515ac5339e.jar` | `9E73EDBB9BE73696000C2E4EEE9C4E246CA59C2031E5856F9D88062019F83ECD` |

源码 JAR 位于项目 `.gradle/loom-cache`，Fabric 事件模块位于用户 Gradle 依赖缓存。文末列出全部关键类和方法。

## 3. 客户端真实输入链

### 3.1 左击与连续挖掘

`Minecraft.handleKeybinds()` 的实际顺序是：

1. 未在使用物品时，每个 `keyAttack.consumeClick()` 调用一次私有 `startAttack()`。
2. 同一 tick 若 `startAttack()` 返回 `true`，`instantAttack` 会阻止该 tick 紧接着进入持续挖掘。
3. 方法末尾每 tick 调用 `continueAttack(...)`；只有攻击键仍按下、无界面并抓住鼠标时参数才为 `true`。
4. 正在使用物品时，攻击点击计数会被直接清空，不会调用 `startAttack()`。

`Minecraft.startAttack()` 在 26.2 中先做以下资格检查：

- `missTime`；
- `hitResult != null`；
- `player.isHandsBusy()`；
- spectator 分支；
- 主手物品 feature 是否启用；
- `player.cannotAttackWithItem(...)`；
- 新的 `DataComponents.PIERCING_WEAPON` / `STAB` 特殊分支。

之后才按当前屏幕中心 `hitResult` 分支：

- `ENTITY` -> `MultiPlayerGameMode.attack(...)`；
- `BLOCK` -> `MultiPlayerGameMode.startDestroyBlock(...)`；
- `MISS` -> 设置 `missTime`、重置攻击强度；
- 最后无条件 `player.swing(MAIN_HAND)`。

因此，MyGO 若只改 `startDestroyBlock` 或 `attack`，会漏掉“中心射空、隐藏射线却命中”的情况，也会先被中心准心错误分类。普通左击必须在 `startAttack()` 的外层资格检查之后接管整个分类。

`Minecraft.continueAttack(boolean)` 每 tick 会：

- 若未按住攻击键，清零 `missTime`；
- 若按住且中心 `hitResult` 是非空气方块，调用 `continueDestroyBlock(pos, face)`；
- 否则调用 `stopDestroyBlock()`。

`MultiPlayerGameMode.continueDestroyBlock(...)` 的行为是：

- `destroyDelay > 0` 时只倒计时；
- 同一目标时累积客户端破坏进度；
- 进度完成时发送 `STOP_DESTROY_BLOCK`，并设置 `destroyDelay = 5`；
- 目标不同时调用 `startDestroyBlock(...)`，后者必要时先发送旧目标 `ABORT_DESTROY_BLOCK`。

由此冻结连续挖掘规则：

- 接受的 `START_DESTROY_BLOCK` 把 token 锁到该块；
- 同一块的每 tick `continueAttack` 只维持 token，不采样；
- 方块完成后，在原版 `destroyDelay` 结束并首次允许下一块 attempt 时才分配下一 token；
- 隐藏射线 miss 或有效区拒绝应进入一次“等价原版 miss”的重试节奏，不能让 `continueAttack` 下一 tick 立即再次采样；
- `STOP` / `ABORT` 只结束或取消已有 token，不分配新 token。

### 3.2 右键与主副手 fallback

普通点击和长按自动重复最终都进入私有 `Minecraft.startUseItem()`：

- 每次 `keyUse.consumeClick()` 调用一次；
- 未处于物品使用状态且 `rightClickDelay == 0`、使用键仍按下时，也会再次调用；
- 方法确认当前没有挖掘后先设置 `rightClickDelay = 4`。

随后原版对 `InteractionHand.values()` 循环；26.2 枚举顺序明确是 `MAIN_HAND`、`OFF_HAND`。一次物理右键的精确 fallback 为：

1. 对当前手检查物品 feature。
2. 若中心结果是实体：尝试 `gameMode.interact(...)`。只有 `Success` 终止；其他结果继续。
3. 若中心结果是方块：尝试 `gameMode.useItemOn(...)`。`Success` 终止，`Fail` 终止整个物理右键，`Pass` 继续。
4. 同一手非空时尝试 `gameMode.useItem(...)`。只有 `Success` 终止；否则进入下一手。
5. 主手整条链均未消费后，副手重复同一顺序。

重要事实：`MultiPlayerGameMode.interact`、`useItemOn` 和 `useItem` 都会先发送各自原版包再返回本地预测结果。因此一个物理右键在 fallback 全部 `PASS` 时可能产生多个原版包和多个原版 prediction sequence。

这意味着：

- `prediction sequence` 不能充当 MyGO `actionId`；
- 主手、副手和实体/方块/物品分支只能共用 `startUseItem()` 外层分配的一枚 token；
- 服务端若只按每个原版包独立采样，必然重复采样；
- “隐藏射线首先命中方块但落在有效区外”必须直接结算为拒绝，不能继续 `Item.use` 或副手 fallback 绕过门槛；
- 真正的 `PASS` 才允许沿原版顺序继续，整个过程仍共用同一隐藏方向和 token。

### 3.3 蓄力释放

`Minecraft.handleKeybinds()` 在 `player.isUsingItem()` 且使用键松开时只调用一次：

```text
MultiPlayerGameMode.releaseUsingItem(player)
  -> send ServerboundPlayerActionPacket(RELEASE_USE_ITEM)
  -> player.releaseUsingItem()        // 客户端本地预测
```

原版释放包没有 `hand`、`yaw`、`pitch` 或可靠 action sequence；此构造路径的 sequence 是默认 `0`。服务端从 `player.getUsedItemHand()` 和服务端当前使用状态恢复真实手与物品。

因此 MyGO 的释放包必须携带独立的 `actionId/moveSeq/configRevision`，服务端再验证它与当前 `usedItemHand`、使用物品和开始时间一致。不能把原版 sequence 当作释放 token。

若 MyGO 在客户端取消 `MultiPlayerGameMode.releaseUsingItem(...)`：

- 必须只发送一次自定义释放 attempt；
- 必须只调用一次本地 `player.releaseUsingItem()` 以结束客户端使用状态；
- 不能再发送原版 `RELEASE_USE_ITEM`；
- BYPASS 物品则完整放行原版方法，不分拆其发送和本地释放。

### 3.4 26.2 的特殊左击：`PIERCING_WEAPON`

26.2 的 `startAttack()` 在常规实体/方块/miss 分类之前检查 `DataComponents.PIERCING_WEAPON`。命中后走：

```text
MultiPlayerGameMode.piercingAttack(...)
  -> ServerboundPlayerActionPacket(STAB)
  -> ServerGamePacketListenerImpl.handlePlayerAction
  -> PiercingWeapon.attack(...)
  -> ProjectileUtil.getHitEntitiesAlong(...)
```

它可能沿一条射线命中多个实体，既不是普通单实体攻击，也不是投射物。首版必须明确将它设为 `BYPASS`，或实现专用 `ADAPTER`；不能让常规左击接管后无声破坏该行为。

## 4. 原版网络包与服务端执行入口

| 动作 | 客户端发送 | 服务端包入口 | 原版实际执行入口 | MyGO 必须额外补的验证 |
| --- | --- | --- | --- | --- |
| 方块开始/停止/取消破坏 | `ServerboundPlayerActionPacket` 的 `START/STOP/ABORT_DESTROY_BLOCK` | `ServerGamePacketListenerImpl.handlePlayerAction` | `ServerPlayerGameMode.handleBlockBreakAction` | 隐藏射线、实际表面有效区、token 目标锁、actionId 幂等 |
| 普通实体攻击 | `ServerboundAttackPacket(entityId)` | `ServerGamePacketListenerImpl.handleAttack` | `ServerPlayer.attack(target)` | 隐藏射线首先命中的实体、遮挡、对应快照 |
| 实体右键 | `ServerboundInteractPacket(entityId, hand, relativeLocation, secondary)` | `ServerGamePacketListenerImpl.handleInteract` | `ServerPlayer.interactOn(...)` | 隐藏实体、交点、遮挡、同一右键 fallback token |
| 方块右键 | `ServerboundUseItemOnPacket(hand, BlockHitResult, sequence)` | `ServerGamePacketListenerImpl.handleUseItemOn` | `ServerPlayerGameMode.useItemOn(...)` | 不信任客户端 hit，服务端重算隐藏 hit 与有效区 |
| 空气/物品 use | `ServerboundUseItemPacket(hand, sequence, yRot, xRot)` | `ServerGamePacketListenerImpl.handleUseItem` | `ServerPlayerGameMode.useItem(...)` | AimPolicy、同一右键 fallback token、禁止用隐藏角度改玩家真实旋转 |
| 松开蓄力物 | `ServerboundPlayerActionPacket(RELEASE_USE_ITEM)` | `ServerGamePacketListenerImpl.handlePlayerAction` | `ServerPlayer.releaseUsingItem()` | 自定义 actionId、使用手/物品/时长验证、释放瞬间快照 |
| 26.2 刺击 | `ServerboundPlayerActionPacket(STAB)` | `ServerGamePacketListenerImpl.handlePlayerAction` | `PiercingWeapon.attack(...)` | 独立 BYPASS/ADAPTER 策略 |
| 挥手动画 | `ServerboundSwingPacket(hand)` | `ServerGamePacketListenerImpl.handleAnimate` | `ServerPlayer.swing(...)` | 仅动画，不得当作动作执行或 token |

原版包字段不足以直接实现 MyGO：

- `ServerboundAttackPacket` 只有实体 ID；
- 方块破坏包只有方块坐标和面，没有实际表面 hit location；
- `RELEASE_USE_ITEM` 没有手、角度和有效 action sequence；
- `ServerboundUseItemOnPacket` 虽有客户端 hit，但服务端不能信任；
- 一次右键 fallback 可能产生多包，无法仅靠单包识别物理动作边界。

另外，`ServerboundUseItemPacket` 的处理器会把服务端玩家旋转吸附到包中的 `yRot/xRot`。MyGO 绝不能把隐藏角度塞进这个原版字段，否则会改变服务端真实朝向，随后可能同步成可见转头或影响其他玩法。隐藏方向只能放在 MyGO action context 中。

## 5. 原版服务端验证的实际边界

原版包处理器会做 feature、世界边界、出生点保护、游戏模式、冷却、物品资格和一定的距离检查，这些检查应继续保留。但它们不是服务端射线权威：

- `handleUseItemOn` 检查 `isWithinBlockInteractionRange(pos, 1.0)` 和 hit location 是否落在方块中心各轴约 `±1` 内，但没有从玩家眼睛重新做遮挡射线；
- `handleBlockBreakAction` 检查 `isWithinBlockInteractionRange(pos, 1.0)`，没有验证客户端面上的实际落点；
- `handleAttack` 使用物品攻击范围加 `3.0` buffer 校验实体 AABB，没有验证墙体遮挡；
- `handleInteract` 使用实体交互范围加 `3.0` buffer，没有验证墙体遮挡。

这些 buffer 是原版网络容差，不能作为 MyGO 隐藏射线的实际触及距离。MyGO 服务端应先用无容差的真实交互距离算出唯一隐藏结果，再让原版资格检查作为第二道防线。

## 6. 26.2 射线实现证据

当前客户端中心射线链已经从 `GameRenderer` 移到了：

```text
Minecraft.pick(partialTicks)
  -> LocalPlayer.raycastHitResult(partialTicks, cameraEntity)
```

普通路径的算法位于 `LocalPlayer.pick(...)`：

1. 取 `max(blockInteractionRange, entityInteractionRange)`；
2. `Entity.pick(...)` 对方块做 `ClipContext.Block.OUTLINE / Fluid.NONE` 射线；
3. 用方块交点缩短实体射线终点；
4. `ProjectileUtil.getEntityHitResult(...)` 找更近的实体；
5. 分别按真实方块/实体交互距离过滤，超距转为 `MISS`。

普通 `Entity.pick(...)` 只能读取实体当前 view vector，不能传入任意隐藏方向。共享 `HiddenRaycaster` 应直接构造：

- `from = player.getEyePosition()`；
- `to = from + hiddenDirection * maxRange`；
- `Level.clip(new ClipContext(from, to, OUTLINE, NONE, player))`；
- 再用相同方块截断和 `ProjectileUtil.getEntityHitResult(...)` 规则处理实体。

持有 `DataComponents.ATTACK_RANGE` 的物品还有一条 `AttackRange.getClosesetHit(...)` 特殊路径。该方法内部同样读取攻击者真实 head look，不能直接用于任意隐藏方向。需要在共享射线器中镜像 `AttackRange` 的 min/max reach、hitbox margin、移动朝向补偿和多实体选择规则；不能临时旋转玩家来借用它。

服务器隐藏射线得到第一个方块 hit 后，顺序必须是：

1. 保存该 `BlockHitResult`；
2. 用共享 `BlockTargetSurface` 解析实际 `VoxelShape` 表面片；
3. 用服务器配置和该 action 的 `totalSlope` 计算有效区；
4. 在该表面片内判定接受/拒绝；
5. 拒绝时终止，不穿透到后方方块，也不进入普通 `Item.use` 绕过；
6. 接受时才进入原版 `ServerPlayerGameMode` 执行链。

## 7. 唯一 token 与服务器执行点

### 7.1 逻辑 token 入口

建议只公开三个逻辑入口，所有 Mixin 适配器调用它们：

```text
beginLeftAttempt(...)
beginRightAttempt(...)
beginReleaseAttempt(...)
```

规则如下：

- `beginLeftAttempt`：一次初始左击，或上一挖掘 token 结束后原版允许的下一块 attempt；
- `beginRightAttempt`：一次 `startUseItem()`，主副手所有分支共用；
- `beginReleaseAttempt`：仅用于 `AIM_ON_RELEASE` 策略；
- `Projectile.shoot`、`Item.use`、`useOn`、`releaseUsing`、实体/方块分支都不得自行分配 token；
- 隐藏射线 miss 仍消耗 token；
- 右键随机关闭或左键随机关闭时偏移为零，但相应已接管动作仍按协议消耗 actionId；
- `BYPASS` 动作不显示落点标记，也不伪装成已权威结算。

### 7.2 服务器唯一执行器

推荐服务端以一个 `MyGoActionExecutor` 作为唯一结算入口：

1. 校验握手模式、能力位、actionId、moveSeq、配置 revision 和动作资格；
2. 幂等查询：重复 actionId 返回缓存结算，绝不重放动作；
3. 从服务端快照重算偏移与隐藏方向；
4. 做服务器隐藏射线和方块有效区判定；
5. 在一次严格作用域的 `AimActionContext` 中调用恰好一条原版执行链；
6. 缓存并发送权威接受/拒绝及真实落点；
7. `finally` 清理上下文。

`actionId` 与原版 prediction sequence 必须是两个字段。后者只服务于客户端方块状态预测确认，而且攻击、交互和释放并不都有可用 sequence。

## 8. 取消原动作与防双执行

### 8.1 客户端边界

| 动作 | 客户端取消点 | 必须同时处理的副作用 |
| --- | --- | --- |
| 初始左击 | `Minecraft.startAttack()` cancellable Mixin | 阻止中心分类、原版执行包和无条件 swing；按结算策略自行恢复 miss/swing/冷却表现 |
| 持续挖掘 | `Minecraft.continueAttack(boolean)` cancellable Mixin | 有 token 时维持同一块；无 token 时只在允许的 attempt 边界采样；松键时发送一次合法 ABORT |
| 普通右键 | `Minecraft.startUseItem()` cancellable Mixin | 应在原版已设置 `rightClickDelay = 4` 后接管，保留长按节奏；一次取消整个手循环 |
| 蓄力释放 | `MultiPlayerGameMode.releaseUsingItem(Player)` cancellable Mixin | 自定义包一次、本地 `player.releaseUsingItem()` 一次、原版释放包零次 |

只注册 `ClientPreAttackCallback` 不够。Fabric 的实现每 tick 在 `handleKeybinds` 读取按键计数，并用一个布尔量同时取消 `startAttack` 和 `continueAttack`；它适合“整 tick 禁止攻击”，不提供隐藏优先分类、每块 token 生命周期或权威协议所需的精确边界。

### 8.2 服务端边界

处于 `FULL` 且某动作能力已启用时，服务端必须在以下入口阻止没有合法 MyGO 上下文的原版包：

- `ServerGamePacketListenerImpl.handleAttack`；
- `handleInteract`；
- `handleUseItemOn`；
- `handleUseItem`；
- `handlePlayerAction` 中的 `START_DESTROY_BLOCK`、`RELEASE_USE_ITEM` 和未来接管的 `STAB`。

挖掘的 `STOP/ABORT` 可继续使用原版包，但只能操作服务器已记录的同一活动 token / 同一方块；不匹配时拒绝并同步方块状态。

能力尚未实现、配置明确 `BYPASS`、`VISUAL_ONLY` 或 `DISABLED` 时必须完整放行原版路径。不能出现客户端按 MyGO 取消、服务端却按原版执行，或服务端拦截、客户端仍做原版预测的单边状态。

### 8.3 不重复执行的硬规则

- 一个物理动作只允许“自定义 MyGO attempt”或“原版包”二选一，不能两者都发；
- 自定义服务器接收器只调用一次原版核心，不再伪造第二个网络包；
- 重复/重传 actionId 返回缓存结算，不调用物品或方块第二次；
- `ServerboundSwingPacket` 只做动画，不能触发动作；
- 客户端预测不得生成第二枚服务端投射物；
- 所有内部重入/包抑制必须用窄范围 guard，并在 `finally` 清理，不能用永久全局布尔量。

## 9. 投射物和作用域化隐藏方向

### 9.1 原版实际链

弓：

```text
RELEASE_USE_ITEM
  -> LivingEntity.releaseUsingItem
  -> ItemStack.releaseUsing
  -> BowItem.releaseUsing
  -> ProjectileWeaponItem.shoot
  -> BowItem.shootProjectile
  -> Projectile.shootFromRotation
  -> Projectile.shoot
```

三叉戟投掷：

```text
RELEASE_USE_ITEM
  -> TridentItem.releaseUsing
  -> Projectile.spawnProjectileFromRotation
  -> Projectile.shootFromRotation
  -> Projectile.shoot
```

弩有两个不同动作：

- 松开蓄力只由 `CrossbowItem.releaseUsing` 完成装填，不发射；此处不应采样射击偏移；
- 已上弦弩在下一次普通 `Item.use` 中调用 `performShooting` 并发射，此次右键才是发射采样点。

雪球、末影珍珠等标准即时投掷物通常在 `ServerPlayerGameMode.useItem -> ItemStack.use` 中调用 `Projectile.spawnProjectileFromRotation`，沿同一个右键 token 执行。

### 9.2 推荐方向接入

标准原版投射物最终都进入 `Projectile.shoot(x, y, z, power, uncertainty)`；`AbstractArrow.shoot` 也会调用 `super.shoot`。推荐在服务器 action scope 内，对传给 `Projectile.shoot` 的基础方向施加从真实 view vector 到隐藏方向的旋转差：

- 不修改玩家 yaw/pitch；
- 不替换 `power`；
- 不删除原版 `uncertainty`；
- 多重射击的每枚弹丸先保留物品自己的角度，再统一旋转同一个 MyGO 基础偏移；
- 仅当 projectile owner 是当前 action 的玩家且策略为 `APPLY` 时生效。

不能把每枚弹丸的输入向量直接替换为完全相同的隐藏向量，否则弩多重射击和模组武器自身弹丸分布会被抹掉。应施加同一个旋转 delta。

`Projectile.shoot` 不是所有模组武器的强制接口。直接设置速度、使用自定义实体或持续射线的物品必须走 `ADAPTER`；未适配时明确 `BYPASS`，不能宣称自动兼容。

## 10. Fabric 事件能做什么、不能做什么

本地 Fabric API `fabric-events-interaction-v0 5.2.7` 的实际 Mixin 已核对：

- `AttackBlockCallback` 在客户端 `MultiPlayerGameMode.startDestroyBlock`、服务端 `ServerPlayerGameMode.handleBlockBreakAction(START)` 触发；已经晚于中心分类；
- `AttackEntityCallback` 在客户端 `MultiPlayerGameMode.attack`、服务端 `Player.attack` 触发；已经晚于中心分类；
- `UseBlockCallback` 在 `MultiPlayerGameMode.useItemOn` / `ServerPlayerGameMode.useItemOn` 触发；每手、每分支触发，不是物理右键边界；
- `UseItemCallback` 在 `MultiPlayerGameMode.useItem` / `ServerPlayerGameMode.useItem` 触发；同样是 fallback 下游；
- `UseEntityCallback` 注入 `Minecraft.startUseItem` 的实体调用点和服务端 `handleInteract`；同样已经由中心 hit 选定实体；
- `ClientPreAttackCallback` 能整 tick 取消攻击与持续破坏，但不提供 MyGO 所需的隐藏优先路由和每块 token。

结论：Fabric 事件适合让其他模组继续参与原版执行链，不能作为 MyGO 核心 token 分配点。MyGO 外层 Mixin 接管后，必须注意兼容性：如果直接跳过原版客户端调用点，其他模组的客户端回调也会被跳过；服务端执行隐藏目标时应让相应原版/Fabric 服务端事件恰好触发一次，或明确提供等价桥接。

## 11. 最小 Mixin / 事件方案建议

不在阶段 2 接管真实动作；这里只冻结后续最小接缝。

客户端：

1. `MinecraftMixin`
   - `startAttack`：初始左击外层路由；
   - `continueAttack`：活动挖掘 token 与下一 attempt 节奏；
   - `startUseItem`：设置原版右键延迟后、主副手循环前路由。
2. `MultiPlayerGameModeMixin`
   - `releaseUsingItem`：需要方向的释放动作；
   - 必要的本地挖掘预测状态桥，不在此处分配新 token。

服务端/common：

3. `ServerGamePacketListenerImplMixin`
   - 只在 `FULL + capability enabled` 时防止原版包绕过/双执行；
   - `STOP/ABORT` 验证活动挖掘 token。
4. 自定义 `MyGoActionExecutor`
   - 唯一权威结算与原版核心调用点；
   - actionId 幂等缓存；
   - 发送权威落点结果。
5. `ProjectileMixin`
   - 只读取严格作用域的 `AimActionContext`；
   - 对标准 `Projectile.shoot` 方向应用旋转 delta。

共享纯逻辑：

6. `HiddenRaycaster`
   - 客户端诊断与服务端权威使用同一算法；
   - 普通范围、`AttackRange`、方块遮挡、实体优先级和目标表面门槛有固定向量/场景测试。

## 12. 首版 `APPLY / BYPASS / ADAPTER` 建议

策略必须由服务端拥有，并至少接收 `(ItemStack, actionKind, usePhase)`；只按物品 ID 判断不够，因为同一物品在不同状态可能做不同动作。

| 行为 | 首版建议 |
| --- | --- |
| 普通方块破坏、普通实体攻击 | `APPLY` |
| 实体交互、方块交互、放置、桶、标准 `useOn` | `APPLY` |
| 食物、饮料、盾牌、号角等不依赖目标方向的 use | `BYPASS`，不显示落点标记 |
| 弓、普通投掷三叉戟 | 阶段 9 `APPLY`，按释放瞬间采样 |
| 已上弦弩、雪球、珍珠等即时投射 | 阶段 9 `APPLY`，按实际发射的 use 采样 |
| 弩装填完成时的 release | 不作为发射动作采样 |
| `PIERCING_WEAPON / STAB` | 首版先 `BYPASS`，完成多目标隐藏射线适配后再 `ADAPTER` |
| `onUseTick` 连射、持续射线、直接改速度的模组投射物 | `ADAPTER`；无适配时显式 `BYPASS` |
| 枪械已有移动扩散 | 服务器配置的 `BYPASS` 或专用 `ADAPTER`，不能客户端自选 |

若隐藏射线首先命中目标表面但未通过有效区，整个目标型右键立即拒绝；即使手中同时是食物等 BYPASS 物品，也不能借 `Item.use` fallback 绕过这次目标拒绝。

## 13. 尚未完全敲定的点

以下不是本次源码勘察可以替用户决定的玩法或兼容策略：

1. 激流三叉戟不是投射物，而是按玩家真实旋转推动玩家。建议 `BYPASS`，否则隐藏偏移会随机改变位移方向；需要用户确认。
2. 26.2 `PIERCING_WEAPON / STAB` 可沿射线命中多个实体。首版建议 `BYPASS`，后续是否纳入 MyGO 需单独验收。
3. 被隐藏射线判为 miss/拒绝的左击是否保留原版挥手和攻击强度重置表现；建议按原版 miss 保留，但落点必须仍由服务器结算。
4. 客户端方块预测采用“共享确定性预测后抑制原版包”还是首版先用服务端执行并等待同步；这会影响放置手感和 prediction sequence 设计，需在协议阶段冻结。
5. 外层接管后如何桥接其他模组的客户端 Fabric interaction callbacks；服务端回调必须恰好一次，客户端兼容需专门测试。
6. `AttackRange` 的隐藏方向镜像需要覆盖 min reach、max reach、hitbox margin、移动补偿和多目标行为；尚未实现测试。
7. 烟花火箭、钓鱼竿等物品会因上下文执行方向性或非方向性动作，证明 AimPolicy 需要行为/阶段维度；具体默认表仍需阶段 9 验收。
8. 自动完成型方向动作走 `LivingEntity.completeUsingItem / ItemStack.finishUsingItem`，持续动作可能走 `onUseTick`；没有通用“一下完成”入口，必须由适配 API 声明。

## 14. 引用类与方法索引

客户端输入与预测：

- `net.minecraft.client.Minecraft`
  - `handleKeybinds()`
  - `startAttack()`
  - `continueAttack(boolean)`
  - `startUseItem()`
  - `pick(float)`
- `net.minecraft.client.player.LocalPlayer`
  - `raycastHitResult(float, Entity)`
  - `pick(Entity, double, double, float)`
  - `swing(InteractionHand)`
- `net.minecraft.client.multiplayer.MultiPlayerGameMode`
  - `startDestroyBlock(BlockPos, Direction)`
  - `continueDestroyBlock(BlockPos, Direction)`
  - `stopDestroyBlock()`
  - `startPrediction(ClientLevel, PredictiveAction)`
  - `attack(Player, Entity)`
  - `interact(Player, Entity, EntityHitResult, InteractionHand)`
  - `useItemOn(LocalPlayer, InteractionHand, BlockHitResult)`
  - `performUseItemOn(...)`
  - `useItem(Player, InteractionHand)`
  - `releaseUsingItem(Player)`
  - `piercingAttack(PiercingWeapon)`

原版包与服务端：

- `net.minecraft.network.protocol.game.ServerboundAttackPacket`
- `ServerboundInteractPacket`
- `ServerboundUseItemOnPacket`
- `ServerboundUseItemPacket`
- `ServerboundPlayerActionPacket`
- `ServerboundSwingPacket`
- `net.minecraft.server.network.ServerGamePacketListenerImpl`
  - `handleAttack(...)`
  - `handleInteract(...)`
  - `handleUseItemOn(...)`
  - `handleUseItem(...)`
  - `handlePlayerAction(...)`
  - `handleAnimate(...)`
- `net.minecraft.server.level.ServerPlayerGameMode`
  - `handleBlockBreakAction(...)`
  - `tick()`
  - `destroyBlock(BlockPos)`
  - `useItem(...)`
  - `useItemOn(...)`

射线、物品使用与投射物：

- `net.minecraft.world.entity.Entity.pick(...)`
- `net.minecraft.world.entity.player.Player`
  - `blockInteractionRange()`
  - `entityInteractionRange()`
  - `isWithinBlockInteractionRange(...)`
  - `isWithinEntityInteractionRange(...)`
  - `isWithinAttackRange(...)`
- `net.minecraft.world.entity.projectile.ProjectileUtil`
  - `getEntityHitResult(...)`
  - `getHitEntitiesAlong(...)`
- `net.minecraft.world.item.component.AttackRange.getClosesetHit(...)`
- `net.minecraft.world.entity.LivingEntity`
  - `completeUsingItem()`
  - `releaseUsingItem()`
  - `stopUsingItem()`
- `net.minecraft.world.item.ItemStack.releaseUsing(...)`
- `net.minecraft.world.item.BowItem.releaseUsing(...)`
- `net.minecraft.world.item.CrossbowItem.use(...)`
- `CrossbowItem.releaseUsing(...)`
- `CrossbowItem.performShooting(...)`
- `net.minecraft.world.item.TridentItem.releaseUsing(...)`
- `net.minecraft.world.item.ProjectileWeaponItem.shoot(...)`
- `net.minecraft.world.entity.projectile.Projectile`
  - `shoot(...)`
  - `shootFromRotation(...)`
  - `spawnProjectileFromRotation(...)`
- `net.minecraft.world.item.component.PiercingWeapon.attack(...)`

Fabric API 接入证据：

- `ClientPreAttackCallback`
- `AttackBlockCallback`
- `AttackEntityCallback`
- `UseBlockCallback`
- `UseEntityCallback`
- `UseItemCallback`
- `fabric-events-interaction-v0` 的 `MinecraftMixin`
- `MultiPlayerGameModeMixin`
- `ServerGamePacketListenerImplMixin`
- `ServerPlayerGameModeMixin`
- `PlayerMixin`

## 14. 阶段 2 冻结决策（2026-08-06）

本节把前文的候选方案提升为后续实现必须遵守的首版决定。它只冻结边界，
不表示真实动作接管已经实现。

### 14.1 唯一 token 与执行器

- `Minecraft.startAttack()`、`Minecraft.startUseItem()` 和
  `MultiPlayerGameMode.releaseUsingItem(Player)` 是对应物理动作的唯一外层 token
  入口；下游实体、方块、物品 fallback、投射物生成和主副手循环不得重分配。
- 服务端冻结一个 `MyGoActionExecutor` 作为 MyGO 动作的唯一权威执行器。
- `FULL` 且对应能力位启用时，客户端自定义 attempt 与原版执行包二选一；服务端
  对缺少合法 MyGO 上下文的同类原版包 fail closed，避免双执行和绕过。
- 重复 `actionId` 只能返回缓存结算，不得再次进入非幂等的原版动作链。
- 在本节于2026-08-06冻结时尚未启用任何真实动作能力位；后续Stage7A/8与本文件第16节
  已按所属阶段逐项开放，未明确开放的动作继续`BYPASS`。

### 14.2 首版特殊动作策略

| 情况 | 首版冻结策略 | token/标记规则 |
| --- | --- | --- |
| 普通实体/方块左击、普通右键目标交互 | 对应阶段完成后 `APPLY` | 每次物理 attempt 一枚 |
| 食物、药水、盾牌、地图等非方向性 use | `BYPASS` | 不消耗 MyGO actionId，不显示标记 |
| 弓、非激流三叉戟 | `AIM_ON_RELEASE` | 释放瞬间分配 |
| 弩 | `AIM_ON_FIRE` | 实际发射瞬间分配；多弹丸共享基础偏移 |
| 雪球、末影珍珠等即时投射物 | 阶段 9 后 `APPLY` | 一次 use 一枚 |
| 钓鱼竿抛出 | 阶段 9 后 `APPLY` | 抛出一枚；收杆 `BYPASS` |
| 激流三叉戟 | 首版 `BYPASS` | 属于玩家推进动作，不伪装成隐藏瞄准 |
| 烟花火箭推进/发射 | 首版 `BYPASS` | 等专用策略或适配器 |
| 26.2 `PIERCING_WEAPON / STAB` | 首版 `BYPASS` | 等独立 `ADAPTER`，不能复用普通左击 |
| 自动完成型方向动作、持续射线、连射 | 首版 `BYPASS` | 等显式 `AimPolicy / ADAPTER` |

默认兼容规则仍是“标准方向性原版调用链可在对应阶段 `APPLY`，非方向性
`BYPASS`，自带瞄准/散布系统的复杂物品走 `ADAPTER`”，不能仅凭物品类名猜测。

### 14.3 换手、中断与 fallback

- 活动挖掘时换手、换工具、换目标、松开攻击、超距、传送、换维度、重生或断线，
  按原版语义发送/处理 `ABORT` 并清除活动挖掘 token；下一次合法 attempt 才重采样。
- 蓄力期间换手、换物品、停止使用或被原版中断时，清除待释放身份；不生成一枚
  伪造的释放 token。只有实际进入合法释放边界才采样。
- 一次右键的实体、方块、`useOn`、普通 `Item.use` 与主副手 fallback 共用一枚
  token。隐藏射线首先命中目标但落在有效区外时，本次动作直接拒绝，不能继续
  普通 `Item.use` 或副手绕过。
- 若动作在进入 MyGO token 前已被 `AimPolicy` 判定为非方向性 `BYPASS`，则完全
  沿用原版主副手与 fallback，不显示白点/红叉。

## 15. 阶段 8 的 26.2 实现冻结（2026-08-08）

本节记录开始实现左键后的精确结论；它覆盖前文仍写成“推荐”或“待敲定”的
对应项。阶段 8 完整能力开放前，这些代码接缝仍不得被解释为玩家可用功能。

### 15.1 为什么攻击与挖掘必须成套开放

普通 `startAttack()` 在隐藏射线运行前并不知道结果是实体、方块还是 MISS。
因此客户端不能先看中心目标，再决定只启用 `PRIMARY_ATTACK` 或只启用 `MINING`。
完整接管条件冻结为：

```text
FULL
  + PRIMARY_ATTACK
  + MINING
  + ACTION_AUTHORITY_SYNC
  + 普通单目标 PrimaryActionPolicy
```

缺少任一项时，`startAttack()` 与 `continueAttack(boolean)` 整组走原版。显式
`ATTACK_RANGE` 和 `PIERCING_WEAPON / STAB` 首版整组 `BYPASS`。

### 15.2 精确客户端接缝

- 初始点击仍在 `Minecraft.startAttack()Z` 内唯一的
  `HitResult.getType()` 调用前注入。该位置已经通过 `missTime`、空目标、
  hands-busy、旁观、feature、`cannotAttackWithItem`，并位于
  `PIERCING_WEAPON` 的原版提前返回之后。
- 接管时把返回值设为 `true`，从而同时取消中心分类、vanilla attack/START 包和
  原版末尾无条件 swing，并通过 `instantAttack` 阻止同 tick 紧接的原版
  continuation。MyGO 自己只补一次本地 swing 与攻击强度重置。
- continuation 不与 Fabric `ClientPreAttackCallback` 抢 HEAD。同一方法内选择首个
  `LocalPlayer.getItemInHand(MAIN_HAND)` 调用前注入；Fabric 若已在 HEAD 取消，
  MyGO 不会再运行。到达此点时 vanilla 已处理 `!down -> missTime=0`，且已通过
  `missTime <= 0` 与 `!isUsingItem()`。
- 初始物理点击使用 `INITIAL_CLICK` phase；上一块结束、原版等待结束后由长按产生
  的新 attempt 使用 `HELD_MINING_ATTEMPT`。后者即使隐藏射线命中实体也不得执行
  `Player.attack`，否则长按会被错误变成自动攻击。
- 左右键进入同一个全局 `END_CLIENT_TICK` FIFO。只有轮到队首时才读取当前已同步
  snapshot 并 `reserve/send/commit`；这样同 tick 左右动作保持真实进入顺序，也
  继续满足阶段 7A 的输入/移动 fence。

### 15.3 方块 permit 与原版预测

自定义 Primary attempt 对方块只创建一个等待 START 的 permit，不在 receiver 内
直接调用 `handleBlockBreakAction(START)`。服务器返回隐藏 `BlockPos + face` 后，
客户端才对该目标调用一次原版 `MultiPlayerGameMode.startDestroyBlock`：

```text
MyGO Primary attempt
  -> server hidden ray
  -> BLOCK permit/result
  -> client vanilla startDestroyBlock(hidden pos, face)
  -> vanilla START packet + prediction sequence
  -> server exact permit guard
  -> vanilla ServerPlayerGameMode.handleBlockBreakAction exactly once
```

这条顺序保留客户端裂纹、音效、`BlockStatePredictionHandler` 和 Fabric 客户端/服务端
`AttackBlockCallback`。不得由自定义 receiver 先 START，再放行 raw START；那会
重置进度并让回调执行两次。

accepted START 由原方法自行 ACK。被 MyGO 拒绝的 START/STOP/ABORT 必须手工调用
`ackBlockChangesUpTo(sequence)` 并同步 packet 目标与活动目标；只 cancel 不 ACK 会让
客户端预测永久悬挂。

### 15.4 一块一枚 token 的持续生命周期

- permit 精确匹配的一枚 START 后才进入 active；重复或错目标 START 拒绝。
- active 保存原 token、目标块/面、开始时的 relative offset、sampled slope、槽位与
  `ItemStack.isSameItemSameComponents` 身份。
- 每 tick continuation 只对这个隐藏目标调用 vanilla `continueDestroyBlock`，不从
  中心目标或当前速度重新分配 token。
- offset 固定为开始时的相对 slope，但每 tick按当前 yaw/pitch 重新建立 view basis。
  隐藏射线不再首先命中同一块、换槽/工具、超距或块消失时发送/执行一次 ABORT。
- locked block 被外部同步成空气时，vanilla continuation 只会本地清
  `isDestroying`，不会自动发 STOP/ABORT；MyGO 必须显式发送 exact-active ABORT，
  防止服务端 lease 泄漏。
- vanilla STOP 后若服务端进入 delayed destroy，lease 保留到服务端确认目标为空；
  不能仅凭客户端本地 `isDestroying=false` 就立即给下一块发 token。
- 当前块真正结束后，先耗尽 vanilla `destroyDelay`，下一次合法 held attempt 才按
  当时速度分配新 token。MISS、有效区拒绝或 HELD 命中实体同样进入有界重试等待，
  禁止每 tick重抽刷中。
- 传送、换维、重生、断线和 authority discontinuity 必须先中止 active，再清
  queued/pending/permit/active/cooldown；迟到的旧 result/end/STOP/ABORT 均按
  revision、epoch 与 lease 身份拒绝。

### 15.5 服务端 raw guard 与回调边界

- `handleAttack(ServerboundAttackPacket)`：在
  `PacketUtils.ensureRunningOnSameThread` 之后拦截完整 Primary bundle 下的所有 raw
  attack；实体只能由自定义 attempt 的一次 `ServerPlayer.attack(hiddenEntity)` 执行。
- `handlePlayerAction(ServerboundPlayerActionPacket)`：同一线程 fence 后只检查
  START/STOP/ABORT。START 只放行 pending permit 的同块同面一枚；STOP/ABORT 只放行
  active 的同块，ABORT 不要求 face（原版 `stopDestroyBlock` 固定使用 DOWN）。
- 接受包经过原版 `handleBlockBreakAction`，因此服务端 Fabric AttackBlock 与 block
  break 回调仍各恰好一次。实体路径直接调用 `ServerPlayer.attack`，服务端
  `AttackEntityCallback` 仍会触发一次；客户端实体 callback 因外层取消而跳过，列为
  明确的模组兼容风险。
- raw START 返回后必须只读核对 `ServerPlayerGameMode` 的
  `isDestroyingBlock/destroyPos/hasDelayedDestroy/delayedDestroyPos`，以区分 active、
  瞬挖、callback 拒绝和 delayed finish；不能仅凭“目标还是不是空气”猜测状态。

## 16. Stage 9B exact原版弓实现冻结（2026-08-11）

本节覆盖第3.3、9、11～13节仍写成“推荐/待敲定”的**精确原版`BowItem`松开释放**部分；其他投射物与持续使用路径不因此开放。本节只记录合并源码候选，最终自动验证、JAR、SHA-256、提交、安装和实机证据仍按各自层级另记。

### 16.1 策略与协议边界

- 接管集合严格限定为exact原版`BowItem`；弩、三叉戟、雪球、末影珍珠、食物、模组弓及其他持续/即时使用物品整次`BYPASS`。
- 协议冻结为major`1` / minor`2`。Stage9 gameplay required集合必须包含`RELEASE_USE`，缺位旧端点不得静默进入`FULL`；`PROJECTILE_USE`继续不广告。
- `COUNTER_STOP_SOUND`可由同一候选同时广告，但只属于optional capability，绝不能放宽或替代`RELEASE_USE`的required门禁。Stage11外观配置不进入服务器capability协商。
- release attempt/result payload必须在receiver之前完成全局注册；release复用Stage8左右键既有的全局actionId、同一`END_CLIENT_TICK` FIFO、authority identity与exact replay语义，不能另建一条可重排的计数器。

### 16.2 客户端唯一release事务

26.2精确注入点冻结为`MultiPlayerGameMode.releaseUsingItem(Player)`中的：

```text
ensureHasSentCarriedItem()
  -> MyGO exact BowItem classification / enqueue
  -> 原版 ClientPacketListener.send(RELEASE_USE_ITEM)   [接管时抑制]
  -> 原版本地 player.releaseUsingItem()                [MyGO只调用一次]
```

- 只有`FULL + RELEASE_USE + ACTION_AUTHORITY_SYNC`、authority ready且当前真实使用exact原版弓时进入MyGO；其他情况不做部分接管，完整走原版。
- 进入时捕获release点击yaw/pitch，随后在共享FIFO轮到队首时读取最新服务器快照；队首必须重验仍为同一hand、同一`ItemStack`对象身份且物品/组件未改变，再执行`reserve -> remember -> send -> local release -> commit`。这样保留阶段7A/8的移动fence与左右动作物理顺序，也避免把排队期间变化后的物品误释放。
- send返回前失败可exact forget/cancel reservation；send返回后不得复用已上网的actionId，后续本地不变量失败必须使当前authority进入unsynced。
- 接管方法取消原版raw发送时**不能立即**调用本地`player.releaseUsingItem()`。只有共享FIFO中的自定义attempt `send`成功返回后，才能对已重验的同一使用动作调用一次本地release；若最新服务器快照暂缺或send前校验失败，则保留拉弓状态，让原版按键释放入口在下一客户端tick重新进入事务。不得双释放，也不得跳过前面的槽位同步。

### 16.3 服务端权威释放与raw guard

- receiver先校验`FULL`、`RELEASE_USE + ACTION_AUTHORITY_SYNC`、play channel、revision/epoch与全局action sequence；replay只回缓存，绝不再次执行原版释放。
- fresh attempt不信任客户端手、物品、蓄力、弹药或隐藏方向。服务端必须从`ServerPlayer`当前状态取得真实使用手/stack/charge/ammo，并再次确认exact原版弓。
- 动作时刻accuracy结合服务器已接受yaw/pitch生成隐藏offset；随后只在`try (AimActionContext.Scope ...)`内调用一次`player.releaseUsingItem()`。异常也必须关闭context、停止残留use状态并缓存一次`INTERNAL_ERROR`。
- `ServerGamePacketListenerImpl.handlePlayerAction(RELEASE_USE_ITEM)`的raw guard必须位于`PacketUtils.ensureRunningOnSameThread`之后。完整协商且当前exact原版弓受支持时抑制raw release；非弓或未接管连接完整放行，不能把BYPASS物品卡死。

### 16.4 投射物方向与marker语义

- common hook只修改`Projectile.shoot(DDDFF)`进入原版uncertainty前的方向参数0～2；power/uncertainty参数3～4保持原值。
- 只有当前栈顶context owner与`projectile.getOwner()`对象身份相同才应用同一次刚体旋转。每枚弹丸保留原始速度与多箭夹角；不能把多箭替换成同一向量。
- `AimActionContext`在scope内统计匹配owner的标准shoot调用。只有`projectileCount > 0`结算`FIRED`；此时客户端显示一次MyGO基础隐藏**初始发射方向**白点，多箭仍只有一个点。
- 低蓄力、无箭或原版未生成投射物时`projectileCount == 0`并结算`NOT_FIRED`，不显示白点或红叉。authority/state/internal拒绝同样不画误导marker，只保留结构化结果。
- 异步生成、直接设置速度、提前缓存视线、shoot后才设置owner或自定义弹道链不会被此hook自动兼容，继续走`BYPASS / ADAPTER`边界。

### 16.5 当前证据与后续门槛

- 源码候选已形成上述事务、raw guard、方向hook和marker语义；Stage7A普通右键与Stage8左键/挖掘仍须作为合并回归门禁。
- 最终自动验证：`gradlew clean build --no-daemon --console=plain`成功；83个套件、456/456项通过，`compileJava`与`compileClientJava`成功。
- 最终非sources JAR为`581,496`字节，SHA-256 `BD41EA167B89F55F39139DC70EADF91484773D0651AE906350F1A2B683F64A84`，嵌套JAR为0。
- 实现与统一生命周期源码基线为`9750561`；包含最终候选文档的公开提交为`28ffb66d00378e48122d5d533d2dc51d3b0e9ede`，已推送到`main`，对应GitHub Actions `build`运行`31513129105`成功。
- 首轮测试实例安装已完成：构建与安装SHA-256均为`BD41EA167B89F55F39139DC70EADF91484773D0651AE906350F1A2B683F64A84`，活动MyGO JAR为1个，上一Stage8E版已归档；Codex没有启动游戏。该条只记录安装当时“尚未实机”，后续玩家失败结论以下列新增证据为准。
- 首轮玩家结果：CS准心/菜单、急停提示音、左右键与挖掘简测正常；exact原版弓静止/移动均无法出箭，因此Stage9B验收失败，不能把其他通过项写成整批通过。
- 旧`latest.log`只确认`FULL revision=1 caps=0x7ef`且没有release异常；因F3关闭，没有`MYGO_RELEASE SENT/RESULT`，不能据此定位客户端发送、服务端结算或结果回传中的具体失败层。
- 上述客户端事务已由修复源码提交`a6c3fa8cf157bded178d699bc0f68e7876812bc8`更新；release相关11套件/61项、全量83套件/460项、`compileJava`/`compileClientJava`均通过，独立复审READY。修复JAR为`584,251`字节、SHA-256 `CBBB060FBF163F55AD37CF4A7DABACBC8C8ACCA9DF61861C071163117538D9B9`，安装哈希一致且活动MyGO JAR为1个；旧故障包归档到`../旧版/2026-08-12--Stage9B首轮弓无法出箭版-BD41EA16/`。该包安装时尚未执行三箭复验，后续失败证据见下列新增条目。
- 2026-08-17三箭复验仍全部无法出箭；日志中`action=0..8`九次release均被服务端接受并连续推进，却全部为`INTERNAL_ERROR`、`projectiles=0`。这排除了客户端未发、capability、action sequence和前置状态拒绝，把故障收窄到服务端真实release同步事务内部。
- 历史诊断候选只增加`STATE_CHECK / AIM_RESOLUTION / CONTEXT_OPEN / VANILLA_RELEASE / SCOPE_COUNT / SCOPE_CLOSE / RESULT_BUILD`阶段与完整异常堆栈；其`VANILLA_RELEASE`堆栈确认`ProjectileDirectionHook`作为普通helper位于`mygo.mixins.json`定义包并触发`IllegalClassLoadError`。原`6A533493...603041`JAR已归档。
- Task 1最小修复删除`ProjectileDirectionHook`，`ProjectileMixin`改为直接调用公开`AimActionContext.rotateProjectileDirection(...)`；`Args 0..2`映射、owner/计数、协议、payload、capability、authority、缓存、replay、随机化与BYPASS均未变。`MixinPackageIsolationTest`的RED明确命名该helper，GREEN从配置允许集合递归拒绝定义包及其子包中额外顶层、内部或普通类。递归子包硬化提交`014f7d7`的scoped re-review确认两项发现均已修复且无新破坏。
- 2026-08-17当时的修复候选最终全量构建为83套件/461项、`0 failures / 0 errors / 0 skipped`，`compileJava`与`compileClientJava`均执行；新增测试只改变测试证据，重建玩法JAR保持字节级不变，仍为唯一non-sources `586,096`字节JAR、SHA-256 `82C147FEAE06236D56F29BCC3AA8301EC3F73E1C5197504831B4015BCC4F9CEF`，328条目、0嵌套JAR、common客户端引用为0。旧诊断包已先归档，当时安装路径的大小/哈希与构建一致，活动MyGO JAR为1个；Codex没有启动游戏。
- 当时授权的一箭测试后来已经完成并产生玩家可见/日志证据；当前操作入口已由第17节与`TESTING_GUIDE.md`的combined批次取代。

## 17. Stage 9C-1 exact原版三叉戟普通投掷冻结（2026-08-18）

本节覆盖第16节末尾的旧“唯一一箭”操作状态，但不改写其历史失败、诊断与修复证据。包隔离修复后，玩家已看见箭并确认移动、低蓄力、无箭正常；日志有`FIRED`，移动释放含非零hidden offset。弓自带使用减速仍按释放瞬间真实速度决定精度，用户接受该设计，不补偿。完整弓有序回归和专服仍未完成。

### 17.1 26.2 exact原版调用链与接管范围

普通三叉戟原版链冻结为：

```text
TridentItem.releaseUsing(...)
  -> Projectile.spawnProjectileFromRotation(...)
  -> projectile.shootFromRotation(...)
  -> Projectile.shoot(DDDFF)
```

- `ReleaseUseItemClassifier`由client policy、server raw guard和custom receiver共同使用。只有`isUsingItem()`且runtime class严格等于原版`TridentItem.class`、同时`EnchantmentHelper.has(..., TRIDENT_SPIN_ATTACK_STRENGTH)`为false时返回`TRIDENT_THROW`。
- 任意spin-attack effect（含Riptide/激流）、`TridentItem`子类、非使用状态都返回`BYPASS`。分类只检查effect存在性，不读取或消费spin strength/RNG。
- 协议为major`1` / minor`3`，`TRIDENT_RELEASE`固定bit 11并同时加入广告与required bundle。`COUNTER_STOP_SOUND`仍optional，`PROJECTILE_USE`仍关闭；缺三叉戟位的gameplay-enabled旧端点不能静默进入`FULL`。

### 17.2 唯一release事务与服务端执行

- exact普通三叉戟复用Stage9B的共享`END_CLIENT_TICK` FIFO、全局actionId、authority identity、同hand/同一`ItemStack`对象身份及组件重验，以及`reserve -> remember -> send -> local release -> commit`顺序。send前失败cancel/forget；send后失败使authority失效，不能复用actionId。
- raw `RELEASE_USE_ITEM`只有在完整协商且当前分类为受支持release时抑制；BYPASS物品完整放行。服务端fresh attempt再次从真实玩家状态分类，只在owner-scoped`AimActionContext`中调用一次原版`releaseUsingItem()`；replay只回缓存，异常清use/context并缓存终态。
- 公共投射物Mixin和Stage9B不变：只旋转`Projectile.shoot(DDDFF)`进入vanilla uncertainty之前的方向参数0～2，只有context owner与projectile owner对象身份相同才应用。power、uncertainty、投射物构造、蓄力阈值、耐久、附魔、统计、声音和其他原版side effects保持原链。
- `projectileCount > 0`才结算`FIRED`并显示一个基础初始方向marker；低于10 tick的普通三叉戟不生成投射物时为`NOT_FIRED / projectileCount=0`且不画marker。Riptide/spin与子类BYPASS不得生成MyGO release marker。

### 17.3 自动/安装证据与玩家边界

- 最终代码HEAD为`e2a0db2d7d09ac667d59d2cdb14999b5e093080b`；整树review finding已经修复。fresh clean build为89 suites / 503 tests / 0 failure/error/skip，`compileJava`和`compileClientJava`实际执行，`MixinPackageIsolationTest` 2/2。
- 唯一playable JAR为610,256字节、SHA-256 `DAB6E6FAB84E0FF862A13329560D9D3D9A3132403E3C835B5F06BAD72CEDE2F8`、344条目、0 nested，common-client refs为0。旧`82C147FE...C4F9CEF`包已于2026-08-18归档；combined JAR的build/installed大小和hash一致，活动MyGO JAR为1，Codex未启动游戏。
- 生存静止/移动、低蓄力、临界损坏、创造、Loyalty、Riptide有效/无效环境、marker、鼠标可见反馈、replay/断线和专服仍必须按`TESTING_GUIDE.md`玩家验收；自动测试和安装不能替代。
