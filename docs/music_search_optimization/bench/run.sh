#!/usr/bin/env bash
# macOS / Bash 3.2+, JDK 27, Python 3.9+. Leave all outputs in a new private directory.
set -euo pipefail
umask 077
export LC_NUMERIC=C PYTHONUTF8=1

usage() {
    echo 'Usage: bash docs/music_search_optimization/bench/run.sh [L0|all]'
    echo 'Optional: JAVA_HOME, BENCH_CP (absolute Maven dependency JAR classpath), TMPDIR.'
}

fail() {
    printf '%s\n' "$*" >&2
    exit 1
}

if (( $# > 1 )); then usage >&2; exit 2; fi
case "${1:-all}" in
    L0|l0|--l0) sizes=(3000) ;;
    all|--all) sizes=(3000 100000 1000000) ;;
    -h|--help) usage; exit 0 ;;
    *) usage >&2; exit 2 ;;
esac

bench=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)
repo=$(git -C "$bench" rev-parse --show-toplevel)
base=b69b37db53b9918242aeed0189d96b0c0b989829
title=backend/src/main/java/com/neko/music/search/TitleIndex.java
git -C "$repo" cat-file -e "$base^{commit}" || fail "Missing baseline commit $base in this clone."
[[ -f "$repo/$title" ]] || fail "Current checkout is missing $title."
[[ $(uname -s) == Darwin && -x /usr/bin/time ]] || fail 'This harness parses macOS /usr/bin/time -l.'
if [[ -n ${JAVA_HOME:-} ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
[[ $(javac -version 2>&1) == 'javac 27'* ]] || fail 'Select JDK 27 with JAVA_HOME.'
python3 -c 'import sqlite3, sys; sys.exit(sys.version_info < (3, 9))' || fail 'Python 3.9+ with sqlite3 is required.'
if [[ -z ${BENCH_CP:-} ]]; then
    command -v mvn >/dev/null || fail 'Set BENCH_CP to the dependency classpath or install Maven.'
fi

work=$(mktemp -d "${TMPDIR:-/tmp}/neko-search.XXXXXXXX")
cd "$work"
work=$(pwd -P)
printf 'ROOT=%s\n' "$work"
mkdir frozen current current/backend current/backend/src bench old dev integrated tmp evidence
export TMPDIR="$work/tmp"
git -C "$repo" archive "$base" backend/src/main backend/pom.xml | tar -xf - -C frozen
# Include the pending production edits even if the checkout has not been committed.
cp -R "$repo/backend/src/main" current/backend/src/
cp "$repo/backend/pom.xml" current/backend/
cp "$bench"/{Fixture.java,Eval.java,Trial.java,Candidate.java,ServletProbe.java,Verify.java,summarize.py,storage.py} bench/
if [[ -f "$bench/capacity.py" ]]; then cp "$bench/capacity.py" bench/; fi
{
    printf 'baseline=%s\ncheckout_head=%s\n' "$base" "$(git -C "$repo" rev-parse HEAD)"
    uname -msr
    sw_vers
    sysctl hw.memsize hw.ncpu machdep.cpu.brand_string
    java -version
    javac -version
    python3 --version
} > environment.txt 2>&1

# Use the same third-party dependencies in all arms. Do not put application classes in this path.
deps=${BENCH_CP:-}
if [[ -z "$deps" ]]; then
    mvn -B -f current/backend/pom.xml -Dmaven.repo.local="$work/m2" \
        org.apache.maven.plugins:maven-dependency-plugin:3.8.1:build-classpath \
        -DincludeScope=test -Dmdep.outputFile="$work/dependencies.txt" > maven.log 2>&1 \
        || { tail -n 25 maven.log >&2; fail "See $work/maven.log"; }
    deps=$(cat dependencies.txt)
fi
[[ -n "$deps" && ":$deps:" != *::* ]] || fail 'Empty dependency classpath entry.'
IFS=: read -r -a entries <<< "$deps"
for entry in "${entries[@]}"; do
    [[ "$entry" == /* ]] || fail 'BENCH_CP requires absolute paths.'
done
compiler=(javac --release 27 -encoding UTF-8 -proc:none)
compile_tree() {
    local tree=$1 classes=$2
    find "$tree/backend/src/main/java" -type f -name '*.java' | LC_ALL=C sort | sed 's/.*/"&"/' > "$tree.list"
    "${compiler[@]}" -cp "$deps" -d "$classes" "@$tree.list" bench/Fixture.java bench/Eval.java bench/ServletProbe.java
}
compile_tree frozen old
"${compiler[@]}" -cp "old:$deps" -d dev "current/$title" bench/Trial.java bench/Candidate.java
compile_tree current integrated

old_cp="$work/old:$work/frozen/backend/src/main/resources:$deps"
trial_cp="$work/dev:$old_cp"
new_cp="$work/integrated:$work/current/backend/src/main/resources:$deps"
jvm=(java -Xms256m -Xmx4g -XX:ActiveProcessorCount=6 --enable-native-access=ALL-UNNAMED)
run_timed() {
    local log=$1 cp=$2 dir=$3
    shift 3
    printf '%s  %s\n' "$log" "$*"
    /usr/bin/time -l "${jvm[@]}" "-Djava.io.tmpdir=$TMPDIR" "-Drun.dir=$work/$dir" \
        -cp "$cp" "$@" > "$log" 2>&1 \
        || { tail -n 48 "$log" >&2; fail "Failed run, see $work/$log"; }
}

for size in "${sizes[@]}"; do
    case "$size" in
        3000) reps=10 ;;
        100000) reps=5 ;;
        1000000) reps=1 ;;
    esac
    a="a$size"
    f="f$size"
    mkdir "$a" "$f"
    run_timed "$a.log" "$old_cp" "$a" Fixture "$size"
    run_timed "$a/A.log" "$old_cp" "$a" Eval A "$reps"
    for arm in B C D E; do
        if [[ "$arm" == B || "$arm" == C ]]; then
            run_timed "$a/$arm.build" "$trial_cp" "$a" Candidate "$arm"
        fi
        run_timed "$a/$arm.log" "$trial_cp" "$a" Eval "$arm" "$reps"
    done
    # F has its own rebuilt index, but it must see exactly the same catalog and IDs as A.
    ln -s "../$a/music.sqlite" "$f/music.sqlite"
    run_timed "$f.log" "$new_cp" "$f" Fixture "$size" existing
    run_timed "$a/F.log" "$new_cp" "$f" Eval F "$reps"
done

"${compiler[@]}" -cp "$new_cp" -d integrated bench/Verify.java
for n in 4 3000; do
    mkdir "verify$n"
    run_timed "verify$n.log" "$new_cp" "verify$n" Verify "$n" "$work/evidence/verify.tsv"
done
for i in 0 1 2 3; do
    run_timed "servlet-A-$i.log" "$old_cp" a3000 ServletProbe A "$i" "$work/evidence/servlet.csv"
done
for i in 0 1 2 3; do
    run_timed "servlet-F-$i.log" "$new_cp" f3000 ServletProbe F "$i" "$work/evidence/servlet.csv"
done
python3 -B bench/summarize.py "$work"
python3 -B bench/storage.py "$work"
if (( ${#sizes[@]} == 3 )) && [[ -f bench/capacity.py ]]; then
    python3 -B bench/capacity.py --logs "$work" > evidence/capacity.csv
fi
printf 'Reports: %s/evidence\n' "$work"
