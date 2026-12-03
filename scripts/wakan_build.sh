#!/usr/bin/env bash
# Builds the Wakan app the phone runs (optimized "izzy" build), with a version that grows with
# every commit so the built-in updater and Android both see it as newer.
#
#   scripts/wakan_build.sh            → androidApp/build/outputs/apk/izzy/androidApp-izzy.apk
#   scripts/wakan_build.sh --print    → only prints "<versionName> <versionCode>"
set -euo pipefail
cd "$(dirname "$0")/.."

base=$(sed -n 's/^appVersion=//p' gradle.properties)
major=${base%%.*}
rest=${base#*.}
minor=${rest%%.*}
count=$(git rev-list --count HEAD)
name="$major.$minor.$count"

if [[ "${1:-}" == "--print" ]]; then
  echo "$name $count"
  exit 0
fi

./gradlew :androidApp:assembleIzzy -PappVersion="$name" -PwakanVersionCode="$count" "$@"
echo "Wakan $name (code $count)"
