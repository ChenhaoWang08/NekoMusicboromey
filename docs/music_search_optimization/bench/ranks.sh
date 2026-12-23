#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$1" && pwd -P)
bench=$(cd "$(dirname "$0")" && pwd -P)
out=$(mktemp -d "$root/ranks.XXXXXXXX")
deps=${BENCH_CP:-$(cat "$root/dependencies.txt")}
old="$root/old:$root/frozen/backend/src/main/resources:$deps"
trial="$root/dev:$old"
full="$root/integrated:$root/current/backend/src/main/resources:$deps"
if [[ ! -d "$root/integrated" ]]; then
    full="$root/final:$bench/../../../backend/src/main/resources:$deps"
    trial=$full
fi
javac --release 27 -proc:none -encoding UTF-8 -cp "$old" -d "$out" "$bench/RankAudit.java"
printf 'size\tarm\ti\tquery\texpected\trank\trr\tall_ids\n' > "$out/ranks.tsv"
cd "$out"
for n in 3000 100000 1000000; do
    if [[ ! -d "$root/a$n" ]]; then continue; fi
    for arm in A B C D E F; do
        path="$root/a$n"
        cp=$trial
        if [[ "$arm" == A ]]; then cp=$old; fi
        if [[ "$arm" == F ]]; then cp=$full; path="$root/f$n"; fi
        java -Xms256m -Xmx4g -XX:ActiveProcessorCount=6 --enable-native-access=ALL-UNNAMED \
          "-Drun.dir=$path" -cp "$out:$cp" RankAudit "$arm" "$n" > "$n-$arm.log" 2>&1
        [[ $(grep -c '^RANK' "$n-$arm.log") -eq 132 ]]
        grep '^RANK' "$n-$arm.log" | cut -f2- >> "$out/ranks.tsv"
    done
done
printf '%s\n' "$out/ranks.tsv"
