# MyGO 26.2 Fabric 顺序开发计划

> 最后更新：2026-08-18
> 当前执行点：Stage9B基础弓路径已有玩家/日志证据；HEAD`e2a0db2`的Stage9C-1/11A原子候选已完成89套件/503项、双编译、JAR结构、旧包归档和combined安装。当前只按`TESTING_GUIDE.md`执行combined玩家批次；三叉戟、五色、alpha、rollback、鼠标滚动/焦点、完整回归和专服仍未验收。阶段8E仍只有“核心连续路径简测可行”，完整长序列、边界回归与日志对账尚未完成。Codex不启动游戏。
> 玩法规则以 [`../MYGO_DESIGN_SPEC.md`](../MYGO_DESIGN_SPEC.md) 为准；实现证据与历史结果见 [`DEVELOPMENT_PROGRESS.md`](DEVELOPMENT_PROGRESS.md)。

## 状态规则

- `[x]`：源码已经实际接入，并至少通过与风险相称的静态检查或单元测试。
- `[ ]`：尚未实现、只有字段/骨架、或仍需单独完成的实机验收门槛。
- “已实现”“已构建”“已安装”“已实机验收”分别记录，不能互相替代。
- Codex 不启动 Minecraft、`runClient` 或 `runServer`；实机项目由用户验收。
- 每个阶段完成后更新本文件和 `DEVELOPMENT_PROGRESS.md`，再按编号进入下一阶段。
- 安装候选前由 Codex 自行检查 Minecraft/Fabric 进程、目标文件和哈希；旧 JAR 先归档。
- 每个阶段统一经过：相关单测 → `clean build` → JAR/哈希检查 → 文档更新 → 必要的用户实机验收。

## 阶段 0：工程、研究与纯数学基础

- [x] 建立 Minecraft 26.2 / Fabric / Java 25 工程与 common/client source set。
- [x] 固定模组 ID、构建流程和不启动游戏的验证边界。
- [x] 调研 CS2 移动不精准度、精准阈值、空中罚与急停手感，并记录与 MyGO 的差异。
- [x] 实现并校验 `34%` 精准阈值、`95%` 地面封顶和 `x^0.25` 移动曲线。
- [x] 实现 `15° / tan(15°)` 地面移动最大扩散与总 slope 上限。
- [x] 实现稳定潜行 `movementScale=0.15`。
- [x] 实现自然停车 `0.20s` base-10 尾巴；有效反向制动在精准区外使用 `0.08s` 快速追随，合法跨入 `34%` 时瞬时清除地面尾巴，且客户端/服务器复用、真实速度罚保持硬下限。
- [x] 实现空中基础罚、竖直速度罚、落地残留与总扩散封顶数学。
- [x] 实现中心偏置采样 `radius = U × totalSlope`，不修改玩家镜头。
- [x] 实现方块有效区 `OFF / DYNAMIC / FIXED` 数学和参数校验。
- [x] 实现共享 `VoxelShape` 表面解析、缩框和 `accepts()` 判定工具。
- [x] 阶段 0 当时共有 7 个测试套件、40/40 单元测试通过；当前累计结果见 `DEVELOPMENT_PROGRESS.md`。

完成定义：以上纯 Java 规则可由客户端和未来服务端共同复用；数学完成不代表实际动作随机已经实现。

## 阶段 1：客户端视觉、参数校准与冻结

- [x] 客户端按玩家实际位置差逐 tick 采样速度，不直接把按键意图当速度。
- [x] 两次实测冻结平地稳定冲刺速度 `0.28062 block/tick`。
- [x] 两次实测冻结普通跳跃初始竖直速度 `0.42000 block/tick`。
- [x] 实现玩家与 `root vehicle` 的客户端空中/支撑分类代码。
- [x] 实现真实碰撞支撑、流体、铁轨和 `#mygo:vehicle_support` 扩展标签。
- [x] 实现原版准心四臂动态扩散，并保留攻击冷却指示器。
- [x] 实现第一人称限制及第三人称、观察者、F3 三维准心的原版回退。
- [x] 实现中心点绘制代码路径并持久化外观偏好；“关闭动态四臂后仍独立显示中心点”的完整接线留到阶段 11。
- [x] 实现 F3 速度峰值锁存、精度状态和 `pressure / side / mode` 调试 HUD。
- [x] 用户实机确认静止、普通移动、腾空、落地残留和 Shift 卡方块边缘的基础表现。
- [x] 用户实机确认潜行 `0.15` 手感正常。
- [x] 用户复验独立 scale 的自然停车：先快速缩小、再有慢尾巴，最终严格归零；跳跃落地尾巴保持正常。
- [x] 用户复验有效反向制动跨入 `34%` 精准区时瞬时收准；低速补按反向键不得清掉自然尾巴。
- [x] 用户决定保留疾跑动态 FOV 投影，不做反向像素补偿。
- [x] 实现当前中心射线单表面的世界空间有效区预览框。
- [x] 框线复用原版触及距离和深度遮挡，按实际 `VoxelShape` 面片绘制。
- [x] 主动使用弓、弩、三叉戟或 `#mygo:ranged_aim_items` 时隐藏框线。
- [x] 完成 `DYNAMIC / 0.65` 首轮实机观察：其余行为正常，但最小框过大，该数值被退回。
- [x] 把动态最小边长收紧到 `0.40`，有效面积从 `42.25%` 降至 `16%`；完成构建并安装。
- [x] 用户复验 `DYNAMIC / 0.40`，确认框大小正常。
- [x] 冻结首版 `15°` 与动态最小边长 `0.40` 默认值。

完成定义：`0.40` 最小框和现有视觉回归通过，默认视觉参数不再在动作协议开发期间漂移。梯子、鞘翅和载具的最终验收统一放到阶段 5 的服务端权威实现后，避免用客户端预测冒充最终玩法结论。

## 阶段 2：26.2 接入勘察与配置数据层

- [x] 查清并记录 26.2 客户端左击、右键、挖掘、蓄力释放和投射物的最小接入点。
- [x] 查清并记录 26.2 服务端对应包处理、射线、距离、遮挡与动作资格校验入口。
- [x] 为每类动作确定唯一 token 分配点、唯一服务器执行点、原动作取消方式和防双执行规则。
- [x] 明确主副手 fallback、换手和食物等非方向性物品的 `APPLY / BYPASS` 规则。
- [x] 锁定右键拒绝语义：目标型动作在有效区外被拒绝后必须终止，不能借普通 `Item.use` fallback 绕过；非方向性物品显式 `BYPASS` 且不显示落点标记。
- [x] 查清 Fabric 网络生命周期、集成服务器/专服边界和 dedicated server 类加载限制。
- [x] 确定最小 Mixin/事件方案；不在本阶段接管真实动作。
- [x] 把服务器玩法配置与客户端外观配置拆成独立数据模型。
- [x] 实现配置文件加载、保存、默认值、格式版本和迁移入口。
- [x] 实现玩法总开关、左键随机、右键随机和全部精度参数。
- [x] 实现 `OFF / DYNAMIC / FIXED`、动态边长和固定边长配置。
- [x] 实现 CS 准心、原版动态扩散、中心点、框线、点击标记和提示音的客户端偏好数据。
- [x] 加载时拒绝或安全修正 NaN、Infinity、非法阈值顺序、负 slope 和非法边长。
- [x] 为配置默认值、加载、迁移和所有权规则补单元测试。

完成定义：配置数据层可独立工作并有测试。其后的首轮有限菜单已能即时保存客户端外观、暂存下一次启动玩法配置；连接中玩法热重载和完整图形菜单仍未完成。

## 阶段 3：共享权威状态与确定性动作协议内核

- [x] 定义共享 `AccuracySnapshot`、`moveSeq`、`actionId`、`actionKind` 和 `AimToken` 数据结构。
- [x] 锁定跨 JVM 一致的 hash/PRNG，并添加固定向量测试。
- [x] 定义 `sessionSeed + actionId + actionKind` 的确定性采样规则。
- [x] 定义动作对移动快照的引用、TTL、ring buffer 长度和浮点 epsilon。
- [x] 定义重复 `actionId` 幂等、缺号/倒序/跨越拒绝和安全重同步状态机。
- [x] 定义重生、换维度、断线、重新握手时的状态清理。
- [x] 定义配置 revision，使动作 token 明确绑定服务器配置版本。
- [x] 纯协议内核在配置 revision、运行模式或总开关边界变化时清空快照、序列和长动作 token，并强制旋转会话种子；当前没有开放连接中的配置热重载入口。
- [x] 为正常、重复、乱序、过期和重同步路径补纯 Java 测试。

完成定义：协议算法可以在无 Minecraft 运行环境下由两端得到相同结果，但还没有发送网络包或执行动作。

## 阶段 4：握手、配置同步与运行模式

- [x] 定义协议版本、能力位和兼容规则。
- [x] 能力位按动作类型逐项启用；尚未开发的动作即使处于 `FULL` 也保持原版 `BYPASS`。
- [x] 实现 `FULL / VISUAL_ONLY / DISABLED` 状态机。
- [x] 只有双端握手成功且服务器玩法开启时进入 `FULL`。
- [x] 客户端单装或未协商玩法时，外观开启进入 `VISUAL_ONLY`，外观也关闭进入 `DISABLED`；协议不兼容且服务器要求玩法时由服务器明确拒绝。
- [x] `VISUAL_ONLY` 禁止动作 token、隐藏射线、框线、点击标记和急停音，只保留准心外观。
- [x] 同步服务器玩法配置和 revision；普通客户端只能只读服务器玩法项。
- [x] 单人集成服务器与专服使用同一协议抽象。
- [x] 专服启用玩法时拒绝缺失或协议不兼容的客户端，并给出明确原因。
- [x] 静态验证 dedicated source set 不引用或打包加载客户端渲染类。
- [ ] 用户实机验收集成服务器 `FULL`、客户端-only `VISUAL_ONLY`、外观关闭 `DISABLED` 和专服拒绝路径。
  - [x] 本地集成服务器 `FULL`、玩法关闭后的 `VISUAL_ONLY` 与外观关闭后的 `DISABLED`。
  - [x] Mod Menu 菜单保存、Cancel/Esc 回滚与恢复默认值。
  - [ ] 客户端-only 真连接、远程只读页与专服缺失/不兼容客户端拒绝。

完成定义：双端模式边界先于任何实际动作接管生效，客户端-only 不会误改玩法。

## 阶段 5：服务端权威速度、支撑与精度快照

- [x] 服务端从服务器已应用的玩家/载具位移生成 `AccuracySnapshot`，不使用客户端自报速度或空中状态。
- [x] 实现递增 `moveSeq`、authority epoch 校验和短期快照缓存。
- [x] 服务端与客户端复用同一移动、潜行、恢复、空中和落地残留纯状态机。
- [x] 服务端实现玩家脚底真实支撑、梯子、游泳、鞘翅、击退等分类代码候选。
- [x] 服务端实现 `root vehicle` 速度与船、矿车、坐骑支撑规则代码候选。
- [x] 复用原版 `getLastClientMoveIntent()` 世界坐标输入，与上一服务器已应用速度做点积，并用服务端世界碰撞探针保守门控反向恢复候选。
- [x] 客户端继续按服务器同步配置预测准心，并在 F3 接收只读服务器快照用于对账。
- [x] 同维传送、重生、换维度和服务器纠正接入显式生命周期 reset/epoch 旋转；重复生命周期钩子在新基线前幂等，原版待确认传送重发不重复旋转。
- [x] 载具、实体或 tick 连续性等内部边界同样发送 `AuthorityBoundaryS2C`；客户端严格按 revision/递增 epoch 清旧快照、同步 runtime epoch 并清精度预测。
- [x] 用户实机确认集成服务器 F3 快照持续递增，普通地面为 `air=false/SOLID_GROUND`。
- [ ] 实机对账普通地面、Shift 卡边、梯子上下端、跳跃、坠落、鞘翅、游泳和击退。
- [ ] 实机对账船、矿车、坐骑和多乘客。
- [ ] 确认集成服务器与专服产生一致的精度快照。

完成定义：服务器能够权威重算动作时刻的完整精度状态，之后才允许接管动作。

## 阶段 6：隐藏射线与方块有效区权威内核

- [x] 建立不改变动作的 F3-only 双端诊断链：使用跨同一连接单调递增的独立 `probeId` 与同一 `moveSeq`，双端独立重算偏移、方向和射线；等待实机对账。
- [x] 实现相对视角的隐藏方向；只锁定相对 slope 偏移，按当前视角基重算世界方向，绝不修改真实镜头。
- [x] 精确接入 `Minecraft.startAttack()` 与 `startUseItem()` 的单一外层资格通过点；Mixin 为 client-only、`require=1`、不可取消且不写 `hitResult/yaw/pitch`。
- [x] 阶段 6 当时增加独立 `HIDDEN_RAY_DIAGNOSTIC` 能力位；真实动作能力当时有意保持关闭，后续已分别在阶段 7A 与阶段 8 原子开放。
- [x] 正式动作现经统一动作队列按每次物理 attempt 分配 token，再由隐藏射线决定实体、方块或 miss；诊断 probe 仍保持独立序列。
- [x] 普通射线诊断保留动作时眼睛起点、方块/实体各自触及距离、`OUTLINE/NONE`、方块遮挡、严格更近实体优先、世界边界和原版 miss 语义。
- [x] 客户端只预测，服务器按会话种子、独立 probe 号和权威快照重算 slope、偏移和方向；F3 分开显示数学方向差与世界射线目标差。
- [x] 为每次成功发送、每次通过身份校验的结果和每次真实 authority epoch 推进写入稳定的 `MYGO_DIAG v=1` INFO 记录；玩家按固定顺序测试后由 Codex 读取 `latest.log` 自动对账，无需手抄 F3 数值。
- [x] 双端使用共享 `VoxelShape` 表面解析和方块有效区参数。
- [ ] `VoxelShape` 无法解析时采用明确的保守降级并限频记录，不能让模组方块永久不可操作。
- [x] 诊断结果对无法解析的 `VoxelShape` 返回显式 `UNRESOLVED_FALLBACK`；正式动作接管前仍需加入限频日志并落实保守放行。
- [x] 共享射线只评价首先命中的目标及其自身有效区；框外不会继续对后方方块二次射线。
- [x] 射空不吸附、不寻找替代目标、不在同一探针中重抽。
- [x] 定义固定 wire ID 的诊断结果、命中指纹、有效区状态和拒绝原因；服务器缓存最近 64 个结果用于幂等 replay。
- [ ] 为距离、遮挡、相邻方块、框外、射空和不穿透补测试。
- [x] 已覆盖稳定视角基、确定性偏移、身份校验、严格距离比较、各面/半砖/空 shape、payload、序列、缓存和客户端对账状态；真实世界遮挡与相邻方块仍待实机。
- [x] 诊断对账完成前不取消原动作，也不显示伪造的白点/红叉。
- [x] 用户按固定顺序完成 26 次探针实测；结构化日志确认双端 offset/direction、方块/MISS 目标与有效区一致，F3 关闭不分配 probe，传送/重生各自只推进一次 epoch。
- [x] 用户明确确认肉眼所见的左右键、放置和挖掘仍完全走原版；阶段 6A 的结构化日志与玩家可见验收均已通过。

完成定义：非破坏性双端诊断完全一致，隐藏射线和命中区已有可供下一阶段使用的服务器权威结果。

## 阶段 7：普通右键竖切与实际点击标记

- [x] 一次右键的实体 → 方块 → 物品 fallback 共用一个 token。
- [x] 主副手 fallback 不重复采样。
- [ ] 支持实体交互、方块交互、`useOn`、一次放置和非投射/非蓄力的一次性 `Item.use`；当前 7A 仅为空手和精确 `BlockItem`，一般一次性物品尚未开放。
- [x] 投射物、蓄力、长动作、特殊 `BlockItem` 子类和未知模组物品在后续阶段前显式 `BYPASS`，不能提前宣称已兼容。
- [x] 右键随机关闭时偏移严格为零，但协议序列仍保持一致。
- [x] 服务端复核距离、遮挡、目标、动作资格、配置 revision、authority seed/epoch 与严格 actionId。
- [x] 已接管右键在客户端本 tick 的输入/移动/tick-end 包之后发送；服务端只用 vanilla 已接受的运动与视角解析动作时刻精度。
- [x] 同 server tick 只做 `elapsed=0` 的阈值精炼，`baseline+1` 才推进 `0.05s`；自然停止不重复衰减，快速转向不跨过最近方向伪造急停。
- [x] 服务端发送包含 `actionId`、接受/拒绝、真实命中指纹和隐藏方向的结算事件。
- [x] 接受显示白点、拒绝显示红叉，默认持续 `0.12s`。
- [x] 射空红叉使用隐藏方向的屏幕投影，不伪造方块落点。
- [x] 标记只在权威动作结果之后出现，不提前泄露随机点。
- [x] `VISUAL_ONLY` 和 `DISABLED` 不显示框线或结算标记。
- [x] 集成服务器实机确认普通右键无重复交互/放置、标记与有效区正常，成功急停同一瞬间放置不再残留旧偏移。
- [ ] 专服仍需验收无重复交互、重复放置或两端目标分歧。

完成定义：普通单次右键形成第一个完整玩法竖切，框内/框外和白点/红叉开始由服务器真实结算。

## 阶段 8：普通左键与连续挖掘 token 生命周期

> 状态边界：8A～8D 的源码接线、能力原子开放、`clean build`、产物哈希、归档和安装均已完成；当前尚未完成用户实机验收。以下 `[x]` 不能解释为游戏内通过。

### 8A：协议、状态机与统一动作队列

- [x] 左右键共用一个有界 `END_CLIENT_TICK` FIFO，按物理进入顺序保存；actionId 只在 flush 到该动作时分配，避免两个独立 flush 重排全局序列。
- [x] 统一 FIFO 每次只处理 flush 开始时已有的批次；回调中新入队动作留到下一 tick，队列满时 fail closed。
- [x] 阶段 7A `ClientSecondaryUseController` 已迁移到共享队列，SecondaryUse wire、结算与日志形状保持不变。
- [x] 新增独立 `PrimaryActionAttemptC2S / PrimaryActionResultS2C / PrimaryMiningEndedS2C` wire、固定 codec 与客户端/服务端状态。
- [x] 冻结 `QUEUED → IN_FLIGHT → PENDING_START → ACTIVE → WAITING_END/COOLDOWN` 生命周期；pending/active/end 均按完整 lease 身份 compare-and-clear。
- [x] 覆盖 FIFO 顺序、重入批次、replay、pending release、身份不匹配、authority/session 清理及随机关闭仍消耗序号的窄测试。

### 8B：单次隐藏主动作

- [x] `startAttack()` 在原版通用资格通过、中心目标分类前成为唯一可取消普通左键 router；特殊物品先由共享 policy 决定是否 `BYPASS`。
- [x] 服务端一次隐藏射线决定 `ENTITY / BLOCK / MISS / OUTSIDE`；实体攻击只由服务端认可目标执行一次，不再补发中心 attack 包。
- [x] `BLOCK` 结果只创建一枚与 `BlockPos + face + token` 绑定的 START permit，不在自定义 attempt 里提前调用原版 START。
- [x] raw entity attack 与无 permit/错 permit 的 raw START 均有服务端防绕过 guard；权威结果驱动白点/红叉及 `MYGO_PRIMARY v=1` 日志。
- [x] 左键随机关闭仍走完整 authority/actionId 链，只把偏移严格置零。

### 8C：原版预测兼容的连续挖掘

> 本小节记录已构建的历史阶段 8 基线；其中“等待 destroy delay 排空”已由下面的 8E 当前决定覆盖，但保留作为问题来源和回滚证据。

- [x] 客户端收到 BLOCK permit 后，对隐藏目标恰好调用一次原版 `MultiPlayerGameMode.startDestroyBlock`；服务端只放行精确匹配的一枚 `START_DESTROY_BLOCK`。
- [x] START 成功后 permit 原子转为 active lease；后续只对锁定块调用原版 `continueDestroyBlock`，`STOP/ABORT` 也只接受同一 lease。
- [x] 未授权、错目标或错阶段的原版挖掘包会 ACK 其预测 sequence、拒绝并同步相关方块，防止客户端裂纹/预测永久卡住。
- [x] 同一块锁定一次 token、相对 offset 与 sampled slope；每 tick 只按当前 yaw/pitch 重投影并复核仍首先命中该块，移动速度变化不会给当前块重抽。
- [x] 当前块结束且原版 destroy delay 排空后，持续按住左键才创建下一次合法 attempt；下一块按那一刻的权威速度重新采样。
- [x] 已处理结果前松手、客户端 START 失败、瞬挖/创造、delayed finish、方块破坏、目标丢失、转镜头、超距、换槽/工具和内部异常。

### 8D：能力原子开放与边界清理

- [x] `SERVER_CAPABILITIES / CLIENT_CAPABILITIES` 已同时广告 `PRIMARY_ATTACK + MINING`，玩法开启时 `STAGE8_REQUIRED` 同时要求两者；普通左键 bundle 不存在半开放模式。
- [x] `MyGoServerPrimaryActionRuntime` 已注册；JOIN 同时验证 `AccuracySnapshot / AuthorityBoundary / SecondaryUseResult / PrimaryActionResult / PrimaryMiningEnded` play channel，基础设施不完整时断开而不是降级放行。
- [x] `VISUAL_ONLY / DISABLED` 不取得 gameplay capability，左键、右键和挖掘仍完整按原版处理。
- [x] `PIERCING_WEAPON / STAB` 与主手含 `ATTACK_RANGE` 组件的特殊物品整次 `BYPASS`；客户端、raw guard 与服务端执行使用同一 policy，不用普通单目标射线近似。
- [x] 客户端 authority boundary、快照 fallback、JOIN、断线和 fallback 会先停止本地 owned mining prediction，再清共享 FIFO、queued/in-flight、pending/active、cooldown、结算与标记状态。
- [x] 服务端传送/纠正、换维度、重生和采样 authority 边界先以 `AUTHORITY_BOUNDARY` 结束 lease，再清 pending/active/replay runtime；断线直接清连接状态。
- [x] 阶段 8 `clean build` 成功：57 个套件、269 项测试，0 failures/errors/skipped。
- [x] 阶段 8 最终候选 JAR 为 `434,355` 字节，SHA-256 `139CC2C2DA24E31CDBF849B8EB71EB0872AC734194E3AD1714A6A7DDDBD27EED`；阶段 7A 已归档，新 JAR 已安装且哈希一致。
- [x] 用户实机确认阶段 7A 右键回归、当前块一次锁定及未挖完换目标正常；普通生存成功破坏后的下一块停顿未通过，并进入 8E 修复。

清理矩阵：

| 触发 | 客户端 | 服务端 | 下一次动作 |
|---|---|---|---|
| 未收到结果前松开左键 | 标记 queued/in-flight 已松手；若后来得到 BLOCK permit，不把旧方块留在活动状态 | result 仍按原 actionId 结算，不重复执行 | 等原版下一次物理 attempt |
| START 失败、方块先消失或方块类型改变 | 停止本地预测并清 pending/active | 以 `START_REJECTED / BROKEN` 结束 lease并同步 | 原版允许时重新 attempt |
| 转开视角、隐藏射线不再首先命中、超距 | 发送 ABORT/停止 continuation并清 lease | `TARGET_LOST / OUT_OF_RANGE`，取消原版 destroying/delayed 状态 | 当前仍按住时等合法下一 attempt |
| 换槽、换工具或组件变化 | 立即结束 owned mining；旧结果不得重新激活 | `TOOL_CHANGED`，旧 permit/lease 失效 | 新物品按其 policy 重新判定 |
| 正常挖掉当前块 | 等 `MINING_END(BROKEN)` 与原版 destroy delay | 只结束当前 lease，不把下一块复用旧 token | 下一块按当时速度新 token/新偏移 |
| `/tp`、服务器纠正、换维、重生、采样断点 | 先停预测，再清 FIFO 与所有动作状态 | 先结束 lease，再旋转 authority tuple并清 runtime | 新 epoch 从 actionId 0 恢复 |
| 断线、JOIN、fallback | 清完整会话状态与反馈 | 清连接 runtime | 重新握手后才可分配动作 |
| 运行时异常或身份不匹配 | fail closed；不得沿中心目标补发 | ACK/同步拒绝的挖掘预测，结束旧 lease | 不复用不确定状态 |

完成定义：源码已满足“实体攻击和连续挖掘均使用权威隐藏射线；挖掘每块一次、失败按原版 attempt 重试”。玩家可见完成仍以构建后的实机验收为准。

### 8E：普通生存无感连续挖掘流水线（已构建安装，核心简测通过，待完整验收）

> 玩家语义：普通生存成功挖掉当前块后，有意取消 vanilla `destroyDelay = 5` 并至多预测启动下一块，因此连续吞吐会高于原版。创造模式、失败、方块尚未挖完时换目标和 `BYPASS` 路径不改。

- [x] 协议升级到 minor `1`，追加 capability bit 10 `MINING_PIPELINE`；Stage 8 required/advertised 集合同时要求该位，旧 Stage 8 `FULL` 不能静默兼容。
- [x] `PrimaryActionAttemptC2S` 追加 exact `predecessorActionId`，普通动作使用 `-1`；新增 primary-only、无 resolved aim 的 `REJECTED_PREDECESSOR_BUSY / RETRY / MISMATCH`。
- [x] 服务端 predecessor 状态独立于 64 项全局 replay LRU；BUSY 不 claim，正常 `BROKEN + retry=0` 后第一枚合法 successor 一次性 claim，replay 保持幂等。
- [x] 客户端加入完整身份的单块超前状态机和副作用协调器；发送顺序为 `reserve → build/predict → sync slot → remember → send attempt → commit → vanilla START`，发送失败不得 START 或消费 actionId。
- [x] 只有本地隐藏射线预测为有效区内 `BLOCK` 才发 predecessor attempt；本地 MISS、实体、框外或未解析时不发包、不消费流水线 actionId，等待 exact旧 END 后回到普通 held 门槛。
- [x] 普通生存 exact成功完成才清 vanilla 5 tick；创造、失败、未完成换目标和一击路径之外的普通节奏保持既有行为。
- [x] 最多一枚 speculative successor；预测块若在 RESULT 前瞬碎，也必须等待自身 RESULT/END，不能继续预测第三块。
- [x] 匹配的服务器 BLOCK 结果提升现有预测而不二次 START；位置/face/权限或 predecessor 结果不匹配时回滚，服务器结果始终优先。
- [x] exact旧 END 只清旧 lease，不能误停当前 speculative target；松手、换槽/工具、转向、authority/session boundary 继续按完整身份 fail closed。
- [x] 最终 primary/secondary/protocol 相关回归为 24 个套件、117 项；全量为 61 个套件、309 项，全部 `0 failures / 0 errors / 0 skipped`。
- [x] `clean build` 成功；玩法 JAR `482,718` 字节，SHA-256 `2AB26F4FD8DD4B7F2784EBE766902E1A534051D6A3B4F847505176ED3FB40915`。
- [x] 旧阶段 8 安装 JAR 已归档到 `../旧版/2026-08-11--阶段8部分实机验收但块间停顿版-139CC2C2/`；新候选已安装到测试实例，安装哈希与构建产物一致，活动 MyGO JAR 只有 1 个。
- [x] 用户完成简短实机检查，确认普通生存核心连续路径完全可行、没有此前的可感知块间停顿。
- [ ] 用户完整肉眼确认普通生存至少 8 块无固定空拍、创造限速、未完成换目标和全部清理/左右键回归，并完成日志对账。

8E 清理与纠正摘要：

| 情况 | 客户端预测 | 服务器/最终结果 |
|---|---|---|
| 普通生存成功挖掉旧块，下一次本地隐藏射线为框内 BLOCK | 清 5 tick，发送 exact predecessor 后预测 START 一块 | exact predecessor gate 与隐藏射线均通过才正式接纳；否则纠正 |
| 本地预测为 MISS、实体、框外或未解析 | 不发 predecessor、不消耗流水线 actionId、不预测 START | 等 exact旧 END，之后回到普通 held attempt |
| 创造、失败或方块未挖完时换目标 | 不走 8E 清 delay/超前分支 | 保持阶段 8 基线和原版节奏 |
| BUSY | 停止预测，不显示普通红叉，不刷 SENT | exact旧 END 后最多用新 actionId重试一次 |
| RETRY/MISMATCH、目标或 face不一致 | exact停止/回滚 speculative target | 以服务器 terminal outcome、permit和方块同步为准 |
| speculative块先完成 | 不允许再超前第三块 | 等该 successor 自己的 RESULT/END 完成闭环 |

完成定义：8E 现已达到“核心简测通过、待完整验收”的无感连续挖掘候选；只有用户完成全部肉眼序列和日志对账后，才能写成整阶段游戏内通过。

## 阶段 9：投射物、蓄力与长动作

### 9A：隐藏方向刚体旋转与严格动作上下文（纯核心已完成）

> 证据边界：本小节只有纯 Java 源码、单元测试和静态编译；没有注册 payload、capability、Mixin 或 runtime，没有安装新 JAR，也没有新的玩家可见行为。

- [x] 实现 `AimDirectionRotation`：把权威 forward 刚体旋转到隐藏方向，保持任意弹丸向量长度和多弹丸间夹角。
- [x] 零/非有限/反平行端点 fail closed；零弹丸向量仍保持零。
- [x] 实现严格作用域化的 `AimActionContext`，只允许当前线程、栈顶 frame、对象身份相同的 owner读取。
- [x] 正常嵌套遮蔽/恢复、异常退出、无效 open、重复 close、同线程乱序 close与跨线程误用均有独立测试。
- [x] 最后一 frame关闭使用 `ThreadLocal.remove()`；乱序关闭清整栈，错误线程不能消费 owner线程的关闭权。
- [x] 完整规格与 TDD过程记录在 `docs/superpowers/specs/2026-08-11-stage9a-aim-action-context-design.md` 和 `docs/superpowers/plans/2026-08-11-stage9a-aim-action-context.md`。
- 边界：Stage 9A 的完成不能把 `PROJECTILE_USE / RELEASE_USE` 从 `BYPASS` 改成已支持。

### 9B：原版弓释放竖切（修复后基础玩家路径已有证据，完整有序/专服仍待验收）

> 本小节中的协议minor 2与“三叉戟BYPASS”是Stage9B形成时的历史边界；当前Stage9C-1协议1.3与exact普通三叉戟范围见下一小节。

- [x] 协议一次升级为 major `1` / minor `2`，Stage 9 required 原子加入 `RELEASE_USE`；`PROJECTILE_USE`保持关闭。
- [x] 增加独立 release attempt/result、exact replay，并接入阶段 8 既有全局动作 FIFO/actionId。
- [x] 首轮客户端候选只发送一枚自定义释放事务并抑制 raw `RELEASE_USE_ITEM`，但过早结束本地拉弓；该候选已由实机证明会使exact原版弓静止/移动均无法出箭，不能作为完成项沿用。
- [x] 将release恢复为不可拆分事务：共享FIFO到队首后重验同一hand与同一`ItemStack`身份/组件，只有自定义包`send`成功返回后才执行一次本地释放；最新服务器快照暂缺时保留拉弓并在下一客户端tick重试。源码提交`a6c3fa8cf157bded178d699bc0f68e7876812bc8`；release相关11套件/61项、全量83套件/460项和双端编译均通过，独立复审READY。
- [x] 从该提交完成干净构建并安装：玩法JAR为`584,251`字节、SHA-256 `CBBB060FBF163F55AD37CF4A7DABACBC8C8ACCA9DF61861C071163117538D9B9`；旧故障包归档到`../旧版/2026-08-12--Stage9B首轮弓无法出箭版-BD41EA16/`，安装哈希一致、活动MyGO JAR为1个，且安装前Minecraft/PCL2进程为0。
- [x] 只在 `FULL + RELEASE_USE + ACTION_AUTHORITY_SYNC` 且使用精确原版 `BowItem` 时接管；弩、三叉戟、食物、模组弓等非精确原版弓整次 `BYPASS`。
- [x] 服务端在严格 `AimActionContext` 内调用一次原版 `player.releaseUsingItem()`，异常路径清 context并缓存终态。
- [x] 在原版 uncertainty之前整体旋转每枚投射物基础方向，保持 power、uncertainty与多箭角差。
- [x] 冻结 marker语义：只有 `projectileCount > 0` 的 `FIRED` 显示一个基础隐藏初始方向白点；低蓄力、无箭、`NOT_FIRED`及拒绝/错误不显示误导标记。
- [x] 源码中覆盖低蓄力、无箭、多箭、replay、authority/session boundary、防双箭/双扣及非弓 raw release放行边界。
- [x] 完成合并候选最终自动验证：83 个套件、456 项测试全部通过；`compileJava / compileClientJava` 成功，玩法 JAR 为 `581,496` 字节、SHA-256 `BD41EA167B89F55F39139DC70EADF91484773D0651AE906350F1A2B683F64A84`。
- [x] 首轮安装版完成部分实机：CS准心/菜单、急停提示音、左右键与挖掘简测正常；exact原版弓静止与移动均不出箭，因此Stage 9B玩家验收失败。
- [x] 三箭聚焦复验完成但仍失败：玩家观察三箭全部不出；日志中`action=0..8`全部被接受并连续推进，却均为`INTERNAL_ERROR`、`projectiles=0`，故障已定位在服务端release执行内部。
- [x] 构建并安装历史诊断候选：失败阶段覆盖`STATE_CHECK / AIM_RESOLUTION / CONTEXT_OPEN / VANILLA_RELEASE / SCOPE_COUNT / SCOPE_CLOSE / RESULT_BUILD`并输出完整异常堆栈；其`VANILLA_RELEASE`堆栈闭合Mixin定义包普通helper的`IllegalClassLoadError`根因。该JAR `6A533493...603041`已归档。
- [x] 最小修复：删除`ProjectileDirectionHook`，`ProjectileMixin`直接调用`AimActionContext.rotateProjectileDirection(...)`，保留`Args 0..2`映射；递归子包包隔离RED/GREEN与mutation-sensitive测试、独立复审、最终83套件/461项、双端编译、JAR结构和安装哈希均通过。`014f7d7` scoped re-review确认两项发现均已修复且无新破坏；新增测试只改变测试证据，重建JAR保持字节级不变，当时安装SHA-256为`82C147FE...C4F9CEF`。
- [x] 包隔离修复后玩家已看见箭，并确认移动、低蓄力、无箭行为正常；日志有`FIRED`，移动`FIRED`包含非零hidden offset。弓自带减速按释放瞬间真实速度参与精度是用户接受的设计，不补偿。
- [ ] 多箭、完整Stage7A/8回归、断线/replay/网络条件与专服验收；上述基础证据不能升级为整阶段通过。

### 9C-1：exact原版三叉戟普通投掷（原子候选已构建安装，待玩家/专服）

- [x] 协议升级为major`1` / minor`3`；bit 11 `TRIDENT_RELEASE`同时加入`STAGE9C_TRIDENT`广告与`STAGE9C_REQUIRED` required bundle，`COUNTER_STOP_SOUND`仍optional，`PROJECTILE_USE`仍关闭。
- [x] 共享`ReleaseUseItemClassifier`仅把正在使用的exact原版`TridentItem`且不存在任意spin-attack effect时分类为普通投掷；Riptide/激流等任意spin effect、`TridentItem`子类、非使用状态整次`BYPASS`。
- [x] exact普通三叉戟复用Stage9B既有FIFO/actionId、同hand与`ItemStack`身份/组件重验、`reserve -> remember -> send -> local release -> commit`、raw guard、replay缓存与一次原版release。
- [x] 保持原版`TridentItem.releaseUsing -> spawnProjectileFromRotation -> shootFromRotation -> Projectile.shoot(DDDFF)`；只旋转uncertainty前方向参数0～2，不改蓄力门槛、速度、uncertainty、耐久、附魔、统计、声音或实体构造。
- [x] 最终源码提交`e2a0db2`已通过整树review/fix；fresh clean build为89套件/503项、0 fail/error/skip，双编译实际执行；JAR `610,256`字节、SHA-256 `DAB6E6FAB84E0FF862A13329560D9D3D9A3132403E3C835B5F06BAD72CEDE2F8`、344条目、0嵌套、common客户端引用0。
- [x] 2026-08-18 旧`82C147FE...C4F9CEF`安装包已归档到`../旧版/2026-08-18--Stage9C1-Stage11A安装前-82C147FE/`并验hash；combined JAR已安装，构建/安装大小与hash一致，活动MyGO JAR为1，Codex未启动游戏。
- [ ] 生存静止/移动普通投掷、低蓄力、临界损坏、创造、Loyalty、Riptide有效/无效环境、marker/日志和专服验收。

### 9C：其他原版动作与适配边界（9C-1以外仍待后续授权）

- [x] 9C-1 exact原版三叉戟普通投掷在释放瞬间采样；激流/spin effect与子类明确`BYPASS`，玩家/专服证据仍按上节未勾选。
- [ ] 雪球、末影珍珠和类似即时投射物在实际使用时采样。
- [ ] 弩在实际发射瞬间采样，而不是装填完成时采样。
- [ ] `use / useOn / releaseUsing / finishUsing` 读取同一动作上下文。
- [ ] 单次多弹丸共享 MyGO 基础偏移，同时保留物品自身的弹丸分布。
- [ ] 自动完成型长按动作按完成边界重新采样。
- [ ] `onUseTick` 连射和持续射线不冒充自动兼容，留给适配 API。
- [ ] 实机验收每一种原版动作和至少一个使用标准调用链的模组物品。

完成定义：9A 只完成内部安全基座；只有 9B/9C 对应协议、动作接线和实机验收完成后，原版蓄力释放与投射物才可宣称遵守“作用那一瞬间决定偏移”。

## 阶段 10：急停成功判定与提示音

- [x] 服务端实现精准阈值 `P=0.34`、重新武装阈值 `R=0.36` 的独立迟滞状态机。
- [x] 使用处理后的世界坐标移动意图；只有连续、可解释的自身同向推动跨过 `R` 才能武装，被动高速或一帧输入不能武装。
- [x] 在首个有效反向冲量前，从上一权威速度建立无玩家输入的自然减速 ghost。
- [x] ghost使用服务器捕获的原版方块摩擦与玩家 friction/air-drag属性；非有限、越界或未知物理 fail closed。
- [x] 只有 `actual <= P && ghost > P` 才成功；实际玩家必须比 ghost至少早一个服务端 tick进入精准区。
- [x] 自然停车、ghost同 tick、碰墙、外力/击退、传送、服务器纠正、空中、载具和落地残留均静默。
- [x] 第三方移动物理或观测突变无法可靠解释时保留速度扩散，但只清急停音候选。
- [x] 服务器按 epoch递增 sequence发送一次成功事件；`COUNTER_STOP_SOUND`只作为 optional capability，不削弱 Stage 9 required门禁。
- [x] 客户端只按本地偏好播放 `minecraft:ui.button.click`，基础音量 `0.35`、pitch `1.80`，再乘 `[0,1]`配置音量；不向附近玩家广播。
- [x] 完成合并候选最终自动验证：同一合并树 83 个套件、456 项测试全部通过；音效能力仍为 optional。
- [ ] 实机验收普通地面、冰面、斜向急停、转身后 W、碰墙、击退和网络延迟。

完成定义：只有玩家操作确实比自然停车更快时才播放一次提示音。

## 阶段 11：完整准心外观与配置菜单

- [x] 给现有中心点绘制路径接入持久化开关；关闭动态四臂后仍可独立显示。
- [x] 在第一人称正常 HUD场景实现 CS准心替换原版四臂；第三人称、观察者、F3三维准心及原版要求回退时保留原版/隐藏 fallback。
- [x] 实现 Style 2 动态分离、Style 3 完全动态、Style 4 静态、Style 5 Legacy action pulse。
- [x] 配置 format顺序迁移到 v3，保留长度、粗细、间距、T型、中心点尺寸、ARGB颜色、边框和边框粗细的严格迁移/校验；v2 client只补缺失的outline默认，gameplay v2只升级版本。
- [x] 保留原版攻击冷却指示器的位置与判定，CS外观配置不进入隐藏随机或服务端玩法结算。
- [x] 原版准心动态扩散开关只控制显示，不能把已协商的 `FULL` 玩法降级。
- [x] 首轮菜单实现框线开关、完整大小显示和粗细。
- [x] 在菜单中实现五个精确颜色：CS主体/中心点、CS边框、目标框、成功marker、失败marker；输入严格为`#AARRGGBB`，覆盖完整32位ARGB。
- [x] 五个编辑器保留非法raw文本与上一合法draft的隔离；只有合法值更新预览，Done受门禁；Cancel/Esc/外部换屏/保存失败完整回滚，Reset-then-Cancel回到打开快照，Reset-then-Done保存默认值。
- [x] style/boolean toggle与颜色输入重建保留滚动；提交`e2a0db2`把scroll恢复与颜色焦点恢复解耦，不把旧颜色焦点/光标/选区错误恢复给toggle路径。
- [x] 基础菜单加入 CS开关、style、长度/粗细/gap、T型、中心点、边框、提示音开关和音量。
- [x] 用原版组件实现首轮菜单壳、客户端外观页和玩法页。
- [x] 客户端外观子集即时预览并保存；取消、Esc 或外部换屏会回滚未保存预览。
- [x] 单人菜单把玩法子集暂存给下一次完整启动，不热改当前集成服务器 revision。
- [x] 已握手远程服务器显示同步玩法值且全部只读；未握手服务器明确显示未提供配置。
- [x] Mod Menu 只作为 `compileOnly + suggests` 可选入口，不成为强依赖或捆绑内容。
- [ ] 增加不依赖 Mod Menu 的独立游戏内入口。
- [ ] 实现连接中玩法重配置、revision 更新与安全重握手。
- [ ] 把上述五色之外的其余高级参数接入菜单。
- [ ] 验收第一/第三人称、观察者、隐藏 HUD、F3、不同 GUI Scale、FOV、分辨率和渲染后端。
- [x] Stage11A与Stage9C-1原子候选最终自动验证：提交`e2a0db2`，同一合并树89个套件、503项测试全部通过；客户端与common双编译实际执行；combined JAR结构/归档/安装门禁通过。
- [ ] 玩家确认五色实际渲染、`00/80/FF` alpha（尤其3D目标框）、非法输入隔离、完整rollback、重启持久化、攻击指示器/fallback、鼠标焦点/滚动与resize。

完成定义：用户最初要求的所有开关和 CS 准心外观均可在游戏内配置。

## 阶段 12：兼容 API、稳定性与安全边界

- [ ] 公开最小 `MyGoAim / AimContext` 适配 API。
- [ ] 制作示例适配物品。
- [ ] 提供服务器物品排除标签或 `AimPolicy`。
- [ ] 实现枪械 `APPLY / BYPASS / ADAPTER` 策略，确保只有一个移动扩散所有者。
- [ ] 保留枪械自身散布、后坐力、连射和多弹丸分布。
- [ ] 第三方移动物理无法模拟时保守禁用急停音。
- [ ] 检测常见自定义准心 HUD 重叠并给出提示。
- [ ] 验证异常退出不会污染玩家旋转或 `AimActionContext`。
- [ ] 验证恶意、过期、重复包及断线重连、换维度、重生和服务器纠正。
- [ ] 验证快照、token 和结算缓存没有泄漏或无限增长。
- [ ] 完成专服多人、性能与异常清理验收。

完成定义：标准模组物品默认继承，非标准调用链有明确适配入口和保守降级规则。

## 阶段 13：Fabric 26.2 完整验收与首版冻结

- [ ] 单人集成服务器完整验收。
- [ ] 专用服务器多客户端完整验收。
- [ ] 客户端-only 严格纯外观验收。
- [ ] 完成设计规格第 16 节的全部适用验收项。
- [ ] 完成 dedicated server 启动、断线原因、配置同步和版本不兼容验收。
- [ ] 完成性能、内存、网络包频率和资源清理检查。
- [ ] 冻结首版参数、协议版本、配置格式和兼容 API。
- [ ] 确定正式版本号、许可证、发布说明和可回滚产物。

完成定义：Fabric 26.2 成为可发布、可回滚、经过单人与专服实机验收的基准实现。

## 阶段 14：其他加载器与 1.21.1～26.2 版本线

- [ ] 抽取稳定的 common 数学、状态机、token 和协议数据层。
- [ ] 建立目标 Minecraft 版本与 Fabric/NeoForge/Forge 实际支持矩阵。
- [ ] 优先移植同版本 NeoForge，再评估并移植同版本 Forge。
- [ ] 移植 1.21.1 Fabric。
- [ ] 移植 1.21.1 NeoForge。
- [ ] 移植 1.21.1 Forge。
- [ ] 再按正式存在且加载器支持的版本，从新到旧补齐中间版本。
- [ ] 每个版本/加载器分别适配事件、网络、渲染和动作入口。
- [ ] 每个版本/加载器重新执行单人、专服、动作、投射物和渲染验收。
- [ ] 不能把“能编译”写成“已兼容”或“已实机通过”。

完成定义：目标矩阵中的每个产物均有独立构建、哈希、安装记录和实机验收结论。

## 当前下一步

阶段 2～7A 的既有验收与 Stage8E“核心简测可行、完整回归未完成”的边界不变。Stage9B包隔离修复后的基础弓路径已有玩家/日志证据：看见箭，移动、低蓄力、无箭正常，移动`FIRED`含非零offset；弓自带减速按真实速度参与精度，不补偿。当前安装的是代码 HEAD `e2a0db2` 的 Stage9C-1/11A原子候选：协议1.3/bit11、exact普通三叉戟与任意spin/子类`BYPASS`、config v3与五个严格`#AARRGGBB`事务编辑器、滚动修复均已通过89套件/503项、双编译、JAR结构、归档和安装门禁；combined JAR为`610,256`字节、SHA-256 `DAB6E6FA...CEDE2F8`，活动MyGO JAR为1。当前下一步只按`TESTING_GUIDE.md`完成一批combined玩家测试并完全退出；三叉戟、颜色、alpha、rollback、鼠标滚动/焦点、完整有序回归和专服仍未验收。Codex不启动游戏。
