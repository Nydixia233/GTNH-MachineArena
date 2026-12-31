"""校对本地对话原文与必读索引。独立于各版战斗源码。"""
import hashlib
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DOC = ROOT / "开发管理"
INDEX = DOC / "11-方案与长对话索引.md"
ARCHIVE = ROOT / "参考资料/对话原文"


def check_archive():
    for path in (ROOT / "AGENTS.md", DOC / "02-当前开发进度.md"):
        if INDEX.name not in path.read_text(encoding="utf-8"):
            raise ValueError(f"{path.name} 缺少必读对话索引")

    recorded = set()
    for number, line in enumerate(INDEX.read_text(encoding="utf-8").splitlines(), 1):
        if not re.match(r"^\| \d{4}-", line):
            continue
        date, link, status, checksum = (value.strip() for value in line.strip("|").split("|"))
        match = re.fullmatch(r"\[[^]]+\]\(([^)]+)\)", link)
        if not match or not status:
            raise ValueError(f"索引第 {number} 行缺原文或确认状态")
        path = (DOC / match.group(1)).resolve()
        if path.parent != ARCHIVE or path in recorded or not path.name.startswith(date[:10]):
            raise ValueError(f"索引第 {number} 行原文路径、日期或重复登记有误")
        content = path.read_bytes()
        if not content.decode("utf-8-sig").strip() or hashlib.sha256(content).hexdigest() != checksum:
            raise ValueError(f"{path.name} 为空或校验不符，复查原文与变更记录")
        recorded.add(path)

    missing = {path for path in ARCHIVE.iterdir() if path.is_file()} - recorded
    if not recorded or missing:
        raise ValueError(f"索引为空或有未登记的对话原文 {sorted(missing)}")
    print(f"已核对必读入口和 {len(recorded)} 份本地对话原文、状态栏、SHA-256。")


if __name__ == "__main__":
    check_archive()
