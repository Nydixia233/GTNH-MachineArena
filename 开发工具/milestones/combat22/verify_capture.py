"""Verify each isolated ArenaProbe take against the corresponding DecisionAudit frames/film export."""

import argparse
import csv
import re
import sys
from collections import defaultdict
from pathlib import Path


def check(log, directory, name):
    planned = defaultdict(set)
    special = set()
    for line in (directory / (name + ".txt")).read_text(encoding="ascii").splitlines():
        row = tuple(map(int, line.split()))
        tick = row[0]
        planned[tick].add(row[:13])
        if tick >= 0 and tick in row[13:]:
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


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("log", type=Path)
    parser.add_argument("plans", type=Path)
    parser.add_argument("names", nargs="+")
    args = parser.parse_args()
    log = args.log.read_text(encoding="utf-8", errors="replace")
    output = csv.writer(sys.stdout, lineterminator="\n")
    output.writerow(["name", "endTick", "planned", "stateTicks", "track", "badState", "badFrame",
                     "startFrame", "endFrame", "encoded", "unique", "maxGap", "missingCast", "missingState"])
    for name in args.names:
        output.writerow(check(log, args.plans, name))


if __name__ == "__main__":
    main()
