"""Replay a 2.1.0 prefix, then exchange the laser policy at one combat tick.

Run from the repository root. The Java overlay is compiled in a fresh output
directory. Nothing generated here belongs in either the game or the dev jar.
"""
import argparse
import csv
import os
import subprocess
from pathlib import Path

PACKAGE = "cn.aivideo.machinearena"
SRC = Path("src/main/java/cn/aivideo/machinearena")
TOOLS = Path(__file__).resolve().parent
BASE = "217a537d44756776c60e4371fefa346f85a09b32"


def baseline(name):
    data = subprocess.check_output(["git", "show", f"{BASE}:{SRC.as_posix()}/{name}.java"])
    return data.decode("utf-8").replace("Pilot", "OldPilot").replace("Avoidance", "OldAvoidance")


def replace_once(body, before, after):
    if body.count(before) != 1:
        raise ValueError(f"Recheck the QA overlay for {before!r}")
    return body.replace(before, after)


def overlay(output):
    # Allow the adapter to transfer course / movement timers and an ongoing
    # dodge. Old and new planners share the same bodies, clocks and RNGs.
    for name in ("Pilot", "Avoidance"):
        code = baseline(name).replace("private ", "")
        (output / f"Old{name}.java").write_text(code, encoding="utf-8")
    for name in ("Avoidance", "LaserPlan"):
        code = (SRC / f"{name}.java").read_text(encoding="utf-8").replace("private ", "")
        (output / f"{name}.java").write_text(code, encoding="utf-8")
    pilot = (SRC / "Pilot.java").read_text(encoding="utf-8")
    pilot = replace_once(pilot, "    Pilot(Movement body) {", """    private final OldPilot previous;
    private final int change;

    Pilot(Movement body) {
        previous = new OldPilot(body);
        change = body.kind == Machine.LASER ? Integer.getInteger("change", Integer.MAX_VALUE)
            : Integer.MAX_VALUE;""")
    pilot = replace_once(pilot, "        rival.read(enemy, tick);", """        rival.read(enemy, tick);
        coordinated &= tick >= change;
        if (tick == change) {
            turn = previous.turn;
            flank = previous.flank;
            variation = previous.variation;
            avoidance.reaction = previous.avoidance.reaction;
            avoidance.moveX = previous.avoidance.moveX;
            avoidance.moveZ = previous.avoidance.moveZ;
            avoidance.walkTicks = previous.avoidance.walkTicks;
            laser.burst = previous.burst;
            laser.rest = previous.rest;
            laser.crossing = previous.escape;
            laser.crossRest = previous.circleDelay;
        }""")
    pilot = replace_once(pilot, "        double center = -body.x", """        if (tick < change) {
            previous.steer(self, enemy, gap, tick);
            return;
        }
        double center = -body.x""")
    (output / "Pilot.java").write_text(pilot, encoding="utf-8")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("old_dev", type=Path)
    parser.add_argument("new_dev", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    dest = args.output.resolve()
    dest.mkdir()
    overlay(dest)
    audits = [TOOLS / "DecisionAudit.java", TOOLS / "Choices.java"]
    compiler = ["javac", "--release", "8", "-Xlint:-options", "-encoding", "UTF-8"]
    subprocess.run([*compiler, "-cp", args.new_dev, "-d", dest, *dest.glob("*.java"), *audits], check=True)
    original = dest / "original"
    original.mkdir()
    subprocess.run([*compiler, "-cp", args.old_dev, "-d", original, audits[0]], check=True)

    def run(name, pair, change=4000, old=False, report="DecisionAudit"):
        path = dest / (name + ".csv")
        classes, jar = (original, args.old_dev) if old else (dest, args.new_dev)
        cp = os.pathsep.join((str(classes), str(jar)))
        with path.open("xb") as out:
            subprocess.run(["java", "-Dfile.encoding=UTF-8", f"-Dchange={change}", "-cp", cp,
                            f"{PACKAGE}.{report}", *pair, "467"], stdout=out, check=True)
        with path.open(encoding="utf-8", newline="") as stream:
            return list(csv.DictReader(stream))

    with (dest / "summary.csv").open("x", encoding="utf-8", newline="") as out:
        writer = csv.writer(out, lineterminator="\n")
        writer.writerow(["side", "change", "checkedRows", "tick", "gap", "seenEU", "seenCast", "order",
                         "casting", "hp", "energy", "dodge", "loss", "interrupted", "stun",
                         "laserFired", "hammerHp", "hammerLoss", "endTick"])
        for side, pair, cuts in [
            ("H", ("hammer", "laser"), [286, 990, 1618, 1624, 1633, 1637, 1638, 1927, 1928]),
            ("R", ("laser", "hammer"), [171, 741, 1299, 1858]),
        ]:
            old = run(side + "-baseline", pair, old=True)
            assert old == run(side + "-no-change", pair), "Overlay differs from baseline"
            for cut in cuts:
                tag = f"{side}-{cut}"
                state = run(tag, pair, cut)
                actions = run(tag + "-orders", pair, cut, report="Choices")
                prefix = sum(int(r["tick"]) < cut for r in old)
                assert state[:prefix] == old[:prefix] and int(state[prefix]["tick"]) == cut
                assert len(state) == len(actions)
                for index, (r, a) in enumerate(zip(state[prefix:], actions[prefix:]), start=prefix):
                    assert r["tick"] == a["tick"] and r["side"] == a["side"]
                    tick = int(r["tick"])
                    if tick > cut + 48 or r["machine"] != "laser":
                        continue
                    hammer = state[index ^ 1]
                    assert hammer["tick"] == r["tick"] and hammer["machine"] == "hammer"
                    event = a["order"] in ("SPECIAL", "LETHAL", "FINISH") or a["fired"] == a["tick"]
                    if tick != cut and a["loss"] == hammer["loss"] == "0" and not event:
                        continue
                    writer.writerow([side, cut, prefix, tick, a["gap"], a["seenEU"], a["seenCast"], a["order"],
                                     a["cast"], r["hp"], a["eu"], a["dodge"], a["loss"], a["interrupted"],
                                     r["stun"], a["fired"], hammer["hp"], hammer["loss"], state[-1]["tick"]])
            print(side, len(old), "baseline rows identical,", len(cuts), "prefixes checked")


if __name__ == "__main__":
    main()
