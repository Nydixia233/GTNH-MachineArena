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
          "mixer": "vortex_charge", "cutter": "blade_charge",
          "arc": "arc_charge", "cryo": "frost_charge",
          "wire": "wire_charge", "centrifuge": "disc_charge"}


@lru_cache(maxsize=16)
def reference(ffmpeg, sounds, sample, rate):
    data = subprocess.check_output([ffmpeg, "-v", "error", "-i", sounds / (sample + ".ogg"),
                                    "-f", "f32le", "-ar", str(rate), "-ac", "1", "pipe:1"])
    return np.frombuffer(data, "<f4")[:rate // 5].astype(float)


# At 44.1 kHz, soundBytes() advances in blocks. Use the video slot and the
# independent byte clock to reject a different instance of the same effect.
CLOCK_TOLERANCE = 0.080


def locate(stereo, template, rate):
    """Normalize each window before peak selection so volume cannot choose the delay."""
    if len(template) == 0 or len(stereo) < len(template):
        raise ValueError("Incomplete sound window")
    energy = np.concatenate(([0.0], np.cumsum(stereo ** 2, dtype=float)))
    window_power = energy[len(template):] - energy[:-len(template)]
    scale = np.linalg.norm(template) * np.sqrt(np.maximum(0, window_power))
    match = correlate(stereo, template, "valid", method="fft")
    scores = np.divide(match, scale, out=np.zeros_like(match), where=scale > 1e-10)
    peak = int(np.argmax(scores))
    other = np.abs(np.arange(len(scores)) - peak) >= round(rate * CLOCK_TOLERANCE)
    runner = int(np.argmax(np.where(other, scores, -np.inf))) if other.any() else None
    return peak, float(scores[peak]), runner, float(scores[runner]) if runner is not None else 0.0


def quality(delay, confidence, second):
    if confidence < 0.33:
        return "weak"
    if second >= 0.33 and second >= confidence * 0.9:
        return "ambiguous"
    if abs(delay) > CLOCK_TOLERANCE:
        return "clock"
    return "ok"


def capture_clock(log, name, offset, rate, events):
    origin = statistics.median((int(pos) - offset) / (4 * rate) - int(f) / 60 for f, pos in events)
    boundaries = re.findall(r"\[ArenaQA\] sync " + re.escape(name) + r" (\d+) (start|end)(?: (\d+))?", log)
    if [entry[1] for entry in boundaries] != ["start", "end"] or not boundaries[1][2]:
        raise ValueError(f"{name}: missing capture boundaries")
    for pos, _, frame in boundaries:
        shift = (int(pos) - offset) / (4 * rate) - int(frame or 0) / 60
        if abs(shift - origin) > CLOCK_TOLERANCE:
            raise ValueError(f"{name}: capture clock drift")
    return origin


def align(args, log, wav, offset, name, machines, plan):
    pattern = r"\[ArenaQA\] track " + re.escape(name) + r" (\d+) (-?\d+) "
    track = [(int(f), int(t)) for f, t in re.findall(pattern, log)]
    events = re.findall(r"\[ArenaQA\] event " + re.escape(name) + r" (\d+) tick=-?\d+ sound=(\d+)", log)
    rate = wav.getframerate()
    if not track or not events:
        raise ValueError(f"{name}: missing video or audio clock")
    origin = capture_clock(log, name, offset, rate, events)
    anchors = []
    measurements = []
    casts = {(p[13 + side], side) for p in plan for side in (0, 1) if p[13 + side] >= 0}
    # Film playback can advance several battle ticks at once. Use each event's
    # first corresponding rendered frame and preserve failures in the audit.
    impacts = {(p[10 + side], side) for p in plan for side in (0, 1)
               if p[10 + side] >= 0 and machines[side] in ("laser", "hammer")}
    cues = [(tick, side, SOUNDS[machines[side]]) for tick, side in casts]
    cues.extend((tick, side, f"v2_{machines[side]}_impact") for tick, side in impacts)
    for tick, side, sample in sorted(cues):
        f, rendered_tick = next((frame, t) for frame, t in track if t >= tick)
        template = reference(args.ffmpeg, args.sounds, sample, rate)
        expected = origin + f / 60
        start = round(rate * (expected - 13 / 60))
        wav.setpos(start)
        raw = wav.readframes(round(rate * 42 / 60))
        stereo = np.frombuffer(raw, "<i2").reshape(-1, 2).mean(axis=1) / 32768
        peak, confidence, runner, second = locate(stereo, template, rate)
        residual = (start + peak) / rate - expected
        reason = quality(residual, confidence, second)
        if reason == "ok":
            anchors.append(residual)
        alternative = round(1000 * ((start + runner) / rate - expected), 3) if runner is not None else ""
        measurements.append((tick, side, sample, f, residual, confidence, rendered_tick,
                             reason, alternative, round(second, 5)))
    delay = statistics.median(anchors) if anchors else 0
    with (args.out / (name + "-anchors.csv")).open("x", encoding="utf-8", newline="") as audit:
        writer = csv.writer(audit, lineterminator="\n")
        writer.writerow(["tick", "side", "sample", "frame", "confidence", "used", "offsetMs", "residualMs",
                         "renderedTick", "reason", "secondMs", "secondConfidence"])
        for tick, side, sample, frame, residual, confidence, rendered_tick, reason, alternative, second in measurements:
            writer.writerow([tick, side, sample, frame, round(confidence, 5), int(reason == "ok"),
                             round(1000 * residual, 3), round(1000 * (residual - delay), 3),
                             rendered_tick, reason, alternative, second])
    used_frames = sorted(set(m[3] for m in measurements if m[7] == "ok"))
    # One cluster cannot verify synchronization across a full recording.
    if len(used_frames) < 3 or (used_frames[-1] - used_frames[0]) * 2 < track[-1][0] - track[0][0]:
        raise ValueError(f"{name}: too few distributed sound anchors")
    return track, origin + delay, len(anchors), max(abs(t - delay) for t in anchors)


def export(args, log, wav, offset, entry):
    name, gold, blue, seed, *film = entry.split()
    plan = [tuple(map(int, row.split())) for row in
            (args.plans / (name + ".txt")).read_text(encoding="ascii").splitlines()]
    track, shift, anchors, error = align(args, log, wav, offset, name, (gold, blue), plan)
    first, last = track[0][0], track[-1][0]
    tail = re.search(r"\[ArenaQA\] tail22 " + re.escape(name) + r" (\d+) ", log)
    if tail:
        # track is de-duplicated by state. The same tail can span several rendered frames.
        last = int(tail[1])
    if track[0][1] != plan[0][0] or track[-1][1] != plan[-1][0] or last < track[-1][0]:
        raise ValueError(f"{name}: incomplete fight")
    # Include the final observed picture even when wall-clock time differs from the plan.
    count = last - first + 1
    if not any(t == plan[-1][12] for _, t in track):
        raise ValueError(f"{name}: missing finishing blow")
    start = shift + first / 60
    if start < 0 or start + count / 60 > wav.getnframes() / wav.getframerate():
        raise ValueError(f"{name}: incomplete audio interval")
    destination = args.out / (name + ".mp4")
    subprocess.run([
        args.ffmpeg, "-v", "error", "-nostdin", "-n", "-i", args.case / (name + ".mp4"),
        "-ss", f"{start:.9f}", "-t", f"{count / 60:.9f}", "-i", args.case / ("goals_" + args.tag + ".wav"),
        "-vf", f"trim=start_frame={first}:end_frame={first+count},setpts=PTS-STARTPTS",
        # The probe has already filled each 60 Hz slot. Make the final packet
        # one slot long as well, so players can decode the last accepted frame.
        "-map", "0:v:0", "-map", "1:a:0", "-r:v", "60", "-fps_mode:v", "cfr",
        "-c:v", "h264_nvenc", "-preset", "p5",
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
