"""Verify each isolated ArenaProbe take against the corresponding DecisionAudit frames/film export."""

import argparse
import csv
import re
import sys
from collections import defaultdict
from pathlib import Path


def legacy(log, directory, name):
    planned = defaultdict(set)
    special = set()
    for line in (directory / (name + ".txt")).read_text(encoding="ascii").splitlines():
        row = tuple(map(int, line.split()))
        tick = row[0]
        planned[tick].add(row[:13])
        if tick >= 0 and tick in row[13:15]:
            special.add(tick)
    end = row[12]

    def samples(kind, size):
        entries = re.findall(r"\[ArenaQA\] " + kind + " " + re.escape(name) + r" (.*)", log)
        return [tuple(map(int, entry.split()[:size])) for entry in entries]

    states = samples("stateTick", 13)
    track = samples("track", 9)
    encoded = re.search(r"\[ArenaQA\] encoded " + re.escape(name)
                        + r" code=(\d+) frames=(\d+) unique=(\d+) largestGap=(\d+)", log)
    if not states or not track or not encoded or int(encoded[1]) != 0:
        raise ValueError(f"{name}: incomplete capture")
    bad = [s[0] for s in states if s not in planned.get(s[0], ())]
    # Rendering can observe another subframe of a slow tick. Compare positions, durability and charge.
    bad_frames = [s[1] for s in track if not any(
        s[1:6] == p[:5] and s[7:9] == p[6:8] for p in planned.get(s[1], ()))]
    backwards = sum(a[1] >= b[1] or a[0] >= b[0] for a, b in zip(track, track[1:]))
    rendered = {s[1] for s in track}
    missing = set(planned) - {s[0] for s in states}
    if bad or bad_frames or backwards or end not in rendered or track[0][1] > 0 or track[-1][1] < end:
        raise ValueError(f"{name}: states {bad[:8]}, frames {bad_frames[:8]}, order {backwards}, KO {end}")
    return [name, end, len(planned), len(states), len(track), len(bad), len(bad_frames), track[0][0],
            track[-1][0], int(encoded[2]), int(encoded[3]), int(encoded[4]),
            " ".join(map(str, sorted(special - rendered))), " ".join(map(str, sorted(missing)))]


CONTROLLERS = {15555: "hammer", 15565: "cryo", 15540: "cutter", 15548: "arc",
               15566: "mixer", 15512: "centrifuge", 15511: "wire", 3004: "laser"}
RULES = [("CLASSIC", "classic "), ("TACTICAL", ""), ("REWORK", "rework ")]
EXTRA = ["missingFrame", "missingBoth", "report", "repeated", "noBuffer", "camera", "firstTick", "lastTick", "serverFrames",
         "clientTailMissing", "renderTailMissing", "lastAccepted", "postRoll"]


def check(log, directory, name, require_server=False, trial=""):
    plan = [tuple(map(int, row.split())) for row in
            (directory / (name + ".txt")).read_text(encoding="ascii").splitlines()]
    if "[ArenaQA] failure" in log:
        raise ValueError(f"{name}: probe failure in capture log")
    if len(plan[0]) == 15:
        if require_server:
            raise ValueError(f"{name}: extended plan required")
        return legacy(log, directory, name) + [""] * len(EXTRA)

    def entries(kind):
        pattern = r"\[ArenaQA\] " + kind + " " + re.escape(name) + r" ([^\r\n]+)"
        return [entry.split() for entry in re.findall(pattern, log)]

    def one(kind):
        matches = entries(kind)
        if len(matches) != 1:
            raise ValueError(f"{name}: {len(matches)} {kind} markers")
        return matches[0]

    def require(condition, detail):
        if not condition:
            raise ValueError(f"{name}: {detail}")

    start, finish = plan[0], plan[-1]
    end = finish[12]
    length, seed = start[16], start[18]
    gold, blue = CONTROLLERS[start[19]], CONTROLLERS[start[20]]
    rule, prefix = RULES[start[21]]
    require(start[0] == -60 and finish[0] == end + (50 if length else 100), "invalid plan endpoints")
    require(length == 0 or length == len(plan) - 1 == finish[17], "invalid film length")
    require(all(r[15] == i and r[17] == (i if length else 0) for i, r in enumerate(plan)), "plan order")
    pair = one("pair22")
    require(len(set(pair[:3])) == 3 and pair[3:8] == [gold, blue, rule, str(seed), str(length)],
            f"pair identity {pair}")
    require(-60 <= int(pair[8]) <= 0, "missing countdown")
    report = one("report22")
    require(report[:5] == pair[:2] + [str(end), str(finish[32]), str(finish[33])], "wrong report")
    cursor = 34
    for report_field in report[5:7]:
        n = finish[cursor]
        require(tuple(map(int, report_field.split(","))) == finish[cursor + 1:cursor + n + 1], "report totals")
        cursor += n + 1
    require(cursor == len(finish), "incomplete report")
    speed = "film " if length else ""
    require(not trial or (trial in ("b", "d") and not length and rule == "REWORK"), "invalid trial")
    replay_mode = trial + " " if trial else speed
    require(" ".join(report[7:]) == f"/dq {prefix}{replay_mode}{gold} {blue} {seed}", "report replay command")

    # Remove only the offline plan index. Normal playback carries no explicit server frame number.
    by_state = {row[:15] + row[16:34]: i for i, row in enumerate(plan)}
    require(len(by_state) == len(plan), "ambiguous server frames")
    published = entries("server22")
    require(not entries("serverMismatch22"), "invalid server pair")
    if require_server or entries("observe22") or published:
        require(one("observe22") == ["server"], "missing server observer")
        require(len(published) == len(plan), f"server frames {len(published)}/{len(plan)}")
        for i, row in enumerate(published):
            require(row[:3] == pair[:3] and int(row[3]) == i, f"wrong server identity at {i}")
            require(by_state.get(tuple(map(int, row[4:]))) == i, f"wrong server state at {i}")
    states = [tuple(map(int, r)) for r in entries("stateTick")]
    tracks = entries("track")
    frames = [tuple(map(int, r[1:9] + r[17:])) for r in tracks]
    video = [int(r[0]) for r in tracks]
    for label, records in (("client", states), ("render", frames)):
        require(records, f"no {label} samples")
        for row in records:
            if row not in by_state:
                raise ValueError(f"{name}: {label} mismatch at tick {row[0]}, slow {row[5]}, film {row[16]}: {row}")
        require(all(by_state[a] < by_state[b] for a, b in zip(records, records[1:])), f"{label} order")
        require(records[0][0] <= 0 and any(r[0] == end and r[31:33] == finish[32:34] for r in records),
                f"{label} countdown or finishing blow missing")
    # A KO can be held across several slow subframes with identical HP.
    # Require the first published result, not just a later subframe of its tick.
    first_result = next(i for i, row in enumerate(plan) if row[12] >= 0)
    require(any(by_state[row] == first_result for row in frames), "missing first result frame")
    require(all(a < b for a, b in zip(video, video[1:])), "render clock")
    encoded = dict(v.split("=", 1) for v in one("encoded"))
    count, unique, gap, last, no_buffer = (int(encoded[k]) for k in
                                          ("frames", "unique", "largestGap", "last", "noBuffer"))
    require(encoded["code"] == "0" and count == last + 1 and count >= unique >= len(video), "encoder")
    if require_server:
        require(no_buffer == 0, f"encoder starved {no_buffer} times")
    spans = [tuple(map(int, span.split("-"))) for span, in entries("video gap")]
    require(all(0 <= a < b - 1 <= last - 1 for a, b in spans)
            and all(b <= c for (_, b), (c, _) in zip(spans, spans[1:])), "invalid repeat ranges")
    repeated = {f for a, b in spans for f in range(a + 1, b)}
    require(len(repeated) == count - unique, "unaccounted repeated frames")
    require(video[0] >= 0 and not repeated.intersection(video), "render in a repeated slot")
    require(max([1] + [b - a for a, b in spans]) == gap, "gap log")
    tail = one("tail22")
    final_key = "/".join(str(frames[-1][i]) for i in (0, 5, 16))
    require(tail[2:] == [final_key, "true"] and video[-1] <= int(tail[0]) < count
            and len(video) <= int(tail[1]) <= unique, "missing tail or detached report")
    accepted_end = int(tail[0])
    require(accepted_end not in repeated, "tail in a repeated slot")
    accepted = accepted_end - video[0] + 1 - sum(video[0] <= f <= accepted_end for f in repeated)
    require(int(tail[1]) == accepted, "gap in active spectator view")
    require(by_state[frames[0]] == 0 and by_state[frames[-1]] == len(plan) - 1,
            "rendered endpoints incomplete")
    views = entries("view22")
    require(views == [[str(video[0]), "FOLLOW", "false", "true"]], f"view changed {views}")
    rendered = {row[0] for row in frames}
    cast_ticks = {r[0] for r in plan if r[0] >= 0 and r[0] in r[13:15]}
    missed = set(range(len(plan))) - {by_state[r] for r in states}
    skipped = set(range(len(plan))) - {by_state[r] for r in frames}

    def listed(ids):
        return " ".join(map(str, sorted(ids)))

    return [name, end, len(plan), len(states), len(frames), 0, 0, video[0], video[-1], count, unique, gap,
            listed(cast_ticks - rendered), listed(missed), listed(skipped), listed(missed & skipped),
            "matched", count - unique, no_buffer, views[0][1], frames[0][0], frames[-1][0], len(published) or "",
            len(plan) - by_state[states[-1]] - 1, len(plan) - by_state[frames[-1]] - 1, int(tail[0]), last - int(tail[0])]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--require-server", action="store_true",
                        help="Require a full integrated-server trace, including both endpoints.")
    parser.add_argument("--trial", choices=["b", "d"], default="")
    parser.add_argument("log", type=Path)
    parser.add_argument("plans", type=Path)
    parser.add_argument("names", nargs="+")
    args = parser.parse_args()
    log = args.log.read_text(encoding="utf-8", errors="replace")
    output = csv.writer(sys.stdout, lineterminator="\n")
    output.writerow(["name", "endTick", "planned", "stateTicks", "track", "badState", "badFrame",
                     "startFrame", "endFrame", "encoded", "unique", "maxGap", "missingCast", "missingState"] + EXTRA)
    for name in args.names:
        output.writerow(check(log, args.plans, name, args.require_server, args.trial))


if __name__ == "__main__":
    main()
