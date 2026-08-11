# MyGO 26.2 Fabric 网络与运行模式勘察

> 勘察/冻结日期：2026-08-06；阶段 5 更新：2026-08-07
> 目标：Fabric API `0.156.0+26.2`、networking API
> `6.3.3+72073ef09e`、Loader `0.19.3`。
> 边界：基于本地依赖源码/字节码与静态构建；没有启动客户端或专服。

## 1. 冻结结论

MyGO 在 Fabric `CONFIGURATION` 阶段完成强制握手和服务器玩法配置同步，不使用
旧 Login API，也不等玩家进入 `PLAY` 后才拒绝不兼容客户端。

同一套协议覆盖单人集成服务器、LAN 和专用服务器，不写
`isDedicatedServer()` 或 `hasSingleplayerServer()` 分叉。服务器玩法开启时没有
MyGO 配置通道即在进入世界前断开；玩法关闭时允许普通客户端进入。

当前协议 major/minor 为 `1.0`：

- major 必须相同；
- 同一 major 的 envelope 保持可解码；
- minor 功能差异只通过能力位协商；
- `negotiatedCapabilities = server & client`；
- required 位必须同时属于 server offered 位和 client supported 位；
- 尚未实现的动作能力位为零，即使模式为 `FULL` 也严格走原版 `BYPASS`。

## 2. 精确 API 与注册顺序

common/main 初始化顺序：

```text
MyGoConfigs.initialize(...)
MyGoPayloadTypes.register()
MyGoServerProtocol.register()
```

客户端 entrypoint 再注册 `MyGoClientProtocol`。payload codec 必须先于任一 receiver。

本地 26.2 API：

```java
PayloadTypeRegistry.clientboundConfiguration().register(HELLO_TYPE, HELLO_CODEC);
PayloadTypeRegistry.serverboundConfiguration().register(ACK_TYPE, ACK_CODEC);

ServerConfigurationConnectionEvents.CONFIGURE.register((listener, server) -> {});
ServerConfigurationNetworking.canSend(listener, HELLO_TYPE);
listener.addTask(ConfigurationTask task);
ServerConfigurationNetworking.registerGlobalReceiver(ACK_TYPE, (ack, context) -> {});
listener.completeTask(ConfigurationTask.Type type);

ClientConfigurationNetworking.registerGlobalReceiver(
        HELLO_TYPE,
        (hello, context) -> context.responseSender().sendPacket(ack)
);
```

`ConfigurationTask.start(Consumer<Packet<?>>)` 必须使用任务提供的 sender 保持配置任务
顺序。MyGO task 等待 ACK，约 `200 tick` 后超时断开；ACK 与超时通过单终态原子门
互斥，不能一边进入 `FULL` 一边又超时。

## 3. 包流与字段

```text
CONFIGURE
  -> server 检查 Hello 通道
  -> 无通道且玩法开启：断开
  -> 有通道：加入 MyGoHandshakeTask
  -> HelloS2C
  -> client 校验 major/minor、能力位、revision、严格 gameplay JSON
  -> AckC2S 回显 seed + revision
  -> server 校验并原子接受
  -> completeTask
  -> PLAY/JOIN 从同一 Connection 的 PacketContext 激活模式
```

Hello 冻结字段：

```text
protocolMajor / protocolMinor
serverCapabilities / requiredClientCapabilities
sessionSeed / configRevision
versioned gameplayConfigJson (最多 8192 字符)
```

ACK 冻结字段：

```text
protocolMajor / protocolMinor
clientCapabilities
echoedSessionSeed / echoedConfigRevision
resultCode
```

`sessionSeed` 每次连接/重配置重新生成，不使用世界种子、UUID 或持久值。revision
必须为正；零只表示客户端当前没有权威会话。seed 与 revision 任一不匹配即拒绝旧包。

## 4. PacketContext 与生命周期

Fabric 26.2 的 `PacketContext` 存在于每条 `Connection`，内部是带读写锁的
`IdentityHashMap`，会跨 `CONFIGURATION -> PLAY` 保留。因此：

- `SESSION_KEY` 与 `HANDSHAKE_KEY` 都是 common 类中的唯一 `static final` 实例；
- 不能在另一个类用相同 Identifier 再创建 identity key；
- 配置 INIT/CONFIGURE 先清上一轮 session，防止 reconfiguration 沿用旧 `FULL`；
- 配置/PLAY 断线、重连、重生或换维度的动作状态必须清空；
- 服务端不使用 UUID 全局 Map，避免重连串会话和遗漏清理。

服务端 configuration receiver 可以直接完成 Fabric configuration task；不操作世界。
客户端 configuration 回调只校验包、写 `PacketContext` 和回 ACK；配置/断线生命周期
reset 通过 `client.execute(...)` 回到客户端线程。Fabric 26.2 的 play payload receiver 已在
client packetProcessor 线程执行，阶段 5 的精度/epoch receiver 可直接更新客户端状态。

## 5. 三种运行模式

```text
握手成功 && 服务器玩法开启             -> FULL
没有有效 FULL && 客户端外观开启         -> VISUAL_ONLY
没有有效 FULL && 客户端外观关闭         -> DISABLED
```

- `FULL`：使用服务器同步的玩法配置和 revision；只有协商成功的能力位可以执行。
- `VISUAL_ONLY`：只保留本地准心外观；动作 token、隐藏射线、方块有效区框线、
  白点/红叉和急停音全部关闭。
- `DISABLED`：完全使用原版行为与原版准心。
- 普通客户端不能用本地外观开关把专服的 `FULL` 玩法降级；外观开关只影响显示。
- 当前只声明 `TARGET_REGION_PREVIEW`。左击、右键、挖掘、投射物、标记和提示音
  能力均未声明，不能误写成已实现。

## 6. 配置所有权和失败策略

- `mygo-gameplay.json` 由服务器/集成服务器权威拥有，客户端收到的是只读同步副本。
- `mygo-client.json` 只拥有本地显示和声音偏好。
- 首次缺失 gameplay 文件使用默认值并安全写入。
- 主文件损坏但备份有效时恢复备份。
- 主文件和备份同时损坏时保留证据、不覆盖文件，并使用
  `GameplayConfig.safeDisabledDefaults()` fail closed；不能因默认值为开启而意外启用玩法。

## 7. dedicated server 类加载边界

项目保持 `splitEnvironmentSourceSets()`：

- common/server/config/protocol 位于 `src/main/java`；
- networking client、HUD、渲染和 `Minecraft` 客户端类位于 `src/client/java`；
- `fabric.mod.json` 的 `main` 与 `client` entrypoint 分离；
- `src/main/java` 禁止引用 `net.minecraft.client.*`、Fabric client API 或
  `dev.reasonix.mygo.client.*`。

静态检查和 `compileJava / compileClientJava / test / build` 可以证明源码与编译边界；
用户禁止 Codex 启动游戏，因此这不能写成“专服运行时已验收”。

## 8. 阶段 5 PLAY 精度与 authority 边界

当前新增两个 clientbound PLAY payload：

```text
AccuracySnapshotS2C(完整只读精度快照)
AuthorityBoundaryS2C(configRevision, authorityEpoch)
```

- `AuthorityBoundaryS2C` 的 revision/epoch 均必须为正；客户端只接受当前 revision 下严格
  递增的 epoch，清除旧快照和旧准心恢复状态，并推进 `ClientRuntimeState` 的 runtime epoch。
- 显式同维传送、服务器位置纠正、重生和换维会旋转 epoch；实体、root vehicle、维度或 tick
  连续性变化等 `ServerAccuracySession.observe()` 内部 boundary 也发送同一通知。
- 原版 `updateAwaitingTeleport()` 会在客户端未确认时重发同一次传送；生命周期 Mixin 在该重发
  调用期间设置窄范围标志，避免同一待确认传送每次重发都再次旋转 epoch。
- 若 boundary 包未到达，新 epoch 的首个 `AccuracySnapshotS2C` 会作为回退触发同一客户端 reset；
  同 epoch 的迟到/重复包和旧 epoch 快照不会二次 reset。
- 本阶段只同步精度诊断的 epoch，握手 session seed 保持不变。真实动作启用前必须把 seed、
  action 序列与 epoch 做成同一原子 boundary，并为新增强制 PLAY payload 增加正式 capability/minor
  门禁；当前开发候选要求客户端和服务器使用同一 JAR。
