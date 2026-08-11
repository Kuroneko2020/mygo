# MyGO Stage 9A 隐藏瞄准动作上下文实施计划

> 规格来源：`docs/superpowers/specs/2026-08-11-stage9a-aim-action-context-design.md`
>
> 执行约束：严格 RED→GREEN；不启动 Minecraft、`runClient` 或 `runServer`；不接 payload、capability、Mixin 或 runtime；不安装测试实例 JAR；保留工作树全部既有内容。

**目标：** 建立依赖无关、可纯测试的投射物方向刚体旋转和严格线程内动作上下文，为后续原版弓释放竖切提供安全内核，同时让当前 Stage 8E 玩法保持字节级接线边界不变。

**架构：** `AimDirectionRotation` 负责一次动作的最小旋转；`AimActionContext` 用 `ThreadLocal` frame 链发布栈顶 owner 对应的同一旋转。Minecraft 适配、协议与动作执行全部留给 Stage 9B。

**技术栈：** Java 25、JUnit 5、Gradle Wrapper；生产类仅依赖已有 `Direction3`、`AimViewBasis`、`ResolvedAimOffset` 与 `AimToken`。

## Task 1：冻结刚体旋转数学

**Files**

- Create: `src/main/java/dev/reasonix/mygo/aim/AimDirectionRotation.java`
- Create: `src/test/java/dev/reasonix/mygo/aim/AimDirectionRotationTest.java`

**RED**

1. 先写恒等映射，观察缺少类型导致编译失败。
2. 追加权威 forward 到隐藏 forward 的真实映射，观察仅恒等实现失败。
3. 追加非单位端点、长度/点积保持、零投射物和非法端点用例，逐项观察缺少归一化、旋转或门禁导致失败。

定向命令：

```powershell
.\gradlew.bat test --rerun-tasks --tests "*AimDirectionRotationTest"
```

**GREEN**

1. 归一化 source/hidden端点。
2. 用 `k=a×b`、`c=a·b` 的最小刚体旋转公式处理任意原向量。
3. 保留原向量长度，不修改原对象之外的状态。
4. 零/非有限/反平行端点 fail closed。

完成标准：7/7 测试通过，包含接近反平行的稳定性回归，且没有引入 Minecraft 或客户端引用。

## Task 2：冻结 owner 隔离与正常嵌套

**Files**

- Create: `src/main/java/dev/reasonix/mygo/aim/AimActionContext.java`
- Create: `src/test/java/dev/reasonix/mygo/aim/AimActionContextTest.java`

**RED**

1. scope 内匹配 owner 可见，关闭后不可见。
2. 两个 `equals` 相同但对象不同的 owner不能混用。
3. 同 owner 内层遮蔽并在关闭后恢复外层。
4. 不同 owner 内层存在时不能穿透查找外层。
5. 原动作抛异常后，try-with-resources仍恢复外层。

**GREEN**

1. 使用 `ThreadLocal<Frame>` 保存当前线程栈顶。
2. owner 比较固定为对象身份 `==`。
3. `currentForOwner` 只检查栈顶，不扫描 previous 链。
4. 无匹配时 `rotateProjectileDirection` 原样返回输入对象。

## Task 3：冻结异常生命周期与线程隔离

**RED**

1. 无效 `open` 不改变已有 context。
2. 同线程乱序关闭清整个线程链并抛错。
3. 同一 scope重复关闭抛错，不恢复任何旧 frame。
4. 使用两个单线程 executor：错误线程看不到 owner context；错误线程 close 抛错且不清自己的 frame；owner线程之后仍能正常 close。

**GREEN**

1. `open` 完成全部验证和 rotation构造后才压栈。
2. `close` 先检查 opening thread，再检查 closed与栈顶身份。
3. 乱序时 `ThreadLocal.remove()` 并将该 scope标记为 closed。
4. 正常 pop完成后才写 `closed=true`；错误线程不改变 scope状态。
5. 最后一帧关闭使用 `ThreadLocal.remove()`，避免线程池线程残留。

5. 独立复审补充 generation回归：乱序清栈后先打开新 scope，再关闭旧内层 scope；新 scope必须仍然可见并可正常关闭。

完成标准：`AimActionContextTest` 10/10 通过。

## Task 4：独立复审与回归验证

1. 由未参与实现的只读审查者复核：数值稳定性、API暴露、owner身份、栈顶语义、close事务性和跨线程清理。
2. 运行：

```powershell
.\gradlew.bat test --rerun-tasks `
  --tests "*AimDirectionRotationTest" `
  --tests "*AimActionContextTest" `
  --tests "*HiddenAimResolverTest" `
  --tests "*AimViewBasisTest"
.\gradlew.bat compileJava compileClientJava --rerun-tasks
```

3. 检查新增 production/test中没有 `net.minecraft`、Fabric client API或 client source-set引用。
4. 最终运行 `clean build --no-daemon`，从 XML 统计实际 suite/test/failure/skip；检查非 sources JAR结构、大小和 SHA-256。

任何 Critical/Important 审查项必须在提交前关闭。自动验证不等于游戏内验收。

## Task 5：过程文档与公开仓库

**Files**

- Add: `docs/superpowers/specs/2026-08-11-stage9a-aim-action-context-design.md`
- Add: `docs/superpowers/plans/2026-08-11-stage9a-aim-action-context.md`
- Modify: `README.md`
- Modify: `DEVELOPMENT_PLAN.md`
- Modify: `DEVELOPMENT_PROGRESS.md`
- Modify sibling: `../MYGO_DESIGN_SPEC.md`
- Modify sibling: `../AGENTS.md`

记录必须区分：

- Stage 8E 核心简测通过、完整验收仍缺；
- Stage 9A 纯核心代码/自动测试完成；
- 当前没有 gameplay接线、协议变更、JAR安装或实机结论；
- `PROJECTILE_USE / RELEASE_USE` 仍为 `BYPASS`；
- Stage 9B 的原版弓竖切与 marker语义仍是下一门槛。

提交时只暂存本批精确文件，不包含 `logs/`、`build/`、`.gradle/`、`run/`、本地 JAR或兄弟路径中的私有环境内容。提交到功能分支，快进合并到 `main`，推送到用户已授权的公开仓库；等待 GitHub Actions成功后再报告公开源码验证通过。

## Stage 9B 明确不在本计划内

以下项目必须另建规格和 TDD计划，不得因 Stage 9A完成而顺带接线：

- 协议 minor 2 与 `RELEASE_USE`能力；
- release attempt/result 与 raw release防双执行；
- 原版弓服务端释放、投射物 hook、多箭/uncertainty；
- marker/no-effect语义；
- authority、低蓄力、无箭、专服和模组兼容验收。
