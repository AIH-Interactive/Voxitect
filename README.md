# Voxitect

Voxitect 是 Minecraft Java 版的单人可视化编辑器。支持 OpenGL 和 Vulkan，编辑时隐藏手臂和快捷栏，方块修改与 WorldEdit 共享撤销记录。

## 安装

使用 **Minecraft 26.4.1、Java 25 或更高版本、Fabric Loader 0.20.1 或更高版本**。在同一游戏实例的 `mods` 目录放入以下三个文件。

- `voxitect-0.1.0-universal.jar`。已内置 ImGui 绑定、对应平台的原生库和中文字体，无需另装 UI 库。
- 对应 26.4.1 的 [Fabric API](https://modrinth.com/mod/fabric-api)，实测版本为 `0.170.1+26.4.1`。
- [WorldEdit Fabric](https://modrinth.com/plugin/worldedit) 7.4.7-beta-01 或更高兼容版本，实测 `7.4.7-beta-01+113916974`。未安装时游戏仍可加载 Voxitect，按 Y 会在聊天框提示安装 WorldEdit 并保持编辑器关闭。

本地通用包包含 Windows x64 和 Linux x64 **musl**。Linux 需要使用 musl JVM，常规 glibc JVM 未适配。其他构建的实际平台见包内 `META-INF/voxitect/platforms.txt` 和[原生构建说明](native/README.md)。

## 开始编辑

1. 进入未对局域网开放的单人世界，确保具有 WorldEdit 权限，按 **Y** 打开编辑器。当前版本仅支持本地编辑。
2. 按 **B** 俯视，滚轮以指针位置为中心缩放，中键拖动平移，右键拖动旋转，**Home** 复位。
3. 在左侧或「工具」菜单选择「框选」，左键拖出范围，用彩色手柄（Gizmo）移动或调整边界，按 **Enter** 确认选区。按 **Ctrl+D** 取消选择。
4. 进入「填充与换材」，通过物品图标或方块 ID 选材，点「预览修改」，核对范围和数量后按 **Enter** 写入。**Esc** 取消当前操作，没有草稿时退出。
5. 连续绘制时，**Ctrl+Z / Ctrl+Y** 逐笔撤销或重做，也可回退路径控制点。按 **Enter** 将多笔合并写入。没有草稿时，这两个快捷键操作 WorldEdit 历史。
6. 编辑时默认隐藏自己。在「视图」取消勾选「隐藏自己」，拉远镜头即可看到玩家模型。

「复合选区」提供多边形、圆柱、椭球、凸体、魔棒和套索等工具。需要直接画线、塑形或铺设道路时，分别进入「建造」「笔刷与地形」「路径与建模」。

## 蓝图与公路示例

蓝图库读取 WorldEdit 配置的蓝图目录，默认是 `config/worldedit/schematics/`。可用「全部蓝图」或「按文件夹」浏览，支持读取 Sponge v1–v3 和 MCEdit 蓝图，保存为 Sponge v3。单个文件上限为 16 MiB，外框最多 262,144 格。静态模型预览最多绘制 8,192 个非空气方块。

把[示例蓝图](examples/roads/)复制到蓝图目录，在「蓝图库」选中一份。进入「路径与建模」→「公路」，点「使用已选蓝图路面」。用 **9×16** 蓝图依次点击四个控制点绘制贝塞尔弯道，或选 **9×3** 蓝图并切到「手绘延伸」左键拖动。两份蓝图都是左右各 4 格灰色混凝土，中间 1 格白线。拖动控制点手柄调整走向和高度，预览满意后按 **Enter**。
