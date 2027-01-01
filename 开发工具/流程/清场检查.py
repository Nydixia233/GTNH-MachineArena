"""Verify the KO, follow camera and usable end of an ArenaProbe recording on the grass QA map."""
import argparse
import json
from pathlib import Path
import re
import subprocess

import numpy as np


def inspect(qa, info, ffmpeg):
    name = info["case"]
    log = (qa / "milestones" / info["batch"] / "run.log").read_text(encoding="utf-8", errors="replace")
    body = log.split("[ArenaQA] do record22 " + name + "\n", 1)
    if len(body) != 2:
        raise ValueError(f"{name} 无录制起点")
    segment = body[1].split("[ArenaQA] do record22 ", 1)[0]
    restored = "[ArenaQA] view restored=true" in segment
    view = re.search(r"\[ArenaQA\] view22 \w+ (\d+) FOLLOW false true", segment)
    report = re.search(r"\[ArenaQA\] report22 \w+ \d+ \d+ (\d+) ", segment)
    tail = re.search(r"\[ArenaQA\] tail22 \w+ (\d+) \d+ (\d+)/-?\d+/\d+ true", segment)
    if not (view and report and tail and restored):
        raise ValueError(f"{name} 缺跟拍、战报、片尾或镜头复位证据")
    last = int(tail[1])
    if (int(view[1]) != info["start"] or int(report[1]) != info["end_tick"]
            or info["ko"] is None or int(tail[2]) != info["ko"] + 100 or last != info["last"]):
        raise ValueError(f"{name} 击毁与清场时间不符")
    first = last - 59
    raw = subprocess.check_output([
        str(ffmpeg), "-v", "error", "-nostdin", "-ss", f"{first * 1000000 // 60}us",
        "-i", str(qa / (name + ".mp4")), "-vf", "scale=240:136", "-frames:v", "60",
        "-f", "rawvideo", "-pix_fmt", "rgb24", "-"])
    frames = np.frombuffer(raw, np.uint8).reshape(60, 136, 240, 3).astype(float)
    r, g, b = frames.transpose(3, 0, 1, 2)
    green = ((g > 50) & (g > r*1.1) & (g > b*1.28)).mean(axis=(1, 2))
    sky = ((b > 160) & (b > r*1.1) & (g > 120)).mean(axis=(1, 2))
    leaked = np.flatnonzero((green > 0.20) & (sky > 0.12))
    if len(leaked) and (leaked[0] < 30 or not np.array_equal(leaked, np.arange(leaked[0],60))):
        raise ValueError(f"{name} 片尾异常超出连续尾帧范围，需复核")
    usable = last - len(leaked)
    ko = next(e["frame"] for e in info["events"] if e["event"] == "ko")
    if ko is None or usable - info["start"] - ko < 240:
        raise ValueError(f"{name} 结算画面不足四秒")
    return dict(case=name, ko=info["ko"], camera="FOLLOW", restored=restored, last_slot=last,
                usable_last_slot=usable, grass_frames=len(leaked), raw_passed=not len(leaked))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("qa", type=Path)
    parser.add_argument("events", type=Path)
    parser.add_argument("--strict", action="store_true")
    args = parser.parse_args()
    info = json.loads(args.events.read_text(encoding="utf-8"))
    report = inspect(args.qa, info, args.qa / "tools/ffmpeg-modern.exe")
    print(json.dumps(report))
    if args.strict and not report["raw_passed"]:
        raise SystemExit(1)
