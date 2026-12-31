#!/usr/bin/env bash
# Builds dist/VillagerRerollerHelper-<version>.mcaddon (both packs) from bedrock/.
set -euo pipefail
cd "$(dirname "$0")"
V=$(python3 -c "import json;print('.'.join(map(str,json.load(open('behavior_pack/manifest.json'))['header']['version'])))")
rm -rf dist && mkdir -p dist/tmp
(cd behavior_pack && zip -qr ../dist/tmp/VillagerRerollerHelper_BP.mcpack .)
(cd resource_pack && zip -qr ../dist/tmp/VillagerRerollerHelper_RP.mcpack .)
(cd dist/tmp && zip -q ../VillagerRerollerHelper-$V.mcaddon *.mcpack)
rm -rf dist/tmp
echo "dist/VillagerRerollerHelper-$V.mcaddon"
