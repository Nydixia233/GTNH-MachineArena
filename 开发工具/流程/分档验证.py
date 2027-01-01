"""Build the selected project, run a bounded audit, and preserve evidence outside it."""
import argparse
import csv
import hashlib
import itertools
import json
import math
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import time

ROOT = Path(__file__).resolve().parents[2]
DEFAULT_MODS = ROOT.parent / "GTNH-MachineArena-Local/machine-arena-293/client/mods"
BUDGET = {"quick": 200, "normal": 3200, "formal": 80000}


def require(ok, message):
    if not ok:
        raise ValueError(message)


def gradle_path():
    root = Path.home() / ".gradle/wrapper/dists/gradle-9.4.0-bin"
    installed = list(root.glob("*/gradle-9.4.0/bin/gradle.bat"))
    return installed[0] if installed else shutil.which("gradle")


def validate(path, pairs, seeds):
    with path.open(encoding="utf-8", newline="") as stream:
        reader = csv.DictReader(stream)
        expected = ("left right games wins draws win_pct min_s median_s max_s avg_s_with_slow "
                    "hits basics skill_hits parts passives dodges wait_ticks outside overlap timeout "
                    "no_skill radial_ratio gap right_no_skill").split()
        require(reader.fieldnames == expected, "统计表缺列、重列或顺序错误")
        rows = list(reader)
    actual = [(row["left"], row["right"]) for row in rows]
    require(actual == pairs, "配对有缺失、错序或重复")
    issues = []
    for row in rows:
        name = f"{row['left']}/{row['right']}"
        require(None not in row and None not in row.values() and all(math.isfinite(float(v)) for key, v in row.items()
                                       if key not in ("left", "right")), f"{name} 数据损坏")
        games = int(row["games"])
        wins, draws = int(row["wins"]), int(row["draws"])
        require(games == seeds and min(wins, draws) >= 0 and wins + draws <= games, f"{name} 局数或胜负异常")
        require(abs(float(row["win_pct"]) - 100 * wins / games) < 0.006, f"{name} 胜率错误")
        low, med, high = (float(row[key]) for key in ("min_s", "median_s", "max_s"))
        require(0 < low <= med <= high, f"{name} 时长数据错误")
        if low <= 60 or high >= 150:
            issues.append(f"{name} 战斗时长 {low}～{high} 秒")
        for key in ("outside", "overlap", "timeout", "no_skill", "right_no_skill"):
            value = int(row[key])
            if value:
                issues.append(f"{name} {key}={value}")
    return issues


def audit(args, report):
    gradle = args.gradle or gradle_path()
    require(gradle and Path(gradle).is_file() and args.mods.is_dir(), "检查 --gradle 和 --mods 路径")
    project = args.project.resolve()
    build = (project / "build.gradle.kts").read_text(encoding="utf-8")
    version = re.search(r'^version = "([\w.-]+)"', build, re.M)
    require(version, "缺构建版本")
    tasks = ["reobfJar", "combatTestClasses"]
    if args.tier == "formal":
        tasks.insert(0, "check")
    report.update(trial=args.trial, version=version[1], tasks=tasks, rules=args.rules, first_seed=args.first)
    start = time.time()
    with (args.out / "build.log").open("wb") as log:
        subprocess.run([str(gradle), "--offline", "-PmodsDir=" + str(args.mods.resolve()), *tasks],
                       cwd=project, stdout=log, stderr=subprocess.STDOUT, check=True)
    jar = project / "build/libs" / f"GTNH-MachineArena-{version[1]}.jar"
    report.update(built_at=time.time(), jar=str(jar), jar_sha256=hashlib.sha256(jar.read_bytes()).hexdigest())
    report["build_seconds"] = round(report["built_at"] - start, 3)
    classes = [project / "build/classes/java" / name for name in ("main", "combatTest")]
    audit_class = "BalanceAudit"
    package = Path("cn/aivideo/machinearena")
    source = ROOT / "src/combatTest/java" / package / "BalanceAudit.java"
    target = project / "src/combatTest/java" / package / "BalanceAudit.java"
    # Volume previews have the full audit CLI and check the occupied blocks themselves.
    # Earlier previews need the matching harness compiled outside the project.
    geometry = project / "src/main/java" / package
    volume = (geometry / "MachineHull.java").is_file()
    contour = (geometry / "ContactPath.java").is_file()
    if not volume and (contour or source.read_bytes() != target.read_bytes()):
        extra = args.out / "audit-classes"
        extra.mkdir()
        sources = [source]
        if contour:
            sources.append(ROOT / "开发工具/milestones/combat22/ContourAudit.java")
            audit_class = "ContourAudit"
        subprocess.run(["javac", "-encoding", "UTF-8", "-cp", str(classes[0]), "-d", str(extra),
                        *map(str, sources)], check=True)
        classes.insert(0, extra)
    command = ["java", "-Xmx384m", "-XX:ActiveProcessorCount=5", "-cp", os.pathsep.join(map(str, classes)),
               "cn.aivideo.machinearena." + audit_class, args.rules]
    roster = subprocess.check_output([*command, "--roster"], encoding="utf-8").splitlines()
    require(roster and len(set(roster)) == len(roster), "机型表无效")
    selected = args.pair or []
    require(all(key in roster for key in selected), f"可选机型 {roster}")
    pairs = list(itertools.product(roster, repeat=2))
    if selected:
        pairs = list(dict.fromkeys([tuple(selected), tuple(reversed(selected))]))
    seeds = math.ceil(BUDGET[args.tier] / len(pairs))
    require(0 <= args.first <= 2**31 - seeds, "种子范围越界")
    report.update(pairs=len(pairs), seeds_per_pair=seeds, games=seeds * len(pairs))
    path = args.out / "balance.csv"
    with path.open("wb") as stream, (args.out / "simulation.log").open("wb") as errors:
        mode = {"b": ["BOUNCE"], "d": ["EXCHANGE"], "": []}[args.trial]
        subprocess.run([*command, str(seeds), str(args.first), *selected, *mode], cwd=project,
                       stdout=stream, stderr=errors, check=True)
    report.update(simulated_at=time.time(), ran=True)
    issues = validate(path, pairs, seeds)
    report.update(complete=True, anomalies=issues, passed=not issues)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("tier", choices=BUDGET)
    parser.add_argument("--out", type=Path, required=True, help="全新结果目录")
    parser.add_argument("--project", type=Path, default=ROOT)
    parser.add_argument("--gradle", type=Path)
    parser.add_argument("--mods", type=Path, default=os.getenv("GTNH_MODS") or DEFAULT_MODS)
    parser.add_argument("--trial", choices=["b", "d"], default="")
    parser.add_argument("--pair", nargs=2, metavar=("GOLD", "BLUE"))
    parser.add_argument("--rules", choices=["REWORK", "TACTICAL", "CLASSIC"], default="REWORK")
    parser.add_argument("--first", type=int, default=0)
    args = parser.parse_args()
    if args.trial and (not args.pair or args.rules != "REWORK"):
        parser.error("试验模式需要 REWORK 和指定配对")
    if args.tier == "formal" and args.pair:
        parser.error("正式验收必须覆盖全部配对")
    args.out = args.out.resolve()
    args.out.mkdir(parents=True, exist_ok=False)
    report = dict(tier=args.tier, started_at=time.time(), ran=False, complete=False, passed=False)
    try:
        audit(args, report)
    except (ValueError, KeyError, TypeError, OSError, subprocess.SubprocessError) as error:
        report["error"] = str(error)
    finally:
        report["finished_at"] = time.time()
        (args.out / "result.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(args.out, report.get("games"), "局", report.get("error") or report["passed"])
    for issue in report.get("anomalies", [])[:8]:
        print(issue)
    return 0 if report["passed"] else 1


if __name__ == "__main__":
    sys.exit(main())
