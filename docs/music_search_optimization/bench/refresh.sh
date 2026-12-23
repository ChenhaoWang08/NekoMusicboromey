#!/usr/bin/env bash
# After run.sh has finished: BENCH_CP=... bash refresh.sh "$ROOT" > "$ROOT/evidence/updates.csv"
# 检查已经完成的 L0 或 L0–L2。复制主库和各自的索引后才启动 Java，所有写入随临时目录回收。
# 每组独立 JVM，21 次同一 ID 改名，含第一次 refreshOne，含提交，不含改名和读回验证时间。
# P50/P95 按排序后第 ceil(p×21) 个样本取值，保留按执行顺序排列的全部纳秒值。
set -euo pipefail
if [[ $# != 1 ]]; then echo 'Usage: bash refresh.sh ROOT' >&2; exit 2; fi
if [[ -n ${JAVA_HOME:-} ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
python3 -B - "$1" "$(dirname "$0")" <<'PY'
import csv
import math
import os
from pathlib import Path
import shutil
import subprocess
import sys
from tempfile import TemporaryDirectory

root, bench = (Path(p).resolve() for p in sys.argv[1:])
deps = os.environ.get("BENCH_CP") or (root / "dependencies.txt").read_text().strip()
if not all(Path(p).is_absolute() for p in deps.split(":")):
    sys.exit("BENCH_CP requires an absolute dependency classpath")
integrated = root / ("integrated" if (root / "integrated").is_dir() else "final")
resources = root / "current/backend/src/main/resources"
if not resources.is_dir():
    resources = bench.parents[2] / "backend/src/main/resources"
arms = {"A": (root / "old", root / "frozen/backend/src/main/resources"), "F": (integrated, resources)}
sizes = [n for n in (3000, 100000, 1000000) if (root / f"a{n}").is_dir()]
if not sizes:
    sys.exit("No completed benchmark directories found")
results = []
for size in sizes:
    for arm, (classes, data) in arms.items():
        print(f"Checking {size} {arm}", file=sys.stderr)
        catalog = root / f"a{size}/music.sqlite"
        index = root / f"{arm.lower()}{size}/fulltext.sqlite"
        with TemporaryDirectory(prefix="neko-refresh.") as tmp:
            base = Path(tmp)
            for source in (catalog, index):
                if not source.is_file() or not source.stat().st_size:
                    sys.exit(f"Missing snapshot for {size} {arm}: {source.name}")
                for suffix in ("-wal", "-journal", ".tmp"):
                    pending = Path(str(source) + suffix)
                    if pending.exists() and pending.stat().st_size:
                        sys.exit(f"Unfinished snapshot for {size} {arm}: {pending.name}")
                # Copy bytes to new files. In particular, do not follow fN/music.sqlite for writes.
                shutil.copyfile(source, base / source.name)
            (base / ".refresh-copy").touch()
            cp = os.pathsep.join([tmp, str(classes), str(data), deps])
            subprocess.run(["javac", "--release", "27", "-encoding", "UTF-8", "-proc:none", "-cp", cp,
                            "-d", tmp, str(bench / "Refresh.java")], cwd=tmp, check=True)
            proc = subprocess.run(["java", "-Xms256m", "-Xmx4g", "-XX:ActiveProcessorCount=6",
                                   "--enable-native-access=ALL-UNNAMED", f"-Djava.io.tmpdir={tmp}",
                                   f"-Drun.dir={tmp}", "-cp", cp, "Refresh", arm, str(size)],
                                  cwd=tmp, stdout=subprocess.PIPE, text=True, check=True)
            samples = [line.split("\t") for line in proc.stdout.splitlines() if line.startswith("UPDATE\t")]
            if [int(r[1]) for r in samples] != list(range(21)):
                sys.exit(f"Incomplete measurements for {size} {arm}")
            raw = [int(r[2]) for r in samples]
            ordered = sorted(raw)
            p50, p95 = (ordered[math.ceil(p * len(raw)) - 1] for p in (0.5, 0.95))
            results.append([size, arm, len(raw), p50, p95, max(raw), *raw])
writer = csv.writer(sys.stdout, lineterminator="\n")
writer.writerow(["size", "arm", "verified_n", "p50_ns", "p95_ns", "max_ns",
                 *(f"sample_{i:02d}_ns" for i in range(1, 22))])
writer.writerows(results)
PY
