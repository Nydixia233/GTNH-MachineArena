# 10　Git 与版本管理

**本仓唯一日常推送目标**　`Nydixia233/GTNH-MachineArena`，私有库 ID `1518798524`。本机根目录 `E:/Minecraft Mod/GTNH-MachineArena`，工作分支 `main`，上游 `origin/main`。2026-12-31 用户指定每轮有效改动验证通过后提交并推送。这个授权限于该私有库。仓库公开、对外发版和视频投稿分别等待用户明确安排。

## 开始一轮或恢复上下文

1. 在项目根运行 `git rev-parse --show-toplevel`、`git status -sb`、`git log -3 --oneline`、`git diff --stat`、`git diff --cached --stat`。查明本轮开始前已有哪些改动、哪些已经暂存。先读 `AGENTS.md` 和 `开发管理/02-当前开发进度.md`。
2. 读取 `git remote get-url origin` 和 `git remote get-url --push origin`。核对两者均为 `https://github.com/Nydixia233/GTNH-MachineArena.git`，并核对仓库 ID，防止同名重建后误推。用 GitHub 插件或 `gh api repos/Nydixia233/GTNH-MachineArena --jq '[.id,.full_name,.visibility,.default_branch]'` 核实 `private` 和 `main`。只读接手可用 `git ls-remote origin refs/heads/main` 比对，不更新本地引用。
3. 开发轮先 `git fetch origin main`，用 `git rev-list --left-right --count HEAD...origin/main` 核对本地独有和远端独有的提交。只有远端领先且工作树、暂存区都干净时，执行 `git merge --ff-only origin/main`。本地领先先复核待推提交。两边分叉时先看 `git log --left-right --oneline HEAD...origin/main`，保留双方提交与工作，合并后重跑验证。遇到用户未决取舍时按具体冲突说明。
4. 在开始制作前明确目标、允许改动范围、验收编号或素材编号及停点。接手时查清上轮中断位置、未推送提交与本地独有原件。

## 预览恢复与交审

当前源码由 main 的构建版本确定。私有分支 `preview/combat22` 从 rc.10 源码提交 e931f96 分出，按交审顺序保存 19～22。每次交审把源码、测试和构建配置单独提交到试验分支，保留失败原件，推送到同一私有仓并核对 SHA。主线只登记交审清单、证据和用户决定，用户认可后再单独整合。普通中间参数用本机独立目录。

每版在交付目录登记 preview.json 与 SHA256SUMS.txt。前者给出完整提交、实际 JAR 哈希、游戏、规则、镜头、计划校验、批次与交审对话，后者给出媒体校验。以 22 为例，按 02 确认当前目录和依赖后，在仓库根执行以下 PowerShell 命令。目标目录须为新目录。

```powershell
$review = Get-Content -Raw -Encoding utf8 '交付/2.2.0-预览22/preview.json' | ConvertFrom-Json
git fetch origin preview/combat22
git worktree add --detach '../独立复验22' $review.commit
```

在独立目录执行 02 的构建方法，单独复建包用 reobfJar。原始实机包位于同级 GTNH-MachineArena-Local/machine-arena-293/milestones/combat22/p版本号/qa/milestones/批次/，按清单对 SHA-256。预览 22 采用 Contact22B。复建时额外比对包内文件名与解压内容，区分封装时间与代码差异。复验工作树另用独立 QA，开发入口与交审状态回主仓 02 查看。

## 提交与同步

按 [12 分档](./12-开发与验收分档.md) 决定本轮验证范围。用户一次任务内的参数变体、同场重试和中间取证归同一轮，隔离保存，汇总差异后提交一次。有可审结果先交链接，继续完成本轮同步。每轮有效改动仍单独验证、提交并推送。只有正式验收版本走下方标签流程。

- 每次取得实质进展就更新进度。记录关键决策、反例、可复查证据、待办和回退位置。按 [必读规则](../AGENTS.md) 即时保存每份方案与长对话，无论确认状态，更新 [11](./11-方案与长对话索引.md) 与 02。核对原文和状态，运行 `python -X utf8 -B 开发管理/检查对话.py`，按档案改动同步。普通短答无变更时直接回复。
- 按档位和影响范围选取档案检查、源码构建、固定种子换边回归与相应实机验收。管理文档变动使用档案检查与链接复核。未完成、验证失败或被打断的部分保留现场，记录缺口和下一条可执行动作。已独立验证的部分可以单独交付。
- 用 `git diff --check` 和实际差异复核自己的文件。对新增文件先检查内容、体积、来源与忽略范围。按具体路径 `git add -- <文件…>`，依次检查 `git diff --cached --stat`、`git diff --cached --check` 和 `git diff --cached`。碰到用户已暂存文件时隔离自己的提交范围，保留原暂存状态。共用文件先逐块核对。
- 使用中文说明提交，写清改变的行为或资料及原因。复核 `git log -1 --stat`。再次确认目标仓库和私有状态，推送前复核全部待推提交及其文件。用 `git push origin main`，按本仓完成的轮次同步。
- 比较 `git rev-parse HEAD`、`git ls-remote origin refs/heads/main` 与 GitHub 上 `main` 的完整 SHA，再看 `git status -sb`。回复列出结果、测试范围、提交短哈希、远端同步状态、剩余改动与下一步。进度页中用可复查的路径或前置提交定位当次工作，避免为补写自身哈希循环提交。

## 出现偏差时

GitHub 插件权限不足时可用同账号 GitHub CLI 和 Git 核验。仅复用已登录身份。推送超时先查远端 SHA，网络恢复后补推缺失提交。推送被拒绝先重新获取远端历史，查清并发改动再合并、验证。目标变成公开、账号或 ID 改变、凭据失效时保留本地已验证提交并报告待同步原因。禁用强推、覆盖已有标签、擅自改写历史、批量清理和 `git clean`。

保留既有版本、定稿、链接和用户未提交工作。检查硬链接和联接，必要的文件替换用同目录新文件原子替换。大媒体、游戏实例、凭据和本机配置留在本机。Git 只恢复实际跟踪的内容，离机复原须按索引另备原件。

## 本仓具体约定

- 历史回退基线 `217a537d44756776c60e4371fefa346f85a09b32`，私有附注标签 `internal/baseline-2.1.0`。用 `git rev-parse "internal/baseline-2.1.0^{commit}"` 核对。回看基线用独立检出，保留当前工作树。每个正式验收版本留独立目录、提交、校验值与唯一附注标签，逐个推送明确标签并核对解引用 SHA。
- 单机常规开发用 `main`。需要相互隔离的试验可用独立分支，整合前重跑回归。跨分支协作可用 PR。已有 26 个问题由 [03](./03-问题与未完成项.md) 统一管理。外部反馈有跟踪需要时再查重并按授权建 Issue，回填双方编号。
- [08](./08-长期开发路线图.md) 管开发目标，[09](./09-视频项目交接.md) 管交接。源码内构建所需音效和图集、档案和参考材料随私有历史保存。历史 JAR、实录、原声、依赖和隔离实例见 [迁移记录](./迁移记录.md)。按 [01](./01-验收标准.md) 核对 2.1.0 历史档案。新版工作树运行 `python -X utf8 -B 开发管理/检查档案.py --baseline-dir "<已校验的 2.1.0 源码目录>"`，本机全量检查另加 `--local`。
- 旧 0.4.1 公开仓库已由用户删除。新私有库的 `main` 从 2.1.0 迁入开始。独立附注标签 `internal/archive-0.4.1` 对应旧提交 `0cd0c8140d8d6da62adce7a21b8a33774dc80da0`。复查老版本时从标签或本机 bundle 独立检出，保留两条历史各自的根。用户满意并明确授权公开后，从已验收版本筛选允许分发的源码、资源、安装与构建说明，使用独立发行历史。私有评审、内部路径、参考资料、第三方资源与未经授权的内容留在私有工作区。公开发行和 Release 按当次指示执行。
