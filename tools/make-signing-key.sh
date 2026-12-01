#!/usr/bin/env bash
# Makes the permanent release signing key (once) and keystore.properties, which the release builds read.
# The key stays outside the repo; back up it and the password, since losing them means reinstalling every app.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
key="${CURODAV_KEY:-$HOME/.curodav-signing/curodav-release.jks}"
props="${CURODAV_PROPS:-$root/keystore.properties}"
keytool="${JAVA_HOME:+$JAVA_HOME/bin/}keytool"

[[ -e "$key" || -e "$props" ]] && { echo "Nothing done: $key or $props already exists." >&2; exit 1; }
read -rsp "Choose a password (at least 6 characters): " CURODAV_PASS; echo
read -rsp "Type it again: " again; echo
[[ "$CURODAV_PASS" == "$again" ]] || { echo "The two passwords differ." >&2; exit 1; }
[[ ${#CURODAV_PASS} -ge 6 ]] || { echo "Too short." >&2; exit 1; }
[[ "$CURODAV_PASS" != *\\* && "$CURODAV_PASS" != [[:space:]]* ]] || { echo "Leave out backslashes and a leading space." >&2; exit 1; }
export CURODAV_PASS

umask 077
mkdir -p "$(dirname "$key")"
"$keytool" -genkeypair -keystore "$key" -storetype PKCS12 -alias curodav -keyalg RSA -keysize 4096 -validity 10000 \
  -dname "CN=Curodav" -storepass:env CURODAV_PASS
printf 'storeFile=%s\nstorePassword=%s\nkeyAlias=curodav\nkeyPassword=%s\n' "$key" "$CURODAV_PASS" "$CURODAV_PASS" > "$props"
echo "Key: $key"
echo "Settings: $props (holds the password, not committed)"
echo "Back up the key file and the password."
