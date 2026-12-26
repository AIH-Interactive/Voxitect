# Voxitect 单机模组 · WorldEdit 可视化能力分析

## 结论与范围

首个可用闭环建议选 **框选 → 查看尺寸与材质分布 → 指定替换 → 确认 → 撤销**。选区轮廓能由 WorldEdit 数据直接确定，统计与替换可使用同一个 Region 和相同筛选条件。整个流程无需先实现体素模型预览、自由相机或自定义地形算法。

已确定的项目约束如下。

- Voxitect 是 Minecraft 模组，首期只服务单人世界。世界读写由内置服务器执行。多人支持和桥接插件另立计划。
- 优先调用 WorldEdit API。界面采用 imgui-java，交互参考专业 3D 编辑器。Axiom 仅作功能观察样本，不作为编译、运行、资源或协议依赖。
- 本地 Java 环境使用 `usejdk 25`。本阶段限于只读分析参考资料，不创建模组工程，不锁定加载器、游戏版本或依赖版本。

**“直接可视化”分三种情况。** A 表示能根据现有数据直接绘制或展示，B 表示能用控件驱动已有编辑算法，但默认只能预览范围，C 表示需要另做核心逻辑。即使是 A，世界空间线框也需要 Voxitect 绘制。下表按可交付的具体交互评级。

## 1. 能直接显示什么

| 等级 | 视口或面板 | WorldEdit 数据来源 | 能确定的边界 |
| --- | --- | --- | --- |
| A | 长方体框、角点、尺寸、中心 | `LocalSession.getSelection(world)`，`Region.getMinimumPoint/getMaximumPoint/getCenter` | 方块坐标含两端。外边界从 min 到 max + 1，单方块尺寸为 1×1×1 |
| A | 多边形棱柱、顶点编号 | `Polygonal2DRegion.getPoints()` 和选区上下界 | 连接 XZ 顶点并画竖边。凹多边形不能用包围盒代替 |
| A | 圆柱、球、椭球轮廓 | `CylinderRegion`、`EllipsoidRegion` 的中心、半径和高度范围 | 参数曲面可画辅助线。贴合方块的外壳需要按 `contains` 或实际成员提取 |
| A | 凸多面体线框 | `ConvexPolyhedralRegion.getVertices/getTriangles` | 可显示三角面边。隐藏共面三角形对角线需额外处理 |
| A | 选点状态、选区类型 | `RegionSelector.isDefined/selectPrimary/selectSecondary`，`regions/selector` | 未闭合时只画已有点与临时连线。扩展型选择器改变选点方式，可复用相应几何绘制 |
| A | 材质排行、状态细分、匹配数 | `EditSession.getBlockDistribution(region, mask, separateStates)`、`countBlocks(region, mask)` | 需扫描选区，按需刷新。匹配数不等于最终修改数 |
| A | 剪贴板尺寸、原点、目标框 | `Clipboard.getDimensions/getRegion/getOrigin`，`ClipboardHolder.getTransform` | 可展示放置锚点与变换范围。逐方块半透明模型需另外构建 |
| A | 当前画笔半径、材质、范围、遮罩 | `BrushTool.getSize/getMaterial/getRange/getMask/getTraceMask` | 区分射线命中条件和写入条件。显示半径不代表范围内全部方块都会变动 |

**显示数值时要区分三件事。** 包围盒尺寸是几何信息。`EllipsoidRegion.getVolume()` 按椭球公式向下取整，只适合作为估值。筛选后的准确数量需要实际计数，操作完成后再展示执行结果。大型选区只画轮廓，不在渲染帧内迭代整个 Region。

## 2. 哪些工具能直接接上 WorldEdit

除特别注明外，方法均属于 `EditSession`。建议将操作参数映射到 API，命令实现只用于核对参数含义、权限和收尾行为。

| 等级 | 工具与操作参数 | 可复用入口 | 确认前展示 |
| --- | --- | --- | --- |
| B | 拖动选区面、平移选框 | `Region.expand/contract/shift`，`RegionSelector.learnChanges` | 草稿框和尺寸。仅改变选区，原建筑不动。按选区类型处理不支持的操作 |
| B | 填充、清空、条件替换 | `setBlocks(Region, Pattern)`、`replaceBlocks(Region, Mask, Pattern)` | 高亮范围或匹配位置。清空使用空气，替换保留独立的来源条件和目标材质 |
| B | 外壳、围墙、掏空、中心点 | `makeFaces/makeWalls/hollowOutRegion/center` | 面、边界和厚度。区分顶底封闭与仅侧墙 |
| B | 移动建筑、阵列 | `moveRegion`、`stackCuboidRegion`、`stackRegionBlockUnits` | 位移轴、目标框、重复次数。明确源区回填、空气、实体和生物群系选项 |
| B | 复制、剪切、粘贴 | `BlockArrayClipboard`、`ForwardExtentCopy`、`ClipboardHolder.createPaste`、`Operations.complete` | 锚点、目标框、忽略空气与源遮罩。剪切会写源区，单独确认 |
| B | 旋转、镜像放置 | `AffineTransform`、`ClipboardHolder.setTransform`、`PasteBuilder.to/build` | 先支持 90° 步进与轴向镜像。变换剪贴板后粘贴，原物体仍在，不能标成原地旋转 |
| B | 球、椭球、圆柱、圆锥、金字塔 | `makeSphere/makeCylinder/makeCone/makePyramid` | 中心、半径、高度、实心选项。轮廓与离散方块边缘可能不同 |
| B | 直线、折线、样条 | `drawLine`、`drawSpline` | 控制点、连线、半径。精确曲线需匹配插值及体素化规则 |
| B | 地表覆盖、自然化、排水 | `overlayCuboidBlocks/naturalizeCuboidBlocks/drainArea` | 显示选区或作用半径。实际结果受地表和连通性影响 |
| B | 球刷、圆柱刷、平滑、重力、侵蚀与膨胀 | `Brush.build` 及 `SphereBrush/CylinderBrush/SmoothBrush/GravityBrush/MorphBrush` | 单次落笔中心与半径。连续笔触采样、间距、合并撤销由模组处理 |
| B | 生物群系绘制 | `setBiome`、`makeBiomeShape` | 范围与目标类型。着色刷新、采样粒度需实机核验 |
| B | 原理图读写 | `ClipboardFormats.findByPath`、`ClipboardFormat.getReader/getWriter` | 格式、尺寸和原点。浏览器、缩略图、命名及覆盖确认另做 |
| B | 撤销、重做 | `LocalSession.remember/undo/redo` | 可提供按钮。内部历史队列没有可直接绑定的完整时间轴 |

### 三个容易做错的交互

1. **选框移动与方块移动分开。** 从 X=10 到 X=12 的选区宽 3。`shift(+1,0,0)` 只把框移至 11…13。用 `stackCuboidRegion` 沿 +X 叠一份会从 13 开始。若属性栏显示“步长 5 格”，应传给 `stackRegionBlockUnits`，副本从 15 开始。源码见 `EditSession.java:1493–1520`。
2. **粘贴以剪贴板原点为准。** 无变换时目标方块等于目标锚点加上源方块相对原点的偏移。源最小 X=10、原点 X=12、目标 X=100 时，左边界是 98。旋转时对相对坐标应用同一变换再平移，重新计算极值。原点可以落在选区外。见 `command/ClipboardCommands.java:99–110`、`session/PasteBuilder.java:166`。
3. **材质与遮罩分开。** 目标材质走 `WorldEdit.getPatternFactory()`，来源筛选走 `getMaskFactory()`。解析时给 `ParserContext` 设置实际玩家、世界、会话和读取范围，并保留受限解析。会话已有遮罩也可能限制写入。随机材质只展示配比，不承诺确认后每格与示意图相同。

## 3. 单机首期必需的可视化蓝图库

**玩家应能凭建筑外观挑选蓝图，不必逐个载入剪贴板试贴。** 浏览、检查、预放置、写入四步分开。前两步不能覆盖玩家现有的 WorldEdit 剪贴板。两种扩展名共用一套图库和预览流程。

| 实际文件格式 | 读取、预览、放置 | WorldEdit 写入能力 |
| --- | --- | --- |
| Sponge `.schem` v1 | 支持读取，渲染由模组负责 | v1 写入器抛出 IOException |
| Sponge `.schem` v2、v3 | 支持读取，渲染由模组负责 | 均可写，建议新建文件使用 v3 |
| MCEdit `.schematic` | 支持旧版映射后读取，渲染由模组负责 | 无旧版写入器，可另存为新 `.schem` 并保留原件 |

依据为 `extent/clipboard/io/BuiltInClipboardFormat.java:52–169`。扩展名用于筛选，实际格式交给 `ClipboardFormats.findByPath` 检测，再用 `getReader(stream).read()` 取得 Clipboard。识别失败或文件损坏时只标记该卡片，禁止放置。旧版读取器对未知方块会记录警告并跳过，且可能将旧数据值按默认值映射，不能承诺无损转换或凭返回的 Clipboard 恢复丢失清单。见 `MCEditSchematicReader.java:240–255,378–381`。

| 环节 | 用户看到的内容 | 复用与新增工作 |
| --- | --- | --- |
| ① 浏览图库 | 网格卡片显示实际建筑的固定角度三维缩略图、名称、格式和尺寸，可按名称筛选 | 优先复用本地 WorldEdit 蓝图目录。`WorldEdit.getSchematicsManager()` 返回的 `getRoot/getSchematicPaths` 可供参考，但类型位于 `internal.schematic`，应隔离版本依赖。轮询后端递归收集文件，监听后端按创建和删除事件更新。两者在收集处均未按这两个后缀区分，图库仍须筛选文件并检测格式 |
| ② 检查蓝图 | 选中后显示可旋转、缩放、重置视角的三维模型，标出原点、尺寸和朝向 | 从 Clipboard 读取方块状态，按本地坐标构建模型。仅选中项维持交互预览，列表使用静态纹理 |
| ③ 世界预放置 | 在准星命中处显示半透明建筑与锚点，可按格移动、旋转、镜像，查看是否忽略空气 | 用独立 ClipboardHolder 保存候选变换。预览和粘贴共用原点、目标、变换与空气策略。取消时丢弃草稿 |
| ④ 确认放置 | 显示最终坐标、方向和写入结果，可撤销 | 内置服务器核对文件与目标后，经 `createPaste(editSession).to(target)…build()` 和 `Operations.complete` 执行。显式指定空气、实体和生物群系策略 |

### 缩略图为什么需要单独实现

WorldEdit 返回方块数据。`ImGui.image` 接收纹理标识。两者之间缺少将建筑绘制成图像的步骤。建议复用 Minecraft 客户端方块模型与当前资源包，在游戏内渲染到纹理，交给 imgui-java 显示。图库和详情共用模型生成逻辑，世界预放置额外应用目标变换与透明材质。

- **取景**　读取 `Clipboard.getRegion()` 和 `getBlock`，按非空气内容的边界居中，统一斜俯视角并留边。展示完整文件尺寸与真实原点。空蓝图明确显示为空，不让偏远原点把主体缩成一点。
- **保真度**　楼梯朝向、玻璃、栅栏连接和液体需结合方块状态与邻居。不能把所有方块画成立方体后标作精确预览。方块实体、动态模型和实体若未绘制，应在详情标明。空气通常不可见，关闭“忽略空气”时需提示可能清除目标方块。
- **资源控制**　优先生成可见卡片，限制同时解码的文件和网格大小。文件读取与渲染线程分开，不能假设 WorldEdit 注册表和游戏模型可以在任意线程访问。缓存至少区分路径、文件变更、资源包和预览版本。大文件先显示尺寸与加载状态，不能用边界框替代图库成品。
- **一致性**　预览后文件变更应要求重新检查。确认时使用同一份已核对的数据。变换要同时处理位置和方向性方块状态，参照 `PasteBuilder.java:166–169` 对 `BlockTransformExtent` 和 `ForwardExtentCopy` 的组合。

## 4. 单机模组的调用边界

1. 客户端保存选点草稿、鼠标命中和预览参数。拖动时只变更草稿。编辑界面需要允许内置服务器继续处理请求，避免暂停世界后同步等待结果。
2. 在内置服务器的执行线程取得当前 `ServerPlayer`，按目标平台适配成 WorldEdit 玩家，再通过 `WorldEdit.getInstance().getSessionManager().get(actor)` 取得 LocalSession。现有模组示例见 `worldedit-core-mc/.../coremc/internal/CoreMcMod.java:346–354`。仅借鉴玩家转换和会话获取，不依赖内部 CUI 处理器。
3. 只读时用 `getSelection(world)` 检查世界与选区完整性，向客户端返回几何数据快照。`getRegionSelector(world)` 遇到不同世界会清空原选择，不能用作跨维度轮询。切换维度后废弃旧预览，提交时重新核对世界、选区与锚点。
4. 写入前检查对应权限、操作参数、范围和上限。直接调用 API 不会自动执行命令上的 `@CommandPermissions`。例如填充和替换分别对应 `worldedit.region.set` 和 `worldedit.region.replace`。优先使用 `LocalSession.createEditSession(actor)` 继承限额、会话遮罩和玩家上下文。
5. 一次确认对应一次编辑会话。参考 `extension/platform/PlatformCommandManager.java:537–538` 的 `remember` 与 `close`，保证异常路径也能关闭并处理已产生的变更。超限可能已部分写入，不可宣称自动回滚。返回执行状态后再更新面板。撤销走同一玩家会话，避免另建与 WorldEdit 命令冲突的历史栈。

## 5. 专业 3D 编辑器交互与组合实现

以游戏世界为主视口。左侧工具栏选择模式，右侧检查器编辑精确数值，底部停靠蓝图库和统计表，视口叠加选框、轴向手柄和落点。当前工具决定控件作用对象，如选区、已有方块或蓝图副本。Esc 取消草稿，确认才写入。文本框输入和预览拖拽应阻止对应游戏快捷键与破坏方块动作。

| 现有框架入口 | 能提供 | Voxitect 仍需完成 |
| --- | --- | --- |
| `ImGui.dockSpace`、`ImGui.image` | 停靠布局、展示预览纹理 | 接入游戏帧、纹理管理、输入焦点和缩放 |
| `ImGuizmo.manipulate` | 基于视图与投影矩阵的操作手柄 | 相机坐标换算、方块吸附、轴向约束、映射回选区或剪贴板参数 |
| `ImGuiImplGlfw.init(window, installCallbacks)` | 接入 GLFW 窗口及回调选项 | 协调 Minecraft 已有回调，核验目标游戏渲染后端与 imgui-java 绑定兼容性 |

**C 类能力**包括图库模型渲染、视口拾取与深度遮挡、自由相机、任意缩放重采样、逐格差异预览、可跳转历史和非破坏性图层。图库模型渲染属于首期必要工作，其余不因框架提供通用控件而自动纳入。尤其不能用“先修改再撤销”模拟实时预览。

### 图标按钮资源

按钮图标统一采用 **自行绘制 SVG → 导出透明 PNG → 在模组内加载纹理** 的流程。保留可编辑的 SVG 源文件，修改图形后从源文件重新导出。图标使用 Voxitect 的原创图形，不提取 Axiom 图标。

建议统一画布、视觉边距和笔画粗细，按实际按钮尺寸与界面缩放倍率导出对应分辨率。客户端将 PNG 加载为纹理，使用 imgui-java 的 `ImGui.imageButton` 绑定独立控件 ID、纹理和显示尺寸（`ImGui.java:3429–3437`）。后续在游戏内检查透明边缘、小尺寸辨识度及选中和禁用状态。蓝图库卡片的建筑缩略图仍由模型渲染生成。

### 扩展工具优先组合 WorldEdit 与模组逻辑

项目采用以下实现顺序。先找能直接完成操作的 WorldEdit API，再组合已有函数与模组逻辑。只有缺失的计算、交互和绘制由模组补齐。C 类表示存在这些缺口，仍可复用 WorldEdit 的方块读取、条件筛选、写入和撤销。以下为设计分析，未新增实现阶段。

| 操作 | 模组内部计算与交互 | WorldEdit 组合方式 |
| --- | --- | --- |
| 套索、魔棒与复合选区 | 套索按投影与深度取得候选位置。魔棒从命中格扩展。两者都保留实际成员，允许加、减、交 | 魔棒先校验种子，再用有范围限制的 Mask 和 RecursiveVisitor 收集位置。把最终成员封装成 Mask，在覆盖全体成员的 Region 内用 countBlocks 和 replaceBlocks。稀疏远距选区可遍历成员调用 setBlock，避免扫描巨大空隙 |
| 对称绘制与连续笔刷 | 按笔触间距采样，生成镜像中心，去除对称面上的重复落点。若重叠会重复增强效果，先合并受影响的格子 | 普通单点效果用 Brush.build。需要逐格控制时用 Pattern 配合 EditSession.setBlock。以一次确认的笔触为一个撤销单元 |
| 贝塞尔路径、悬链线与变径管道 | 计算曲线采样点、半径与截面朝向，在视口调整控制点 | 恒定半径圆截面可把采样折线交给 drawLine 的列表重载。变径或异形截面由模组求实际占用格，再经 Mask、Pattern 与 EditSession 写入 |
| 自由雕刻与保边平滑 | 对局部快照计算强度衰减、受保护边界和新增或移除的位置，避免本轮写入污染邻域采样 | 标准效果复用 SmoothBrush 或 MorphBrush。特殊效果从 Extent 读取邻域，按已计算的差异用 EditSession.setBlock 写回 |
| 多蓝图散布与接地 | 决定候选点、权重、最小间距、每份蓝图的朝向与支撑面。预览后保留落点列表，确认时不重新抽样 | 用 getHighestTerrainBlock 辅助查找地面。每个落点单独设置 ClipboardHolder 的变换，通过 createPaste 和 Operations.complete 写入同一个 EditSession |
| 精确局部预览 | 对受限区域分离原始数据与候选结果，比较变化并绘制。确认前复核源数据是否变化 | 可用 ForwardExtentCopy 复制到 BlockArrayClipboard，在副本上执行接受 Extent 的操作。仅接受 EditSession 的算法不能直接传入 Clipboard，未验证等价性时只显示范围 |

**组合示例：沿弯路布置两种路灯。** 模组根据曲线弧长每隔 8 格生成候选点，根据切线确定朝向。WorldEdit 按地面遮罩查询高度。模组排除悬空和重叠位置，固定每个位置的蓝图、旋转和锚点，显示预放置模型。玩家移动某一盏灯只需调整对应落点。确认后按这份列表粘贴并统一记录历史。这样曲线、散布和单份蓝图放置能共用同一套粘贴流程。

源码中有三处会直接影响组合行为。

- `function/visitor/BreadthFirstSearch.java:127–132,169–183` 的初始 visit 直接入队，回调返回 false 仅影响计数，不能阻止邻居扩展。应在进入搜索前校验起点，在访问条件中限制扩展范围。
- `EditSession.java:774–784` 的高度查询在没有命中时也返回 minY。若得到下界，需要再检查该位置是否符合地面条件，以免悬空落点被贴在世界底部。
- `function/operation/ForwardExtentCopy.java` 默认复制实体。纯方块快照要显式关闭实体复制，并说明预览是否包含生物群系与方块实体。

## 6. 与 Axiom 对照，如何判断编辑自由度

进一步的[逐工具静态对照](Axiom静态对比分析.md)基于本地 `refs/Axiom`，列出 32 个编辑器工具注册点、7 种建造操作及文件格式分支。下表是概览。尤其注意 Axiom 的旧版导出、WorldEdit 的 Sponge v1 读取和状态分组，以及魔棒跨间隔传播的差异。

**长期验收目标是单机创作自由度不低于 Axiom。** 判断标准是同一个作品能否完成、参数能否精确控制、操作能否组合和撤回。菜单数量不代表自由度。本次静态核对本地 6.2.1 样本的类签名、关键调用及 `assets/axiom/lang/en_us.json` 功能键，未运行竞品。下表中的键省略 `axiom.` 前缀。标签能证明有对应交互线索，不能证明算法、性能、完整行为或某功能缺失。

| Axiom 样本中的能力与证据 | WorldEdit 对应能力 | 达到同类操作还缺什么 |
| --- | --- | --- |
| 框选、加选、减选、求交 `tool.selection.*` | `RegionMask`、`MaskUnion`、`MaskIntersection`、`Masks.negate` 可组合编辑条件 | 给离散选择保存独立成员和轮廓。A 减 B 可用 A 与非 B，A 并 B 的遍历范围必须覆盖两者。只加 Mask 不能让所有接受 Region 的工具自动支持复合选区 |
| 魔棒、套索、手绘 `tool.magic_select.* / lasso_select / freehand_select` | `RecursiveVisitor` 加 `BlockTypeMask/BlockStateMask/SolidBlockMask` 可做有界连通搜索 | 限制搜索半径和访问量，定义邻接规则。套索要计算屏幕投影、穿透深度与遮挡 |
| 移动、克隆、堆叠、对称 `buildertool.*` | 移动、复制、阵列可直接复用，`AffineTransform` 支持轴向旋转和负比例镜像 | 拖动微调、可变枢轴、局部坐标、对称笔触去重和一次撤销。矩阵支持缩放不保证体素缩放无孔洞 |
| 形状、曲面、路径 `tool.shape.* / path.*` | 基础几何直接可做。`drawSpline` 使用 Kochanek–Bartels 插值，`makeShape` 支持表达式 | 贝塞尔、悬链线、截面滚转、沿程变径和曲面控制网需补采样与体素化。不能用一条默认样条覆盖全部路径模式 |
| 分析、换材、噪声与渐变 `editorui.window.analyze.* / tool.noise_painter / gradient_painter` | 分布、计数、遮罩、`RandomPattern`、`TypeApplyingPattern` 和 `StateApplyingPattern` 可组合 | 梯度映射、可重复采样、调色板和取样交互。随机分布与空间连续噪声效果不同 |
| 平滑、雕刻、塑形 `tool.smooth.* / sculpt_draw / melt / elevation` | 平滑、形态侵蚀与膨胀、高度图有现成刷子 | 自由三维雕刻、强度衰减、连续采样和保边效果要分别对照。不可把高度图平滑等同于洞穴内壁雕刻 |
| 蓝图浏览与散布 `editorui.window.blueprint_browser.* / tool.stamp.*` | 复用两种文件读取、单蓝图盖印、地面查询与变换粘贴 | 模组补充图库渲染、权重、间距、姿态与地基规则，按第 5 节组合执行 |
| 视角、手柄与展示实体 `keybind.orbit_camera / keybinds.pan_camera / edit_display_entity.gizmo_mode` | WorldEdit 能复制部分实体数据，imgui-java 提供通用手柄 | 轨道相机、正交观察、实体拾取及变换属性编辑需游戏侧实现 |
| 标注、标尺、脚本刷 `tool.annotation / ruler / script_brush` | 坐标、表达式和 Brush 接口提供基础 | 标注持久化、测量吸附和脚本执行环境没有直接等价接口 |

### 静态分析对结论的修正

以下类名均相对样本的 `com.moulberry.axiom` 包。仅记录行为证据，不移植其实现或文件格式。

| 检查位置 | 确认的行为 | 对 Voxitect 的含义 |
| --- | --- | --- |
| `editor.windows.clipboard.BlueprintDirectoryLoader`、`blueprint.BlueprintIo.readHeader`、`editor.schematic.SchematicLoader` | 目录读取路径会检查专用蓝图头。通用加载器另有 loadSponge、loadLegacy、loadLitematic 入口 | 优先让原始 .schem 与 .schematic 并排直接浏览。不能据此断定 Axiom 所有入口都要求转换。Litematic 不在本期范围 |
| `blueprint.BlueprintHeader`、`editor.windows.clipboard.BlueprintBrowserWindow` | 头部记录作者、标签、方块数、缩略图角度与锁定状态。浏览器调用 BlueprintPreview 的 render、mouseMoved、setYaw、setPitch | 能交互查看模型属于对齐项。通用文件不能假设包含同类封面，要从内容生成，缓存与原文件分离 |
| `operations.TypeReplaceOperation` | 调用 Block.withPropertiesOf 和 FamilyMap 的变体转换器 | 单纯保留方向不是优势。WorldEdit 的 TypeApplyingPattern 复制属性，不提供同等的整套方块族映射。楼梯、台阶、墙等变体要分别验证 |
| `tools.magic_select.MagicSelectTool`、`tools.lasso_select.LassoSelect` | 前者有替换、加、减、交模式，后者有深度参数及待处理深度缓冲列表 | 必须测试遮挡物后面的方块是否被选中。仅将屏幕多边形沿 Y 轴拉伸无法等价 |
| `tools.path.PathTool`、`tools.stamp.StampTool` | 路径有五种曲线类型常量和首尾半径。盖印持有蓝图列表、各自配置、机会与间距参数 | 变径路径和混合盖印是可单独验证的能力差距。单样条和单剪贴板刷只覆盖基础用途 |

### 哪些地方有机会做得更好

优先验证下列工作流。它们利用了 WorldEdit 现成能力，是否领先仍需在相同输入下比较。Axiom 已有分析、工具遮罩和蓝图库，不能把这些功能本身当作优势。

| 候选优势 | 建议的实际任务 | 达成与比较依据 |
| --- | --- | --- |
| 统计结果直接驱动精确换材 | 在屋顶中点选统计表里的某种楼梯，只替换选中高度范围内的材质，保留兼容的朝向、上下半部和形状 | `getBlockDistribution` → 状态遮罩 → `TypeApplyingPattern` → `replaceBlocks`。对比误改数、属性丢失数、手动补修次数。不同类型没有共同属性时要明确提示 |
| 复杂条件可重复使用 | 把同一组高度、材质和排除区域条件依次用于计数、替换和笔刷，再用 WorldEdit 撤销最后一步 | 共享条件定义，每次按当前 Extent 重建遮罩。比较重复配置次数、范围一致性和撤销粒度。世界变化后重新计数 |
| 旧蓝图库直接参与创作 | 在混合两种格式的目录中凭缩略图找出目标建筑，检查朝向，按自定义原点贴到已有道路，再撤销 | 比较外部转换次数、试贴次数、落点偏差、旧方块缺失及可见错误提示。未知旧方块应单独计入兼容性缺口 |
| 数值化阵列与交互共用 | 对宽 3 格的构件按 5 格步长复制，随后切换为按构件宽度排列 | 复用两种 stack API。比较能否精确输入、是否需手算、末端误差和撤销次数 |

对比时固定相同存档副本、资源包、输入蓝图和选区尺寸，记录完成操作数、结果差异、预览响应与撤销后残留。无法同版本实测的项标为待验证。套索、自由雕刻、多蓝图散布等独立能力要逐项验收，基础填充做得更快不能抵消缺项。

## 7. 建议验证顺序

以下是后续模组实现的验收用例，本轮未运行。

| 顺序 | 单机实测输入 | 通过条件 |
| --- | --- | --- |
| 1 | 在负坐标选择一格，再选 3×2×4 长方体 | 外框贴合方块，分别显示 1 和 24 格。未选完时允许继续选点 |
| 2 | 在混合材质选区统计并替换指定方块 | 预览不改世界，确认后只替换符合条件的方块，一次撤销恢复 |
| 3 | 同目录放入外观不同的 Sponge v1/v2/v3、旧 MCEdit 和损坏文件 | 两种扩展名均有可辨识缩略图，详情可旋转缩放，损坏项独立报错，原剪贴板不变 |
| 4 | 带偏移原点、朝向楼梯和空气孔洞的蓝图，旋转 90° 后预放置 | 取消不写入，确认后位置和朝向与预览一致，空气策略正确，可撤销 |
| 5 | 预览后改变选区或蓝图文件，或触发编辑上限 | 过期预览不能直接提交，错误与部分写入状态可辨认 |

## 8. 本地证据与版本限制

- `refs/WorldEdit` 快照 `879cb2bed`，`gradle.properties` 为 7.4.7-SNAPSHOT。上文未注明模块的 Java 路径相对 `worldedit-core/src/main/java/com/sk89q/worldedit/`。主要核对 `LocalSession.java:230–295,360–372,429–437,1137–1163`、`EditSession.java`、`regions/`、`command/`、`session/` 和 `extent/clipboard/io/`。
- `refs/imgui-java` 快照 `1bb6fde`。核对 `imgui-binding/src/generated/java/imgui/ImGui.java`、`extension/imguizmo/ImGuizmo.java` 及 `imgui-lwjgl3/src/main/java/imgui/glfw/ImGuiImplGlfw.java`。
- `refs/Axiom-6.2.1-for-MC26.1.jar` 使用 ZIP 目录、模组元数据、语言键及 JDK 25 的 `javap -p -c` 只读检查。窗口名可识别蓝图库、材质、工具参数和历史等功能类别，不能据此推断内部实现。其目标为 26.1，而 WorldEdit 快照的 `gradle/libs.versions.toml` 指向 Fabric Minecraft 26.4.1。样本版本不决定 Voxitect 的目标版本。
- 本轮只验证静态源码与环境。尚未验证特定 Minecraft、加载器、WorldEdit 和 imgui-java 组合的实际运行效果。参考资料位于本地忽略目录，不随项目提交。
