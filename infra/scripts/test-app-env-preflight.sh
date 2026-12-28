#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "$0")/../.." && pwd)"
fixture="$(mktemp)"
trap 'rm -f "$fixture"' EXIT

validate() {
  printf '%s\n' GOOGLE_CLIENT_ID=test GOOGLE_CLIENT_SECRET=test \
    DISCORD_CLIENT_ID=test DISCORD_CLIENT_SECRET=test "$@" > "$fixture"
  "$root/infra/scripts/deploy-release.sh" --validate-app-env "$fixture" >/dev/null
}

google="GOOGLE_REDIRECT_URI=https://www.zup-zup.com/api/login/oauth2/code/google"
discord="DISCORD_REDIRECT_URI=https://www.zup-zup.com/api/v1/users/discord/callback"
validate "$google" "$discord"
for invalid in 'GOOGLE_REDIRECT_URI=""' 'GOOGLE_REDIRECT_URI=http://localhost:3000/api/login/oauth2/code/google'; do
  if validate "$invalid" "$discord" 2>/dev/null; then exit 1; fi
done
if validate "$google" "$google" "$discord" 2>/dev/null; then exit 1; fi
if validate "$google" 2>/dev/null; then exit 1; fi
if validate "$google" "${discord/www./}" 2>/dev/null; then exit 1; fi
if validate "$google" "${discord/users/auth}" 2>/dev/null; then exit 1; fi
