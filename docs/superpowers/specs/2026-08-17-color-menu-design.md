# Stage 11A 颜色菜单设计

## 目标与边界

本批把目前只能修改 JSON 的五项客户端颜色接入现有“客户端外观”滚动页：

| 菜单项 | 配置字段 | 默认显示值 |
| --- | --- | --- |
| CS 准心主体 | `csCrosshair.colorArgb` | `#FF00FF00` |
| CS 准心边框 | `csCrosshair.outlineColorArgb`（新增） | `#FF000000` |
| 方块有效区框线 | `frameColor` | `#CC55FFFF` |
| 操作成功标记 | `acceptedMarkerColor` | `#EEFFFFFF` |
| 操作失败标记 | `rejectedMarkerColor` | `#EEFF5555` |

每项使用严格的 `#AARRGGBB` 文本输入；`AA` 就是透明度，不再增加一套重复的透明度滑块。合法修改即时更新色块和 live 客户端外观，Done 原子保存，Cancel、Esc、外部换屏和保存失败沿用现有完整回滚语义。

本批不增加独立于 Mod Menu 的入口，不实现连接中玩法热重载，不修改玩法语义、隐藏准心、随机算法、capability 或 revision。由于当前 `ConfigFormat.CURRENT_VERSION` 同时约束客户端磁盘配置、玩法磁盘配置和握手中的 gameplay JSON，配置 v3 会与同批 Stage 9C-1 的协议 `1.3` 原子发布；不能把它描述成 wire 无变化。旧端点缺少新的 Stage 9C required bundle 时不能进入当前 `FULL`。也不把中心点、框线粗细、标记形状等其他高级参数顺带纳入。

## 方案选择

采用“精确 ARGB 文本框 + 透明棋盘色块”。它与用户指定的 `#AARRGGBB` 一致，能复制粘贴精确数值，也能直接看出 alpha 的效果。

没有选择四通道滑块：它占用滚动页空间大，精确复现颜色慢；没有实现完整取色器：它需要新的二维拾色、键盘无障碍和焦点模型，明显超出本批范围。JSON 继续使用现有 32-bit signed integer 表示，菜单只负责在人类可读的十六进制和完整 32 位之间无损转换。

## 配置模型与迁移

当前四项颜色已经是任意 32-bit ARGB。CS 边框却由 `CsCrosshairLayout.OUTLINE_ARGB` 固定为不透明黑色，因此 `CsCrosshairConfig` 新增 `int outlineColorArgb`，推荐字段顺序为：

```text
style, length, thickness, gap, tStyle, centerDot, centerDotSize,
colorArgb, outline, outlineColorArgb, outlineThickness
```

配置格式从 v2 升为 v3：

- client v2→v3：若 `csCrosshair.outlineColorArgb` 不存在，补 `0xFF000000`，其他值逐位保留。
- gameplay v2→v3：只把 `formatVersion` 升为 3，数据形状和语义不变。
- v0/v1 仍沿既有链逐级迁移，最后经过 v2→v3；不增加跳跃迁移。
- v3 编码继续把颜色写成 signed JSON integer。例如 `#FFFFFFFF` 写为 `-1`，不改成字符串，也不破坏已有配置字段。
- v3 解码要求 `outlineColorArgb` 是精确 32-bit integer；缺失、null、浮点数、字符串或越界整数均拒绝。所有 `int` 位型都合法，包括 alpha 为 `00` 的完全透明色。

`CsCrosshairLayout` 删除硬编码边框色，outline 绘制命令改用 `config.outlineColorArgb()`；绘制顺序仍是边框在前、主体在后。该变化只改变颜色来源，不改变几何、裁剪、样式或动态间距。

## 组件与职责

### `ArgbHexCodec`

新增一个不依赖 Minecraft/Fabric 的纯转换器，职责仅有：

- `format(int)`：始终返回大写、补零后的 `#AARRGGBB`。
- `parse(String)`：只接受 `#[0-9A-Fa-f]{8}`，使用 unsigned 32-bit 解析后按位转换为 Java `int`。
- 返回明确的合法值或格式错误，不把非法输入悄悄截断、trim、补 alpha 或当作旧值。

### `ClientAppearanceDraft`

继续以现有 immutable `original/current` 结构作为唯一合法配置草稿，并补五个字段级更新方法：

- `withCsColor(int)`
- `withCsOutlineColor(int)`
- `withFrameColor(int)`
- `withAcceptedMarkerColor(int)`
- `withRejectedMarkerColor(int)`

每个方法只替换目标字段，保留其他 CS、框线、marker、声音和打开页面时的 rollback snapshot。`reset()` 仍生成完整 v3 默认配置，同时保留原始取消快照。

### 屏幕内编辑状态

`ClientAppearanceConfigScreen` 额外持有五个 screen-local 编辑状态，每个状态包括 raw text、最近一次合法 ARGB 和可选错误。raw text 不进入配置 record；只有成功解析的值才能写入 `ClientAppearanceDraft`。

这层状态必须跨 `rebuildWidgets()`、窗口 resize 和其他开关导致的控件重建保留，避免输入到一半时文本、焦点含义或错误被意外重置。屏幕还要保存当前聚焦的颜色字段、光标位置和选择范围，并在重建后尽力恢复同一编辑位置；首次打开、Reset、保存失败回滚时，统一从对应有效配置重新生成规范化字符串并清除旧焦点快照。

可提取一个不依赖 Minecraft 的 `ArgbEditorState`，让“非法中间态不污染合法 draft”的规则可以单元测试；Minecraft 屏幕只负责焦点、渲染和调用现有 `preview()`。

## 菜单交互

颜色控件插入现有滚动页的语义位置，不新建子页面：

1. CS 主体颜色放在 CS 几何参数之后。
2. CS 边框颜色紧跟现有 outline 开关。
3. 方块框线颜色紧跟框线粗细。
4. 成功色、失败色紧跟 marker 时长。

每一行包含翻译后的名称、文本框和小型色块。色块先绘制明暗棋盘，再叠加当前合法 ARGB；因此半透明和完全透明都能辨认。非法输入时保留最近一次合法色块并加红色错误边框，不能用错误文本伪造预览。

颜色值是可预先配置的持久化偏好，所以即使 CS、outline、框线或 marker 当前关闭，颜色文本框仍可编辑；关闭状态只决定世界/HUD 是否消费该颜色，不会隐藏值或制造“字段已禁用但 Done 又被非法字段阻塞”的死角。

文本编辑规则：

- 初始内容和重建后的内容统一显示 `#AARRGGBB`。
- 接受大小写十六进制；保存或重新打开后规范化为大写。
- 不接受 `#RRGGBB`、`AARRGGBB`、`0xAARRGGBB`、空白、前后空格、非十六进制字符或额外字符。
- 文本框长度上限设为 32 个字符，让常见错误形式完整留在框内并被拒绝；超过 32 字符的输入可以被控件截到 32 字符，但截断后的内容必须继续作为非法文本，绝不能截成恰好合法的九字符颜色。

每次文本变化按以下顺序处理：

1. 保存 raw text。
2. 严格解析。
3. 合法：清除此字段错误，通过字段级方法更新 draft，调用现有 `runtime.applyAppearance(draft.toConfig())`，刷新色块和 Done 状态。
4. 非法：记录字段错误，不修改 draft，不调用 live preview，保留上一合法颜色并禁用 Done。

这样用户逐字输入时可以短暂处于非法中间态，但世界中的实际外观始终是一份完整合法配置。合法值对 CS、当前方块框线和当前/后续 marker 的渲染立即生效；菜单中的色块为五项颜色提供始终可见的即时预览。

## 校验、错误与事务

- 任一颜色字段非法时，字段旁显示本地化错误“必须是 #AARRGGBB（AA 为透明度）”，Done 不可用；Reset 和 Cancel 始终可用。
- 一个字段非法不阻止继续编辑其他字段，但其他字段的合法修改仍只更新合法 draft；最终必须全部合法才能保存。
- Reset：draft 切换到完整默认值，五个 raw text 规范化为默认颜色，清除所有格式错误并立即预览；Cancel 仍回到打开页面前的 original，而不是 Reset 后的值。
- Cancel、Esc、外部换屏：调用现有 `rollbackPreview()`，一次性恢复打开页面前包括五项颜色在内的完整配置，不写磁盘。
- Done：只有所有字段合法时才把完整 draft 交给现有 `ClientConfigManager.save`。成功后立即保留该配置并返回父页。
- IO 或严格配置保存失败：记录完整异常，恢复 original 的 live appearance，重新生成 original 的规范文本，保持页面打开并显示既有保存失败提示；不得只回滚颜色或留下半套预览。
- 透明度 `00` 是合法的明确选择，不警告、不自动提高；色块棋盘负责说明其结果可能完全不可见。

## 渲染与权限边界

- CS 主体与中心点继续共用 `colorArgb`；outline 开启时使用新的 `outlineColorArgb`。
- 方块框线继续通过 `frameColor` 进入现有 line vertex；实现验收需确认所用 render pipeline 保留 alpha 混合，而不能只验证整数传递。
- 成功点和失败叉继续分别读取 `acceptedMarkerColor`、`rejectedMarkerColor`；形状、时长、队列和权威结算语义不变。
- `runtime.applyAppearance` 只替换客户端外观 snapshot，不发送包、不改变 FULL/VISUAL_ONLY/DISABLED 模式、不修改服务器玩法值；配置 format v3 与协议 1.3 的原子版本门禁由握手层负责。
- 原版攻击冷却指示器、第三人称/观察者/F3 fallback 和隐藏 HUD 规则全部沿用 Stage 11 核心。

## 自动测试

### 纯转换与配置

- `ArgbHexCodec` round-trip：`#00000000`、`#7FFFFFFF`、`#80000000`、`#FFFFFFFF` 和带前导零的任意值。
- 小写输入可解析，format 固定大写九字符。
- 缺 `#`、6/7/9 位、`0x` 前缀、空白、前后空格、非 hex、额外字符全部拒绝。
- client v2→v3 自动补不透明黑边框并逐项保留已有四种颜色；gameplay v2→v3 除版本外完全相等。
- v0→v1→v2→v3、v1→v2→v3、v3 round-trip 与新字段的缺失/错误类型/越界整数。
- `CsCrosshairConfig` 和 `ClientAppearanceConfig` 的所有 ARGB 位型可无损保存，包括负 `int` 和 alpha `00`。

### 布局、draft 与编辑事务

- CS outline 命令使用配置色和配置 alpha，仍先于主体命令，outline=false 时不产生边框命令。
- 五个 draft setter 分别只改目标值；连续修改不丢失未编辑字段；Reset 使用 v3 defaults；Cancel 始终返回 opening snapshot。
- 合法文本立刻更新 draft；非法/输入中间态保持 raw text、保留最近合法 draft、产生错误并阻止 Done。
- 非法→合法清错并只触发一次最终合法 preview；重建控件和 resize 不丢 raw text。
- Reset 清错并预览默认值；Cancel/Esc/外部换屏与保存失败恢复完整 opening snapshot。
- 既有菜单保存、回滚、声音、框线、marker、四种 CS style 和配置迁移测试全部继续通过。

实现候选至少运行全量单元测试以及 `compileJava`、`compileClientJava`；自动通过只证明源码候选，不替代玩家可见 alpha 和回滚验收。

## 玩家验收

在 Mod Menu 进入现有客户端外观页，按以下最小序列验收：

1. 分别输入五个明显不同且含不同 alpha 的合法值，确认色块立即变化；回到世界后确认 CS 主体/边框、方块框线、成功点和失败叉各自使用正确颜色。
2. 输入半成品、错误前缀、非 hex 和过长值，确认字段报错、Done 禁用，世界外观保持上一合法值。
3. 编辑多项后 Cancel；确认五项均恢复打开页面前的颜色。再分别验证 Esc 和从外部换屏的同等回滚。
4. 编辑多项后 Reset，再 Cancel；确认回到 opening snapshot。再次 Reset 后 Done，确认保存的是默认值。
5. 保存自定义值，关闭并重新打开页面，确认显示规范化大写 `#AARRGGBB`；完整重启后确认持久化。
6. 分别用 `#00112233`、`#80112233` 和 `#FF112233` 验证完全透明、半透明和不透明三档，尤其确认 3D 方块框线实际 alpha，而不只看菜单色块。
7. 回归 CS outline 开关、原版攻击冷却指示器、第三人称/观察者/F3 fallback，以及左右键随机和服务器 authority 均未改变。

Stage 11A 的源码完成定义是：五项颜色均可在现有游戏内菜单精确编辑、合法值即时预览并原子保存、非法值绝不进入 live/disk 配置、所有退出路径完整回滚，且没有扩张到独立入口或玩法热重载。玩家可见通过仍以用户完成上述实机序列为准。
