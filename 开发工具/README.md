# 机斗开发工具

这些是本轮从 2.1.0 历史测试环境选出的 16 份工具源码。它们独立于模组的 `src` 和发行 JAR。对应工作副本位于 [本机 QA](<E:/Minecraft Mod/GTNH-MachineArena-Local/machine-arena-293/>) 下的相同相对路径，测试输入、存档和构建产物留在本机。

## 接手与复查

先在模组根运行 `python -X utf8 -B 开发管理/检查档案.py --baseline-dir "<2.1.0 归档目录>"`。本机增加 `--local`，同时校验独立归档、历史路径、工作副本、游戏目录和原始实测数据。完整恢复需要按 [迁移记录](../开发管理/迁移记录.md) 找到本机实例。变更复测脚本时同步核对两处源码，保留当前版本的可回退记录。

四场 2.1.0 实测可直接只读复查。以下命令从日志读取 `stateTick` 与 `track`，与 20 Hz 计划逐刻核对。

```powershell
$arenaQA = 'E:/Minecraft Mod/GTNH-MachineArena-Local/machine-arena-293'
python -X utf8 -B "$arenaQA/milestones/combat21/take_audit21.py" F3H F3C F3I F3D
```

工作副本旁边需要 `whole21.txt` 和上一级的 `combat21F3/run.log`。四场共 6,783 条状态记录，计划中另有 29 刻缺独立状态。冻结对局的特殊刻 1044、1309 缺记录，详见 [证据索引](../开发管理/07-证据索引.md)。

## 适用版本

| 工具 | 对应输入与用途 |
| --- | --- |
| [FilmTrace](milestones/combat21/FilmTrace.java) | 使用 2.1.0 开发 JAR 重新生成录制计划。参数按 `场号/甲/乙/种子` 传入，例如 `H/hammer/laser/467`。四场参数在 [交接表](../开发管理/09-视频项目交接.md) |
| [Measure](milestones/combat21/Measure.java)、[DefenseBreakdown](milestones/combat21/DefenseBreakdown.java)、[Contacts](milestones/combat21/Contacts.java)、[Frames](milestones/combat21/Frames.java) | 2.1.0 走位、防御、近身接触及候选对局。保留原始种子、规则版本与场地半径 |
| [ArenaStudy](milestones/review200a2/ArenaStudy.java) | 2.0.0-alpha.2 对照工具，依赖该版本开发 JAR。场地和出生位置的实验差异见 07 |
| [take_audit21](milestones/combat21/take_audit21.py)、[foley21](milestones/combat21/foley21.py) | 复查客户端日志和保留 2.1 原创音效合成方法。合成脚本需要 NumPy、SciPy 和本机 QA 的 `tools/ffmpeg-modern.exe`，运行会产生音效文件 |
| [单人测试](qa_goals.py)、[探针](v040/probe/ArenaProbe.java)、[构建脚本](v040/probe.gradle) | 测试启动器从模组 `build/libs` 取同版 JAR。本机隔离客户端保存 0.4.0 原始待机包、对应探针及 `ArenaProbe` 存档。重建探针要用本机 `v040/compile-camera.jar` 和 `v040/probe.gradle` |
| [联机测试](netcheck/lan_run.py)、[测量模组](netcheck/build.gradle.kts) | 本机回环专服及 pilot、watch 两端。测量模组以 1.0.0 开发 JAR 编译，按目标版本核对接口后使用 |

启动器按本机目录布局工作，获准测试后从隔离目录的副本运行。单人和联机测试均会临时切换模组，按新代号采集，退出后核对原实例及存档。复查策略与观感时使用 [2.1.0 交付](../交付/2.1.0/验收.md) 和日志。依赖旧采集的历史剪辑脚本只保留算法与参数，重做剪辑需另行采集。

## 第一阶段对照与实机

[实测与本机目录](../开发管理/2.2.0-第一阶段实测.md)给出 W、归档和样本。[DecisionAudit](./milestones/combat22/DecisionAudit.java) 用 `javac --release 8 -encoding UTF-8 -cp "<dev.jar>" -d "<独立目录>"` 编译。Windows 上 `java -cp "<独立目录>;<dev.jar>" cn.aivideo.machinearena.DecisionAudit hammer laser 467` 输出逐战斗刻。对调机型即换边。追加 `-1/286/291 -1/990/996 -1/1637/1641` 可用同一前缀比较蓝方原动作与延后闪避冷却。追加 `frames` 或 `film` 输出对应实机计划，按场次代号存为 txt。

[verify_capture.py](./milestones/combat22/verify_capture.py) 参数为探针 run.log、计划目录和场次代号列表。用 [sync22.py](./milestones/combat22/sync22.py) 合并 QA 原声和整局，参数为 QA 副本目录、任务名、计划目录、ffmpeg-modern.exe、源码 sounds 目录和独立空输出目录。依赖 NumPy、SciPy 和 NVENC。音样位置和起手波形共同校准，只去掉探针录制的局外部分。原件、重试与未筛选清单分开保留。
