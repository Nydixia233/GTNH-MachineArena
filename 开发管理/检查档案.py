"""只读核对机斗 2.1.0 的原文、验收项、关联问题和证据。仅依赖 Python 标准库。"""

import argparse
import subprocess
import csv
import hashlib
import json
import re
import sys
from collections import Counter, defaultdict
from functools import lru_cache
from pathlib import Path

DOC = Path(__file__).resolve().parent
ROOT = DOC.parent
REF = ROOT / "参考资料"
RELEASE = ROOT / "交付"
LOCAL = Path("E:/Minecraft Mod/GTNH-MachineArena-Local")
INSTANCE = LOCAL / "machine-arena-293"
QA = INSTANCE / "milestones"
TOOLS = ROOT / "开发工具"
ORIGINAL = REF / "战斗设计/2.0原始评审.md"
PROCEDURE = REF / "战斗设计/长期开发管理方案原文.md"
SOUND = REF / "音效参考/README.md"
GOALS = DOC / "00-原始设计目标.md"
STANDARD = DOC / "01-验收标准.md"
PROGRESS = DOC / "02-当前开发进度.md"
ISSUES = DOC / "03-问题与未完成项.md"
REFACTOR = DOC / "14-全面纠偏与架构重构.md"
REVIEW = DOC / "05-自我评审记录.md"
CROSSWALK = DOC / "06-原文逐句核对.md"
EVIDENCE = DOC / "07-证据索引.md"
MANIFEST = DOC / "迁移交付.sha256"
DATA = REF / "复盘数据/2.1.0"
LINK = re.compile(r"\]\(<?([^<>\n)]+)>?\)")
MACHINES = "HAM CUT CEN ARC CRY MIX WIR LAS".split()
SOUNDS = "hammer blade disc arc frost vortex wire laser".split()
STATES = "未开始 开发中 已实现 已测试 待审片 未达标 已验收 用户确认".split()
BASE = "217a537d44756776c60e4371fefa346f85a09b32"


def require(condition, message):
    if not condition:
        raise ValueError(message)


def same_items(where, actual, expected):
    actual, expected = set(actual), set(expected)
    missing = expected - actual
    extra = actual - expected
    require(not missing and not extra, f"{where} 缺少 {sorted(missing)}，多出 {sorted(extra)}")


def digest(path):
    checksum = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            checksum.update(chunk)
    return checksum.hexdigest()


def verify(path, expected):
    require(digest(path) == expected, f"{path} 的 SHA-256 与归档记录不符")


@lru_cache(maxsize=None)
def lines(path):
    return path.read_text(encoding="utf-8-sig").splitlines()


def table(path, heading):
    """只解析约定的 Markdown 表，返回首列、文件行号和余下各列。"""
    width = 0
    for number, line in enumerate(lines(path), 1):
        if not line.startswith("|"):
            width = 0
            continue
        cells = [field.strip() for field in line[1:-1].split("|")]
        if cells[0] == heading:
            width = len(cells)
            continue
        if not width or cells[0].startswith("---"):
            continue
        at = f"{path.name}:{number}"
        require(line.endswith("|") and len(cells) == width, f"{at} 表格列数异常")
        require(all(cell not in ("", "-", "—", "待填", "待补", "TODO") for cell in cells),
                f"{at} 存在空项或占位符")
        yield cells[0], at, cells[1:]


def indexed(path, heading):
    result = {}
    for key, at, fields in table(path, heading):
        require(key not in result, f"{at} 重复的 {key}")
        result[key] = (at, *fields)
    require(result, f"{path.name} 缺少 {heading} 表")
    return result


def expand(entry, at):
    result = []
    for word in entry.split():
        if ".." not in word:
            result.append(word)
            continue
        match = re.fullmatch(r"([A-Z-]+-)(\d\d)\.\.(\d\d)", word)
        require(match and match[2] < match[3], f"{at} 无效编号范围 {word}")
        result.extend(f"{match[1]}{n:02}" for n in range(int(match[2]), int(match[3]) + 1))
    require(len(result) == len(set(result)), f"{at} 编号重复 {entry}")
    return result


def sequence(stem, count):
    return [f"{stem}-{n:02}" for n in range(1, count + 1)]


def standards():
    goals = indexed(STANDARD, "编号")
    for number, line in enumerate(lines(STANDARD), 1):
        match = re.match(r"^- \*\*([A-Z-]+-\d+)\*\* (.+)", line)
        if match:
            key, body = match.groups()
            require(key not in goals, f"{STANDARD.name}:{number} 重复的 {key}")
            goals[key] = (f"{STANDARD.name}:{number}", body)
    expected = [f"AI-{name}-01" for name in MACHINES[:-1] + ["ALL"]]
    expected += sequence("AI-LAS", 7) + sequence("EVA", 2)
    expected += [f"{name}-01" for name in "DEF DST CAM BAL TIME SND BODY HIT HP FX STR REG OBS".split()]
    same_items(STANDARD.name, goals, expected)
    for source in lines(PROCEDURE)[68:75]:
        key, title = source.split("|")[1:3]
        at, actual, _ = goals[key.strip()]
        require(actual == title.strip(), f"{at} 与长期方案的 {key} 定义不符")
    for key, actions in {
        "AI-MIX-01": ("绕过冰面", "从侧面接近", "进吸附范围后开涡旋"),
        "AI-WIR-01": ("布网后主动换到网另一侧", "引诱对手"),
    }.items():
        at, target, _ = goals[key]
        require(all(action in target for action in actions), f"{at} {key} 缺少原场景的必要动作")
    return goals


def detail_groups():
    # 与逐句索引分开维护，避免同时删掉索引和结果后漏报。
    counts = {
        "SCOPE": 3, "THR": 7, "HAZ": 6, "RISK": 6, "ARM": 5,
        "CASE-H": 6, "CASE-C": 5, "CASE-I": 5, "CASE-D": 5,
        "SPACE": 6, "VIEW": 4, "STYLE": 2, "BALANCE": 3, "LENGTH": 2,
        "MODEL": 2, "RULE": 6, "SAMPLE": 4, "DRIVE": 1, "REACT": 8,
        "WEAR": 12, "BREAK": 4, "ART": 6, "MIX": 11,
    }
    for stem, count in counts.items():
        yield from sequence(stem, count)
    for name in MACHINES:
        for stem in ("TACT", "MOVE", "ATK", "GUARD", "BODY"):
            yield f"{stem}-{name}"
        yield from sequence(f"FX-{name}", 4 if name == "HAM" else 3)
        yield from sequence(f"SND-{name}", 4)


def load_details():
    details = {}
    for path in sorted((DOC / "细项").glob("*.md")):
        for key, at, fields in table(path, "细项"):
            require(key not in details, f"{at} 细项重复 {key}")
            require(len(fields) == 7, f"{at} {key} 缺少细项列")
            details[key] = (at, *fields)
    same_items("七份细项", details, detail_groups())
    return details


def check_original(goals, details):
    verify(ORIGINAL, "1598867138f45a3c7edbefea30e701367a140e436aa9a0c15d299d635c5e6fc9")
    verify(PROCEDURE, "775d5a785a264822442d4c4e9711a1e1a2597e7fb10d52fe9e5ebe677b067f46")
    raw = lines(ORIGINAL)
    body = [str(n) for n, text in enumerate(raw, 1)
            if text and not text.startswith(("#", "---", "|---"))
            and (n == len(raw) or not raw[n].startswith("|---"))]
    entries = indexed(CROSSWALK, "原文行")
    same_items(CROSSWALK.name, entries, body)
    require(list(entries) == body, f"{CROSSWALK.name} 原文行号顺序异常")
    quotes = [line for line in lines(GOALS) if line.startswith("> ")]
    quote_hash = hashlib.sha256("\n".join(quotes).encode()).hexdigest()
    require(quote_hash == "51ad70309300f5b149c5c449d8b8bf5f817701a11fd5f6d6650141e521eed5f1",
            f"{GOALS.name} 11 条直接引语与原始记录不符")
    user = indexed(CROSSWALK, "00 原话")
    same_items("用户原话映射", user, [quote[2:] for quote in quotes])
    supplements = indexed(CROSSWALK, "补充依据")
    require(len(supplements) == 3, "遗漏概念图、2.1 设计档案或长期方案")
    known = set(goals) | set(details)
    referenced = set()
    for group in (entries, user, supplements):
        for at, *fields in group.values():
            for key in expand(fields[-1], at):
                require(key in known, f"{at} 目标指向未知编号 {key}")
                referenced.add(key)
    same_items("原文及补充依据的验收覆盖", referenced, known)

    def check_line(number, keys):
        at, _, ids = entries[str(number)]
        actual = expand(ids, at)
        require([key for key in actual if key in keys] == keys,
                f"{at} 原文第 {number} 行应按顺序关联 {' '.join(keys)}")

    for start, kind in ((32, "FX"), (95, "SND")):
        for number, name in enumerate(MACHINES, start):
            words = raw[number - 1].split("|")[-2].strip().split("、")
            keys = sequence(f"{kind}-{name}", len(words))
            check_line(number, keys)
            for key, word in zip(keys, words):
                at, _, criterion, *_ = details[key]
                require(criterion.startswith(word + "。"), f"{at} {key} 逐词核对失败，原文为 {word}")
    for number, name in enumerate("HAM CUT MIX CRY CEN ARC WIR LAS".split(), 193):
        check_line(number, [f"{stem}-{name}" for stem in ("TACT", "MOVE", "ATK", "GUARD")])
    for number, key in enumerate(sequence("THR", 7), 270):
        check_line(number, [key])
        at, _, criterion, *_ = details[key]
        require(criterion.startswith(raw[number - 1].split(". ", 1)[1]), f"{at} {key} 威胁问题被改写")
    for number, scene in zip((208, 212, 216, 220), "HCID"):
        original = raw[number - 1]
        require(any(original in line for line in lines(GOALS)), f"00 缺原文第 {number} 行的完整场景")
        parts = re.split("[，。]", original.rstrip("。"))
        if scene == "C":
            parts.insert(2, "同轮第二雷也避开")
        keys = sequence(f"CASE-{scene}", len(parts))
        check_line(number, keys)
        for key, part in zip(keys, parts):
            at, _, criterion, *_ = details[key]
            require(criterion.startswith(part), f"{at} {key} 缺少原动作 {part}")
    check_line(57, sequence("REACT", 5)[1:])
    for number, indexes in enumerate(((1,), (2, 3), (4, 5, 6), (7, 8), (9, 10, 11)), 65):
        check_line(number, [f"WEAR-{n:02}" for n in indexes])
    check_line(104, ["MIX-03", "MIX-04", "MIX-05"])
    require("压低周围的普攻声" in details["MIX-03"][2], "MIX-03 应在大招蓄力时压低普攻")
    print(f"原文 {len(body)} 行、直接引语 {len(user)} 条，八机四维、七问、四场 21 步、25 项特效和 32 项音色已对应。")


def current_handoff():
    top = lines(PROGRESS)[:12]

    def field(name):
        values = [line[len(name):].strip() for line in top if line.startswith(name)]
        require(len(values) == 1 and values[0] not in ("", "待填", "TODO"), f"02 页首需唯一的{name}")
        return values[0]

    scope = field("用户授权")
    node = field("**当前节点**")
    field("**停点**")
    require(node.startswith(("快速试验", "正常开发", "正式验收", "只读")), "02 缺本轮档位")
    index = (DOC / "11-方案与长对话索引.md").read_text(encoding="utf-8")
    links = LINK.findall(scope)
    require(links and links[0].startswith("../参考资料/对话原文/") and links[0] in index,
            "02 授权应关联 11 中的原文")
    quote = re.search("原话“(.+?)”。", scope)
    require(quote and quote[1] in (DOC / links[0]).read_text(encoding="utf-8"), "02 最新要求与原文不符")
    build = (ROOT / "build.gradle.kts").read_text(encoding="utf-8")
    version = re.search(r'^version = "([^"]+)"', build, re.M)
    selected = LINK.findall(field("**版本**"))
    require(version and len(selected) == 2, "02 需主线与当前交审清单")
    candidate, preview = [(DOC / item).resolve() for item in selected]
    require(candidate == RELEASE / version[1] / "SHA256SUMS.txt" and candidate.is_file(),
            "02 构建版本与主线清单不一致")
    require(preview in RELEASE.glob("*/preview.json"), "02 缺交审源码与实机清单")
    number = preview.parent.name.split("-预览")[-1]
    require(f"[交审预览 {number}]" in field("**版本**") and f"[主线 {version[1]}]" in field("**版本**"),
            "02 版本标签与清单路径不一致")
    require(all(found == number for line in (top[2], node) for found in re.findall(r"预览 (\d+) 已交审", line)),
            "02 标题与当前交审版不符")
    require(any("GTNH-MachineArena-" + version[1] + ".jar" == row[66:] for row in lines(candidate)),
            "候选清单未登记当前安装包")
    return preview


def current_issues(goals):
    # 原始表保留交接时的统计。新版同编号覆盖当前状态，也可追加新编号。
    status = {label.split()[0]: label.split()[1] for label, _, _ in table(ISSUES, "编号与状态")}
    rows = indexed(ISSUES, "跟踪号")
    # 007 同号覆盖了历史状态，单比对问题总数无法发现它被删。
    missing = {"007", "027", "028"} - rows.keys()
    require(not missing, f"03 缺纠偏启动时已有的跟踪行 {sorted(missing)}")
    for number, (at, state, target, problem, evidence) in rows.items():
        require(re.fullmatch(r"\d{3,}", number) and int(number) > 0, f"{at} 编号格式错误")
        require(state in {"未达标", "未开始", "开发中", "待复验", "待审片", "已关闭", "重新打开"},
                f"{at} 无效状态")
        require(target in goals and problem, f"{at} 缺验收目标或现象")
        links = LINK.findall(evidence)
        require(links, f"{at} 需关联实测记录")
        for ref in links:
            path = (DOC / ref).resolve()
            require(path.is_relative_to(ROOT) and path.is_file(), f"{at} 证据不存在 {ref}")
        if state == "已关闭":
            require(len(links) == 1, f"{at} 关闭需关联一份复验记录")
            proof = (DOC / links[0]).read_text(encoding="utf-8")
            require(f"## 关闭 {number} " in proof, f"{at} 缺本问题关闭段")
            section = proof.split(f"## 关闭 {number} ", 1)[1].split("\n## ", 1)[0]
            for key in ("复现版本", "同种子对照", "未筛选样本", "反例", "用户意见"):
                value = re.search(rf"^{key}　(.+)$", section, re.M)
                require(value and value[1].strip() not in ("", "待填", "待补", "TODO", "待确认", "—"),
                        f"{at} 关闭缺{key}")
                if key in ("同种子对照", "未筛选样本"):
                    refs = LINK.findall(value[1])
                    require(refs and all((path.parent / ref).resolve().is_relative_to(ROOT)
                                         and (path.parent / ref).is_file() for ref in refs), f"{at} 缺{key}文件")
        status[number] = state
    plan = indexed(REFACTOR, "纠偏问题")
    same_items("纠偏清单与当前问题", plan, status)
    original = indexed(ISSUES, "问题")
    for number, (at, stage, target, _) in plan.items():
        require(stage in {"2", "3", "4", "5"}, f"{at} 复验阶段无效")
        allowed = set(expand(original[number][1], at)) if number in original else set()
        if number in rows:
            allowed.add(rows[number][2])
        require(target in allowed, f"{at} 问题 {number} 未关联验收项 {target}")
    print(f"当前问题 {len(status)} 项，已关闭 {list(status.values()).count('已关闭')} 项，纠偏清单逐项匹配。")


@lru_cache(maxsize=None)
def capture_settings(log):
    pairs, cameras = {}, {}
    with log.open(encoding="utf-8", errors="replace") as stream:
        for line in stream:
            if "[ArenaQA] pair22 " in line:
                parts = line.split("pair22 ", 1)[1].split()
                pairs[parts[0]] = parts[4:8]
            elif "[ArenaQA] view22 " in line:
                parts = line.split("view22 ", 1)[1].split()
                cameras.setdefault(parts[0], set()).add(parts[2])
    return pairs, cameras


def check_previews(selected, local):
    manifests = sorted(RELEASE.glob("*/preview.json"))
    require(selected in manifests, "当前交审版本缺失")
    for folder in RELEASE.glob("*-预览*/SHA256SUMS.txt"):
        require(folder.with_name("preview.json") in manifests, f"{folder} 缺交审登记")
    for path in manifests:
        info = json.loads(path.read_text(encoding="utf-8"))
        version = info["version"]
        number = version.split(".")[-1]
        require(path.parent.name == version.replace("-preview.", "-预览") and number.isdigit(), f"{path} 版本不符")
        require(info["jar"] == f"GTNH-MachineArena-{version}.jar"
                and re.fullmatch("[0-9a-f]{64}", info["sha256"])
                and re.fullmatch("[0-9a-f]{40}", info["commit"]), f"{path} 缺有效提交或安装包")
        require(any((REF / "对话原文").glob(f"*-{info['review']}-*.md")), f"{path} 缺交审原文")
        if (ROOT / ".git").exists():
            args = ["git", "-C", str(ROOT), "show", info["commit"] + ":build.gradle.kts"]
            build = subprocess.run(args, capture_output=True, encoding="utf-8")
            require(build.returncode == 0 and f'version = "{version}"' in build.stdout.splitlines(),
                    f"{version} 源码不可恢复，先取回 preview/combat22 及完整历史")
        videos = [line[66:] for line in lines(path.parent / "SHA256SUMS.txt") if line.endswith(".mp4")]
        excerpts = list(info.get("excerpts", []))
        if "excerpt" in info:
            excerpts.append(info["excerpt"])
        clip_manifest = path.parent / "片段/SHA256SUMS.txt"
        if excerpts or clip_manifest.is_file():
            expected = sorted((item["video"], item["sha256"]) for item in excerpts)
            recorded = sorted(("片段/" + row[66:], row[:64]) for row in lines(clip_manifest))
            require(expected == recorded and len({name for name, _ in expected}) == len(expected),
                    f"{version} 短片清单与交审记录不符")
        cases = info["cases"]
        require(cases and sorted(videos) == sorted(case["video"] for case in cases), f"{version} 录像映射缺失")
        require(info["environment"] and info["camera"] and info["rules"], f"{version} 缺实机环境")
        require(len({case["case"] for case in cases}) == len(cases), f"{version} 有重复场次")
        folder = QA / "combat22" / f"p{number}"
        hashes = {line[66:]: line[:64] for line in lines(path.parent / "SHA256SUMS.txt")}
        for case in cases:
            require(hashes[case["video"]] == case["export_sha256"], f"{version} 采集与交付文件错配")
            batch, name = case["batch"], case["case"]
            if "command" in case or "trial" in case:
                trial = case.get("trial")
                require(trial in (None, "B", "D"), f"{version} 无效驾驶模式")
                mode = trial.lower() + " " if trial else ""
                command = f"/dq rework {mode}{case['gold']} {case['blue']} {case['seed']}"
                require(case.get("command") == command, f"{version} 回放命令与试验驾驶不符")
                if local:
                    script = lines(folder / "qa" / (batch + ".script"))
                    capture_start = next(i for i, line in enumerate(script) if line.endswith(" record22 " + name))
                    sent = next(line.split(" ", 1)[1] for line in script[capture_start+1:] if " /dq " in line)
                    require(sent == command, f"{version} 回放入口与实机脚本不同")
            require(batch.isalnum() and name.isalnum() and case["frames"] > 0
                    and re.fullmatch("[0-9a-f]{64}", case["plan_sha256"]), f"{version} 无效实机批次")
            if local:
                capture = folder / "qa/milestones" / batch
                verify(capture / info["jar"], info["sha256"])
                verify(folder / "media" / f"{name}.mp4", case["export_sha256"])
                pairs, cameras = capture_settings(capture / "run.log")
                expected = [case["gold"], case["blue"], info["rules"], str(case["seed"])]
                require(pairs.get(name) == expected and cameras.get(name) == {info["camera"]},
                        f"{version} {name} 机型、规则、种子或镜头与采集不符")
                verify(folder / "plans" / f"{name}.txt", case["plan_sha256"])
                rows = csv.DictReader(lines(folder / "media" / f"{batch}-sync.csv"))
                match = [r for r in rows if r["name"] == name]
                require(len(match) == 1 and all(match[0][key] == str(case[key])
                        for key in ("seed", "gold", "blue", "mode", "frames")), f"{version} {name} 实录错配")
    print(f"预览清单 {len(manifests)} 份，交审 {selected.parent.name}。")


def check_handoff():
    current = lines(PROGRESS)
    history = DOC / "历史节点-2.1.0至预览27.md"
    verify(history, "2f5cd165279e035cb52c3eb3f705b39d548aef45eee3d8dae83935d004b68ecc")
    archived = lines(history)
    require(any(BASE in line for line in archived), "02 缺少完整回退提交")
    require(any("这一阶段只涉及开发管理，保留2.1.0作为完整的回退基线。" in line for line in archived),
            "02 缺少本次用户授权边界")
    tasks = indexed(history, "工作内容")
    same_items("02 本轮要求", tasks, ["原始目标", "战斗 AI", "智能闪避", "视觉效果", "声音设计",
                                      "战斗场景", "问题清单", "参考资料", "自我评审", "防遗漏检查"])
    require(lines(ROOT / "AGENTS.md")[2:12] == [line[2:] for line in lines(PROCEDURE)[312:322]],
            "AGENTS.md 的十条长期原则与原方案不符")
    for line in lines(PROCEDURE)[163:169]:
        number, question = line.split(". ", 1)
        prompt = f"{number}. **{question}** "
        answers = [item[len(prompt):].strip() for item in current if item.startswith(prompt)]
        require(len(answers) == 1 and answers[0], f"02 恢复六问缺答或重复 {question}")
    require(any("30 个总项、216 个细项、26 个开放问题" in line for line in archived), "02 交接数量与档案不符")


def check_results(goals, details):
    issues = {}
    for label, at, (priority, description, close) in table(ISSUES, "编号与状态"):
        number, status = label.split()
        require(re.fullmatch(r"\d{3}", number) and number not in issues, f"{at} 问题编号错误或重复")
        require(priority in ("P0", "P1", "P2") and status in ("未达标", "待审片", "未开始", "待复验"),
                f"{at} 问题状态或优先级有误")
        issues[number] = (at, priority, close)
    same_items(ISSUES.name, issues, [f"{n:03}" for n in range(1, 27)])
    for line in lines(PROCEDURE)[125:134]:
        number, _, priority, _ = line.strip("|").split("|")
        require(issues[number.strip()][1] == priority.strip(), f"原始优先级变动 {number}")

    results = indexed(REVIEW, "编号")
    same_items("总项与自评", results, goals)
    for key, action in {"AI-MIX-01": "主动绕冰", "AI-WIR-01": "主动换侧"}.items():
        require(action in results[key][2], f"05 的 {key} 缺原始战术目标 {action}")
    cases = list(table(REVIEW, "实录与种子"))
    require(len(cases) == 4, "05 缺少四组实录的反例")
    for (_, at, (observed, needed)), action in zip(cases, ("主动转向", "根据绕行", "硬穿单列承伤", "离网再触只作补充")):
        require(action in needed, f"{at} 实录复验条件缺少 {action}")
    by_issue = defaultdict(set)
    by_goal = defaultdict(set)
    for key, (at, parent, criterion, current, refs, gap, state, numbers) in details.items():
        require(parent in goals, f"{at} {key} 未定义总项 {parent}")
        require(state in STATES, f"{at} 无效结论 {state}")
        require(len({criterion, current, gap}) == 3, f"{at} 判据、实现和反例重复")
        require(len(set(refs.split())) == len(refs.split()), f"{at} 重复证据")
        if state == "未达标":
            require(results[parent][1] == state, f"{at} {key} 未达标，{parent} 汇总遗漏")
        for number in numbers.split():
            require(number in issues and key not in by_issue[number], f"{at} 问题 {number} 失效或重复")
            by_issue[number].add(key)
            by_goal[parent].add(number)
    same_items("有细项的总项", by_goal, goals)
    same_items("有细项的问题", by_issue, issues)

    reverse = indexed(ISSUES, "问题")
    same_items("问题反查表", reverse, issues)
    for key, (at, state, reason, numbers) in results.items():
        require(state in STATES, f"{at} 无效结论 {state}")
        require(numbers.split()[0].split("、") == sorted(by_goal[key]), f"{at} {key} 所列问题与细项不符")
    for number, (at, parents, children) in reverse.items():
        expected = {key for key in goals if number in by_goal[key]}
        same_items(f"{at} {number} 总项反查", expand(parents, at), expected)
        same_items(f"{at} {number} 细项反查", expand(children, at), by_issue[number])
        mentioned = set(re.findall(r"[A-Z]+(?:-[A-Z]+)?-\d\d", issues[number][2]))
        require(mentioned <= expected, f"{issues[number][0]} 关闭条件与总项反查不符")

    counts = indexed(REVIEW, "范围")
    for name, items, column in (("总项", results, 1), ("细项", details, -2)):
        actual = Counter(row[column] for row in items.values())
        at, *values = counts[name]
        require([int(v) for v in values] == [actual[s] for s in STATES] + [len(items)], f"{at} 统计不符 {actual}")
        require(not actual["用户确认"], f"{name} 缺 2.1.0 单项用户确认原话")
        accepted = {key for key, row in items.items() if row[column] == "已验收"}
        expected = {"TIME-01", "STR-01"} if name == "总项" else {"LENGTH-01", "LENGTH-02", "MODEL-01"}
        same_items(f"2.1.0 {name}验收范围", accepted, expected)
    print(f"总项 {len(goals)}，细项 {len(details)}，历史开放问题 {len(issues)}，"
          f"总项关联 {sum(map(len, by_goal.values()))}，细项关联 {sum(map(len, by_issue.values()))}。")


def check_sounds(baseline):
    assets = baseline / "src/main/resources/assets/machinearena"
    events = json.loads((assets / "sounds.json").read_text(encoding="utf-8"))
    samples = {key: [assets / "sounds" / (name + ".ogg") for name in item["sounds"]]
               for key, item in events.items()}
    files = {p for paths in samples.values() for p in paths}
    require(len(samples) == 64 and len(files) == 92, "2.1.0 音效事件或采样总数发生变化")
    same_items("sounds.json 与音源目录", files, (assets / "sounds").glob("*.ogg"))

    def sample_path(name):
        linked = (SOUND.parent / name).resolve()
        return baseline / linked.relative_to(ROOT)

    special = {"blade": ["blade.engage", "blade.fire"], "disc": ["disc.fire", "disc.recall"]}
    mapped = set()
    for prefix, at, (title, *cells) in table(SOUND, "前缀"):
        if len(cells) != 6:
            continue  # 后面的量测表只有毫秒和能量列
        require(prefix in SOUNDS and prefix not in mapped, f"{at} 机型重复或无效 {prefix}")
        mapped.add(prefix)
        words = lines(ORIGINAL)[94 + SOUNDS.index(prefix)].split("|")[-2].strip()
        require(words in title, f"{at} 音色目标与原评审不符")
        charge = "focus" if prefix == "laser" else "charge"
        groups = [[f"{prefix}.{suffix}"] for suffix in ("drive", "move", "hit", charge, "impact")]
        groups.append(special.get(prefix, []))
        for cell, keys in zip(cells, groups):
            linked = [sample_path(name) for name in LINK.findall(cell)]
            expected = [path for key in keys for path in samples[key]]
            require(linked == expected, f"{at} {prefix} {keys} 采样链接与事件定义不符")
    same_items("音效参考机型", mapped, SOUNDS)
    active = {key for key in samples if not key.endswith(".fire") and key != "laser.charge"}
    active.update(("blade.fire", "disc.fire"))
    linked = [sample_path(name) for name in LINK.findall(SOUND.read_text(encoding="utf-8"))
              if name.endswith(".ogg")]
    required = [path for key in active for path in samples[key]]
    require(Counter(linked) == Counter(required), f"{SOUND.name} 重制事件采样缺失、错用或重复")
    print(f"音效 {len(samples)} 个事件、{len(files)} 个 OGG，重制引用 {len(required)} 个采样。")
    return active


def check_machine_refs(key, at, refs):
    kind, name, *_ = key.split("-")
    if kind not in ("FX", "SND", "BODY") or name not in MACHINES:
        return
    scenes = {"HAM": "H", "LAS": "H", "CUT": "C", "ARC": "C",
              "CRY": "I", "MIX": "I", "WIR": "D", "CEN": "D"}
    words = refs.split()
    same_items(f"{at} {key} 原片", set(words) & set("HCID"), [scenes[name]])
    if kind == "SND":
        expected = SOUNDS[MACHINES.index(name)]
        prefixes = {word.split(".")[0] for word in words if "." in word and not word.startswith("case.")}
        same_items(f"{at} {key} 音效机型", prefixes, [expected])


def check_evidence(details, events, local, baseline):
    paths = {}
    clips = {row["源录制"][-1]: row["对局"] for row in csv.DictReader(lines(RELEASE / "2.1.0/实机对照.csv"))}
    for key, at, (link, scope, description) in table(EVIDENCE, "证据代号"):
        require(key not in paths and scope in ("仓库", "本机"), f"{at} 重复代号或无效位置 {key}")
        href, = LINK.findall(link)
        path = (DOC / href).resolve()
        require(path.is_relative_to(ROOT) and path.name == link.split("]")[0].lstrip("["), f"{at} 证据错链")
        if path.suffix == ".java":
            require(path.stem == key, f"{at} {key} 源码文件名错误")
            if path.is_relative_to(ROOT / "src"):
                path = baseline / path.relative_to(ROOT)
        require((key in ("H", "C", "I", "D")) == (scope == "本机"), f"{at} 本机证据标记错误")
        if scope == "本机":
            require(path == RELEASE / "2.1.0" / (clips[key] + ".mp4"), f"{at} {key} 录像场次不符")
        if scope == "仓库" or local:
            require(path.is_file() and path.stat().st_size, f"{at} 证据不可用 {path}")
        paths[key] = path
    require(len(paths) == 75, "07 证据登记应为 71 个仓库文件和 4 段本机原片")
    count = 0
    for key, (at, _, _, _, refs, *_) in details.items():
        check_machine_refs(key, at, refs)
        repository_ref = False
        for ref in refs.split():
            count += 1
            if ref in events:
                repository_ref = True
                continue
            code, _, span = ref.partition(":")
            require(code in paths, f"{at} {key} 未登记的证据 {ref}")
            path = paths[code]
            repository_ref |= path.suffix != ".mp4"
            if ":" in ref:
                require(path.suffix in (".md", ".csv", ".txt", ".java") and re.fullmatch(r"\d+(-\d+)?", span),
                        f"{at} 无效行号 {ref}")
                bounds = [int(n) for n in span.split("-")]
                require(1 <= bounds[0] <= bounds[-1] <= len(lines(path)), f"{at} {key} 引用越界 {ref}")
        require(repository_ref, f"{at} {key} 缺可随仓库恢复的证据")
    print(f"证据索引 {len(paths)} 个代号，已核对 {count} 处细项引用。")


def check_links(archives, local):
    documents = [ROOT / "AGENTS.md", TOOLS / "README.md", SOUND, *DOC.rglob("*.md")]
    for path in documents:
        for number, line in enumerate(lines(path), 1):
            for name in LINK.findall(line):
                at = f"{path.name}:{number}"
                if re.match("^[A-Za-z]:/", name):
                    if local:
                        require(Path(name).exists(), f"{at} 外部原件缺失 {name}")
                    continue
                target = (path.parent / name).resolve()
                require(target.is_relative_to(ROOT), f"{at} 相对链接越出仓库 {name}")
                if not local and target in archives:
                    continue
                require(target.exists(), f"{at} 失效链接 {name}")


def check_migration(local):
    # 原验收页在发布校验清单内，按原相对路径到新索引查找。
    migration = DOC / "迁移记录.md"
    index = {Path(href) for href in LINK.findall(migration.read_text(encoding="utf-8"))}
    prefix = "../../../../.local/machine-arena-293/"
    references = set()
    for page in RELEASE.glob("*/验收.md"):
        for href in LINK.findall(page.read_text(encoding="utf-8-sig")):
            if href.startswith(prefix):
                target = INSTANCE / href[len(prefix):]
                require(target in index, f"{page} 缺少迁移入口 {target}")
                references.add((page, target))
    require(len(references) == 16, "历史验收页迁移映射应有 16 处")
    sources = [p for p in TOOLS.rglob("*") if p.suffix in {".py", ".java", ".gradle", ".kts"}]
    current = TOOLS / "milestones/combat22"
    historical = [path for path in sources if not path.is_relative_to(current)
                  and not path.is_relative_to(TOOLS / "流程")]
    require(len(historical) == 16, "2.1.0 复测工具应有 16 个源文件")
    require(current / "DecisionAudit.java" in sources, "缺 2.2 决策采集工具")
    if not local:
        return

    verify(LOCAL / "archive/GTNH-MachineArena-0.4.1.bundle",
           "6672a89a1a85163e2538855fb346dd0009c7373a7d6f8b89c6c293e689a67ef5")
    for args, game in [("qa.args", "client"), ("lan/pilot/game.args", "lan/pilot/game"),
                       ("lan/watch/game.args", "lan/watch/game")]:
        values = [line.strip('"') for line in lines(INSTANCE / args)]
        folder = values.index("--gameDir") + 1
        require(Path(values[folder]) == INSTANCE / game, f"{args} 的游戏目录未切换")
        require((INSTANCE / game / "mods").is_dir(), f"{game} 缺少实例依赖")
    for name in ["client/saves/ArenaProbe/level.dat", "lan/server/game/arena-qa/level.dat",
                 "client/mods/ArenaProbe-0.4.0.jar", "netcheck/build/libs/ArenaMeter-1.jar",
                 "tools/ffmpeg-modern.exe"]:
        require((INSTANCE / name).is_file(), f"本机测试输入缺失 {name}")

    for path in sources:
        source = INSTANCE / path.relative_to(TOOLS)
        require(lines(source) == lines(path), f"本机工具与仓库版本不一致 {source}")
    print("0.4.1 归档、16 处历史入口、复测工具和隔离环境路径核对通过。")


def check_release(local, baseline):
    verify(MANIFEST, "edf58401fcd9f340b8835de7a74aa20936c6d184ac46730dc17397e98bcdfb40")
    archives = set()
    for row in lines(MANIFEST):
        checksum, name = row.split("  ", 1)
        path = RELEASE / name
        if path.suffix in (".mp4", ".png", ".jar", ".zip", ".wav"):
            archives.add(path)
            if not local:
                continue
        verify(path, checksum)
    require(len(lines(MANIFEST)) == 207 and len(archives) == 142, "交付清单数量异常")
    # 新交审媒体按各自清单登记。仓库模式允许缺本机媒体，完整模式重算内容。
    manifests = {RELEASE / "2.2.0-rc.10/SHA256SUMS.txt"}
    for preview in RELEASE.glob("*/preview.json"):
        manifests.add(preview.with_name("SHA256SUMS.txt"))
        clips = preview.parent / "片段/SHA256SUMS.txt"
        if clips.is_file():
            manifests.add(clips)
    manifests.update((DOC / link).resolve() for line in lines(PROGRESS) if line.startswith("**版本**")
                     for link in LINK.findall(line) if link.endswith("SHA256SUMS.txt"))
    for manifest in sorted(manifests):
        for row in lines(manifest):
            checksum, name = row.split("  ", 1)
            path = (manifest.parent / name).resolve()
            require(path.is_relative_to(manifest.parent) and re.fullmatch("[a-f0-9]{64}", checksum),
                    f"无效交付记录 {row}")
            if path.suffix.lower() in (".mp4", ".png", ".jar", ".zip", ".wav"):
                archives.add(path)
                if not local:
                    continue
            verify(path, checksum)
    check_links(archives, local)
    sources = [p for p in (baseline / "src").rglob("*") if p.is_file()]
    sources += [baseline / "build.gradle.kts", baseline / "settings.gradle.kts"]
    inventory = []
    for path in sorted(sources, key=Path.as_posix):
        relative = path.relative_to(baseline).as_posix()
        checksum = digest(path)
        inventory.append(f"{checksum}  {relative}\n")
        if local:
            verify(QA / "source-2.1.0" / relative, checksum)
    fingerprint = hashlib.sha256("".join(inventory).encode()).hexdigest()
    require(fingerprint == "88a41e072ce8e986ec1cb4a6b80f9645db26fe8f0f9f55e3d4ba1122e4f4fc20",
            f"源码、资源或构建配置与 {BASE} 不符。复核旧档时使用此次管理提交的归档。")
    print(f"2.1.0 基线 {baseline} 共 {len(sources)} 份，交付校验 {207 if local else 65}/207。")


def check_local_sources(shots, trials):
    movement = QA / "source-2.0.0-alpha.2/src/main/java/cn/aivideo/machinearena/Movement.java"
    verify(movement, "2a0c0fd9050526fa41431525588d11b50643fee79409bc8b19327e7016d5a307")
    require(any(movement.as_posix() in line for line in lines(EVIDENCE)), "07 缺少旧版 Movement 入口")
    for trial in trials:
        folder = QA / ("review200a2" if trial["出生位置"] == "固定" else "combat21")
        if trial["版本"] == "2.1.0":
            folder = RELEASE / "2.1.0"
        verify(folder / trial["来源"], trial["来源SHA256"])
    trace = QA / "combat21F3/run.log"
    verify(trace, "631b50078c8f2aebbfa1b442b2f82d7a411c797b76832572d7ea6d2435274b80")
    raw = trace.read_bytes().decode("gb18030", errors="replace").splitlines()
    for row in shots:
        number = int(row["日志行"])
        fields = raw[number - 1].split("[ArenaQA] ")[-1].split()
        require(fields[:2] == ["flight", "b21F3" + row["场"]], f"run.log:{number} 场次不符")
        values = fields[2:8] + [{"true": "1", "false": "0"}[fields[8]]] + fields[9:]
        archived = [float(value) for value in list(row.values())[3:]]
        require(list(map(float, values)) == archived, f"run.log:{number} 弹道字段不符")
    print("本机快照、场地来源及 108 条客户端弹道逐行核对通过。")


def check_history(local):
    plan = DATA / "whole21.txt"
    selected = DATA / "关键弹道.csv"
    arena = DATA / "场地实验口径.csv"
    verify(plan, "7c5cd91e8abed44f79642b65c3261547dac9e00ff4dc50ef9b9504ea70026225")
    verify(selected, "8dadff83569c084dda68247000d91b80f5a5880ec43202e7da484d11a023fc42")
    verify(arena, "401bd2ee55537bc50676b97f0311dc2e6da938efce193c79deb59f12221710ae")
    trials = list(csv.DictReader(lines(arena)))
    shots = list(csv.DictReader(lines(selected)))
    require([t["出生位置"] for t in trials] == ["固定"] * 5 + ["随限位"] * 3, "八档出生条件不符")
    require(len(shots) == 108, "弹道选段条数不符")
    verify(REF / "复盘数据/2.0.0-alpha.2/base1250.csv", trials[0]["来源SHA256"])
    for trial, name in zip(trials[5:], ("走位与防御", "加一格走位", "加两格走位")):
        verify(RELEASE / "2.1.0-alpha.2" / (name + ".csv"), trial["来源SHA256"])
    if local:
        check_local_sources(shots, trials)

    # 录制时一刻可能对应多个慢动作帧，只在计划表中记一次起手。
    scenes = {row["对局"]: row["源录制"][-1] for row in csv.DictReader(lines(RELEASE / "2.1.0/实机对照.csv"))}
    starts = set()
    for line in lines(plan):
        scene, *values = line.split()
        if scene in scenes.values():
            for side, tick in zip("金蓝", values[9:11]):
                if int(tick) >= 0:
                    starts.add((scene, side, int(tick)))
    pan = list(csv.DictReader(lines(RELEASE / "2.1.0/蓄力声像.csv")))
    matched = {(scenes[row["对局"]], row["来源"], int(row["战斗刻"])) for row in pan}
    require(len(starts) == 38 and len(matched) == 36 and starts - matched == {("H", "蓝", 1638), ("H", "蓝", 1928)},
            "蓄力声像覆盖与计划不符")
    print(f"历史场地 {len(trials)} 档，弹道 {len(shots)} 条，蓄力声像覆盖 {len(matched)}/{len(starts)}。")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--local", "--本机", action="store_true", help="同时核对本机交付、源码快照和外部 QA 原件")
    parser.add_argument("--baseline-dir", type=Path, default=QA / "combat22/base",
                        help="2.1.0 源码与构建配置的归档目录，默认核对本机独立基线。管理档案始终读取本仓")
    args = parser.parse_args()
    baseline = args.baseline_dir.resolve()
    require((baseline / "src").is_dir(), "请用 --baseline-dir 指向 2.1.0 源码归档，见 01")
    goals = standards()
    details = load_details()
    check_original(goals, details)
    check_results(goals, details)
    check_handoff()
    selected = current_handoff()
    current_issues(goals)
    check_previews(selected, args.local)
    events = check_sounds(baseline)
    check_evidence(details, events, args.local, baseline)
    check_history(args.local)
    check_migration(args.local)
    check_release(args.local, baseline)
    print("档案一致性检查通过。观感、因果和用户确认需按原件另行判断。")


if __name__ == "__main__":
    try:
        main()
    except (ValueError, OSError, KeyError, IndexError) as error:
        print(f"检查失败，{error}", file=sys.stderr)
        sys.exit(1)
