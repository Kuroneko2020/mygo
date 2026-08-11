# Stage 10 急停成功提示音设计

## 目标

提示音只证明玩家的有效反向操作让实际水平速度比“同一时刻完全松键、只受可预测原版地面摩擦”的影子至少早一个服务器 tick 进入精准区。仅按反向键、仅进入 `34%`、自然停车或碰撞停车都不够。

## 阈值与状态

- 精准阈值 `P = 0.34 * referenceSpeed`。
- 重置阈值 `R = 0.36 * referenceSpeed`。
- 纯状态机：`UNARMED -> ARMED -> BRAKING -> COOLDOWN`。
- `UNARMED` 只有连续、与速度同向的玩家世界坐标移动意图把自身速度推到 `R` 以上才武装；被动速度不能武装。
- `ARMED` 检测到相对上一权威水平速度的有效反向世界输入时建立 ghost。
- ghost 从反向冲量生效前的上一权威速度开始，每 tick 只乘服务器捕获的原版地面摩擦倍率，不加入玩家输入。
- `actual <= P && ghost > P` 才成功；ghost 同 tick或更早进入 `P` 都静默失败。
- 成功或失败后进入 `COOLDOWN`；只有新的自身移动再次超过 `R` 才重新武装。

## 保守失效矩阵

以下任一条件立即静默清候选，不发送事件：

- 空中、梯子/悬挂、鞘翅、游泳、载具、落地残留罚、潜行慢走。
- 水平碰撞、方块边缘探针拒绝、外力/受伤/爆炸标记、传送、纠正、换维、重生。
- tick/实体/root vehicle/维度不连续。
- 摩擦倍率非有限或不在 `(0, 1]`。
- 第三方物理导致观测速度与可预测自然影子出现无法解释的突变。

原则是宁可漏报，不把自然停车或外力误报为急停。

## 服务端采样

- 新建独立 `CounterStopSoundSample` 和 `CounterStopSuccessDetector`，不改变当前准心 snap 使用的 `CounterStopDetector`。
- 采样复用 `AuthoritativeMovementSample` 的服务端已接受速度、世界输入和 support；额外捕获水平碰撞、外力/受伤标记与脚下方块摩擦倍率。
- 运行态按 PacketContext/连接隔离，在 canonical END_SERVER_TICK 采样一次；动作时刻 preview 不触发声音。
- authority/session boundary 和断线全部 reset。

## 网络与客户端

- 使用已预留 `ActionCapability.COUNTER_STOP_SOUND`；服务器和客户端广告，但不作为 Stage 9 原版弓玩法的 required 位。
- `CounterStopSuccessS2C(configRevision, authorityEpoch, successSequence)`：每个 epoch 的 sequence 从零递增。
- 客户端只接受当前 ready authority 下严格递增的 sequence；重复、旧 revision/epoch均忽略。
- 只有 `FULL + COUNTER_STOP_SOUND`、客户端外观总开关、提示音开关和音量均允许时播放。
- 首版冻结为本地 `minecraft:ui.button.click`，基础音量 `0.35`、pitch `1.80`，再乘配置的 `[0,1]` 音量；不向附近玩家广播。
- 客户端-only `VISUAL_ONLY` 和 `DISABLED` 不播放。

## 自动验收

- W→S、A→D、斜向与转身后世界输入可以成功。
- 自然松键、同 tick、低速 tap、W+S 零输入、垂直输入不成功。
- 草地/冰面使用各自摩擦；ghost 同 tick进入阈值不响。
- 碰墙、外力、空中、载具、潜行、boundary、未知摩擦全部静默。
- 每次成功只发送/播放一次；重复包、旧 epoch、偏好关闭、音量零不播放。
- 当前准心 snap 和自然恢复测试保持不变。

