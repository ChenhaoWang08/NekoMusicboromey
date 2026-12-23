"""Reproduce storage arithmetic from the first three measured rows, or rebuild them from logs."""
import argparse
import csv
from math import ceil
from pathlib import Path
import re
import sys

LEVELS = (3_000, 100_000, 1_000_000, 10_000_000, 100_000_000, 1_000_000_000, 10_000_000_000)
MEASURED = LEVELS[:3]
SIZES = ("catalog_B", "fts_B", "B_extra_B", "C_extra_B")
TIMES = ("catalog_ms", "fts_ms", "B_ms", "C_ms")
RSS = ("catalog_and_fts_maxrss_B", "B_maxrss_B", "C_maxrss_B")
UPDATES = ("B_update_p50_ns", "B_update_p95_ns", "C_update_p50_ns", "C_update_p95_ns")
RAW = (*SIZES, *TIMES, *RSS, *UPDATES)
DERIVED = (
    "live_A_B", "live_A_plus_B_B", "live_A_plus_C_B", "est_A_plus_C_rebuild_3copies_B",
    "est_refresh_256B_each_B", "est_partitions_16GiB", "est_partitions_2GiB_refresh",
)
DATA = Path(__file__).resolve().parents[1] / "evidence" / "capacity.csv"


def scalar(pattern, text, optional=False):
    match = re.findall(pattern, text, re.MULTILINE)
    if not match and optional:
        return ""
    if len(match) != 1:
        raise ValueError(f"Missing or ambiguous value for {pattern}")
    return match[0]


def read_logs(root, n):
    prefix = root / f"a{n}"
    base = prefix.with_suffix(".log").read_text()
    catalog_ms, fts_ms, catalog, fts = scalar(
        rf"^BUILD,{n},([0-9.]+),([0-9.]+),(\d+),(\d+)$", base
    )
    maxrss = r"^\s*(\d+)\s+maximum resident set size$"
    row = dict(catalog_B=int(catalog), fts_B=int(fts), catalog_ms=catalog_ms,
               fts_ms=fts_ms, catalog_and_fts_maxrss_B=scalar(maxrss, base, optional=True))
    for name in ("B", "C"):
        text = (prefix / f"{name}.build").read_text()
        ns = int(scalar(rf"^CANDIDATE\t{name}\t(\d+)$", text))
        row[f"{name}_ms"] = f"{ns // 1_000_000}.{ns % 1_000_000:06d}"
        row[f"{name}_extra_B"] = int(scalar(rf"^SIZE\t{name}\t(\d+)$", text))
        row[f"{name}_maxrss_B"] = scalar(maxrss, text, optional=True)
        updates = sorted(map(int, re.findall(rf"^UPDATE\t{name}\t(\d+)$", text, re.MULTILINE)))
        if len(updates) != 21:
            raise ValueError(f"{name} expects 21 committed single-record updates")
        for percentile in (50, 95):
            row[f"{name}_update_p{percentile}_ns"] = updates[ceil(len(updates) * percentile / 100) - 1]
    return row


def compute(base):
    for level, n in enumerate(LEVELS):
        measured = n in MEASURED
        source = base[n if measured else MEASURED[-1]]
        row = {field: source[field] for field in RAW} if measured else {}
        for field in SIZES:
            row[field] = int(source[field]) * (1 if measured else n // MEASURED[-1])
        catalog, text, b, c = (row[k] for k in SIZES)
        index = text + c
        heap = 256 * n
        row.update(
            level=f"L{level}", records=n,
            file_size_basis="MEASURED" if measured else "ESTIMATED",
            live_A_B=catalog + text, live_A_plus_B_B=catalog + text + b,
            live_A_plus_C_B=catalog + index,
            est_A_plus_C_rebuild_3copies_B=ceil(3 * (catalog + 2 * index) / 0.8),
            est_refresh_256B_each_B=heap,
            est_partitions_16GiB=ceil(index / (16 << 30)),
            est_partitions_2GiB_refresh=ceil(heap / (2 << 30)),
        )
        yield row


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--logs", type=Path, help="Parent of a3000.log, a3000/B.build, etc.")
    args = parser.parse_args()
    if args.logs:
        base = {n: read_logs(args.logs, n) for n in MEASURED}
    else:
        with DATA.open(newline="") as source:
            base = {int(row["records"]): row for row in csv.DictReader(source)
                    if row["file_size_basis"] == "MEASURED"}
    columns = ("level", "records", "file_size_basis", *RAW, *DERIVED)
    writer = csv.DictWriter(sys.stdout, fieldnames=columns, lineterminator="\n")
    writer.writeheader()
    writer.writerows(compute(base))


if __name__ == "__main__":
    main()
