# Voxitect 交接记录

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
