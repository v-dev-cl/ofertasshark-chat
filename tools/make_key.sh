#!/usr/bin/env bash
# Creates the key that signs our releases. Run it once: tools/make_key.sh
# Without this key and its password no installed app can be updated, so there are three copies: the secrets
# folder, Google Secret Manager and a USB stick that you make yourself. The Google project is the one named in the
# file key-project of the secrets folder: only people may read its secrets, never a server's account.
#
#   tools/make_key.sh          create the key, then store the copy in Secret Manager
#   tools/make_key.sh backup   only the copy, if that step failed
#
# The password is random. It is never shown and never on a command line.
set -euo pipefail
umask 077

KEYS=${OFERTASSHARK_CHAT_KEYS:-${OFERTASSHARK_CHAT_CONF:-$HOME/.config/ofertasshark-chat}}
SECRET=ofertasshark-chat-signing
SIGNER=$(cd "$(dirname "$0")" && pwd)/release-signer.sha256 # public: tools/check_apk.sh compares with it
jks=$KEYS/release.jks
password=$KEYS/release.password

project=$(tr -d '[:space:]' <"$KEYS/key-project") || { echo "Missing $KEYS/key-project: the Google project for the copy" >&2; exit 1; }
[[ -n $project ]] || { echo "$KEYS/key-project is empty" >&2; exit 1; }
command -v gcloud >/dev/null || { echo "gcloud is missing" >&2; exit 1; }
secrets() { gcloud secrets "$@" --project="$project"; }
members=$(gcloud projects get-iam-policy "$project" --flatten='bindings[].members' --format='csv[no-heading](bindings.role,bindings.members)')
if grep -E '^(roles/(owner|editor|secretmanager\.)|projects/|organizations/)' <<<"$members" | grep -v ',user:' >&2; then
  echo "These accounts could read the key in $project. Name another project in $KEYS/key-project." >&2; exit 1
fi

case ${1:-} in
  '')
    if [[ -e $jks || -e $password ]]; then
      echo "There is a key in $KEYS already. It is never replaced: installed apps could not be updated." >&2; exit 1
    fi
    command -v keytool >/dev/null || { echo "keytool is missing (it comes with Java)" >&2; exit 1; }
    gcloud services enable secretmanager.googleapis.com --project="$project"
    if secrets describe "$SECRET" >/dev/null 2>&1; then
      echo "Secret Manager has $SECRET already. Restore that key instead of creating another." >&2; exit 1
    fi
    mkdir -p "$KEYS"
    tmp=$(mktemp -d "$KEYS/new-key.XXXXXX"); trap 'rm -rf "$tmp"' EXIT
    (set +o pipefail; LC_ALL=C tr -dc 'A-Za-z0-9' </dev/urandom | head -c 40) >"$tmp/release.password"
    [[ $(wc -c <"$tmp/release.password") == 40 ]]
    keytool -genkeypair -keystore "$tmp/release.jks" -storetype PKCS12 -alias ofertasshark \
      -keyalg RSA -keysize 4096 -validity 10950 -dname "CN=OfertasShark" -storepass:file "$tmp/release.password" 2>/dev/null
    keytool -list -keystore "$tmp/release.jks" -alias ofertasshark -storepass:file "$tmp/release.password" >/dev/null
    mv -n "$tmp/release.password" "$password"
    mv -n "$tmp/release.jks" "$jks"
    echo "Key created in $KEYS"
    ;;
  backup) [[ -s $jks && -s $password ]] || { echo "There is no key in $KEYS" >&2; exit 1; } ;;
  *) echo "Usage: tools/make_key.sh [backup]" >&2; exit 2 ;;
esac

signer=$(keytool -list -keystore "$jks" -alias ofertasshark -storepass:file "$password" 2>/dev/null |
  sed -n 's/.*SHA-256[^:]*: *//p' | tr -d ':[:space:]' | tr 'A-F' 'a-f')
[[ $signer =~ ^[0-9a-f]{64}$ ]] || { echo "The key's fingerprint could not be read" >&2; exit 1; }
if [[ -s $SIGNER && $(<"$SIGNER") != "$signer" ]]; then echo "$SIGNER names another key" >&2; exit 1; fi
echo "$signer" >"$SIGNER"; chmod 644 "$SIGNER"

payload() { printf '{"release.jks.base64":"%s","release.password":"%s"}' "$(base64 -w0 <"$jks")" "$(<"$password")"; }
if ! { { secrets describe "$SECRET" >/dev/null 2>&1 || secrets create "$SECRET" --replication-policy=automatic >/dev/null; } &&
  payload | secrets versions add "$SECRET" --data-file=- >/dev/null &&
  [[ $(secrets versions access latest --secret="$SECRET" | sha256sum) == "$(payload | sha256sum)" ]]; }; then
  echo "The key is fine, but its copy in Secret Manager failed. Run: tools/make_key.sh backup" >&2; exit 1
fi
echo "Copy stored in Secret Manager as $SECRET (project $project), and read back"
echo "Now copy these two files to a USB stick: $jks and $password"
