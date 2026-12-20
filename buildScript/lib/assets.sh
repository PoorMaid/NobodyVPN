#!/bin/bash

set -e

DIR=app/src/main/assets/sing-box
rm -rf $DIR
mkdir -p $DIR
cd $DIR

get_latest_release() {
  local repo="$1"
  local out=""
  local i
  for i in 1 2 3; do
    if [ -n "${GITHUB_TOKEN:-}" ]; then
      out=$(curl --silent -H "Authorization: Bearer ${GITHUB_TOKEN}" "https://api.github.com/repos/${repo}/releases/latest" | grep '"tag_name":' | sed -E 's/.*"([^"]+)".*/\1/')
    fi
    if [ -z "$out" ]; then
      out=$(curl --silent "https://api.github.com/repos/${repo}/releases/latest" | grep '"tag_name":' | sed -E 's/.*"([^"]+)".*/\1/')
    fi
    if [ -z "$out" ]; then
      out=$(curl --silent "https://api.github.com/repos/${repo}/releases?per_page=1" | grep '"tag_name":' | head -1 | sed -E 's/.*"([^"]+)".*/\1/')
    fi
    if [ -n "$out" ]; then
      echo "$out"
      return 0
    fi
    sleep 5
  done
  return 1
}

####
VERSION_GEOIP=`get_latest_release "SagerNet/sing-geoip" || true`
if [ -z "$VERSION_GEOIP" ]; then
  echo "geoip tag lookup failed"
  exit 1
fi
echo VERSION_GEOIP=$VERSION_GEOIP
echo -n $VERSION_GEOIP > geoip.version.txt
curl -fLSsO https://github.com/SagerNet/sing-geoip/releases/download/$VERSION_GEOIP/geoip.db
xz -9 geoip.db

####
VERSION_GEOSITE=`get_latest_release "SagerNet/sing-geosite" || true`
if [ -z "$VERSION_GEOSITE" ]; then
  echo "geosite tag lookup failed"
  exit 1
fi
echo VERSION_GEOSITE=$VERSION_GEOSITE
echo -n $VERSION_GEOSITE > geosite.version.txt
curl -fLSsO https://github.com/SagerNet/sing-geosite/releases/download/$VERSION_GEOSITE/geosite.db
xz -9 geosite.db
