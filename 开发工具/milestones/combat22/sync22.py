"""Join uncut match pictures and OpenAL stereo from the isolated QA process, preserving the capture clock."""
import argparse
import csv
import re
import statistics
import subprocess
import wave
from functools import lru_cache
from pathlib import Path

import numpy as np
from scipy.signal import correlate

SOUNDS = {"hammer": "hammer_charge", "laser": "v2_laser_focus",
          "mixer": "vortex_charge", "cutter": "blade_charge"}


@lru_cache(maxsize=16)
def reference(ffmpeg, sounds, kind, rate):
    data = subprocess.check_output([ffmpeg, "-v", "error", "-i", sounds / (SOUNDS[kind] + ".ogg"),
                                    "-f", "f32le", "-ar", str(rate), "-ac", "1", "pipe:1"])
    return np.frombuffer(data, "<f4")[:rate // 5].astype(float)


def align(args, log, wav, offset, name, machines, plan):
    pattern = r"\[ArenaQA\] track " + re.escape(name) + r" (\d+) (-?\d+) "
    track = [(int(f), int(t)) for f, t in re.findall(pattern, log)]
    events = re.findall(r"\[ArenaQA\] event " + re.escape(name) + r" (\d+) tick=-?\d+ sound=(\d+)", log)
    rate = wav.getframerate()
    origin = statistics.median((int(pos) - offset) / (4 * rate) - int(f) / 60 for f, pos in events)
    anchors = []
    casts = {(p[0], side) for p in plan for side in (0, 1) if p[0] >= 0 and p[0] == p[13 + side]}
    for tick, side in sorted(casts):
        f = next(frame for frame, t in track if t >= tick)
        template = reference(args.ffmpeg, args.sounds, machines[side], rate)
        wav.setpos(round(rate * (origin + (f - 13) / 60)))
        raw = wav.readframes(round(rate * 42 / 60))
        stereo = np.frombuffer(raw, "<i2").reshape(-1, 2).mean(axis=1) / 32768
        match = correlate(stereo, template, "valid", method="fft")
        peak = int(np.argmax(match))
        segment = stereo[peak:peak + len(template)]
        confidence = match[peak] / max(1e-12, np.linalg.norm(template) * np.linalg.norm(segment))
        if confidence >= 0.33:
            anchors.append(peak / rate - 13 / 60)
    if not anchors:
        raise ValueError(f"{name}: missing sound anchors")
    delay = statistics.median(anchors)
    return track, origin + delay, len(anchors), max(abs(t - delay) for t in anchors)


def export(args, log, wav, offset, entry):
    name, gold, blue, seed, *film = entry.split()
    plan = [tuple(map(int, row.split())) for row in
            (args.plans / (name + ".txt")).read_text(encoding="ascii").splitlines()]
    track, shift, anchors, error = align(args, log, wav, offset, name, (gold, blue), plan)
    first, last = track[0][0], track[-1][0]
    if track[0][1] != plan[0][0] or track[-1][1] < plan[-1][12]:
        raise ValueError(f"{name}: incomplete fight")
    # Keep every rendered frame through the fight. The planned tail can differ by a few
    # frames because the recording clock and the server clock run independently.
    if film and abs(last - first - (len(plan) - 1) * 3) < 6:
        count = (len(plan) - 1) * 3
    else:
        count = last - first + 1
    if not (first <= next(f for f, t in track if t >= plan[-1][12]) < first + count):
        raise ValueError(f"{name}: missing finishing blow")
    start = shift + first / 60
    destination = args.out / (name + ".mp4")
    subprocess.run([
        args.ffmpeg, "-v", "error", "-nostdin", "-n", "-i", args.case / (name + ".mp4"),
        "-ss", f"{start:.9f}", "-t", f"{count / 60:.9f}", "-i", args.case / ("goals_" + args.tag + ".wav"),
        "-vf", f"trim=start_frame={first}:end_frame={first+count},setpts=PTS-STARTPTS",
        "-map", "0:v:0", "-map", "1:a:0", "-c:v", "h264_nvenc", "-preset", "p5",
        "-rc", "vbr", "-cq", "17", "-b:v", "0", "-c:a", "aac", "-b:a", "256k", "-ar", "48000",
        "-movflags", "+faststart", destination
    ], check=True)
    return [name, gold, blue, seed, "film" if film else "normal", first, count,
            round(start, 6), anchors, round(1000 * error, 2)]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for field in ("case", "tag", "plans", "ffmpeg", "sounds", "out"):
        parser.add_argument(field, type=str if field == "tag" else Path)
    args = parser.parse_args()
    log = (args.case / "milestones" / args.tag / "run.log").read_text(encoding="utf-8", errors="replace")
    recording = args.case / ("goals_" + args.tag + ".wav")
    with recording.open("rb") as stream:
        offset = stream.read(2048).index(b"data") + 8
    args.out.mkdir(exist_ok=True, parents=True)
    with wave.open(str(recording)) as wav, (args.out / (args.tag + "-sync.csv")).open(
            "x", encoding="utf-8", newline="") as result:
        if wav.getnchannels() != 2 or wav.getsampwidth() != 2:
            raise ValueError("Expected 16-bit stereo")
        writer = csv.writer(result, lineterminator="\n")
        writer.writerow(["name", "gold", "blue", "seed", "mode", "startFrame", "frames",
                         "audioStart", "anchors", "maxResidualMs"])
        for entry in (args.case / (args.tag + ".txt")).read_text(encoding="utf-8").splitlines():
            row = export(args, log, wav, offset, entry)
            writer.writerow(row)
            result.flush()
            print(*row, flush=True)


if __name__ == "__main__":
    main()
