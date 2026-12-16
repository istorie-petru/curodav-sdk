#!/usr/bin/env bash
# The Curodav F-Droid repo, so Droid-ify (or F-Droid, Neo Store) installs and updates every Curodav app.
# It is served by GitHub Pages from the gh-pages branch of curodav-sdk: https://istorie-petru.github.io/curodav-sdk/repo
#   tools/fdroid.sh key       makes the repo key once (István runs it) and prints the address and fingerprint
#   tools/fdroid.sh build     builds the repo in build/fdroid/pages from the APKs of the newest published releases
#   tools/fdroid.sh publish   build, then replace the gh-pages branch with it (pushes: needs István's go)
#   tools/fdroid.sh info      the address, the fingerprint and the link that adds the repo to Droid-ify
# The repo key signs only the index; the APKs keep their own key. Both stay in ~/.curodav-signing, never in git.
# tools/release.sh publish runs `tools/fdroid.sh publish` after the GitHub release.
set -euo pipefail
cd "$(dirname "$0")/.."
OWNER=istorie-petru; REPO=curodav-sdk; BRANCH=gh-pages
REPO_URL="https://$OWNER.github.io/$REPO/repo"
KEEP=2   # published releases offered per app: the newest, and the one before for a downgrade
KEYDIR=${CURODAV_SIGNING:-$HOME/.curodav-signing}
KEYSTORE=$KEYDIR/fdroid-repo.jks; KEYPROPS=$KEYDIR/fdroid-repo.properties; ALIAS=curodav-repo
WORK=build/fdroid
VENV=${XDG_CACHE_HOME:-$HOME/.cache}/curodav-fdroid/venv
java=${JAVA_HOME:-$HOME/Android/jdk-17.0.21.1+2}
[ -x "$java/bin/keytool" ] && export PATH="$java/bin:$PATH" && export JAVA_HOME="$java"
sdk=$(grep -E '^sdk.dir=' local.properties 2>/dev/null | cut -d= -f2- || true); sdk=${sdk:-${ANDROID_HOME:-$HOME/Android/Sdk}}

die() { echo "$*" >&2; exit 1; }
password() { grep -E '^password=' "$KEYPROPS" | cut -d= -f2-; }
fingerprint() {
  keytool -exportcert -keystore "$KEYSTORE" -alias "$ALIAS" -storepass "$(password)" 2>/dev/null \
    | sha256sum | cut -d' ' -f1 | tr a-f A-F
}
apksigner() {
  local a; a=$(ls -1d "$sdk"/build-tools/*/apksigner 2>/dev/null | sort -V | tail -1 || true)
  [ -n "$a" ] || a=$(command -v apksigner || true)
  [ -n "$a" ] || die "apksigner not found: install Android build-tools in $sdk"
  echo "$a"
}
fdroid() {
  if [ ! -x "$VENV/bin/fdroid" ]; then
    echo "Installing fdroidserver in $VENV (once)"
    python3 -m venv "$VENV" && "$VENV/bin/pip" -q install 'fdroidserver>=2.3,<3'
  fi
  "$VENV/bin/fdroid" "$@"
}
need_key() { [ -f "$KEYSTORE" ] && [ -f "$KEYPROPS" ] || die "No repo key: run tools/fdroid.sh key first."; }

info() {
  need_key
  local fp; fp=$(fingerprint)
  echo "Repo address: $REPO_URL"
  echo "Fingerprint:  $fp"
  echo "Add in Droid-ify: https://$OWNER.github.io/$REPO/repo?fingerprint=$fp"
  echo "  (or open fdroidrepos://$OWNER.github.io/$REPO/repo?fingerprint=$fp on the phone)"
}

# The APKs of the KEEP newest published releases (tags vX), newest build folder of each.
pick_apks() {
  local tags; tags=$(git tag -l 'v[0-9]*' | sort -V | tail -"$KEEP")
  for t in $tags; do
    local v=${t#v} d
    d=$(ls -1d apk/"$v"-*/ 2>/dev/null | sort | tail -1 || true)
    [ -n "$d" ] && ls -1 "$d"curodav-*-"$v".apk 2>/dev/null || echo "No APKs under apk/$v-*/ for $t (skipped)" >&2
  done
}

build() {
  need_key
  local signer pages; signer=$(apksigner); pages="$WORK/pages"
  rm -rf "$WORK"; mkdir -p "$WORK/repo/icons" "$pages"
  cp -r fdroid/metadata "$WORK/metadata"
  cp fdroid/repo-icon.png "$WORK/icon.png"   # fdroid copies it into repo/icons/
  local n=0; while IFS= read -r f; do [ -n "$f" ] && cp "$f" "$WORK/repo/" && n=$((n + 1)); done < <(pick_apks)
  [ "$n" -gt 0 ] || die "No release APKs found: run tools/release.sh build first."
  local pw; pw=$(password)
  umask 077
  cat > "$WORK/config.yml" <<EOF
repo_url: $REPO_URL
repo_name: Curodav
repo_icon: icon.png
repo_description: >-
  Every Curodav Android app, from their GitHub releases. They need your own Curodav server.
archive_older: 0
apksigner: $signer
repo_keyalias: $ALIAS
keystore: $KEYSTORE
keystorepass: '$pw'
keypass: '$pw'
keydname: CN=Curodav F-Droid repo
EOF
  umask 022
  (cd "$WORK" && fdroid update --pretty)
  mv "$WORK/repo" "$pages/repo"
  local fp; fp=$(fingerprint)
  sed -e "s|@REPO_URL@|$REPO_URL|g" -e "s|@FINGERPRINT@|$fp|g" -e "s|@HOST_PATH@|$OWNER.github.io/$REPO/repo|g" \
    fdroid/index.html > "$pages/index.html"
  touch "$pages/.nojekyll"
  echo "Built $n APKs into $pages"
}

publish() {
  build
  local version; version=$(git tag -l 'v[0-9]*' | sort -V | tail -1)
  local pages="$WORK/pages"
  # gh-pages holds only the newest repo: one commit, replaced every release, so APKs never pile up in history.
  git -C "$pages" init -q -b "$BRANCH"
  git -C "$pages" add -A
  git -C "$pages" -c user.name="$(git config user.name)" -c user.email="$(git config user.email)" \
    commit -q -m "Curodav F-Droid repo for $version"
  git -C "$pages" push -f "$(git remote get-url origin)" "$BRANCH"
  # Turn GitHub Pages on for gh-pages the first time (fails quietly when it already is).
  if command -v gh >/dev/null; then
    gh api -X POST "repos/$OWNER/$REPO/pages" -f 'source[branch]=gh-pages' -f 'source[path]=/' >/dev/null 2>&1 \
      && echo "GitHub Pages turned on for $BRANCH" || true
  fi
  info
}

key() {
  [ -f "$KEYSTORE" ] && { echo "The repo key already exists: $KEYSTORE"; info; return; }
  mkdir -p "$KEYDIR"; chmod 700 "$KEYDIR"
  local pw; pw=$(python3 -c 'import secrets; print(secrets.token_urlsafe(24))')
  keytool -genkeypair -keystore "$KEYSTORE" -storetype PKCS12 -alias "$ALIAS" -keyalg RSA -keysize 4096 \
    -validity 36500 -storepass "$pw" -keypass "$pw" -dname "CN=Curodav F-Droid repo" >/dev/null
  printf 'password=%s\n' "$pw" > "$KEYPROPS"
  chmod 600 "$KEYSTORE" "$KEYPROPS"
  echo "Made $KEYSTORE. Back up both files in $KEYDIR: a new key means re-adding the repo on every phone."
  info
}

case "${1:-}" in
key) key ;; build) build ;; publish) publish ;; info) info ;;
*) sed -n 2,9p "$0"; exit 1 ;;
esac
