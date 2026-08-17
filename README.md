# MyGO

MyGO 把 CS 风格的“速度决定精度”规则应用到 Minecraft 的通用交互层，同时保持玩家镜头和原版移动不变。

当前开发目标：

- Minecraft Java Edition 26.2
- Fabric Loader 0.19.3
- Java 25
- 客户端与服务器完整模式；客户端单独安装时只提供外观

## 当前进度

阶段 0～7A 已完成对应代码与集成服务器实机验收。阶段 7A 的空手交互与普通 `BlockItem` 放置已由服务器按隐藏准心结算；“可见准心已经急停收准、同一瞬间放置仍沿用旧扩散”的一 tick 时序差也已修复并由用户复测正常。

阶段 8A～8D 的普通左键、实体攻击和连续挖掘基线已经构建并安装；用户随后实机确认右键回归、当前块锁定和未挖完换目标正常，但发现普通生存成功挖掉一块后，下一块仍有可感知停顿。阶段 8E 已在该基线上加入“无感连续挖掘流水线”：限定路径中有意取消原版生存成功破坏后的 5 tick 间隔，并至多预测启动下一块。用户已做一次简短实机检查，确认核心连续挖掘手感“完全可行”；但尚未执行测试指南中的完整长序列、创造/清理/左右键回归与事后日志对账。下列“已实现”只表示源码或已有证据对应的层级，不把这次简测扩大为整阶段实机验收：

2026-08-18，Stage 9C-1 exact原版三叉戟普通投掷与 Stage 11A 五色菜单已形成一份**原子候选**。代码 HEAD 为 `e2a0db2d7d09ac667d59d2cdb14999b5e093080b`（文档中使用短提交 `e2a0db2`）；最终整树 review 的唯一 Important 滚动问题已由该提交关闭。fresh `clean build --rerun-tasks` 实际执行 `compileJava` 与 `compileClientJava`，解析全部 XML 得到 89 个套件、503 项测试、`0 failures / 0 errors / 0 skipped`。唯一 playable JAR 为 `610,256` 字节、SHA-256 `DAB6E6FAB84E0FF862A13329560D9D3D9A3132403E3C835B5F06BAD72CEDE2F8`、344 条目、0 嵌套 JAR、common 源客户端引用 0；`MixinPackageIsolationTest` 2/2 通过。

安装前两次只读 CIM 门禁均确认 `PCL2.exe` 与目标实例/Minecraft client Java 进程为 0。旧安装包（`586,096` 字节、SHA-256 `82C147FEAE06236D56F29BCC3AA8301EC3F73E1C5197504831B4015BCC4F9CEF`）已复制并校验到 `../旧版/2026-08-18--Stage9C1-Stage11A安装前-82C147FE/mygo-0.1.0.jar`；combined JAR 已一次性安装到命名测试实例，安装大小/哈希与构建一致，`mods` 下活动 `mygo*.jar` 恰为 1。Codex 未删除旧包、未启动 Minecraft。

包含代码基线 `e2a0db2`、候选文档及审查收尾的公开候选提交 `e7980ba9a27f53aea21b0c967b5a4d5df3c35acb` 已普通快进到公开 [`main`](https://github.com/Kuroneko2020/mygo)。功能分支 Actions [`32053890170`](https://github.com/Kuroneko2020/mygo/actions/runs/32053890170) 与 `main` Actions [`32054441312`](https://github.com/Kuroneko2020/mygo/actions/runs/32054441312) 均成功；本条后续公开证据记录不改变上述代码基线、JAR或安装状态。

Stage 9B 的旧“一箭阻断”已经由玩家与日志共同解除：玩家已看见修复后的箭，并确认移动、低蓄力和无箭行为正常；日志包含 `FIRED`，且移动释放有非零 hidden offset。弓使用时原版自带减速仍按**释放瞬间真实速度**决定精度，用户接受这一设计，不做速度补偿。Stage 9C-1 将协议升级为 `1.3`，以 bit 11 的 `TRIDENT_RELEASE` 原子加入 required bundle；只接管正在使用的 exact 原版 `TridentItem` 普通投掷，任意 spin-attack effect（含 Riptide/激流）、`TridentItem` 子类和非使用状态完整 `BYPASS`。Stage 11A 将 config 升级到 v3，并在菜单中实现 CS主体/中心点、CS边框、目标框、成功marker、失败marker五个严格 `#AARRGGBB` 编辑器及事务预览/保存/回滚；`e2a0db2` 还修复 style/boolean toggle 重建后滚动位置归零。以上三叉戟、五色、alpha、rollback、鼠标焦点/滚动及专服行为仍待玩家/专服验收，不能从自动测试或安装外推。

Stage 9B / 10 / 11 已合并为一份 **Fabric 26.2 首轮候选**。该候选此前的最终 `clean build` 执行了 83 个测试套件、456 项测试，`0 failures / 0 errors / 0 skipped`，`compileJava` 与 `compileClientJava` 均成功；玩法 JAR 为 `581,496` 字节，SHA-256 为 `BD41EA167B89F55F39139DC70EADF91484773D0651AE906350F1A2B683F64A84`，无嵌套 JAR。随后安装并完成的首轮玩家检查不能记为整批通过：CS 准心与菜单、急停提示音、左右键和挖掘简测均正常，但精确原版弓无论静止还是移动都无法射出箭，因此 Stage 9B 玩家验收失败。

旧候选的 `latest.log` 显示会话进入 `FULL`、`revision=1`、`caps=0x7ef`，且没有 release 异常；但当时 F3 关闭，日志中没有 `MYGO_RELEASE SENT/RESULT`，所以这些信息不能定位失败发生在客户端发送、服务端结算还是结果回传层。release事务修复随后把本地释放延后到自定义包 `send` 成功之后；修复源码提交为`a6c3fa8cf157bded178d699bc0f68e7876812bc8`，其JAR为`584,251`字节、SHA-256 `CBBB060FBF163F55AD37CF4A7DABACBC8C8ACCA9DF61861C071163117538D9B9`。

2026-08-17 用户完成三箭聚焦复验，三箭仍全部无法射出。该会话实际记录了连续的`action=0..8`，九次均被服务端接受、`expectedNext=1..9`，但全部结算为`INTERNAL_ERROR`且`projectiles=0`。阶段化诊断随后闭合根因：在`VANILLA_RELEASE`中，`Projectile.shoot`的Mixin handler直接加载位于`mygo.mixins.json`定义包内的普通`ProjectileDirectionHook`，触发`IllegalClassLoadError`。诊断JAR `6A533493...603041`已作为历史证据归档，不再是当前安装候选。

2026-08-17 当时安装的 Task 1 包隔离修复候选提交为`f6e1f31cc3dc4249bc901dd36782ae75d90ef349`：删除`ProjectileDirectionHook`，让`ProjectileMixin`直接调用公开的`AimActionContext.rotateProjectileDirection(...)`，且`MixinPackageIsolationTest`以明确的RED断言命名该helper并递归禁止定义包及其子包出现未登记类；`Args`仍只读写`0..2`，协议和玩法范围未扩张。递归子包硬化提交`014f7d7dd0b30d6d73c4c2b2e176f0148c5dabb3`已完成，scoped re-review确认两项发现均已修复且无新破坏。最终全量构建为83套件/461项、`0 failures / 0 errors / 0 skipped`，`compileJava`与`compileClientJava`均实际执行；新增测试只改变测试证据，重建玩法JAR保持字节级不变，仍为`586,096`字节、SHA-256 `82C147FEAE06236D56F29BCC3AA8301EC3F73E1C5197504831B4015BCC4F9CEF`，328条目、0嵌套JAR、common源码客户端引用为0。安装前目标Minecraft/PCL2进程为0；旧诊断包已归档，修复候选已复制到命名测试实例，构建/安装大小与SHA-256一致，活动MyGO JAR为1个。Codex没有启动游戏。当时仅授权的一箭测试后来已经完成并转化为上方 Stage 9B 玩家证据；本段哈希继续作为历史记录，不代表当前安装包。

- 当前协议为 major `1` / minor `3`。Stage 9C required 在 Stage 9B 的 `RELEASE_USE` 基础上原子增加 bit 11 `TRIDENT_RELEASE`，`COUNTER_STOP_SOUND` 仍 optional，`PROJECTILE_USE` 仍关闭。exact 原版 `BowItem` 与 exact 原版普通 `TridentItem` release 共享原有 FIFO/actionId、一次原版释放和投射物方向 hook；任意 spin/Riptide、三叉戟子类、弩、食物和其他未接管物品完整 `BYPASS`。
- Stage 10 在服务端维护“完全松键、只受可预测地面摩擦”的 ghost：仅当真实玩家因连续可解释的自身推动武装、有效反向操作使实际速度至少早一个服务器 tick 进入精准区时发送一次成功事件。自然停车、ghost 同 tick 到阈值、碰撞/外力、空中、载具、落地残留和未知物理均静默。`COUNTER_STOP_SOUND` 只作为 optional capability 广告；客户端仅按本地开关与音量播放 `minecraft:ui.button.click`，不广播给附近玩家。
- Stage 11A 源码候选把客户端配置升级为 format v3，五个持久化颜色已接入菜单并严格使用 `#AARRGGBB`；合法值才更新预览，非法 raw 输入与上一合法 draft 隔离，Done 门禁和 Cancel/Esc/外部换屏/保存失败完整回滚已由自动测试覆盖。独立入口、连接中玩法热重配和其余高级参数仍未完成；五色实际渲染、alpha、rollback、鼠标滚动/焦点、攻击指示器与 fallback 仍需玩家验收。

- [x] 26.2 Fabric 工程骨架
- [x] 纯 Java 精度参数与校验
- [x] 地面移动、空中、落地恢复和总扩散数学
- [x] 中心偏置随机采样
- [x] 单元测试
- [x] 实测 26.2 原版稳定冲刺速度：`0.28062 block/tick`
- [x] 实测 26.2 原版普通跳跃初始竖直速度：`0.42000 block/tick`
- [x] 客户端准心静态编译原型与首轮基础视觉验收
- [x] 潜行 `0.15` 首轮手感验收
- [x] 自然停车 `0.20s` 独立指数尾巴、跳跃落地尾巴与最终归零实机复验
- [x] 有效反向制动跨入 `34%` 精准区时可见准心瞬时收准；按键本身仍不能绕过高速下限
- [x] `15°` 地面最大扩散与 `DYNAMIC / 0.40` 当前方块表面框线首轮实机验收
- [x] 26.2 精确动作入口与 `APPLY / BYPASS / ADAPTER` 边界冻结
- [x] 服务器玩法/客户端外观独立配置文件、校验、迁移和备份恢复
- [x] 确定性 actionId/moveSeq/token/快照协议纯内核
- [x] Fabric 配置阶段握手、配置同步与 `FULL / VISUAL_ONLY / DISABLED`
- [x] 原版组件配置页、客户端外观即时预览/保存与下一次启动玩法配置
- [x] Mod Menu 20.0.1 可选入口；未捆绑、未设为 MyGO 强依赖
- [x] 配置菜单保存/回滚、集成服务器 `FULL`、本地 `VISUAL_ONLY / DISABLED` 实机验收
- [x] 服务器已应用位移、支撑、精度状态、`moveSeq` 与短缓存的非破坏性诊断链
- [x] 同维传送、重生、换维度、载具/采样边界与服务器位置纠正清状态、旋转并同步 authority epoch；原版传送重发不会重复旋转
- [x] 相对视角隐藏偏移、普通方块/实体射线、方块有效区与保守降级共享内核
- [x] F3 开启时非取消式观察有效左/右键边界，由双端独立重算；结果同时显示并写入可机器解析的 `MYGO_DIAG` 日志
- [x] 阶段 6A 结构化日志实机对账：双端偏移、方向、方块/MISS 射线与 authority 边界全部一致
- [ ] 客户端-only 真连接、专服拒绝与服务器特殊支撑实机验收
- [ ] 不依赖 Mod Menu 的独立菜单入口
- [x] authority 边界原子同步新 seed、epoch 与从 0 开始的真实 actionId；快照先到时动作先 fail-closed，正式边界包到达后恢复
- [x] 空手和精确 `BlockItem` 普通右键共用一个 token，服务端用同一条隐藏射线执行主手/副手、实体/方块/物品 fallback
- [x] 已接管右键延后到本客户端 tick 的移动、输入和 tick-end 包之后发送；服务端按最近已接受的方向做不改写常规状态的动作时刻精度结算
- [x] 同服务器 tick 的动作精炼只做即时阈值判断，下一个服务器 tick 才推进 `50 ms` 恢复；快速转向不会跨过最近方向伪造急停
- [x] 框内成功显示白点，射空、框外或原版动作不消费显示红叉；默认 `0.12s`，开关和时长已接入菜单
- [x] 弓弩、投射物、食物、桶、工具、特殊 `BlockItem` 子类及其他复杂物品显式 `BYPASS`，继续完整走原版
- [x] 阶段 7A 集成服务器实机验收：无重复放置、框内/框外结算、移动偏移、标记、边界及急停同一瞬间放置均正常
- [ ] 阶段 7A 专服与至少一个模组物品兼容性验收
- [x] 阶段 8A 左右键共享一个有界 `END_CLIENT_TICK` FIFO，按物理进入顺序分配全局 actionId；authority/session 边界统一清队列
- [x] 阶段 8A Primary attempt/result、挖掘结束 payload、pending/active lease、幂等 replay 与 compare-and-clear 状态
- [x] 阶段 8B 普通左键由服务器隐藏射线一次决定实体、方块 permit、MISS 或有效区拒绝；实体攻击只执行一次
- [x] 阶段 8C BLOCK permit 后只调用一次原版 `START_DESTROY_BLOCK`，后续复用原版 `continue / STOP / ABORT` 与预测 ACK；同一方块不重抽
- [x] 阶段 8C 历史基线会在当前方块结束并经过原版 destroy delay 后，让下一块按当时权威速度新建 token 和偏移
- [x] 阶段 8D `PRIMARY_ATTACK + MINING` 与相关 play channel 原子广告、要求和注册；任一基础设施缺失即 fail closed
- [x] `PIERCING_WEAPON / STAB` 与带 `ATTACK_RANGE` 组件的特殊主手物品整次 `BYPASS`，不以普通单目标射线近似
- [x] 阶段 8 历史基线 `clean build`：57 个套件、269 项测试全部通过；JAR `434,355` 字节，SHA-256 `139CC2C2DA24E31CDBF849B8EB71EB0872AC734194E3AD1714A6A7DDDBD27EED`
- [x] 历史阶段 8 基线已安装；用户实机确认普通右键、当前块锁定及未挖完换目标正常，并定位到成功破坏后的块间停顿
- [x] 无感流水线 wire 已升级为协议 minor `1`，新增 `MINING_PIPELINE`、exact `predecessorActionId` 与 BUSY/RETRY/MISMATCH 结算；声明旧 Stage 8 能力但缺少新位的旧 `FULL` 端点必须拒绝协商
- [x] 普通生存成功破坏后，8E 候选只在本地隐藏射线预测为框内 `BLOCK` 时发送 predecessor attempt，并在发送/commit 后预测调用下一块 vanilla START；本地 MISS、实体、框外或未解析不会消耗流水线 actionId
- [x] 流水线最多超前一块；匹配结果直接提升为正式 lease，不重复 START；不匹配、权限拒绝或延迟状态以服务器纠正为准
- [x] 创造模式、失败破坏、方块未挖完时换目标和特殊物品 `BYPASS` 保持既有节奏；取消 5 tick 只作用于普通生存成功完成路径，因此连续吞吐有意高于原版
- [x] 无感流水线候选 `clean build`：61 个套件、309 项测试全部通过，`0 failures / 0 errors / 0 skipped`
- [x] 无感流水线候选 JAR 为 `482,718` 字节，SHA-256 `2AB26F4FD8DD4B7F2784EBE766902E1A534051D6A3B4F847505176ED3FB40915`；旧阶段 8 安装版已按 `139CC2C2` 归档，新候选已安装且构建/安装哈希一致
- [x] 无感流水线核心路径简测：普通生存成功破坏后顺势进入下一块，用户反馈完全可行
- [ ] 无感流水线候选的完整集成服务器肉眼序列与事后日志对账
- [x] Stage 9A 纯核心：最小刚体旋转保持投射物长度/夹角，严格 `AimActionContext` 以 owner身份、栈顶和线程隔离动作
- [x] Stage 9A 生命周期自动测试：正常嵌套、异常恢复、无效 open、乱序/重复 close和跨线程隔离均 fail closed
- [x] Stage 9A `clean build`：63个套件、326项测试全部通过；JAR `489,860`字节，SHA-256 `02BFAF791D2C2719F2B5E8AF2D382D748A1970ED889BA903E020F49C911CB8F8`，未安装且无玩法接线
- [x] Stage 9B 源码候选：精确原版 `BowItem` release、共享 FIFO/actionId、服务端一次原版释放、raw release guard 与 `projectileCount > 0` 的 `FIRED` marker语义已接线；非弓仍 `BYPASS`
- [x] Stage 10 源码候选：服务端自然停车 ghost、保守失效矩阵、optional `COUNTER_STOP_SOUND` 与客户端本地点击音/音量偏好已接线
- [x] Stage 11 核心源码候选：配置 v2、Style 2～5、基础菜单、攻击指示器保留与原版 fallback 已接线；颜色仍为 JSON-only
- [x] 合并候选最终自动验证：83 个套件、456 项测试全部通过；JAR `581,496` 字节，SHA-256 `BD41EA167B89F55F39139DC70EADF91484773D0651AE906350F1A2B683F64A84`；实现与生命周期源码基线为 `9750561`
- [x] 公开候选提交 `28ffb66d00378e48122d5d533d2dc51d3b0e9ede` 已推送到 `main`；GitHub Actions [`build`](https://github.com/Kuroneko2020/mygo/actions/runs/31513129105) 成功
- [x] Stage 9B / 10 / 11 exact JAR已安装到测试实例：活动MyGO JAR为1个，安装哈希与构建产物一致；上一Stage8E版已按`2AB26F4F`归档，Codex未启动游戏
- [x] 首轮单人简测：CS准心/菜单、急停提示音、左右键与挖掘正常；exact原版弓静止/移动均不出箭，Stage 9B 验收失败
- [x] release事务修复候选自动验证：提交`a6c3fa8`，release相关11套件/61项与全量83套件/460项通过，双端编译成功，独立复审READY
- [x] 构建并安装release修复候选：`584,251`字节，SHA-256 `CBBB060F...538D9B9`；旧故障包已按`BD41EA16`归档，安装哈希一致且活动MyGO JAR为1个
- [x] 三箭聚焦复验完成：三箭仍全部不出；会话中的`action=0..8`全部为服务端`INTERNAL_ERROR`、`projectiles=0`
- [x] 历史诊断候选已归档：83套件/462项，SHA-256 `6A533493...603041`；其`VANILLA_RELEASE`堆栈闭合`ProjectileDirectionHook`的Mixin定义包`IllegalClassLoadError`根因
- [x] 构建并安装包隔离修复候选：Task 1 `f6e1f31`经独立复审；递归子包硬化提交`014f7d7`的scoped re-review确认两项发现均已修复且无新破坏；最终83套件/461项、双端编译，新增测试只改变测试证据，重建玩法JAR保持字节级不变，仍为唯一`586,096`字节JAR（SHA-256 `82C147FE...C4F9CEF`）、0嵌套JAR、归档/安装哈希一致、活动MyGO JAR为1个，无需重新安装
- [x] 修复一箭与扩展弓复验完成：玩家已看到箭，并确认移动射击、低蓄力、无箭均正常；日志对账为`SENT -> RESULT(FIRED)`、`projectileCount=1`，且移动样本存在非零offset。弓拉弦减速后的真实速度继续参与精度计算，用户已确认这是预期设计，不做额外补偿
- [ ] Stage 9B / 10 / 11 完整单人有序验收、日志对账与专服验收

配置保存在 `config/mygo-gameplay.json` 与 `config/mygo-client.json`。安装 Mod Menu 后可从
游戏内打开当前菜单：客户端外观项即时预览并保存；本地玩法项只暂存给下一次完整
启动，不会热改当前会话的配置 revision。当前尚无连接中玩法热重载和不依赖 Mod Menu 的
独立入口；Stage 11A 的五个颜色可在菜单中按严格 `#AARRGGBB` 编辑，其他尚未接入的高级参数仍需关闭游戏后编辑 JSON。**当前 installed combined 候选**使用 major `1` / minor `3`：Stage 9C required 集合在既有 Stage 9 bundle 上
原子加入 `TRIDENT_RELEASE`，另广告 optional `COUNTER_STOP_SOUND` 和诊断能力；`PROJECTILE_USE`不广告。
旧端点缺少 Stage 9C required 位时不能静默进入 `FULL`。阶段 7A普通右键、阶段 8普通左键/挖掘、
Stage 9B exact `BowItem` release 与 Stage 9C-1 exact普通 `TridentItem` release 共用真实权威结算和全局动作顺序，其他复杂物品保持各自
`BYPASS`。F3 开启时，右键写
`MYGO_ACTION v=1`，左键/挖掘写
`MYGO_PRIMARY v=1 event=SENT/RESULT/MINING_END`，流水线候选另记录 predecessor、预测目标与
匹配结果；玩家只需按测试指南观察并依次操作，无需读 F3 或手抄数据，关闭游戏后再由 Codex
读取 `latest.log` 对账。

完整设计见 [`../MYGO_DESIGN_SPEC.md`](../MYGO_DESIGN_SPEC.md)，逐步开发记录与
验证边界见 [`DEVELOPMENT_PROGRESS.md`](DEVELOPMENT_PROGRESS.md)，实机步骤见
[`TESTING_GUIDE.md`](TESTING_GUIDE.md)，严格开发顺序与勾选状态见
[`DEVELOPMENT_PLAN.md`](DEVELOPMENT_PLAN.md)。

26.2 动作接入证据见
[`ACTION_ENTRY_RESEARCH.md`](ACTION_ENTRY_RESEARCH.md)，网络生命周期与专服边界见
[`NETWORK_PROTOCOL_RESEARCH.md`](NETWORK_PROTOCOL_RESEARCH.md)。Stage 8E 仍只有一次核心连续挖掘
简测，完整回归尚未完成。Stage 9B 的箭可见、移动/低蓄力/无箭与日志 `FIRED` 证据已经形成，但完整有序回归与专服仍未完成。Stage 9C-1/11A combined 候选虽已构建、归档并安装，三叉戟普通投掷/激流与子类 `BYPASS`、五色和 alpha、事务 rollback、鼠标滚动/焦点以及专服行为仍必须按测试指南实机验证；不能从
自动测试外推玩家手感、专服行为或模组兼容性。

## 构建

```powershell
.\gradlew.bat build
```

构建产物位于 `build\libs`。

## 许可

暂定 All Rights Reserved，发布前可再选择正式开源许可证。
