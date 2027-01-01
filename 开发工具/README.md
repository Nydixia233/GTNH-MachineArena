# 机斗开发工具

本目录保留 2.1.0 历史测试环境的 16 份工具源码，另收录 [2.2 第一阶段工具](./milestones/combat22/)。它们独立于模组的 `src` 和发行 JAR。对应工作副本位于 [本机 QA](<E:/Minecraft Mod/GTNH-MachineArena-Local/machine-arena-293/>) 下的相同相对路径，测试输入、存档和构建产物留在本机。

## 沙盒与自动实机流水线

[五阶段开发工具验收](../开发管理/13-开发工具与验收.md) 记录基准、试验入口和实测数据。最新工具分支 dev/arena-lab，独立副本位于本机 W/lab28/project，运行前核对 Git 与隔离 QA 空闲。W 为同级 GTNH-MachineArena-Local/machine-arena-293/milestones/combat22。开发命令和热加载参数见独立分支根目录《开发沙盒.md》。

从 main 根运行，使用新场号。已有 lab28 可直接用。新工作目录先把工具分支独立检出到其 project 子目录，再执行 `python -X utf8 -B 开发工具/流程/准备隔离.py <新目录> <W/p27>`，复制已校验的本机模板。模板含隔离 2.9.3 资源、QA 探针和启动参数，预览源码可按提交重建。所有录制串行使用独立 QA。

```powershell
$labArea = (Resolve-Path '../GTNH-MachineArena-Local/machine-arena-293/milestones/combat22/lab28').Path
python -X utf8 -B 开发工具/流程/实机流水线.py $labArea Trial01 laser hammer 467 --trial b --against d --event contact
python -X utf8 -B 开发工具/流程/实机流水线.py $labArea Trial02 laser hammer 467 --trial b --against d --event contact --strict --reuse Trial01
```

- 默认 quick，支持 --tier normal。先为每种走法执行双向模拟，核对构建、命令、种子、两边机型和计划，再在一个客户端中采集所需场次，核对服务端全过程、相机、画面与声画锚点。--trial normal 为普通，--trial b 为碰后选向，--trial d 为交锋变线。配对以当前分支 TrialCourse.supports 为准。
- runs/场号/run.json 记录模拟结果、实际录制、重试及交付时刻。按事件或 --tick 选目标，after.mp4 与 before.mp4 按同一战斗刻取前后各 3 秒。仅将含 preview.json 且命令成功的目录交审。遇到目标漏显，按 --retries 指定次数（默认 1）仅补失败场次。--strict 要求全场关键事件有帧。--reuse 接受同一包、同种子、配对和模式组合的原流水线场号，先复验原片。重试失败保留反例，排查后换新场号。
- 设置 --max-ms 约束锚点最大残差，默认 45 毫秒。关键帧和原声仍需实际复看。预览 26/27 的旧战报省略 b/d，仅在原始实机脚本、交审清单、JAR 和逐刻计划一致时复核，给事件预览工具传 --trial b 或 --trial d。与其他走法对照可传 --against-trial。

## 自动计时和清场

每个成功批次自动生成 timing.json，统计构建、模拟、计划与实机、画面与原声复核、导出、启动及复用检查的秒数。可对已有批次补算，按本机实际消息时间补 --received 和 --shared，或另加 --finished 记录整轮耗时。为防止覆盖，输出需用新文件名。

```powershell
python -X utf8 -B 开发工具/流程/开发耗时.py --run "$labArea/runs/LabFinal" --out "$labArea/proof/复核计时01.json"
python -X utf8 -B 开发工具/流程/清场检查.py "$labArea/qa" "$labArea/runs/LabFinal/after/events.json" --strict
```

[清场检查](./流程/清场检查.py) 读取当前草地 QA 录制端点、镜头复位、战报、最后一秒画面。确认天空与草地连续漏显时在 cleanup.json 记录实际端点、可用端点及帧数。单独执行 --strict 时原片露底返回非零。流水线按可用端点裁片，保留原片与问题 027。战斗过程的 --strict 另查命中、闪避、接触、击毁与起蓄事件。完整专项场景见 dev/arena-lab 的 scenarioChecks 和 [13](../开发管理/13-开发工具与验收.md)。

## 分档验证

从 main 根使用 Python 3、JDK 和本机 Gradle 9.4.0。脚本自动寻找本机 Gradle 和同级隔离实例 mods，允许 --gradle 和 --mods 覆盖。每次指定新的外部输出目录。下面为三种独立用法。

```powershell
python -X utf8 -B 开发工具/流程/分档验证.py quick --pair hammer laser --first 467 --out ../qa-quick-01
python -X utf8 -B 开发工具/流程/分档验证.py normal --pair hammer laser --first 467 --out ../qa-normal-01
python -X utf8 -B 开发工具/流程/分档验证.py formal --out ../qa-formal-01
```

快速和正常档构建 reobfJar、combatTestClasses，指定双方时同种子换边。目标为 200、3200 局。省略 --pair 则覆盖当前规则全部有向配对，按整组向上取整。正式档另跑 check，并对所有配对至少模拟 8 万局。默认 REWORK，--rules 可选 TACTICAL、CLASSIC。--first 是起始种子。--project 可选择独立检出的试验目录，旧版缺少新测试入口时在结果目录编译测试类。轮廓版按实际支撑高度验证锤激间距，其他机器用原有圆形边界。预览保留旧回归断言失败时须针对差异复核。

先读 result.json。ran 表示模拟进程完成，complete 表示数据完整，anomalies 列越界、重叠、超时、无技能或战斗时长偏离 (60,150) 秒的配对。passed 指以上自动判定。异常返回非零，按 build.log、simulation.log 和 balance.csv 排查。节奏、平衡、整局片长和观感另按 01 检验。正式验收仍需 05 的三轮复核。

## 定向短片与关键事件

在 main 根执行 [事件预览](./流程/事件预览.py)。默认使用已完成的隔离 MC 原速 REWORK 实录，需要 Python、NumPy、SciPy、JDK、FFmpeg 和配套开发包。脚本用 [DecisionAudit](./milestones/combat22/DecisionAudit.java) 无等待复演固定种子，对照实际服务端计划和原始实机包，在 60 Hz 录像中直接跳到指定事件。依据实采帧和同步锚点取原声，保留倒数、命中慢放和相机轨迹。新构建先按下文采一场同机位样本，原片和 WAV 就绪后即可定位，省去整片同步导出。

```powershell
$arenaW = 'E:/Minecraft Mod/GTNH-MachineArena-Local/machine-arena-293/milestones/combat22'
python -X utf8 -B 开发工具/流程/事件预览.py "$arenaW/p22" Contact22B R22B --event contact --against "$arenaW/p21" Rhythm21B R21B --out "$arenaW/对照样本01"
python -X utf8 -B 开发工具/流程/事件预览.py "$arenaW/p22" Contact22B R22B --tick 1511 --before 4 --after 2 --out "$arenaW/尾段样本01"
python -X utf8 -B 开发工具/流程/事件预览.py "$arenaW/p22" Contact22B H22B --audit --out "$arenaW/核对样本01"
```

- 每次选新目录。按 preview.json 取批次和场号。--event 可选 contact（支持轮廓路径并有 renderPose22 的探针）、hit（掉血方）、dodge（主动闪避起步）、ultimate（大招起蓄）、ko（首次击毁）、timeout（双方存活的超时结算）。--nth 从 1 起。--before 和 --after 单位秒，默认各 3 秒，遇片尾截到最后有效帧。--against 按同一战斗刻取对照，机型、站位、规则、种子和 FOLLOW 镜头均须匹配。
- 输出 after.mp4、可选 before.mp4 和 preview.json。after/events.json 与 before/events.json 记录事件、原始批次、校验、漏显与同步残差（毫秒）。审片看目标前后，--audit 查整局关键事件。整局端点不全或服端计划不匹配会拦截；若有可读轨迹，另存 rejected.json 供定位。关键刻缺失或编码错误须重查原件。以成功退出且有 preview.json 为交付条件。末尾漏帧、观感、遮挡和原声听感另核。
- 目录结构为 plans/场号.txt、qa/场号.mp4、qa/goals_批次.wav、qa/milestones/批次/{run.log,实机JAR} 和 project。主样本可用 --qa、--libs、--sounds 显式选择配套路径。复核早期 Contact22 时指定 --libs "$arenaW/p22/tests/h/libs"。同名包先核哈希。完整采集仍按下文的 server22 与同版探针要求。

## 记录交审耗时

[开发耗时](./流程/开发耗时.py) 从同一目标版本的 result.json、preview.json 和样本哈希读构建、模拟与短片就绪时间，按实际消息时间补需求与交审。示例用本轮预览 22 定向验证节点，实际使用时替换时间和输入目录。--finished 默认取汇总时刻，事后复盘时显式传带时区的结束时间。

```powershell
$run = "$arenaW/flow-20270101-1346"
python -X utf8 -B 开发工具/流程/开发耗时.py --received 2027-01-01T13:45:57.389+08:00 --implemented 2027-01-01T14:04:17+08:00 --validation "$run/q22new" --preview "$run/compare1" --shared 2027-01-01T14:10:14.740+08:00 --out "$run/耗时复核01.json"
```

记录实现完成、开始构建、构建完成、模拟完成、开始预览、样本就绪、实际交审和结束时间。两项任务并行时按同一条样本链填报。正式档另记所有批次与总耗时，首次交审只取第一个有效样本。首次导出与发送之间含主代理复核时间。

## 接手与复查

先看 [分档与首份结果](../开发管理/12-开发与验收分档.md)。快速预览使用同一规则、种子、镜头与隔离目录下的新场号。先检查相关构建和目标动作，阶段验收再跑全配对检查与完整采集验证。下方历史命令依对应版本使用。

- 锤激定向复现用下文 DecisionAudit，交换双方即换边。查拦截时 Encounters 的第一个参数是种子数，每种跑两边，例如 `100 0` 从 0 起共跑 200 局，输出行是事件数。
- [balanceAudit](../build.gradle.kts) 按每个有向配对跑 `-Pseeds` 个种子，显式指定规则。八机 REWORK 下 `balanceAudit -Prules=REWORK -Pseeds=4` 为 8 × 8 × 4 = 256 局，只适合看全局异常。单对手感优先跑相关对局。Gradle 的 `check` 会调用全配对 duelChecks。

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

## 第一阶段的复查入口

[实测](../开发管理/2.2.0-第一阶段实测.md)里的 W 是本机 QA 的 `milestones/combat22`。本节以 [rc.10 交审页](../交付/2.2.0-rc.10/验收.md) 为准。解压交付中的 `逐刻与验证.zip` 后先读 `说明.md`。原始实验按目录保留输入，当前工具与 W 根目录 25 份源码逐一核过，旧工具备份见 W/old-tools-rc10/backup-sha256.txt。

在独立项目副本执行 `check reobfJar`，保留 `build/libs` 中的开发 JAR 和 `build/classes/java/combatTest`。开发 JAR 用于离线运行，游戏加载普通 JAR。以下 PowerShell 示例从仓根读取源码，以已冻结编译产物为输入，每次在临时目录创建独立工具类路径。

```powershell
$arenaProject = 'E:/Minecraft Mod/GTNH-MachineArena-Local/machine-arena-293/milestones/combat22/p15finish10/project'
$arenaJar = "$arenaProject/build/libs/GTNH-MachineArena-2.2.0-rc.10-dev.jar"
$arenaInputs = "$arenaJar;$arenaProject/build/classes/java/combatTest"
$arenaOut = New-Item -ItemType Directory -Path (Join-Path ([IO.Path]::GetTempPath()) ([guid]::NewGuid().ToString()))
$arenaJava = Get-ChildItem '开发工具/milestones/combat22' -Filter '*.java' -File | Where-Object Name -ne 'MatchTrace.java'
javac --release 8 -encoding UTF-8 -cp $arenaInputs -d $arenaOut.FullName $arenaJava.FullName
if ($LASTEXITCODE) { throw '审计工具编译失败' }
$arenaCp = "$($arenaOut.FullName);$arenaInputs"
java -cp $arenaCp cn.aivideo.machinearena.DecisionAudit hammer laser 467
```

- [DecisionAudit](./milestones/combat22/DecisionAudit.java) 输出双方逐战斗刻，调换机型即换边。追加 `-1/286/291 -1/990/996 -1/1637/1641` 在对应蓝方窗口延后主动防御。复现 2.1.0 时用旧 dev JAR 单独编译本工具。追加 `frames` 或 `film` 得兼容的 15 字段计划。追加 `frames REWORK` 或 `film REWORK` 得 34 字段计划，尾行按两个长度字段附带战报，本批共 56～59 字段。按场号保存为 ASCII 文本。两版共用旧轨迹的分支从仓根用 [replay_prefix.py](./milestones/combat22/replay_prefix.py) 传旧 dev JAR、新 dev JAR、全新目录，干预发生在隔离副本。
- 同一类路径下替换类名及尾部参数。[Choices](./milestones/combat22/Choices.java) 传 `hammer laser 467` 取决策，另加 `routes` 取候选出口。[Branches](./milestones/combat22/Branches.java) 传 `1439/1/346/380/skipNotice` 同时保留原路和只忽略首拍识别的分支。[Encounters](./milestones/combat22/Encounters.java) 传 `57500 8750` 复查扩展池双向。[ThreatAudit](./milestones/combat22/ThreatAudit.java) 传 `1250 <新反击表> <新预测表> all` 保存全部可比段，省略 `all` 只保存首次误判。两份输出均需使用新路径，标准输出另存分招汇总。其他专项命令的字段以同目录 Java 主入口为准。
- [DefenseAudit](./milestones/combat22/DefenseAudit.java) 传 `timeline hammer laser 4889`，逐刻读本次确实评估过的防御候选。按 case（金 gold、蓝 blue）、tick、actor、option 对照 ticks.csv 与 choice.csv。第 2039 刻查蓝方的 selected、direct、control、edgeRisk、risk、counter、net，另用 `routes 4889/1/2039/laser` 单点复核。评分与随后真实失血分别查候选表和 reserveTrace、reserveTrades。W/p15defTrace10 的 timeline 对应 V22H、V22R、U01～12、K01～04。切割、搅拌沿用旧防御过程，动作可从 ticks 的 dodge、guard 读取。W/p15defTrace10/inputs 为本次 20 份工具复编快照，定向重放与 W/p15finalTools10/recheck/directed.csv 的 80 行、W/p15field10/direct-routes.csv 的 971 行逐字节一致。
- W/p15finalTools10 单独编译 20 个 Java 工具为 33 个类。复跑 8 份 CSV、4 份兼容计划和 22 份扩展计划。之后增加的全量预测开关在 W/p15lastForecast10 复编并核对原三参输出。探针另在 W/p15probeC 的项目副本用 `-I <工具目录>/probe22.gradle -ParenaDevJar=<dev.jar绝对路径> reobfJar` 编译 [MatchTrace](./milestones/combat22/MatchTrace.java) 与 [ArenaProbe](./v040/probe/ArenaProbe.java)。旧接口用 [probe.gradle](./v040/probe.gradle) 单编探针。保留 tools/milestones/combat22 和 tools/v040 的相对结构。

## 隔离实机和原声

- 解压证据后可直接运行 `python -X utf8 -B tools/milestones/combat22/verify_capture.py --require-server p15archive10/telemetry/Show10.log p15qa10/plans K03`。换日志和场号核 Replay10、Scene10、Gui10。[verify_capture](./milestones/combat22/verify_capture.py) 对 Pair10 省略服务端要求，Old 同时改用 baseRuns 计划。New10 的 N04、N11 分开核，分别报 `render countdown or finishing blow missing` 和 `client countdown or finishing blow missing`。逐键缺口查 `p15archive10/verified/*-checked.csv` 的 missingState、missingFrame、missingBoth，首录查 `p15qa10/proof/New10-checked.csv`。先核实键，再读缺刻、重复槽和尾部记录。相同来源的状态和画面不能叠加为覆盖率。
- [sync22](./milestones/combat22/sync22.py) 需 NumPy、SciPy 和 FFmpeg，依次传原始采集目录、组名、计划目录、FFmpeg 路径、含原始 OGG 的 sounds 目录和独立输出目录。输入含组名文本、`milestones/<组名>/run.log`、各场原始 MP4 和 `goals_<组名>.wav`，输出整场、锚点和同步表。W/qa/old 与 W/qa/new 留存原件。声画对时按采集槽号，离线复演按战斗刻，演出模式另用 FilmPlan。
