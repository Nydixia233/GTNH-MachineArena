"""Run a targeted validation, record one QA batch, then deliver only verified event windows."""
import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import time

FLOW = Path(__file__).resolve().parent
TOOLS = FLOW.parent / "milestones/combat22"
sys.path.insert(0, str(FLOW))
import 事件预览 as preview
import 清场检查 as cleanup
from 开发耗时 import pipeline_summary


def save(path, data):
    temporary = path.with_suffix(".tmp")
    temporary.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    os.replace(temporary, path)


def run(*command, **kwargs):
    subprocess.run([str(x) for x in command], check=True, **kwargs)


def simulation(area, out, args, trial):
    folder = out / ("gate-" + trial)
    command = [sys.executable, "-X", "utf8", "-B", FLOW / "分档验证.py", args.tier,
               "--project", area / "project", "--out", folder, "--pair", args.gold, args.blue,
               "--first", args.seed]
    if trial != "normal":
        command.extend(["--trial", trial])
    run(*command)
    result = json.loads((folder / "result.json").read_text(encoding="utf-8"))
    preview.require(result["passed"] and result["complete"], "模拟未通过")
    return result


def make_plan(area, out, args, trial, entry, jar):
    classes = out / "classes"
    if not classes.exists():
        classes.mkdir()
        sources = [TOOLS / (name + ".java") for name in ("DecisionAudit", "ContactEvents", "TrialAudit")]
        run("javac", "-encoding", "UTF-8", "-d", classes, "-cp", jar, *sources)
    command = ["java", "-cp", os.pathsep.join(map(str, (classes, jar)))]
    if trial == "normal":
        command.extend(["cn.aivideo.machinearena.DecisionAudit", args.gold, args.blue, args.seed, "frames", "REWORK"])
    else:
        mode = {"b": "BOUNCE", "d": "EXCHANGE"}[trial]
        command.extend(["cn.aivideo.machinearena.TrialAudit", args.gold, args.blue, args.seed, mode, "frames"])
    plan = area / "plans" / (entry + ".txt")
    plan.parent.mkdir(exist_ok=True)
    with plan.open("xb") as stream:
        run(*command, stdout=stream)
    return len(plan.read_text(encoding="ascii").splitlines())


def capture(area, out, args, batch, trials, jar):
    qa = area / "qa"
    script = ["1 mute", "1 clear", "1 limit 110", "1 size 1280 720", "1 scale 2", "1 hide 0",
              "2 third 0", "3 angle 0 20", "14 /weather clear 100000", "22 /time set 4500", "62 dump",
              "89 clear", "104 /dq rework film hammer laser 467", "142 clear", "162 sound",
              "177 record warm" + batch, "305 endvideo", "336 /dq stop", "379 clear"]
    now = 430
    names = {}
    for trial in trials:
        name = batch + trial.upper()
        names[trial] = name
        length = make_plan(area, out, args, trial, name, jar)
        mode = "" if trial == "normal" else trial + " "
        start = now + 50
        end = start + length + 52
        script.extend([f"{now} record22 {name}", f"{start} /dq rework {mode}{args.gold} {args.blue} {args.seed}",
                       f"{start+25} clear", f"{end} endvideo", f"{end+12} view", f"{end+20} clear"])
        now = end + 50
    script.append(f"{now+15} quit")
    with (qa / (batch + ".script")).open("x", encoding="utf-8") as file:
        file.write("\n".join(script) + "\n")
    with (qa / (batch + ".txt")).open("x", encoding="ascii") as file:
        for name in names.values():
            file.write(f"{name} {args.gold} {args.blue} {args.seed}\n")
    run(sys.executable, "-X", "utf8", "-B", area / "launch.py", batch, cwd=area)
    return names


def inspect(area, out, args, trial, batch, name, expected):
    project = area / "project"
    qa = area / "qa"
    info, rendered = preview.index_take(area, batch, name, out / name, qa / "tools/ffmpeg-modern.exe",
                                        qa, project / "build/libs", project / "src/main/resources/assets/machinearena/sounds",
                                        "" if trial == "normal" else trial)
    preview.require(info["sha256"] == expected, "实机与模拟产物不一致")
    preview.require(info["seed"] == args.seed and info["machines"] == [args.gold, args.blue],
                    "实机机型或种子有误")
    preview.require(info["residual_ms"] <= args.max_ms, "原声锚点残差超过配置值")
    if info["ko"] is not None:
        tail = cleanup.inspect(qa, info, qa / "tools/ffmpeg-modern.exe")
        info["cleanup"] = tail
        save(out / name / "cleanup.json", tail)
    if args.strict:
        preview.require(not info["missing"], "整局关键事件缺帧")
    return info, rendered


def select(info, frames, tick, args):
    if tick is None:
        events = [row for row in info["events"] if row["event"] == args.event]
        preview.require(len(events) >= args.nth, f"缺少第 {args.nth} 个 {args.event}")
        event = events[args.nth-1]
        tick, center = event["tick"], event["frame"]
    else:
        center = next((f for (t, _), f in frames.items() if t == tick), None)
    preview.require(center is not None, f"缺第 {tick} 刻画面")
    preview.require(not any(row["tick"] == tick for row in info["missing"]), f"第 {tick} 刻关键事件缺失")
    return tick, center


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("area", type=Path)
    parser.add_argument("tag")
    parser.add_argument("gold")
    parser.add_argument("blue")
    parser.add_argument("seed", type=int)
    parser.add_argument("--trial", choices=["normal", "b", "d"], default="normal")
    parser.add_argument("--against", choices=["normal", "b", "d"])
    parser.add_argument("--tier", choices=["quick", "normal"], default="quick")
    target = parser.add_mutually_exclusive_group()
    target.add_argument("--tick", type=int)
    target.add_argument("--event", choices=["contact", "hit", "ko", "ultimate", "dodge"], default="contact")
    parser.add_argument("--nth", type=int, default=1)
    parser.add_argument("--strict", action="store_true")
    parser.add_argument("--reuse", help="复验同版本旧批次，只补失败场次")
    parser.add_argument("--max-ms", type=float, default=45)
    parser.add_argument("--retries", type=int, choices=[0, 1, 2], default=1)
    args = parser.parse_args()
    if not re.fullmatch("[A-Za-z][A-Za-z0-9]{0,30}", args.tag) or args.nth < 1:
        parser.error("场号需字母开头且为英文数字，事件序号从 1 起")
    if args.trial == args.against:
        parser.error("对照需两种不同的走法")
    trials = [args.trial] + ([args.against] if args.against else [])
    area = args.area.resolve()
    out = area / "runs" / args.tag
    out.mkdir(parents=True, exist_ok=False)
    report = dict(start=time.time(), seed=args.seed, gold=args.gold, blue=args.blue, trials=trials, attempts=[])
    status = out / "run.json"
    save(status, report)
    results = {trial: simulation(area, out, args, trial) for trial in trials}
    base = results[args.trial]
    preview.require(all(r["jar_sha256"] == base["jar_sha256"] for r in results.values()), "两次构建不同")
    dev = Path(base["jar"]).with_name(Path(base["jar"]).stem + "-dev.jar")
    report.update(version=base["version"], jar_sha256=base["jar_sha256"], gates=results)
    save(status, report)
    valid = {}
    tick = args.tick
    if args.reuse:
        preview.require(args.reuse.isalnum(), "复用批次须是原流水线场号")
        prior = area / "runs" / args.reuse
        earlier = json.loads((prior / "run.json").read_text(encoding="utf-8"))
        for key in ("seed", "gold", "blue", "trials", "jar_sha256"):
            preview.require(earlier[key] == report[key], "复用条件不符 " + key)
        report["reuse"] = {}
        for trial in trials:
            label = "after" if trial == args.trial else "before"
            record = prior / label / "events.json"
            if not record.is_file():
                continue
            old = json.loads(record.read_text(encoding="utf-8"))
            try:
                info, frames = inspect(area, out, args, trial, old["batch"], old["case"], base["jar_sha256"])
                valid[trial] = info, frames
                report["reuse"][trial] = old["case"]
            except (ValueError, OSError, subprocess.SubprocessError) as exc:
                report["reuse"][trial] = str(exc)
        save(status, report)
    for attempt in range(args.retries+1):
        batch = args.tag + "T" + str(attempt)
        pending = [trial for trial in trials if trial not in valid]
        item = dict(batch=batch, pending=pending, started=time.time(), failed={})
        report["attempts"].append(item)
        save(status, report)
        names = capture(area, out, args, batch, pending, dev) if pending else {}
        item["captured"] = time.time()
        save(status, report)
        for trial, name in names.items():
            try:
                info, frames = inspect(area, out, args, trial, batch, name, base["jar_sha256"])
                valid[trial] = info, frames
            except (ValueError, OSError, subprocess.SubprocessError) as exc:
                item["failed"][trial] = str(exc)
        for trial in trials:
            if trial not in valid or (trial != args.trial and tick is None):
                continue
            info, frames = valid[trial]
            try:
                if "target_tick" in info:
                    continue
                tick, center = select(info, frames, tick, args)
                info.update(target_tick=tick, center=center)
            except ValueError as exc:
                item["failed"][trial] = str(exc)
                del valid[trial]
        item["checked"] = time.time()
        save(status, report)
        if len(valid) == len(trials):
            break
    preview.require(len(valid) == len(trials), f"未通过的场次 {item['failed']}，原件保留在 {out}")
    clips = []
    started = time.time()
    for trial in trials:
        info = valid[trial][0]
        label = "after" if trial == args.trial else "before"
        (out / label).mkdir()
        save(out / label / "events.json", info)
        clips.append(preview.clip(area / "qa", info, info["center"], 180, 180,
                                  out / (label + ".mp4"), area / "qa/tools/ffmpeg-modern.exe"))
    report.update(ready_at=time.time(), clips=clips, tick=tick)
    save(status, report)
    save(out / "timing.json", pipeline_summary(report))
    save(out / "preview.json", dict(started_at=started, ready_at=report["ready_at"], clips=clips, tick=tick))
    print("交审", out, "总秒数", round(report["ready_at"]-report["start"], 2))


if __name__ == "__main__":
    main()
