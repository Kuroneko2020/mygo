# MyGO Stage 9A 隐藏瞄准动作上下文设计

## 结论与证据边界

Stage 8E 的普通生存连续挖掘核心路径已经由用户简测确认“完全可行”，但长序列、创造限速、清理矩阵、左右键回归和日志对账仍未完成。本阶段不修改该候选，不安装新 JAR，也不把简测扩大为完整验收。

Stage 9A 只建立投射物后续接入所需的纯 Java 内核：

- 把玩家的权威视线刚体旋转到本次隐藏方向；
- 用线程内、严格栈式、owner 身份隔离的短作用域公布这次旋转；
- 为以后在原版同步投射物生成链中复用同一个 MyGO 基础偏移提供唯一上下文。

本阶段不注册 payload、capability、Mixin 或 runtime，不改变协议 minor，不接管弓、弩、三叉戟、雪球、珍珠或任何模组物品，也不会产生新的玩家可见行为。`PROJECTILE_USE / RELEASE_USE` 继续明确 `BYPASS`。自动测试和编译通过只能证明纯核心契约成立，不能称为游戏内通过。

## 目标与非目标

### 目标

1. 用一个最小刚体旋转把 `sourceForward` 映射到 `hiddenForward`。
2. 对一次多弹丸动作中的每个原始基础向量应用同一旋转，保留各自速度、夹角和原版后续 uncertainty。
3. 只允许当前线程、栈顶作用域、相同 owner 对象读取动作上下文。
4. 在正常嵌套、异常退出、乱序关闭、重复关闭和跨线程误用时都明确清理或 fail closed。
5. 保持实现不依赖 Minecraft 类，便于在接入任何版本敏感 hook 前先用单元测试冻结不变量。

### 非目标

- 不在 Stage 9A 中决定或实现弓箭发射协议。
- 不修改真实玩家 yaw/pitch，不发送镜头旋转，也不强制拽镜头。
- 不在投射物生成点重新采样 token。
- 不替换多弹丸自身角度，不重算 power 或 uncertainty。
- 不把 `AimActionContext` 宣布为稳定兼容 API；首版是内部实现。
- 不保证异步、跨 tick、直接 `setDeltaMovement` 或未设置 owner 的模组投射物自动兼容。

## `AimDirectionRotation`

### 输入与归一化

构造入口为：

```java
AimDirectionRotation.between(sourceDirection, hiddenDirection)
```

两个端点先归一化，并拒绝：

- `null`；
- 长度不有限；
- 长度小于等于 `1e-12`；
- 归一化后叉积长度小于等于 `1e-12` 且点积为负，即旋转轴在数值上不可定义。

反平行时最短旋转轴不唯一。Stage 9 的实际扩散小于 180°，因此这里不猜测任意轴，而是保守抛出异常。

### 旋转公式

令归一化端点为 `a` 和 `b`：

```text
c = a · b
s = |a × b|
q = (a × b) / s
normalizer = hypot(c, s)
c' = c / normalizer
s' = s / normalizer
R(v) = v * c' + (q × v) * s' + q * (q · v) * (1 - c')
```

这是把 `a` 映射到 `b` 的 Rodrigues最小刚体旋转。`hypot`重新约束正弦/余弦对，避免旧的 `1 / (1 + dot)` 形式在接近反平行时放大舍入误差。实现对任意有限 `Direction3` 直接应用该线性变换，不先归一化被旋转的投射物向量，因此：

- `R(a) = b`；
- `|R(v)| = |v|`；
- `R(v1) · R(v2) = v1 · v2`；
- 零投射物向量仍为零；
- 一次多弹丸动作原有的扇形角差保持不变，只整体移动到 MyGO 隐藏方向附近。

以后接入 `Projectile.shoot(DDDFF)` 时，必须只旋转进入原版 `getMovementToShoot` 前的三个方向分量，保持 power 与 uncertainty 原值。Stage 9A 仅冻结数学，不实现该 hook。

## `AimActionContext`

### 打开与保存内容

入口为：

```java
try (AimActionContext.Scope ignored = AimActionContext.open(
        ownerIdentity,
        resolvedOffset,
        authoritativeView
)) {
    // 同步原版动作链
}
```

打开时：

1. 严格检查 owner、`ResolvedAimOffset` 和权威视角基非空；
2. 用 `resolvedOffset.directionFor(authoritativeView)` 得到本次隐藏方向；
3. 只计算一次从权威 forward 到隐藏方向的 `AimDirectionRotation`；
4. 将新 frame 压入当前线程的 `ThreadLocal` 链。

上下文公开的只读数据为：

- 原动作 `AimToken`；
- 本次 `sampledSlope`；
- 隐藏方向；
- 对任意投射物基础方向应用同一旋转的函数。

它不保存或改写玩家对象字段、世界、yaw/pitch、绝对命中结果、reach 或原版投射物状态。

### owner 与栈顶规则

`currentForOwner(candidate)` 使用对象身份 `==`，不是 `equals`。只检查当前线程的栈顶 frame：

- owner 完全相同：返回当前上下文；
- owner 不同或为 `null`：返回空；
- 内层属于不同 owner：不能穿透内层去读取外层；
- 没有匹配时，`rotateProjectileDirection` 原样返回传入的 `Direction3` 对象。

只看栈顶可以阻止同一服务器线程内嵌套生成的其他实体或其他动作误用外层偏移。以后 Minecraft hook 还必须以 `projectile.getOwner() == context owner` 作为调用侧门禁。

### 生命周期不变量

正常关闭必须严格 LIFO：

- 关闭栈顶后恢复前一 frame；
- 关闭最后一 frame 时调用 `ThreadLocal.remove()`；
- 同一 scope 重复关闭抛出 `IllegalStateException`；
- 同线程乱序关闭立即使当前 chain generation失效、清空该线程整个上下文链并抛出异常，不能留下未知半栈；
- 被清掉的旧 scope之后再关闭只会抛错，不能删除后来新开的独立 generation；
- 跨线程查询看不到原线程上下文；
- 跨线程关闭抛出异常，不修改调用线程或 owner 线程的上下文，也不把 scope 标成已关闭；owner 线程之后仍可正常关闭；
- `open` 在验证阶段失败时，不改变已有栈；
- `try-with-resources` 中原动作抛异常时，正常关闭内层并恢复外层。

`Scope.close()` 的线程检查先于状态修改，正常 pop 完成后才写入 `closed=true`。这使错误线程不能消费 owner 线程的关闭权，也避免关闭操作只完成一半。

## 失败与降级矩阵

| 情况 | Stage 9A 行为 | 后续接入要求 |
|---|---|---|
| 零/非有限端点 | 构造拒绝 | 当前动作 fail closed，不修改原投射物 |
| 反平行端点 | 构造拒绝 | 不猜旋转轴；记录技术错误 |
| 无当前上下文 | 原方向对象原样返回 | 原版或 `BYPASS` 完整继续 |
| owner 不同 | 原方向对象原样返回 | 禁止串到其他实体的投射物 |
| 同 owner 合法嵌套 | 内层遮蔽，关闭后恢复外层 | 同步动作链可安全组合 |
| 不同 owner 合法嵌套 | 内层期间外层不可见 | 不穿透栈查找 |
| 同线程乱序 close | poison当前 generation、清整栈并抛错 | 旧句柄不能污染后来新开的 generation |
| 跨线程 close | 抛错且两线程状态不变 | 不传播到异步生成任务 |
| 原版动作内部抛异常 | try-with-resources 清 context | runtime 仍需停止使用状态并缓存 terminal 结果 |

## 测试矩阵与开发过程

Stage 9A 使用逐项 RED→GREEN：先让测试因缺少类型或缺少行为失败，再补最小实现。独立复审又实际复现近反平行误差和旧 scope污染新 generation，两条回归测试先以预期原因失败再修复。最终纯核心覆盖 17 项：

### `AimDirectionRotationTest`（7 项）

1. 恒等旋转不改变任意方向；
2. 权威 forward 精确映射到隐藏方向；
3. 非单位端点先归一化；
4. 保持三条弹丸向量各自长度和两两点积；
5. 距反平行仅 `1.5e-6 rad` 时仍稳定映射并保长；
6. 零投射物向量仍为零；
7. 零端点和精确反平行端点被拒绝。

### `AimActionContextTest`（10 项）

1. 匹配 owner 在 scope 内可见，关闭后移除；
2. owner 使用对象身份，非匹配方向保持原对象；
3. 同 owner 嵌套遮蔽并恢复；
4. 不同 owner 内层阻止读取外层；
5. 动作异常后恢复外层；
6. 无效 open 不扰动当前 frame；
7. 同线程乱序 close 清整栈并 fail closed；
8. 乱序清栈后的旧 scope不能删除新 generation；
9. 重复 close 不复活旧状态；
10. 两个专用 executor 验证跨线程查询/关闭隔离及 owner 线程后续正常关闭。

最终提交前仍要独立重跑上述测试、现有隐藏方向/视角基回归、`compileJava`、`compileClientJava` 和全量 `clean build`，并从 JUnit XML 重新统计套件和测试数。Codex 不启动游戏。

## Stage 9B 接入门槛

Stage 9B 推荐先只接原版弓释放，不能从本纯核心的存在推定已支持投射物。进入该阶段前必须另行冻结并实现：

- 协议 minor 与 `RELEASE_USE` 原子能力门禁；
- 自定义 release attempt/result、全局 actionId FIFO 与 exact replay；
- 客户端 raw release 抑制和本地释放恰好一次；
- 服务端在严格 context 内调用一次原版 `player.releaseUsingItem()`；
- `Projectile.shoot` 只旋转基础方向，保留 power、uncertainty 与多箭角差；
- boundary、低蓄力、无箭、异常、模组物品和专服矩阵；
- 玩家可见 marker 语义。

推荐的 marker 决定是：只有确实发射时显示一个白点，代表 MyGO 基础隐藏初始发射方向，而不是最终落点；多箭仍只显示一个基础点；低蓄力或无箭不显示；authority/state/internal 错误只写结构化日志，不画误导性的红叉。该决定在 Stage 9B 接线前单独确认。
