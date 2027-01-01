"""校对本地对话原文与必读索引。独立于各版战斗源码。"""
import argparse
import hashlib
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DOC = ROOT / "开发管理"
INDEX = DOC / "11-方案与长对话索引.md"
ARCHIVE = ROOT / "参考资料/对话原文"


def check_collaboration():
    message = (ARCHIVE / "2026-12-31-05-多代理并行开发与隔离规范原文.md").read_text(encoding="utf-8")
    heading = "## 多代理并行开发与隔离规范"
    original = message[message.index(heading):].rstrip()
    agents = (ROOT / "AGENTS.md").read_text(encoding="utf-8")
    if agents.count(heading) != 1 or original not in agents:
        raise ValueError("AGENTS.md 协作规范须与授权来文逐字一致且只出现一次")
    sections = re.split(r"^### ", original, flags=re.M)[1:]
    sizes = [5, 8, 4, 5, 5]
    if len(sections) != len(sizes):
        raise ValueError("协作规范应有五节")
    for section, size in zip(sections, sizes):
        numbers = re.findall(r"^(\d+)\. ", section, re.M)
        if list(map(int, numbers)) != list(range(1, size + 1)):
            raise ValueError(f"协作条款编号有误 {section.splitlines()[0]}")
    print("AGENTS.md 与来文一致，协作条款 5、8、4、5、5，共 27 条。")


def check_archive(local=False):
    for path in (ROOT / "AGENTS.md", DOC / "02-当前开发进度.md"):
        if INDEX.name not in path.read_text(encoding="utf-8"):
            raise ValueError(f"{path.name} 缺少必读对话索引")

    recorded = set()
    full_texts = set()
    local_archive = ROOT / ".local" / ARCHIVE.relative_to(ROOT)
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
        if "本机全文" in status:
            full = re.search(r"本机全文 SHA-256 `([a-f0-9]{64})`", status)
            if not full or full[1] == checksum:
                raise ValueError(f"索引第 {number} 行应分别登记公开节选和本机全文摘要")
            source = local_archive / path.name
            if local and (not source.is_file() or hashlib.sha256(source.read_bytes()).hexdigest() != full[1]):
                raise ValueError(f"{path.name} 本机全文缺失或校验不符")
            full_texts.add(source)
        recorded.add(path)

    missing = {path for path in ARCHIVE.iterdir() if path.is_file()} - recorded
    if not recorded or missing:
        raise ValueError(f"索引为空或有未登记的对话原文 {sorted(missing)}")
    if local:
        missing = set(local_archive.glob("*.md")) - full_texts
        if missing:
            raise ValueError(f"未登记的本机全文 {sorted(missing)}")
        print(f"已核对 {len(full_texts)} 份独立保存的本机全文。")
    print(f"已核对必读入口和 {len(recorded)} 份对话记录、状态栏、SHA-256。")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--local", action="store_true", help="同时核对本机单独保存的完整原文")
    check_archive(parser.parse_args().local)
    check_collaboration()
