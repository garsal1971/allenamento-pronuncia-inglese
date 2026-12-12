#!/usr/bin/env bash
# Genera le icone launcher PNG da icon/icon.svg (sorgente testuale).
# Le PNG sono binarie e non stanno nel repository: le crea la CI prima
# della build (e chi compila in locale può lanciarlo una volta).
# Richiede rsvg-convert (pacchetto librsvg2-bin su Debian/Ubuntu).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SVG="$ROOT/icon/icon.svg"
RES="$ROOT/app/src/main/res"

declare -A SIZES=(
  [mdpi]=48
  [hdpi]=72
  [xhdpi]=96
  [xxhdpi]=144
  [xxxhdpi]=192
)

for density in "${!SIZES[@]}"; do
  size="${SIZES[$density]}"
  dir="$RES/mipmap-$density"
  mkdir -p "$dir"
  rsvg-convert -w "$size" -h "$size" "$SVG" -o "$dir/ic_launcher.png"
  echo "icona $density ${size}x${size} -> $dir/ic_launcher.png"
done
