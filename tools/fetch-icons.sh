#!/data/data/com.termux/files/usr/bin/bash
# Pulls the launcher icons of the installed games into Rollover's resources.
# Run from the repo root in Termux:  bash tools/fetch-icons.sh
set -e
export RISH_APPLICATION_ID=com.termux
RISH="$HOME/rish"
OUT=app/src/main/res/drawable-nodpi
COPY="$HOME/storage/downloads/rollover-icons"
mkdir -p "$OUT" "$COPY"
command -v unzip >/dev/null || pkg install -y unzip

rish() { "$RISH" -c "$1" | tr -d '\r'; }
pkgs=$(rish 'pm list packages' | sed 's/^package://')

declare -A MATCH=( [ww]='wuthering' [pgr]='punishing|grayraven' [r99]='reverse1999|bluepoch' [uma]='umamusume' )

for id in ww pgr r99 uma; do
  pkg=$(grep -iE "${MATCH[$id]}" <<<"$pkgs" | head -1 || true)
  if [ -z "$pkg" ]; then echo "$id: not installed, skipped"; continue; fi
  apk=$(rish "pm path $pkg" | grep -m1 'base.apk' | sed 's/^package://')
  tmp=""
  if [ ! -r "$apk" ]; then   # not readable from Termux: copy it out with Shizuku first
    tmp="/sdcard/Download/.rollover-$id.apk"
    rish "cp '$apk' '$tmp'"; apk="$tmp"
  fi
  # Largest full icon under res/mipmap*, skipping adaptive-icon layers when possible
  list=$(unzip -l "$apk" 'res/mipmap*' 2>/dev/null | awk '$4 ~ /\.(png|webp)$/ {print $1, $4}')
  entry=$(grep -viE 'foreground|background|monochrome' <<<"$list" | sort -n | tail -1 | cut -d' ' -f2- || true)
  [ -z "$entry" ] && entry=$(sort -n <<<"$list" | tail -1 | cut -d' ' -f2-)
  if [ -z "$entry" ]; then echo "$id: no icon found in $pkg"; [ -n "$tmp" ] && rm -f "$tmp"; continue; fi
  ext="${entry##*.}"
  rm -f "$OUT"/icon_$id.*
  unzip -p "$apk" "$entry" > "$OUT/icon_$id.$ext"
  cp "$OUT/icon_$id.$ext" "$COPY/"
  [ -n "$tmp" ] && rm -f "$tmp"
  echo "$id: $pkg -> $OUT/icon_$id.$ext"
done
echo "Copies saved in $COPY"
