# Bow Mixin Package Isolation Fix Design

> 日期：2026-08-17
> 状态：用户已确认，进入 TDD 实施
> 目标版本：Minecraft Java Edition 26.2 / Fabric Loader 0.19.3 / Java 25

## 1. 已确认根因

用户在阶段化诊断候选中完成一次 F3 开启、静止、满蓄力的 exact 原版弓释放。`latest.log` 显示：

- 客户端发送 `action=0`，服务端进入 `VANILLA_RELEASE`；
- `Projectile.shoot` 首次执行注入 handler 时尝试加载 `dev.reasonix.mygo.mixin.ProjectileDirectionHook`；
- Mixin 抛出 `IllegalClassLoadError`：该类位于 `mygo.mixins.json` 声明的 `dev.reasonix.mygo.mixin.*` 专用包内，不能被运行时代码直接引用；
- 服务端按既有 fail-closed 语义返回并缓存 `INTERNAL_ERROR`，没有生成箭实体。

因此根因不是蓄力、箭矢、移动扩散、网络、action sequence 或原版弓状态，而是普通 helper 被放进了 Mixin 定义包。诊断阶段和完整堆栈已经把该结论闭合到具体类加载边界。

## 2. 方案比较

### 方案 A：删除冗余 helper，Mixin 直接调用既有 `AimActionContext`（采用）

`ProjectileDirectionHook.rotate(...)` 目前只转发到公开的 `AimActionContext.rotateProjectileDirection(...)`，没有独立逻辑。删除该 helper 后，`ProjectileMixin` 直接调用既有 API。

优点：

- 生产改动最小；
- 不增加新的公开 API 或中间层；
- 直接消除 Mixin 专用包中的普通运行时类；
- 方向、owner、计数和上下文语义继续由已有纯核心测试覆盖。

### 方案 B：把 helper 移到 `aim` 或 `projectile` 包（不采用）

可以避开 Mixin 包限制，但会保留一个只做单行转发的公开 facade，增加无收益的维护面。

### 方案 C：重命名或缩窄整个 Mixin 包（不采用）

需要移动多个 Mixin/Accessor、修改配置和重新核对所有注入点，影响面远大于本次根因。

## 3. 冻结实现

生产代码只做以下变更：

1. 在 `ProjectileMixin.mygo$rotateBaseDirection(Args)` 中直接调用 `AimActionContext.rotateProjectileDirection(projectile.getOwner(), direction)`。
2. 删除同文件内的 package-private `ProjectileDirectionHook`。
3. 保留既有参数映射：只读取和写回 `Args` 的索引 `0..2`；power 与 uncertainty 的索引 `3..4` 不变。
4. 保留阶段化诊断日志；若真实弓链还存在下一处异常，下一次实机仍能给出阶段和完整堆栈。

以下内容不得修改：

- 协议 major/minor、payload 和 capability；
- release 的共享 FIFO、actionId、authority、缓存和 replay；
- exact 原版 `BowItem` 的 APPLY 边界及其他物品的 BYPASS；
- `AimActionContext` 的 owner、线程、栈和计数规则；
- 弓的蓄力、power、uncertainty、附魔、弹药和多箭夹角；
- Stage 7A 右键、Stage 8 左键/挖掘、Stage 10 急停音和 Stage 11 准心行为。

## 4. 回归测试设计

### 4.1 必须先出现的 RED

新增 `MixinPackageIsolationTest`，从运行时 classpath 读取 `mygo.mixins.json` 的 `package` 与 `mixins` 列表，再枚举 main 输出目录中该包的所有 `.class`。允许集合必须与配置中登记的 Mixin/Accessor 精确一致；不允许额外顶层类或内部 helper。

当前代码包含未登记的 `ProjectileDirectionHook.class`，所以测试必须先以明确的“unexpected class in defined mixin package”断言失败。该测试直接杀死本次真实故障的生产变异：把普通 helper 再放回 Mixin 定义包。

### 4.2 GREEN 后的既有覆盖

- 删除 helper 后，包隔离测试通过；
- 现有 `AimActionContextTest` 继续覆盖正确 owner、错误 owner、方向旋转、计数、嵌套、异常、线程和 scope 生命周期；
- 原 `ProjectileDirectionHookTest` 不再引用已删除的转发类。其与 `AimActionContextTest` 重复的断言删除，不以复制测试保留虚假覆盖；
- `compileJava` 与 `compileClientJava` 必须验证 Mixin handler 对公开 `AimActionContext` API 的真实编译接线；
- 全量测试必须无回归。

不新增依赖，也不尝试在单元测试中启动 Minecraft 或 Mixin transformation 环境。

## 5. 错误处理与玩家证据边界

- 修复后若 release 成功，服务端应观察到 `projectileCount > 0` 并返回 `FIRED`；F3 下白点仍按既有规则隐藏。
- 若出现其他异常，现有七阶段诊断继续返回并缓存一次 `INTERNAL_ERROR`，不得退回 raw release 或产生双箭。
- 自动测试、构建和安装不能宣称弓已修复。安装后只执行一次 F3 开启、静止、满蓄力 exact 原版弓释放；完全退出后由 Codex 对账 `SENT -> FIRED`、箭实体生成和是否仍有失败堆栈。
- 只有玩家确实看到箭射出且日志闭环后，才解除 Stage 9B 的当前阻断；低蓄力、无箭、移动偏移、多箭和非弓 BYPASS 留到随后完整序列。

## 6. 构建、安装与文档

实现通过独立复审和全量验证后：

1. 生成唯一 non-sources JAR，记录大小、SHA-256、条目数和嵌套 JAR 数；
2. 确认目标 Minecraft/PCL2 实例关闭；
3. 把当前 `6A533493...603041` 诊断 JAR 复制到项目旧版归档；
4. 安装修复候选并验证构建/安装哈希一致、活动 MyGO JAR 恰好一个；
5. 更新 README、开发计划、进度、测试指南、动作研究、上级 `AGENTS.md` 与 `MYGO_DESIGN_SPEC.md`；
6. 不由 Codex 启动游戏。

## 7. 完成定义

源码完成需要同时满足：

- Mixin 定义包中没有未登记的普通运行时类；
- RED/GREEN 与 mutation-sensitive 包隔离测试有明确证据；
- release、aim、协议、左右键/挖掘相关测试和全量测试通过；
- 双端编译、JAR 结构、哈希、归档和安装证据闭合；
- 独立代码与文档复审无阻塞。

玩家完成仍需一次聚焦实机：静止满蓄力 exact 原版弓确实射出箭，且日志从 `INTERNAL_ERROR` 变为 `FIRED`。两种完成度必须分开记录。
