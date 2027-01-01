"""Create fresh local 2.9.3 lab inputs from the pinned isolated QA template."""
import argparse
import hashlib
from pathlib import Path
import re
import shutil


def verify(path, expected):
    if hashlib.sha256(path.read_bytes()).hexdigest() != expected:
        raise ValueError(f"模板校验失败 {path}")


def prepare(area, template):
    area, template = area.resolve(), template.resolve()
    if template in area.parents or area == template or area in template.parents:
        raise ValueError("工作目录和模板必须独立")
    build = (area / "project/build.gradle.kts").read_text(encoding="utf-8")
    version = re.search(r'^version = "([\w.-]+)"', build, re.M)[1]
    verify(template / "launchB.py", "b72aab3853d49b30674e921f0dffac4b803342f080a15dd36daa0ab1ec3c9dc4")
    verify(template / "qa/qa_goals.py", "4834c02628ba231d2d66ebacce207ee49f130eb8fd560633bdd1d08e71bcd821")
    probe = template / "proof/ArenaProbe-reuse24.jar"
    verify(probe, "5c75727574cf32bea421c31bb4944586e809c5127af77887dfd82c9b4495d881")
    for path in (area / "qa", area / "launch.py", area / "proof" / probe.name):
        if path.exists():
            raise FileExistsError(path)
    for name in ("tools", "client"):
        folder = template / "qa" / name
        if any(f.is_symlink() or f.is_junction() for f in [folder, *folder.rglob("*")]):
            raise ValueError("模板含外部链接")
    stage = area / "new-qa"
    stage.mkdir()
    for name in ("tools", "client"):
        shutil.copytree(template / "qa" / name, stage / name)
    for name in ("qa_goals.py", "qa.args"):
        source = (template / "qa" / name).read_text(encoding="utf-8")
        if template.as_posix() not in source:
            raise ValueError(f"模板位置不一致 {name}")
        data = source.replace(template.as_posix(), area.as_posix())
        if name == "qa.args":
            data = '"-Dmachinearena.lab=true"\n' + data
        (stage / name).write_bytes(data.encode())
    (stage / "milestones").mkdir()
    (area / "proof").mkdir(exist_ok=True)
    shutil.copyfile(probe, area / "proof" / probe.name)
    launcher = (template / "launchB.py").read_text(encoding="utf-8").replace("2.2.0-preview.27", version)
    (area / "launch.py").write_bytes(launcher.encode())
    stage.rename(area / "qa")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("area", type=Path)
    parser.add_argument("template", type=Path)
    args = parser.parse_args()
    prepare(args.area, args.template)
