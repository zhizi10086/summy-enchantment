# Summy Enchantment

[更新日志](CHANGELOG.md) · [发布流程](docs/release-process.md) · [1.4.3 Release 说明](docs/releases/1.4.3.md) · [许可证](LICENSE) · [第三方构建依赖](THIRD_PARTY_NOTICES.md)

当前分支候选见 [1.4.5-rc.2](docs/releases/1.4.5-rc.2.md)。

Minecraft **1.20.1** 的附魔与机制改造模组：重做锋利与力量、铁砧改为消耗经验点数，
新增 32 个附魔（含锋利Plus）、含 99 项设置的六类配置页与可自定义的粒子特效。可选兼容矛
[Backported Spears](https://www.mcmod.cn/class/23213.html) 1.4.7 与 1.5.0+。作者：**Summy**。

本仓库同时维护两个加载器版本。两份代码功能一致但**源码独立**——Fabric 用 Yarn 映射、
Forge 用 Mojang 官方映射，无法共享同一份源码。

| 目录 | 平台 | 版本 | 说明 |
| --- | --- | --- | --- |
| [`fabric/`](fabric/README.md) | Fabric Loader 0.18.4 + Fabric API 0.92.7 | `1.4.3` | 原始版本 |
| [`forge/`](forge/README.md) | Forge 47.4.10（ForgeGradle 6 + MixinExtras） | `1.4.3-forge` | 由 Fabric 版移植，含矛兼容与构建期自检 |

## 构建

两个工程都需要 **JDK 17**。

### Fabric

```bash
cd fabric
./gradlew build
# 产物：build/libs/summy-enchantment-1.4.3.jar
```

### Forge

```bash
cd forge
./gradlew build
# Forge 正式候选：build/reobfJarJar/output.jar
```

Forge 工程自带两个构建期保障（`gradlew build` 自动执行）：

- `verifyMixinTargets`：校验所有 Mixin 注解里的 Minecraft 类名真实存在、且注入目标都能在
  refmap 里查到映射——用来拦住"dev 环境宽松匹配掩盖了错误、到生产才崩"这类问题。
- 离线依赖：`forge/libs-m2/` 内置了 Mixin 注解处理器，配合 `libs/` 里的矛模组 jar，
  无需访问被墙的仓库也能编译。

开发期可用 `-PspearVersion=1.4.7|1.5.0` 切换矛测试版本。Forge 会先把对应生产 JAR
反转成 dev 映射放进 `run/mods`：

```bash
cd forge
./gradlew copySpearDevJar runServer
```

双加载器矛专项自动断言：

```powershell
./gradlew verifySpearSelfTest -Pdevcheck -PdevcheckMode=spear `
  "-PspearVersion=1.5.0" "-PdevcheckWorldDir=<SeDevCheckWorld 目录>"
```

## 许可

MIT（见 [LICENSE](LICENSE)）。

兼容策略与独立实现记录见 [docs/compatibility.md](docs/compatibility.md)。
