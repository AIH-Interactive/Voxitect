# Voxitect 交接记录

## COMPLETED · 2026-12-27 · 多人 M7

- **PASS**　M0～M7 功能已实施。103 项单测与两个发布包检查通过。Bridge 在 FAWE 预览、取样和复制时验证区域，在首次写入前加载本世界历史，兼容两种 MAX_CHANGES 字段类型。不可用的引擎方块表会阻止打开编辑器。普通客户端加入、权限拒绝、双引擎冲突、世界边界、WorldGuard 区域、共享命令历史、草稿过期、Velocity 转服及 ViaVersion 蓝图道路已实测。
- **PASS**　两个未装 WE 的客户端以 OpenGL 和 Vulkan 同时连接 Fabric 26.4.1 专用服。首次测试中白名单挡住访客，保留服务器白名单并只加入两名测试玩家后通过。两份 UUID、同时在线时间、私人和公开目录、三份 NBT 尺寸均已交叉核对。访客提权后在 60 格配置下保存 72 格。重叠提交拒绝，反向恢复 50 格、保留冲突 10 格，双方各写 12 格，历史各 3 和 2 笔，跨维度后旧预览失效。专用服无 UI 类或 Voxitect 原生库。局域网宿主从单机切到 Fabric 会话，63 格 Gizmo 编辑和撤销重做通过。隔离世界保存曾耗时约 92 秒，栈停在 RegionFile.write 的 pwrite0，最终自行退出。慢写根因尚未确定。
- **兼容范围**　25 个正式版名称，38 个独立服端构建。73 种有候选发行物的组合里，69 种至少有一份通过。计入不同引擎发行包的补测共 78 条，69 PASS、9 FAIL。另 27 格为别名、缺服端或缺引擎。Spigot + FAWE 在 1.21.11、26.1.2、26.2、26.3 未找到通过的版本。该四版已验证 Spigot + WE 和 Paper + FAWE。其他失败及通过的替代包见 [服主指南](MULTIPLAYER.md)和[构建记录](tools/multiplayer/compatibility.csv)。若上游新增修复包，按同一目标版本补测并保留原失败行。WE / FAWE 源码保持冻结。
- **交付与证据**　变更集中在 bridge/src、service/src、fabric 的验收模组与 Gradle 配置、tools/multiplayer、手动工作流、README 和服主指南。日志在 build.log、bridge/build.log 及 build/multiplayer/ 各记录目录。双人证据在 build/multiplayer/fabric-pair-76b8kllz/ 与 build/clientTest/pairone/OpenGL/、pairtwo/Vulkan/。本地 build/Voxitect-M7-screenshots.zip 包含 192 张逐字节核对的游戏截图及指南。发布物 fabric/build/libs/voxitect-0.1.0-universal.jar、bridge/build/libs/voxitect-bridge-0.1.0.jar 的 SHA-256 分别为 `2b9869d30ff7b75fbb2aa835cc6bea51c5c6bca8abeceddde818493f1d05f47d`、`26e0901fb51fe0985e7caa64a279b8b8cca8102221c7fe4f35d180cd9947ccdc`。216 个项目与 806 个 Axiom Java 文件中未发现规范化连续六行匹配，发布包无对应代码和元数据引用。该比对无法排除短片段或改写。
- **Git 与未执行项**　分支 main，M0、M1 已推送。M2 至 M7 逐阶段本地提交后统一快进交付至 origin/main。本条随 M7 提交，实际提交号和远端核对结果登记于本机 docs/开发进程.md。无范围外已跟踪改动，保留既有 .codex/、.codex-attachments/ 和根目录分析文件。原始游戏目录与本地计划不提交。本轮实测为 Windows x64，本地通用包另含已缓存的 Linux x64 musl。云端构建、其他原生平台和公网账号联调未执行。生命周期测试 SKIPPED (Prohibited by user policy)。

## IN_PROGRESS · 2026-12-27 · 多人 M6

- PASS 102 项单测与双包验证。单机 OpenGL 回归通过。Fabric 26.4.1 无 WE 客户端 OpenGL 和 Vulkan 实测 149 格表达式，预览与确认间再检查冲突，独立恢复 147 格、保留外部修改 2 格，水流三步 25 格。1.20.1 Spigot + WE 和 Paper + FAWE 均通过拒绝越权、两步定位、外部命令使列表过期及全跳过不记账。
- 变更范围为 common/src fabric/src protocol/src service/src tools/multiplayer。日志在 build.log、bridge/build.log 和 build/multiplayer/。截图 build/clientTest/remoteadvanced/{OpenGL,Vulkan}/{expression,history,reverse,fluid}.png。独立恢复须保有原权限、引擎记录与本次连接的成功写入明细，每人最近 16 笔、累计 262144 格。单机首次 OpenGL 资源加载退出 0xC0000005，无错误转储，增加 JVM 库日志后功能与正常退出均通过，初次原因未确认。下一步 M7 核对正式版矩阵、双玩家同服与安装文档。
- Git 分支 main。本条随 M6 提交，按更新后的用户要求先本地提交，全部完成后整理再统一推送，实际哈希见本地 docs/开发进程.md。保留原有未跟踪目录与分析文件。生命周期测试 SKIPPED (Prohibited by user policy)。

## IN_PROGRESS · 2026-12-27 · 多人 M5

- PASS 98 项单测和双包验证。Fabric 26.4.1 无 WE 客户端 OpenGL 与 Vulkan 实测本地、个人和公共库，双向同名冲突各自重试、服务器曲线铺路 309 格和本地 144 格粘贴撤销。单机实读 16,783,479 字节 / 262,656 格。1.20.1 插件服三片传输、访客隔离、只读原库与旧引擎状态拒绝通过。 Paper + WE 与 Spigot + FAWE 通过原引擎命令重新加载导出文件。
- 变更范围为 bridge/src common/src fabric/src protocol/src service/src tools/multiplayer。日志在 build.log、bridge/build.log 和 build/multiplayer/。单机第一次 OpenGL 点击位置过时，修正重置按钮坐标后核对两后端。区块保存等待约 106 秒，栈在 build/multiplayer/library-stack.txt，IOWorker 写 RegionFile。多人 OpenGL 初版模型假色，改为资源包模型，已核对 Vulkan 实机图 build/clientTest/remotelibrary/Vulkan/{private,partial,sweep}.png。远程支持纯方块 Sponge v1–v3 读取，含实体或群系数据和 MCEdit 需先在单机处理。下一步 M6 完成表达式、有限步流体及历史。
- Git 分支 main。本条随 M5 提交，按更新后的用户要求先本地提交，全部完成后整理再统一推送，实际哈希见本地 docs/开发进程.md。保留原有未跟踪目录与分析文件。生命周期测试 SKIPPED (Prohibited by user policy)。

## IN_PROGRESS · 2026-12-27 · 多人 M4

- PASS 87 项单测和双包检查。26.4.1 专用服零 native，无 WE 客户端 OpenGL / Vulkan 铺设 9×16 贝塞尔和 9×3 手绘道路、逐笔预览、地形。1.20.1 插件服四组合验证高级编辑，Spigot + WE 另验圆柱、椭球、凸体、多边形和套索。Paper + FAWE 与 Spigot + WE 均拒绝预览后撤权的写入。
- 变更范围为 bridge/build.gradle bridge/src common/src fabric/src protocol/src service/src tools/multiplayer。日志在 build.log、bridge/build.log 和 build/multiplayer/。首次 OpenGL 道路两端有圆角，增加端部逐格测试，裁掉曲线端外投影，Vulkan 复核写入 301 / 246 格。截图 build/clientTest/remoteroad/Vulkan/{bezier,freehand}.png。双玩家同时冲突留至 M7。下一步 M5 接入个人、公共和本地蓝图。
- Git 分支 main。本条随 M4 提交，按更新后的用户要求先本地提交，全部完成后整理再统一推送，实际哈希见本地 docs/开发进程.md。保留原有未跟踪目录与分析文件。生命周期测试 SKIPPED (Prohibited by user policy)。

## IN_PROGRESS · 2026-12-27 · 多人 M3

- PASS 82 项单测、两种 JAR 检查，26.4.1 Fabric 真实 OpenGL 和 Vulkan 客户端未装 WE，拖动 X 轴，统计及预览 63 格、确认、撤销重做与 Ctrl+D。1.20.1 Spigot + WE、Paper + FAWE 24 格实写，命令互撤、重复确认、访客越权及外部方块变更拒绝通过。
- 变更范围为 bridge/src common/src fabric/src protocol/src service/src tools/multiplayer。日志在 build.log、bridge/build.log 和 build/multiplayer/。首次 OpenGL 在注册时过早查询 canSend，改到 JOIN，Vulkan 实测通过并加日志断言。FAWE 命令提示先于落块，测试改为核验世界，实测金块约 103 ms 后可见。截图 build/clientTest/remoteedit/{OpenGL,Vulkan}/。双客户端同服验收留至 M7，M4 继续完成逐笔历史和工具。
- Git 分支 main。本条随 M3 提交，按更新后的用户要求先本地提交，全部完成后整理再统一推送，实际哈希见本地 docs/开发进程.md。保留原有未跟踪目录与分析文件。生命周期测试 SKIPPED (Prohibited by user policy)。

## IN_PROGRESS · 2026-12-27 · 多人 M2

- PASS 协议、权限和包检查，26.4.1 Fabric + WE 无本地 WE 客户端按 Y 进入远程编辑器，专用服零 native。1.20.1 Paper + WE、Spigot + WE/FAWE 握手，Spigot 缺引擎、普通访客、错误协议及旧会话拒绝通过。
- 变更范围为 settings.gradle bridge/build.gradle bridge/src fabric/build.gradle fabric/src service/src service/build.gradle tools/multiplayer/bridge_check.py。日志在 build.log、bridge/build.log 和 build/multiplayer/。截图 build/clientTest/handshake/OpenGL/handshake.png。真实代理转服 MANUAL/PENDING。下一步 M3 处理本人选区、预览确认、历史和 Gizmo。
- Git 分支 main。本条随 M2 提交，按更新后的用户要求先本地提交，全部完成后整理再统一推送，实际哈希见本地 docs/开发进程.md。保留原有未跟踪目录与分析文件。生命周期测试 SKIPPED (Prohibited by user policy)。

## IN_PROGRESS · 2026-12-27 · 多人 M1

- PASS 协议、Bridge 单测和双端包检查，26.4.1 无 WE 真实客户端连接无 WE 的专用服并解析多人界面；服务端类、动态库日志及目录未发现 UI 加载或 native 提取。
- 变更范围为 settings.gradle bridge/build.gradle common/build.gradle common/src/main fabric/build.gradle fabric/src/main fabric/src/clientTest protocol/src tools/multiplayer/fabric_check.py。日志在 build.log、bridge/build.log 和 build/multiplayer/。证据为 build/multiplayer/fabric-link-vseia3q5/server-vm.log 和 build/clientTest/link/OpenGL。M0 首次 Spigot+WE 保存等待超时，整次脚本 FAIL，02:33:44 服端日志确认三维度最终均已保存。后续独立测试服使用非同步区块写入。M2 接入实际握手并检查权限。
- Git 分支 main。本条随 M1 提交，按阶段正常推送并校验 origin/main，实际哈希见本地 docs/开发进程.md。保留原有未跟踪目录与分析文件。生命周期测试 SKIPPED (Prohibited by user policy)。

## IN_PROGRESS · 2026-12-27 · 多人 M0

- PASS 1.20.1 同一 Bridge 在 Spigot 3871、Paper 196 分别读取 WE 7.2.20（Java 17）、FAWE 2.11.0（Java 21）本人 Actor 和 24 格选区，2 项单测通过。
- 变更范围为 .gitignore build.gradle settings.gradle bridge/build.gradle bridge/src tools/multiplayer/bridge_check.py。日志在 build.log、bridge/build.log 和 build/multiplayer/。M0 包 SHA256 8119d40143df559da8d069d270c844c7ba0adf4a2a85e9f8a3bae01aff48fe44。首轮 Spigot+WE 保存较慢，线程栈定位 RegionFile.pwrite，仍在跟踪。Paper+FAWE Java 17 因 Linbus class 65 失败，原包切到 21 通过。1.21.11、26.3、26.4.1 已比对官方候选包和公开签名，实服另验。下一步 M1 双端隔离。
- Git 分支 main。本条随 M0 提交，按阶段正常推送并校验 origin/main，实际哈希见本地 docs/开发进程.md。保留原有未跟踪目录与分析文件。生命周期测试 SKIPPED (Prohibited by user policy)。

## MANUAL/PENDING · 2026-12-27 · 取消选择、逐笔预览与玩家显隐

- main 基线 bc48381。本条随功能合并提交并直接推送 origin/main，推送结果以远端同名提交为准。范围含 README、common 的选择与笔迹逻辑、面板和输入、Fabric 可见性 Mixin、单测及客户端探针。保留未跟踪的 .codex、.codex-attachments、Axiom授权机制分析.md。
- 原先每次松手都替换唯一预览。现在手绘、方块笔刷和表达式按笔累计，路径按控制点快照回退。Ctrl+Z/Y 优先操作当前预览，Enter 合并提交，Ctrl+D 清除选择。切换工具前请确认笔迹，逐笔历史不跨工具或会话。视图默认隐藏自身。
- PASS　Windows 71 项单测、verifyPackage、clientTestJar。fabric/build/libs/voxitect-0.1.0-universal.jar 的 SHA-256 为 89371cf11469bdfed125fe8f38185b5383c776d36cd152d94c6420056193e362。复用 native，未触发 CI。
- PASS　RTX 5060 Laptop 上 OpenGL Ctrl+D 和 Vulkan 菜单分别清除长方体及复合选区。两端均验证单点、过期保护、历史不变、玩家隐藏和恢复、重叠绘制、逐笔撤销重做及合并写入后一次 WorldEdit 撤销。日志及截图见 build/clientTest/deselect/{OpenGL,Vulkan} 和 build.log。
- FAIL　两个图形任务在 GPU_CHECK PASS 后均停在临时世界保存，线程栈为 ChunkMap.saveAllChunks:439 等待 CompletableFuture，已停止两个独立测试进程。普通存档影响未知，下一步根据区块保存依赖与测试写入坐标排查，勿用重要存档验证。生命周期测试 SKIPPED (Prohibited by user policy)。

## COMPLETED · 2026-12-27 · 单机编辑器与本地通用包

- 已完成 D0–D3、F0–F12 及用户增补。使用方法和依赖见 README.md，构建步骤见 native/README.md。单机编辑需要 WorldEdit，未安装时聊天提示并拒绝打开。服务器分类、服务器或两端保存、Bridge 联机接入只在本地计划中登记，下期另做。
- PASS　最终包为 fabric/build/libs/voxitect-0.1.0-universal.jar，14,135,858 字节，SHA-256 为 1d74ebd67566d07b9e4eeef3ff88bf2014592dc7e00366124f258746043692f0。包含 Windows x64 和 Linux x64 musl，已用两个平台的 JDK 25 验证 JNI。66 项单元测试，包隔离与图标检查，Windows 真机 OpenGL、Vulkan 公路及 Gizmo 的写入、撤销与恢复、无 WorldEdit 聊天提示均通过。证据在 build.log、build/clientTest/road 和 build/clientTest/optional。
- 来源检查覆盖项目 133 个 Java 文件、参考版本 6.2.1 的 806 个 Java 文件、依赖树、发布包及内嵌绑定。词法命中为通用三维遍历循环，100 张项目 PNG 与 67 张参考 PNG 没有相同像素。两个包唯一同内容文件为上游 imgui-java 的 MIT 许可证。曾将 Axiom 用作功能对照，本次检查未发现直接引用或专有实现、资源的复制证据。检查无法排除短片段和改写。
- MANUAL/PENDING　非 Windows 游戏界面、其他五个平台、输入法与动态资源包组合。手动 Actions 未触发。资源加载阶段偶发 0xC0000005 未定位，详见下方原生库记录。生命周期测试 SKIPPED (Prohibited by user policy)。
- Git　分支 main。按用户确认将未发布的提交按功能整理后正常快进推送到 origin/main，发布前保留本地恢复分支 before-universal-0.1.0。交付提交包含本记录，最终哈希与远端核对结果另记于本地 docs/开发进程.md。保留已有未跟踪的 .codex/、.codex-attachments/ 和根目录的 Axiom 分析文件。下文为历史快照，其中阶段哈希、旧包路径与当时的待办对应整理前的版本。
- 后续验证　需要扩展平台时手动运行 Build universal JAR，在汇总页核对平台清单并分别验证真机。若资源加载再出现异常，保留 JVM 或 Windows 故障模块信息和该次游戏日志。

## IN_PROGRESS · 2026-12-27 · 原生库与通用包

- 在本地 main 的 F12（70f4d15）上完成 native/、手动工作流、Fabric 装配、按 JVM 选库、内置 Noto Sans SC 和相关检查。通用包位于 fabric/build/libs/voxitect-0.1.0-universal.jar，实际包含 Windows x64 和 Linux x64 musl。前者经 MSVC，后者经局域网构建机 Alpine Release 验证。普通 glibc JVM 未适配。
- PASS　build.log 中 66 项测试、100 张图标、包依赖与 JNI，两台 JDK 25 同包返回 ImGui 1.92.7、RGBA ff8000ff。build/clientTest/compare/OpenGL、road/Vulkan 和 road/OpenGL 为真实窗口。四点贝塞尔 325 格，六点手绘 343 格，均验证 Gizmo、写入、撤销、恢复。已修正实机测试的帧同步和撤销按钮定位。
- PASS　actionlint 1.7.12，CI 命令的 Gradle 任务图不含测试编译或执行。错误 ABI 跳过，无有效平台时拒绝组包。工作流仅手动，按要求未触发。Linux 实机图形界面、其余五个目标及手动输入法 MANUAL/PENDING。生命周期测试 SKIPPED (Prohibited by user policy)。
- 风险　OpenGL 客户端曾在加载原版资源时以 0xC0000005 退出，无 JVM 崩溃报告，尚未打开编辑器或加载本项目 JNI。仅在测试进程临时限制 max.bg.threads=3 后手绘路径通过，根因未确认。下一步汇总来源核对、主 README、整理未推送历史和验收。外部参考、本地记录与附件不提交。

## IN_PROGRESS · 2026-12-26 · F12

- `main` 本地 F11 af0052c 后已完成 F12。包括高级画笔、流体、标尺标注、草稿、共享历史定位与有冲突保护的独立恢复，增加视线套索和水平魔棒，修正蓝图方块实体位置元数据误报。实现分布于 common 的 client 和 world、Fabric 单机桥接与独立测试模组。
- PASS　63 项测试、包结构和 100 个图标。build.log、build/clientTest/advanced 两后端和 compare/Vulkan。127 格笔画恢复与读回，冲突跳过 2，模拟 25 水/13 岩浆同刻撤销。24 格折线、5 种标注、恢复 213 格路径。Sponge v2 测物品、文字、实体开关与朝向。视线套索 63 格。WE 优化历史需配对双向迭代器，枚举依赖 7.4.7 的只读字段。手动输入法和资源包组合 MANUAL/PENDING。生命周期测试 SKIPPED (Prohibited by user policy)。
- 接续原生库手动构建与分平台交付、最终来源核对和主 README。服务器分类与三种保存位置仅记入下期 Bridge 需求。计划和进度仅本地。用户确认阶段本地提交，整理后直接发布到 main。远端基线 bcbfed2，无推送。未跟踪用户文件和附件不暂存。

## IN_PROGRESS · 2026-12-26 · F11

- main F10 73ddc62，F11 增加 ScatterLayout、ScatterOps、ScatterDraft、ScatterPanel、ScatterLayoutTest 和实机 ScatterCheck/ScatterProbe，修改 BlockPlan、图库、视口、Gizmo 与检查器。用户指定分阶段本地提交，未推送，保留未跟踪 .codex/、Axiom授权机制分析.md。进度见 docs/开发进程.md。
- PASS　51 项单测及打包。真实 3×3 和 7×5 斜坡混放，Vulkan 选区播撒 10 项手调为 9 项共 863 格，OpenGL 拖画 9 点手调为 8 项共 538 格，模型预览、旋转、镜像、地基、无命中跳过、拒绝陈旧预览、整批读回和撤销均核对。见 build.log 与 build/clientTest/scatter。散布只处理非空气方块和方块实体，跳过普通实体、结构空位与群系，手调不重抽。
- 下一步 F12 标尺、标注、受限表达式、有限步流体、历史定位与独立恢复、草稿恢复、全功能对照、来源检查和主 README。输入法等人工项目仍 MANUAL/PENDING。生命周期测试 SKIPPED (Prohibited by user policy)。

## IN_PROGRESS · 2026-12-26 · F10

- main 本地 F9 a854e65，本次加入 PathCurve、PathMesh、PathSurface、PathOps、PathDraft、PathPanel、视口和 Gizmo 改动、RoadCheck 与 RoadProbe 测试以及 examples/roads 两份蓝图。仅本地提交，保留既有未跟踪 .codex/、Axiom授权机制分析.md。参考 docs/开发进程.md、docs/Voxitect开发计划书.md。
- PASS　47 项单测与 Fabric 包检查。见 build.log 与 build/clientTest/road 的两套实机截图。Vulkan 贝塞尔 9×16 改 325 格，OpenGL 从已铺的 9×3 手绘延伸改 343 格。局部切向延长、Esc 取消竖向拖动、再升高 3 格，预览与实际世界一致，一笔撤销后原 27 格保留，控制点独立恢复。12 种模式均有世界写入与恢复证据。仅支持单层 X 奇数宽的路面样例，其他纵向花纹按 Z 循环，整格台阶。
- 接续 F11 散布，F12 已确认边界，完成后进行 Axiom 来源核查和 README。真实输入法、非默认资源及若干人工项 MANUAL/PENDING。生命周期测试 SKIPPED (Prohibited by user policy)。

## IN_PROGRESS · 2026-12-26 · F9

- main 本地 F8 e02fa76，当前 F9 增加 BrushField、BrushOps、BiomeBrush、TerrainBrush、BrushDraft、BrushPanel、测试，修改视口、预览、群系写入核对和 PasteProjection。记录在 docs/开发进程.md。用户指定不推送，未触碰原有 .codex/、Axiom授权机制分析.md。
- PASS　38 项单测、打包，真实 Vulkan / OpenGL 绘制 155 格，18 种模式及洞穴、相邻群系粘贴、写入与撤销，见 build/clientTest/brush 和 build.log。第一版表面笔误涂背面已修正。当前实际游戏区段最终群系为每轴 16，区别于噪声群系每轴 4。测试世界默认沙漠，已改用不同目标并补同值零改动检查。OpenGL 确认修正后的陶瓦覆盖预览。
- 21:49 左右用户看到窗口未响应。测试断言失败退出时，线程栈为保存临时世界的 RegionFile.write，约 87 秒后进程自行退出。测试模组改用原生保存界面持续处理窗口消息，未改正式客户端。手工输入法和复杂动态资源仍 MANUAL/PENDING。生命周期测试 SKIPPED (Prohibited by user policy)。
- 下一步 F10 路径控制点及必验 Gizmo、双向混凝土公路蓝图与曲线铺设，然后 F11、F12、来源核查和 README。

## IN_PROGRESS · 2026-12-26 · F7、F8

- main 仅本地提交，保留 .codex/、Axiom授权机制分析.md 和忽略的 docs。5919969 已实现并验证选区/落点 Gizmo，beb3ac1 已完成 F7。F8 修改 BuildGeometry、BuildOps、BlockPlan、BuildDraft、BuildPanel、CandidateGhost、EditorState、Viewport、VoxitectScreen、WorldPanel、Edits 和对应测试。进度见 docs/开发进程.md。
- PASS　F7 不规则选区凹角、减选孔洞、空气和方向状态，见 build/clientTest/shape/Vulkan。F8 共 35 项单测，Fabric 发布包检查，真实 Vulkan / OpenGL，见 build.log 和 build/clientTest/build。3 格构件相邻或间隔排列、镜像轴去重、14 种模式，俯视拖画 19 格，OpenGL 更改接触面后预览重算，提交和整笔撤销。形体候选、普通编辑的材质/清除高亮最多 2048 格，更多格数有说明。生命周期测试 SKIPPED (Prohibited by user policy)。
- 下一步 F9 材质与地形、F10 贝塞尔公路和可恢复控制点 Gizmo、F11 散布、F12 已确认的边界，最终 Axiom 核对及 README。用户要求服务器接入留到下一个计划。手工输入法、硬件及动态资源项 MANUAL/PENDING。

## IN_PROGRESS · 2026-12-26 · 首版 F6 与必验 Gizmo

- main 本地 37b831b（快捷栏）、13ff843（F6）、本次 Gizmo 相关 Gizmo、GizmoControls、GizmoOverlay、EditorState、Viewport、VoxitectScreen、Box、实机拖动和单测。用户要求仅按阶段本地提交，未推送，保留 .codex/、Axiom授权机制分析.md、本地 docs。进度、版本和首版用法在 docs/开发进程.md。
- PASS　F6 独立文件、原点及目标、实际 GPU 深度与半透明模型，Vulkan/OpenGL 都确认 164 格、撤销零残留，原剪贴板不变。29 项单测。必验 Gizmo 在 Vulkan 俯视和 OpenGL 斜视实测沿轴、Esc 中止当前拖动、六面中的 Z 面、剪贴板与蓝图平移、旋转和实际写入回读。修复 OpenGL 斜视中旋转环边缘命中 X 轴的问题。见 build.log、build/clientTest/{placement,gizmo}。生命周期测试 SKIPPED (Prohibited by user policy)。
- 按 docs/Voxitect开发计划书.md 继续 F7–F12，F10 还需路径点 Gizmo、用户混凝土公路。全部完成后根据用户要求核对有无引用或照抄 Axiom、补项目主 README 使用说明。不能改 refs，服务器接入另立计划。

## IN_PROGRESS · 2026-12-26 · 阶段Ⅱ F5、快捷栏

- main 本地 f14a232 后为 c5adb6d（F5），本次用户补充快捷栏涉及 VoxitectClient 和 GraphicsCheck。按用户决定仅本地提交，保留 .codex/、Axiom授权机制分析.md 与本地 docs。验收截图及日志见 build/clientTest/{library,hotbar} 和 build.log。
- PASS　23 项单测、包隔离。10 份独立图库样本，四种格式、损坏与规模限制、真实纹理、选区保存、旧图转换和文件夹浏览。Vulkan 41 ms、OpenGL 38 ms 首图。已修复图集 ID 使用和起拖首帧位移。OpenGL 二级目录与拖动量验证通过。Vulkan 快捷栏、选中框、副手槽和持物提示隐藏，退出恢复主副手物品。生命周期测试 SKIPPED (Prohibited by user policy)。
- Vulkan 资源加载也有一次进世界前返回 0xC0000005，无 JVM 栈，开启系统与 GC 日志后功能验证通过，无法归因。动态方块实体等不在静态缩略图中。物品栏旁观模式单独验收 MANUAL/PENDING。
- 下一步 F6 至 F12。详见 docs/Voxitect开发计划书.md，含 F10 用户公路要求、F12 范围和最终新增的 Axiom 依赖、代码、素材核对。服务器实现留到下一份计划。

## IN_PROGRESS · 2026-12-26 · 阶段Ⅱ F4 与用户增补

- main 本地 df7959c 后为 b96e3cc（独立鸟瞰相机）、eaf352f（F4 剪贴板）、06a9bd5（WE 可选判断），本次选材涉及 BlockCatalog、BlockPicker、ImGuiMesh、ImGuiRenderer、VoxitectScreen、相关面板和 fabric 的单人世界测试模组。按用户约定分阶段本地提交，不推送。保留 .codex/ 与 Axiom授权机制分析.md。
- PASS　B 俯视、Home 复位、隐藏手臂和恢复，OpenGL/Vulkan 实机。F4 原点 12 对齐 100 左界 98、楼梯旋转镜像、空气、重叠移动、剪切及实体撤销。无 WE 客户端正常入单机，按 Y 在聊天历史提示且未开界面。有 WE 客户端两后端均可从 1312 项中按命名空间选中测试模组的 vxcheck:plum_tile，经实际界面确认、写入、撤销。21 项单测和发布隔离检查。见 build.log 和 build/clientTest/{camera,clipboard,optional,palette}。OpenGL 一次在资源重载期间于进入世界前返回 0xC0000005，无 JVM 故障栈；加入诊断日志后功能验证通过，原因未明。生命周期测试 SKIPPED (Prohibited by user policy)。
- 计划以 docs/Voxitect开发计划书.md 为准，进度见 docs/开发进程.md。服务器 Bridge 仅记录到下一份计划，本轮不做协议。F10 用户指定贝塞尔路段与中白线双向各 4 格混凝土蓝图。下一步 F5 蓝图库与本地文件，继续至 F12。

## IN_PROGRESS · 2026-12-26 · 阶段Ⅱ F2–F3

- 本地 main 已有 98e08d6、67da5f4。F3 改动为 common 的 Edits、Materials、EditContext、Selections、EditorState、Viewport 和 agy 面板，Fabric 请求作用域、原生客户端测试与限制单测。仅按阶段本地提交，保留 .codex/ 与 Axiom授权机制分析.md。具体哈希见 git log 和本地 docs/开发进程.md。
- PASS　F2 的 12 项单测与 Vulkan 选区分析。已修复关闭游戏时屏幕清理已释放 ImGuiIO 引发的原生崩溃。F3 的 14 项单测与 OpenGL 单人世界，4 东向换材、6 西向不变、共享命令历史、遮罩、超限、拒绝过期确认、清空、部分写入回读与撤销，详见 build.log 及 build/clientTest/{selection/Vulkan,material/OpenGL}。生命周期测试 SKIPPED (Prohibited by user policy)。
- 下一步 F4。继续 F4–F12，双图形后端并经常查询 minecraft-dev。每阶段先公共逻辑，再按约定交给 agy 实现界面。按 docs/Voxitect开发计划书.md 中已确认的 F12 三项边界实施。

## COMPLETED · 2026-12-26 · 阶段Ⅱ F1

- 已恢复。main 基线 144eecd，本次提交包含 EditorState、Viewport、VoxitectScreen、WorldPanel、PanelWidgets、ViewportTest、fabric/build.gradle 和 GraphicsCheck。按用户决定只做本地提交，保留未跟踪 .codex/ 与 Axiom授权机制分析.md。
- PASS　7 项单测、发布包检查、F1 实机 Vulkan 与 OpenGL，1280×720 和 1920×1080、GUI 2/3、右键转向、负数坐标、参考点、Esc 及选区保留。菜单高度重复由 agy 修复后已通过 OpenGL 截图确认。日志 build.log，截图 build/clientTest/workspace/{Vulkan,OpenGL}/。生命周期测试 SKIPPED (Prohibited by user policy)。
- 用户要求继续 F2 至 F12。下一步 F2 长方体选区与统计。详见本地 docs/开发进程.md 和 docs/Voxitect开发计划书.md，F12 三项用户决定已记录。

## COMPLETED · 2026-12-26 · 阶段Ⅱ F0

- 用户要求经常通过 minecraft-dev 核对 26.4.1，同时支持 Vulkan 和 OpenGL。已建 mojmap 索引。用户明确本阶段仅本地提交，功能整理后再推送。详细进度见本地 `docs/开发进程.md`，计划见 `docs/Voxitect开发计划书.md`。
- 完成 Gradle Wrapper 与双模块构建，common 的 WorldEdit 查询、ImGui 原生 GUI 渲染、输入、agy 只读面板、语言与单测，fabric 的模组入口、内置服务器调度、打包检查及独立 clientTest。调整 .gitignore 忽略 common 测试日志。真实单人世界按 Y 打开，退出输入后 Esc 返回。
- PASS　`:common:build :fabric:build :fabric:clientTestJar`，5 项单测，发布包资源及隔离检查。实际 `:fabric:checkVulkan`、`:fabric:checkOpenGL` 均在 RTX 5060 Laptop GPU 成功，确认原选区 24 格、输入焦点、中文、透明图标、缩放和游戏恢复。日志 `build.log`，实机截图 `build/clientTest/{Vulkan,OpenGL}/*.png`。产物 `fabric/build/libs/voxitect-0.1.0.jar`。
- 仅验证 Windows x64 与本机微软雅黑。GUI 3 字形略软。系统输入法候选窗 MANUAL/PENDING。离线测试账号 Realms 鉴权报错不影响单机。测试完成日志去重只重新编译。生命周期测试 SKIPPED (Prohibited by user policy)。
- Git　main，F0 之前为 fdfe448，本次随 F0 本地提交，不推送。提交哈希见 `git log -1` 和本地进度表。工作区保留用户未跟踪的 `.codex/`、`Axiom授权机制分析.md`。不改动 refs。
- 下一步　F1 尚未开始。先按 P01/P06/P13 和计划核对编辑器输入优先级、视口命中与基础线框。公共逻辑和 Fabric 接入由 Codex 负责，界面交给 agy。显示名不可用时已验证 `gemini-4-neon-low` 可用。

## COMPLETED · Axiom 6.2.1 精细静态对照

- 主文档第 5 节已记录按钮图标使用原创 SVG 自绘后转透明 PNG，核对 imgui-java 的 imageButton 入口。本阶段未制作图标资源。

- 基线 `7093036` 已推送并核对。新增 `docs/Axiom静态对比分析.md`，在 `docs/WorldEdit可视化能力分析.md` 第 6 节加入入口，更新本记录。只读分析 `refs/Axiom` 与 WorldEdit，未运行 Axiom 或改动参考文件。
- PASS　核对模组元数据、32 项工具注册及 JAR 类文件、7 项建造操作、47 处源码定位、Markdown 表格与链接。JDK 25 javap 核对 12 个字节码标记与 32 处列表添加调用。日志见本地 build.log。
- MANUAL/PENDING　静态能力差异不代表游戏表现。后续按新文档第 5 节的 8 组输入核对，优先验证旧版蓝图原点与实体、状态分组和跨间隔选择。SKIPPED　文档阶段无模组构建，生命周期测试按用户要求跳过。
- Git 记录时位于 main，只有上述三项待提交并推送 origin/main。最终提交以 git log -1 和远端 main 为准。

## COMPLETED · WorldEdit 与模组组合实现分析

- 前一阶段 `881f88a` 已推送并验证远端一致。本次在分析文档第 5 节补充六种组合实现，修正蓝图接地的分工，仅修改文档及本记录。
- PASS　六行方案表、八项 WorldEdit 源码静态检查和 git diff --check。日志追加至本地 build.log。当前 main 分支以 881f88a 为基线，记录时两个文档待提交并推送，无其他改动。运行验证仍为 MANUAL/PENDING。

## COMPLETED · 单机可视化能力分析与 Git 忽略规则

- 已完成 `docs/WorldEdit可视化能力分析.md`、`.gitignore` 与本记录。原忽略路径为 `/ref/`，现匹配 `/refs/`。未改参考仓库或运行 Axiom，未创建模组工程。
- 单机模组优先使用 WorldEdit API，UI 框架为 imgui-java，无 Axiom 依赖。首期包含 .schem 和 .schematic 的可视化蓝图库，服务器桥接另立计划。长期以不低于 Axiom 的创作自由度验收。
- PASS　静态核对 WorldEdit 879cb2bed、imgui-java 1bb6fde、Axiom 6.2.1 样本。使用用户配置的 `usejdk 25` 验证 Java 与 javac 25.0.2，仅对调用终端生效。Markdown 表格、关键主题及 17 个 Git 忽略与保留路径验证通过，日志为本地 `build.log`。
- SKIPPED　无可构建模组，未执行构建或游戏测试。生命周期测试 SKIPPED (Prohibited by user policy)。
- MANUAL/PENDING　尚无运行时对比结果。旧 .schematic 只能读取，未知方块可能丢失。参考游戏版本不同。下一阶段先确定目标游戏、加载器及匹配的 WorldEdit，再按分析文档第 7 节验证。多人桥接不在本阶段。
- Git 快照　分支 `main`，基线 `63b877d`。记录写入时仅上述三个路径待提交，计划同一里程碑提交并推送 `origin/main`。提交后用 `git status -sb` 和 `git ls-remote origin refs/heads/main` 核对最终状态。
