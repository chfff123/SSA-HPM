#!/usr/bin/env bash
# Install the frozen tagged design and HTIF patches into the pinned Chipyard checkout.
set -euo pipefail

if [[ $# -ne 1 ]]; then
  printf 'Usage: %s CHIPYARD_CHECKOUT\n' "$0" >&2
  exit 2
fi

repo=$(cd -- "$(dirname -- "$0")/.." && pwd -P)
chipyard=$(cd -- "$1" && pwd -P)
rocket="$chipyard/generators/rocket-chip"
gloss="$chipyard/toolchains/libgloss"
chipyard_commit=ee46501fcbc2b8ee5fec738ff370e0b25f2b912c
rocket_commit=8f1e33b253e3bce741861c0a2e3ba8b7ff85b292
gloss_commit=39234a16247ab1fa234821b251f1f1870c3de343

check_checkout() {
  local checkout=$1 expected=$2
  local toplevel head
  toplevel=$(git -C "$checkout" rev-parse --show-toplevel)
  head=$(git -C "$checkout" rev-parse HEAD)
  if [[ "$toplevel" != "$checkout" || "$head" != "$expected" ]]; then
    printf 'Expected checkout %s at %s\n' "$expected" "$checkout" >&2
    exit 1
  fi
}

check_checkout "$chipyard" "$chipyard_commit"
check_checkout "$rocket" "$rocket_commit"
check_checkout "$gloss" "$gloss_commit"

manifest="$repo/tests/ssa-hpm-tagged-sources.sha256"
htif_manifest="$repo/tests/libgloss-htif-sources.sha256"
(cd -- "$repo" && sha256sum --check --strict "$manifest" "$htif_manifest")
while read -r digest path; do
  install -D -m 0644 -- "$repo/$path" "$chipyard/$path"
done < "$manifest"
(cd -- "$chipyard" && sha256sum --check --strict "$manifest")
while read -r digest path; do
  target="$gloss/${path#libgloss/}"
  install -D -m 0644 -- "$repo/$path" "$target"
  printf '%s  %s\n' "$digest" "$target" | sha256sum --check --strict
done < "$htif_manifest"
