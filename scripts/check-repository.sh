#!/usr/bin/env sh
set -eu

bad=$(git ls-files | grep -Ei '(^|/)(work|decompiled|jadx-output|apktool-output|captures)/|\.(apk|apks|aab|dex|odex|vdex|oat|jks|keystore|p12|pem|key|log)$' || true)
if [ -n "$bad" ]; then
  echo "Forbidden files are tracked:" >&2
  echo "$bad" >&2
  exit 1
fi

map_keys=$(git grep -InE '(com\.amap\.api\.v2\.apikey|AIza[0-9A-Za-z_-]{30,})' -- . ':!scripts/check-repository.sh' || true)
if [ -n "$map_keys" ]; then
  echo "Possible embedded map/API key found:" >&2
  echo "$map_keys" >&2
  exit 1
fi

oversized=""
for path in $(git ls-files); do
  size=$(wc -c < "$path")
  if [ "$size" -gt 10485760 ]; then
    oversized="${oversized}${path} (${size} bytes)\n"
  fi
done

if [ -n "$oversized" ]; then
  echo "Unexpected files larger than 10 MiB are tracked:" >&2
  printf '%b' "$oversized" >&2
  exit 1
fi

echo "Repository boundary check passed."
