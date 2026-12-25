# 构建和验证

## 环境

使用 Windows、Python 3.11 或更高版本、带 `javac` 的 JDK 21 或更高版本，以及已经安装好 Minecraft 1.21.1 和 NeoForge 21.1.264 的本地专服副本。构建脚本读取专服的 `libraries` 和 `win_args.txt`，无需联网。验证时使用已接受许可的本地测试副本和 Java 21。无需提供玩家数据、服务器地址或账号。

在项目根目录运行下列 PowerShell 命令。先将路径换成本机测试副本和 Java 21 的实际位置。

```powershell
$server = 'D:\Minecraft\TestServer'
$java = 'D:\Java\jdk-21\bin\java.exe'
python build.py $server
python build.py $server --test --java $java
python build.py $server --pack --java $java
```

- 构建使用 `javac --release 21`，检查模组入口、语言文件、物品模型、16×16 贴图、配方和解锁记录。成品与 SHA-256 校验文件输出到 `dist/`。
- `--test` 仅加载本模组和测试代码，验证原版材料路径。没有玉米粒时应加载 12 条配方，爆米花仍可从创造栏取得并用于焦糖配方。
- `--pack` 另行复制测试副本的模组、配置和脚本，验证整合包中实际优先匹配的配方。用于新蒸程时应包含沉浸农艺和生机遍布，预期加载 15 条配方、3 种熟瓜子。测试使用可信的本机副本，排除不相关的服务、计划任务和私人配置。
- 两种测试都只绑定本机回环地址，使用新建的平坦世界。测试模组在专服启动后调用配方管理器和模拟玩家，检查物品消耗、饥饿值、进食时间、玻璃瓶返还及不能合成的组合。日志留在 `build/`，正式 JAR 不含测试代码。

## 内容约定

物品在 `src/main/java/seedsnacks/SeedSnacks.java` 注册。客户端资源位于 `src/main/resources/assets/seedsnacks/`，数据包位于 `src/main/resources/data/seedsnacks/`。每条配方均有一条配方书解锁进度。

| 物品标签 | 用途 |
| --- | --- |
| `#seedsnacks:corn_kernels` | 接受 `farm_and_charm:kernels` 与 `#c:seeds/corn`，两者均可缺省。标签为空时不加载三条爆米花烘烤配方和对应进度。 |
| `#seedsnacks:roasted_seeds` | 接受炒南瓜子、炒西瓜子和可选的 `spawn:roasted_sunflower_seeds`，只用于瓜子酥。 |

不直接使用通用种子标签，以免花种、蔬菜种子也能做爆米花。只添加本命名空间的配方，不替换任何其他模组的配方。

## 0.1.0 验证范围

专服验证覆盖最小环境和新蒸程本机 247 个模组的隔离副本。两者均完成加载、模拟进食、合成、反例检查以及保存退出。新蒸程验证包括整根玉米拆粒、原有葵花子烘烤、12 条加热配方、3 条无序合成配方、对应解锁记录和 9 种瓜子组合。

独立联机验证使用 Java 25 客户端和 Java 21 本机专服，双方装有沉浸农艺 1.1.29、生机遍布 4.0.8 及所需依赖。检查了食物与饮品栏的 7 个中文名、模型引用的实际图集纹理和 15 条同步配方。未对整套客户端做真人游玩验证。

## 分支和交付

从 `develop` 建立任务分支和独立工作树。通过本地检查后，由任务分支提交 PR 到 `develop`，完成集成验证后再通过 PR 进入 `main`。尚未配置远程仓库时保留任务分支和本地构建产物。正式发布时仅分发成品 JAR、校验文件和使用说明，测试专服、客户端、游戏库和存档不随包分发。
