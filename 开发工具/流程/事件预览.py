"""Index a verified REWORK take. Seek directly to an event in original MC footage."""
import argparse
import csv
import hashlib
import json
import math
import os
from pathlib import Path
import re
import subprocess
import sys
import time
import wave
from collections import defaultdict
from types import SimpleNamespace
import zipfile

ROOT = Path(__file__).resolve().parents[2]
TOOLS = ROOT / "开发工具/milestones/combat22"
INSTANCE = ROOT.parent / "GTNH-MachineArena-Local/machine-arena-293"
sys.path.insert(0, str(TOOLS))
import sync22
import verify_capture


def require(ok, message):
    if not ok:
        raise ValueError(message)


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def replay(libs, jar_name, machines, seed, plan_path, out, contour, trial):
    """Tie simulation-only events (dodge, contact) to the exact recorded server plan."""
    jar = libs / jar_name.replace(".jar", "-dev.jar")
    sources = [TOOLS / "DecisionAudit.java"]
    if trial:
        sources.append(TOOLS / "TrialAudit.java")
    if contour:
        sources.append(TOOLS / "ContactEvents.java")
    subprocess.run(["javac", "-encoding", "UTF-8", "-cp", str(jar), "-d", str(out), *map(str, sources)], check=True)

    def simulate(tool, *extra):
        if trial:
            action = "contact" if tool == "ContactEvents" else ("frames" if extra else "trace")
            tool = "TrialAudit"
            extra = ({"b": "BOUNCE", "d": "EXCHANGE"}[trial], action)
        command = ["java", "-cp", os.pathsep.join(map(str, (out, jar))), "cn.aivideo.machinearena." + tool,
                   *machines, str(seed), *extra]
        return subprocess.check_output(command, encoding="utf-8").splitlines()

    require(simulate("DecisionAudit", "frames", "REWORK") == plan_path.read_text(encoding="ascii").splitlines(),
            "开发包、种子与录制计划不符")
    previous = {}
    dodge = defaultdict(list)
    for row in csv.DictReader(simulate("DecisionAudit")):
        side, value = int(row["side"]), int(row["dodge"])
        if value > previous.get(side, 0):
            dodge[int(row["tick"])].append("gold" if side == 1 else "blue")
        previous[side] = value
    contacts = {}
    if contour:
        for record in simulate("ContactEvents"):
            tick, distance, height = record.split()
            contacts[int(tick)] = (float(distance), float(height))
    return dodge, contacts


def samples(log, name, key):
    return [m.split() for m in re.findall(r"\[ArenaQA\] " + key + " " + re.escape(name) + r" ([^\r\n]+)", log)]


def events(plan, log, name, start, dodge, contacts):
    """The first frame of the exact slow substate is required, including first KO."""
    rendered = {(int(r[1]), int(r[6])): int(r[0]) - start for r in samples(log, name, "track")}
    poses = defaultdict(list)
    for row in samples(log, name, "renderPose22"):
        frame, tick = int(row[0]) - start, int(row[1])
        x, y, z, _, a, b, c, _ = map(float, row[4:])
        poses[tick].append((frame, math.hypot(x - a, z - c), abs(y - b)))
    result = []
    end = plan[-1][12]
    for i, row in enumerate(plan):
        tick, slow = row[0], row[5]
        if tick < 0 or tick > end or plan[i-1][0] == tick:
            continue
        frame = rendered.get((tick, slow))

        def add(kind, side="both", slot=frame):
            result.append(dict(event=kind, tick=tick, side=side, frame=slot,
                               seconds=None if slot is None else round(slot / 60, 5)))

        for j, side in enumerate(("gold", "blue")):
            if row[3+j] < plan[i-1][3+j]:
                add("hit", side)
            if row[13+j] == tick:
                add("ultimate", side)
        for side in dodge.get(tick, []):
            add("dodge", side)
        if tick == end:
            add("ko" if min(row[3:5]) <= 0 else "timeout")
        if tick in contacts:
            distance, height = contacts[tick]
            matches = [f for f, d, h in poses[tick] if math.hypot(d-distance, h-height) < 1e-5]
            add("contact", slot=matches[0] if matches else None)
    return result, rendered


def index_take(folder, batch, name, out, ffmpeg, qa, libs, sounds, trial=""):
    require(batch.isalnum() and name.isalnum(), "采集名不合法")
    out.mkdir()
    capture = qa / "milestones" / batch
    plan_path = folder / "plans" / (name + ".txt")
    plan = [tuple(map(int, row.split())) for row in plan_path.read_text(encoding="ascii").splitlines()]
    log = (capture / "run.log").read_text(encoding="utf-8", errors="replace")
    # Keep a diagnostic index for rejected takes. Never export from a failed capture.
    failure = None
    recorded = log.split("[ArenaQA] do record22 " + name + "\n", 1)
    if len(recorded) == 2:
        command = re.search(r"\[ArenaQA\] do /dq rework (?:([bd]) )?(\w+) (\w+) (-?\d+)", recorded[1].split("[ArenaQA] do endvideo", 1)[0])
        require(command and (command[1] or "") == trial, "采集指令与试验模式不符")
    # Historical 26/27 reports omitted the mode. Allow only an archived take whose
    # actual command, jar, plan and simulation agree with its immutable manifest.
    legacy = False
    if trial and folder.name in ("p26", "p27") and len(recorded) == 2:
        path = ROOT / "交付" / ("2.2.0-预览" + folder.name[1:]) / "preview.json"
        archive = json.loads(path.read_text(encoding="utf-8"))
        legacy = any(c["case"] == name and c["batch"] == batch and c["trial"] == trial.upper()
                     and c["plan_sha256"] == sha(plan_path) for c in archive["cases"])
        if legacy:
            require(sha(capture / archive["jar"]) == archive["sha256"], "历史包哈希不符")
    try:
        checked = verify_capture.check(log, folder / "plans", name, True, "" if legacy else trial)
    except ValueError as exc:
        failure = exc
    require(plan[0][16] == 0 and plan[0][21] == 2, "需要 REWORK 原速计划")

    machines = [verify_capture.CONTROLLERS[key] for key in plan[0][19:21]]
    seed = plan[0][18]
    jars = list(capture.glob("GTNH-MachineArena-*.jar"))
    require(len(jars) == 1, "实机批次必须有唯一留档包")
    jar = jars[0]
    require(sha(jar) == sha(libs / jar.name), "实机包与构建产物不一致")
    with zipfile.ZipFile(jar) as archive:
        contour = "cn/aivideo/machinearena/ContactPath.class" in archive.namelist()
    dodge, contact = replay(libs, jar.name, machines, seed, plan_path, out, contour, trial)
    if failure:
        tracks = samples(log, name, "track")
        if tracks:
            diagnostic, _ = events(plan, log, name, int(tracks[0][0]), dodge, contact)
            rejected = dict(error=str(failure), events=diagnostic)
            (out / "rejected.json").write_text(json.dumps(rejected, indent=2), encoding="utf-8")
        raise failure
    first, end, camera = checked[7], checked[1], checked[19]
    require(camera == "FOLLOW", "需要 FOLLOW 镜头")
    indexed, rendered = events(plan, log, name, first, dodge, contact)
    missing = [e for e in indexed if e["frame"] is None]
    wav_path = qa / ("goals_" + batch + ".wav")
    settings = SimpleNamespace(ffmpeg=ffmpeg, sounds=sounds,
                               out=out, tag=batch, case=qa)
    with wav_path.open("rb") as stream:
        offset = stream.read(2048).index(b"data") + 8
    with wave.open(str(wav_path), "rb") as wav:
        require(wav.getnchannels() == 2 and wav.getsampwidth() == 2, "需要双声道 16 位原声")
        track, shift, anchors, residual = sync22.align(settings, log, wav, offset, name, machines, plan)
        require(track[0][0] == first, "声画起点不一致")
        duration = wav.getnframes() / wav.getframerate()
    require(all(e["frame"] is None or 0 <= e["frame"] <= checked[-2]-first for e in indexed),
            "事件帧越出实机区间")
    summary = dict(trial=trial, legacy_report=legacy, case=name, batch=batch, jar=jar.name, sha256=sha(jar), plan_sha256=sha(plan_path),
                   machines=machines, seed=seed, camera=camera, end_tick=end,
                   ko=end if min(plan[-1][3:5]) <= 0 else None, anchors=anchors, residual_ms=round(1000 * residual, 3),
                   start=first, last=checked[-2], shift=shift, wav_seconds=duration, missing=missing,
                   missing_render=checked[14], events=indexed)
    (out / "events.json").write_text(json.dumps(summary, indent=2), encoding="utf-8")
    print(name, "事件", len(indexed), "关键缺帧", len(missing), "音频锚点", anchors, flush=True)
    return summary, rendered


def clip(qa, info, center, before, after, out, ffmpeg):
    first = max(0, center - before)
    usable = info.get("cleanup", {}).get("usable_last_slot", info["last"])
    stop = min(usable - info["start"] + 1, center + after)
    require(first <= center < stop, "事件超出采集区间")
    require(not any(e["tick"] == info["target_tick"] for e in info["missing"]), "目标刻有关键事件漏显")
    slot = info["start"] + first
    count = stop - first
    audio = info["shift"] + slot / 60
    require(0 <= audio and audio + count / 60 <= info["wav_seconds"], "原声范围不足")
    video = qa / (info["case"] + ".mp4")
    wav = qa / ("goals_" + info["batch"] + ".wav")
    # Seek the indexed MP4 directly. Round down to the microsecond before the 60 Hz slot.
    subprocess.run([ffmpeg, "-nostdin", "-v", "error", "-n", "-ss", f"{slot * 1000000 // 60}us", "-i", video,
                    "-ss", f"{audio:.9f}", "-i", wav, "-t", f"{count/60:.9f}", "-map", "0:v", "-map", "1:a",
                    "-c:v", "libx264", "-threads", "6", "-preset", "veryfast", "-crf", "16", "-pix_fmt", "yuv420p",
                    "-c:a", "aac", "-b:a", "256k", "-ar", "48000", "-movflags", "+faststart", out], check=True)
    check = subprocess.run([ffmpeg, "-nostdin", "-v", "error", "-xerror", "-i", out, "-map", "0:v:0",
                            "-map", "0:a:0", "-progress", "pipe:1", "-f", "null", "-"],
                           capture_output=True, check=True, encoding="utf-8")
    require(int(re.findall(r"frame=(\d+)", check.stdout)[-1]) == count, "短片帧数不符")
    pcm = subprocess.check_output([ffmpeg, "-nostdin", "-v", "error", "-i", out, "-map", "0:a:0",
                                   "-f", "s16le", "-ac", "2", "-ar", "48000", "-"])
    require(abs(len(pcm) // 4 - count * 800) <= 1024 and any(pcm), "音频时长错误或全静音")
    return dict(case=info["case"], raw_slot=slot, frames=count, center_frame=center-first,
                target_tick=info["target_tick"], file=out.name, sha256=sha(out))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folder", type=Path)
    parser.add_argument("batch")
    parser.add_argument("case")
    parser.add_argument("--trial", choices=["b", "d"], default="")
    parser.add_argument("--against-trial", choices=["b", "d"], default="")
    parser.add_argument("--qa", type=Path, help="主样本的隔离采集目录")
    parser.add_argument("--libs", type=Path, help="与实机包同版本的安装包和开发包目录")
    parser.add_argument("--sounds", type=Path, help="该版本的音效目录")
    parser.add_argument("--against", nargs=3, metavar=("FOLDER", "BATCH", "CASE"))
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--ffmpeg", type=Path, default=INSTANCE / "tools/ffmpeg-modern.exe")
    parser.add_argument("--before", type=float, default=3)
    parser.add_argument("--after", type=float, default=3)
    target = parser.add_mutually_exclusive_group(required=True)
    target.add_argument("--event", choices=["hit", "ultimate", "contact", "ko", "timeout", "dodge"])
    target.add_argument("--tick", type=int)
    target.add_argument("--audit", action="store_true")
    parser.add_argument("--nth", type=int, default=1)
    args = parser.parse_args()
    require(args.before >= 0 and args.after >= 1/60 and args.nth >= 1, "时间窗或事件序号无效")
    started = time.time()
    args.out.mkdir(parents=True, exist_ok=False)
    sources = [(args.folder, args.batch, args.case)]
    if args.against:
        sources.append((Path(args.against[0]), *args.against[1:]))
    clips = []
    pending = []
    tick = args.tick
    identities = []
    failures = []
    for i, (folder, batch, name) in enumerate(sources):
        label = "before" if i else "after"
        qa = args.qa if not i and args.qa else folder / "qa"
        libs = args.libs if not i and args.libs else folder / "project/build/libs"
        sounds = args.sounds if not i and args.sounds else folder / "project/src/main/resources/assets/machinearena/sounds"
        info, rendered = index_take(folder, batch, name, args.out / label, args.ffmpeg, qa, libs, sounds,
                                    args.against_trial if i else args.trial)
        identities.append((info["machines"], info["seed"], info["camera"]))
        require(identities[0] == identities[-1], "对照场次的机型、站位、种子或镜头不同")
        if args.audit:
            failures.extend(info["missing"])
            continue
        if tick is None:
            matches = [e for e in info["events"] if e["event"] == args.event]
            require(len(matches) >= args.nth, f"{name} 指定事件不存在")
            event = matches[args.nth-1]
            tick, center = event["tick"], event["frame"]
        else:
            center = next((frame for (t, _), frame in rendered.items() if t == tick), None)
        require(center is not None, f"{name} 第 {tick} 刻漏显，见 events.json")
        info["target_tick"] = tick
        pending.append((qa, info, center, label))
    require(not failures, f"缺 {len(failures)} 个关键事件，首例 {failures[:1]}")
    for qa, info, center, label in pending:
        clips.append(clip(qa, info, center, round(args.before*60), round(args.after*60),
                          args.out / (label + ".mp4"), args.ffmpeg))
    report = dict(started_at=started, ready_at=time.time(), tick=tick, clips=clips, checked=identities)
    (args.out / "preview.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    print("校验完成", args.out, "耗时", round(report["ready_at"] - started, 2), "秒")


if __name__ == "__main__":
    try:
        main()
    except (ValueError, OSError, subprocess.SubprocessError) as error:
        sys.exit(f"预览校验失败，{error}")
