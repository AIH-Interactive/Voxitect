# 原生库与通用包

发布包将 Java 绑定和成功构建的原生库放进一个 Forge JAR。Voxitect 按 JVM 所在系统和架构选择库，加载前按内容摘要解压。包内的 `META-INF/voxitect/platforms.txt` 列出实际包含和缺少的平台。普通 `:forge:reobfJar` 使用 Maven 上的 Windows x64 开发库，生成通用包时必须提供 `-PnativeDir`。

## 手动构建

在 GitHub Actions 里手动运行 [Build universal JAR](../.github/workflows/universal.yml)。工作流仅允许 `workflow_dispatch`，不会编译测试源码、执行测试或启动游戏。

1. 使用 JDK 25 从 [imgui-java v1.92.7.1](https://github.com/SpaiR/imgui-java/tree/b164a88602af3e28483efbb4d85aea372010c7c5) 和锁定的子模块生成公共 JNI 源码。
2. 九个任务独立编译，任一失败都不会取消其余任务。Windows x64 和 ARM64 用 MSVC，macOS ARM64 和 x64 用 Apple Clang，Linux x64 和 ARM64 各有两个独立作业，Alpine 使用 musl，Rocky Linux 9 使用 glibc 2.34。Android arm64-v8a 使用 NDK 28.2、API 26、Bionic，只针对 Java 版启动器。
3. 汇总任务按二进制格式、架构和 Linux / Android ABI 筛选文件。即使部分任务失败，仍可从汇总任务下载带有成功平台的 `voxitect-1.20.1-forge-<模组版本>-universal.jar`。若没有兼容的库，汇总任务会失败。构建成功只代表产物已打包，运行验证另行记录。

## Linux 选库与兼容性

- 客户端先判断 Android，再按 JVM 的架构和 `/proc/self/maps` 中已加载的 libc 选择 `linux-x64-glibc`、`linux-x64-musl`、`linux-arm64-glibc` 或 `linux-arm64-musl`。启动器自带的 JVM 可能与宿主发行版使用不同的 libc。
- glibc 支持下限是 2.34，使用系统的 `libgcc_s.so.1` 处理异常展开，静态链接 libstdc++。打包检查 ELF 架构、动态依赖和所需符号版本。依赖过新、缺少目标库或 ABI 不符时，平台清单会列为缺失或不兼容。其他合格平台仍可打包。
- 无法识别 libc、读不到进程映射或缺少匹配的库时，客户端会提示原因，不跨 ABI 尝试加载。专用服不探测 libc，也不加载客户端原生库。

## 本地 x64 构建

在 Windows x64 项目根目录使用 JDK 25、Git、CMake 3.22+ 和带 C++ 工具的 Visual Studio。先取得固定版本的源码，在同一个 PowerShell 会话前台执行以下命令。已有相应检出时跳过 clone。

```powershell
git -c core.autocrlf=false clone --branch v1.92.7.1 --single-branch --recurse-submodules https://github.com/SpaiR/imgui-java.git native/build/imgui-java
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
& .\gradlew.bat -p native prepareJni --console=plain 2>&1 | Tee-Object -FilePath build.log -Append
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
& cmake -S native -B native/build/win -A x64 2>&1 | Tee-Object -FilePath build.log -Append
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
& cmake --build native/build/win --config Release --target imgui-java64 --parallel 3 2>&1 | Tee-Object -FilePath build.log -Append
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
& cmake --install native/build/win --config Release --prefix native/build/platforms/windows-x64 2>&1 | Tee-Object -FilePath build.log -Append
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
```

将 `native/CMakeLists.txt`、`native/linux/` 和 `native/build/shared/` 按原目录结构复制到局域网 Linux x64 构建机的独立工作目录。在该机器上从工作目录运行以下 Bash 命令，保留日志。不要在本地 Windows 主机启动 WSL。

```bash
set -eo pipefail
docker build -t voxitect-musl native/linux 2>&1 | tee -a build.log
docker run --rm --mount "type=bind,src=$PWD/native,dst=/src" voxitect-musl linux-x64-musl 2>&1 | tee -a build.log
docker build -f native/linux/Dockerfile.glibc -t voxitect-glibc native/linux 2>&1 | tee -a build.log
docker run --rm --mount "type=bind,src=$PWD/native,dst=/src" voxitect-glibc linux-x64-glibc 2>&1 | tee -a build.log
```

分别取回 `native/build/platforms/linux-x64-musl/` 和 `native/build/platforms/linux-x64-glibc/` 下的 `libimgui-java64.so`，保留目录名。再从 Windows 项目根目录打包。用 JDK 25 运行 Gradle，安装 JDK 17 并将 `JAVA_17_HOME` 指向它，编译目标为 Java 17。发行映射后的 JAR 位于 `forge/build/libs/`。

```powershell
& .\gradlew.bat :forge:reobfJar -PnativeDir=native/build/platforms --console=plain 2>&1 | Tee-Object -FilePath build.log -Append
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
```

本地验证可使用 `:forge:test :forge:verifyPackage :forge:reobfClientTestJar -PcheckGame` 加上相同的 `-PnativeDir`。Forge 通用包直接包含 `imgui/` 绑定类。验证 JNI 时以该包为 classpath，用 JDK 17 运行 [NativeProbe.java](verify/NativeProbe.java)，参数为平台 ID 和缓存目录。在 Linux 上使用与待测库匹配的 JVM，平台 ID 包括 libc 后缀。探针核对库版本、实际颜色转换和字体解压，游戏内的渲染验证需要真实窗口与 GPU。

## 随包组件

- [imgui-java](https://github.com/SpaiR/imgui-java)、Dear ImGui、扩展和 FreeType 2.13.3 的许可文件位于 `META-INF/voxitect/licenses/`。使用上游兼容性补丁，生成源码中的变长数组改为标准 C++ 存储。
- Portions of this software are copyright © 2024 The FreeType Project (www.freetype.org). All rights reserved.
- [Noto Sans SC Regular 2.004](https://github.com/notofonts/noto-cjk/tree/Sans2.004/Sans/SubsetOTF/SC) 使用 SIL Open Font License 1.1。未修改的字体与许可文件位于 `META-INF/voxitect/font/`。
