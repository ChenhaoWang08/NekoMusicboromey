"""用标准库复核公开数表。无法借此核验未公开的音频或唱词。"""
import csv
import json
import math
from collections import Counter, defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parent / "results"


def rows(name):
    with (ROOT / (name + ".csv")).open(encoding="utf-8") as handle:
        return list(csv.DictReader(handle))


def check(condition, message):
    if not condition:
        raise ValueError(message)


def verify_totals(group, tracks, history, totals):
    check(len(tracks) == totals["count"], group)
    for key in ("n", "err", "s", "d", "i", "k", "same", "main_calls", "calls", "mix", "vocals",
                "samples", "main_input", "asr", "sep", "pred_n", "accepted", "empty", "pending"):
        check(sum(int(t[key]) for t in tracks) == totals[key], f"{group} / {key}")
    for key in ("model_s", "review_s", "read_s", "asr_s", "separation_s", "cpu_s"):
        check(round(sum(float(t[key]) for t in tracks), 6) == totals[key], f"{group} / {key}")
    check(Counter(t["route"] for t in tracks) == totals["routes"], group)
    if "dual_calls" in totals:
        old = [history[t["id"]] for t in tracks]
        check(sum(int(r["dual_calls"]) for r in old) == totals["dual_calls"], group)
        for key in ("dual_s", "first_s"):
            check(math.isclose(sum(float(r[key]) for r in old), totals[key]), key)
        check(math.isclose(1 - totals["review_s"] / totals["dual_s"],
                           totals["review_reduction"]), "复核降幅")


def main():
    tracks = rows("tracks")
    summary = json.loads((ROOT / "summary.json").read_text(encoding="utf-8"))
    history = {r["id"]: r for r in rows("history")}
    ids = {r["id"] for r in tracks}
    check(len(ids) == len(tracks) == 99 and ids == set(history), "输入清单")
    spans = defaultdict(list)
    for w in rows("windows"):
        check(w["id"] in ids, "未知输入")
        spans[w["id"]].append(w)

    groups = defaultdict(list)
    for t in tracks:
        key = t["id"]
        n = int(t["samples"])
        groups["all"].append(t)
        groups[t["pool"]].append(t)
        if t["pool"] == "controls":
            groups["intro" if t["kind"] == "intro" else "vocal"].append(t)
        if t["pool"] == "regression" and t["lang"] in ("zh", "mix", "en"):
            groups[t["lang"]].append(t)
        s, d, i, k = (int(t[c]) for c in ("s", "d", "i", "k"))
        check((s+d+i, s+d+k, s+i+k) == (int(t["err"]), int(t["n"]), int(t["pred_n"])), key)
        check(t["same"] == "1" and t["err"] == history[key]["b17_err"], key)
        check(not t["stop"] and 0 <= float(t["review_s"]) <= 30 and len(spans[key]) <= 4, key)
        end = calls = asr = sep = 0
        for w in sorted(spans[key], key=lambda a: int(a["start"])):
            a, b, reads = int(w["start"]), int(w["end"]), int(w["reads"])
            check(end <= a < b <= n and 0 <= reads <= 2 and int(w["charged"]) >= 0, key)
            end = b
            calls += reads
            asr += (b-a)*reads
            sep += int(w["charged"])
        check(calls == int(t["calls"]) and asr == int(t["asr"]) and sep == int(t["sep"]), key)
        check(max(asr, sep) <= n*15//100, key)

    check(set(groups) == set(summary), "分组")
    for name, group in groups.items():
        verify_totals(name, group, history, summary[name])

    fixed = {w["key"]: w for w in rows("fixed")}
    locked = rows("overlap")
    check(len(fixed) == len(locked) == len({w["key"] for w in locked}) == 22, "定位窗口")
    for location in locked:
        w = fixed[location["key"]]
        check(all(location[k] == w[k] for k in ("id", "start", "end", "kind")), w["key"])
        overlap = sum(max(0, min(int(w["end"]), int(s["end"])) -
                          max(int(w["start"]), int(s["start"])))
                      for s in spans[w["id"]] if int(s["reads"]))
        check(overlap == int(location["overlap"]) == 0, w["key"])
    paired = [w for w in fixed.values() if w["kind"] == "missing" and int(w["asr"])]
    counts = [sum(int(w[k]) for w in paired) for k in ("n", "base_err", "stem_err")]
    check(len(paired) == 9 and counts == [135, 77, 76], "给定时间的条件实验")
    print("已复算 99 条记录、分组总数、复核耗时与预算、22 个区间和 9 个可比漏唱段。")


if __name__ == "__main__":
    main()
