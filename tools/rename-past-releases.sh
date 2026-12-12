#!/usr/bin/env bash
# Gives the five releases made before the new scheme their new names (decided by István 2026-12-12).
# Old tags stay, so old links still work; each GitHub release moves to its new tag and title.
# Commit messages on main are not rewritten. Pushes to GitHub: run with --yes only after István's go.
set -euo pipefail
cd "$(dirname "$0")/.."
REPO=istorie-petru/curodav-sdk
MAP=(
  "v1.0.0 1.5.1.6 Apulum"
  "v1.1.0 2.5.3.0 Brașov"
  "v1.1.1 3.5.3.1 Callatis"
  "v1.2.0 4.5.4.0 Delphi"
  "v1.3.0 5.5.5.0 Ephesus"
)
for row in "${MAP[@]}"; do
  read -r old new name <<<"$row"
  echo "$old -> v$new \"$new $name\" (commit $(git rev-parse --short "$old^{commit}"))"
done
[ "${1:-}" = "--yes" ] || { echo "Dry run. Add --yes to tag and rename on GitHub."; exit 0; }
for row in "${MAP[@]}"; do
  read -r old new name <<<"$row"
  git tag -l "v$new" | grep -q . || git tag -a "v$new" "$old^{commit}" -m "$new $name (was $old)"
  git push origin "v$new"
  gh release edit "$old" --repo "$REPO" --tag "v$new" --title "$new $name"
done
