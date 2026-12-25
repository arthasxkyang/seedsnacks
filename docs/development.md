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

- 构建使用 `javac --release 21`，检查模组入口、语言文件、物品模型、16×16 贴图、配方和解锁记录。同时核对模组许可标识 `AGPL-3.0-only` 和 `META-INF/LICENSE` 中的许可证全文。成品与 SHA-256 校验文件输出到 `dist/`。
- `--test` 仅加载本模组和测试代码，验证原版材料路径。最小环境应加载 14 条配方。生存模式可以制作 6 种小吃，创造模式取得的爆米花还能用于焦糖和巧克力配方。
- `--pack` 另行复制测试副本的模组、配置和脚本，验证整合包中实际优先匹配的配方。新蒸程应加载 21 条配方，包含 12 条加热配方和 9 条背包无序配方。测试使用可信的本机副本，排除不相关的服务、计划任务和私人配置。
- 两种测试都只绑定本机回环地址，使用新建的平坦世界。测试模组在专服启动后调用配方管理器和模拟玩家，检查物品消耗、饥饿值、进食时间、玻璃瓶返还及不能合成的组合。日志留在 `build/`，正式 JAR 不含测试代码。

## 内容约定

物品在 `src/main/java/seedsnacks/SeedSnacks.java` 注册。客户端资源位于 `src/main/resources/assets/seedsnacks/`，数据包位于 `src/main/resources/data/seedsnacks/`。每条配方均有一条配方书解锁进度。

| 物品标签 | 用途 |
| --- | --- |
| `#seedsnacks:corn_kernels` | 接受 `farm_and_charm:kernels` 与 `#c:seeds/corn`，两者均可缺省。标签为空时不加载三条爆米花烘烤配方和对应进度。 |
| `#seedsnacks:roasted_sunflower_seeds` | 可选的 `spawn:roasted_sunflower_seeds`，与 `#c:salt` 合成椒盐葵花子。 |
| `#seedsnacks:roasted_seeds` | 炒南瓜子、炒西瓜子和上一行的烤葵花子，用于瓜子酥、五香瓜子和旅行零食包。 |
| `#seedsnacks:spices` | 兼容 `#c:crops/chilipepper` 和 `#c:spices`。新蒸程中用红辣椒或青辣椒调味。 |
| `#seedsnacks:travel_seeds` | 接受原味熟瓜子、五香瓜子和椒盐葵花子。调味成品不进入原味标签，不能反复调味。 |
| `#seedsnacks:rice` | 接受 `#c:crops/rice` 及两个可选物品 `farmersdelight:rice`、`kaleidoscope_cookery:rice`。即使兼容数据包替换通用稻米标签，米花糖仍接受两种生稻米。 |
| `#c:butter` | 奶油爆米花使用通用黄油标签，兼容沉浸农艺的黄油和烘焙坊的黄油块。 |

各可选原料标签为空时，相关配方与解锁进度按同一条件跳过。只添加本命名空间的配方，不替换任何其他模组的配方。

## 0.2.0 验证范围

最小专服和新蒸程 247 个现有模组的本机副本均测试了 13 种物品的模拟进食、物品消耗、饥饿值与进食时长。最小环境加载 14 条配方。整合包副本加载 21 条配方及对应的解锁进度，验证了两种黄油、三种盐、两种稻米、两种辣椒、六种五香瓜子搭配、五种旅行零食包搭配及 21 个反例。米花糖和蜂蜜瓜子酥均产出两份并返还一个空瓶。

独立 Java 25 客户端与 Java 21 本机专服装有沉浸农艺、生机遍布、森罗厨房及国味、农夫乐事、烘焙坊和相关依赖。已核对创造栏中的 13 个中文名、模型的实际图集纹理和 21 条同步配方。未对整套客户端做真人游玩验证。

## 0.1.0 验证范围

专服验证覆盖最小环境和新蒸程本机 247 个模组的隔离副本。两者均完成加载、模拟进食、合成、反例检查以及保存退出。新蒸程验证包括整根玉米拆粒、原有葵花子烘烤、12 条加热配方、3 条无序合成配方、对应解锁记录和 9 种瓜子组合。

独立联机验证使用 Java 25 客户端和 Java 21 本机专服，双方装有沉浸农艺 1.1.29、生机遍布 4.0.8 及所需依赖。检查了食物与饮品栏的 7 个中文名、模型引用的实际图集纹理和 15 条同步配方。未对整套客户端做真人游玩验证。

## 分支和交付

项目使用独立的 [GitHub 公开仓库](https://github.com/arthasxkyang/seedsnacks)。从最新的 `develop` 建立任务分支和独立工作树。通过本地检查后，由任务分支提交 PR 到 `develop`，完成集成验证后再通过 PR 进入 `main`。

从验证通过的 `main` 提交创建与模组版本一致的 `v<版本号>` 标签，在 GitHub Releases 发布成品 JAR 和对应的 `.jar.sha256`。发布后下载两个附件，核对摘要和标签指向的源码。测试专服、客户端、游戏库和存档不随包分发。
