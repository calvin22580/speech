#!/usr/bin/env bash
# Prints small JPEG copies of the smoke-test screenshots into the build log (base64 between markers), so they can be
# reviewed from the log alone when artifact downloads are not reachable. Usage: print_shots.sh <folder> [filter]
set -u
DIR="$1"; FILTER="${2:-}"
TMP="$(mktemp -d)"
for f in "$DIR"/*.png; do
  [ -e "$f" ] || continue
  name="$(basename "$f" .png)"
  if [ -n "$FILTER" ] && ! echo "$name" | grep -q "$FILTER"; then continue; fi
  out="$TMP/$name.jpg"
  if command -v sips > /dev/null; then
    sips -Z 760 -s format jpeg -s formatOptions 45 "$f" --out "$out" > /dev/null 2>&1 || continue
  else
    convert "$f" -resize 760x760 -quality 45 "$out" 2> /dev/null || continue
  fi
  echo "=====SHOT-BEGIN $name"
  base64 < "$out" | tr -d '\n' | fold -w 4000
  echo
  echo "=====SHOT-END $name"
done
