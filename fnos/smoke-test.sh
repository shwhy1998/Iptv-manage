#!/usr/bin/env bash
set -euo pipefail

arch=$(uname -m)
port=${1:-18787}
origin="http://127.0.0.1:$port"
smoke=$(mktemp -d)
export TRIM_APPDEST="$smoke/app"
export TRIM_PKGVAR="$smoke/var"
export TRIM_DATA_SHARE_PATHS="$smoke/data"
export TRIM_SERVICE_PORT="$port"
cleanup() {
  local status=$?
  bash fnos/main stop || true
  if (( status != 0 )); then
    cat "$TRIM_PKGVAR/app.log" 2>/dev/null || true
  fi
  rm -rf -- "$smoke"
}
trap cleanup EXIT
mkdir -p "$TRIM_APPDEST" "$TRIM_PKGVAR" "$TRIM_DATA_SHARE_PATHS"
cp "target/fnos/tvlab-server-$arch" "$TRIM_APPDEST/"
jq -n '{channels:[{id:"sample", name:"CCTV-1", group:"央视频道", logo:"builtin:CCTV-1.png", lines:[]}], groups:["央视频道"], epgSources:[]}' \
  > "$TRIM_DATA_SHARE_PATHS/settings.json"
bash fnos/main start
bash fnos/main status
socket="$TRIM_APPDEST/app.sock"
test "$(stat -c %a "$socket")" = 600
curl -fsS "$origin/playlist.m3u" | grep -Fx "#EXTM3U x-tvg-url=\"$origin/epg.xml\""
curl -fsS "$origin/epg.xml" | grep -Fx '<tv></tv>'
curl -fsS "$origin/logos/sample" | cmp - logo/CCTV-1.png
curl -fsS "$origin/tv/version" | jq -e '.app == "TVLab"'
curl -fsS "$origin/tv/bootstrap" | jq -e '.channels[0].id == "sample"'
test "$(curl -sS -o /dev/null -w '%{http_code}' "$origin/api/state")" = 404
test "$(curl -sS -o /dev/null -w '%{http_code}' "$origin/api/logo-preview/sample")" = 404
test "$(curl -sS -o /dev/null -w '%{http_code}' -X POST "$origin/api/logos/refresh")" = 404
test "$(curl -s -o /dev/null -w '%{http_code}' --unix-socket "$socket" http://localhost/app/tvlab/api/state)" = 403
gateway=(--unix-socket "$socket" -H 'X-Trim-Userid: 1000' -H 'X-Trim-Isadmin: true')
for path in playlist.m3u epg.xml logos/sample tv/bootstrap; do
  test "$(curl -s -o /dev/null -w '%{http_code}' "${gateway[@]}" "http://localhost/app/tvlab/$path")" = 404
done
curl -fsS "${gateway[@]}" http://localhost/app/tvlab/api/state | jq -e '.state.channels[0].id == "sample"'
curl -fsS "${gateway[@]}" http://localhost/app/tvlab/api/logo-preview/sample | cmp - logo/CCTV-1.png
curl -fsS "${gateway[@]}" http://localhost/app/tvlab/favicon.png | cmp - fnos/icon-64.png

settings_url=http://localhost/app/tvlab/api/state
playlist_tag() {
  curl -fsSI "$origin/playlist.m3u" | awk 'tolower($1) == "etag:" {sub(/\r$/, "", $2); print $2}'
}
old_tag=$(playlist_tag)
test -n "$old_tag"
jq '.gateway = {baseUrl:"http://192.168.1.1:5140", token:""}
  | .channels[0].lines = [
      {protocol:"rtp",target:"239.1.2.3:1234",label:"高清",mode:"inherit",fcc:"",fccType:""},
      {protocol:"udp",target:"239.1.2.4:1234",label:"超高清",mode:"off",fcc:"",fccType:""}
    ]
  | .fcc = "10.0.0.8:9000" | .fccType = "huawei" | .epgRefreshTimes = ["06:40"]' \
  "$TRIM_DATA_SHARE_PATHS/settings.json" > "$smoke/next.json"
curl -fsS "${gateway[@]}" -X PUT -H 'Content-Type: application/json' --data-binary "@$smoke/next.json" "$settings_url" | jq -e '.saved'
curl -fsS -H "If-None-Match: $old_tag" "$origin/playlist.m3u" > "$smoke/playlist.m3u"
grep -Fx 'http://192.168.1.1:5140/rtp/239.1.2.3:1234?fcc=10.0.0.8:9000&fcc-type=huawei' "$smoke/playlist.m3u"
grep -Fx 'http://192.168.1.1:5140/udp/239.1.2.4:1234' "$smoke/playlist.m3u"
curl -fsS "$origin/playlist.raw.m3u" > "$smoke/playlist.raw.m3u"
grep -Fx 'rtp://239.1.2.3:1234/?fcc=10.0.0.8:9000&fcc-type=huawei$高清' "$smoke/playlist.raw.m3u"
grep -Fx 'udp://239.1.2.4:1234$超高清' "$smoke/playlist.raw.m3u"
new_tag=$(playlist_tag)
test -n "$new_tag" && test "$new_tag" != "$old_tag"
test "$(curl -sS -o /dev/null -w '%{http_code}' -H "If-None-Match: $new_tag" "$origin/playlist.m3u")" = 304
bash fnos/main stop
bash fnos/main start
curl -fsS "$origin/playlist.m3u" | cmp - "$smoke/playlist.m3u"
