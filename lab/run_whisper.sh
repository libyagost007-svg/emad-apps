#!/bin/bash
# الاستعمال: run_whisper.sh <اسم المحرك> <ملف النموذج> <مجلد الصوت> <ملف الخرج> [prompt] [audio_ctx]
# نفس إعدادات التطبيق: عربي، بدون ترجمة، greedy، النموذج يتحمل مرة وحدة لكل الملفات.
ENG=$1; MODEL=$2; DIR=$3; OUT=$4; PROMPT=$5; AC=${6:-0}
: > "$OUT"
ARGS=(-m "$MODEL" -l ar -t 4 -bs 1 -bo 1 -nt -np -otxt -ac "$AC")
[ -n "$PROMPT" ] && ARGS+=(--prompt "$PROMPT")
FILES=()
for f in "$DIR"/*.wav; do FILES+=(-f "$f"); done
s=$(date +%s%3N)
./whisper.cpp/build/bin/whisper-cli "${ARGS[@]}" "${FILES[@]}" > /dev/null 2>&1
e=$(date +%s%3N)
N=$(ls "$DIR"/*.wav | wc -l)
PER=$(( (e - s) / N ))
for f in "$DIR"/*.wav; do
  b=$(basename "$f" .wav); id=${b%%__*}
  t=$(tr '\n' ' ' < "$f.txt" 2>/dev/null | sed 's/^ *//;s/ *$//')
  printf '%s\t%s\t%s\t%s\t%s\n' "$ENG" "$b" "$id" "$PER" "$t" >> "$OUT"
done
echo "avg ${PER}ms per clip over $N clips"
