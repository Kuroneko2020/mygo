# Stage 9C-1 原版三叉戟普通投掷设计

## 结论与证据边界

Stage 9C-1 只把 Minecraft 26.2 的精确原版 `TridentItem` 普通投掷接入现有服务器权威 `RELEASE_USE` 事务。它复用 Stage 9B 已有的全局动作 FIFO、`actionId`、释放 payload、服务端 accuracy 解析、`AimActionContext` 和 `ProjectileMixin`，不新增第二套投射物协议或方向算法。

本阶段明确区分两条原版三叉戟路径：

- 非激流普通投掷：`APPLY`，释放瞬间按服务器权威速度生成一次隐藏偏移；
- 激流：完整 `BYPASS`，由原版 raw `RELEASE_USE_ITEM` 处理玩家推进、环境判断和失败条件，MyGO 不打开隐藏瞄准上下文。

弓蓄力和三叉戟蓄力造成的原版移动减速都按真实速度参与精度计算，不额外补偿。本阶段不接弩、雪球、末影珍珠、投掷药水、模组三叉戟、`TridentItem` 子类或任何 `PROJECTILE_USE` 动作。

本文件只冻结实现边界。文档完成不代表代码、构建、安装或实机验收完成；Codex 不启动 Minecraft。

## 玩家可见语义

- 玩家松开普通原版三叉戟时，以释放瞬间的服务器权威速度、输入、yaw 和 pitch 决定一次隐藏初始方向。
- 玩家镜头和真实 yaw/pitch 不被拖动；三叉戟的伤害、速度、原版 uncertainty、耐久、消耗、音效、统计、创造模式规则和附魔行为不由 MyGO 重写。
- 一次普通投掷只分配一枚全局 `actionId`，只执行一次客户端本地释放和一次服务端原版释放。
- 服务端只有在 `AimActionContext` 内观察到至少一枚 owner 匹配的投射物进入标准 `Projectile.shoot(DDDFF)` 链时，才结算 `FIRED`。
- `FIRED` 在客户端只显示一次基础隐藏初始方向白点。白点不是命中点或落点；即使以后原版链产生多枚投射物，同一动作也只显示一个白点。
- 蓄力不足、三叉戟下一次损伤会损坏、原版拒绝生成实体或 hook 未观察到匹配投射物时，结算 `NOT_FIRED`，不显示白点或红叉。
- 激流三叉戟不分配 MyGO 动作、不随机、不显示动作标记；水中、雨中、乘客限制和原版推进方向均保持原版。
- authority、sequence、状态或内部错误只产生结构化日志，不生成容易误导为一次有效投掷的标记。

## 精确支持矩阵

### 内部分类

实现使用一个客户端与服务端共享的非 wire 分类结果：

```text
BOW
TRIDENT_THROW
BYPASS
```

分类必须依据动作当刻的真实 `ItemStack`、使用者和运行时物品类，而不是注册表 id 字符串或客户端声明：

| 使用中物品 | 条件 | 分类 | 行为 |
|---|---|---|---|
| 精确 `BowItem.class` | 正在使用 | `BOW` | 保持 Stage 9B 行为 |
| 精确 `TridentItem.class` | 不含 `TRIDENT_SPIN_ATTACK_STRENGTH` effect | `TRIDENT_THROW` | Stage 9C-1 接管 |
| 精确 `TridentItem.class` | 含任意 `TRIDENT_SPIN_ATTACK_STRENGTH` effect | `BYPASS` | 激流及自定义 spin effect 保守走原版 |
| `TridentItem` 子类或模组自定义投掷物 | 任意 | `BYPASS` | 完整原版/模组路径 |
| 弩、食物、盾、雪球、珍珠等 | 任意 | `BYPASS` | 不进入本阶段 |

分类不得调用 26.2 的 `EnchantmentHelper.getTridentSpinAttackStrength(stack, livingEntity)`：该方法会读取并推进实体随机源，而原版 `TridentItem.releaseUsing` 随后还会再次求值，提前调用会改变原版随机序列，也可能在数据包自定义数值效果下得到不同分支。MyGO 改用无副作用的 `EnchantmentHelper.has(stack, EnchantmentEffectComponents.TRIDENT_SPIN_ATTACK_STRENGTH)` 做保守门禁；只要栈上存在任意 spin effect 就完整 `BYPASS`。极端“存在 effect 但原版本次算出 0”的数据包物品也保守走原版，这是有意的兼容取舍。MyGO 不自行复刻“水中或雨中”“是否乘客”等后续条件。

客户端和服务端必须调用同一分类函数，避免一端把激流当普通投掷、另一端抑制 raw release。服务端仍是最终权威：客户端 payload 不新增或信任 item kind、使用手、附魔、蓄力、耐久或环境字段。

## 协议与能力

### 版本和 capability

- 协议从 major `1` / minor `2` 升级为 major `1` / minor `3`。
- 新增独立 capability `TRIDENT_RELEASE`，固定使用 bit `11`；已有位不得重排。
- `TRIDENT_RELEASE` 是 `RELEASE_USE` 的附加细分能力，不替代 `RELEASE_USE`。
- 普通三叉戟接管同时要求 `RELEASE_USE + TRIDENT_RELEASE + ACTION_AUTHORITY_SYNC`。
- 新 Stage 9C advertised 集合为当前 Stage 10 advertised 集合追加 `TRIDENT_RELEASE`；required 集合为当前 Stage 9 required 集合追加 `TRIDENT_RELEASE`。`COUNTER_STOP_SOUND` 继续是 optional，不进入 required。
- gameplay-enabled 的新客户端与新服务端都原子要求新 required 集合。缺少 `TRIDENT_RELEASE` 的旧端点不能静默协商为当前 `FULL`。
- `PROJECTILE_USE` 继续不广告，也不能借三叉戟支持被间接开放。

### Wire 复用

Stage 9C-1 不改变以下 payload shape、type id 或 outcome：

- `ReleaseUseAttemptC2S`
- `ReleaseUseResultS2C`
- `ReleaseUseOutcome.FIRED / NOT_FIRED / REJECTED_ACTION / REJECTED_STATE / INTERNAL_ERROR`

普通弓和普通三叉戟继续共用 `ActionKind.RELEASE_USE` 和同一全局单调 `actionId`。服务端从当前真实使用状态重新分类物品，因此 attempt 不携带新的“弓/三叉戟”提示字段；result 通过精确 pending tuple 消费，也不需要物品种类字段。

`FIRED` 仍要求 `projectileCount > 0`；`NOT_FIRED` 仍要求 `projectileCount == 0`。三种技术失败使用空 aim body，不能伪造方向或 marker。

## 客户端事务

1. 继续在 `MultiPlayerGameMode.releaseUsingItem(Player)` 完成 carried-slot sync、发送原版 `RELEASE_USE_ITEM` 之前进入现有 release Mixin。
2. 客户端先用共享物品分类器取得 `BOW / TRIDENT_THROW / BYPASS`，再检查该分类需要的 capability。
3. 只有 `FULL`、authority ready、play channel 可发送、具备 `ACTION_AUTHORITY_SYNC`，且具备当前分类所需 capability 时才接管。激流、非精确类、`VISUAL_ONLY`、`DISABLED` 或能力不足都整次返回原版。
4. `TRIDENT_THROW` 与弓共用 `END_CLIENT_TICK` FIFO：捕获点击 yaw/pitch 和使用中 `ItemStack` 指纹，flush 时读取最新服务器精度快照，reserve 一枚 `ActionKind.RELEASE_USE` token，remember、send、local release、commit。
5. 指纹继续要求相同使用手、同一 `ItemStack` 对象身份和相同组件。排队期间换手、换槽、附魔或耐久组件变化不能把旧释放套到新物品。
6. 客户端只有在自定义 send 成功返回后调用一次 `player.releaseUsingItem()`，结束本地使用动画；接管路径不得再发送 raw `RELEASE_USE_ITEM`。
7. send 返回前失败可 exact forget/cancel；send 返回后失败必须使当前 action authority unsynced，不能复用已经上网的 actionId。
8. 结果仍由现有 `ClientReleaseUseState` 精确匹配 pending tuple；replay 不能重复 marker。authority/session boundary 清空 FIFO、pending、release state 和相关 marker。

客户端本地普通三叉戟释放不能自行生成权威 `ThrownTrident`、扣耐久或消费物品；这些副作用只来自服务端的一次原版释放。

## 服务端事务

### 路由与 raw guard

1. receiver 继续校验 `FULL`、play channel、`ACTION_AUTHORITY_SYNC`、基础 `RELEASE_USE` 和全局 action sequence。
2. 服务端根据当前真实使用栈重新分类：
   - `BOW` 要求 `RELEASE_USE`；
   - `TRIDENT_THROW` 额外要求 `TRIDENT_RELEASE`；
   - `BYPASS` 不能被自定义 attempt 执行。
3. raw `RELEASE_USE_ITEM` guard 位于 `PacketUtils.ensureRunningOnSameThread` 之后，只抑制已完整协商且当前真实分类受支持的 `BOW` 或 `TRIDENT_THROW`。
4. 激流、非精确类、能力不足和非 `RELEASE_USE_ITEM` 动作一律不抑制 raw 包。
5. 客户端若发送自定义 attempt，而服务端动作当刻观察到激流、非精确物品或缺少分类 capability，fresh action 结算 `REJECTED_STATE` 或 `REJECTED_ACTION`，绝不能在隐藏上下文内调用激流推进。

### Fresh、replay 与执行

1. replay 只返回 `ServerReleaseUseSession` 缓存结果，不重复 release、扣耐久、消费三叉戟、生成实体、播音效或计数 marker。
2. fresh attempt 通过全局 action admission 后，从服务端玩家取得真实使用手、`ItemStack`、蓄力时长、耐久、附魔、模式和环境；客户端字段只提供事务身份与捕获视角，不能授权投掷。
3. 对合法 `TRIDENT_THROW`，用动作时刻服务器 movement sample、服务器已接受 yaw/pitch 和 `rightClickRandomizationEnabled` 解析一次 `ResolvedAimOffset`。
4. 在 `try (AimActionContext.Scope scope = AimActionContext.open(player, offset, authoritativeView))` 内只调用一次 `player.releaseUsingItem()`。
5. 原版 `TridentItem.releaseUsing` 自行判断至少 10 tick 蓄力、`nextDamageWillBreak`、服务端实体生成和所有物品副作用；MyGO 不先行复刻这些判定来决定是否扣费或发射。
6. scope 关闭前读取 `projectileRotationCount()`：正数构造 `FIRED`，零构造 `NOT_FIRED`。无论结果是哪一种，合法 resolved result 都携带同一服务器解析方向；客户端仅对 `FIRED` 画点。
7. runtime 异常时总能关闭 context，尽力停止残留 use state，缓存一次 `INTERNAL_ERROR`。缓存之后的同 action replay 只能返回该结果。
8. sequence gap、旧 epoch、旧 revision、过期快照或 authority 不一致继续使用现有 release 事务的拒绝和重同步规则，不为三叉戟开例外。

## 原版物品与实体语义保留

26.2 的普通三叉戟链为：

```text
ServerPlayer.releaseUsingItem()
  -> TridentItem.releaseUsing(...)
  -> ItemStack.hurtWithoutBreaking(1, player)
  -> ItemStack.consumeAndReturn(1, player)
  -> new ThrownTrident(level, player, consumedStack)
  -> Projectile.spawnProjectileFromRotation(...)
  -> Projectile.shootFromRotation(...)
  -> Projectile.shoot(DDDFF)
```

Stage 9C-1 只在最后一项进入现有 `ProjectileMixin` 时旋转基础方向：

- 不自己构造或替换 `ThrownTrident`；
- 不改投掷 power `2.5F` 或 uncertainty `1.0F`；
- 不改原版最短蓄力 `10 tick`；
- 不改 `hurtWithoutBreaking`，因此耐久、耐久附魔和破损门槛保持原版；
- 不改 `consumeAndReturn`、创造无限材料或 `CREATIVE_ONLY` pickup；
- 不改忠诚、引雷、穿刺、附魔光效、投掷音效、统计或返回 owner；
- 不改 `ThrownTrident` 构造时写入的 player owner 和所携带的原始物品组件。

`AimActionContext` 仍使用 owner 对象身份 `==`。普通原版 `ThrownTrident` 在调用 `shoot` 前已经以当前 `ServerPlayer` 为 owner，因此会匹配；owner 缺失、不匹配、跨线程或未进入标准 `Projectile.shoot` 的生成路径保持原方向且不增加 `projectileCount`。

## 投射物旋转与 FIRED marker

- 继续使用 common `ProjectileMixin` 对 `Projectile.shoot(DDDFF)` 调用 `getMovementToShoot` 前的 `x/y/z` 做一次刚体旋转。
- 不增加三叉戟专用 Mixin，不修改实体后续 tick、碰撞、忠诚返回或落点。
- 一次普通原版投掷预计只旋转一枚 `ThrownTrident`，所以正常 `FIRED` 的 `projectileCount == 1`。
- `projectileCount > 1` 仍是合法 wire 形状，以保留 release 事务的一般性；客户端仍只画一个基础方向白点。
- 白点使用服务端 result 的 `offsetX/offsetY`，表示 uncertainty 之前的 MyGO 基础隐藏方向；它不承诺最终三叉戟落点。
- result replay、错误结果、`NOT_FIRED`、激流和 `BYPASS` 都不新增标记。

## 失败与降级矩阵

| 场景 | 客户端 | 服务端 | 玩家可见结果 |
|---|---|---|---|
| 普通精确原版三叉戟，能力完整 | 发送一枚自定义 release，取消 raw | context 内执行一次原版 release | 发射时随机并显示一次白点 |
| 蓄力不足 10 tick | 同上 | 原版不生成实体，`NOT_FIRED` | 不投掷、不画点 |
| 下一次损伤会损坏 | 同上 | 原版拒绝，`NOT_FIRED` | 不投掷、不扣错耐久、不画点 |
| 激流三叉戟 | 完整原版 `BYPASS` | raw guard 放行 | 原版推进或原版失败，无 MyGO 标记 |
| `TridentItem` 子类/模组物品 | 完整 `BYPASS` | raw guard 放行 | 模组原行为 |
| 缺 `TRIDENT_RELEASE` | 不接管 | 不抑制 raw；新 required 握手应拒绝 `FULL` | 不能形成半接管 |
| send 前失去 authority/快照 | 不发送，不消费 reservation | 无事务 | 不伪造中心投掷 |
| send 后本地异常 | authority 失效 | 已发送事务只能按 actionId 结算 | 不复用 actionId |
| 服务端物品/附魔与客户端排队状态不一致 | 旧指纹不发或服务端拒绝 | 不执行错误分类 | 无随机推进或错误投掷 |
| owner 不匹配或 hook 未命中 | 不特殊处理 | 计数为零，`NOT_FIRED`，写诊断日志 | 不画虚假白点 |
| vanilla release 抛异常 | 等待 terminal result | 清 context/use state，缓存 `INTERNAL_ERROR` | 无重复副作用，无标记 |
| replay | 不重复消费 accepted result | 只回缓存 | 不重复投掷、扣费或画点 |
| authority/session boundary | 清 FIFO/pending/marker | 清 release session/cache | 旧动作不能跨边界复活 |

## 自动测试矩阵

### 协议和能力

- `TRIDENT_RELEASE` 固定为 bit `11`，与既有 capability 无冲突；未知未来位仍能安全交集。
- `PROTOCOL_MINOR == 3`；Stage 9C advertised/required 集合正确，`COUNTER_STOP_SOUND` 保持 optional，`PROJECTILE_USE` 仍关闭。
- 新旧 minor envelope 仍由 capability 决定；缺 `TRIDENT_RELEASE` 的 gameplay-enabled 旧端点双向拒绝当前 `FULL`。
- 现有 release payload codec、非法 shape、wire id 和 replay 形状保持字节契约不变。

### 共享分类与客户端

- 精确 `BowItem` 仍分类 `BOW`；精确普通 `TridentItem` 分类 `TRIDENT_THROW`。
- 任意 spin effect、`TridentItem` 子类、其他物品、未使用状态和 spectator 均不能进入三叉戟接管；分类测试必须证明不会读取或推进实体随机源。
- `TRIDENT_THROW` 分别覆盖模式、authority、`RELEASE_USE`、`TRIDENT_RELEASE`、`ACTION_AUTHORITY_SYNC` 和 play channel 门禁。
- 客户端三叉戟路径覆盖 enqueue、FIFO 顺序、reserve/send/local-release/commit 恰好一次、send 前回滚、send 后 authority 失效和 boundary 清理。
- 覆盖相同手与 `ItemStack` 对象身份、组件稳定、换槽/换手/组件变化失配；弓既有路径不得回归。

### 服务端与原版链

- fresh 普通三叉戟：只调用一次 vanilla release，匹配 owner 的一次旋转得到 `FIRED/projectileCount=1`。
- 蓄力不足、破损门槛和 vanilla 无实体路径：`NOT_FIRED/projectileCount=0`，没有 marker。
- 激流、非精确类、未使用和缺 capability：拒绝自定义执行，release 调用次数为零。
- raw guard：普通精确三叉戟在完整能力下抑制；激流、非精确类、未协商、非 release action 完整放行。
- replay、gap、旧 revision/epoch、state reject 和 exception cleanup 不重复 release 或副作用。
- right-click randomization 关闭时普通投掷仍走权威事务但 offset 为零；总模式 fallback 保持原版。
- `AimActionContext` owner 匹配/不匹配、旋转计数、方向长度、power、uncertainty 和异常清理继续回归。

### 全量门禁

- 全量 JUnit 0 failures/errors/skipped；单独重新执行新增测试，不能只依赖 up-to-date。
- `compileJava` 与 `compileClientJava` 实际执行成功。
- `clean build` 成功，JAR 无嵌套依赖，common 源没有客户端引用。
- Mixin 包递归扫描继续保证没有 helper 类重新进入任何 Mixin 定义包。
- 原有左右键、攻击、挖掘、弓 release、急停音、CS 准心和菜单测试全部回归。
- 自动测试和构建只形成候选，不等于玩家或专服验收。

## 玩家实机验收

构建并经用户明确授权安装后，测试顺序至少覆盖：

1. 生存模式、无激流精确原版三叉戟，静止蓄力超过 10 tick 后松开：只投出一把，耐久/物品消耗和白点正常。
2. 同一三叉戟移动蓄力释放：按释放瞬间真实速度计算；蓄力减速不补偿，足够低速时允许精准。
3. 蓄力不足 10 tick：不投出、不扣错耐久、不画白点。
4. 耐久已到“下一次损伤会损坏”：保持原版拒绝，不生成实体或 marker。
5. 创造模式：物品保留、投掷实体和 pickup 规则与原版一致。
6. 忠诚附魔普通投掷：偏移只影响初始方向，返回 owner 和物品组件正常。
7. 激流三叉戟在水中或雨中：推进方向、强度、音效和限制完整原版，无白点；不满足原版条件时也按原版失败。
8. 简短弓回归：静止、移动、低蓄力和无箭保持 Stage 9B 已有行为。
9. F3 日志对账普通三叉戟 `SENT -> RESULT(FIRED)`、`projectileCount=1` 和非零移动 offset；低蓄力为 `NOT_FIRED/projectileCount=0`。

单人集成服务器通过不能外推到专服。专服、客户端单独连接、网络重放/断线边界和至少一个模组 `TridentItem` 子类的 `BYPASS` 仍需分别验收。

## 明确不在 Stage 9C-1 内

- 不实现弩装填/发射事务。
- 不实现雪球、鸡蛋、珍珠、药水等即时 `PROJECTILE_USE`。
- 不随机激流推进方向，也不为激流播放 MyGO 急停成功提示。
- 不补偿使用物品造成的原版移动减速。
- 不接管模组三叉戟或把“看起来像三叉戟”的注册物品纳入 exact policy。
- 不新增命中预测、落点预览、弹道线或远程武器方块有效区框线。
- 不在本阶段改变颜色菜单、独立配置入口或玩法热重载。

## 进入实现的冻结条件

实现计划必须保持以下不变量：

1. 普通三叉戟只扩展现有 release 竖切，不复制事务栈。
2. 任何带 `TRIDENT_SPIN_ATTACK_STRENGTH` effect 的三叉戟完整 `BYPASS`，分类本身不得调用会推进 RNG 的数值求值。
3. 新 capability 独立、协议 minor 升级，缺位不能半接管。
4. 所有物品副作用只来自服务端一次原版 `releaseUsingItem()`。
5. 只有标准 `Projectile.shoot` 中 owner 匹配的实际旋转才计入 `FIRED`。
6. 不改镜头、不改投掷 power/uncertainty、不补偿真实移速。
7. 先以 RED 测试冻结分类、capability、事务、raw guard 和激流边界，再做最小实现。
