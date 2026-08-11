# Stage 9B 原版弓释放竖切设计

## 目标与边界

本阶段只接管 Minecraft 26.2 原版 `BowItem` 的松开释放，不提前覆盖弩、三叉戟、雪球、末影珍珠、食物、模组弓或持续使用物品。`RELEASE_USE` 从 `BYPASS` 切换为受服务器权威保护的 `APPLY`；`PROJECTILE_USE` 继续不广告。

本阶段不启动 Minecraft。自动测试、静态编译和构建只能形成待玩家验收的候选。

## 玩家可见语义

- 玩家松开原版弓时，以释放瞬间的服务器权威速度和输入决定一次隐藏偏移。
- 玩家镜头、真实 yaw/pitch 和原版弓的蓄力、箭速、uncertainty、附魔、多箭角差不被 MyGO 改写。
- 一次释放只分配一枚全局 `actionId`；同次释放的全部弹丸共享一个刚体旋转。
- 只有服务器实际观察到至少一枚匹配 owner 的投射物进入标准 `Projectile.shoot` 链时，客户端显示一次白点。
- 白点表示 MyGO 基础隐藏初始方向，不是落点；多箭仍只显示一个白点。
- 低蓄力、无箭或原版没有生成弹丸时不显示白点或红叉。
- authority、序列、状态和内部错误只写结构化日志，不画误导性的点击标记。

## Wire 与能力

- 协议升级到 major `1` / minor `2`。
- 新增并原子要求 `ActionCapability.RELEASE_USE`；`COUNTER_STOP_SOUND` 可同时广告但不是原版弓完整模式的硬要求。
- 当前客户端连接 gameplay-enabled 的旧服务端时，若缺少新的 Stage 9 required 能力束，握手必须拒绝；当前服务端也拒绝缺少 `RELEASE_USE` 的旧客户端。
- 新 payload：
  - `ReleaseUseAttemptC2S(sessionSeed, actionId, moveSeq, configRevision, authorityEpoch, clickYaw, clickPitch)`；不信任客户端手、物品、蓄力或目标。
  - `ReleaseUseResultS2C(actionId, moveSeq, configRevision, authorityEpoch, outcome, replayed, expectedNextActionId, projectileCount, sampledSlope, offsetX, offsetY, directionX, directionY, directionZ)`。
- `ReleaseUseOutcome` 固定为 `FIRED / NOT_FIRED / REJECTED_ACTION / REJECTED_STATE / INTERNAL_ERROR`。前两项携带合法单位隐藏方向；后三项必须使用空 aim body。
- `projectileCount` 仅 `FIRED` 可为正；`NOT_FIRED` 必须为零。

## 客户端事务

1. `MultiPlayerGameMode.releaseUsingItem(Player)` 在 `ensureHasSentCarriedItem()` 已完成、发送原版 `RELEASE_USE_ITEM` 之前进入 MyGO Mixin。
2. 只有 `FULL + RELEASE_USE + ACTION_AUTHORITY_SYNC`、authority ready、当前确实在使用精确原版 `BowItem` 时接管；其他物品整次原版 `BYPASS`。
3. 接管时把点击 yaw/pitch 捕获到共享 `END_CLIENT_TICK` FIFO。flush 时才读取最新服务器快照、reserve `ActionKind.RELEASE_USE`、remember、send、commit。
4. 客户端在取消 vanilla 方法前只调用一次本地 `player.releaseUsingItem()`，结束本地使用状态；不得发送原版 raw release。
5. send 返回前失败可以 exact forget/cancel reservation；send 返回后任何不变量失败必须将当前 authority 标为 unsynced，不能复用已上网的 actionId。
6. result 只精确消费匹配 pending；重放不会重复 marker。authority/session boundary 清 FIFO、pending 和 release 状态。

## 服务端事务

1. receiver 先校验连接模式、`RELEASE_USE + ACTION_AUTHORITY_SYNC`、play channel 和全局 action sequence。
2. replay 只返回缓存，不再调用原版释放。
3. fresh attempt 必须验证玩家正在使用精确原版 `BowItem`；真实使用手、ItemStack、蓄力和弹药全部从服务端玩家状态取得。
4. 使用当前服务器已接受 yaw/pitch 与动作时刻 accuracy 生成 `ResolvedAimOffset`，不采信请求中的隐藏方向。
5. 在 `try (AimActionContext.Scope scope = AimActionContext.open(player, offset, view))` 内只调用一次 `player.releaseUsingItem()`。
6. `AimActionContext` 对匹配 owner 的标准投射物旋转调用计数；scope 关闭前读取计数。大于零结算 `FIRED`，否则 `NOT_FIRED`。
7. 异常路径总能关闭 context、停止残留 use 状态、缓存一次 `INTERNAL_ERROR`，不得因重放再次扣箭或生成弹丸。
8. 已协商且当前原版弓受支持时，服务端在 `ensureRunningOnSameThread` 后抑制 raw `RELEASE_USE_ITEM`；其他物品完整放行。

## 投射物 Hook

- common Mixin 只修改 `Projectile.shoot(DDDFF)` 在 uncertainty 生效前使用的基础方向参数。
- 只有 `AimActionContext` 当前栈顶 owner 与 `projectile.getOwner()` 对象身份相同才旋转。
- 只旋转方向 `x/y/z`，不得改 power 或 uncertainty。
- 每枚弹丸保留自己的原始角差；不是把所有弹丸替换为相同向量。
- 没有 context、owner 不匹配、异步或非标准生成路径原样返回。

## 自动验收

- payload codec、非法 shape、wire id、minor/capability 双向门禁。
- 客户端 reserve/send/commit、失败回滚、send 后 authority 失效、replay/旧 epoch、boundary 清理。
- 服务端 fresh/replay/gap/state reject、低蓄力、无箭、单箭、多箭、原版释放只执行一次。
- context 计数、owner 不匹配、异常清理、方向长度/夹角/power/uncertainty 保持。
- raw release 防绕过与非弓 `BYPASS`。
- 原有左右键、挖掘、authority 与配置测试全量回归。

