# MyGO 开发进度

> 最后更新：2026-08-18
> 当前目标：Minecraft Java Edition 26.2 / Fabric
> 详细玩法与协议规格：[`../MYGO_DESIGN_SPEC.md`](../MYGO_DESIGN_SPEC.md)
> 严格开发顺序与勾选状态：[`DEVELOPMENT_PLAN.md`](DEVELOPMENT_PLAN.md)

## 验证边界

- 不由 Codex 启动 Minecraft、`runClient` 或 `runServer`。
- Codex 只进行源码检查、静态编译、纯 Java 单元测试和 JAR 产物检查。
- 游戏内手感、画面、输入和多人联机均由用户实机验收。
- 未完成实机验收的功能不得标记为“游戏内验证通过”。

## 2026-08-18：Stage 9C-1 + Stage 11A 原子候选构建、归档与安装

### Stage 9B 玩家证据同步

- 2026-08-17 包隔离修复后的旧“一箭阻断”已经完成：用户实际看见箭，并继续确认移动、低蓄力和无箭行为正常。对应日志有`MYGO_RELEASE ... FIRED`，移动释放的`FIRED`记录含非零hidden offset。
- 弓本身在使用中施加的原版减速会改变释放瞬间真实速度；MyGO继续按该真实速度决定精度。用户接受这是设计语义，不增加补偿。以上不能替代多箭、完整Stage7A/8回归、断线/replay/网络条件和专服验收。

### Stage 9C-1 exact原版三叉戟普通投掷

- 协议当前为major`1` / minor`3`。`TRIDENT_RELEASE`固定为bit 11；`STAGE9C_TRIDENT = STAGE10_COUNTER_STOP_SOUND + TRIDENT_RELEASE`，`STAGE9C_REQUIRED = STAGE9_REQUIRED + TRIDENT_RELEASE`。`COUNTER_STOP_SOUND`仍optional，`PROJECTILE_USE`仍不广告；缺required位的旧`FULL`端点必须拒绝。
- 共享`ReleaseUseItemClassifier`只接受正在使用且runtime class精确等于原版`TridentItem`、同时不存在`TRIDENT_SPIN_ATTACK_STRENGTH` effect的普通投掷。任意spin effect（包括Riptide/激流）、`TridentItem`子类与非使用状态完整`BYPASS`；client policy、server raw guard与custom receiver使用同一分类器。
- 普通三叉戟与exact原版弓复用既有共享FIFO/actionId和不可拆release事务：同hand、同一`ItemStack`对象身份及组件重验后，`reserve -> remember -> send -> local release -> commit`；服务端fresh attempt只在owner-scoped`AimActionContext`内执行一次原版release，replay只回缓存。
- 原版链保持`TridentItem.releaseUsing -> spawnProjectileFromRotation -> shootFromRotation -> Projectile.shoot(DDDFF)`；公共Mixin仍只旋转uncertainty前的方向参数0～2。蓄力阈值、速度、uncertainty、投射物构造、耐久、附魔、统计、声音及其他release side effects不改。

### Stage 11A config v3 与五色事务菜单

- 配置按`v0 -> v1 -> v2 -> v3`顺序迁移；client v2只补缺失的`outlineColorArgb`默认值，gameplay v2只改`formatVersion`。已知字段仍严格解析，ARGB以完整有符号32位int round-trip，不接受分数或溢出。
- 五个菜单颜色为：CS主体/中心点`colorArgb`、CS边框`outlineColorArgb`、目标框`frameColor`、成功marker`acceptedMarkerColor`、失败marker`rejectedMarkerColor`。输入必须严格匹配`#AARRGGBB`；五个独立editor把非法raw文本与上一合法draft隔离，只有合法值改变preview，Done受门禁。
- Cancel、Esc、外部换屏和保存失败回滚打开时快照；Reset不会丢失打开快照，因此Reset-then-Cancel回到原值、Reset-then-Done才保存默认值。`runtime.applyAppearance`仍只更新客户端外观，不改变gameplay authority。
- 最终整树review曾发现style/boolean toggle触发重建会把长页面滚动归零。提交`e2a0db2d7d09ac667d59d2cdb14999b5e093080b`（短提交`e2a0db2`）把scroll恢复与颜色focus/caret/selection恢复解耦：重建总是恢复并clamp滚动；toggle拥有焦点时不恢复旧颜色焦点。TDD和mutation证据见`.superpowers/sdd/2026-08-17-trident-release/combined-final-fix-report.md`。
- 静态消费者审计确认：CS主体/中心点只读`colorArgb`，outline只读`outlineColorArgb`；`BlockTargetFrame`把`frameColor`传给`RenderTypes.lines()`的`VertexConsumer.setColor(int)`；`ActionFeedbackHud`把成功/失败颜色直接交给GUI fill。整数流和line pipeline translucent bytecode是自动/静态证据，不证明游戏内`00/80/FF` alpha。

### Fresh build、产物与安装证据

- 代码HEAD：`e2a0db2d7d09ac667d59d2cdb14999b5e093080b`。命令`.\gradlew.bat clean build --rerun-tasks --no-daemon --console=plain`成功；日志`stage9c1-clean-build.log`包含实际执行的`> Task :compileJava`和`> Task :compileClientJava`，两者均非`UP-TO-DATE`。
- 解析全部`build/test-results/test/TEST-*.xml`：89 suites / 503 tests / 0 failures / 0 errors / 0 skipped。`MixinPackageIsolationTest`为2/2、0 failure/error/skip。
- 唯一non-sources JAR为`build/libs/mygo-0.1.0.jar`：610,256字节，SHA-256 `DAB6E6FAB84E0FF862A13329560D9D3D9A3132403E3C835B5F06BAD72CEDE2F8`，344条目、0 nested JAR；`src/main/java`对Minecraft client、Fabric client API与`dev.reasonix.mygo.client`引用扫描为0。
- 精确实例根为`F:\Games\Game\MC\PCL2\.minecraft\versions\mygo测试`，精确归档根为`C:\Users\kongd\Desktop\Agent流水线\Minecraft\模组开发\MyGO\旧版`。覆盖前两次只读CIM检查均为0 blocker；没有结束任何进程。
- 被替换安装包为586,096字节、SHA-256 `82C147FEAE06236D56F29BCC3AA8301EC3F73E1C5197504831B4015BCC4F9CEF`；已先复制并按原hash/size验证到`../旧版/2026-08-18--Stage9C1-Stage11A安装前-82C147FE/mygo-0.1.0.jar`，未删除旧包。
- combined JAR只安装一次到`F:\Games\Game\MC\PCL2\.minecraft\versions\mygo测试\mods\mygo-0.1.0.jar`。installed为610,256字节、SHA-256 `DAB6E6FAB84E0FF862A13329560D9D3D9A3132403E3C835B5F06BAD72CEDE2F8`，与build一致；`mods`下恰好1个`mygo*.jar`。Codex未启动Minecraft、`runClient`或`runServer`。
- 公开候选提交`e7980ba9a27f53aea21b0c967b5a4d5df3c35acb`包含代码基线`e2a0db2`、候选文档与最终审查措辞收尾，已由`7d70bdf`普通快进到公开`main`，未使用force。功能分支Actions `32053890170`与`main` Actions `32054441312`均成功；后续只记录这份公开证据的文档提交不改变代码、JAR或安装状态。

### 当前证据边界

- 当前完成层级是“源码review finding已关闭、自动测试/编译/JAR结构通过、旧包可恢复归档、combined候选已复制安装”。三叉戟普通投掷、spin/Riptide与子类BYPASS、五色实际显示、`00/80/FF` alpha、非法输入隔离、rollback、重启持久化、鼠标焦点/滚动/resize、攻击指示器/fallback和专服均未玩家验收。
- Stage8E仍只有核心连续路径简测；Stage10与Stage11旧玩家证据只按当时观察范围保留；客户端-only、断线/replay、完整有序回归和专服边界均不得升级。下一批只按`TESTING_GUIDE.md`执行，玩家完成后必须完全退出游戏，日志再由Codex只读对账。

## 2026-08-11～12：Stage 9B / 10 / 11 并行集成与公开候选

### 当前证据层级

- 三个独立功能批次最初合并到同一 Fabric 26.2 **自动验证候选**；后续已经安装并开始玩家实机。自动构建通过、JAR安装和玩家可见结论始终是不同证据层，首轮弓阻断不能被其他通过项掩盖。
- 合并自动验证阶段没有替换 `<MYGO_TEST_INSTANCE>` 中的 Stage 8E JAR，也没有启动 Minecraft、`runClient` 或 `runServer`；随后安装动作仍由Codex在游戏关闭时完成，Minecraft实机只由用户启动。源码与证据文档已推送到公开仓库`main`；公开源码、安装与实机验收互不替代。
- Stage 8E 的历史证据层级保持为“已安装、核心连续路径简测可行、完整长序列/创造与清理回归/日志对账未完成”，不能因后续源码合并而升级。

### Stage 9B：精确原版弓 release竖切

- 协议冻结为 major `1` / minor `2`；Stage 9 required能力束在阶段 8既有 bundle上新增 `RELEASE_USE`，`PROJECTILE_USE`仍不广告。`COUNTER_STOP_SOUND`可以同时广告，但不是原版弓 `FULL` 的硬要求。
- 客户端只在 `FULL + RELEASE_USE + ACTION_AUTHORITY_SYNC`、authority ready且当前使用**精确原版 `BowItem`**时接管。接缝位于 `ensureHasSentCarriedItem()`之后、raw `RELEASE_USE_ITEM`发送之前；事务进入左右键共用的 `END_CLIENT_TICK` FIFO和全局 actionId顺序，本地使用状态只释放一次。
- 服务端从自己的玩家状态取得真实手、物品、蓄力和弹药，只在严格 `AimActionContext`中调用一次原版 `player.releaseUsingItem()`；raw release guard位于 server-thread fence之后。投射物 hook只旋转 `Projectile.shoot(DDDFF)`的方向参数0～2，保持 power、uncertainty及多箭角差。
- 只有匹配 owner的标准投射物调用计数 `projectileCount > 0` 才结算 `FIRED`并显示一个 MyGO基础隐藏初始方向白点。低蓄力、无箭或原版未生成弹丸结算 `NOT_FIRED`，不显示白点或红叉；拒绝/内部错误也只记录结构化状态。
- 弩、三叉戟、雪球、珍珠、食物、持续使用物品、模组弓和其他非精确原版弓整次 `BYPASS`；Stage 8普通左键/挖掘及Stage 7A普通右键语义不得改变。

### Stage 10：服务端 ghost急停成功音

- 新 detector独立于现有准心 snap。它只允许连续、可解释的玩家自身同向推动从低速跨过 `R=0.36`武装；被动高速加一帧同向输入不能武装。首个有效反向冲量前，以上一权威水平速度建立完全松键 ghost。
- ghost每服务器 tick只乘捕获的原版地面摩擦：方块 friction、玩家 `FRICTION_MODIFIER`与`AIR_DRAG_MODIFIER`共同参与。只有 `actual <= P=0.34 && ghost > P`才成功；自然停车、ghost同 tick或更早进入精准区均静默。
- 碰撞/边缘探针拒绝、外力或 post-impulse grace、空中、梯子/悬挂、鞘翅、游泳、载具、潜行、落地 air-state残留、authority/tick/root-vehicle不连续、未知摩擦或不可解释物理突变全部 fail closed，只清 detector候选。
- 同一 epoch的观察或发送异常不得重置 authority identity或下一 success sequence；authority/session boundary才统一清 primary/release/sound状态并旋转身份。
- `COUNTER_STOP_SOUND`是 optional capability。服务端只发一次成功 sequence；客户端在当前 ready authority且 sequence严格递增时，按外观总开关、提示音开关和 `[0,1]`音量播放本地 `minecraft:ui.button.click`（基础音量`0.35`、pitch`1.80`），不向附近玩家广播。

### Stage 11：CS准心核心与配置 v2

- `ClientAppearanceConfig`升级到 format v2并加入 `CsCrosshairConfig`；v0仍先迁移到v1再迁移到v2，v1补齐新默认对象，严格类型、非有限值、未知style和越界值拒绝。
- Style 2为固定内段加动态外段，Style 3为整臂动态，Style 4静态，Style 5只响应权威 action pulse；T型、CS中心点、边框和ARGB颜色由纯布局层生成，不进入服务器玩法或隐藏随机。
- 第一人称普通HUD可由CS准心完全替换原版四臂；关闭CS时保留既有原版动态路径。原版攻击冷却指示器继续按原位置/判定绘制，第三人称、观察者、F3三维准心及原版要求回退场景保留原版/隐藏 fallback。
- 基础外观菜单已覆盖CS开关、style、长度/粗细/gap、T型、CS中心点、边框以及急停音开关/音量；保存、默认、取消/Esc/换屏回滚沿用原子draft语义。自由ARGB颜色编辑器尚未实现，颜色目前只能关闭游戏后编辑JSON。
- 独立于Mod Menu的入口、连接中玩法热重配置、全部颜色/高级参数菜单和完整GUI scale/FOV/分辨率/渲染后端视觉矩阵仍属于后续Stage 11。

### 合并门禁与最终自动证据

- 源码候选保持所有payload先注册、再注册receiver；客户端release/sound/pulse状态只创建一份并由所有session/authority boundary共同清理；服务端隐式与显式boundary共同清primary/release/sound。Stage 9B/10/11不得改变Stage 8左右键/挖掘的共享FIFO与原有策略边界。
- 最终自动验证命令为 `gradlew clean build --no-daemon --console=plain`；83个测试套件、456/456项通过，`0 failures / 0 errors / 0 skipped`，`compileJava`与`compileClientJava`均执行成功。
- 最终非sources JAR为 `581,496`字节，SHA-256 `BD41EA167B89F55F39139DC70EADF91484773D0651AE906350F1A2B683F64A84`；325个归档条目、嵌套JAR为0，common源码客户端类引用为0。
- 实现与统一生命周期源码基线为 `9750561`（`refactor: centralize protocol lifecycle orchestration`）；包含最终候选文档的公开提交为`28ffb66d00378e48122d5d533d2dc51d3b0e9ede`，已推送到[`Kuroneko2020/mygo`](https://github.com/Kuroneko2020/mygo)的`main`。对应GitHub Actions [`build`](https://github.com/Kuroneko2020/mygo/actions/runs/31513129105)成功完成。
- 测试实例安装已完成：构建与安装文件均为`581,496`字节、SHA-256 `BD41EA167B89F55F39139DC70EADF91484773D0651AE906350F1A2B683F64A84`，活动MyGO JAR为1个；上一Stage8E安装版已归档到`../旧版/2026-08-12--阶段8E核心连续路径简测版-2AB26F4F/`。安装前游戏/PCL2进程为0，Codex没有启动游戏；该条只描述安装完成时的证据层，随后玩家结论见下一小节。

### 首轮玩家结果、旧日志边界与release修复候选（2026-08-12）

- 用户实机确认：CS准心与菜单正常，急停提示音正常，左右键与挖掘简测正常。这些是对应子项的玩家可见证据，不代表Stage 9B / 10 / 11整体通过。
- 阻断异常：精确原版弓无论静止还是移动都无法射出箭。移动时的预期仍是“能够发射，只是隐藏方向不准”；因此当前表现直接判定Stage 9B玩家验收失败。
- 旧`latest.log`显示会话进入`FULL`、`revision=1`、`caps=0x7ef`，并且没有release警告、异常或堆栈；但测试时F3关闭，所以没有`MYGO_RELEASE SENT/RESULT`。该日志不能区分客户端未发送、服务端拒绝/未执行或结果未回传，也不能证明旧release事务正确。
- 源码修复候选恢复了原版的关键事务顺序：release进入共享`END_CLIENT_TICK` FIFO后，在队首重新确认同一hand与同一`ItemStack`身份/组件；只有自定义release attempt的`send`成功返回，才调用一次本地release。最新服务器快照暂缺时不结束本地拉弓，下一客户端tick重新尝试。
- 修复源码提交为`a6c3fa8cf157bded178d699bc0f68e7876812bc8`。release相关11个套件/61项测试和全量83个套件/460项测试均通过，`compileJava`与`compileClientJava`成功；独立复审结论为READY。
- 修复提交后的干净构建成功：83个套件/460项全绿；玩法JAR为`584,251`字节、SHA-256 `CBBB060FBF163F55AD37CF4A7DABACBC8C8ACCA9DF61861C071163117538D9B9`。旧故障包归档到`../旧版/2026-08-12--Stage9B首轮弓无法出箭版-BD41EA16/`，新包安装哈希与构建一致、活动MyGO JAR为1个；安装前Minecraft/PCL2进程为0，Codex没有启动游戏。修复与安装文档公开提交为`be605c54c4496d655153a43ed9da672898e1be2c`，已推送到`main`，GitHub Actions [`build`](https://github.com/Kuroneko2020/mygo/actions/runs/31586704462)成功。该安装当时尚无F3复验，后续失败证据见下一小节；不得把本条历史自动证据写成“原版弓已修复”。

### 三箭复验与阶段化诊断候选（2026-08-17）

- 用户按聚焦步骤完成三箭复验并完全退出游戏；三箭玩家可见结果仍为全部无法射出。因此`a6c3fa8`只解决了一个客户端事务裂缝，没有解除Stage9B玩家阻断。
- 本次`latest.log`中实际出现`action=0..8`九次连续release结算：均为`replay=false`，`expectedNext=1..9`，最终全部`INTERNAL_ERROR`、`projectiles=0`。这证明握手、能力协商、客户端自定义包发送与全局action admission均已通过，也排除了正常返回的状态不符`REJECTED_STATE`；但`itemClass/usingItem`读取本身若抛异常仍会归入`STATE_CHECK`，具体失败阶段必须等下一箭堆栈确认。
- 后续诊断已闭合具体抛点：`VANILLA_RELEASE -> Projectile.shoot`首次执行Mixin handler时直接加载了`dev.reasonix.mygo.mixin.ProjectileDirectionHook`。该普通helper位于`mygo.mixins.json`定义的Mixin专用包，运行时抛出`IllegalClassLoadError`；因此根因不是蓄力、箭矢、移动扩散、网络或action sequence。
- 诊断候选只在失败路径新增阶段与完整异常堆栈：`STATE_CHECK / AIM_RESOLUTION / CONTEXT_OPEN / VANILLA_RELEASE / SCOPE_COUNT / SCOPE_CLOSE / RESULT_BUILD`。reporter自身失败被隔离；原有`stopUsingItem -> INTERNAL_ERROR -> cache`、replay与fail-closed语义不变；payload、capability、随机化、成功路径和玩家可见规则均未修改。
- TDD证据：新增API前测试按预期编译失败；实现后服务端release定向测试通过；将`VANILLA_RELEASE`故意错标为`CONTEXT_OPEN`会精确使阶段断言失败，恢复后重新通过。独立复审结论为READY。
- 最终`gradlew clean build --no-daemon --console=plain --rerun-tasks`成功：83个套件/462项，`0 failures / 0 errors / 0 skipped`；`compileJava`与`compileClientJava`均执行。玩法JAR为`586,648`字节、SHA-256 `6A533493FCE4803818DA56B10A8231D3A4FBD7C793A3679EB9363977C0603041`，329个归档条目、嵌套JAR为0、common客户端类引用为0。
- 安装前确认目标Minecraft/PCL2进程为0。上一事务修复包`CBBB060F...538D9B9`已归档到`../旧版/2026-08-17--Stage9B事务修复仍全为INTERNAL_ERROR-CBBB060F/`；诊断候选已复制到`<MYGO_TEST_INSTANCE>/mods/mygo-0.1.0.jar`，构建与安装大小/哈希一致，活动MyGO JAR为1个。Codex没有启动游戏。
- 该诊断一箭已完成并导向下列修复；`6A533493...603041`仍只作为历史诊断包保留，不能与当前修复候选或任何玩家成功结论混同。

### Mixin包隔离修复候选：离线证据与安装（2026-08-17）

- Task 1提交`f6e1f31cc3dc4249bc901dd36782ae75d90ef349`删除`ProjectileDirectionHook`，让`ProjectileMixin`直接调用公开的`AimActionContext.rotateProjectileDirection(projectile.getOwner(), direction)`；仍只读写`Args 0..2`，power/uncertainty的`3..4`保持原值。没有变更协议、payload、capability、authority、缓存、replay、随机化或其他玩法范围。
- `MixinPackageIsolationTest`的RED断言明确命名`ProjectileDirectionHook`；GREEN时从`mygo.mixins.json`读取定义包和登记集合，递归拒绝该包及其子包中额外顶层、内部或普通`.class`。递归子包硬化提交`014f7d7dd0b30d6d73c4c2b2e176f0148c5dabb3`的scoped re-review确认两项发现均已修复且无新破坏；编译输出定义包恰为`ProjectileMixin`、`ServerGamePacketListenerImplMixin`和`ServerPlayerGameModeAccessor`。
- 执行`./gradlew.bat clean build --no-daemon --console=plain --rerun-tasks`（退出0）：解析全部83个`TEST-*.xml`，合计461项、`0 failures / 0 errors / 0 skipped`；`compileJava`与`compileClientJava`均实际执行。新增测试只改变测试证据，重建玩法JAR保持字节级不变；唯一non-sources JAR为`build/libs/mygo-0.1.0.jar`，`586,096`字节、SHA-256 `82C147FEAE06236D56F29BCC3AA8301EC3F73E1C5197504831B4015BCC4F9CEF`，`jar tf`为328条目、嵌套JAR为0，common源码对`net.minecraft.client`及`dev.reasonix.mygo.client`的引用扫描为0。无需重新安装。
- 安装前以进程名和目标实例命令行确认Minecraft/PCL2为0（Gradle `java.exe`明确不是游戏进程）。先将原安装诊断包`586,648`字节、SHA-256 `6A533493FCE4803818DA56B10A8231D3A4FBD7C793A3679EB9363977C0603041`复制并核验至`../旧版/2026-08-17--Stage9B-Mixin包隔离修复前诊断候选-6A533493/mygo-0.1.0.jar`；再以精确路径覆盖`F:/Games/Game/MC/PCL2/.minecraft/versions/mygo测试/mods/mygo-0.1.0.jar`。安装文件为`586,096`字节、SHA-256 `82C147FEAE06236D56F29BCC3AA8301EC3F73E1C5197504831B4015BCC4F9CEF`，与构建一致，活动MyGO JAR为1个。Codex没有启动Minecraft。
- 2026-08-17当时，自动测试、JAR检查、归档和复制安装均不能证明弓已在游戏内修复；最终包隔离候选证据为83套件/461项，且当时只授权一箭测试。该测试后来已经完成并产生上方Stage9B玩家/日志证据；当前操作入口已由2026-08-18 combined批次取代。

## 2026-08-11：Stage 9A 隐藏瞄准动作上下文（纯核心）

### 本批结果与边界

- 继续开发采用最窄的纯核心批次：只增加投射物方向刚体旋转和严格 `AimActionContext`，没有注册 payload、capability、Mixin 或 runtime，没有修改协议 minor，也没有把任何投射物从 `BYPASS` 切为 `APPLY`。
- 当前 Stage 8E 安装版未被替换；本批不启动 Minecraft、`runClient` 或 `runServer`，不产生新的玩家可见行为，因此没有新增实机结论。
- Stage 8E 的证据层级保持不变：用户简测确认核心连续挖掘“完全可行”，但完整长序列、创造限速、清理/左右键回归和日志对账仍未完成。

### 26.2 接入研究

- 本地 26.2 命名源码/JAR确认，客户端 `MultiPlayerGameMode.releaseUsingItem(Player)` 顺序为同步主手槽、发送 raw `RELEASE_USE_ITEM`、本地 `player.releaseUsingItem()`；以后接管点必须位于唯一 `ClientPacketListener.send(Packet)` 前，不能在 HEAD跳过槽位同步。
- 服务端 raw release位于 `ServerGamePacketListenerImpl.handlePlayerAction` 的 `RELEASE_USE_ITEM` 分支；防绕过点必须在 `PacketUtils.ensureRunningOnSameThread` 之后，且只对已协商的受支持释放策略生效。
- 原版弓同步链最终进入 `Projectile.shoot(DDDFF)`，其内部只有一处 `getMovementToShoot(DDDFF)`；后续 hook只应整体旋转方向参数 0～2，保持 power与 uncertainty参数 3～4。
- 原版多箭在同一次同步 release链中循环，每支箭自己的角度已进入基础方向。MyGO必须对这些向量应用同一个刚体旋转，不能把每支箭替换为同一隐藏向量。
- 原版箭在 `shoot` 前已经设置 owner；后续 hook仍须同时满足当前 context与 `projectile.getOwner() == owner`。异步生成、直接设置速度或 shoot后才设置 owner的模组物品不自动宣称兼容。

以上是只读接入证据，不代表相应 Mixin 或玩法已实现。完整 Stage 9A 设计与计划分别见：

- `docs/superpowers/specs/2026-08-11-stage9a-aim-action-context-design.md`
- `docs/superpowers/plans/2026-08-11-stage9a-aim-action-context.md`

### 纯核心实现

- 新增 `AimDirectionRotation`：端点归一化后使用最小刚体旋转，把权威 forward映射到隐藏方向；保持任意投射物向量的长度和两两点积，零投射物方向仍为零。
- 零/非有限端点以及数值上反平行端点明确拒绝。反平行旋转轴不唯一，Stage 9A 不猜测一个轴。
- 新增 `AimActionContext`：`ThreadLocal` 链只发布当前线程的栈顶 frame，owner使用对象身份比较；不同 owner内层不会穿透查找外层。
- `open` 在完成所有验证和 rotation构造后才压栈；正常关闭恢复上一 frame，最后一 frame调用 `ThreadLocal.remove()`。
- 原动作异常通过 try-with-resources恢复；同线程乱序 close会清整栈并抛错；重复 close抛错；跨线程 close既不修改调用线程 context，也不消费原 owner线程后续正常关闭的权利。
- 没有匹配 context时，方向适配器原样返回输入 `Direction3`对象，供后续原版/BYPASS路径无副作用继续。

### TDD 与验证记录

- `AimDirectionRotationTest` 以“缺失类型”开始 RED，再逐项加入真实 forward映射、端点归一化、长度/夹角保持、零投射物与非法端点；独立复审另复现旧公式在距反平行 `1.5e-6 rad` 时的映射/保长误差，新增回归先失败后改用稳定 Rodrigues形式；最终 7项。
- `AimActionContextTest` 逐项观察 owner、嵌套、异常恢复、无效 open、乱序关闭和跨线程隔离的 RED，再补最小实现；独立复审另复现“旧失效 inner scope可清掉后来 fresh scope”，新增 generation隔离回归先失败后修复；最终 10项。
- Stage 9A 新增测试合计 17项；独立定向回归连同现有 `HiddenAimResolverTest / AimViewBasisTest` 为 4套件、27/27项通过，`0 failures / 0 errors / 0 skipped`；`compileJava / compileClientJava --rerun-tasks`成功。
- 独立代码复审没有 Critical；两个 Important均已用实际失败回归关闭。API暴露面的 Minor同时收窄：旋转类改为 package-private，context只保留后续跨包接入所需的公开 `open / rotateProjectileDirection / Scope`。
- 最终 `clean build --no-daemon`成功：63套件、326/326项通过，`0 failures / 0 errors / 0 skipped`。common Java源中的客户端类引用为0，四个 Stage 9A源码/测试文件中的 Minecraft/Fabric引用为0，成品无嵌套JAR。
- 本批构建出的非 sources JAR为 `489,860`字节，SHA-256 `02BFAF791D2C2719F2B5E8AF2D382D748A1970ED889BA903E020F49C911CB8F8`。它只比已安装的 Stage 8E JAR多出尚未接线的纯核心，不替换测试实例，也没有游戏内验收意义。
- Stage 9A源码与仓库内过程文档提交为 `98aeb1a5964b3f58bb5cbd177db5e6a54f8ff7a7`（`feat: add scoped hidden-aim action context`），已快进并推送到公开仓库 `main`。
- 该提交的 GitHub Actions `build` 已成功完成：公开 checkout、wrapper validation、Java 25 Linux Gradle build和构建产物上传均通过；运行记录为 <https://github.com/Kuroneko2020/mygo/actions/runs/31485694782>。
- 公开提交只包含9个本批仓库文件，没有玩法JAR、本地日志、测试实例或兄弟路径设计文档。公开CI、自动测试、当时的Stage 8E安装版和玩家验收仍是彼此独立的证据。

### 当时的下一门槛（现已由上方集成候选推进）

- Stage 9B 推荐只做原版弓释放竖切：协议 minor 2、`RELEASE_USE`原子门禁、exact release事务、raw release防双执行、服务端原版释放一次以及投射物基础方向 hook。
- `PROJECTILE_USE`暂不开放；弩、三叉戟、雪球、珍珠和模组物品不与原版弓一起冒进。
- 推荐 marker语义为：确实发射时只显示一个 MyGO基础隐藏初始方向白点；不是最终落点，多箭仍一个点；低蓄力/无箭不显示；authority/state/internal错误只写日志。该玩家可见决定在 Stage 9B接线前确认。

## 2026-08-11：阶段 8E 连续挖掘无停顿候选（已安装，核心简测通过，待完整验收）

### 用户实机结论

- 阶段 8 普通右键回归正常。
- 左键连续挖掘的锁定语义正常：方块尚未挖完时，按住左键移动鼠标换目标与原版一致，没有额外等待；移动中只要新的隐藏判定仍接受目标，也能继续挖掘。
- 唯一确认异常发生在普通生存模式成功挖掉一块之后：下一块出现可感知空拍再开始。
- 用户明确选择“最无感、玩家感觉不到停顿”的修复方向，接受限定路径下取消原版生存 `destroyDelay = 5`，而不只恢复原版节奏。创造模式仍保留原版限速。
- 用户随后做了一次简短实机检查，反馈新的核心连续挖掘路径“完全可行”。这证明此前最直接的块间停顿在该简测场景中已经消失。
- 用户明确说明没有完成测试指南的完整序列。因此创造限速、至少 8 块长序列、移动连续路径、松手/换工具/转向/超距清理、左右键回归和事后日志对账仍是未验收项，不能由这次简测外推。

### 已完成的根因与设计工作

- 26.2 源码显示原版成功破坏后写入 `destroyDelay = 5`；MyGO 当前还会等待旧 `PrimaryMiningEndedS2C`，再发送下一枚 HELD attempt并等待permit，形成串行屏障。
- 现有实机日志没有捕获该次连续挖掘的 `MINING_END`，所以“5 tick + END + permit RTT”是强代码结论，尚不是逐包日志实证；修复后会补结构化字段验证。
- 已冻结最大无感设计：下一目标可用的第一个客户端tick发送 `PrimaryActionAttemptC2S`，发送并commit后立即用同一token的本地隐藏射线预测调用vanilla START；服务器仍精确校验随后到达的raw START并可纠正。
- 为避免猜测 `REJECTED_ACTION`，新wire携带 exact `predecessorActionId`，并追加 unresolved 的 BUSY/RETRY/MISMATCH terminal outcomes。
- 服务器 predecessor tombstone与全局64项action replay LRU分离；左右键插队不能淘汰等待中的旧lease；通过BROKEN gate的第一枚新mining action一次性claim旧tombstone。
- 客户端最多超前预测一块；旧END不能误停新预测目标；预测块在RESULT前瞬碎时必须等自身RESULT/END，不能继续第三块。
- 完整规格：`docs/superpowers/specs/2026-08-11-seamless-continuous-mining-design.md`。
- TDD实施计划：`docs/superpowers/plans/2026-08-11-seamless-continuous-mining.md`。

### 当前停点

- 规格已完成两轮独立只读复审并关闭wire形状、sequence/replay、一次性claim、face-only回滚、BUSY高延迟和单块超前边界。
- 当前生产源码已经形成 8E 候选：协议 minor `1`、`MINING_PIPELINE`、predecessor wire/结算、服务端一次性 predecessor 状态、客户端单块超前状态机、发送协调器和 controller/runtime 接线均已完成。
- 普通生存 exact成功破坏路径会清除 vanilla 5 tick，并只在本地隐藏射线预测为框内 `BLOCK` 时发送带 predecessor 的新 attempt、commit 后预测 START；本地 MISS、实体、框外或未解析不会发 predecessor、不消费该流水线 actionId。
- 创造模式、失败、方块未挖完时换目标与特殊物品 `BYPASS` 保持阶段 8 基线；服务器 permit、predecessor gate、方块同步和纠正仍具有最终优先级。
- 候选最多超前一块；预测块若在 RESULT 前完成，也必须等待自身 RESULT/END，不能扩展到第三块。
- primary/secondary/protocol 合并回归为 24 个套件、117 项；最终全量为 61 个套件、309 项，均为 `0 failures / 0 errors / 0 skipped`。独立复审另重跑 6 个核心套件、51/51 通过；`clean build` 成功。
- 最终玩法 JAR 为 `482,718` 字节，SHA-256 `2AB26F4FD8DD4B7F2784EBE766902E1A534051D6A3B4F847505176ED3FB40915`。安装前确认只有无窗口 Gradle daemon，游戏/启动器相关进程为 0；旧阶段 8 JAR 已按原哈希归档，新候选已安装且构建/安装哈希一致。Codex 没有启动游戏。
- 当前玩家证据层级为“核心连续挖掘简测通过”；完整阶段 8E 实机验收和日志对账仍未完成。

### 公开 GitHub 基线

- 2026-08-11 已创建公开仓库 [`Kuroneko2020/mygo`](https://github.com/Kuroneko2020/mygo)，默认分支为 `main`；创建时没有让 GitHub 生成额外 README、LICENSE 或模板文件。
- 第一份公开 MyGO 源码提交为 `00bb58e73ea5dd6b2d5c104754185fd5492cd03c`（`feat: publish MyGO Stage 8E`）。公开内容包含源码、资源、Gradle wrapper、自动测试、动作/网络研究及仓库内过程文档。
- 发布前将本机测试实例统一写成 `<MYGO_TEST_INSTANCE>`，将历史归档改为相对路径；文本和可达历史未发现令牌、私钥、密码、邮箱、玩家 UUID 或 IP。
- `/logs/` 已加入 `.gitignore`；本地日志没有删除，但与 `.gradle/`、`build/`、`run/` 一样未进入公开提交。公开提交也不包含玩法 JAR 或本地游戏文件。
- 提交前本地 `clean build` 再次通过：61 个套件、309/309 项测试，`0 failures / 0 errors / 0 skipped`；玩法 JAR 仍为 `482,718` 字节，SHA-256 仍为 `2AB26F4FD8DD4B7F2784EBE766902E1A534051D6A3B4F847505176ED3FB40915`。
- 首次 GitHub Actions `build` 已成功完成：wrapper validation、Microsoft Java 25、Linux `./gradlew build` 与构建产物上传步骤均通过；运行记录为 <https://github.com/Kuroneko2020/mygo/actions/runs/31480352970>。
- 公开可读不等于授予开源许可证：当前 HEAD 删除了 Fabric 模板的旧 `LICENSE`，并在 README / `fabric.mod.json` 中声明 `All Rights Reserved`。若以后选择正式开源许可证，必须另行明确更新。
- 完整玩法规格 `MYGO_DESIGN_SPEC.md` 仍按本地项目约定保存在 Git 仓库的兄弟路径，未包含在第一份公开源码提交；仓库内文档中的 `../MYGO_DESIGN_SPEC.md` 仅在完整本地项目布局中有效。公开源码、公开 CI、测试实例安装和玩家实机验收继续作为四种独立证据记录。

## 已完成

### 规格

- 锁定“实际水平移速越大，扩散硬下限越大”的核心曲线。
- 锁定基础速度曲线的 `34%` 精准阈值、`95%` 地面封顶、`0.25` 指数。
- 锁定移动、空中、竖直速度、落地残留与总扩散公式。
- 锁定中心偏置采样：`radius = U * totalSlope`。
- 锁定隐藏实际准心，不修改玩家镜头。
- 补充公开先例调研与 MyGO 的差异定位。
- 补充 `APPLY / BYPASS / ADAPTER` 兼容策略，避免枪械模组重复计算移动扩散。
- 2026-08-06 根据首轮手感反馈，将目标明确为 CS 操作反馈映射而非数值复刻；潜行 `0.15` 已通过实机确认。旧地面恢复实现曾获首轮整体反馈正常，但 2026-08-07 的细分复测发现普通地面松键尾段仍被 `34%` 阈值提前硬切；现已换为独立 `recoveryScale`，其自然尾巴、落地尾巴与最终归零已通过复验。
- 因 Minecraft 方块操作对原 `9.93°` 最大扩散仍过于宽容，地面最大半角已提高到 `15°` 并完成实机冻结。
- 锁定方块有效命中区 `OFF / DYNAMIC / FIXED` 三模式；默认 `DYNAMIC` 的首轮 `0.65` 实测仍过于宽松，现把最大不精准时最小边长收紧为 `0.40`（有效面积 `16%`）；`0.5` 仍表示边长减半、有效面积为 `25%`。
- 锁定当前目标表面框线与动作后白点/红叉 `0.12s` 反馈；后者必须等待双端隐藏射线，当前不能伪造。

### 工程

- 基于 Fabric 官方 26.2 示例建立独立工程。
- 工具链：
  - Java 25
  - Gradle 9.5.1
  - Fabric Loom 1.17.17
  - Fabric Loader 0.19.3
  - Fabric API 0.156.0+26.2
- 使用 common/client 分离 source set。
- 模组 ID 为 `mygo`，版本为 `0.1.0`。

### 纯数学内核

- `AccuracyProfile`
  - 保存服务器权威参数。
  - 对 NaN、Infinity、负数、零参考值和错误阈值顺序进行严格校验。
  - 客户端默认参考值来自 26.2 两次一致的实机测量，不凭旧版本经验猜测。
- `AccuracyMath`
  - 实际水平速度向量长度。
  - 地面移动扩散。
  - 受真实速度硬下限约束的自然/反向精度恢复状态；独立 scale 按 base-10 指数衰减，不再被 `34%` 基础曲线阈值硬切。
  - 稳定潜行小扩散与标准移动/恢复惩罚取最大值。
  - 空中基础扩散和竖直速度曲线。
  - base-10 落地残留衰减。
  - 移动项与空中项相加后总封顶。
- `BlockTargetRegionMath`
  - `pressure = clamp(totalSlope / groundMaxSlope, 0, 1)`，因此移动、空中和落地残留共同收紧命中区。
  - `OFF` 返回完整边长，`DYNAMIC` 在线性区间 `1.0 → 0.40` 变化，`FIXED` 返回配置边长。
  - 边长比例与面积比例分开计算；`0.5` 边长严格对应 `0.25` 面积。
- `SpreadSample`
  - 接收两个 `[0, 1]` 样本。
  - 生成中心偏置二维 slope 偏移。
  - 零扩散严格返回中心方向。
  - 不修改玩家镜头。

### 客户端准心原型

- 在 `END_CLIENT_TICK` 按本 tick 实际位置差采样，不使用输入意图速度。
- 使用锁定的地面、空中和落地残留公式计算客户端视觉扩散。
- 未乘载时依赖原版真实落地状态；悬挂梯子、鞘翅与悬空击退会进入空中状态。
- 乘载时统一采样 `root vehicle`，并用真实碰撞支撑、流体、轨道或
  `#mygo:vehicle_support` 判断底盘支撑。
- 将原版 15×15 准心纹理切分成四臂，保留原版反色渲染管线。
- 用当前相机投影矩阵与 GUI 尺寸把方向 slope 分别投影为水平、垂直像素距离。
- 复刻原版准心攻击冷却指示器，避免启用扩散后丢失。
- 第三人称、观察者和 F3 三维准心回退原版绘制。
- 仅在 F3 调试界面显示速度、空中状态、总 slope 与实测参考值。
- F3 同时显示实际速度目标 ratio、即时硬下限、独立 recovery scale、最终移动 scale、潜行慢速状态、反向恢复状态和输入方向点积。
- 自动锁存未乘载地面水平速度峰值与向上空中竖直速度峰值，用户可以在动作完成后截图，不必读取瞬时值。
- 地面最大 slope 已从 `0.17506 / 9.93°` 提高到 `tan(15°) ≈ 0.26795` 并通过首轮实机验收，不修改动态 FOV。
- 已加入客户端方块有效区框线原型：
  - 只读取已经按原版方块交互距离产生的中心射线方块命中结果；
  - 按当前 `VoxelShape` 面片居中缩放，不扫描全视野，也不隔墙寻找目标；
  - 主动使用弓、弩、三叉戟或 `#mygo:ranged_aim_items` 时隐藏；
  - 完全精准且边长为 `1.0` 时默认不额外绘框；
  - F3 增加 `pressure / side / mode`。
- 玩法参数与外观参数已拆开：`BlockTargetProfile` 持有未来由服务器同步的模式和边长，`BlockTargetSurface` 是客户端/服务端共用的确定性表面解析器，`ClientBlockTargetSettings` 只持有框线和点击标记的显示设置。
- 框线与其他外观偏好已写入客户端 JSON 配置；当前有限菜单可即时预览并保存已接入的外观子集。
- 该客户端原型阶段只预留白点/红叉颜色与 `0.12s` 时长结构；阶段 7A 后已接入权威结果标记，阶段 8 继续复用同一反馈控制器。

### 阶段 2：动作入口与配置数据层

- 已冻结 26.2 左击、右键、挖掘、释放使用与投射物的唯一外层 token 边界，以及服务端统一执行器方向；具体证据见 `ACTION_ENTRY_RESEARCH.md`。
- 已实现服务器玩法配置 `config/mygo-gameplay.json` 与客户端外观配置 `config/mygo-client.json`。
- 两类配置支持严格校验、格式版本、v0 → v1 迁移、`.bak` 恢复与同目录原子替换。
- 主文件与备份同时损坏时保留原文件并使用关闭玩法的安全默认值，不会 fail-open。
- 玩法配置仍只在完整启动时进入 live revision；有限菜单只暂存下一次启动值，没有连接中玩法热重载入口。

### 阶段 3：确定性协议纯内核

- 已实现 `AccuracySnapshot / moveSeq / actionId / actionKind / AimToken`、固定上限缓存、TTL、浮点 epsilon 与动作序列状态机。
- 确定性随机固定为 `sessionSeed + actionId + actionKind`，带跨 JVM 固定向量测试。
- 协议纯内核规定 token 与快照同时绑定配置 revision 和 authority epoch；完整动作边界清空快照、序列及长动作状态，并旋转 session seed，避免 actionId 归零后复用旧随机序列。该能力在阶段 7A 已接入真实动作，阶段 8 的左右键共享序列继续复用。
- 长动作不能覆盖已有动作；结束/取消使用 token 身份 compare-and-clear，延迟旧结束事件不能清掉新动作。

### 阶段 4：配置阶段握手与运行模式候选

- 已实现 Fabric `CONFIGURATION` 阶段 Hello/Ack、200 tick 超时、协议版本、能力位和单终态竞态保护；集成服务器与专服复用同一 common 实现。
- 已实现 `FULL / VISUAL_ONLY / DISABLED`：外观关闭时可完全回到原版，客户端-only 不显示会暗示玩法生效的方块框。
- 该阶段 4 候选当时只提供 `TARGET_REGION_PREVIEW`，真实动作有意保持 `BYPASS`；当前源码已在阶段 7A/8 原子开放普通右键、普通左键和挖掘能力，投射物与释放使用仍未开放。
- common 源码静态检查为 0 个客户端类引用；本地 Fabric 集成服务器 `FULL / VISUAL_ONLY / DISABLED` 已实机验收，客户端-only 真连接与专服拒绝仍待验收。

### 2026-08-07 首轮有限配置菜单候选

- 用 Minecraft 原版 UI 组件实现总页、客户端外观页和玩法页；当前游戏内入口通过可选 Mod Menu 20.0.1 提供。
- 外观页已接入：外观总开关、原版准心动态四臂、独立中心点、方块有效区框线、精准时完整框和框线粗细。改动即时预览，Done 原子保存到 `mygo-client.json`；Cancel、Esc、保存失败或外部换屏均回滚未保存预览。
- 玩法页已接入：玩法总开关、左右键随机配置值、`OFF / DYNAMIC / FIXED`、动态最小边长和固定边长。Done 只写入下一次完整启动配置，不改变当前 live snapshot 或 revision。
- 远程服务器已完成握手时展示服务器同步玩法值且只读；未握手或未安装 MyGO 时不展示伪造默认值，只提示服务器未提供配置。
- Mod Menu 仅为 `compileOnly` 与 `suggests`，没有打入 MyGO JAR，也不是 Fabric `depends`。当前尚无不依赖 Mod Menu 的独立菜单入口。
- CS 准心编辑器、急停提示音及完整高级配置仍未实现；权威点击标记已在阶段 7A 接入。`FULL` 中左右键随机值现分别控制已开放的普通右键与普通左键 bundle，`VISUAL_ONLY / DISABLED` 仍不接管动作。
- 用户已实机确认：菜单正常，Cancel/Esc 可回滚，Done 立即保存，恢复默认值正常；本地 `VISUAL_ONLY` 与 `DISABLED` 均按设计生效。

### 2026-08-07 地面恢复修复与阶段 5 首批权威诊断

- 根因：旧客户端在 `accuracyRatio` 上从 `0.95 → 0.34` 线性恢复，再经过基础速度曲线；状态跨过 `0.34` 时会从仍较明显的 scale 直接归零，所以地面自然停车看起来瞬间收回，而空中残留没有该硬切。
- 修复：地面状态改为独立 `recoveryScale = max(instantFloorScale, previous × 10^(-dt / T))`；自然停车保留 `T=0.20s`，反向候选在仍高于精准区时使用 `T=0.08s`，每个 T 表示残留降到上一值的 10%，并使用 `1e-3` scale epsilon 最终归零。后续“跨入精准区瞬时收准”修正在下一节记录。
- `34%` 仍是当前真实速度的基础精准阈值；潜行和真实移动产生的即时 scale 始终是恢复不能突破的硬下限。地面 recovery 与空中/落地残留分开，反向恢复不会加速空中尾巴。
- 新增 common 纯 `AccuracyStateMachine`，客户端预测和服务端诊断复用同一离散更新；旧 ratio API 只保留兼容和诊断用途。
- 新增服务端每连接 `ServerAccuracySession`：
  - 速度使用 26.2 服务器包处理器已经接受并写入的 `ServerPlayer.getKnownMovement()`，不是客户端提交的自报速度字段；
  - 首帧只建基线；玩家实体、维度、root vehicle 或 tick 连续性变化时清缓存、重置 moveSeq 并旋转 authority epoch；
  - 快照查找必须同时提供正确 epoch，避免边界后旧 `seq=0` 命中新 epoch；
  - 同维位置跳跃只使用已应用 movement，因此不会制造传送速度尖峰；后续已补显式传送/重生 reset 与 epoch 旋转。
- 服务端物理支撑不信任网络包携带的 `onGround/horizontalCollision`：玩家脚底使用世界碰撞薄层；悬挂梯子、无支撑流体、鞘翅等归为空中；载具使用 root vehicle、真实碰撞、流体、轨道或 `#mygo:vehicle_support`。
- 反向恢复意图复用原版 `getLastClientMoveIntent()` 世界坐标输入，与上一服务器已应用速度做点积；服务器再沿输入轴两侧做世界碰撞探针。该状态只是恢复候选，不能直接证明急停成功或播放提示音。
- 新增完整 `AccuracySnapshotS2C` 只读诊断包和固定 enum wire ID。客户端只把最新、同 revision、递增 epoch/seq 的快照显示在 F3，不将其喂给准心或动作。
- 该阶段 5 诊断候选当时的 `SERVER_CAPABILITIES / CLIENT_CAPABILITIES` 只有 `TARGET_REGION_PREVIEW`，没有动作接管；当前源码能力状态以阶段 8D 记录为准。

### 2026-08-07 急停阈值修正与显式 authority 边界

- 用户已实机确认：自然停车具有预期慢尾巴，W/S 与 A/D 反向操作比自然停车更快，跳跃落地尾巴正常，最终静止严格归零；左右键、放置和挖掘仍保持原版。F3 截图同时确认集成服务器快照持续到 `seq=4135`，普通地面为 `air=false/SOLID_GROUND`。
- 复核 CS2 机制后纠正当前语义：反向键不是 keydown 无条件清零，而是先通过反向加速度降低真实速度；移动速度跨入约 `34%` 精准区时，移动不精准度立即消失。上一候选在跨阈值后仍保留 `0.08s` 尾巴，因此成功急停的收准结果不够直接。
- common `AccuracyStateMachine` 现仅在合法 `COUNTER_STOP` 候选首次进入 `preciseRatio` 时，把地面 `recoveryScale` 直接设为 `instantFloorScale`。普通地面即为 0；潜行即时下限、当前高速下限和独立空中/落地残留不会被清除。
- 新增客户端/服务端共用 `CounterStopDetector`：必须从 `R=0.36` 以上由世界坐标反向输入武装；持续反向或一次释放宽限内才能跨入 `P=0.34` 并触发 snap。自然松键、已经自然减到低速后补按反向键、长时间依靠自然摩擦停车、空中、载具或无资格碰撞状态均不能清掉自然尾巴。
- 这个 snap 仍只是“有效反向候选进入精准区”，不能直接当作未来提示音成功事件。提示音仍必须由第 9/阶段 10 的自然减速影子证明实际玩家至少早一个服务端 tick 进入精准区。
- `ServerAccuracySession.invalidateAuthorityBoundary()` 会清快照、恢复/空中状态、急停检测器和 `moveSeq`，旋转 epoch，并让下一帧只建立新基线；同一边界的重复钩子在新基线前幂等。
- Fabric `ServerPlayerEvents.AFTER_RESPAWN`、`ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL` 与一个只观察 `ServerGamePacketListenerImpl.teleport(PositionMoveRotation, Set<Relative>)` HEAD 的生命周期 Mixin，覆盖重生、换维度、同维传送和服务器位置纠正。它不取消传送、不修改玩家位置，也不接管任何动作。
- Mixin 对原版 `updateAwaitingTeleport()` 的同一待确认传送重发作窄范围去重，避免每 20 tick 重发都重复旋转 epoch。客户端与服务器急停资格也统一使用同一个输入轴双向世界碰撞探针。
- 新增 `AuthorityBoundaryS2C(configRevision, authorityEpoch)`：显式传送/重生与载具、实体、维度、tick 连续性等内部边界都会发送；客户端保存 epoch 下限、拒绝旧快照、清理旧准心预测并推进 runtime epoch。若边界包丢失，新 epoch 的首个快照仍会补做同一 reset。
- 该阶段当时尚未启用隐藏射线动作、token 或标记；阶段 7A 已补齐 authority tuple 的 seed/actionId 原子旋转，阶段 8 在同一边界清理普通左键和挖掘 lease。急停音至今仍未实现。

### 2026-08-08 阶段 6A：F3 双端隐藏射线只读探针

- 新增 dependency-free `AimViewBasis / ResolvedAimOffset / HiddenAimResolver / AimRay`：token 只锁定相对 slope 偏移，不保存绝对 yaw/pitch 或世界方向；动作若以后持续跨帧，可按当时视角重新投射而不拽镜头。精确向上/向下视角也有稳定正交基。
- 新增 `MinecraftHiddenRaycaster` 普通路径，镜像 26.2 `LocalPlayer.pick`：动作眼睛起点、方块 `OUTLINE/NONE`、实体 `CAN_BE_PICKED`、方块/实体各自触及距离、方块先截断实体，只有严格更近的实体才胜出；带 `DataComponents.ATTACK_RANGE` 的特殊路径明确返回 `UNSUPPORTED_ATTACK_RANGE`，不以近似实现冒充兼容。
- `BlockTargetSurface.resolveDetailed()` 现在区分 `RESOLVED / INVALID_HIT / UNRESOLVED_FALLBACK`。共享射线只评价首先命中的 `VoxelShape` 表面及其动态有效区；无法解析时诊断显式报告保守降级，不向后方方块穿透或重抽。
- 新增独立能力位 `HIDDEN_RAY_DIAGNOSTIC` 和固定 wire payload：客户端仅在 `F3 + FULL + capability + 同 revision/epoch 的最新服务器快照` 时发送。该阶段 6A 候选当时真实动作能力全部关闭；后续阶段 7A/8 的正式动作协议与诊断 probe 仍保持独立。
- 客户端 Mixin 只在 `Minecraft.startAttack()Z` 与 `startUseItem()V` 的外层资格通过、中心目标分类前各观察一次；两处均 `require=1`、`cancellable=false`，不写 `hitResult`、旋转、延迟或 gameMode，也不取消、替换、补发原版动作。
- 同一连接使用跨 authority epoch 单调递增的独立 `probeId`，因此当前稳定 session seed 不会在 `moveSeq` 重置后重复同一随机样本；断线/新握手才重置 probe 序列。正式动作接管前仍必须把新 seed、action sequence 与 authority epoch 原子旋转，本探针不能替代该门槛。
- 服务端按 `sessionSeed + probeId + actionKind` 和权威 `AccuracySnapshot` 独立重算，缓存最近 64 个结果；重复 probe 返回相同结果，不重抽。客户端 F3 分开显示 offset/direction 数学差与 client/server 世界射线目标、有效区差，避免把网络时序造成的世界差异误报成 RNG 错误。
- authority 边界清 pending/最后对账但不复用 probeId；新连接重置全部状态。客户端本地预测异常仍发送同号请求并显示 `INTERNAL_ERROR`；若诊断包仍发生向前缺号，服务器只对不授权动作的 probe 序列清缓存并从收到的 ID 安全重建，正式 `ActionSequenceTracker / ProtocolSessionState` 语义不变。
- 新增稳定的客户端 INFO 记录 `MYGO_DIAG v=1`：`SENT` 只在网络发送正常返回后写入，`RESULT` 只在 revision/epoch/probe 身份校验并接受后写入，`BOUNDARY` 只在 epoch 实际推进时写入并区分显式包与快照补救。非方块或拒绝结果的有效区比较明确写 `NA`，不会把“不适用”伪装成匹配。F3 现在只作为显式探针记录开关，玩家按固定顺序操作并关闭游戏后可由 Codex 直接解析 `latest.log`。
- 该阶段 6A 批次没有白点/红叉、连续挖掘或实际随机动作，因此当时所有动作按屏幕中心执行；这是已完成的历史基线，不代表当前阶段 8 静态候选。急停音和投射物至今仍未实现。

### 2026-08-08 阶段 6A 结构化日志实机对账

- 用户按测试指南完成固定顺序并正常关闭游戏；随后确认 `game_like_java_count=0`、`windowed_java_count=0`，只读解析实例 `logs/latest.log`。
- 日志精确得到 `26 SENT + 26 RESULT + 2 BOUNDARY`。probe `0..25` 连续且每个恰好一对；地面静止 14 次、地面移动 6 次、空中 6 次，主动作和副使用各 13 次，完整覆盖本轮预定分组。
- 26 对均为 `C/S=OK/OK`、`replay=false`；`offDelta` 与 `dirDelta` 全部严格为 `0.00000000`，目标不一致 0 次、有效区不一致 0 次。实际包含方块 7 次、MISS 19 次；方块有效区为 `ACCEPTED` 3 次、`OUTSIDE` 4 次，双端全部一致。
- F3 关闭段没有产生 probe；关闭前最后一项为 21，下一条 boundary 的 `nextProbe=22`，随后仍从 22 继续。日志只能证明没有隐藏分配/发送，用户具体点击次数来自既定实机步骤。
- `/tp` 产生且仅产生 epoch `1->2`，重生产生且仅产生 epoch `2->3`；两者均为显式 `PACKET`，probe 跨边界继续递增，moveSeq 在各自新 epoch 安全重建。
- 全日志没有 WARN/ERROR/FATAL、异常堆栈、`SEQUENCE_GAP`、`AUTHORITY_MISMATCH`、重同步、内部错误或 MyGO/Fabric/Mixin/network 报错；客户端为 `FULL / revision 1 / capabilities 0x101`，世界与集成服务器正常保存退出。
- 本轮没有实体命中、`ATTACK_RANGE` 特殊物品、梯子/鞘翅/击退/流体/载具样本；这些路径仍没有实机证据。日志分析完成后，用户另行明确确认肉眼所见的实际左右键动作也正常，没有偏移、拒绝或重复；阶段 6A 至此完成数据与玩家可见双重验收。

### 2026-08-08 阶段 7A：普通右键权威结算与点击标记候选

- `ServerAccuracySession` 成为真实动作唯一 authority：每次传送、纠正、换维、重生或采样断点会原子执行 `epoch + 1`、换新随机 seed、清快照并把真实 action sequence 重置为 `0`。`AuthorityBoundaryS2C` 同步完整 tuple；若新 epoch 快照先到，客户端先进入 `authorityReady=false` 并停止分配动作，正式边界包补齐 seed 后再恢复。
- 新增严格的真实动作 reserve/send/commit：客户端只有在自定义包发送调用正常返回后才提交 `actionId`；发送前异常会精确清 pending 并取消 reservation，下一次仍复用服务器期待的 ID，不产生永久 gap。服务端 gap 只拒绝，不采用阶段 6 只读 probe 的诊断重建规则。
- 阶段 7A 的共享策略只接管空手和运行时类型精确为 `BlockItem` 的普通右键。特殊 `BlockItem` 子类、桶、食物、工具、弓弩、投射物、持续使用、`ATTACK_RANGE` 与未知模组物品整次 `BYPASS`，客户端不取消，服务器也不拦截原版包。
- 客户端在原版已设置 `rightClickDelay=4` 且确认手部可用之后、进入主副手循环之前取消整次原版手循环并暂存该物理点击；到 `END_CLIENT_TICK`、原版已发送本 tick 输入/移动/tick-end 包后，再同步选中槽并发送 `SecondaryUseAttemptC2S`。发送失败保持 fail-closed，不回退原版包绕过 authority。
- 服务端用该 token 和对应权威移动快照只解析一次隐藏射线，并保留同一份原始 `EntityHitResult / BlockHitResult`。同一 token 按 MAIN_HAND → OFF_HAND 完整执行实体、方块、同手 `Item.use` fallback；MISS、动态有效区 OUTSIDE 在任何原版 core 前拒绝，不能穿透或借副手绕过。
- 原版 `handleInteract / handleUseItemOn / handleUseItem` 在 `ensureRunningOnSameThread` 之后增加防绕过 guard。只要完整权威路线已协商且物品属于本阶段接管范围，即使 accuracy/result 基础设施异常也 fail-closed；JOIN 另行验证 Accuracy、AuthorityBoundary、SecondaryUseResult 三条必需 play channel，缺失会断开而不是放行原版动作。
- 结算只在服务端完成后返回：`AIM_ACCEPTED` 携带消费手、分支和 swing 语义；MISS、OUTSIDE 或原版未消费为可视拒绝；authority、snapshot、sequence、BYPASS 与内部错误不伪造落点标记。重复 result 不会重复动作、摆手或刷新标记寿命。
- HUD 标记使用点击瞬间相对 slope 投影：成功为默认白色 `3x3` 点，拒绝为默认红色 `5x5` 叉，默认 `0.12s`、最多 `2s`、队列上限 64。第三人称、旁观、F1、F3 隐藏但继续计时；边界、断线和新会话会清理。菜单现已开放标记开关和持续时间，颜色仍使用持久化配置字段的默认值。
- F3 开启时，真实右键会额外写 `MYGO_ACTION v=1 event=SENT/RESULT`，包含 action/move/revision/epoch、移动分类、outcome、expectedNext、手、分支、偏移、方向、目标和有效区；它只记录已通过本地身份链的结果，便于用户按顺序操作后直接审计 `latest.log`。
- 静态测试不等于实机动作验收；这一条是当时的首轮门槛。上述框内/框外、移动偏移、无重复放置、复杂物品原版行为及边界项目后来已由用户实机确认正常。
- 首轮候选构建运行 48 个测试套件、222 项测试，`0 failures / 0 errors / 0 skipped`；`clean build` 成功。构建与实例安装 JAR 大小均为 `347,685` 字节，SHA-256 均为 `4B482E8B74036F89FCA5B79B769A3544DCDAF05A67B55A67C7AC412C353CADC6`。安装前确认 `game_like_java_count=0 / windowed_java_count=0`，没有启动游戏。
- 被替换且已通过阶段 6A 双端日志与肉眼验收的 JAR 已归档到 `../旧版/2026-08-08--阶段6A按序日志实机验收版-943C8E72/`，原文件哈希复核为 `943C8E725A73141AFDE449EA5C12B8B1341A44894DC7CB675599B409B3BED1F8`。

### 2026-08-08 阶段 7A 首轮实机与急停动作时序修复

- 用户完成首轮实机后反馈其余项目正常，但发现一个明确的玩家可见差异：成功反向制动时可见准心已经瞬时归零，同一瞬间放置仍可能使用旧移动扩散，必须额外等待一下才准。因此首轮候选不能作为最终阶段 7A 验收版。
- 26.2 实际调用顺序已核实：`Minecraft.handleKeybinds()` 先触发右键边界，`LocalPlayer.tick()` 随后才发送更新后的输入与移动，客户端 tick 尾部再发送 `ServerboundClientTickEndPacket`。旧实现若在右键边界立即发自定义动作，服务器只能看到上一客户端 tick 的运动状态。
- 已接管点击现在进入上限 64 的 FIFO，并在 Fabric `END_CLIENT_TICK` 统一发送；此时同一连接上的输入、移动和 tick-end 包已先入队。相邻点击逐项 reserve/send/commit，单项异常不会打断后续项；authority 边界、断线和新会话会清空队列。
- 服务端动作包到达后立即复用常规采样器捕获 vanilla 已接受的 `knownMovement / lastClientMoveIntent / support / collision / slow`，但不把动作样本写回常规快照。`ResolvedActionAccuracy` 始终保留已发行 snapshot 作为 token 身份，只让正式隐藏射线使用动作时刻的有效 `AccuracyStateStep`。
- 若动作样本仍在最近 canonical server tick：输入完全相同就复用 canonical step；发生变化则从当前 canonical state 和 detector 副本以 `elapsed=0` 精炼，因此反向制动跨进 `34%` 阈值可立即 snap，自然恢复不会凭空多走一帧。只有动作落在 `baseline+1` 才预演正常 `0.05s`。预演不分配 `moveSeq`，也不修改 detector、恢复状态、快照、epoch 或 action sequence。
- 已增加快速转向反例：`T-1 +X → canonical T +Z → current -X` 不能跨过最近方向相对旧 `+X` 伪造急停；真正相对最近方向的反向输入仍即时 snap。另覆盖自然停止同 tick 不重复恢复、重复预演稳定、序号/authority 不变和 detector copy 独立。
- 正式射线改用 movement fence 之前由 vanilla 已接受的服务器玩家 yaw/pitch，不再信任请求自报视角；请求字段仅为 wire 兼容诊断。有效 slope 同时用于确定性偏移和动态方块有效区压力，结算仍 echo 客户端请求的 `moveSeq`，较新的内部 identity 不改变 wire 身份。
- `ATTACK_RANGE` 兼容门控同时修正为共享检查主手与副手真实 `ItemStack`；带该组件的精确 `BlockItem` 也会整次 `BYPASS`，不再错误检查通常为空的 `getActiveItem()`。
- 本轮全量自动测试为 49 个套件、233 项，`0 failures / 0 errors / 0 skipped`。这只证明纯状态、协议和静态接线；“急停收准同一瞬间放置已不偏”后来由用户完成聚焦实机复验并确认正常。
- 最终 `gradlew clean build` 成功；构建与安装 JAR 均为 `353,188` 字节，SHA-256 均为 `3B15971F7B5832B1B27ABA8B74395B43ABCA1195A354D3C04AB4051FD88DF9B3`。安装前再次确认 `game_like_java_count=0 / windowed_java_count=0`；唯一 Java 进程为无窗口 Gradle daemon，没有启动游戏。
- 首轮阶段 7A JAR 已归档到 `../旧版/2026-08-08--阶段7A首轮实机通过但急停动作慢一拍-4B482E8B/`；归档文件为 `347,685` 字节，SHA-256 复核为 `4B482E8B74036F89FCA5B79B769A3544DCDAF05A67B55A67C7AC412C353CADC6`。
- 用户安装该时序修复候选后完成普通右键复测，并明确反馈“右键测下来没啥问题了”。据此，阶段 7A 在集成服务器上的急停同 tick 结算、普通放置和既有右键回归门槛记为通过；这仍不替代专服、客户端-only 真连接或一般模组物品兼容性验收。
- 阶段 7A 至此冻结为阶段 8 的回滚基线：安装 JAR SHA-256 为 `3B15971F7B5832B1B27ABA8B74395B43ABCA1195A354D3C04AB4051FD88DF9B3`。后续左键/挖掘若影响共享 authority、movement fence、marker 或隐藏射线，必须回归该右键基线。

### 2026-08-09 阶段 8A～8D：普通左键与连续挖掘静态候选

本节记录的是最新候选事实。8A～8D 已完成实现和原子能力开放，并已完成构建、哈希、阶段 7A 归档及测试实例安装；但还没有用户实机结果，因此仍只能称为**静态/自动验证候选**。阶段 7A 是最后一份已由用户确认的实机基线。

#### 8A：共享 FIFO、协议与身份状态

- 新增一个客户端共享、有界的 `ClientActionDispatcher`。左键和右键都只在物理入口入队，统一在 `END_CLIENT_TICK` 按进入顺序 flush；actionId 到该项真正发送时才 reserve。flush 只处理开始时已有的批次，回调重入项留到下一 tick。
- 已把阶段 7A `ClientSecondaryUseController` 迁入共享 FIFO，保留既有 `SecondaryUseAttempt/Result` wire、`MYGO_ACTION` 日志、白点/红叉和实机语义。
- 新增 `PrimaryActionAttemptC2S / PrimaryActionResultS2C / PrimaryMiningEndedS2C`、固定 codec、`ServerPrimaryActionSession` replay cache、客户端 pending/active 状态和完整身份匹配。过期、重复或不匹配的 result/end 不能清除新 lease。
- 客户端只按 `reserve → remember → send → commit` 提交全局序列；发送前失败会精确取消 reservation。左键随机关闭仍消耗 actionId，只让确定性偏移为零。

#### 8B：一次隐藏主动作

- `Minecraft.startAttack()` 在原版通用资格通过、中心 `hitResult` 分类之前交给普通左键 router；服务端使用同一 token 和动作时刻权威精度，一次决定 `ENTITY / BLOCK / MISS / OUTSIDE`。
- `ENTITY` 分支仅由服务端对隐藏射线认可的单一实体执行一次攻击；raw vanilla entity attack 被防绕过 guard 抑制，避免中心目标再攻击一次。
- `BLOCK` 分支只返回一枚绑定隐藏 `BlockPos + face + AimToken` 的 permit，不在自定义包处理期间预先调用原版挖掘 START。MISS、框外与原版不允许的动作只结算拒绝。
- 权威结果复用既有 action marker：接受白点、拒绝红叉。F3 时左键写 `MYGO_PRIMARY v=1 event=SENT/RESULT`，与右键 `MYGO_ACTION` 分开但共享 actionId 序列。

#### 8C：permit 驱动的原版挖掘闭环

- 客户端只有收到 BLOCK permit 后才对隐藏目标调用一次原版 `MultiPlayerGameMode.startDestroyBlock`；服务端 raw guard 只放行精确匹配的下一枚 `START_DESTROY_BLOCK`，原版处理完再把 pending permit 转为 active lease。
- active 期间继续使用原版 `continueDestroyBlock`、裂纹、音效、破坏速度、STOP、ABORT 与 delayed destroy。STOP/ABORT 仅接受同一块；未经授权、错目标或错阶段的包会 ACK 预测 sequence、拒绝并同步相关方块。
- 一块方块锁定一枚 token、一份相对 offset 和 sampled slope。玩家之后移动或停下不会给当前块重抽；当前 yaw/pitch 每 tick 重建视角基，只要隐藏射线不再首先命中同一块就合法结束。
- 当前块被挖掉并经过原版 destroy delay 后，长按才进入下一次 held attempt；下一块按那一刻的服务器速度、epoch 和新 actionId 重新随机。
- 已覆盖结果前松手、START 失败、瞬挖/创造、delayed finish、目标/方块消失、换槽/工具、转镜头、超距、客户端 BROKEN、内部错误以及 cooldown 排空。

#### 8D：能力原子开放、特殊物品与 JOIN 门禁

- `SERVER_CAPABILITIES / CLIENT_CAPABILITIES` 现为 `STAGE8_PRIMARY`；玩法开启时 `STAGE8_REQUIRED` 同时要求 `PRIMARY_ATTACK + MINING`，并保留 `SECONDARY_USE + ACTION_MARKER + ACTION_AUTHORITY_SYNC + TARGET_REGION_PREVIEW`。普通左键 bundle 不会只开攻击或只开挖掘。
- `MyGo.onInitialize()` 已注册 `MyGoServerPrimaryActionRuntime`；服务器 JOIN 同时检查 `AccuracySnapshotS2C`、`AuthorityBoundaryS2C`、`SecondaryUseResultS2C`、`PrimaryActionResultS2C` 与 `PrimaryMiningEndedS2C` 可发送，缺任一基础设施即断开，不能悄悄放行 raw 包。
- 普通主手若带 `DataComponents.PIERCING_WEAPON`（含 STAB 路径）或显式 `ATTACK_RANGE`，客户端与服务端共享 policy 整次 `BYPASS`。该路径保留原版特殊攻击，不用普通单目标隐藏射线冒充兼容。
- `VISUAL_ONLY / DISABLED` 没有完整 gameplay capability，左键、右键、挖掘均保持原版；`FULL` 才进入权威 bundle。

#### 清理矩阵

| 边界或中断 | 客户端处理 | 服务端处理 | 旧动作能否延续 |
|---|---|---|---|
| 结果前松手 | queued/in-flight 标记 released；BLOCK 结果到达后立即 STOP/ABORT，不遗留活动裂纹 | 结算原 actionId，但不重复执行 | 否 |
| START 失败、方块先消失 | 停止本地 destroying，清 pending/active并应用原版重试延迟 | `START_REJECTED` 或 `BROKEN` 结束 lease并同步 | 否 |
| 转镜头、目标不再首先命中、超距 | STOP/ABORT 当前 owned mining；按住时等待下一合法 attempt | `TARGET_LOST / OUT_OF_RANGE`，取消 destroying/delayed | 否 |
| 换槽、换工具或组件 | 旧 result 不得重新激活；立即结束 owned mining | `TOOL_CHANGED`，permit/lease 失效 | 否 |
| 正常挖掉一块 | 等待 `MINING_END(BROKEN)` 和 destroy delay | 只结束这一块的 lease | 下一块新 token |
| authority epoch、传送/纠正、换维、重生、采样断点 | 先停止本地预测，再清 FIFO、queued/in-flight、pending/active、cooldown、result 与 marker | 先以 `AUTHORITY_BOUNDARY` 结束 lease，再清 runtime并旋转 tuple | 否；新 epoch 从 0 |
| JOIN、断线、fallback | 重置共享 FIFO 和所有连接态 | 断线清 session runtime | 否 |
| raw 包/身份异常或运行时异常 | fail closed，不补发中心动作 | 拒绝挖掘包时 ACK + 方块同步；内部错误结束 lease | 否 |

#### 当前证据边界

- 阶段 8 `clean build`：成功。
- 阶段 8 自动测试：57 个套件、269 项，0 failures/errors/skipped。
- 阶段 8 最终构建 JAR：`434,355` 字节，SHA-256 `139CC2C2DA24E31CDBF849B8EB71EB0872AC734194E3AD1714A6A7DDDBD27EED`。
- 安装前已确认游戏与启动器无进程；阶段 7A 基线（`353,188` 字节，SHA-256 `3B15971F7B5832B1B27ABA8B74395B43ABCA1195A354D3C04AB4051FD88DF9B3`）归档到 `../旧版/2026-08-09--阶段7A右键实机验收版-3B15971F/mygo-0.1.0.jar`。
- 阶段 8 已安装到 `<MYGO_TEST_INSTANCE>/mods/mygo-0.1.0.jar`；安装文件 `434,355` 字节，SHA-256 与最终构建产物一致。
- 阶段 8 集成服务器实机现为**部分验收**：阶段 7A 右键回归、当前块一次锁定及未挖完换目标正常；普通生存成功破坏后的下一块停顿明确未通过，并由当前已安装的 8E 候选处理。实体单次伤害、完整清理矩阵和 8E 块间连续感仍待用户实机。
- 专服、客户端-only 真连接、客户端实体 attack callback 和模组回调兼容仍是独立门槛，不能由单人静态候选代替。

### 26.2 实机校准

- 2026-08-06 由用户按首轮校准步骤独立测量两次。
- 两次 HUD 锁存结果均为：
  - 稳定冲刺水平速度 `ground-h=0.28062 block/tick`；
  - 普通跳跃上升竖直速度 `rising-v=0.42000 block/tick`。
- 因两次结果在 HUD 显示的五位小数精度内完全一致，现冻结为 26.2 首版默认参考值。
- 水平参考值相对原候选值 `0.28060` 仅增加 `0.00002 block/tick`；跳跃参考值不变。

### 2026-08-06 首轮视觉验收

用户已确认通过：

- 静止时四臂正常收回；
- 普通走路正常展开，停下后正常收回；
- 腾空后明显展开，落地后存在非瞬时恢复；
- Shift 走到方块边缘且未掉落时不会误加空中罚。

仍待验证：梯子、鞘翅、击退、船、矿车与其他载具支撑分类。

本轮还确认了三个设计结论：

1. 首轮验收时安装的旧版 JAR 中，潜行移动与静止显示相同；这只是历史观察结果。
   - 用户明确希望潜行移动也有较小但真实的扩散，稳定静止并完成恢复后才归零。
   - 后续安装候选版采用稳定潜行 `movementScale` 上限 `0.15`。
   - 用户已实机反馈测试正常，首轮潜行手感验收通过。
2. 从走路切到疾跑时，准心会短暂再展开，随后稳定疾跑看起来与走路接近。
   - 速度数学并未失效：按原版速度比例计算，走路 `movementScale≈0.91588`，疾跑为 `1.0`。
   - 当前渲染直接使用动态相机投影；测试实例为基础 FOV 70、视场角效果 100%。
   - 疾跑 FOV 缓动会降低单位方向 slope 对应的屏幕像素，足以抵消约 `8.4%` 的底层扩散差异。
   - 用户决定保留当前动态投影，不补偿或修改疾跑 FOV；稳定走路与疾跑像素间距接近不再作为待修显示问题。
3. 旧版自然松键与反向输入都会较快收回，反向输入肉眼可见更快，但自然停车仍偏快。
   - 后续安装候选版增加受真实速度硬下限约束的精度恢复状态：自然松键 `0.20s`、有效反向制动 `0.08s`。
   - 反向键只允许选择较快恢复速度；如果真实速度仍高，不能直接精准。
   - 急停提示音仍需用自然减速影子排除自然停车，不能仅凭采用了较快恢复状态就播放。
   - 用户曾整体反馈该候选测试正常；随后细分观察确认跳跃落地尾巴正常，但普通 W/A/S/D 自然停车仍被精准阈值提前硬切。该旧实现不能再算完整通过；新独立 scale 的自然路径后来已通过，当前只等待跨阈值 snap 与低速补按门控复验。

## 当前验证结果

- 2026-08-11 阶段 8E 无感流水线 `clean build` 成功；`compileJava / compileClientJava` 均通过，全量为 61 个套件、309/309 通过，`0 failures / 0 errors / 0 skipped`。
- 阶段 8E 最终玩法 JAR 为 `482,718` 字节，SHA-256 `2AB26F4FD8DD4B7F2784EBE766902E1A534051D6A3B4F847505176ED3FB40915`；common 源客户端引用为 0，client Mixin 仍显式限定 `environment: client`，成品无嵌套 JAR。
- 安装前核对 `GameOrLauncherLikeCount=0`，唯一相关 Java 进程为无窗口 Gradle daemon。历史阶段 8 安装版（`434,355` 字节，SHA-256 `139CC2C2DA24E31CDBF849B8EB71EB0872AC734194E3AD1714A6A7DDDBD27EED`）已归档到 `../旧版/2026-08-11--阶段8部分实机验收但块间停顿版-139CC2C2/`。
- 阶段 8E 已安装到 `<MYGO_TEST_INSTANCE>/mods/mygo-0.1.0.jar`；安装文件 `482,718` 字节，SHA-256 与构建产物一致，mods 中活动 MyGO JAR 为 1 个。以上仍不等于完整实机验收通过。
- 阶段 8 `clean build` 成功；其中 `compileJava / compileClientJava` 均通过。
- 阶段 8 自动测试为 57 个套件、269/269 通过，0 failures、0 errors、0 skipped。
- 阶段 8 最终构建 JAR 为 `434,355` 字节，SHA-256 `139CC2C2DA24E31CDBF849B8EB71EB0872AC734194E3AD1714A6A7DDDBD27EED`。
- 安装前确认游戏/启动器无进程；阶段 7A 归档到 `../旧版/2026-08-09--阶段7A右键实机验收版-3B15971F/`，新 JAR 已安装到测试实例且安装哈希与构建产物一致。Codex 没有启动游戏。
- 下面的 `49 个套件 / 233 项 / 3B1597...` 是最后一份已构建、安装并由用户实机确认的**阶段 7A 基线**，不能冒充阶段 8 新产物。
- 阶段 7A 的 `compileJava` 与 `compileClientJava`：通过。
- 2026-08-08 阶段 7A `gradlew clean build`：49 个测试套件、233/233 通过，0 failed、0 errors、0 skipped。
- 阶段 7A 覆盖在阶段 6A 既有视角数学、协议、射线、方块表面、authority、action reserve/replay/结算和日志之上，新增客户端 movement fence、同 tick `elapsed=0` 动作精炼、下一 tick `0.05s` 预演、快速转向防假急停、detector copy 独立和 `ATTACK_RANGE` 共享 policy。
- common `src/main/java` 客户端类引用静态检查：0 项；成品的 client Mixin 仍在 `fabric.mod.json` 中显式标为 `environment: client`，JAR 中未发现嵌套依赖。
- 阶段 7A 急停动作时刻同步修复基线 JAR 大小 `353,188` 字节，构建与安装文件 SHA-256 均为
  `3B15971F7B5832B1B27ABA8B74395B43ABCA1195A354D3C04AB4051FD88DF9B3`。
- 已确认 `game_like_java_count=0`、`windowed_java_count=0` 后，将候选安装到
  `<MYGO_TEST_INSTANCE>/mods/mygo-0.1.0.jar`；Codex 没有启动游戏。
- 被替换的阶段 7A 首轮候选已归档到
  `../旧版/2026-08-08--阶段7A首轮实机通过但急停动作慢一拍-4B482E8B/`，大小 `347,685` 字节，SHA-256 为
  `4B482E8B74036F89FCA5B79B769A3544DCDAF05A67B55A67C7AC412C353CADC6`。
- 被替换的“阶段 6A F3 显示对账版”已归档到
  `../旧版/2026-08-08--阶段6A-F3显示对账版-B6998277/`，大小 `266,911` 字节，SHA-256 为
  `B699827790A3194B5B098344227EBC7AAF43CBD5359DB06B0DB50B107ED597D7`。
- 被替换的“急停 snap 与 authority 边界待验收版”已归档到
  `../旧版/2026-08-08--急停snap与authority边界待验收版-68968FE9/`，大小 `206,296` 字节，SHA-256 为
  `68968FE997F9EC880CE2960429E8A3EFE2BAE37883269D5C4428712607DFE215`。
- 被替换的“自然尾巴与首批 F3 实机验收版”已归档到
  `../旧版/2026-08-07--自然尾巴与首批F3实机验收版-FCF237F7/`，SHA-256 为
  `FCF237F7847A2B4DB9B2DC3B89B91AF04E1291F9355D7956B9C8BE5DB00D4342`。
- 被替换且已通过菜单/三种本地模式验收的候选已归档到
  `../旧版/2026-08-07--配置菜单与三模式实机验收版-72D068CF/`，SHA-256 为
  `72D068CF60A7BACE5D221758CC756A990F30C571ED9F3169388493615E789371`。
- 被替换的阶段 4 无菜单候选已归档到
  `../旧版/2026-08-07--阶段4无菜单候选-26860EC4/`，SHA-256 为
  `26860EC4088BF2DF55F689EF1F8BBE1E6F46E5AA9A56AF4657F25DD3BF983027`。
- 成品门禁确认仍包含 MyGO 的 Mod Menu entrypoint；`fabric.mod.json` 只有 `suggests.modmenu >=20.0.1`，没有 `depends.modmenu`。
- 用户已确认正常的上一版 `15° / DYNAMIC 0.40` JAR 已归档到
  `../旧版/2026-08-06--15度动态框0.40实机验收版-0DE4F091/`。
- 此前校准值更新版的安装文件 SHA-256 为
  `9BC99B907FD52D54536334AF8D4BCD93C839BEC218F9E7DDD93D1ED4CF6E6AA5`；
  现已备份到 `../旧版/2026-08-06--校准值冻结版-9BC99B90/`。
- Minecraft 实机：用户已完成两次参考速度校准、基础视觉、潜行、自然停车/落地恢复、反向 snap、`15° / DYNAMIC 0.40` 框线、配置菜单、本地 `FULL / VISUAL_ONLY / DISABLED` 以及阶段 7A 普通右键验收；阶段 8 左键/挖掘、服务器特殊支撑、客户端-only 真连接和专服仍待验收。
- `DYNAMIC / 0.65` 首轮候选曾执行 `gradlew clean build`：7 个测试套件、40/40 通过；SHA-256 为 `D62A002A17AFA36A59096C16892E8205A3ABF55F9C9C5BD41FF20B6B7B1671D9`。用户实机确认其他框线行为正常，但最小框仍过大、未来可点击区域仍过宽松。
- 默认动态最小边长已收紧到 `0.40`，有效面积由 `42.25%` 降为 `16%`；新候选再次通过 7 个测试套件、40/40 测试，JAR 大小 `52,607` 字节，SHA-256 为 `0DE4F0910E0CBD6B7842D28F8E3F8BAE509B682233A8DB3AB906AFCA9F123AEA`。
- 已再次确认没有 Minecraft/Fabric 游戏进程，随后安装 `0.40` 候选到 `mygo测试`；安装后 SHA-256 与构建产物一致。用户随后确认框大小正常，`15° / DYNAMIC 0.40` 现冻结为首版视觉默认值。
- `0.65` 首轮框线候选已备份到 `../旧版/2026-08-06--动态框0.65首轮验收版-D62A002A/`。
- 上一版已验收手感候选已备份到 `../旧版/2026-08-06--潜行恢复手感验收版-331682BC/`，SHA-256 仍为 `331682BCC21DD619E5EFEDEF27F122AE6199F34A510B1D0EF438766754241358`。

## Windows 中文路径说明

当前工程路径包含中文。Gradle 9.5.1 在 Windows 上生成 Test Worker
`@argfile` 时存在编码不一致问题，可能把测试类路径解析成乱码并误报
`ClassNotFoundException`。

工程已在 `gradle.properties` 中使用：

```properties
org.gradle.jvmargs=-Xmx2G -Dfile.encoding=COMPAT
```

Java 源码编码仍由 `build.gradle` 独立固定为 UTF-8。待 Gradle 修复版本稳定且
Fabric Loom 确认兼容后，再移除该兼容参数。长期最稳妥的工作路径仍是纯 ASCII
路径。

## 当前停点

- 阶段 2 配置数据层和动作入口研究已完成；阶段 3 协议纯内核已完成。
- 阶段 4 的本地菜单保存/回滚与 `FULL / VISUAL_ONLY / DISABLED` 已通过实机验收；客户端-only 真连接、远程只读页和专服拒绝仍待对应环境。
- 阶段 5 的服务器权威精度链与 authority 生命周期已经过代码、自动测试和实机验收。
- 阶段 6A 的普通隐藏射线和 F3 双端只读 probe 已完成代码、自动测试、结构化日志与实机验收。
- 阶段 7A 已完成空手/精确 `BlockItem` 普通右键的权威隐藏射线、主副手 fallback、有效区拒绝和白点/红叉；用户已确认急停同一瞬间放置及右键回归正常。复杂右键仍整次 `BYPASS`。
- 阶段 8A～8D 历史基线已接管普通实体攻击与连续挖掘，`PRIMARY_ATTACK + MINING` 已原子开放并安装；用户已确认右键、当前块锁定和未挖完换目标正常，但成功破坏后的下一块停顿未通过。
- 阶段 8E 已构建并安装：既有 bundle 新增 `MINING_PIPELINE`，协议 minor 为 `1`；普通生存成功后有意取消 vanilla 5 tick并至多预测下一块。用户只完成核心连续路径简测，完整连续感、清理、创造/左右键回归及日志对账仍待验收。
- Stage9B包隔离修复后的基础弓路径已有玩家/日志证据：玩家看见箭，移动、低蓄力、无箭正常；日志有`FIRED`且移动记录含非零offset。当前安装的是协议major`1`/minor`3`、HEAD`e2a0db2`的Stage9C-1/11A combined候选；exact普通三叉戟、config v3五色菜单和滚动修复已有自动/构建/安装证据，尚无三叉戟/颜色/alpha/rollback/滚动/专服玩家结论。
- 两个基础参考值已完成实测并冻结；潜行、自然 `0.20s` 慢尾巴、跳跃落地尾巴、最终归零、可见反向跨 `P=0.34` 瞬时 snap、低速补按不清自然尾巴及阶段 7A 右键同 tick 已经过观察。
- 首轮视觉测试已确认保留疾跑动态 FOV 投影，不做补偿。
- `15° / DYNAMIC 0.40` 已完成视觉冻结；本轮只为框线增加 `FULL + TARGET_REGION_PREVIEW` 模式门控，不改其已验收尺寸。
- 客户端外观子集可从菜单即时预览并保存；玩法菜单只暂存下一次完整启动值，当前 live revision 不变。
- 阶段7A白点/红叉实际标记与开关/时长菜单已实现；Stage9B/9C-1只有`projectileCount > 0`的`FIRED`显示一次基础方向白点。Stage11A的五个颜色已接入严格`#AARRGGBB`事务菜单；实际渲染、alpha、rollback与鼠标交互仍待玩家验收。
- 基础参考值完成不等于默认手感、急停判定或实际动作随机已经定稿。

## 仍需实机验收

1. 阶段 8 普通实体攻击：服务器隐藏目标只受击一次；MISS/框外不偷打中心实体，也不出现双挥手或错误攻击冷却。
2. 阶段 8E 连续挖掘：普通生存按住左键连续至少 8 个相同方块，成功块后不应再出现稳定约 5 tick 的固定空拍；每块仍只抽一次，当前块移动中不重抽，下一块按当时速度重抽。
3. 阶段 8 清理矩阵：提前松手、换目标、换槽/工具、转镜头、超距、方块消失、`/tp`、重生和断线/重进后均不遗留旧 lease。
4. 简短回归阶段 7A 普通右键：普通方块只放一个、标记和框内/框外正常、急停同一瞬间不慢一拍。
5. `PIERCING_WEAPON / STAB` 与 `ATTACK_RANGE` 特殊物品（若测试环境有）保持原版并且不进入普通主动作标记；客户端实体 attack callback 与至少一个模组物品另行验收。
6. F3 服务端快照对账 Shift 卡边、梯子、鞘翅、击退、流体、船、矿车与其他载具；阶段 4 客户端-only 真连接、远程只读页与专服拒绝路径。
7. Stage10候选的自然停车与反向键急停音对照，以及碰撞、外力、空中、载具、落地残留和未知物理静默边界。
8. 按`TESTING_GUIDE.md`完成一次combined批次：exact普通三叉戟生存/创造/Loyalty/低蓄力/临界损坏、Riptide与子类BYPASS、短弓回归、Stage11A五色/alpha/rollback/持久化/鼠标滚动与fallback；最后开启F3做固定短序列并完全退出。任何未执行项保持未验收。

## 后续缺口

- 不依赖 Mod Menu 的独立入口、五色之外的高级配置菜单和连接中玩法热重载。
- Stage11A五色/alpha/rollback/持久化/鼠标交互与完整视觉矩阵。
- Stage9B/9C-1/10/11A完整单人有序测试、专服与网络条件验收。
- 9C-1以外的一般一次性右键物品、弩/即时投射物与持续使用动作接管；Riptide/spin与三叉戟子类当前明确`BYPASS`，`PROJECTILE_USE`仍关闭。
- 阶段 7A 的专服、复杂物品 BYPASS 与模组 callback 实机兼容性验收。
- Fabric 之外的 NeoForge / Forge 移植。

## 下一验收点

Stage8E旧安装版与核心简测证据保持历史边界。Stage9B包隔离修复后的基础弓玩家/日志证据已经同步，但完整有序与专服仍未完成。当前`e2a0db2`的Stage9C-1/11A combined JAR已经clean build、结构验证、归档并一次性安装；下一验收点是`TESTING_GUIDE.md`中的combined批次。玩家需报告异常并在全部操作后回复`Stage9C-1/11A按顺序测完，游戏已关闭`；三叉戟、颜色、alpha、rollback、鼠标滚动/焦点和专服在收到对应证据前仍为未验收。Codex只读日志对账，绝不启动游戏。
