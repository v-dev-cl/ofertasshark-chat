#!/usr/bin/env bash
# Builds the public copy of the code: the local branch "public", one commit on top of Telegram's.
# It pushes nothing. It refuses private data in the lines that we added, and names the file, never the match.
#
#   tools/publish_tree.sh            one commit on Telegram's $BASE
#   tools/publish_tree.sh <commit>   for a later version: on top of the commit that is already public
set -euo pipefail
cd "$(dirname "$0")/.."

BASE=6121048fa20114a8a44534ffad0758a5587be63d
CONF=${OFERTASSHARK_CHAT_CONF:-$HOME/.config/ofertasshark-chat}
KEYS=${OFERTASSHARK_CHAT_KEYS:-$CONF}
SOURCE=${PUBLISH_SOURCE:-HEAD}
BRANCH=${PUBLISH_BRANCH:-public}
parent=$(git rev-parse --verify "${1:-$BASE}^{commit}")
# they drive our own test channel
LEAVE_OUT=(tools/send_alerts.py tools/compare.py tools/test_tools.py tools/make_samples.ts tools/samples.json
  tools/README.md tools/test_publish_tree.sh)

work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
export GIT_INDEX_FILE=$work/index
git read-tree "$SOURCE"
git rm -q --cached --ignore-unmatch -- "${LEAVE_OUT[@]}"
tree=$(git write-tree)

# What must not appear: who we are (from the private history and this computer) and every value of our secrets.
names=$(git log --format='%an%n%ae%n%cn%n%ce' "$BASE..$SOURCE" | sort -u |
  { grep -vxE 'OfertasShark|[0-9]+\+v-dev-cl@users\.noreply\.github\.com' || true; } | tr ' @' '\n\n' |
  { grep -vxE 'gmail\.com|.{0,3}' || true; })
[[ -n $names ]] || { echo "The private history names nobody, so our name could not be looked for. Nothing written." >&2; exit 1; }
{
  echo "$names"
  id -un
  if [[ -f $CONF/secrets.properties ]]; then sed -n 's/^[^=]*=//p' "$CONF/secrets.properties" | sed 'p; s/^-100//'; fi
  if [[ -f $CONF/forbidden-api-ids ]]; then cat "$CONF/forbidden-api-ids"; fi
  if [[ -f $KEYS/release.password ]]; then cat "$KEYS/release.password"; echo; fi
  if [[ -f $CONF/google-services.json ]]; then
    grep -oE '"(project_number|project_id|mobilesdk_app_id|current_key|storage_bucket)": *"[^"]+"' "$CONF/google-services.json" |
      sed -E 's/.*: *"(.*)"/\1/'
  fi
} | tr -d '\r' | sed 's/^[[:space:]]*//; s/[[:space:]]*$//' | grep -E '.{4,}' | sort -u >"$work/values"

found=0
refuse() { echo "$1: $2" >&2; found=1; }
# grep's exit code 2 is an error, not "nothing found"
has() { local status=0; grep -qa "$@" "$work/added" || status=$?; ((status < 2)) || { echo "grep failed. Nothing written." >&2; exit 1; }; return $status; }
while IFS= read -r -d '' file; do
  git diff --no-ext-diff --no-textconv --text -U0 "$BASE" "$tree" -- "$file" | sed -n '1,/^@@/d; s/^+//p' >"$work/added"
  echo "$file" >>"$work/added"
  check() { ! LC_ALL=C.UTF-8 has -iP -e "$2" || refuse "$file" "$1"; }
  ! has -iFf "$work/values" || refuse "$file" "our name or a value from the secrets"
  check "an email address" '[a-z0-9._%+-]+@(?!users\.noreply\.github\.com|anthropic\.com)[a-z0-9-]+(\.[a-z0-9-]+)*\.[a-z]{2,}'
  check "a folder of this computer" '(?<![\w}])/hom[e]/(?!source\b)'
  check "a channel ID" '-100(?!1234567890\b)\d{10}'
  check "the shape of a bot token" '\b\d{8,10}:[\w-]{35}'
  check "the shape of a Google key" 'AIza[\w-]{35}'
done < <(git diff --name-only --diff-filter=d -z "$BASE" "$tree")
if ((found)); then echo "Nothing written." >&2; exit 1; fi

version=$(git show "$tree:gradle.properties" | sed -n 's/^APP_VERSION_NAME=//p')-$((10#$(git show "$tree:gradle.properties" | sed -n 's/^APP_VERSION_CODE=.*\(..\)$/\1/p')))
export GIT_AUTHOR_NAME=OfertasShark GIT_AUTHOR_EMAIL=12749264+v-dev-cl@users.noreply.github.com TZ=UTC
export GIT_COMMITTER_NAME=$GIT_AUTHOR_NAME GIT_COMMITTER_EMAIL=$GIT_AUTHOR_EMAIL
parents=(-p "$parent")
# a later version on a newer Telegram: a merge, so that both histories show
git merge-base --is-ancestor "$BASE" "$parent" || parents+=(-p "$BASE")
commit=$(git commit-tree "$tree" "${parents[@]}" -m "OfertasShark Chat $version" \
  -m "Filters per channel for deal alerts, on top of Telegram for Android ${version%-*}. Unofficial app." \
  -m "Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>")
git update-ref "refs/heads/$BRANCH" "$commit"
echo "Branch $BRANCH: $(git log -1 --format='%h %an <%ae> %s' "$commit"), $(git diff --name-only "$BASE" "$tree" | wc -l) files changed"
