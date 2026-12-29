# GTNH 机器斗蛐蛐

让两台 GTNH 多方块机器在 Minecraft 里自动对战。试试 `/dq cutter hammer 1491`，看工业切割机滑出落锤的警戒圈，再看它连砍三刀，前两刀擦过锤身，第三刀命中。

**0.4.1 · GT New Horizons 2.9.3 · Minecraft 1.7.10 Forge**

## 安装和开赛

1. 按下方的[构建步骤](#从源码构建)生成 `GTNH-MachineArena-0.4.1.jar`。退出游戏，将它放进 GTNH 2.9.3 实例的 `mods` 目录。升级时先移出旧版。
2. 进入世界，面向一片开阔平地，输入 `/dq`。左右各选一台机器，也可以点「随机配对」。按住鼠标左键拖动模型可以查看背面。
3. 点「开始对战」或按回车。倒数 3 秒后，两台机器开始游走、瞄准和开火。场地直径随机器大小在 46～82 格之间调整。收到区块提示时，靠近场地或等区块加载完再试。
4. 对战中输入 `/dq` 可切换斜俯跟拍、全场俯视和自由视角。按 F1 可以隐藏观战栏、招名和伤害数字。

已在 GTNH 2.9.3 单人世界实测，使用 GregTech 5.09.54.279、StructureLib 1.4.47 和客户端的 BlockRenderer6343 1.4.26。单人房主可以直接开赛。多人模式要求两端安装同版模组，开赛需要 2 级指令权限，独立服务器联机尚待实测。

## 四台机器

| 机器 | 指令名 | 耐久 | 普攻间隔 | 被动 | 大招 |
| --- | --- | ---: | ---: | --- | --- |
| 工业锻造锤 | `hammer` | 2300 | 1.70 秒 | 回火重击，每损失 25% 耐久，下次普攻命中额外造成 8 点伤害 | 电磁重锤，锁定落点，打断并眩晕对手 |
| 凛冰冷冻机 | `cryo` | 2100 | 1.15 秒 | 深冷增压，普攻飞行至少 6.5 格后命中额外造成 2 点伤害 | 凛冰喷射，击退对手，降低移速和普攻恢复速度 |
| 工业切割机 | `cutter` | 1970 | 0.80 秒 | 精密进给，每第三次普攻命中额外造成 5 点伤害 | 并行切割，三刀分别瞄准，命中后破甲 3 秒 |
| 工业电弧炉 | `arc` | 2270 | 1.80 秒 | 电弧反冲，扛住大招的首个命中段后回射电火花 | 三相电弧，三根电极同时放电，合计造成 60 点真实伤害 |

客户端按游戏里的结构定义和贴图原尺寸绘制机器。能用机壳替换的舱位都换成对应机壳。四台机器合计 842 个方块，28 个舱位均可替换。世界里只生成两台临时实体。

## 怎么看一场对战

- **走位和命中**　机器移动时主控始终朝向对手。开火前会预判目标位置，弹道离膛后方向固定。来弹逼近时，机器可以侧闪。普攻间隔在表中数值的基础上随机浮动 ±0.1 秒。
- **观战栏**　左侧对应金色脚圈，右侧对应蓝色脚圈。两台机器换边后按脚圈颜色认。血条下方显示大招充能、侧闪冷却、被动进度和控制效果的剩余时间。
- **大招和打断**　攒满 100 EU、恢复结束且对手进入射程时自动释放大招。重锤在第一段发出前打断蓄力，受击方会拿回 60 EU。第一段发出后被打断，已经飞出的攻击仍可命中。
- **胜负**　战斗满 60 秒进入超频，双方伤害翻倍。同一刻的命中一起结算，可能同归于尽。打满 150 秒时按剩余耐久比例判胜。

## 指令和重放

输入 `/dq <金方> <蓝方> [种子]`。指令名和完整中文名都能用，也可以选两台相同的机器。结算时会显示本场种子。重放时保持版本、双方顺序和种子一致。

| 指令 | 用途 |
| --- | --- |
| `/dq` | 打开选机或观战菜单 |
| `/dq random` | 随机选两台不同的机器开赛 |
| `/dq cutter hammer 1491` | 切割机躲开重锤，最后双方只剩 8 点和 1 点耐久 |
| `/dq hammer hammer 1` | 蓄力期间被打断，返还 60 EU |
| `/dq cutter hammer 10` | 第二刀出手后被打断，飞出去的刀仍然命中 |
| `/dq cryo arc 296` | 凛冰喷射和三相电弧同时命中 |
| `/dq hammer hammer 142` | 两台锻造锤同归于尽 |
| `/dq stop` | 结束自己发起的对局并清场 |

## 从源码构建

准备 GTNH 2.9.3 客户端、Gradle 9.4.0 和 JDK 8 编译工具链。构建使用 RetroFuturaGradle 2.0.6。实测用 JDK 25 运行 Gradle，由 Gradle 调用 JDK 8 编译模组。

在仓库根目录运行以下命令，把引号里的路径换成整合包实例的实际 `mods` 目录。

```sh
gradle check reobfJar "-PmodsDir=/path/to/GTNH/.minecraft/mods"
```

也可以设置环境变量 `GTNH_MODS` 后运行 `gradle check reobfJar`。构建脚本优先读取 `-PmodsDir`，其次读取 `GTNH_MODS`，默认使用仓库根目录下的 `mods/`。依赖缓存齐全时可加 `--offline`。

安装包生成在 `build/libs/GTNH-MachineArena-0.4.1.jar`。带 `-dev` 后缀的 JAR 供开发使用。

## 源码入口

- [Machine.java](src/main/java/cn/aivideo/machinearena/Machine.java) 定义机器属性、被动和技能参数。[Duel.java](src/main/java/cn/aivideo/machinearena/Duel.java) 负责出手、命中和结算。
- [Movement.java](src/main/java/cn/aivideo/machinearena/Movement.java) 处理游走和侧闪。[Projectile.java](src/main/java/cn/aivideo/machinearena/Projectile.java) 处理弹道和碰撞。
- [MachineModel.java](src/main/java/cn/aivideo/machinearena/client/MachineModel.java) 构建机器模型。[BattleHud.java](src/main/java/cn/aivideo/machinearena/client/BattleHud.java) 绘制观战栏、招名和结算画面。
- 运行 `gradle duelChecks` 可单独执行[战斗回归测试](src/combatTest/java/cn/aivideo/machinearena/DuelChecks.java)，覆盖弹道、打断、反击、慢动作、平局和全部机器配对。该任务也包含在 `check` 中。
