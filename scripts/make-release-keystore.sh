#!/usr/bin/env bash
#
# Makes the release signing key for FixoraX on a Mac or Linux, and helps put it on GitHub.
# On Windows use make-release-keystore.ps1. The whole story is in 08_RELEASE_KEY.md.
#
# WHY THIS MATTERS
#   Android installs an update only if it is signed with the SAME key as the app on the phone.
#   Lose the key and no installed app can ever be updated again.
#
# Run this on your own computer. The key and its password must never be pasted into a chat, a
# ticket or a commit.
#
#   ./scripts/make-release-keystore.sh [folder for the key, default ~/FixoraX-key]
#
# Works with the bash 3.2 that comes with a Mac.
set -euo pipefail

FOLDER="${1:-$HOME/FixoraX-key}"
KEY_FILE="$FOLDER/fixhora-release.jks"
KEY_ALIAS="fixhora"
VALIDITY_DAYS=10950 # 30 years; a signing key has to outlive the app.
SECRETS_PAGE="https://github.com/lovableguyzayed/Fixhora/settings/secrets/actions/new"

stop() {
  printf '\nRUKA: %s\n' "$1" >&2
  exit 1
}

pause() {
  read -r -p "$1 Enter dabayein: " _
}

find_keytool() {
  local place
  # Tried, not just looked for: a Mac without Java has a keytool that only says so.
  for place in "$(command -v keytool || true)" "${JAVA_HOME:-/none}/bin/keytool" \
    "/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/keytool"; do
    if [[ -n "$place" ]] && "$place" -help >/dev/null 2>&1; then
      echo "$place"
      return
    fi
  done
}

copy_text() {
  if command -v pbcopy >/dev/null 2>&1; then
    pbcopy
  elif command -v wl-copy >/dev/null 2>&1; then
    wl-copy 2>/dev/null
  elif command -v xclip >/dev/null 2>&1; then
    xclip -selection clipboard >/dev/null 2>&1
  else
    return 1
  fi
}

fingerprint() {
  LC_ALL=C "$KEYTOOL" -J-Duser.language=en -list -v -keystore "$KEY_FILE" -alias "$KEY_ALIAS" \
    -storepass:env FIXORAX_KEY_PASSWORD 2>/dev/null | sed -n 's/^[[:space:]]*SHA256: *//p' | head -1
}

KEYTOOL="$(find_keytool)"
[[ -n "$KEYTOOL" ]] || stop "Java nahi mila. https://adoptium.net se Java 21 install karke dobara chalayein."

if [[ -e "$KEY_FILE" ]]; then
  # Never made again: a second key cannot update what the first one signed.
  echo "Aapki key pehle se bani hui hai: $KEY_FILE"
  echo "Nayi key NAHI banegi. Sirf GitHub wala hissa dobara karte hain."
  read -r -s -p "Key ka password: " FIXORAX_KEY_PASSWORD
  echo
  [[ -n "$FIXORAX_KEY_PASSWORD" ]] || stop "Password khaali hai."
  export FIXORAX_KEY_PASSWORD
else
  echo "KADAM 1: password"
  echo "Ek naya password sochein aur PEHLE KAAGAZ PAR LIKHEIN. Kho gaya to koi wapas nahi la sakta."
  echo "Kam se kam 12 akshar, sirf A-Z a-z 0-9, jisme akshar aur ank dono hon."
  echo "Type karte waqt kuch nahi dikhega, ye theek hai."
  while true; do
    read -r -s -p "Password: " FIXORAX_KEY_PASSWORD
    echo
    if [[ ! "$FIXORAX_KEY_PASSWORD" =~ ^[A-Za-z0-9]{12,}$ || ! "$FIXORAX_KEY_PASSWORD" =~ [A-Za-z] ||
      ! "$FIXORAX_KEY_PASSWORD" =~ [0-9] ]]; then
      echo "Ye nahi chalega: 12 ya zyada akshar, sirf A-Z a-z 0-9, akshar aur ank dono."
      continue
    fi
    read -r -s -p "Wahi password dobara: " AGAIN
    echo
    [[ "$FIXORAX_KEY_PASSWORD" == "$AGAIN" ]] && break
    echo "Dono alag hain. Phir se."
  done
  export FIXORAX_KEY_PASSWORD
  umask 077
  mkdir -p "$FOLDER"
  # The password goes through the environment: arguments are visible to other programs.
  "$KEYTOOL" -genkeypair -storetype PKCS12 -keystore "$KEY_FILE" -alias "$KEY_ALIAS" \
    -keyalg RSA -keysize 4096 -validity "$VALIDITY_DAYS" \
    -storepass:env FIXORAX_KEY_PASSWORD -dname "CN=FixoraX, O=FixoraX, C=IN" ||
    stop "Key nahi bani. Upar likha error mujhe bhejein (password NAHI)."
fi

FINGERPRINT="$(fingerprint || true)"
[[ -n "$FINGERPRINT" ]] || stop "Is password se key nahi khuli. Script dobara chalakar sahi password daalein."

echo
echo "Key taiyaar hai aur password se khulti hai."
echo "  File: $KEY_FILE"
echo "  Pehchaan (raaz nahi hai): $FINGERPRINT"
echo
echo "KADAM 2: is file ki ek copy pen drive par bhi rakhein. File aur password kisi ko na bhejein."
pause "Copy rakh li?"

echo
echo "KADAM 3: GitHub par password"
echo "  Ye page browser me kholein (sign in maange to kar lein):"
echo "  $SECRETS_PAGE"
echo "  Name me likhein:    RELEASE_KEYSTORE_PASSWORD"
echo "  Secret me likhein:  aapka password, kaagaz se dekhkar"
echo "  Phir Add secret dabayein."
if command -v open >/dev/null 2>&1; then open "$SECRETS_PAGE" >/dev/null 2>&1 || true; fi
pause "Ho gaya?"

echo
echo "KADAM 4: GitHub par key"
if base64 <"$KEY_FILE" | tr -d '\n' | copy_text; then
  echo "  Key ka lamba text copy ho chuka hai. Usi page par ek aur secret banayein (New repository secret):"
  echo "  Name me likhein:    RELEASE_KEYSTORE_BASE64"
  echo "  Secret me:          paste karein (Cmd+V ya Ctrl+V)"
  echo "  Phir Add secret dabayein."
  pause "Ho gaya?"
  printf ' ' | copy_text || true
else
  TEXT_FILE="$FOLDER/github-ke-liye.txt"
  base64 <"$KEY_FILE" | tr -d '\n' >"$TEXT_FILE"
  echo "  Ye file kholkar poora text copy karein: $TEXT_FILE"
  echo "  Usi page par ek aur secret banayein. Name me likhein: RELEASE_KEYSTORE_BASE64"
  pause "Ho gaya?"
  rm -f "$TEXT_FILE"
fi

echo
echo "Ho gaya. Ab Claude ko likhein: key ho gayi"
