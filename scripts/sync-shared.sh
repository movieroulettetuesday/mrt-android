#!/usr/bin/env bash
# Refresh the pinned copy of the cross-platform contract (shared/) from mrt-shared and rewrite
# shared/SHA256SUMS. The build verifies those hashes (verifySharedContract) and, when the mrt-shared
# folder is present, fails if the pinned copy is stale. Usage: scripts/sync-shared.sh [mrt-shared dir]
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
src="${1:-${MRT_SHARED_DIR:-/workspace/mrt-shared}}"
[ -d "$src/data" ] && [ -d "$src/test-vectors" ] || { echo "no mrt-shared at $src" >&2; exit 1; }
rm -rf shared/data shared/test-vectors
mkdir -p shared
cp -r "$src/data" "$src/test-vectors" shared/
# Only the JSON contract files belong in the pinned copy (mrt-shared keeps its own SHA256SUMS and *.bak backups there).
find shared/data shared/test-vectors -type f ! -name '*.json' -delete
# 1.1 NL search: the shared question cases (mrt-shared root) live beside the vectors.
rm -f shared/nl-search-test-cases.json
[ -f "$src/nl-search-test-cases.json" ] && cp "$src/nl-search-test-cases.json" shared/
# 1.1 Pick for Me: the WSIW banned phrases and cases (mrt-shared wsiw/). Only the JSON is pinned, and
# only after it matches mrt-shared's own wsiw/SHA256SUMS.
rm -rf shared/wsiw
if [ -d "$src/wsiw" ]; then
  (cd "$src/wsiw" && sha256sum --quiet -c SHA256SUMS) || { echo "mrt-shared wsiw/ does not match its SHA256SUMS" >&2; exit 1; }
  mkdir -p shared/wsiw
  cp "$src/wsiw/"*.json shared/wsiw/
fi
# 1.2 taste model: the shared spec v2 cases + fixture (mrt-shared personalization/, top level only; v1/ and
# *.bak backups stay out). Only after the folder matches its own SHA256SUMS.
rm -rf shared/personalization
if [ -d "$src/personalization" ]; then
  (cd "$src/personalization" && sha256sum --quiet -c SHA256SUMS) || { echo "mrt-shared personalization/ does not match its SHA256SUMS" >&2; exit 1; }
  mkdir -p shared/personalization
  cp "$src/personalization/"*.json shared/personalization/
fi
# 1.4 Cloudflare Phase A community backend contract (openapi.yaml + vectors.json).
rm -rf shared/backend
if [ -d "$src/backend" ]; then
  (cd "$src/backend" && sha256sum --quiet -c SHA256SUMS) || { echo "mrt-shared backend/ does not match its SHA256SUMS" >&2; exit 1; }
  mkdir -p shared/backend
  cp "$src/backend/openapi.yaml" "$src/backend/vectors.json" shared/backend/
fi
(cd shared && { find data test-vectors -type f -name '*.json'; ls nl-search-test-cases.json 2>/dev/null; find wsiw personalization -maxdepth 1 -type f -name '*.json' 2>/dev/null; find backend -maxdepth 1 -type f \( -name 'openapi.yaml' -o -name 'vectors.json' \) 2>/dev/null; } | LC_ALL=C sort | xargs sha256sum > SHA256SUMS)
commit=$(python3 -c "import json;print(json.load(open('shared/test-vectors/catalog.json'))['_generated'].get('iosCommit',''))")
echo "synced from $src (vectors generated from iOS $commit)"
