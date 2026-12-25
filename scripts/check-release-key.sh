#!/usr/bin/env bash
#
# Unpacks the release key from the RELEASE_KEYSTORE_BASE64 secret and makes sure it can be used,
# before a build spends ten minutes finding out. Every problem is reported with what to do about it:
# the person who can fix it holds the key, and need not know what a keystore is.
#
#   RELEASE_KEYSTORE_BASE64=... RELEASE_KEYSTORE_PASSWORD=... RELEASE_KEY_ALIAS=... \
#     ./scripts/check-release-key.sh <where to put the .jks file>
#
# Needs keytool, which comes with any JDK.
set -euo pipefail

OUT="$1"
ALIAS="${RELEASE_KEY_ALIAS:-fixhora}"
HERE="$(cd "$(dirname "$0")/.." && pwd)"
# The fingerprint of the key that published apps are signed with. It is public: it is in every APK.
PINNED="${RELEASE_FINGERPRINT_FILE:-$HERE/keystore/release-fingerprint.txt}"

fail() {
  rm -f "$OUT"
  echo "::error title=Release key::$1"
  exit 1
}

fingerprint() { # <keystore> <alias> <name of the variable holding the password>
  LC_ALL=C keytool -J-Duser.language=en -list -v -keystore "$1" -alias "$2" -storepass:env "$3" 2>/dev/null |
    sed -n 's/^[[:space:]]*SHA256: *//p' | head -1
}

export RELEASE_KEYSTORE_PASSWORD="${RELEASE_KEYSTORE_PASSWORD:-}"
[[ -n "$RELEASE_KEYSTORE_PASSWORD" ]] ||
  fail "The secret RELEASE_KEYSTORE_PASSWORD is missing. Add it: it is the password you chose for the key."

mkdir -p "$(dirname "$OUT")"
(umask 077 && printf '%s' "${RELEASE_KEYSTORE_BASE64:-}" | tr -d '[:space:]' | base64 -d >"$OUT" 2>/dev/null) ||
  fail "RELEASE_KEYSTORE_BASE64 is not the text the key script copied. Run the script again and paste it once more."
[[ -s "$OUT" ]] || fail "The secret RELEASE_KEYSTORE_BASE64 is empty. Run the key script again and paste the text it copies."

if ! SAID=$(LC_ALL=C keytool -J-Duser.language=en -list -keystore "$OUT" -storepass:env RELEASE_KEYSTORE_PASSWORD 2>&1); then
  if grep -qi "password was incorrect" <<<"$SAID"; then
    fail "RELEASE_KEYSTORE_PASSWORD is not the password of this key. Type it again on GitHub, without spaces around it."
  fi
  fail "RELEASE_KEYSTORE_BASE64 is incomplete. Run the key script again and paste the whole text it copies."
fi

THIS=$(fingerprint "$OUT" "$ALIAS" RELEASE_KEYSTORE_PASSWORD || true)
[[ -n "$THIS" ]] || fail "There is no key named '$ALIAS' in it. Delete the secret RELEASE_KEY_ALIAS if you added one."

DEBUG_PASSWORD=android
export DEBUG_PASSWORD
if [[ "$THIS" == "$(fingerprint "$HERE/keystore/fixhora-debug.jks" androiddebugkey DEBUG_PASSWORD || true)" ]]; then
  fail "This is the debug key, which everybody has. Make your own with the key script."
fi

if [[ -f "$PINNED" ]]; then
  if [[ "$THIS" != "$(tr -d '[:space:]' <"$PINNED")" ]]; then
    fail "This is a different key from the one the published apps are signed with. Phones would refuse every update. Put the first key back."
  fi
  echo "The release key is the one the published apps are signed with."
else
  echo "The release key can be used."
fi
echo "Fingerprint (SHA-256, not a secret): $THIS"
