# 已适配的枪械包

本模组**不依赖任何具体枪包**

**已适配 22 个枪包 / 1173 把枪 / 237 条枪包口径，覆盖率 100%，缺口 0；另有 3 个内嵌枪包的附属 mod（共 223 把枪）新增 36 条，总权重表 273 条。**

> 版本号按枪包文件 / 日志里的文件名抄；`未标` = 文件名里没写版本。

| 枪包 | 版本 | 命名空间 | 枪 | 口径 |
|---|---|---|---:|---:|
| **TAC Zero 默认枪械包**<br>TAC Zero Default Gun Pack | 随 TaCZ 1.2.0-hotfix2 | `tacz` | 70 | 23 |
| **齐玛军械武备库**<br>C.C.R.P — CAMG Combat Repository Pack | 1.1.7-hotfix4 | `ccrp` | 153 | 31 |
| **使命召唤：战争地带 附属包**<br>Call of Duty: Warzone Gunpack | 1.1.8B | `wz` `bo6` `bo7` `jak` `nmw1` `nmw2` `nmw3` | 151 | 29 |
| **Suffuse GunSmoke Pack** | 1.0.7-hotfix | `suffuse` | 47 | 27 |
| **赛博军械师**<br>Cyber Armorer | 1.1.5 | `cyber_armorer` | 35 | 6 |
| **经典重铸**<br>Classics Reborn | 1.1.4 | `classicr` | 33 | 19 |
| **应用军械师**<br>Applied Armorer | 1.1.4.1 | `applied_armorer` | 13 | 6 |
| **机动军械师**<br>Create Armorer | 1.2.0.2 | `create_armorer` | 13 | 7 |
| **EOSlab 曙光女神实验室**<br>EOSlab EOS-DAWN GODDESS LAB | 1.1.1-hotfix1 | `eos` | 25 | 8 |
| **塔兰战术枪包**<br>“Taran Tactical” Gunpack | 1.0.0 | `tti_gunpack` | 0 | 0 |
| **民间枪匠涂装工坊**<br>CUST Gunsmith | 1.1.5 | `emxcust` `emxarms` `trisdyna` | 37 | 8 |
| **EMX 逆境重科**<br>EMX-Arms GunsPack | 1.1.5 | `emxarms` | 25 | 12 |
| **TRIS-天枢动力**<br>TRIS-dyna | 1.1.5 | `trisdyna` | 15 | 5 |
| **沃芬军工集团**<br>FMIC GunPack | 1.0.0 | `fmic` | 21 | 13 |
| **莫比乌斯-2047**<br>Mobius Arsenal | 1.5.8 | `sfms` `erode` | 58 | 24 |
| **TaCZ 启示录附属包**<br>TaCZ Apocalypse Addon Pack | 1.1.7_G | `bf1` | 30 | 13 |
| **白鼠的“硝烟革命”枪械扩展**<br>Gunpowder Revolution | 1.5.4hf1_1 | `hamster` | 49 | 25 |
| **RABasya 火力包**<br>RABasya Firepower Pack | 1.1.2-release | `kpp` `rcp` `rfp` `k16` `blitz` `bhp` | 25 | 16 |
| **Ready or Not · 第五门**<br>WaT — Fifth Gate | 未标 | `ronmc` | 59 | 19 |
| **Alex Kim's Gunpack** | V15.07.69 | `newpack` | 122 | 29 |
| **CIBR 冲锋陷阵：重启 附属包**<br>Charge into Battle: Reboot | 0.4-hotfix | `cib` `ciblr` `cibs` | 122 | 26 |
| **随心所欲枪包**<br>As one wishes gun pack (SXGunPack) | 未标 | `wyyc1991` | 70 | 24 |

> 2026-12-24/25 新增的 7 个包：启示录、硝烟革命、RABasya 火力包、Ready or Not、Alex Kim's Gunpack、CIBR、随心所欲枪包。
> `cib:error` 是 CIBR 包里的报错占位枪占用的 ammo id，不是口径，没记权重。

---

## TACZ 附属 mod（内嵌枪包，放 `mods/`，不是 `tacz/` 的 zip）

| mod | 版本 | 命名空间 | 枪 | 自带口径 | 状态 |
|---|---|---|---:|---|---|
| **Daffa's Arsenal** | 4.0.0 | `daffas_arsenal` | 58 | 7 | 已适配；7 条权重已登记（water 另有特殊池 3） |
| **Maxstuff** | 1.8.3 | `maxstuff` + `ea` | 118 | 自家 6 + `ea` 用着 10 | 已适配；自家 6 条 + 有效 ea 9 条已登记；`ea:792x57` 在 EndlessAmmo 2.0 里没索引，缺这 1 条 |
| **Elite X Quality Guns Forge** | Final v6.1 (1.20.1) | `elitex` | 47 | 14 | 已适配 Forge 版；14 条已登记（raygun 40 / mk2 30 走特殊池） |
| **EndlessAmmo** | 2.0 | `ea` | 0 | 48（只用了 9 条） | 提供 `ea:*` 弹药索引，本身没枪 |

> 12-25 定价调整：`potato` = 0.1、`leaves` = 0.1；`magma_block` = 8、`blue_ice` = 1。
> 同轮特殊池：`elitex:raygun_ammo` 40、`elitex:ray_gun_mk2_ammo` 30、`daffas_arsenal:water` 3、`maxstuff:bannana` 3、`maxstuff:can_blanks` 12。`maxstuff:laser` 是 fuel 换弹，特殊池定价还没定（现在用默认 10）。
> 详细口径和代表枪见 [CHANGELOG.md](CHANGELOG.md) 的 1.2.0-beta 条目。
