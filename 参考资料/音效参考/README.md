# 机斗音效参考

[原评审第三节](../战斗设计/2.0原始评审.md) · [32 个音色细项及混音复验](../../开发管理/细项/07-声音.md) · [问题反查](../../开发管理/03-问题与未完成项.md)

2.1.0 重制规则由 [ArenaClient](../../src/main/java/cn/aivideo/machinearena/client/ArenaClient.java) 第 177～178 行进入 [MachineAudio](../../src/main/java/cn/aivideo/machinearena/client/MachineAudio.java)。[Weapon](../../src/main/java/cn/aivideo/machinearena/Weapon.java) 第 26～32 行生成事件名，[sounds.json](../../src/main/resources/assets/machinearena/sounds.json) 再指向 OGG。先盲听整局再点样本，记录听到的部件、动作、混淆与出现时间。

## 重制实际调用

各列依次对应前缀加 `.drive`、`.move`、`.hit`、`.charge`（激光例外）、`.impact`。选中某个事件只取该事件中的一个变奏。激光蓄力使用 `laser.focus` → `v2_laser_focus.ogg`。重音统一解析到 `v2_*_impact.ogg`，触发时刻因招式而异。

| 前缀 | 机器和听感目标 | 运转 | 出手 | 接触 | 蓄力 | 大招重音 | 特殊事件或时机 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| hammer | 锻造锤 · 液压泵、活塞泄压、巨型钢铁撞击、低频震荡 | [循环](../../src/main/resources/assets/machinearena/sounds/v21_hammer_drive.ogg) | [原](../../src/main/resources/assets/machinearena/sounds/v2_hammer_move.ogg) [A](../../src/main/resources/assets/machinearena/sounds/v21_hammer_move.ogg) [B](../../src/main/resources/assets/machinearena/sounds/v21_hammer_move_b.ogg) | [A](../../src/main/resources/assets/machinearena/sounds/v2_hammer_hit.ogg) [B](../../src/main/resources/assets/machinearena/sounds/v2_hammer_hit_b.ogg) | [蓄力](../../src/main/resources/assets/machinearena/sounds/hammer_charge.ogg) | [重音](../../src/main/resources/assets/machinearena/sounds/v2_hammer_impact.ogg) | 锁定重锤命中 |
| blade | 切割机 · 高速锯片、金属摩擦、破空声、连续切削 | [循环](../../src/main/resources/assets/machinearena/sounds/v21_blade_drive.ogg) | [原](../../src/main/resources/assets/machinearena/sounds/v2_blade_move.ogg) [A](../../src/main/resources/assets/machinearena/sounds/v21_blade_move.ogg) [B](../../src/main/resources/assets/machinearena/sounds/v21_blade_move_b.ogg) | [A](../../src/main/resources/assets/machinearena/sounds/v2_blade_hit.ogg) [B](../../src/main/resources/assets/machinearena/sounds/v2_blade_hit_b.ogg) | [蓄力](../../src/main/resources/assets/machinearena/sounds/blade_charge.ogg) | [重音](../../src/main/resources/assets/machinearena/sounds/v2_blade_impact.ogg) | [超载接合](../../src/main/resources/assets/machinearena/sounds/v2_blade_engage.ogg)、[收尾挥出](../../src/main/resources/assets/machinearena/sounds/blade_fire.ogg)，收尾命中另取重音 |
| disc | 离心机 · 轴承加速、飞轮呼啸、旋转回收、金属卡扣 | [循环](../../src/main/resources/assets/machinearena/sounds/v21_disc_drive.ogg) | [原](../../src/main/resources/assets/machinearena/sounds/v2_disc_move.ogg) [A](../../src/main/resources/assets/machinearena/sounds/v21_disc_move.ogg) [B](../../src/main/resources/assets/machinearena/sounds/v21_disc_move_b.ogg) | [A](../../src/main/resources/assets/machinearena/sounds/v2_disc_hit.ogg) [B](../../src/main/resources/assets/machinearena/sounds/v2_disc_hit_b.ogg) | [蓄力](../../src/main/resources/assets/machinearena/sounds/disc_charge.ogg) | [重音](../../src/main/resources/assets/machinearena/sounds/v2_disc_impact.ogg) | [大招中心盘发射](../../src/main/resources/assets/machinearena/sounds/disc_fire.ogg)、[中心盘折返](../../src/main/resources/assets/machinearena/sounds/v2_disc_recall.ogg)，大招飞盘接触恰逢慢动首帧才加重音 |
| arc | 电弧炉 · 变压器低鸣、高压电流、空气击穿、闷雷 | [循环](../../src/main/resources/assets/machinearena/sounds/v21_arc_drive.ogg) | [原](../../src/main/resources/assets/machinearena/sounds/v2_arc_move.ogg) [A](../../src/main/resources/assets/machinearena/sounds/v21_arc_move.ogg) [B](../../src/main/resources/assets/machinearena/sounds/v21_arc_move_b.ogg) | [A](../../src/main/resources/assets/machinearena/sounds/v2_arc_hit.ogg) [B](../../src/main/resources/assets/machinearena/sounds/v2_arc_hit_b.ogg) | [蓄力](../../src/main/resources/assets/machinearena/sounds/arc_charge.ogg) | [重音](../../src/main/resources/assets/machinearena/sounds/v2_arc_impact.ogg) | 每道雷命中，前三段播放速率依次 1.09、0.97、0.85 |
| frost | 冷冻机 · 压缩机启动、高压气体喷射、结冰、冰层爆裂 | [循环](../../src/main/resources/assets/machinearena/sounds/v21_frost_drive.ogg) | [原](../../src/main/resources/assets/machinearena/sounds/v2_frost_move.ogg) [A](../../src/main/resources/assets/machinearena/sounds/v21_frost_move.ogg) [B](../../src/main/resources/assets/machinearena/sounds/v21_frost_move_b.ogg) | [A](../../src/main/resources/assets/machinearena/sounds/v2_frost_hit.ogg) [B](../../src/main/resources/assets/machinearena/sounds/v2_frost_hit_b.ogg) | [蓄力](../../src/main/resources/assets/machinearena/sounds/frost_charge.ogg) | [重音](../../src/main/resources/assets/machinearena/sounds/v2_frost_impact.ogg) | 冰面生成时起重音 |
| vortex | 搅拌机 · 齿轮传动、转子轰鸣、液体翻滚、强吸入声 | [循环](../../src/main/resources/assets/machinearena/sounds/v21_vortex_drive.ogg) | [原](../../src/main/resources/assets/machinearena/sounds/v2_vortex_move.ogg) [A](../../src/main/resources/assets/machinearena/sounds/v21_vortex_move.ogg) [B](../../src/main/resources/assets/machinearena/sounds/v21_vortex_move_b.ogg) | [A](../../src/main/resources/assets/machinearena/sounds/v2_vortex_hit.ogg) [B](../../src/main/resources/assets/machinearena/sounds/v2_vortex_hit_b.ogg) | [蓄力](../../src/main/resources/assets/machinearena/sounds/vortex_charge.ogg) | [重音](../../src/main/resources/assets/machinearena/sounds/v2_vortex_impact.ogg) | 涡旋生成时从本机起重音 |
| wire | 线缆机 · 绞盘收紧、钢索抽击、张力震动、短路放电 | [循环](../../src/main/resources/assets/machinearena/sounds/v21_wire_drive.ogg) | [原](../../src/main/resources/assets/machinearena/sounds/v2_wire_move.ogg) [A](../../src/main/resources/assets/machinearena/sounds/v21_wire_move.ogg) [B](../../src/main/resources/assets/machinearena/sounds/v21_wire_move_b.ogg) | [A](../../src/main/resources/assets/machinearena/sounds/v2_wire_hit.ogg) [B](../../src/main/resources/assets/machinearena/sounds/v2_wire_hit_b.ogg) | [蓄力](../../src/main/resources/assets/machinearena/sounds/wire_charge.ogg) | [重音](../../src/main/resources/assets/machinearena/sounds/v2_wire_impact.ogg) | 电网生成时起重音，后续按接触采样 |
| laser | 激光蚀刻机 · 电容充能、透镜对焦、高频聚能、金属熔蚀 | [循环](../../src/main/resources/assets/machinearena/sounds/v21_laser_drive.ogg) | [原](../../src/main/resources/assets/machinearena/sounds/v2_laser_move.ogg) [A](../../src/main/resources/assets/machinearena/sounds/v21_laser_move.ogg) [B](../../src/main/resources/assets/machinearena/sounds/v21_laser_move_b.ogg) | [A](../../src/main/resources/assets/machinearena/sounds/v2_laser_hit.ogg) [B](../../src/main/resources/assets/machinearena/sounds/v2_laser_hit_b.ogg) | [聚焦](../../src/main/resources/assets/machinearena/sounds/v2_laser_focus.ogg) | [重音](../../src/main/resources/assets/machinearena/sounds/v2_laser_impact.ogg) | 蓄力用 laser.focus，贯穿命中再加重音 |

- MachineAudio 第 112～129 行负责起手、打断、架势、侧闪和超载接合。第 148～189 行处理挥出、接触和重音。同一轮更新有重音时优先播放重音。中心盘回收声从回程开始触发，命中前后的卡扣仍需在整局里分辨。
- 第 132～146 行按受击者分类。冷冻、激光用玻璃类，其他机身高度至少 7 格用重型，其余用轻型。格挡覆盖普通壳声。[高机壳 A](../../src/main/resources/assets/machinearena/sounds/v21_case_heavy.ogg) [B](../../src/main/resources/assets/machinearena/sounds/v21_case_heavy_b.ogg) · [低机壳 A](../../src/main/resources/assets/machinearena/sounds/v21_case_light.ogg) [B](../../src/main/resources/assets/machinearena/sounds/v21_case_light_b.ogg) · [玻璃类 A](../../src/main/resources/assets/machinearena/sounds/v21_case_glass.ogg) [B](../../src/main/resources/assets/machinearena/sounds/v21_case_glass_b.ogg) · [侧闪 A](../../src/main/resources/assets/machinearena/sounds/v21_case_dash.ogg) [B](../../src/main/resources/assets/machinearena/sounds/v21_case_dash_b.ogg)。
- [架势](../../src/main/resources/assets/machinearena/sounds/v21_case_brace.ogg) · [电磁盾](../../src/main/resources/assets/machinearena/sounds/v21_case_shield.ogg) · [格挡](../../src/main/resources/assets/machinearena/sounds/v21_case_block.ogg) · [中断](../../src/main/resources/assets/machinearena/sounds/v21_case_break.ogg) · [落空](../../src/main/resources/assets/machinearena/sounds/v21_case_miss.ogg) · [散落](../../src/main/resources/assets/machinearena/sounds/v21_case_spill.ogg) · [超频](../../src/main/resources/assets/machinearena/sounds/v21_case_boost.ogg) · [擦过](../../src/main/resources/assets/machinearena/sounds/graze.ogg) · [破裂](../../src/main/resources/assets/machinearena/sounds/rupture.ogg)。结束后第 6、12 刻分别触发破裂与散落。
- 旧索引把每机的 `*_fire.ogg` 都列为释放。重制仅在大招中心盘出手和收尾刀挥出使用该分支。旧规则的 `laser_charge.ogg` 等事件仍见 ArenaClient 第 259～295 行。

## 原始采样的量测

2026-12-31 用 PyAV 逐一解码 [92 个本机 OGG](../../src/main/resources/assets/machinearena/sounds/)，64 个事件引用的文件集合与目录一致，全部为单声道。八条运转循环各 2 秒。下表按原始采样计时，时长和峰值位置四舍五入至毫秒。尾部能量取自第 0.5 秒起的采样平方和除以全段平方和。游戏会另做变调、空间定位和增益调制，尾能只刻画音源衰减。机械回响、被遮蔽程度、听声预判和机壳材质辨认另按整局盲听记录。

| 前缀 | 蓄力 ms | 重音 ms | 重音最大绝对峰位置 ms | 0.5 秒后能量占比 |
| --- | ---: | ---: | ---: | ---: |
| hammer | 847 | 1390 | 69 | 7.61% |
| blade | 463 | 647 | 86 | 0.09% |
| disc | 597 | 797 | 21 | 0.21% |
| arc | 1100 | 1280 | 47 | 5.47% |
| frost | 601 | 857 | 48 | 0.66% |
| vortex | 747 | 1060 | 25 | 3.01% |
| wire | 497 | 777 | 37 | 0.08% |
| laser | 1800 | 1190 | 101 | 0.74% |

中心盘折返音长约 297 ms，超载接合 937 ms。新录入运转与出手变奏的合成参数见 [本机原脚本](<E:/Minecraft Mod/GTNH-MachineArena-Local/machine-arena-293/milestones/combat21/foley21.py>) 第 64～108 行。[历史采样检测](../../交付/2.1.0-alpha.3/39条音效检测.csv)

## 八场完整实录的声道复核

2026-12-31 从原交付的八个 MP4 直接解码首条 AAC 音轨。两版各四场，按同一方法复核原评审第 89 行，排除两段剪辑合集。按每个文件的完整音轨取 48 kHz 左右声道，无重采样。用 PyAV 解码，双精度累加，逐声道减去全片均值后计算皮尔逊相关系数。最后一列为 10 log₁₀〔Σ(L−R)² / Σ(L＋R)²〕，用原采样比较左右差与左右和的能量。采样数按单个声道计。

| 版本 | 对局与种子 | 采样数 | 左右相关系数 | 差声道相对和声道 dB |
| --- | --- | ---: | ---: | ---: |
| 2.0.0-alpha.2 | [锻造锤对切割机 · 820](../../交付/2.0.0-alpha.2/锻造锤对切割机.mp4) | 4,224,000 | 0.99958702 | −36.85 |
| 2.0.0-alpha.2 | [离心机对电弧炉 · 1406](../../交付/2.0.0-alpha.2/离心机对电弧炉.mp4) | 4,224,000 | 0.99975140 | −39.05 |
| 2.0.0-alpha.2 | [冷冻机对搅拌机 · 436](../../交付/2.0.0-alpha.2/冷冻机对搅拌机.mp4) | 4,214,400 | 0.99981866 | −40.43 |
| 2.0.0-alpha.2 | [线缆机对激光蚀刻机 · 9](../../交付/2.0.0-alpha.2/线缆机对激光蚀刻机.mp4) | 4,223,184 | 0.99972942 | −38.69 |
| 2.1.0 | [锻造锤对激光蚀刻机 · 467](../../交付/2.1.0/锻造锤对激光蚀刻机.mp4) | 4,224,000 | 0.76363503 | −8.71 |
| 2.1.0 | [切割机对电弧炉 · 15](../../交付/2.1.0/切割机对电弧炉.mp4) | 4,224,000 | 0.55951075 | −5.45 |
| 2.1.0 | [冷冻机对搅拌机 · 79](../../交付/2.1.0/冷冻机对搅拌机.mp4) | 4,224,000 | 0.73537634 | −8.13 |
| 2.1.0 | [线缆机对离心机 · 156](../../交付/2.1.0/线缆机对离心机.mp4) | 4,224,000 | 0.57683066 | −5.70 |

旧四场均超过 0.9995。2.1.0 四场的左右声道差异更明显，复算值和 [原视频检测](../../交付/2.1.0/视频检测.csv) 逐场相差小于 0.00001。两版配对与种子有变化，同为冰涡对局也分别用 436 和 79。以上属于整片特征，某一招到底在左还是右另查 [36 个蓄力点](../../交付/2.1.0/蓄力声像.csv)。听众能否据此认机、判断方向、抢先报招，由 MIX-06～09 分开验证。

## 从短样回到整局

[44 秒双声道实录](../../交付/2.1.0-alpha.3/八机实机声场.wav) 来自 2.1.0-alpha.3，各取 11 秒。下面是这份 WAV 的播放位置。右列为相同对阵与种子的 2.1.0 精选完整实录。[剪辑及增益记录](../../交付/2.1.0-alpha.3/验收.md)

| WAV 区段 | 复听时留意 | 2.1.0 整局 |
| --- | --- | --- |
| 00:00～00:11 | 升频、架锤和重击低频有没有互相盖住 | [锻造锤对激光机 · 467](../../交付/2.1.0/锻造锤对激光蚀刻机.mp4) |
| 00:11～00:22 | 锯片连续切削时，能否分清三次落雷 | [切割机对电弧炉 · 15](../../交付/2.1.0/切割机对电弧炉.mp4) |
| 00:22～00:33 | 能否区分涡旋吸气和压缩机泄压 | [冷冻机对搅拌机 · 79](../../交付/2.1.0/冷冻机对搅拌机.mp4) |
| 00:33～00:44 | 飞盘回收、钢索抽紧与电网接触的先后 | [线缆机对离心机 · 156](../../交付/2.1.0/线缆机对离心机.mp4) |

正常速度听完完整对局，再对照 [蓄力声像](../../交付/2.1.0/蓄力声像.csv) 和 [声画同步](../../交付/2.1.0/声画同步.csv)。记录开始感到重复的时间、听混的机型、被掩盖的出招与视角。日常听感还需未经筛选的随机实机整局。
