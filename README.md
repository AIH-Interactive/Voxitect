# Voxitect

Voxitect 是 Minecraft Java 版的可视化世界编辑器，支持单机和多人游戏，使用 OpenGL 和 Vulkan。编辑时隐藏手臂和快捷栏，方块操作与服务端 WorldEdit 或 FAWE 共享撤销记录。

## 26.3 推荐组合

| 使用场景 | 同版实测推荐组合 |
| --- | --- |
| 客户端 | Minecraft 26.3、Java 25、Fabric Loader 0.20.1 和 [Fabric API 0.170.0+26.3](https://modrinth.com/mod/fabric-api/versions?g=26.3) |
| 单机、局域网宿主、Fabric 专用服 | 同版模组和 API，另加 [WorldEdit Fabric 7.4.6](https://modrinth.com/plugin/worldedit/version/ByRNkO83) |
| Paper 26.3 构建 278 | Bridge 0.1.0，搭配 WorldEdit Bukkit 7.4.6 或 FAWE Paper 2.16.3 |
| Spigot 26.3 构建 4666 | Bridge 0.1.0，搭配 WorldEdit Bukkit 7.4.6 |

专用服缺少 WorldEdit 时中止启动。Bridge 需要已经启用的 WorldEdit 或 FastAsyncWorldEdit，缺少引擎或同时启用两个独立引擎时会自行禁用，服务器仍可运行。Voxitect 不限制引擎版本，安装时请核对引擎自身支持的游戏、加载器及 Java 版本。

**已知问题**　Spigot 4666 + FAWE 2.16.1 在同版直连测试中初始化引擎失败，缺少 `CraftItemStack.asCraftMirror` 和 `BlockState.asBlockData()`，客户端拒绝打开编辑器。该组合记为 FAIL，建议使用上表中的组合。

插件服只选一个引擎。同版本直连无需协议转换。详见[服主指南和本版验收记录](docs/MULTIPLAYER.md#同版直连验收)。

## 安装

把 `voxitect-26.3-fabric-0.1.0-universal.jar` 和对应的 [Fabric API](https://modrinth.com/mod/fabric-api) 放进 `mods/`。已内置 ImGui 绑定、对应平台的原生库和中文字体。

| 场景 | 还需安装 |
| --- | --- |
| 单机 | 在客户端加装 [WorldEdit Fabric 7.4.6](https://modrinth.com/plugin/worldedit/version/ByRNkO83)。缺少它时按 **Y** 会在聊天框提示安装，编辑器保持关闭 |
| 加入多人服 | 客户端可不装 WorldEdit。服务器需按下方方式之一接入 |
| Fabric 专用服 | 服务端 `mods/` 放同一个通用包、Fabric API、WorldEdit Fabric。专用服不加载 Voxitect 原生库 |
| Spigot 或 Paper | 服务端 `plugins/` 放 `voxitect-bridge-0.1.0.jar` 和匹配该服的 **WorldEdit 或 FastAsyncWorldEdit 二选一** |

本地通用包包含 Windows x64 和 Linux x64 原生库，支持 glibc 2.34 及以上（需系统提供 `libgcc_s.so.1`）或 musl。Linux 以启动游戏的 JVM 实际加载的 libc 为准，客户端自动选库。其他构建的实际平台见包内 `META-INF/voxitect/platforms.txt` 和[原生构建说明](native/README.md)。

## 开始编辑

1. 进入单人世界或已接入的服务器，按 **Y** 打开编辑器。多人界面按权限显示可用操作。
2. 按 **B** 俯视，滚轮以指针位置为中心缩放，中键拖动平移，右键拖动旋转，**Home** 复位。
3. 在左侧或「工具」菜单选择「框选」，左键拖出范围，用彩色手柄（Gizmo）移动或调整边界，按 **Enter** 确认选区。按 **Ctrl+D** 取消选择。
4. 进入「填充与换材」，通过物品图标或方块 ID 选材，点「预览修改」，核对范围和数量后按 **Enter** 写入。**Esc** 取消当前操作，没有草稿时退出。
5. 连续绘制时，**Ctrl+Z / Ctrl+Y** 逐笔撤销或重做，也可回退路径控制点。按 **Enter** 将多笔合并写入。没有草稿时，这两个快捷键操作 WorldEdit 历史。
6. 编辑时默认隐藏自己。在「视图」取消勾选「隐藏自己」，拉远镜头即可看到玩家模型。

「复合选区」提供多边形、圆柱、椭球、凸体、魔棒和套索等工具。需要直接画线、塑形或铺设道路时，分别进入「建造」「笔刷与地形」「路径与建模」。

预览里红框和交叉线表示方块已变化。普通编辑请按 **Esc** 取消后重新预览。独立恢复只会还原仍匹配旧结果的方块，确认后请核对恢复数和跳过数。

## 快捷键设置

按 **Y** 打开编辑器，选 **窗口 → 快捷键设置**。单机和联机共用游戏目录下的 `config/voxitect/keybindings.json`。点击当前按键，按下新的键或组合键，再点 **保存**。冲突时先清除占用项。可逐项或全部恢复默认，录入时按 **Esc** 取消此次录入。

默认绑定为建筑设计 **V**、俯视 **B**、复位 **Home**、撤销 **Ctrl+Z**、重做 **Ctrl+Y**、取消选择 **Ctrl+D** 和单机标注工具内的快速标注 **N**。下文以默认按键为例。打开编辑器的 **Y** 在 Minecraft 按键绑定中修改，**Enter** 和 **Esc** 保留用于确认和取消。

## 建筑设计

按 **Y** 进入编辑器，按 **V** 或打开 **视图 → 建筑设计**。单机需要对应版本的 WorldEdit。联机客户端可不装 WorldEdit。更新服务端模组或 Bridge 后，获准执行 `region.walls`、`region.set` 的玩家分别能使用墙体和轮廓拉伸。旧服仍可使用本地视口、测量和图纸。

1. 在 **视口** 勾选正交投影，点击导航立方体的可见面、六向按钮或等轴测。前视朝北。聚焦以选框为先，轨道模式用右键绕中心旋转。切换视角保留草稿，**Home** 回到玩家视角。
2. 在 **工作面** 锁定 Y 并输入楼层，或锁定 X、Z 绘制立面。锁面确定落点，三维工具仍保留原有厚度。单层和范围切片只影响客户端显示，确认时会处理完整预览，切片外的方块和冲突也计入。点击 **全部** 恢复。
3. 在 **绘制** 选择拉伸，按顺序左键标出四个格心。长边两端相距 9 格、短边相距 7 格时，含端点的楼板为 10 × 8 格。设高度 1，按 **Enter** 预览，再按一次确认。将工作层提高一格，点击 **将轮廓移至此层**，切到墙体，勾选闭合，墙厚 1、高度 4。空白区域共 128 格。开放墙线另可选贝塞尔、端帽与对齐。
4. 绘制中用 **Ctrl+Z / Ctrl+Y** 回退或重做顶点，**Esc** 先取消预览，再清空点。**停笔** 保留轮廓并交还左键，随后可撤销已写入的 WorldEdit 操作。
5. 把 PNG 放入游戏目录的 `config/voxitect/images/`，在 **图纸** 读取并选择图片。单张最多 4 MiB、每边最多 1024 像素。用测量的前两点与图上两组像素坐标标定，按需调整位置、格／像素、旋转和透明度。图纸只在本地叠加，参数随编辑会话结束清除。

## 蓝图与公路示例

单机读取 WorldEdit 配置的蓝图目录，默认是 `config/worldedit/schematics/`，支持 Sponge v1–v3 和 MCEdit，保存为 Sponge v3。单机蓝图不设固定文件大小或体积上限，实际容量取决于内存、格式和引擎。静态模型最多预览 8,192 个非空气方块。

联机时，未安装 WE 的客户端使用 `config/voxitect/blueprints/`。连接成功后可浏览个人库和公共库，按权限保存到本地、服务器或两边。可切换全部蓝图和按文件夹浏览。服务器默认限制为每份 16 MiB 和 262,144 格。修改配置后，控制台或获授权的玩家可用 `/voxitect reload` 让新限额立即生效。

把[示例蓝图](examples/roads/)复制到蓝图目录，在「蓝图库」选中一份。单机进入「路径与建模」→「公路」，点「使用已选蓝图路面」。多人选择「路径与散布」→「蓝图延伸」。用 **9×16** 蓝图依次点击四个控制点绘制贝塞尔弯道，或选 **9×3** 蓝图并切到「手绘延伸」左键拖动。两份蓝图都是左右各 4 格灰色混凝土，中间 1 格白线。预览满意后按 **Enter**。
