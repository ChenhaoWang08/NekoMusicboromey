"""Read the extended million-track Eval/Spread logs. No benchmark is launched by this script."""
import argparse
import csv
import hashlib
import re
from collections import Counter
from pathlib import Path

from summarize import read_run, require, score, signature, subsets, summarize, title_counts

SIZE = 1_000_000
SEEDS = (71293, 86471)
ARMS = ("C", "And", "E", "F")
EDITS = ("replace", "delete", "insert", "transpose")
OUT = Path(__file__).resolve().parents[1] / "evidence" / "extended"


def save(name, rows):
    with (OUT / (name + ".csv")).open("w", encoding="utf-8", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=rows[0].keys(), lineterminator="\n")
        writer.writeheader()
        writer.writerows(rows)


def aggregate(items, key, stats):
    entry = summarize(items, key, stats)
    # No per-class wall clock was measured. Keep the whole-run QPS separate.
    entry["mix_qps"] = len(items) * 1e9 / stats[1]
    entry["service_qps"] = len(items) * 1e9 / entry["sum_ns"] if entry["sum_ns"] else None
    return entry


def longer(root, arms=("A", "F")):
    folder = root / "longer" / f"a{SIZE}"
    runs, metrics, cases = [], [], []
    expected, counts = None, None
    for arm in arms:
        run, stats, batches = read_run(folder / f"{arm}.log", SIZE)
        runs.append(run)
        manifest = [signature(r) for batch in batches.values() for r in batch]
        if expected is not None:
            require(expected == manifest, "A 和 F 原始输入或顺序不同")
        expected = manifest
        if counts is None:
            counts = title_counts(folder / "music.sqlite", batches["quality"])
        for tag, batch in batches.items():
            for r in batch:
                r["same_title_n"] = counts.get(r["query"])
                r["exact_unique"] = int(r["type"] == "exact" and r["same_title_n"] == 1 and r["query"] != "520")
            groups = subsets(batch)
            if tag in {"warm1", "warm4"}:
                groups["other"] = [r for r in batch if r["type"] not in ("exact", "prefix", "fuzzy")]
                require(len(batch) == 512 and all(len(groups[g]) == 128 for g in ("exact", "prefix", "fuzzy", "other")),
                        f"{arm} {tag} 应为 16 个查询重复 32 次，四类各 128 条")
            metrics.extend(aggregate(group, key, stats[tag]) for key, group in groups.items())
            cases.extend(batch)
    return runs, metrics, cases


def is_edit(original, query, kind):
    """Mirror Spread.java at the Unicode code-point level, including swaps of equal characters."""
    for i in range(len(original) - 1):
        a, b = original[i:i+2]
        changed = {"replace": ("q" if a != "q" else "v") + b, "delete": b,
                   "insert": "q" + a + b, "transpose": b + a}
        if original[:i] + changed[kind] + original[i+2:] == query:
            return True
    return False


def read_spread(root, seed, arm):
    path = root / f"s{seed}-{arm}.log"
    raw = path.read_bytes()
    text = raw.decode("utf-8")
    require(not re.search(r"Exception in thread|Caused by:|Command terminated|(?:^|\s)ERROR\b", text, re.M),
            f"{path.name} 异常退出")
    blocks = [line.split("\t") for line in text.splitlines() if line.startswith("STATS\t")]
    require(len(blocks) == 1 and blocks[0][:2] == ["STATS", "spread"], f"{path.name} 缺 STATS 或 STATS 重复")
    n, wall, cpu = map(int, blocks[0][2:])
    require(n == 512 and wall > 0 and cpu >= 0, f"{path.name} STATS 异常")
    rows = []
    for line in text.splitlines():
        if not line.startswith("ROW\t"):
            continue
        values = line.split("\t")[1:]
        i = len(rows)
        kind = EDITS[(i // 2) % 4] if i % 2 else "exact"
        require(len(values) == 9 and values[:4] == ["spread", str(i), "S", kind],
                f"{path.name} 第 {i} 项标签或顺序错误")
        if kind != "exact":
            values[3] = "fuzzy"  # Use the same top-10 success rule as Eval, then restore the original label.
        row = score(SIZE, arm, values)
        original = rows[-1]["query"] if i % 2 else row["query"]
        if i % 2:
            require(rows[-1]["expected"] == row["expected"] and is_edit(original, row["query"], kind),
                    f"{path.name} 第 {i} 项目标 ID 或变换不匹配")
        row.update(seed=seed, pair=i//2, type=kind, original=original,
                   unchanged_swap=int(kind == "transpose" and original == row["query"]))
        rows.append(row)
    require(len(rows) == n and len({r["expected"] for r in rows}) == 256, f"{path.name} 输入缺失或重复")
    run = dict(arm=arm, seed=seed, n=n, wall_ns=wall, cpu_ns=cpu,
               log_sha256=hashlib.sha256(raw).hexdigest())
    return run, rows


def spread_groups(rows):
    yield "all", rows
    for kind in ("exact", *EDITS):
        yield kind, [r for r in rows if r["type"] == kind]
    errors = [r for r in rows if r["type"] != "exact"]
    yield "fuzzy", errors
    yield "fuzzy_changed", [r for r in errors if not r["unchanged_swap"]]
    yield "transpose_changed", [r for r in errors if r["type"] == "transpose" and not r["unchanged_swap"]]
    unchanged = [r for r in errors if r["unchanged_swap"]]
    if unchanged:
        yield "transpose_unchanged", unchanged


def spread(root):
    runs, metrics, cases = [], [], []
    reference = {}
    for arm in ARMS:
        combined, clocks = [], Counter()
        for seed in SEEDS:
            run, rows = read_spread(root, seed, arm)
            manifest = list(map(signature, rows))
            require(reference.setdefault(seed, manifest) == manifest, f"{seed} 方案间输入不一致")
            runs.append(run)
            combined.extend(rows)
            clocks.update({k: run[k] for k in ("n", "wall_ns", "cpu_ns")})
        cases.extend(combined)
        for seed in (*SEEDS, "all"):
            batch = combined if seed == "all" else [r for r in combined if r["seed"] == seed]
            clock = clocks if seed == "all" else next(r for r in runs if r["arm"] == arm and r["seed"] == seed)
            stats = clock["n"], clock["wall_ns"], clock["cpu_ns"]
            for key, items in spread_groups(batch):
                row = aggregate(items, key, stats)
                row.update(seed=seed, unchanged_swaps=sum(r["unchanged_swap"] for r in items),
                           distinct_ids=len({r["expected"] for r in items}))
                metrics.append(row)
    return runs, metrics, cases


def report(heat, probes):
    lines = ["""# 百万行补充对照

**MEASURED · SIMULATED 数据。** 使用与主实验相同的百万行模拟库。复跑命令见 [基准说明](../../bench/README.md)。独立报告复算可执行 `python3 -B docs/music_search_optimization/bench/extended.py "$ROOT"`。脚本在其相邻的 `../evidence/extended` 下生成统计文件。原始日志须齐全，输入清单、行号、计数和编辑类型必须一致。

## 增加热轮样本

`longer.csv` 保留各层百分位、质量及吞吐，`longer-cases.csv` 保留逐项 Top-10、目标、规则及耗时，`longer-runs.csv` 保留 FIRST 和进程计量。A、F 分别调用一次 Eval，各将混合查询篮子重复 32 次，每轮 16 个输入 × 32 次。warm1 与 warm4 分别为一线程与四线程。精确、前缀、错字和其余各 128 次，每类各 4 种输入。剩余一类含 1 个别名、2 个中缀和 1 个负例。重复查询只能描述这一固定混合负载，不能当作独立抽取的 512 种输入。计时包括未通过项，分位数使用最近秩。

仅 `all` 有 STATS 整轮墙钟，`qps` 等于总样本数除以总墙钟秒数。`mix_qps` 是各类在同一混合轮中的完成数除以总墙钟秒数，可按互斥分类相加。`service_qps` 是各样本平均耗时的倒数，不代表单独对这一类别压测的吞吐或并发吞吐。

| 方案 | 轮次 | 类别 | n | 通过 | P50 ms | P95 ms | P99 ms | 混合负载完成数 / 秒 |
| --- | --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |"""]
    for r in heat:
        if r["tag"] in {"warm1", "warm4"} and r["subset"] in {"all", "exact", "prefix", "fuzzy", "other"}:
            lines.append(f"| {r['arm']} | {r['tag']} | {r['subset']} | {r['n']} | {r['passed']} | "
                         f"{r['p50_ms']:.3f} | {r['p95_ms']:.3f} | {r['p99_ms']:.3f} | {r['mix_qps']:.1f} |")
    lines += ["""
## 分散抽样及单次编辑

`spread.csv` 按种子和方案汇总，`spread-cases.csv` 逐项保留配对原名、实际输入、预期 ID、实际前十、通过状态、原始纳秒及 `unchanged_swap`。`spread-runs.csv` 提供每个日志的 STATS 及摘要。C、And、E 共用候选索引，分别试单探针、无结果后增加组合探针、优先组合探针。F 调用集成处理器。

每个种子按 ID 分段取 256 条带后缀的标题，原文要求首位正确，替换、删除、插入和相邻换位各 64 条，要求目标在前十。`fuzzy` 保留所有变换，`fuzzy_changed` 单列实际发生字符变化的输入。`transpose_unchanged` 表示交换了两个相同码点，仍留在原始样本和前一分母中。`seed=all` 合并两轮原始观察重算分位数，用两次 STATS 的总请求数除以墙钟之和计算吞吐。重复 ID 仍按抽样次数计，`distinct_ids` 单列去重数。这些标签来自模拟生成规则。

| 方案 | 种子 | 编辑请求 | 去重 ID | 换位未变 | 全部编辑 R@10 | 有效编辑通过 | 有效编辑 R@10 |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |"""]
    valid = {(r["arm"], r["seed"]): r for r in probes if r["subset"] == "fuzzy_changed"}
    for r in probes:
        if r["subset"] == "fuzzy":
            v = valid[r["arm"], r["seed"]]
            lines.append(f"| {r['arm']} | {r['seed']} | {r['n']} | {r['distinct_ids']} | {r['unchanged_swaps']} | "
                         f"{r['recall10']:.2%} | {v['passed']}/{v['n']} | {v['recall10']:.2%} |")
    (OUT / "README.md").write_text("\n".join(lines) + "\n", encoding="utf-8")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("root", type=Path)
    root = parser.parse_args().root
    heats = longer(root)
    probes = spread(root)
    OUT.mkdir(parents=True, exist_ok=True)
    for prefix, (runs, metrics, cases) in (("longer", heats), ("spread", probes)):
        save(prefix + "-runs", runs)
        save(prefix + "-cases", cases)
        save(prefix, metrics)
        print(f"{prefix}: {len(runs)} runs, {len(cases)} observations, {len(metrics)} groups")
    report(heats[1], probes[1])


if __name__ == "__main__":
    main()
