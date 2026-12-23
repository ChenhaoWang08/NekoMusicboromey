"""Summarize Eval.java logs. Standard library only, Python 3.9+."""
import argparse
import csv
import hashlib
import math
from pathlib import Path
import re
import sqlite3
import sys
from collections import Counter
from statistics import fmean

OUT = Path(__file__).resolve().parents[1] / "evidence"
ARMS = "ABCDEF"
TAGS = ("quality", "warm1", "warm4")
EMPTY = {"negative", "empty", "long"}
FIRST_ONLY = {"exact", "normalized", "id", "short"}
WARM = ("小苹果", "Rage Your Dream", "5:20", "Sunflower", "小苹", "Rage Your", "Sunflow", "5:2",
        "Rgae Your Dream", "小苹菓", "Sunflawer", "Rage Your Drem", "RYD", "苹果", "Your Dream", "Qzxvj4476")
QUALITY_TYPES = dict(exact=46, normalized=8, prefix=4, infix=3, fuzzy=41, alias=7, combo=2,
                     lyrics=1, duplicate=1, short=1, long=1, empty=1, id=1, negative=15)
RESOURCES = dict(rss_bytes="maximum resident set size", peak_bytes="peak memory footprint",
                 page_reclaims="page reclaims", page_faults="page faults", block_in="block input operations",
                 block_out="block output operations", swaps="swaps")


def require(condition, message):
    if not condition:
        raise ValueError(message)


def parse_ids(raw, size):
    ids = tuple(map(int, raw.split(","))) if raw else ()
    require(len(ids) == len(set(ids)) and all(1 <= x <= size for x in ids), "ID 重复或超出模拟库范围")
    return ids


def score(size, arm, values):
    tag, i, group, kind, query, expected, ns, actual, total = values
    expected_ids = parse_ids("" if expected == "-" else expected, size)
    ids = parse_ids(actual, size)
    require(kind in QUALITY_TYPES and (kind in EMPTY) == (not expected_ids), "类型或预期 ID 无效")
    require(len(expected_ids) == (3 if kind == "duplicate" else int(kind not in EMPTY)), "预期数量异常")
    require(0 <= int(total) <= 50 and len(ids) == min(int(total), 10) and int(ns) >= 0, "结果数或计时异常")
    require(kind != "long" or query == "z×4096", "超长查询与 Eval 不同")
    row = dict(size=size, arm=arm, tag=tag, i=int(i), group=group, type=kind, query=query,
               codepoints=4096 if kind == "long" else len(query), expected=expected,
               top10=actual, total=int(total), ns=int(ns))
    if expected_ids:
        ranks = [i for i, x in enumerate(ids, 1) if x in expected_ids]
        rank = min(ranks, default=0)
        if kind in FIRST_ONLY:
            rule, passed = "FIRST", rank == 1
        elif kind == "duplicate":
            rule, passed = "ALL@10", len(ranks) == len(expected_ids)
        else:
            rule, passed = "ANY@10", bool(rank)
        dcg = sum(1 / math.log2(r + 1) for r in ranks)
        ideal = sum(1 / math.log2(r + 1) for r in range(1, min(len(expected_ids), 10) + 1))
        row.update(rank=rank or None, top1=int(rank == 1),
                   recall5=sum(r <= 5 for r in ranks) / len(expected_ids), recall10=len(ranks) / len(expected_ids),
                   mrr10=1 / rank if rank else 0, ndcg10=dcg / ideal, fp=None)
    else:
        rule, passed = "EMPTY", int(total) == 0
        row.update(rank=None, top1=None, recall5=None, recall10=None, mrr10=None, ndcg10=None, fp=int(not passed))
    row.update(rule=rule, verdict="PASS" if passed else "FAIL")
    return row


def signature(row):
    return tuple(row[k] for k in ("group", "type", "query", "expected"))


def read_run(path, size):
    arm = path.stem
    raw = path.read_bytes()
    text = raw.decode("utf-8")
    require(not re.search(r"Exception in thread|Caused by:|Command terminated|(?:^|\s)ERROR\b", text, re.M),
            "程序输出异常或 ERROR，请核对原日志")
    stats, batches = {}, {tag: [] for tag in TAGS}
    run = dict(size=size, arm=arm)
    for line_no, line in enumerate(text.splitlines(), 1):
        fields = line.split("\t")
        try:
            if fields[0] == "FIRST":
                _, ns, first = fields
                require(not stats and "first_ns" not in run and int(ns) > 0, "FIRST 缺失或重复")
                require(first.startswith("[") and first.endswith("]"), "FIRST 结果格式错误")
                ids = parse_ids(first[1:-1].replace(" ", ""), size)
                require(len(ids) <= 50, "首次结果过多")
                run.update(first_ns=int(ns), first_ms=int(ns) / 1e6, first_ids=",".join(map(str, ids)))
            elif fields[0] == "STATS":
                _, tag, count, wall, cpu = fields
                require(tag in TAGS and tag not in stats and int(count) > 0 and int(wall) > 0 and int(cpu) >= 0,
                        "STATS 标签、计时或数量异常")
                stats[tag] = (int(count), int(wall), int(cpu))
            elif fields[0] == "ROW":
                row = score(size, arm, fields[1:])
                tag = row["tag"]
                require(tag in stats and row["i"] == len(batches[tag]), "ROW 标签或行号不连续")
                batches[tag].append(row)
        except (ValueError, IndexError, KeyError) as err:
            raise ValueError(f"第 {line_no} 行解析失败，{err}") from err
    require("first_ns" in run and tuple(stats) == TAGS, "缺 FIRST 或 STATS 阶段")
    for tag, rows in batches.items():
        require(stats[tag][0] == len(rows), f"{tag} 实际 {len(rows)} 行，应有 {stats[tag][0]} 行")
    quality = batches["quality"]
    require(Counter(r["group"] for r in quality) == dict(A=6, B=8, C=6, D=7, E=33, H=72)
            and Counter(r["type"] for r in quality) == QUALITY_TYPES, "quality 的分组或类型与 132 项清单不符")
    warm = batches["warm1"]
    reps, extra = divmod(len(warm), len(WARM))
    require(not extra and Counter(r["query"] for r in warm) == {q: reps for q in WARM}, "warm1 篮子不完整")
    require(set(map(signature, warm)) <= set(map(signature, quality)), "热轮与质量集的标签不一致")
    require(list(map(signature, warm)) == list(map(signature, batches["warm4"])), "warm4 与 warm1 顺序或数量不同")
    timing = re.findall(r"^\s*([\d.]+)\s+real\s+([\d.]+)\s+user\s+([\d.]+)\s+sys\s*$", text, re.M)
    require(len(timing) == 1, "缺少或重复 time -l 计时")
    run.update(zip(("real_s", "user_s", "sys_s"), map(float, timing[0])))
    for key, label in RESOURCES.items():
        values = re.findall(r"^\s*(\d+)\s+" + label + r"\s*$", text, re.M)
        require(len(values) == 1, "缺少或重复 time -l 资源行 " + label)
        run[key] = int(values[0])
    run["log_sha256"] = hashlib.sha256(raw).hexdigest()
    return run, stats, batches


def title_counts(db, quality):
    titles = sorted({r["query"] for r in quality if r["type"] in {"exact", "duplicate", "short"}})
    # The benchmark creates the fixture once, then uses a separate file per candidate index.
    conn = sqlite3.connect(db.resolve().as_uri() + "?mode=ro&immutable=1", uri=True)
    try:
        sql = f"SELECT title,count(*) FROM music WHERE title IN ({','.join('?' * len(titles))}) GROUP BY title"
        counts = dict(conn.execute(sql, titles))
    finally:
        conn.close()
    require(counts.keys() == set(titles), "模拟主库缺少预期标题")
    return counts


def length_group(n):
    if n <= 2:
        return f"len_{n}"
    if n <= 5:
        return "len_3_5"
    if n <= 10:
        return "len_6_10"
    if n <= 20:
        return "len_11_20"
    return "len_21_plus"


def subsets(rows):
    groups = {"all": rows}
    for r in rows:
        group, kind = r["group"], r["type"]
        keys = [kind, group, length_group(r["codepoints"])]
        if group in "ABCD":
            keys.append("required27")
        if group == "H":
            keys.append(f"H_{kind}")
        if kind in EMPTY:
            keys.append("no_result")
        if r["exact_unique"]:
            keys.append("exact_unique")
        for k in keys:
            groups.setdefault(k, []).append(r)
    return groups


def summarize(rows, subset, stats):
    result = {k: rows[0][k] for k in ("size", "arm", "tag")}
    n = len(rows)
    positive = [r for r in rows if r["fp"] is None]
    negative_n = n - len(positive)
    passed = sum(r["verdict"] == "PASS" for r in rows)
    result.update(subset=subset, n=n, passed=passed, failed=n-passed, pass_rate=passed/n,
                  positive_n=len(positive), negative_n=negative_n)
    for name in ("top1", "recall5", "recall10", "mrr10", "ndcg10"):
        result[name] = fmean(r[name] for r in positive) if positive else None
    fp = sum(r["fp"] or 0 for r in rows)
    result.update(fp=fp, fpr=fp / negative_n if negative_n else None)
    ns = sorted(r["ns"] for r in rows)
    for p in (50, 95, 99):
        result[f"p{p}_ms"] = ns[math.ceil(n * p / 100) - 1] / 1e6
    result.update(max_ms=ns[-1]/1e6, sum_ns=sum(ns), wall_ns=None, cpu_ns=None, qps=None, cpu_pct=None)
    if subset == "all":
        count, wall, cpu = stats
        result.update(wall_ns=wall, cpu_ns=cpu, qps=count*1e9/wall, cpu_pct=cpu*100/wall)
    result["small_n"] = int(n < 100)
    return result


def save_csv(name, rows):
    with (OUT / (name + ".csv")).open("w", encoding="utf-8", newline="") as f:
        if rows:
            writer = csv.DictWriter(f, fieldnames=rows[0].keys(), lineterminator="\n")
            writer.writeheader()
            writer.writerows(rows)


def pct(n):
    return "—" if n is None else f"{n:.2%}"


def write_cases(rows):
    text = ["# 逐项检查结果", "",
            "每个规模、每个方案各列出 132 项 quality 查询。热轮原始结果和纳秒计时见 [cases.csv](cases.csv)。"
            "固定目标按模拟库真实 ID 标注。FIRST 要求首位，ANY@10 要求前十命中，ALL@10 要求前十覆盖全部目标，"
            "EMPTY 要求结果总数为零。∅ 表示空内容，z×4096 表示连续 4096 个小写 z。", ""]
    for r in rows:
        if r["tag"] != "quality":
            continue
        if r["i"] == 0:
            text += [f"## {r['size']:,} 首 · 方案 {r['arm']}", "",
                     "| 序号 | 组别 / 标签 | 查询 | 预期规则与 ID | 实际前十 ID | 结果 |",
                     "| ---: | --- | --- | --- | --- | --- |"]
        query = r["query"].replace("|", r"\|") or "∅"
        expected = f"{r['rule']} {r['expected']}" if r["rule"] != "EMPTY" else "EMPTY"
        text.append(f"| {r['i']} | {r['group']} / {r['type']} | `{query}` | {expected} | "
                    f"{r['top10'] or '∅'} | {r['verdict']} |")
        if r["i"] == 131:
            text.append("")
    (OUT / "cases.md").write_text("\n".join(text), encoding="utf-8")


def write_metrics(metrics, runs, status, counts):
    text = ["""# 日志统计与复算

**MEASURED · SIMULATED 数据。** 数值来自本地 Eval 在固定模拟曲库上的运行。运行版本、硬件、建库和索引更新记录应与主报告一起使用。这里没有生产数据库、真实网络、第三方补库、页面渲染或浏览器计时。

在仓库根目录运行以下命令，`ROOT` 指向本次评测根目录。仅依赖 Python 3.9+ 标准库。

```sh
python3 docs/music_search_optimization/bench/summarize.py "$ROOT"
```

读取 `ROOT/a{规模}/{方案}.log` 和同目录已经完成建库的 `music.sqlite`。请在主库写入完成后运行。脚本只读主库，用于核对同名数。每次重新生成当前目录的下列文件。

- [metrics.csv](metrics.csv) 以 `size,arm,tag,subset` 为键，包含样本量、质量指标、时延及整轮吞吐。分组交叉重叠，不可相加。
- [metrics-runs.csv](metrics-runs.csv) 保留 FIRST、资源原值及日志 SHA-256，[metrics-status.csv](metrics-status.csv) 逐一标明完整、缺失或不合格。
- [cases.csv](cases.csv) 保留各轮每次输入的标签、预期 ID、通过条件、实际前十 ID、完整结果数、原始 ns、首个相关位置及评分。[cases.md](cases.md) 展开全部质量用例。

## 计算规则

1. `quality` 是首次调用之后按固定顺序运行的 132 项，初始化、类加载和预热仍可能影响此轮。`required27` 覆盖 A–D，E 有 33 项，H 由独立种子 91731 产生 36 对精确和错字保留查询。H 有一对重复抽样，按 36 对原样保留。`warm1` 与 `warm4` 分别用 1 和 4 个线程，在同一进程继续运行同一批固定 16 种查询，按种子 20261224 打乱。热轮含重复输入及缓存复用，不能当作独立的新质量样本。
2. `exact`、`normalized`、`id`、`short` 要求预期 ID 排第一。`duplicate` 要求前十同时覆盖 9、10、11。其他正例要求前十含目标。`negative`、`empty`、`long` 要求总数为零。`passed/n` 含全部成功与失败。`520` 按原始标题 ID 5 判定，`5:20` 为 ID 3，主键 520 是另一条记录。`exact_unique` 取 exact 中标题按 SQLite BINARY 比较只有一行且无 520 主键歧义的子集。指定集始终以 ID 4 检验 Sunflower，即使存在同名干扰项。标签给出的 ID 是判分目标，未标注其他同名或相似结果的主观相关性。
3. 排名指标仅对 `positive_n` 个正例取逐查询算术平均。`top1` 为第一名属于预期集的比例。`recall5/recall10` 为前 k 个相关 ID 数除以该查询预期 ID 数。`mrr10` 为首个相关排名的倒数，前十未命中记 0。`ndcg10` 用二元相关性，相关位置 r 贡献 `1/log2(r+1)`，除以把所有预期 ID 放在最前的理想前十得分。`rank` 为空表示无命中或负例。单目标时 Recall@k 等于命中率。
4. `fp` 为应空却有结果的次数。`fpr=fp/negative_n`。`negative` 只计 15 条无关词，`no_result` 还含空串及超长串，合计 17 条。无分母时留空。所有比例为 0–1，只有 `cpu_pct` 为百分数。
5. `exact/prefix/fuzzy` 按 Eval 的输入标签分组，不代表引擎内部实际分支。`len_*` 使用原始 Unicode 码点数，分为 0、1、2、3–5、6–10、11–20 和至少 21，含空白、标点、组合符。`z×4096` 按 4096 计。时延纳入所有成功、未命中及失败判例。升序第 `ceil(p×n)` 个耗时为百分位，ns 除以一百万得到 ms。`small_n=1` 标记少于 100 次，此时 P99 取样本最大值，不能据此推断长期尾延迟。单项质量检查只取一次。
6. `wall_ns` 和 `cpu_ns` 来自每轮 STATS。`qps=n×10⁹/wall_ns`，`cpu_pct=100×cpu_ns/wall_ns`，进程多线程可超过 100%。只对 `all` 填写，日志没有分组墙钟或 CPU 计时。`sum_ns` 是调用耗时总和，并发时可超过墙钟。`first_ns` 含引擎初始化及第一次 Rage Your Dream 查询。没有冲刷系统文件缓存，不代表冷磁盘读取。
7. macOS `time -l` 提供整进程墙钟、用户和内核秒数、最大常驻集 `rss_bytes`、峰值内存占用 `peak_bytes`、页回收、缺页、交换和块输入输出操作次数。操作次数不能换算为磁盘字节，零次也不能说明无文件访问。各轮共享进程，资源值不拆分。
8. 校验 FIRST、三段 STATS、每段行数与序号、ID 范围及重复、期望标签、质量分组数量、热轮篮子及资源尾行。各方案在同一规模下须使用相同清单。缺失的方案明列，部分或异常日志不进入统计，存在无效日志时写出其余完整结果后返回非零状态。单条业务判例 FAIL 会正常纳入数据。日志行完整性检查不能发现引擎内部已吞掉且未记录的异常。

## 日志覆盖

| 规模 | 完整 | 缺失 | 无效 | Sunflower 同名数 |
| ---: | --- | --- | --- | ---: |"""]
    for size in sorted({item["size"] for item in status}):
        def arms(state):
            return " ".join(row["arm"] for row in status if row["size"] == size and row["state"] == state) or "—"
        text.append(f"| {size:,} | {arms('complete')} | {arms('missing')} | {arms('invalid')} | "
                    f"{counts.get(size, {}).get('Sunflower', '—')} |")
    text += ["", "## 质量摘要", "", "| 规模 | 方案 | 通过 | Top-1 | R@5 | R@10 | MRR@10 | NDCG@10 | FP / 应空 |",
             "| ---: | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |"]
    for r in metrics:
        if r["tag"] == "quality" and r["subset"] == "all":
            text.append(f"| {r['size']:,} | {r['arm']} | {r['passed']}/{r['n']} | {pct(r['top1'])} | "
                        f"{pct(r['recall5'])} | {pct(r['recall10'])} | {r['mrr10']:.4f} | "
                        f"{r['ndcg10']:.4f} | {r['fp']}/{r['negative_n']} |")
    text += ["", "## 整轮时延与吞吐", "", "星号表示少于 100 次。首次调用另见进程表。", "",
             "| 规模 | 方案 | 轮次 | n | P50 ms | P95 ms | P99 ms | QPS | CPU % |",
             "| ---: | --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |"]
    for r in metrics:
        if r["subset"] == "all":
            text.append(f"| {r['size']:,} | {r['arm']} | {r['tag']} | {r['n']}{'*' if r['small_n'] else ''} | "
                        f"{r['p50_ms']:.3f} | {r['p95_ms']:.3f} | {r['p99_ms']:.3f} | "
                        f"{r['qps']:.1f} | {r['cpu_pct']:.1f} |")
    text += ["", "## 进程记录", "", "| 规模 | 方案 | 首次 ms | RSS MiB | 峰值 MiB | 缺页 | 块读 | 块写 |",
             "| ---: | --- | ---: | ---: | ---: | ---: | ---: | ---: |"]
    for r in runs:
        text.append(f"| {r['size']:,} | {r['arm']} | {r['first_ms']:.3f} | {r['rss_bytes']/2**20:.1f} | "
                    f"{r['peak_bytes']/2**20:.1f} | {r['page_faults']} | {r['block_in']} | {r['block_out']} |")
    (OUT / "metrics.md").write_text("\n".join(text) + "\n", encoding="utf-8")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("root", type=Path)
    root = parser.parse_args().root
    folders = sorted((int(p.name[1:]), p) for p in root.glob("a*")
                     if p.is_dir() and re.fullmatch("a[1-9][0-9]*", p.name))
    if not folders:
        parser.error("未找到 a{规模} 数据目录")
    runs, metrics, cases, status, counts = [], [], [], [], {}
    for size, folder in folders:
        reference = None
        for arm in [*ARMS, *(["OFF"] if (folder / "OFF.log").exists() else [])]:
            path = folder / f"{arm}.log"
            item = dict(size=size, arm=arm, state="missing", reason="")
            status.append(item)
            if not path.exists():
                print(f"{folder.name}/{path.name} missing", file=sys.stderr)
                continue
            try:
                run, stats, batches = read_run(path, size)
                manifest = [signature(r) for tag in TAGS for r in batches[tag]]
                if reference is not None:
                    require(manifest == reference, "与该规模首个完整方案的输入、顺序或重复次数不同")
                if size not in counts:
                    counts[size] = title_counts(folder / "music.sqlite", batches["quality"])
            except (ValueError, OSError, sqlite3.Error) as exc:
                item.update(state="invalid", reason=str(exc).replace(str(root), "ROOT"))
                print(f"{folder.name}/{path.name} invalid: {item['reason']}", file=sys.stderr)
                continue
            reference = manifest
            item["state"] = "complete"
            runs.append(run)
            for tag, rows in batches.items():
                for row in rows:
                    exact = row["type"] == "exact"
                    row["same_title_n"] = counts[size].get(row["query"])
                    row["exact_unique"] = int(exact and row["same_title_n"] == 1 and row["query"] != "520")
                cases.extend(rows)
                for key, members in subsets(rows).items():
                    metrics.append(summarize(members, key, stats[tag]))
    OUT.mkdir(parents=True, exist_ok=True)
    for name, data in (("metrics-status", status), ("metrics-runs", runs), ("metrics", metrics), ("cases", cases)):
        save_csv(name, data)
    write_metrics(metrics, runs, status, counts)
    write_cases(cases)
    print(f"{len(runs)} complete runs, {len(cases)} rows, {len(metrics)} metric groups")
    return 2 if not runs or any(r["state"] == "invalid" for r in status) else 0


if __name__ == "__main__":
    raise SystemExit(main())
