# Summy Enchantment

[更新日志](CHANGELOG.md) · [发布流程](docs/release-process.md) · [1.4.3-fix+1.21.1 Release 说明](docs/releases/1.4.3-fix+1.21.1.md) · [许可证](LICENSE) · [第三方构建依赖](THIRD_PARTY_NOTICES.md)

当前分支候选见 [1.4.5-rc.2+1.21.1](docs/releases/1.4.5-rc.2+1.21.1.md)。

Minecraft **1.21.1** 的附魔与机制改造模组：重做锋利与力量、铁砧改为消耗经验点数，
新增 32 个附魔（含锋利Plus）、含 99 项设置的六类配置页与可自定义的粒子特效。可选兼容矛
[Backported Spears](https://www.mcmod.cn/class/23213.html)。作者：**Summy**。

本仓库同时维护 Fabric 与 NeoForge 两份独立源码。Fabric 使用 Yarn 映射，NeoForge 使用
Mojang 官方映射。核心附魔和玩法在两端提供。

| 目录 | 平台 | 版本 |
| --- | --- | --- |
| [`fabric/`](fabric/README.md) | Fabric Loader 0.20.1 + Fabric API 0.116.18+1.21.1 | `1.4.3-fix+1.21.1` |
| [`forge/`](forge/README.md) | NeoForge 21.1.265 | `1.4.3-fix+1.21.1-neoforge` |

## 兼容

- NeoForge 可选联动包括 SR `2.0.0-neoforge+`、SRA `0.1.4-neoforge`、KubeJS 与 Apothic Enchanting。SR `2.0.0-neoforge` 和 `2.0.1-neoforge` 已与 SRA `0.1.4-neoforge` 分别实测。
- Fabric 可选联动包括 Backported Spears 和 Mod Menu。
- Backported Spears、SR、SRA、BAT、Rhino 和 KubeJS 都不会打包进 SE JAR。
- Fabric 需要 Fabric API；NeoForge 无额外必需前置。
- 客户端与服务端必须使用相同 SE 版本，网络协议为 9。

## 构建

使用 Java 21，在对应的 `fabric/` 或 `forge/` 目录执行：

```powershell
.\gradlew.bat clean build "-PcompatJarsDir=C:\path\to\compat-jars"
```

`forge/` 是 1.21.1 的 NeoForge 工程。完整构建的兼容 JAR、离线构建、自检和候选检查见 [发布流程](docs/release-process.md)。

## 许可

MIT，见 [LICENSE](LICENSE)。

兼容策略与独立实现记录见 [docs/compatibility.md](docs/compatibility.md)。
