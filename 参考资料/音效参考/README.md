# 机斗音效参考

[声音设计原文第三节](../战斗设计/2.0原始评审.md) · [SND-01 验收](../../开发管理/01-验收标准.md) · [问题 009 与 015](../../开发管理/03-问题与未完成项.md)

下表列出想听到的机械特征和 2.1.0 的对照样本。上次复盘认为连续普攻的电子感和重复感仍偏强。盲听时先遮住机型和文件名，记下听到的机器、动作和判断依据，再核对下表。

| 机器 | 设计期望 | 现有游戏采样 |
| --- | --- | --- |
| 工业锻造锤 | 液压升压、活塞泄压、重击后的低频余震 | [运转](../../src/main/resources/assets/machinearena/sounds/v21_hammer_drive.ogg) · [普攻](../../src/main/resources/assets/machinearena/sounds/v21_hammer_move.ogg) · [蓄力](../../src/main/resources/assets/machinearena/sounds/hammer_charge.ogg) · [释放](../../src/main/resources/assets/machinearena/sounds/hammer_fire.ogg) |
| 工业切割机 | 锯片提速、破空、连续切削与收刀 | [运转](../../src/main/resources/assets/machinearena/sounds/v21_blade_drive.ogg) · [普攻](../../src/main/resources/assets/machinearena/sounds/v21_blade_move.ogg) · [蓄力](../../src/main/resources/assets/machinearena/sounds/blade_charge.ogg) · [释放](../../src/main/resources/assets/machinearena/sounds/blade_fire.ogg) |
| 凛冰冷冻机 | 压缩机起动、气体喷射、冰壳破碎 | [运转](../../src/main/resources/assets/machinearena/sounds/v21_frost_drive.ogg) · [普攻](../../src/main/resources/assets/machinearena/sounds/v21_frost_move.ogg) · [蓄力](../../src/main/resources/assets/machinearena/sounds/frost_charge.ogg) · [释放](../../src/main/resources/assets/machinearena/sounds/frost_fire.ogg) |
| 工业搅拌机 | 齿轮带动转子、液体翻滚与涡旋吸入 | [运转](../../src/main/resources/assets/machinearena/sounds/v21_vortex_drive.ogg) · [普攻](../../src/main/resources/assets/machinearena/sounds/v21_vortex_move.ogg) · [蓄力](../../src/main/resources/assets/machinearena/sounds/vortex_charge.ogg) · [释放](../../src/main/resources/assets/machinearena/sounds/vortex_fire.ogg) |
| 工业离心机 | 轴承加速、回程呼啸、金属卡扣咬合 | [运转](../../src/main/resources/assets/machinearena/sounds/v21_disc_drive.ogg) · [普攻](../../src/main/resources/assets/machinearena/sounds/v21_disc_move.ogg) · [蓄力](../../src/main/resources/assets/machinearena/sounds/disc_charge.ogg) · [释放](../../src/main/resources/assets/machinearena/sounds/disc_fire.ogg) |
| 工业电弧炉 | 变压器低鸣、电流、击穿与闷雷 | [运转](../../src/main/resources/assets/machinearena/sounds/v21_arc_drive.ogg) · [普攻](../../src/main/resources/assets/machinearena/sounds/v21_arc_move.ogg) · [蓄力](../../src/main/resources/assets/machinearena/sounds/arc_charge.ogg) · [释放](../../src/main/resources/assets/machinearena/sounds/arc_fire.ogg) |
| 工业线缆机 | 绞盘收紧、钢索抽击和触线短路 | [运转](../../src/main/resources/assets/machinearena/sounds/v21_wire_drive.ogg) · [普攻](../../src/main/resources/assets/machinearena/sounds/v21_wire_move.ogg) · [蓄力](../../src/main/resources/assets/machinearena/sounds/wire_charge.ogg) · [释放](../../src/main/resources/assets/machinearena/sounds/wire_fire.ogg) |
| 高强度激光蚀刻机 | 电容充能、透镜对焦、金属熔蚀 | [运转](../../src/main/resources/assets/machinearena/sounds/v21_laser_drive.ogg) · [普攻](../../src/main/resources/assets/machinearena/sounds/v21_laser_move.ogg) · [蓄力](../../src/main/resources/assets/machinearena/sounds/laser_charge.ogg) · [释放](../../src/main/resources/assets/machinearena/sounds/laser_fire.ogg) |

命中时另听 [重机壳](../../src/main/resources/assets/machinearena/sounds/v21_case_heavy.ogg)、[轻机壳](../../src/main/resources/assets/machinearena/sounds/v21_case_light.ogg)、[玻璃](../../src/main/resources/assets/machinearena/sounds/v21_case_glass.ogg)、[格挡](../../src/main/resources/assets/machinearena/sounds/v21_case_block.ogg) 和 [落空](../../src/main/resources/assets/machinearena/sounds/v21_case_miss.ogg)。完整映射见 [64 个事件](<../../src/main/resources/assets/machinearena/sounds.json>) 和 [92 个原始 OGG](../../src/main/resources/assets/machinearena/sounds/)。

## 从短样回到整局

[44 秒双声道实录](../../交付/2.1.0-alpha.3/八机实机声场.wav) 来自 2.1.0-alpha.3，各取 11 秒。下面是这份 WAV 的播放位置。右列为相同对阵与种子的 2.1.0 精选完整实录。[剪辑及增益记录](../../交付/2.1.0-alpha.3/验收.md)

| WAV 区段 | 复听时留意 | 2.1.0 整局 |
| --- | --- | --- |
| 00:00～00:11 | 升频、架锤和重击低频有没有互相盖住 | [锻造锤对激光机 · 467](../../交付/2.1.0/锻造锤对激光蚀刻机.mp4) |
| 00:11～00:22 | 锯片连续切削时，能否分清三次落雷 | [切割机对电弧炉 · 15](../../交付/2.1.0/切割机对电弧炉.mp4) |
| 00:22～00:33 | 能否区分涡旋吸气和压缩机泄压 | [冷冻机对搅拌机 · 79](../../交付/2.1.0/冷冻机对搅拌机.mp4) |
| 00:33～00:44 | 飞盘回收、钢索抽紧与电网接触的先后 | [线缆机对离心机 · 156](../../交付/2.1.0/线缆机对离心机.mp4) |

正常速度听完完整对局，再对照 [蓄力声像](../../交付/2.1.0/蓄力声像.csv) 和 [声画同步](../../交付/2.1.0/声画同步.csv)。记录开始感到重复的时间、听混的机型、被掩盖的出招与视角。日常听感还需未经筛选的随机实机整局。
