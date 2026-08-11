# Stage 11 CS 准心核心设计

## 本批范围

本批完成可用的 CS 准心渲染、四种样式核心、配置格式 v2 迁移和基础游戏内编辑器。颜色精细编辑器、独立于 Mod Menu 的入口、连接中玩法热重配置和完整视觉矩阵仍留给后续 Stage 11，不把本批写成整个阶段完成。

## 配置模型

新增 `CsCrosshairStyle`：

- `STYLE_2_SPLIT`：固定内段 + 随移动扩散分离的外段；默认。
- `STYLE_3_DYNAMIC`：整条四臂随移动扩散。
- `STYLE_4_STATIC`：忽略移动和动作动态。
- `STYLE_5_LEGACY`：忽略移动，只响应权威动作脉冲。

新增 `CsCrosshairConfig`，参数使用 GUI 像素：

| 字段 | 默认 | 合法范围 |
| --- | ---: | ---: |
| `style` | `STYLE_2_SPLIT` | enum |
| `length` | `4.0` | `0.5..32.0` |
| `thickness` | `1.0` | `1.0..8.0` |
| `gap` | `3.0` | `-8.0..32.0` |
| `tStyle` | `false` | boolean |
| `centerDot` | `false` | boolean |
| `centerDotSize` | `1.0` | `1.0..8.0` |
| `colorArgb` | `0xFF00FF00` | 32-bit ARGB |
| `outline` | `true` | boolean |
| `outlineThickness` | `1.0` | `1.0..4.0` |

`ClientAppearanceConfig` 持有该子配置。`ConfigFormat.CURRENT_VERSION` 升为 `2`；gameplay v1→v2只升级版本号，client v1→v2补齐上述默认对象。unversioned仍先迁移到 v1，再迁移到 v2。严格类型、非有限值、未知 style 和越界值必须拒绝。

## 纯布局层

- `CsCrosshairLayout` 不引用 Minecraft/Fabric，只接收 viewport、中心、配置、`CrosshairGapMath.ProjectedGap` 和 legacy action pulse，输出裁剪后的不可变矩形绘制命令。
- 小数尺寸使用确定性居中取整；偶数厚度不得把中心永久偏向同一侧。
- 所有中心加减使用饱和/边界检查，大 gap/length不得整数溢出。
- T 型只删除上臂，不改变中心、投影或实际随机。
- outline 先绘制外扩黑色矩形，再绘制 ARGB 主色；透明度来自 `colorArgb`。
- Style 2 将 arm 分成固定内半和动态外半；动态水平/垂直量分别使用投影后的 gap。
- Style 3 的完整 arm 使用基础 gap + 对应动态量。
- Style 4 只使用基础 gap。
- Style 5 只使用基础 gap + action pulse；本批 pulse 为一次权威动作结算触发、`0.12s` 线性衰减、最大 `6px`，不依赖 marker显示开关。

## 渲染与优先级

- `csCrosshairEnabled=false` 时保留现有原版四臂动态路径。
- `csCrosshairEnabled=true` 时完全替换原版准心，并忽略原版动态扩散和原版中心点开关。
- 第一人称正常 HUD绘制；第三人称、观察者、F3三维准心及原版要求回退的场景保持原版/隐藏行为。
- 保留原版攻击冷却指示器，位置和判定不因 CS 准心改变。
- 可见准心只反馈；实际隐藏随机、方块有效区和服务器结算不读取 CS 外观配置。

## 基础菜单

- 外观页增加 CS准心开关、style循环、长度/粗细/gap滑块、T型、CS中心点、边框、急停音开关与音量。
- 预览、完成保存、取消/Esc/外部换屏回滚和恢复默认沿用现有原子语义。
- CS开启时原版动态扩散与原版中心点控件禁用或明确忽略；本批不实现自由 ARGB颜色编辑器。

## 自动验收

- 四种 style 的文字无关几何测试，分别锁移动 gap和 action pulse的消费关系。
- T 型、点、outline、负 gap、奇偶 thickness、极大 viewport/参数裁剪。
- v0→v1→v2、v1→v2、v2 round-trip、非法 JSON类型/值、gameplay无形状变化。
- renderer选择 CS/原版路径、保留攻击指示器所需的纯决策测试。
- 菜单 draft保存、默认、取消回滚和 sound字段不丢失。

