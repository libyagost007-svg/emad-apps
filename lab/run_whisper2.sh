#!/bin/bash
# مثل التطبيق: القصير (≤9.5 ثانية) بنافذة 512، والطويل بالنافذة الكاملة.
ENG=$1; MODEL=$2; DIR=$3; OUT=$4; PROMPT=$5
: > "$OUT"
mkdir -p short long
for f in "$DIR"/*.wav; do
  d=$(ffprobe -v error -show_entries format=duration -of csv=p=0 "$f")
  if awk "BEGIN{exit !($d <= 9.5)}"; then ln -sf "$(realpath "$f")" short/; else ln -sf "$(realpath "$f")" long/; fi
done
run() { # dir ac
  local FILES=(); for f in "$1"/*.wav; do [ -e "$f" ] && FILES+=(-f "$f"); done
  [ ${#FILES[@]} -eq 0 ] && return
  local s=$(date +%s%3N)
  ./whisper.cpp/build/bin/whisper-cli -m "$MODEL" -l ar -t 4 -bs 1 -bo 1 -nt -np -otxt -ac "$2" --prompt "$PROMPT" "${FILES[@]}" > /dev/null 2>&1
  local e=$(date +%s%3N); local N=$(( ${#FILES[@]} / 2 )); local PER=$(( (e - s) / N ))
  echo "$1: $N clips, ${PER}ms each"
  for f in "$1"/*.wav; do
    b=$(basename "$f" .wav); id=${b%%__*}
    t=$(tr '\n' ' ' < "$f.txt" 2>/dev/null | sed 's/^ *//;s/ *$//')
    printf '%s\t%s\t%s\t%s\t%s\n' "$ENG:${b#*__}" "$b" "$id" "$PER" "$t" >> "$OUT"
  done
}
run short 512
run long 0
