#!/usr/bin/env bash
# OfertasShark Chat build. Runs Telegram's own Docker image on this folder.
#
#   tools/build.sh                      out/app-debug.apk with the real API ID and Firebase file
#   tools/build.sh --placeholder        out/app-placeholder.apk; it cannot log in or receive pushes
#   tools/build.sh release              out/ofertasshark-chat-<version>-<n>.apk, signed with the key of tools/make_key.sh
#   tools/build.sh [--placeholder] test 'cl.ofertasshark.*'
#   tools/build.sh [--placeholder] gradle <args...>
#
# Secrets are read from $CONF and reach the container as environment variables and a
# read-only mount. They are never printed or written to this folder's tracked files.
set -euo pipefail

ROOT=$(cd "$(dirname "$0")/.." && pwd)
CONF=${OFERTASSHARK_CHAT_CONF:-$HOME/.config/ofertasshark-chat}
KEYS=${OFERTASSHARK_CHAT_KEYS:-$CONF}
CACHE=${OFERTASSHARK_CHAT_CACHE:-$HOME/.cache/ofertasshark-chat}
IMAGE=ofertasshark-chat-build:13.4.6

placeholder=false
if [[ ${1:-} == --placeholder ]]; then placeholder=true; shift; fi
mode=${1:-apk}; [[ $# -gt 0 ]] && shift

read_prop() { sed -n "s/^$1=//p" "$CONF/secrets.properties" | tr -d '[:space:]'; }

mounts=()
package=cl.ofertasshark.chat.beta
if [[ $mode == release ]]; then
  package=cl.ofertasshark.chat
  if $placeholder; then echo "A release needs the real API ID and Firebase file" >&2; exit 2; fi
  for f in release.jks release.password; do
    [[ -s $KEYS/$f ]] || { echo "Missing $KEYS/$f. Create the key with tools/make_key.sh." >&2; exit 1; }
  done
  SHARK_KEYSTORE=/keys/release.jks
  SHARK_KEYSTORE_PASSWORD=$(<"$KEYS/release.password")
  export SHARK_KEYSTORE SHARK_KEYSTORE_PASSWORD
  mounts+=(-e SHARK_KEYSTORE -e SHARK_KEYSTORE_PASSWORD -v "$KEYS/release.jks:/keys/release.jks:ro")
fi
if $placeholder; then
  TG_API_ID=1
  TG_API_HASH=00000000000000000000000000000000
  out=app-placeholder.apk
else
  for f in secrets.properties google-services.json; do
    [[ -s $CONF/$f ]] || { echo "Missing $CONF/$f (task 0). Use --placeholder to build without it." >&2; exit 1; }
  done
  grep -q "\"$package\"" "$CONF/google-services.json" ||
    { echo "google-services.json has no app $package" >&2; exit 1; }
  TG_API_ID=$(read_prop API_ID)
  TG_API_HASH=$(read_prop API_HASH)
  [[ $TG_API_ID =~ ^[0-9]+$ && $TG_API_HASH =~ ^[0-9a-f]{32}$ ]] ||
    { echo "API_ID or API_HASH is missing or malformed in secrets.properties" >&2; exit 1; }
  # API IDs of our other programs, one per line: a block caused by this app would stop them too.
  [[ -f $CONF/forbidden-api-ids ]] ||
    { echo "Missing $CONF/forbidden-api-ids: the API IDs this app must not use, one per line. It may be empty." >&2; exit 1; }
  if grep -qxF "$TG_API_ID" "$CONF/forbidden-api-ids"; then
    echo "This API_ID belongs to another program of ours. Use the other number's API ID." >&2; exit 1
  fi
  for m in TMessagesProj TMessagesProj_App; do
    mounts+=(-v "$CONF/google-services.json:/home/source/$m/google-services.json:ro")
  done
  out=app-debug.apk
fi
# Bot API IDs look like -1001234567890; the app wants 1234567890.
channel_id() { local v=${1#-100}; [[ $v =~ ^[0-9]*$ ]] || { echo "Bad channel ID" >&2; return 1; }; echo "${v:-0}"; }
SHARK_TEST_CHANNEL_ID=0
if ! $placeholder && [[ $mode != release ]]; then
  SHARK_TEST_CHANNEL_ID=$(channel_id "$(read_prop TEST_CHANNEL_ID)")
  [[ $SHARK_TEST_CHANNEL_ID != 0 ]] || echo "Note: no TEST_CHANNEL_ID yet, so this build has no test channel. Run tools/send_alerts.py --find-channel." >&2
fi
export TG_API_ID TG_API_HASH SHARK_TEST_CHANNEL_ID

mkdir -p "$CACHE/gradle" "$CACHE/home/.android" "$ROOT/out"

run_gradle() {
  docker run --rm --init --name "ofertasshark-chat-build-$$" \
    --user "$(id -u):$(id -g)" --cpus "${OFERTASSHARK_CHAT_CPUS:-14}" --memory 40g \
    -e TG_API_ID -e TG_API_HASH -e SHARK_TEST_CHANNEL_ID \
    -e HOME=/cache/home -e GRADLE_USER_HOME=/cache/gradle -e ANDROID_USER_HOME=/cache/home/.android \
    -v "$CACHE:/cache" -v "$ROOT:/home/source" "${mounts[@]}" \
    -w /home/source "$IMAGE" \
    gradle --no-daemon --console=plain "$@"
}

case $mode in
  apk)
    run_gradle :TMessagesProj_App:assembleAfatDebug
    cp "$ROOT/TMessagesProj_App/build/outputs/apk/afat/debug/app.apk" "$ROOT/out/$out"
    echo "Wrote out/$out"
    ;;
  release)
    prop() { sed -n "s/^$1=//p" "$ROOT/gradle.properties"; }
    code=$(prop APP_VERSION_CODE)
    name=ofertasshark-chat-$(prop APP_VERSION_NAME)-$((10#${code: -2}))
    trial=()
    if [[ $KEYS != "$CONF" ]]; then
      trial=(--trial); name+=-trial # another key: it must never be taken for a release
    elif [[ -e $ROOT/out/$name.apk ]]; then
      echo "out/$name.apk exists. Raise APP_VERSION_CODE: its mapping file is needed to read crash reports." >&2; exit 1
    fi
    built=$ROOT/TMessagesProj_App/build/outputs
    rm -f "$built/apk/afat/release/app.apk" "$ROOT/out/$name".*
    run_gradle :TMessagesProj_App:assembleAfatRelease
    config=$(find "$ROOT/TMessagesProj/build/generated" -path '*/release/*' -name BuildConfig.java)
    for want in 'DEBUG_VERSION = false' 'DEBUG_PRIVATE_VERSION = false' 'SHARK_TEST_CHANNEL_ID = 0L'; do
      grep -q "$want;" "$config" || { echo "BuildConfig does not say $want" >&2; exit 1; }
    done
    "$ROOT/tools/check_apk.sh" "${trial[@]}" "$built/apk/afat/release/app.apk"
    cp "$built/mapping/afatRelease/mapping.txt" "$ROOT/out/$name.mapping.txt" # to read crash reports
    cp "$built/apk/afat/release/app.apk" "$ROOT/out/$name.apk"
    (cd "$ROOT/out" && sha256sum "$name.apk" | tee "$name.apk.sha256")
    ;;
  test) run_gradle :TMessagesProj:testDebugUnitTest --tests "$1" ;;
  gradle) run_gradle "$@" ;;
  *) echo "Unknown mode: $mode" >&2; exit 2 ;;
esac
