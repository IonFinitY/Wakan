#!/usr/bin/env bash
# Builds the Wakan app the phone runs (optimized "izzy" build), with a version that grows with
# every commit so the built-in updater and Android both see it as newer.
#
#   scripts/wakan_build.sh            → androidApp/build/outputs/apk/izzy/androidApp-izzy.apk
#   scripts/wakan_build.sh --print    → only prints "<versionName> <versionCode>"
#
# WAKAN_VERSION_CODE, when set, replaces the commit count (the release workflow sets it when that count
# was already released for another commit, after an amend or a force push).
set -euo pipefail
cd "$(dirname "$0")/.."

base=$(sed -n 's/^appVersion=//p' gradle.properties)
major=${base%%.*}
rest=${base#*.}
minor=${rest%%.*}
count=${WAKAN_VERSION_CODE:-$(git rev-list --count HEAD)}
name="$major.$minor.$count"

if [[ "${1:-}" == "--print" ]]; then
  echo "$name $count"
  exit 0
fi

./gradlew :androidApp:assembleStandardIzzy -PappVersion="$name" -PwakanVersionCode="$count" "$@"
# Since Metrolist's store flavors (12/2026) the APK lands in apk/standard/izzy; it is copied to the path
# the release workflow and the phone installs have always used.
mkdir -p androidApp/build/outputs/apk/izzy
cp androidApp/build/outputs/apk/standard/izzy/androidApp-standard-izzy.apk androidApp/build/outputs/apk/izzy/androidApp-izzy.apk
echo "Wakan $name (code $count)"
