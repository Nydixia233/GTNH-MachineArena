"""Summarize a request using explicit user-facing milestones and actual build/preview logs."""
import argparse
from datetime import datetime
import hashlib
import json
from pathlib import Path
import time


def stamp(value):
    dt = datetime.fromisoformat(value.replace("Z", "+00:00"))
    if dt.tzinfo is None:
        raise argparse.ArgumentTypeError("时间须带时区，例如 2027-01-01T10:00:00+08:00")
    return dt.timestamp()


def iso(seconds):
    return datetime.fromtimestamp(seconds).astimezone().isoformat(timespec="milliseconds")


def summarize(request, implemented, result, preview, shared, finished):
    if not result["passed"] or not preview["clips"]:
        raise ValueError("缺通过的验证或首份可审短片")
    steps = [
        ("收到需求", request),
        ("完成实现", implemented),
        ("开始构建", result["started_at"]),
        ("完成构建", result["built_at"]),
        ("完成模拟", result["simulated_at"]),
        ("开始预览", preview["started_at"]),
        ("样本就绪", preview["ready_at"]),
        ("首次交审", shared),
        ("结束交付", finished),
    ]
    rows = []
    previous = request
    for name, instant in steps:
        if instant < previous:
            raise ValueError(f"{name} 早于上一节点，请核对同一轮的日志和时区")
        rows.append(dict(name=name, at=iso(instant), delta_seconds=round(instant-previous, 3)))
        previous = instant
    return dict(tier=result["tier"], version=result["version"], jar_sha256=result["jar_sha256"],
                first_review_seconds=round(shared-request, 3), total_seconds=round(finished-request, 3),
                milestones=rows)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--received", type=stamp, required=True)
    parser.add_argument("--implemented", type=stamp, required=True)
    parser.add_argument("--validation", type=Path, required=True)
    parser.add_argument("--preview", type=Path, required=True)
    parser.add_argument("--shared", type=stamp, required=True)
    parser.add_argument("--finished", type=stamp, help="默认取运行本命令的本机时间")
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    result = json.loads((args.validation / "result.json").read_text(encoding="utf-8"))
    preview = json.loads((args.preview / "preview.json").read_text(encoding="utf-8"))
    primary = json.loads((args.preview / "after/events.json").read_text(encoding="utf-8"))
    if primary["sha256"] != result["jar_sha256"]:
        parser.error("交审样本与模拟包不同")
    for clip in preview["clips"]:
        data = (args.preview / clip["file"]).read_bytes()
        if hashlib.sha256(data).hexdigest() != clip["sha256"]:
            parser.error("交审媒体校验失败")
    report = summarize(args.received, args.implemented, result, preview, args.shared, args.finished or time.time())
    with args.out.open("x", encoding="utf-8") as stream:
        json.dump(report, stream, ensure_ascii=False, indent=2)
    print("首次交审", report["first_review_seconds"], "秒，整轮", report["total_seconds"], "秒")


if __name__ == "__main__":
    main()
