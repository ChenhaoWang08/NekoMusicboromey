#!/usr/bin/env bash
# Use the output directory of run.sh all. Never invoke this script against a production database.
set -euo pipefail
umask 077
export LC_NUMERIC=C PYTHONUTF8=1
if [[ $# != 1 || "$1" == "--help" ]]; then
    echo 'Usage: bash extended.sh ROOT' >&2
    if [[ $# == 1 ]]; then exit 0; fi
    exit 2
fi
root=$(cd "$1" && pwd -P)
bench=$(cd "$(dirname "$0")" && pwd -P)
if [[ -n ${JAVA_HOME:-} ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
[[ $(uname -s) == Darwin && -x /usr/bin/time ]] || { echo 'Requires macOS /usr/bin/time -l' >&2; exit 1; }
deps=${BENCH_CP:-}
if [[ -z "$deps" && -s "$root/dependencies.txt" ]]; then deps=$(cat "$root/dependencies.txt"); fi
[[ -n "$deps" && ":$deps:" != *::* ]] || { echo 'Set BENCH_CP to an absolute dependency classpath.' >&2; exit 1; }
IFS=: read -r -a entries <<< "$deps"
for entry in "${entries[@]}"; do
    [[ "$entry" == /* ]] || { echo 'BENCH_CP requires absolute paths.' >&2; exit 1; }
done
a="$root/a1000000"
f="$root/f1000000"
for file in "$a/music.sqlite" "$a/fulltext.sqlite" "$a/c.sqlite" "$f/music.sqlite" "$f/fulltext.sqlite"; do
    [[ -s "$file" ]] || { echo "Missing $file. Run run.sh all first." >&2; exit 1; }
done
[[ "$a/music.sqlite" -ef "$f/music.sqlite" ]] || { echo 'A and F must share the same catalog.' >&2; exit 1; }

old="$root/old:$root/frozen/backend/src/main/resources:$deps"
if [[ -d "$root/integrated" ]]; then
    trial="$root/dev:$old"
    integrated="$root/integrated:$root/current/backend/src/main/resources:$root/dev:$deps"
else
    # Original measurement directory used a combined class directory called final.
    integrated="$root/final:$bench/../../../backend/src/main/resources:$deps"
    trial="$integrated"
fi
work=$(mktemp -d "$root/extra.XXXXXXXX")
printf 'Staging directory: %s\n' "$work"
cd "$work"
mkdir classes tmp bench longer longer/a1000000
export TMPDIR="$work/tmp"
cp "$bench"/{Spread.java,extended.py,summarize.py,README.md} bench/
javac --release 27 -encoding UTF-8 -proc:none -cp "$trial" -d classes bench/Spread.java
ln -s "$a/music.sqlite" longer/a1000000/music.sqlite

run_logged() {
    local log=$1 cp=$2 directory=$3
    shift 3
    printf '%s  %s\n' "$log" "$*"
    /usr/bin/time -l java -Xms256m -Xmx4g -XX:ActiveProcessorCount=6 --enable-native-access=ALL-UNNAMED \
        "-Djava.io.tmpdir=$TMPDIR" "-Drun.dir=$directory" -cp "$work/classes:$cp" "$@" > "$log" 2>&1 \
        || { tail -n 35 "$log" >&2; exit 1; }
}
run_logged longer/a1000000/A.log "$old" "$a" Eval A 32
run_logged longer/a1000000/F.log "$integrated" "$f" Eval F 32
for seed in 71293 86471; do
    for arm in C And E F; do
        if [[ "$arm" == F ]]; then
            run_logged "s$seed-$arm.log" "$integrated" "$f" Spread "$arm" 1000000 "$seed"
        else
            run_logged "s$seed-$arm.log" "$trial" "$a" Spread "$arm" 1000000 "$seed"
        fi
    done
done
# Publish only after all ten logs have passed the same parser used for offline verification.
python3 -B bench/extended.py "$work"
mkdir -p "$root/longer/a1000000" "$root/evidence/extended" "$root/bench"
if [[ ! "$root/longer/a1000000/music.sqlite" -ef "$a/music.sqlite" ]]; then
    ln -s ../../a1000000/music.sqlite "$root/longer/a1000000/music.sqlite"
fi
cp longer/a1000000/*.log "$root/longer/a1000000/"
cp s*.log "$root/"
cp evidence/extended/* "$root/evidence/extended/"
cp bench/{Spread.java,extended.py,summarize.py,README.md} "$root/bench/"
printf 'Reports: %s/evidence/extended\n' "$root"
