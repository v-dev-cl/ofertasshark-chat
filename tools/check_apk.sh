#!/usr/bin/env bash
# Refuses an APK that is not fit to share: tools/check_apk.sh [--trial] <apk>
# --trial accepts another key than ours. Such an APK is only for our own tests: our key could never update it.
# One line per problem and exit code 1, or one line "OK" with the version.
set -euo pipefail

IMAGE=ofertasshark-chat-build:13.4.6
PACKAGE=cl.ofertasshark.chat
# TMessagesProj/config/release.keystore: it is in Telegram's repo with its password, so anyone can sign with it.
PUBLIC_KEY=a08d7dc323ddf71ef3201944397e0d3cce7d40847263e11f328b68bbe19229ab

OUR_KEY=$(cd "$(dirname "$0")" && pwd)/release-signer.sha256 # written by tools/make_key.sh

trial=false
if [[ ${1:-} == --trial ]]; then trial=true; shift; fi
apk=$(realpath -e "${1:?Usage: tools/check_apk.sh [--trial] <apk>}")

in_image() {
  docker run --rm --network none -v "$apk:/app.apk:ro" "$IMAGE" \
    bash -c 'PATH=$PATH:$ANDROID_HOME/build-tools/36.0.0; "$@"' _ "$@"
}

problems=()
if signature=$(in_image apksigner verify --print-certs /app.apk 2>&1); then
  signers=$(sed -n 's/^.*certificate SHA-256 digest: //p' <<<"$signature" | sort -u)
  [[ $signers =~ ^[0-9a-f]{64}$ ]] || problems+=("The signer could not be read, or there is more than one")
  [[ $signers != *$PUBLIC_KEY* ]] || problems+=("Signed with Telegram's public key: anyone could sign a fake update")
  if ! $trial; then
    if [[ ! -s $OUR_KEY ]]; then problems+=("Our key is not known yet: create it with tools/make_key.sh")
    elif [[ $signers != "$(<"$OUR_KEY")" ]]; then problems+=("Not signed with our key: our releases could never update it"); fi
  fi
else
  problems+=("Not signed, or the signature is not valid")
fi

badging=$(in_image aapt2 dump badging /app.apk 2>/dev/null) || { echo "Not a readable APK: $apk" >&2; exit 1; }
package=$(sed -n "s/^package: name='\([^']*\)'.*/\1/p" <<<"$badging")
version=$(sed -n "s/^package:.* versionCode='\([0-9]*\)' versionName='\([^']*\)'.*/\2 (\1)/p" <<<"$badging")
[[ $package == "$PACKAGE" ]] || problems+=("The package is $package, not $PACKAGE")
! grep -q '^application-debuggable' <<<"$badging" || problems+=("Debuggable: any computer with a cable could read the login")

if ((${#problems[@]})); then
  printf '%s\n' "${problems[@]}" >&2
  exit 1
fi
if $trial; then echo "OK, but only for our own tests: $PACKAGE $version, signed by $signers"
else echo "OK: $PACKAGE $version, signed by $signers"; fi
