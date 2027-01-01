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


def pipeline_summary(run):
    gates = run["gates"]
    attempts = run["attempts"]
    if not gates or not attempts or not run["clips"]:
        raise ValueError("流水线尚未完成")
    build = simulate = record = review = 0.0
    for result in gates.values():
        if result["jar_sha256"] != run["jar_sha256"] or not result["passed"]:
            raise ValueError("分档结果与录制包不匹配")
        build += result["built_at"] - result["started_at"]
        simulate += result["simulated_at"] - result["built_at"]
    for attempt in attempts:
        if attempt["pending"]:
            record += attempt["captured"] - attempt["started"]
        review += attempt["checked"] - attempt["captured"]
    total = run["ready_at"] - run["start"]
    export = run["ready_at"] - attempts[-1]["checked"]
    other = total - build - simulate - record - review - export
    values = {"构建": build, "模拟": simulate, "计划与实机": record, "画面与原声复核": review,
              "导出": export, "启动及复用检查": other}
    if min(values.values()) < -0.001:
        raise ValueError("流水线时钟顺序异常")
    return {"样本就绪": iso(run["ready_at"]), "工具总秒数": round(total, 3),
            "阶段秒数": {name: round(value, 3) for name, value in values.items()},
            "实际录制": [entry["pending"] for entry in attempts if entry["pending"]],
            "版本": run["version"], "包哈希": run["jar_sha256"]}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--run", type=Path, help="直接汇总实机流水线结果目录")
    parser.add_argument("--received", type=stamp)
    parser.add_argument("--implemented", type=stamp)
    parser.add_argument("--validation", type=Path)
    parser.add_argument("--preview", type=Path)
    parser.add_argument("--shared", type=stamp)
    parser.add_argument("--finished", type=stamp, help="默认取运行本命令的本机时间")
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    if args.run:
        run = json.loads((args.run / "run.json").read_text(encoding="utf-8"))
        summary = pipeline_summary(run)
        for clip in run["clips"]:
            if hashlib.sha256((args.run / clip["file"]).read_bytes()).hexdigest() != clip["sha256"]:
                parser.error("输出文件已改变")
        if args.received is not None or args.shared is not None:
            if args.received is None or args.shared is None or not args.received <= run["start"] <= run["ready_at"] <= args.shared:
                parser.error("请提供同轮的收到需求与实际发送时间")
            summary["首次交审秒数"] = round(args.shared - args.received, 3)
            if args.finished is not None:
                if args.finished < args.shared:
                    parser.error("结束时间早于交审")
                summary["整轮秒数"] = round(args.finished - args.received, 3)
        with args.out.open("x", encoding="utf-8") as file:
            json.dump(summary, file, ensure_ascii=False, indent=2)
        print(summary)
        return
    if None in (args.received, args.implemented, args.validation, args.preview, args.shared):
        parser.error("传统记录需 --received --implemented --validation --preview --shared")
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
