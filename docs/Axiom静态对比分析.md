# Axiom 6.2.1 与 Voxitect 单机编辑能力逐项对照

本篇细化 [WorldEdit 可视化能力分析](WorldEdit可视化能力分析.md) 第 6 节。目标是单机创作自由度至少对齐 Axiom。Voxitect 只依赖自己的模组逻辑、WorldEdit 与 imgui-java 等选定组件，Axiom 仅作本地静态观察。

## 结论

| 判断 | 依据 | 对 Voxitect 的影响 |
| --- | --- | --- |
| WorldEdit 有三处明确的接口优势 | Sponge v1 读取、旧 MCEdit 扩展数据读取、按完整 BlockState 分组统计 | 最值得做出差异的是混合格式图库和从状态统计直接选中、替换。尚无实机保真度或体验排名 |
| Axiom 已具备丰富的交互与高阶操作 | 深度套索、跨间隔魔棒、控制点级路径参数、按尺寸散布、三维平滑、历史定位 | 只把 WorldEdit 命令换成按钮会缺少这些能力。需要复用 WorldEdit 数据与写入，在模组内补齐交互与计算 |
| Axiom 在部分格式的覆盖更广 | 有 Litematic 导入及选定旧目标时的 MCEdit 导出 | 双格式图库不代表格式全面领先。当前不增加 Litematic 或旧版写入需求 |
| 比较应按作品和操作验收 | 32 个工具注册点之外还有蓝图库、操作窗口、建造模式和历史系统 | 工具数量不能换算成功能覆盖百分比。下文每一项均为静态能力判断 |

### 证据口径

- Axiom 路径相对 `refs/Axiom/com/moulberry/axiom/`。本地解包目录的 `fabric.mod.json` 与同目录上级 JAR 内该文件逐字节相同，版本 6.2.1，Minecraft 范围 `>26.0 <26.2`。按反编译参考文本处理，不假设其可构建，也不把元数据一致当作全部代码相同。
- WorldEdit 路径相对 `refs/WorldEdit/worldedit-core/src/main/java/com/sk89q/worldedit/`，提交 `879cb2bed`。两个参考版本的游戏依赖不同。静态对照不证明两者在同一客户端上兼容。
- 下列 `类名:行号` 指当前本地 Java 文件。Axiom 工具类均在 `tools/` 子目录，可按类名定位。方法调用、字段和 UI 参数分别说明实现路径、可配置内容或界面范围。没有实际运行竞品，未评价帧率、稳定性与规模上限。

## 1. 蓝图库与文件互操作

**旧文件的两个边界。** WorldEdit 的 v1 读取器按 Minecraft 1.13.2 作为数据修复起点，不能保证更早来源的内容完全还原。MCEdit 读取器在原点与偏移标签齐全时把 WEOrigin 作为区域最小点，剪贴板原点为该点减去 WEOffset。缺少所需标签时，最小点和原点都设为零。见 `SpongeSchematicV1Reader:64–73`、`MCEditSchematicReader:143–161`。

### 两条操作路径

**Axiom 本地图库。** `editor/windows/BlueprintCreateWindow:183–185,233–243` 保存 .bp 名称与标签。`editor/windows/clipboard/BlueprintDirectoryLoader:38–61,95–128` 遍历目录，对文件读取 Blueprint 头，读取失败时返回空结果并跳过。`BlueprintBrowserWindow:389–393,1081` 可按名称、标签和子目录检索。`blueprint/BlueprintHeader` 保存缩略图朝向、作者、标签、方块数等。浏览器调用 `editor/BlueprintPreview` 渲染，支持鼠标控制视角。

**Axiom 通用导入。** `editor/windows/MainMenuBar:92–132` 让用户选择 .schem、.schematic、.litematic，解开可选的 Schematic 根后按 Regions、Version、Materials 等内容分派。成功且非空时替换当前剪贴板。所检图库路径未直接使用这三个读取器。仅据这两条路径不能排除其他入口。

| 数据项 | Axiom 已核对路径 | WorldEdit 已核对路径 | 对照结论 |
| --- | --- | --- | --- |
| Sponge v1 | `editor/schematic/SchematicLoader:353–365` 只分派 2、3，其他版本抛错 | `extent/clipboard/io/sponge/SpongeSchematicV1Reader:56–73` 显式校验 v1 后读取 | WorldEdit 有额外旧版本读取路径。仍需用真实 v1 文件确认转换结果 |
| Sponge v2/v3 | 同上可读。`editor/windows/save_world/SaveSchematicAction:559–564` 的现代导出写入版本 2 | `extent/clipboard/io/BuiltInClipboardFormat:111–155` 有 v2 和 v3 读写器 | 在已检查的导出路径中，WorldEdit 多一个 v3 写入选项 |
| MCEdit 旧版方块 | `SchematicLoader:244–296` 读取 Blocks 低 8 位和 Data 低 4 位，缺失映射先尝试同 ID 默认值 | `MCEditSchematicReader:173–190` 还合并 AddBlocks 高位 | 对使用扩展 ID 的文件，WorldEdit 能辨认更多输入信息。映射表缺项仍可能丢块 |
| 旧版原点、实体 | `SchematicLoader:274–296,343` 按尺寸居中，返回空方块实体映射与空实体列表 | `MCEditSchematicReader:144–151,192–229,260–290` 处理 WEOrigin、WEOffset、TileEntities、Entities | WorldEdit 有机会保留原放置基准与更多数据。普通实体、方块实体、是否实际粘贴要分开验证 |
| Sponge 方块与实体 | `SchematicLoader:85–125` 按尺寸居中构造方块，另有方块实体映射，返回的普通实体列表为空，保留额外标签 | Clipboard 可同时承载方块、实体与生物群系，粘贴策略另设 | 不能从坐标居中推断所有元数据都被删除。图库预览须标明未绘制的数据 |
| 旧版导出 | `ExportSchematicWindow:104–108` 在选定目标最大 DataVersion 小于 1631 时使用 .schematic。`SaveSchematicAction:737–768` 写 Alpha、Blocks、Data 和 TileEntities | `BuiltInClipboardFormat:52–70` 的旧版写入器抛出 IOException | 此项 Axiom 路径更完整。Voxitect 旧版只读，另存现代 .schem 必须明确告知 |
| Litematic | `SchematicLoader:128–242` 有多区域装载及偏移处理 | 上述内置格式枚举无相应读取器 | 仅作为差距记录，当前范围为 .schem 与 .schematic |

**建议的图库操作。** 在同一目录直接给两种源文件生成卡片，选中后旋转检查，保持玩家现有剪贴板不变。把取景中心、文件原点和世界落点作为三个独立坐标。比如宽 6、源最小 X=10、原点 X=11，目标锚点 X=100 时，按文件原点放置的左端为 99；按整数中心偏移 3 格则为 97。图库居中取景不应改变这两种放置结果。文件读取与模型渲染的具体分工见主文档第 3 节。

## 2. 32 个工具逐项对照

`tools/ToolManager.java:60–91` 有 32 个直接构造并加入列表的调用。其后还有条件移除逻辑与 `addTool` 扩展口。这里只统计静态注册点，不声称玩家在任意配置下都看到 32 项。第一列按注册顺序排列，括号内为工具类本身的定位行。

分工按主要难点标注。**复用**表示核心操作现成，仍需 UI。**组合**表示多项 API 配合模组规则。**模组**表示主要效果需要专门计算，世界写入仍走 WorldEdit。**视口**表示主要工作发生在客户端。

| 注册行与类名 | Axiom 行为或参数 | 分工 | Voxitect 对应路径与缺口 |
| --- | --- | --- | --- |
| 60 MagicSelectTool (95–105,197–253) | 五种比较、范围、表面、选区组合 | 组合 | 普通连通搜索可用 RecursiveVisitor，跨间隔传播和方块族需补充，见第 3 节 |
| 61 BoxSelectTool (855) | 坐标或尺寸输入，缩减和布尔选择 | 复用 | 单框用 CuboidRegion 和 RegionSelector，复合结果转成员集合 |
| 62 FreehandSelect (57,117–128) | 笔刷轨迹、遮罩和离散选区 | 组合 | 采样笔迹后用 Mask 过滤并合并成员，可供统计与替换共用 |
| 63 LassoSelect (90–103,306–310) | 视口轮廓、有符号深度、非固体开关 | 视口 | 读取深度并反投影，生成离散选区。WorldEdit 负责后续处理 |
| 64 RulerTool (569) | 多点测量、欧氏与曼哈顿长度、范围 | 视口 | 复用向量和包围盒，模组绘制刻度、分段和标注 |
| 65 AnnotationTool (102,765) | 绘制、轮廓、文字、图片、擦除、移动 | 视口 | 需要独立标注数据与交互，避免把标注烘焙成世界方块 |
| 66 PainterTool (521) | 表面约束、渐变、噪声、软边、笔触合并 | 组合 | Pattern、Mask 处理材质与条件，模组定义衰减和一笔的边界 |
| 67 NoisePainterTool (116–135) | 采样空间噪声、按阈值选材、继承属性 | 组合 | 自定义位置相关 Pattern 配合 TypeApplyingPattern，独立随机选材无法保持连续纹理 |
| 68 BiomePainterTool (216) | 垂直填充、群系可视化 | 组合 | setBiome 负责写入，模组做范围采样、颜色覆盖与刷新 |
| 69 GradientPainterTool (466–476) | 平面或球形梯度，最近、线性、贝塞尔插值 | 组合 | 模组计算位置参数和色阶，Pattern 给出方块，Mask 限定范围 |
| 70 ScriptBrushTool (61–64,296) | Lua 编辑器、执行环境与预设 | 模组 | Brush 只定义落笔接口，表达式不能直接替代 Lua。脚本能力另评估 |
| 71 FreehandDraw (54–75) | 沿轨迹写入方块和空气区域 | 组合 | 采样、去重、区分未覆盖与清空，再交给 setBlock |
| 72 SculptDrawTool (304–317) | 笔刷半径、强度、反向、Y 约束、降噪 | 模组 | 读取局部邻域，计算位移和补洞后批量提交差异 |
| 73 RockTool (274) | 噪声尺度、种子、融合、平滑、接地 | 模组 | 生成自定义体积，按地面查询和遮罩修整，再写入 |
| 74 WeldTool (91,129–138,260) | 模糊强度与阈值控制连接 | 模组 | MorphBrush 可近似膨胀，精确效果需邻域权重 |
| 75 MeltTool (114,252) | 平滑强度与阈值控制消融 | 模组 | MorphBrush 可近似侵蚀，无法直接等同其阈值算法 |
| 76 StampTool (536,718,786–806,930–985) | 多蓝图、概率、尺寸间距、地基与重力 | 组合 | 计算并保存候选变换，ClipboardHolder 逐个粘贴 |
| 77 TextTool (265–299) | 字体、字号、方向与栅格化 | 模组 | 字形栅格化并映射到方块平面，Pattern 负责材质 |
| 78 ShapeTool (112–120,713) | 基础体、超二次形状、枢轴与局部轴 | 组合 | makeSphere、makeCylinder 等负责基础体，隐式曲面用 makeShape 或自定义成员 |
| 79 PathTool (103–107,822–850,1119–1263) | 五种路径、变径、滚转、逐点材质 | 组合 | drawLine 与 drawSpline 覆盖基础线条，复杂路径拆成采样和截面体素化 |
| 80 ModellingTool (751–784) | 曲面、凸包、三角带与扇 | 模组 | ConvexPolyhedralRegion 可处理凸体，开放曲面需要细分和三角形栅格化 |
| 81 FloodfillTool (107,266–278,314) | 连通填充，预览与正式操作有数量控制 | 组合 | RecursiveVisitor 配合 Mask，数量上限须控制搜索过程 |
| 82 FluidBall (57–63,153–155,494–505) | 流程长度、源头规则、支撑条件和模拟 | 模组 | fillXZ 和 drainArea 仅覆盖填排操作，流动状态另算 |
| 83 ElevationTool (573) | 抬升、降低、整平、Y 上限和速率 | 组合 | HeightMap 与地面查询提供高度，模组计算每列增量 |
| 84 SlopeTool (632,717) | 平面或锥形坡度、衰减、升降策略 | 组合 | 求每列目标高度和填挖方向，按 Mask 执行 |
| 85 SmoothTool (106–145,267–268,503–555) | 权重、材质邻近、体积倾向、修边 | 模组 | WorldEdit 高度图适合地表，洞壁平滑另做三维计算 |
| 86 DistortTool (322) | 分轴位移、噪声、迭代 | 组合 | deformRegion 支持表达式变形，模组补位移场和预览 |
| 87 RoughenTool (269) | 添加或移除、比例、最少邻面 | 组合 | 用邻域 Mask 和可复现采样决定候选，逐格写入 |
| 88 BlendTool (342) | 扩散或扭曲混合、范围、衰减 | 模组 | 从源快照采样邻近材质，防止同轮写入影响后续采样 |
| 89 ShatterTool (153,193) | Voronoi 边缘裂纹、宽度与轴向 | 模组 | 求裂纹场作为 Mask，用 replaceBlocks 写入 |
| 90 ExtrudeTool (70–79,200–208) | 由命中面传播，支持位移与扩缩 | 组合 | 提取连通面后决定复制或移动，整框堆叠不足以表达不规则面 |
| 91 ModifyTool (912–948) | 回转、平移阵列、旋转阵列、扭转 | 组合 | stackRegionBlockUnits、AffineTransform 和粘贴可组合阵列，扭转需位置相关变换 |

## 3. 决定编辑自由度的关键差异

### 选区是可编辑的结果

- `clipboard/SelectionBuffer:136–221,283,375,402–471` 同时支持长方体和离散集合操作。`clipboard/Selection:73–92` 在替换选区时能保留旧中心、数量和历史元素。建议 Voxitect 对简单选区沿用 WorldEdit Region，离散选择保留实际成员。不能只保留包围盒，否则复制会把凹槽和减选区一同带走。将未选中格存为空气再粘贴也可能擦除目标，需区分“未选择”和“选择了空气”。
- WorldEdit 的 `regions/RegionIntersection:123–132` 在任一子区包含该点时就返回真。按成员语义是并集。求交应使用 `MaskIntersection` 或成员交集；减选可采用 A 与非 B。统计、替换、复制和高亮必须使用同一成员语义。
- **魔棒。** `tools/magic_select/MagicSelectionTask:56–65` 分别比较同方块类型、完整状态、碰撞、方块族、非空气。“任意”排除了空气，“固体”实际检查碰撞。`MagicSelectTool:95–100,221–223` 在范围大于 1 时优先使用跨间隔任务，表面模式只在范围 1 开放。`MagicSelectionRangedTask:19–24,78–101` 在命中后恢复传播余量，未命中位置可继续传递剩余余量但不加入结果。因此不能把 1–5 理解为整个选区的半径。简单模式用 RecursiveVisitor，跨间隔模式需模组记录每格最佳剩余距离。总量上限应另设。
- **套索。** `tools/lasso_select/LassoSelect:90–103,308–310` 的深度控件为 −64 到 64，0 不提交深度任务，负值强制包含非固体。`PendingLassoSelect:85–112,175–211` 读取像素深度、逆投影并从表面附近重新做射线检测。深度 1 直接取命中格，其他深度沿视线方向按正负值遍历。Voxitect 应先验证遮挡和负深度语义，再把结果交给通用选区操作。

### 材质与遮罩

`mask/VisualCodeConverter:47–135` 可把与、或、非、偏移、生物群系、方块、上下邻接、近邻、坐标、角度、选区、天空可见性和表面等控件转为判断条件。WorldEdit 可复用 `MaskIntersection`、`MaskUnion`、`Masks.negate`、`OffsetMask`、`BiomeMask`、`RegionMask` 等。角度、表面和可见性应按各自采样定义实现，碰撞、固体、非空气三个概念不能混用。

`operations/AnalyzeBlocksOperation:53–58,77–84` 的普通方块统计以方块类型为键，自定义方块另行处理。`editor/windows/operations/AnalyzeBlocksWindow:51–61` 可过滤带方块实体的类型。WorldEdit 的 `function/block/BlockDistributionCounter:58–76` 先应用 Mask，在 separateStates 为真时保留完整状态。**这是可直接利用的额外粒度。** 例如把同种楼梯按朝向分组，再仅替换其中一个方向。应保留按类型汇总选项。

Axiom 的 `operations/TypeReplaceOperation` 已有属性继承和方块族变体转换。WorldEdit 的 `function/pattern/TypeApplyingPattern:64–72` 复制状态属性；从一种木材切换整套门、栅栏、楼梯和台阶仍要建立变体对应规则。不能把“能保留楼梯朝向”计为领先。

### 路径、雕刻与散布

- **路径**分为曲线、截面、沿程参数与落地规则。`tools/path/PathTool:103–107,822–850,1119–1263` 包含 Bresenham、DDA、悬链线、Catmull–Rom、贝塞尔，并提供闭合、台阶与楼梯、逐点半径和材质、滚转、保留既有方块、下延至地面等条件化选项。WorldEdit `EditSession:2869–2880` 使用 Kochanek–Bartels 插值。即使特定参数可生成相近曲线，仍要对比端点、采样、截面与离散结果。
- **平滑**的差异在数据维度。`tools/smooth/SmoothTool:212–252` 将样本沿 X、Z、Y 分步累计权重，另有可替换和实心材料的邻近映射。WorldEdit `command/tool/brush/SmoothBrush:57–59` 对高度图施加高斯核。山坡可复用后者，拱桥底面、悬崖和洞穴内壁应使用三维邻域算法。验收要检查是否错误封洞、挖穿或改变另一层表面。
- **盖印**有三种独立控制量。`tools/stamp/StampTool:536,705–722,745–768,786–806,930–985` 先按基础概率决定候选，再按各蓝图的相对权重选择，用位置相关随机数和尺寸百分比处理朝向、间距等条件。间距控件为 0–800%，不是固定格数。贴地偏移、地基延伸、重力是不同效果。可用 WorldEdit 查询高度并粘贴，模组保存整批候选清单，确认时不再次抽样。

### 历史与撤销

| Axiom 路径 | WorldEdit 能做什么 | 应保留的区别 |
| --- | --- | --- |
| `world_modification/HistoryBuffer:46–104` 有合并、撤销和重做 | LocalSession 记录 EditSession 并顺序撤销重做 | 一笔包含多个落点，不能每帧新增一条历史 |
| `editor/windows/HistoryWindow:195–198,278–289` 可定位历史。独立反向操作要求反向数据为 BlockBuffer、目标索引至多为当前位置减一、当前位置不小于记录总数减二 | 顺序撤销不直接提供指定步骤的独立反向提交 | 旧反向变更作为新操作写入，可能覆盖较新的重叠编辑。不能将它描述成无冲突的选择性撤销 |
| `world_modification/undo/CreatePathAdditionalUndoOperation:25–42` 在路径工具仍处于活动状态时恢复点和配置 | 世界历史恢复方块，无法自动还原控制点 | 区分工具草稿、选区历史与世界历史。撤销路径后能否继续改点是单独验收项 |

## 4. 另外七种建造操作与视口

`buildertools/BuilderToolManager:26–32` 单独列出 Move、Clone、Stack、Smear、Extrude、Erase、Mirror。它们与编辑器工具共享部分行为，不能简单相加为 39 项独立算法。

| 建造操作 | 可组合的 WorldEdit 能力 | 需要模组处理 |
| --- | --- | --- |
| 移动、克隆、堆叠 | moveRegion、ForwardExtentCopy、stackRegionBlockUnits | 命中面、滚轮步长、确认与取消，空气与实体策略。`StackBuilderTool:212,355` 分别处理实体和空气 |
| 拖抹、挤出、擦除 | Mask、方向向量、Pattern、空气写入 | 拖抹会检查可替换性和距离，见 `SmearBuilderTool:233–259`。挤出需确定连通面，擦除要区分框内与连通范围 |
| 镜像与对称 | AffineTransform、BlockTransformExtent | `capabilities/BuildSymmetry:56–93` 单独维护对称点、Y 旋转和三轴翻转。应同步变换方块状态并合并落在对称面上的重复位置 |

`editor/EditorUI:216,1711–1731` 有停靠布局、轨道与平移相机输入分支。`gizmo/Gizmo:44,67–105` 保存旋转吸附与位置目标，`tools/box_select/BoxSelectTool:67–89` 联动中心和两端点。Voxitect 可让 imgui-java 提供面板和操作手柄，模组负责世界坐标、轴限制、负坐标取整、视图输入和工具状态。正交视图是可评估的编辑器设计选择，本次没有将其计作 Axiom 已确认能力。

## 5. 用同一组输入验证差异

下表是后续单机功能对比样例。当前全部为 **MANUAL/PENDING**。使用同一份源数据的独立副本，记录操作前后方块、状态、实体与坐标。不同版本注册表造成的差异单列，不计入编辑算法优劣。

| 输入与动作 | 核对项 | 判断依据 |
| --- | --- | --- |
| 同一目录放入 Sponge v1、v2、v3、MCEdit 和损坏文件，先复制一段墙再浏览 | 正确识别数、可见缩略图数、外部转换次数、原剪贴板是否保留 | v1 是明确的读取差异，图库体验须实测 |
| 原点偏离中心的旧图，含箱子、告示牌和普通实体 | 核对原点、箱内内容、文字、实体数量与朝向；分别测试复制实体开关 | 区分文件读取损失、预览未绘制和粘贴策略 |
| 4 个向东、6 个向西的同材质楼梯，仅替换向东组 | 统计应显示 4 与 6，修改 4，误改 0，撤销后恢复 | 比较状态级分组和操作步骤，不将属性复制本身算作优势 |
| 水平直线放置石、空、石、空、石，启用水平传播，关闭上下传播，周围无其他石块 | 同方块模式从首块出发，按源码推导范围 1 应选中 1 块，范围 2 应选中 3 块且不含空气 | 检验跨间隔和距离重置，不用起点半径替代 |
| 两堵墙前后重叠，以深度 1、0、负值分别套索 | 前墙命中、零深度不提交、负深度方向和非固体行为 | 对比透视方向与遮挡，避免贯穿所有层 |
| 洞穴上方保留薄顶，分别平滑洞内侧壁与地表 | 对比受影响表面、孔洞和材料迁移 | 高度图与三维算法分开验收 |
| 两种占地不同的蓝图沿同一斜坡散布 | 对比最小间距、接地、预览与确认落点一致性、一次撤销残留 | 分开记录基础出现率和相对权重，不能从一次样本断言概率分布 |
| 变径弯路含滚转与逐点材质，确认后在路径工具内撤销 | 对比曲线端点、截面连续性、方块恢复及控制点能否继续编辑 | 拆开世界恢复与工具状态恢复 |

**推荐优先验证**混合蓝图库、状态级统计换材、复合选区共用三项。三者可以直接检验 WorldEdit 的数据优势是否转化为更少的手动操作。自由雕刻、复杂建模、脚本和历史定位仍是独立差距，本篇不扩大当前实施范围。
