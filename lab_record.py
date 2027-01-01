"""Generate a local ArenaProbe script for one repeatable lab action."""
import argparse
import re
from pathlib import Path


def script(name, gold, blue, seed, *, mode="", tick=0, skill="g", distance=None, seconds=8):
    if not all(re.fullmatch("[a-zA-Z0-9]+", item) for item in (name, gold, blue)):
        raise ValueError("场号和机型只接受字母和数字")
    if mode not in ("", "b", "d") or skill not in ("g", "b", "none"):
        raise ValueError("无效选向或施法方")
    if not (0 <= tick < 3000 and 1 <= seconds <= 90 and -2147483648 <= seed <= 2147483647):
        raise ValueError("目标刻、时长或种子越界")
    opening = f"85 /dq lab new {gold} {blue} {seed} {mode}".rstrip()
    jobs = ["1 mute", "1 clear", "1 limit 110", "1 size 1280 720", "1 scale 2", "1 hide 0",
            "2 third 0", "3 angle 0 20", "14 /weather clear 100000", "22 /time set 4500", opening]
    if distance is not None:
        if not 0 < distance < 100:
            raise ValueError("站位距离越界")
        jobs.append(f"115 /dq lab place {-distance/2} 0 {distance/2} 0")
    jobs.extend([f"145 /dq lab seek {tick}", "184 sound", "198 clear", f"210 record {name}"])
    if skill != "none":
        jobs.append(f"230 /dq lab cast {skill}")
    stop = 232 + seconds * 20
    jobs.extend(["232 /dq lab play", "235 clear", f"{stop} endvideo", f"{stop+5} /dq lab status",
                 f"{stop+10} /dq stop", f"{stop+35} quit"])
    return "\n".join(jobs) + "\n"


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("name")
    parser.add_argument("gold")
    parser.add_argument("blue")
    parser.add_argument("seed", type=int)
    parser.add_argument("--mode", choices=["b", "d"], default="")
    parser.add_argument("--tick", type=int, default=0)
    parser.add_argument("--skill", choices=["g", "b", "none"], default="g")
    parser.add_argument("--distance", type=float)
    parser.add_argument("--seconds", type=int, default=8)
    parser.add_argument("--out", type=Path, required=True)
    args = vars(parser.parse_args())
    path = args.pop("out")
    content = script(**args)
    with path.open("x", encoding="utf-8") as file:
        file.write(content)
