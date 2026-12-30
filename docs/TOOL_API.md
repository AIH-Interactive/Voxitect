# Voxitect 工具 API 1.0.0

适用于本分支 Minecraft 1.20.1、Forge 47.x、Java 17。API 主版本为 1。宿主与示例使用 GPL-3.0-or-later，均随包保留 LICENSE。首个完整宿主实现基于本分支 601c0c4。原有 0.1.0 文件名不能证明旧包包含此 API，请用本次构建的宿主。

## 安装与使用

在仓库根执行 `gradlew.bat :forge:reobfJar :protocol:toolApiJar :annotation-box:jar`。使用本机默认原生包时客户端目标为 Windows x64。

| 文件 | 用途 |
| --- | --- |
| `forge/build/libs/voxitect-1.20.1-forge-0.1.0.jar` | 宿主，内含运行时 API。单机与 Forge 专服另装 WorldEdit，目标为 7.2.15 |
| `examples/annotation-box/build/libs/voxitect-annotation-box-1.20.1-forge-0.1.0.jar` | 单机装在客户端。联机制作时客户端和 Forge 服务端均安装。联机客户端可以没有 WorldEdit |
| `protocol/build/libs/voxitect-tool-api-1.0.0.jar` | 附属开发用的纯 Java 编译依赖，使用 `compileOnly`，无需放入 mods 或打入附属 |

按 **Y** 打开编辑器，先框选一个长方体并按 **Enter**，再点左侧标注图标或「工具 → 标注 · 标注盒」。没有长方体时可点击两个方块表面，取相邻格。点击角点后拖动 X、Y、Z 轴。名称限 1～48 字。首角金块默认填 0，填 1 会在确认时将首角空气改成金块。移动或关闭标记时仅恢复仍匹配的旧金块。

对象 ID 默认为 `main`。新对象换一个 ID。编辑已有对象先点「读取」，再改属性和角点。文本框失焦后按 **Enter** 或点「确认」。黄色是草稿，绿色表示已收到确认。**Esc** 或切换工具放弃未提交内容。**Ctrl+Z / Ctrl+Y** 对相邻的同一对象历史执行撤销和重做，其他动作从共享历史处理。遇到修订冲突先读取并核对差异。回执超时时先读对象，避免重复提交。

## 注册自己的工具

[独立示例](../examples/annotation-box/src/main/java/top/aihmc/vxnotes/AnnotationBox.java) 展示完整实现。[Forge 入口](../examples/annotation-box/src/main/java/top/aihmc/vxnotes/NotesMod.java) 只引用 Forge 的 `@Mod` 和 SDK。独立项目可把 SDK 放入 libs，使用 `compileOnly files('libs/voxitect-tool-api-1.0.0.jar')`，在 mods.toml 声明 voxitect 前置。

1. 在模组构造器中调用 `ToolRegistry.HOST.register(spec, extension)`。ID 形如 `myaddon:region`。声明分类、顺序、LOCAL / REMOTE、所需模组和能力。重复 ID 或注册冻结后的调用会失败。Forge 公共初始化冻结目录。内置枚举及其 ID 保持原样。
2. 实现 `EditorExtension.available` 和 `select`。前者按只读环境判定，后者为每次选中创建 ToolSession。菜单与工具栏按分类、顺序、ID 排列。远端通过 `extensions_v1` 匹配 ID 和能力签名。旧服、未提供工具的服务器和 Bridge 不显示远程扩展。
3. `SELECTION` 提供不可变的 SelectionSnapshot，包含维度、修订号、朝向、角点和控制点。NONE、PARTIAL 没有完整包围盒，COMPOSITE 仅给出外包盒。整数角点含端点，Bounds 为半开区间，maxInclusive() 可转回末格。联机角点按最小、最大排序。
4. `properties` 提供检查器字段，`input` 接收属性变更。启用 `PREVIEW` 后在 `preview` 向当帧 ToolPreview 提交 ARGB 线段、线框、半透明体、标记、标签与手柄。宿主完成投影和拾取，通过 `pick`、`moveHandle` 回传。避免在预览中修改世界或保存渲染对象。
5. `LAYERS` 由 `points` 和 `submit` 描述对象，使用 `load` 接收读取、确认、撤销和重做结果。服务端必须实现 `validate`，非法内容抛 IllegalArgumentException。仅服务端校验回调可在声明 `BLOCKS` 后返回 BlockEdit，包含坐标、期望状态和目标状态。纯标注返回空列表。声明 `EXPORT` 可导出已确认版本。
6. 新增工具只需附属注册另一命名空间 ID。公共入口和服务端校验不能依赖 Minecraft 客户端、ImGui、WorldEdit 或宿主内部类型。

## 权限、保存和限制

- 逻辑服复查 `voxitect.use`、`voxitect.tools.edit`（默认 OP）、`worldedit.selection.pos`。方块变更另需 `worldedit.region.set`，撤销重做遵循 WorldEdit 历史权限。按服务端玩家身份、当前维度、可用区块、编辑距离和遮罩判定。对象按世界、维度和工具共享，具有编辑权的用户可以凭最新修订修改。
- 每对象最多 128 点、32 个字符串属性，每值最多 512 字符，值总计 12 KiB。对象 ID 限 1～48 位小写字母、数字、下划线或短横线。每次操作最多关联 256 个互异方块，限普通方块状态，不支持容器或 NBT。远端工具目录最多 4096 字节。
- 在世界目录 `voxitect/tools/ns_<命名空间>/tool_<工具>_v1/<维度标识>/` 下使用 UTF-8 Properties 和原子替换。导出文件位于同目录的 `exports/`。对象修订在撤销和重做后继续递增，撤销首次创建保留空记录。WorldEdit 会话持有组合历史，磁盘文件只保存当前对象。文件与世界存档没有跨介质崩溃事务保证。
- 当前交付为实现和构建产物。原生窗口、单机实际方块、专服联机和无 WE 客户端行为留待人工验收。
