# 兼容策略与独立实现记录

> 适用版本：Summy Enchantment 1.4.3+1.21.1（Fabric / NeoForge）

> Minecraft 1.21.1 使用 Fabric Loader 0.20.1 + Fabric API 0.116.18+1.21.1，或 NeoForge 21.1.265。
> KubeJS 1.21.1 仅支持 NeoForge；Fabric 产物明确不包含 KubeJS 插件。

本文记录与 Celestial Enchantments、Apotheosis、Majrusz's Enchantments 的同功能附魔处理规则，以及生命护盾的独立开发时间线。外部模组均只通过公开注册 ID 识别，不建立编译依赖，也不修改对方代码或配置。

## Backported Spears

- **1.4.7**：其玩家 `pierce` 路径重复计算基础伤害。SE 按旧公式反解传入参数，并继续执行魔剑、嗜血、事件与左键力量Plus。
- **1.5.0 及以上**：上游已修复基础伤害。SE 原样使用其固定单基础伤害公式，不再二次反解，但继续执行 SE 结算；左键目标值为 `力量倍率 × (基础伤害 + 冷却 × 附魔伤害)`，右键保持 `基础 + 附魔 + 速度`。
- **其它版本**：安全放行，不修改攻击参数，也不启用 SE 矛结算。
- `1.5.0+` 策略假设上游继续使用当前 `pierce` 参数与附魔处理路径。若未来版本改变该口径，SE 需要重新核验并可能收缩支持范围。
- 2026-11-11 基线测试：Fabric/Forge × Spears 1.4.7/1.5.0 的左键无附魔/锋利II与蓄力无附魔/锋利II均为 `5 / 6.5 / 25 / 26.5`；1.4.7 与修复后的 1.5.0 均不重复基础伤害。
- 2026-11-11 1.4.2 验证：Forge Spears 1.4.7 与 1.5.0 专项自检各 9 项、失败 0 项；Fabric 同样各 9 项、失败 0 项。Forge 外部附魔兼容回归 13 项、失败 0 项，Fabric 原生回归 5 项、失败 0 项。
- 1.4.2 生产候选 JAR 在两加载器、两矛版本中均验证左键 `5/6.5`、力量Plus `7.5`、蓄力 `25/26.5`；1.5.0 右键 `meleeSettled` 在锋利 II 下同步报告 `26.5`。未安装 Spears 时，两加载器正式客户端均正常启动。
- Backported Spears 1.5.0 与 Apotheosis 7.4.8 同时加载时，Spears 的 `EnchantmentHelperMixin` 与 Apotheosis 同名 Mixin 发生注入冲突。冲突双方均为外部模组；本次未在无 SE 环境复现，不将其归因于 SE，本轮也不修改双方代码或把三模组合列为正式支持门禁。

## 药水箭完整伤害

- `enable_potion_arrow_full_damage` 保持全局生效，不按箭矢来源筛选。
- 原版药水箭，以及其他模组生成后仍进入原版 `Arrow` 管线、带有瞬间伤害或对亡灵生效的瞬间治疗效果的药水箭，都会在药水段结算前清除目标受击冷却。
- 该行为确保物理伤害与药水伤害都完整落地，是现有玩法选择；不是只对 SE 附魔生成的箭生效。
- 不含上述瞬间效果的普通箭、光灵箭等不会因此清除受击冷却。

## 兼容规则

| SE 附魔 | 外部附魔 | 规则 |
| --- | --- | --- |
| 生命护盾 `summy_enchantment:life_shield` | Celestial `celestial_enchantments:life_shield` | 胸甲同时存在时，SE 主动退让；停止累积并只撤回 SE 自己剩余的份额，不修改原版或 Celestial 的吸收。移除 Celestial 附魔后自动恢复。 |
| 生命修补 `summy_enchantment:life_mending` | Apothic Enchanting `apothic_enchanting:life_mending` | SE 严格优先。SE 有可修装备时整段治疗仍由 SE 消耗；SE 没有可修装备时，Forge 治疗事件照常继续，Apotheosis 的生命修补及 Curios 修理可正常生效。 |
| 死神祝福 `summy_enchantment:deaths_blessing` | Majrusz `majruszsenchantments:death_wish` | 同一实体带有死神之愿时，SE 的对应侧主动退让：攻击者侧不再乘造成倍率，受击者侧不再享受受伤倍率。双方分别判断。 |

生命护盾与生命修补的 `LivingHealEvent` 先后关系保持不变：SE 生命修补仍在治疗入口最先结算，因此 SE 修理成功时不会触发后续吸收或 Apotheosis 治疗事件。这是已确认的刻意优先级，不是随机事件顺序。

## Fabric 玩家属性

- SE 不再通过 `FabricDefaultAttributeRegistry` 整表替换玩家默认属性。Fabric 两树改为在玩家构造末尾检查并追加缺失的 `summy_enchantment:life_shield`；已有该属性时保持原基础值与修饰符，第三方模组注册的玩家默认属性也不会被覆盖，且不依赖模组加载顺序。
- `life_shield` 仍是玩家实例上的自定义属性，基础值为 0，随玩家 NBT 持久化，并可通过原版 `/attribute` 查询。实际附着由玩家构造路径和 DevCheck 验证。

## Mixin 兼容规则

- **Apothic Enchanting 铁砧成本**：只要检测到 `apothic_enchanting`，SE 就整体停用经验点成本、40 级上限修改和客户端“等级/点数”显示，由 Apothic Enchanting 接管铁砧。`enable_anvil_xp_cost` 与 `anvil_max_cost_level` 的保存值不会被改写，移除 Apothic Enchanting 并重启后按原偏好恢复。
- **Twilight Dusk 幻影箭重力**：Twilight Dusk 1.2 使用 `@ModifyConstant` 把幻影箭的重力常量减半。SE 1.4.1 不再占用该常量，而是读取箭矢 `tick` 中最终准备写入的纵向速度，按实际重力乘 SE 轻盈倍率。两项同时存在时按乘算处理，例如 `0.5 × 0.6 = 0.3`。
- **大胃袋与其它饥饿容量修改**：SE 1.4.1 包装饥饿封顶表达式与“还能吃”返回值，不从固定 `20` 常量抢占。SE 保证大胃袋自身上限，同时保留其它模组更高或更宽的判定；有效上限取双方较高值。

Farmer's Delight 1.20.1 公开源码的饱食效果注入不直接修改 `FoodData` 容量。SE 此项改动针对组合环境中的固定常量抢占问题，不对 Farmer's Delight 做硬编码特判。

## 独立实现记录

- Celestial 当前 1.3.7 快照提交 `b46b82f`（2026-05-10）已包含 `LifeShield`。
- SE 本地旧版 `enchantment-reforged-1.3.1.jar`（2026-09-18）和 `enchantment-reforged-1.3.3.jar`（2026-09-19）已包含 `SHIELD_TRACK`、`lifeShieldCap`、`onHeal`、`tickLifeShield` 等生命护盾实现。
- SE 公共仓库首次提交 `3f923f1`（2026-10-06）直接包含 1.3.4 的完整生命护盾与更早版本演进说明。
- 本轮对 Celestial、Apotheosis、Majrusz 的兼容核验发生于 2026-10-27，晚于上述实现与构建产物。
- 两版生命护盾实现结构不同：SE 使用自定义玩家属性、实际回复量、半心量化与吸收池记账；Celestial 直接写吸收值并监听 `LivingHealEvent`。

这些记录证明 SE 代码在本次兼容审查前已经独立存在并持续迭代，本次没有借用或复制对方代码；但缺少 2026-10-06 前的完整 Git 历史，不能据此主张 SE 比 Celestial 更早发明生命护盾。

## 许可证

- Summy Enchantment：MIT，许可证正文随 Fabric 与 Forge 发布 JAR 分发。
- Celestial Enchantments：LGPL-2.1。
- Apotheosis：代码 MIT；指定材质的额外条款为 CC-BY-4.0。
- Majrusz's Enchantments / Majrusz Library：源码构建属性声明 MIT。

SE 当前未复制或打包上述模组的源码、语言文本或材质。若未来引入对方代码或资源，必须按其许可证补充相应版权声明和分发义务。

## 2026-11-16 兼容修复验证

- 1.20.1 Fabric 完整 DevCheck 27 项、失败 0；Forge 完整 DevCheck 33 项、失败 0。
- 1.21.1 Fabric 核心 DevCheck 52 项、失败 0；NeoForge 核心 DevCheck 51 项、失败 0。
- 覆盖生物力量开关与自动还原、灵魂加护/恶咒 40 tick 抑制、斩杀真实返回与无敌帧恢复、电刀友军/宠物过滤，以及 1.20.1 电刀跨 tick 衰减一致性。
- 新增自动熔炼保留方块经验、额外箭失败不重试、复仇窗口过期/断线/停服清理，以及 1.20.1 弩多重射击 0 度平行与非零角左右对称实测。
- 1.20.1 Fabric 另用 KubeJS 临时注册“仅高炉”的泥土→钻石配方，DevCheck 28 项、失败 0；泥土保持原掉落，证明自动熔炼只查询普通熔炉配方。
- 药水箭继续采用既有全局清受击冷却逻辑；本批只补充行为说明，不按箭矢来源增加筛选。

## 验证记录

- 2026-10-27：Fabric 与 Forge 两树 `gradlew build` 均通过；Forge `verifyMixinTargets` 通过。
- 无外部附魔模组的 Forge 专用服务端启动到 `Done`，生命护盾属性自检通过。
- 外部模组的组合验收应在正式 Forge 或 Kilt 实例进行；不要把未经 deobf 的生产 Jar 直接放入 ForgeGradle dev `run/mods`，否则会先被对方 Mixin 的开发映射问题拦截。
- 2026-10-28：Forge 真实客户端同时装载 Celestial Enchantments 1.3.7、Apotheosis 7.4.8、Majrusz's Enchantments 1.10.8，`[SE-DEVCHECK]` 共 12 项、失败 0 项；覆盖 SE/Celestial 生命护盾退让与恢复、SE/Apotheosis 生命修补优先级及回退、SE/Majrusz 死神祝福造成侧与受伤侧单层结算。
- 2026-10-28：Fabric 原生真实客户端装载 Majrusz's Enchantments Fabric 1.10.8 + Majrusz Library Fabric 7.0.8，`[SE-DEVCHECK]` 共 4 项、失败 0 项；造成侧基础 10 点结算为 15 点、受伤侧结算为 9.5 点，确认 SE 退让后只剩 Majrusz 一层。
- 2026-11-02，Fabric 与 Forge `clean build` 通过；Forge `verifyMixinTargets` 29 个文件全绿。
- 2026-11-02，Forge 真实客户端同时装载官方 Farmer's Delight `1.20.1-1.3.4`（SHA-256 `34f03eb671ea1ca579b00c98e4541404cb96d1a292014aed9cc5eb45ad8afbce`）与 Twilight Dusk `1.2fix1`（SHA-256 `91f68bc7fa1f1fdc2e505c3b184f4c051ba1bed7656d8163f68b74d4aef2e40e`），并安装 Twilight Dusk 所需的 Twilight Forest 4.3.2508、Curios 5.14.1。`[SE-DEVCHECK]` 共 19 项、失败 0 项。
- 同一轮日志确认 `PersistentProjectileEntityMixin`、`PhantomArrowGravityMixin`、`HungerManagerMixin`、`NourishmentAlwaysEatMixin` 均成功应用，未出现 `already redirected`、`Critical injection failure` 或 Mixin apply 失败。
- 幻影箭重力实测为普通箭的一半；轻盈 2 级再乘 0.5，普通箭与幻影箭都正确保留了 Twilight Dusk 的减重力。大胃袋 5 级实际从 0 吃至 30、40，满值时 `needsFood=false`；Farmer's Delight 的滋养效果在 40 点时仍允许进食。
- 2026-11-16，NeoForge 1.21.1 无 Apotheosis：`clean build`、客户端核心自检 35 项/失败 0 项和专用服务端 `Done` 通过，SE 铁砧 Mixin 正常应用。该条为 1.4.3 的历史记录。
- 2026-11-16 兼容收口：Fabric 核心自检 68/0；NeoForge 核心自检 63/0。生命护盾混合池、真实随机附魔结果和 Fabric 玩家属性追加均通过。
- 随机附魔回归修复了 1.21.1 两树过滤候选表返回不可变列表的问题；NeoForge KubeJS 实际加载通过，NeoForge + SR 2.0.0/SRA + Curios 组合自检 29 项、失败 0 项。
- 客户端自检使用 `SeDevCheckWorld`，不会在普通存档运行；Forge 与 Fabric 的正式发布产物均排除开发自检包。

## 1.4.3-fix 兼容验证

- NeoForge Apothic Enchanting 1.6.4 单装 9/0，Apotheosis 8.9.0 完整组合 9/0，卸载场景 5/0。铁砧交易按预览扣费一次，SE 有可修装备时优先，否则上游生命修补接续处理。
- NeoForge 与 SR 2.0.1、SRA 0.1.4、Curios 9.5.1 的核心自检 78/0，覆盖三个 SR 伤害入口。Fabric 正式包移除 SR 专用注入。
- Backported Spears 1.8.0 专项双端各 9/0。NeoForge KubeJS 2101.7.2-build.381 的 API、脚本隔离和七类事件回归通过。

## 1.4.5-rc.1+1.21.1 联动核验

- 带 Clumps 的客户端核心自检，Fabric 152/0，NeoForge 147/0。经验球合并后先修补装备，再对剩余经验结算一次经验学者。
- NeoForge 21.1.265 与 Allurement 5.0.2 同装，核对 39／40／41 级铁砧边界及单次扣费。独立 Apothic Enchanting 1.6.4、完整 Apotheosis 8.9.0 与卸载对照通过。SR 2.0.2、SRA 0.1.4 的投矛换手和 KubeJS 自检通过。
