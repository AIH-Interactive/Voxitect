# Voxitect 多人服安装与实测范围

## 联机编辑工具

扩展工具需要本版客户端配合新版模组服务端或 Bridge 0.1.3。使用旧服务端时，客户端按握手能力显示可用操作。客户端可不安装 WorldEdit。建造、笔刷、路径、剪贴板及蓝图散布由服务端计算并在确认时复核，权限不足的操作不会因同组其他工具可用而开放。

- 在「路径与建模」选择公路，调整半径、曲线、标线和支撑。可从蓝图库加载单层、奇数宽度的路面截面。文字建造使用客户端字体，服务端仅接收有界字形。
- 蓝图散布可从蓝图库或当前剪贴板添加来源，设置权重与间距，从选区生成清单后逐项调整。群系粘贴需要完整覆盖 4×4×4 单元和相应权限。远程库文件传输仍只支持纯方块 Sponge。
- 参考点、测量和场景标注保存在客户端或当前视图，标注按服务器与维度分开。草稿架属于当前连接，最多 8 份，恢复需保持原选区，沿用原有预览时限。里程碑仅在本次会话有效。
- 远程材质支持方块状态及逗号分隔的加权列表，遮罩支持方块列表、反选、相邻方块和高度条件。编辑仍受已加载区块、距离、引擎和服务端上限约束。

## 安装

客户端使用 Minecraft Java 26.1.2、Java 25、Fabric Loader 0.20.1 或更高兼容版本。在 `mods/` 安装 `voxitect-26.1.2-fabric-0.1.0-universal.jar` 和 [Fabric API](https://modrinth.com/mod/fabric-api)。进服编辑可以不装 WorldEdit。单机仍需安装 [WorldEdit Fabric](https://modrinth.com/plugin/worldedit/version/gjsLvJfW)。

| 服务端 | 安装位置 | 所需文件 |
| --- | --- | --- |
| Fabric 26.1.2 | `mods/` | 同一个 universal 包、Fabric API、WorldEdit Fabric。实测 Loader 0.20.1、API 0.155.5+26.1.2、WE 7.4.3、Java 25 |
| Spigot | `plugins/` | `voxitect-bridge-0.1.3.jar` 和对应版本的 WorldEdit Bukkit 或 FAWE Bukkit |
| Paper | `plugins/` | 同一个 Bridge 包和对应版本的 WorldEdit Bukkit 或 FAWE。分发行包时选 FAWE Paper |

专用服必须安装 WorldEdit，缺失时 Voxitect 会中止专用服启动。Bridge 必须且只能启用 WorldEdit 或 FAWE 其中一个，缺失、未启用或两个独立引擎并存时会禁用 Bridge。Voxitect 不设引擎版本上下限，请使用能在当前游戏、加载器和 Java 环境运行的版本。

Bridge 使用 Java 17 字节码，运行时还要满足服务端和引擎的 Java 要求。Paper 使用玩家调度器、全局调度器和异步调度器，Spigot 使用标准 Bukkit 调度。Folia 暂不支持。Fabric 专用服不会加载 Voxitect 的客户端界面或原生库。

本分支可同版直连。下方历史表的 26.4.1 客户端接入旧服时另装了 [ViaVersion 5.13.2](https://github.com/ViaVersion/ViaVersion/releases/tag/5.13.2)。使用代理时要转发 `voxitect:bridge` 自定义消息，在每台需要编辑的后端安装对应服务端组件。协议转换不负责把新方块添加到旧世界。客户端按服务端材料表显示可用方块，服务端会拒绝无法表示的方块或状态。

## 进服检查

先确认玩家能正常进入该服。启用白名单时要将普通玩家加入白名单，`voxitect.use` 只决定进服后能否打开编辑器。

1. 在插件服检查启动日志中的 `Voxitect Backend`，确认平台、引擎和版本。玩家可用 `/voxitect` 查看自己的世界和选区。若引擎注册方块时已报错，先按下表核对组合。
2. 按 **Y** 打开。右上角应显示服务端和引擎。看不到某项工具时先检查玩家权限。权限或世界改变后重新打开编辑器，重新选区和预览。
3. 试选一小块区域，点「填充预览」，确认格数后按 **Enter**。用 **Ctrl+Z** 或 `//undo` 验证共享历史。快捷键和公路示例见[使用方法](../README.md#开始编辑)。
4. 单机世界开放局域网后，宿主之前的单机会话失效。宿主和访客都按 **Y** 重新连接内置的 Fabric 编辑服务，使用各自的权限和历史。

## 权限

下表为插件服节点。Fabric 使用相同后缀的命名空间节点，例如 `voxitect:use`、`voxitect:blueprint.publish`。显式授权或拒绝优先于默认值。

| 专属权限 | 默认 | 作用 |
| --- | --- | --- |
| `voxitect.use` | 所有人 | 打开远程编辑器 |
| `voxitect.blueprint.list`、`voxitect.blueprint.read` | 所有人 | 浏览个人库和公共库，查看授权蓝图 |
| `voxitect.blueprint.save`、`voxitect.blueprint.delete` | 所有人 | 保存、覆盖和删除自己的作品。覆盖还需要核对原文件版本 |
| `voxitect.blueprint.publish` | OP | 发布或维护自己的公共作品 |
| `voxitect.blueprint.upload`、`voxitect.blueprint.download` | OP | 分别允许向服务器上传和向本地下载 |
| `voxitect.brush.expression`、`voxitect.fluid.simulate` | OP | 使用受限表达式、有限步流体模拟 |
| `voxitect.history.reverse` | OP | 预览并独立恢复自己的旧操作 |
| `voxitect.admin` | OP | 仅豁免服务器的单份蓝图文件大小与体积上限 |
| `voxitect.reload` | OP | 在线重载蓝图容量和原引擎目录开关 |

世界编辑仍需 WE 或 FAWE 授权。只给 `voxitect.use` 可以打开界面。要框选、填充和撤销，再授予 `worldedit.selection.pos`、`worldedit.region.set` 和对应引擎的本人撤销权限。换材另需 `worldedit.region.replace`。表达式与流体需要填充权限。独立恢复还需填充权限、撤销权限和原操作权限。服务端在确认时复核身份、权限、读取范围、方块状态、遮罩和修改上限。FAWE 的区域限制同样用于取样、复制和预览。

## 蓝图存储与限额

首次启动生成配置。Fabric 位于 `config/voxitect/blueprints.properties`，插件服位于 `plugins/VoxitectBridge/blueprints.properties`。修改后可执行 `/voxitect reload`。

```properties
max-file-bytes=16777216
max-cells=262144
engine-read-only=false
```

控制台可以直接执行。玩家需要独立的重载权限，Fabric 为 `voxitect:reload`，插件服为 `voxitect.reload`。默认仅 OP，显式拒绝优先。`voxitect.admin` 只豁免容量，不能代替重载权限。命令只重读上面三项设置，成功时显示当前值。配置缺项或格式错误保留原值。如果有后台操作尚未结束，等操作完成后重试。重载后重新选择蓝图，未传完的文件需要重新传输，旧剪贴板仍受新限制。当前版客户端保留正在编辑的草稿，旧客户端需要重新打开编辑器。

- 默认每份 16 MiB、262,144 格，格数按长 × 宽 × 高计算，包含空气。配置中的字节数和格数都必须是正整数。单机没有这两项人为上限。格式、可用内存和引擎限制仍然生效。
- 服务端按玩家 UUID 在配置目录的 `blueprints/private/` 与 `blueprints/public/` 分开存储。个人库仅本人可读。公共库可浏览，作者可按权限发布和修改。管理员的大小豁免不会自动取得其他玩家的作品或编辑权限。
- 设为 `engine-read-only=true` 可只读浏览已有的 WE 或 FAWE 目录，仍检查 `worldedit.schematic.list` 和加载权限。FAWE 分玩家目录还检查 `worldedit.schematic.load.other`。涉及引擎剪贴板的加载、保存和粘贴另需相应引擎权限。
- 无本地 WE 时，本地库位于 `config/voxitect/blueprints/`。连接受支持服务端且有权限时显示服务器库。可保存到本地、服务器或两边。双存分别报告结果，部分失败时可以仅重试失败的一侧。
- 远程蓝图支持纯方块 Sponge v1–v3。剪贴板导出优先 v3，旧引擎可写 v2。包含实体、方块实体、群系或无法保真的状态时会拒绝载入。MCEdit 文件请先在单机转换并检查。

## 编辑边界

红框和交叉线标出预览后发生变化的方块。服务端每秒核对一批预览时读取的方块，每批最多 4,096 格。显示总数和最多 128 个坐标，超出显示预算时暂停普通方块高亮。大选区提示有延迟，确认时仍完整复核。普通预览发生冲突整笔拒绝，按 **Esc** 清除标记后重新预览。独立恢复会保留冲突方块，确认时还会排除新增冲突。旧客户端仍可收到文字拒绝。

多人编辑仅处理已加载的区块，玩家与目标在 X、Z 两轴的距离各不超过 256 格。一次选区的包围盒或一次编辑读取最多 262,144 格。调大蓝图存储限额不会扩大编辑范围。草稿 120 秒后过期。预览到确认期间区域已变动时，重新生成预览再写入。

历史定位按本人的 WE 或 FAWE 历史顺序撤销、重做。独立恢复只处理本次连接中仍能核对的记录，最近 16 笔合计最多 262,144 格。仅恢复当前方块仍与旧结果相符的位置，冲突和遮罩跳过数分别报告。流体确认只登记有限步模拟生成的修改，后续游戏自然流动可能越出选区，无法由这一笔完整撤销。

## 同版直连验收

| 使用场景 | 同版实测推荐组合 |
| --- | --- |
| 客户端 | Minecraft 26.1.2、Java 25、Fabric Loader 0.20.1 和 [Fabric API 0.155.5+26.1.2](https://modrinth.com/mod/fabric-api/versions?g=26.1.2) |
| 单机、局域网宿主、Fabric 专用服 | 同版模组和 API，另加 [WorldEdit Fabric 7.4.3](https://modrinth.com/plugin/worldedit/version/gjsLvJfW) |
| Paper 26.1.2 构建 74 | Bridge 0.1.0，搭配 WorldEdit Bukkit 7.4.6 或 FAWE Paper 2.16.3 |
| Spigot 26.1.2 构建 4632 | Bridge 0.1.0，搭配 WorldEdit Bukkit 7.4.6 |

**已知问题**　Spigot 4632 + FAWE 2.16.1 在同版直连测试中初始化时缺少 `BlockState.asBlockData()`，方块表不可用，客户端拒绝打开编辑器。该组合记为 FAIL，建议使用上表中的组合。

本分支使用 Windows x64 实体游戏窗口和 Java 25，同版直连，客户端进服未安装 WorldEdit。Fabric 专用服和 Paper + WE 双人场景中，两名玩家同时在线，均使用原版 OpenGL。这一版原版不提供 Vulkan。两人先预览同一片 60 格区域，一方提交后，另一方的过期预览被拒绝，反向写入恢复 50 格，保留另一个玩家已改的 10 格。双方各自写入的 12 格有独立历史。局域网宿主公开世界后，原单机会话失效，访客没有继承宿主的选区或历史。

Fabric 专用服缺 WorldEdit 时在创建世界前停止。使用相同 Bridge 在 Spigot 和 Paper 1.20.1 验证缺少引擎的情况，插件自行禁用，普通玩家仍可进服。

另用 Velocity 4.4.1 在本机从 Paper 74 切至 Spigot 4632，两端均使用 WorldEdit 7.4.6。换服后建立新会话，原草稿、选区和私人库条目均未带入新服，两个后端均无确认写入。

## 主线 26.4.1 客户端的历史实测表

按 2026-12-27 核对的 [Minecraft 正式版](https://piston-meta.mojang.com/mc/game/version_manifest_v2.json) 从 1.20.1 列至 26.4.1。同一平台的 WE、FAWE 两列为各自独立的安装选项。安装前请核对[完整构建、引擎文件名和 SHA-256](../tools/multiplayer/compatibility.csv)。例如 `provider_id` 为 `YFnqiUlL` 对应 [WorldEdit Bukkit 7.4.6](https://modrinth.com/plugin/worldedit/version/YFnqiUlL)。

本轮覆盖 25 个正式版名称，16 个不同的 Spigot 服务端和 22 个 Paper 服务端。有 73 种具备候选发行物的游戏版本、服务端和引擎组合，其中 69 种至少有一个通过的构建。计入不同引擎发行包的补测，共 78 次独立验证，69 次通过、9 次失败。尚未找到可用构建的四种组合均为 Spigot + FAWE，涉及 1.21.11、26.1.2、26.2 和 26.3。这四个版本的 Spigot + WE 与 Paper + FAWE 均有通过记录。

- **PASS** 表示该构建实测通过。26.4.1 的无 WE 客户端使用表中引擎取样并预览 24 格，确认前世界不变，确认后可见 24 格蓝色混凝土。随后核对一笔本人历史、撤销恢复 24 格和个人库响应。同步记录操作线程和平台类加载。**FAIL** 表示启动、引擎或实际操作出现异常。即便完成了写入，只要引擎启用有异常也单列失败。
- **→** 表示 [Spigot 索引](https://hub.spigotmc.org/versions/) 指向另一个实际版本。**缺服端** 表示 [Paper 构建目录](https://fill.papermc.io/v3/projects/paper) 没有该版本。**缺引擎** 表示没有对应的 [FAWE 发行包](https://api.modrinth.com/v2/project/fastasyncworldedit/version)。这些格子不计入通过数。
- Java 列为服务端的实测主版本。1.20.1 和 1.20.2 使用 WE 时为 Java 17，使用 FAWE 时为 Java 21。1.21.11 的 Spigot 4598 使用 WE 7.4.6 时为 Java 25，该行其他组合为 Java 21。客户端始终使用 Java 25。
- [FAWE 2.16.2 发布说明](https://github.com/IntellectualSites/FastAsyncWorldEdit/releases/tag/2.16.2) 已列明停止分发 Spigot 包。旧版本即使实测通过，也请核对[上游维护范围](https://intellectualsites.github.io/download/fawe.html)。不同平台和引擎版本的结果不能互相推定。

| Minecraft | Java | Spigot + WE | Spigot + FAWE | Paper + WE | Paper + FAWE |
| --- | --- | --- | --- | --- | --- |
| 1.20.1 | 17 / 21 | PASS 7.2.20 | PASS 2.11.0 | PASS 7.2.20 | PASS 2.11.0 |
| 1.20.2 | 17 / 21 | PASS 7.2.20 | PASS 2.11.0 | PASS 7.2.20 | PASS 2.11.0 |
| 1.20.3 | — | → 1.20.4 | → 1.20.4 | 缺服端 | 缺服端 |
| 1.20.4 | 17 | PASS 7.2.20 | PASS 2.9.2 | PASS 7.2.20 | PASS 2.9.2 |
| 1.20.5 | 21 | → 1.20.6 | → 1.20.6 | PASS 7.3.9 | PASS 2.13.1 |
| 1.20.6 | 21 | PASS 7.3.9 | PASS 2.13.1 · **FAIL** 2.15.1 | PASS 7.3.9 | PASS 2.13.1 · **FAIL** 2.15.1 |
| 1.21 | 21 | → 1.21.1 | → 1.21.1 | PASS 7.3.9 | PASS 2.13.1 |
| 1.21.1 | 21 | PASS 7.3.9 | PASS 2.16.1 | PASS 7.3.9 | PASS 2.16.3 |
| 1.21.2 | — | → 1.21.3 | → 1.21.3 | 缺服端 | 缺服端 |
| 1.21.3 | 21 | PASS 7.3.18 | PASS 2.12.3 | PASS 7.3.18 | PASS 2.12.3 |
| 1.21.4 | 21 | PASS 7.3.18 | PASS 2.16.1 | PASS 7.3.18 | PASS 2.16.3 |
| 1.21.5 | 21 | PASS 7.3.18 | PASS 2.16.1 | PASS 7.3.18 | PASS 2.16.3 |
| 1.21.6 | 21 | PASS 7.3.18 | PASS 2.16.1 | PASS 7.3.18 | PASS 2.16.3 |
| 1.21.7 | 21 | → 1.21.8 | → 1.21.8 | PASS 7.3.18 | PASS 2.16.3 |
| 1.21.8 | 21 | PASS 7.3.18 | PASS 2.16.1 | PASS 7.3.18 | PASS 2.16.3 |
| 1.21.9 | 21 | → 1.21.10 | → 1.21.10 | PASS 7.3.18 | PASS 2.16.3 |
| 1.21.10 | 21 | PASS 7.3.18 | PASS 2.16.1 | PASS 7.3.18 | PASS 2.16.3 |
| 1.21.11 | 21 / 25 | PASS 7.4.6 · **FAIL** 7.3.18 | **FAIL** 2.16.1 | PASS 7.3.18 | PASS 2.16.3 |
| 26.1 | — | → 26.1.2 | → 26.1.2 | 缺服端 | 缺服端 |
| 26.1.1 | 25 | → 26.1.2 | → 26.1.2 | PASS 7.4.6 | PASS 2.16.3 |
| 26.1.2 | 25 | PASS 7.4.6 | **FAIL** 2.15.4 · **FAIL** 2.16.1 | PASS 7.4.6 | PASS 2.16.3 |
| 26.2 | 25 | PASS 7.4.6 | **FAIL** 2.15.4 · **FAIL** 2.16.1 | PASS 7.4.6 | PASS 2.16.3 |
| 26.3 | 25 | PASS 7.4.6 | **FAIL** 2.16.1 | PASS 7.4.6 | PASS 2.16.3 |
| 26.4 | 25 | → 26.4.1 | → 26.4.1 | PASS 7.4.7-beta-01 | 缺引擎 |
| 26.4.1 | 25 | PASS 7.4.7-beta-01 | 缺引擎 | PASS 7.4.7-beta-01 | 缺引擎 |

### 选包时要注意的组合

- **1.20.6**　两种服端的 FAWE 2.15.1 都在注册 `placed_feature` 时出现 `key must be lowercase`。Paper 中止启动，Spigot 允许进服且 24 格流程跑通，但引擎带错启动。另测同一游戏版本的 [2.13.1 Bukkit](https://modrinth.com/plugin/fastasyncworldedit/version/xHVd8612) 和 [2.13.1 Paper](https://modrinth.com/plugin/fastasyncworldedit/version/o8Ytdhc5) 均通过。
- **1.21.11**　[Spigot 4598](https://hub.spigotmc.org/versions/1.21.11.json) 为 `1.21.11 Unobfuscated`，实现的 API 是 `1.21.11-R0.2-SNAPSHOT`。WE 7.3.18 在初始化阶段拒绝该版本，WE 7.4.6 使用 Java 25 通过。FAWE 2.16.1 找不到 `Chunk.k(BlockPosition)`。Paper 133 的 API 为 `1.21.11-R0.1-SNAPSHOT`，两种引擎都已实测。
- **26.1.2、26.2 和 26.3**　Spigot 搭配 FAWE 2.16.1 时，26.1.2 和 26.3 缺少 `BlockState.asBlockData()`，26.2 在启动时找不到 `CraftItemStack.asCraftMirror`。26.2 虽完成 24 格编辑仍列为失败。26.1.2 和 26.2 另外验证的 FAWE 2.15.4 均在初始化时发生数组越界、`WorldInitEvent` 失败。遇到不可用的方块注册表时，玩家会在聊天中看到引擎提示，编辑器保持关闭。
- **26.4 和 26.4.1**　已验证的引擎为 [WorldEdit 7.4.7-beta-01](https://modrinth.com/plugin/worldedit/version/zKJ4fmA9)。安装时请留意该构建仍是测试版。

### 验证方法与记录

使用隔离的回环测试服和真实 Windows x64 图形客户端。测试角色使用独立身份。在线账号验证和公网网络环境未纳入本次测试。单独验证了 Velocity 4.4.1 从 Paper 切到 Spigot，旧服的草稿与个人库不会带到新服。1.20.1 通过 ViaVersion 跨版本收发蓝图时，双存可分别重试，9×16 混凝土路面可以整段粘贴或沿曲线延伸。

在 1.20.1 的非 OP 建造者角色上，Spigot + WE 验证世界边界，Paper + FAWE + WorldGuard 7.0.9 验证区域限制。另验禁用方块、超限、遮罩变更、撤权、过期、命令和编辑器共享历史。不同保护插件的规则可能不同，服主应按实际授权和保护配置核对。

Fabric 26.4.1 专用服上，两名玩家分别用 OpenGL 和 Vulkan 同时连接，均未安装客户端 WE。验证了私有作品隔离、公开作品只读浏览、授权变化后重新鉴权，以及 60 格测试限额下管理员保存 72 格蓝图。双方先对相同的 60 格预览，第一份提交完成后第二份被拒绝。独立恢复时保留了对方随后改动的 10 格，实际恢复 50 格。两人又分别写入不重叠的 12 格，历史各自独立。第二名玩家撤销、重做时第一名玩家的区域保持不变。切换维度后旧草稿失效。

[逐项记录](../tools/multiplayer/compatibility.csv)中，`client_result` 区分完成客户端编辑流程（EDITED）、拒绝打开（REFUSED）和在服务端启动检查失败后未运行客户端（NOT_STARTED）。安装选择以 `result` 为准。分发的源码不包含本地测试世界。表中的 `evidence_directory` 指向测试机上该次运行的目录，包含 `result.json`、`server-console.log` 和 `server-vm.log`。已运行图形客户端的目录另有 `client-console.log`。通过的组合保留 `preview.png` 和 `written.png`。
