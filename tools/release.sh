#!/usr/bin/env bash
# One release of every Curodav Android app: RELEASE.WEB plus a city, e.g. "6.5.5.0 Focșani".
#   tools/release.sh plan      what the next release is called and what it builds (changes nothing)
#   tools/release.sh build     sets today's date in release.properties, builds the seven release APKs one at a time
#   tools/release.sh publish --yes   tags vX, pushes main and the tag, makes the GitHub release with the APKs,
#                                    then refreshes the F-Droid repo for Droid-ify (tools/fdroid.sh publish)
#   tools/release.sh next      after publishing: release number + 1, released= emptied (a local edit, commit it)
# Publishing needs István's go. Build BEFORE publishing: every release carries its APKs.
set -euo pipefail
cd "$(dirname "$0")/.."
APPS=(mini plack sound pineart purse feeds captures)
REPO=istorie-petru/curodav-sdk

prop() { grep -E "^$1=" release.properties | head -1 | cut -d= -f2- | tr -d '[:space:]'; }
release=$(prop release); web=$(prop web); released=$(prop released)
names=(); while IFS= read -r line; do line="${line%%#*}"; line="$(echo "$line" | xargs)"; [ -n "$line" ] && names+=("$line"); done < release-names.txt
name=${names[$(( (release - 1) % ${#names[@]} ))]}
version="$release.$web"; tag="v$version"; title="$version $name"
java=${JAVA_HOME:-$HOME/Android/jdk-17.0.21.1+2}

case "${1:-plan}" in
plan)
  echo "Next release: $title (tag $tag)"
  echo "Goes with Curodav web $web, oldest server $(prop minServer), released: ${released:-not yet}"
  grep -q "^## \[$version\]" CHANGELOG.md && echo "CHANGELOG: [$version] found" || echo "CHANGELOG: no [$version] heading yet"
  git tag -l "$tag" | grep -q . && echo "Tag $tag already exists" || echo "Tag $tag is free"
  echo "APKs: ${APPS[*]/#/curodav-}  (curodav-<app>-$version.apk)"
  ;;
build)
  if [ -z "$released" ]; then
    sed -i "s/^released=.*/released=$(date +%F)/" release.properties
    echo "released=$(date +%F) set in release.properties (commit it with the release)"
  fi
  for app in "${APPS[@]}"; do
    echo "== $app"
    JAVA_HOME="$java" ./gradlew --max-workers=2 ":apps:$app:assembleRelease"
  done
  JAVA_HOME="$java" ./gradlew --stop
  ls -1 apk/"$version"-*/ 2>/dev/null || true
  ;;
publish)
  [ "${2:-}" = "--yes" ] || { echo "Publishing pushes to GitHub: run with --yes after István's go."; exit 1; }
  [ "$(git branch --show-current)" = main ] || { echo "Check out main (the release commit) first."; exit 1; }
  git diff --quiet && git diff --cached --quiet || { echo "The tree has changes: commit the release first."; exit 1; }
  [ -n "$released" ] || { echo "Run tools/release.sh build first."; exit 1; }
  apks=(); for app in "${APPS[@]}"; do
    f=$(ls -t apk/"$version"-*/"curodav-$app-$version.apk" 2>/dev/null | head -1 || true)
    [ -n "$f" ] && apks+=("$f") || echo "No APK for $app (unchanged apps keep their earlier APK)"
  done
  [ ${#apks[@]} -gt 0 ] || { echo "No APKs built for $version."; exit 1; }
  notes=$(mktemp); awk -v h="## [$version]" 'index($0,h)==1{on=1;next} on&&/^## \[/{exit} on' CHANGELOG.md > "$notes"
  git tag -a "$tag" -m "$title"
  git push origin main "$tag"
  gh release create "$tag" --repo "$REPO" --title "$title" --notes-file "$notes" "${apks[@]}"
  rm -f "$notes"
  tools/fdroid.sh publish || echo "The F-Droid repo was not refreshed: run tools/fdroid.sh publish"
  ;;
next)
  sed -i "s/^release=.*/release=$((release + 1))/; s/^released=.*/released=/" release.properties
  echo "Next: release $((release + 1)), ${names[$(( release % ${#names[@]} ))]}. Commit release.properties."
  ;;
*) sed -n 2,8p "$0"; exit 1 ;;
esac
