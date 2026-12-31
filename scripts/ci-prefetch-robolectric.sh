#!/usr/bin/env bash
# Pre-download Robolectric's android-all-instrumented jars into the local Maven
# repository (~/.m2/repository) so the test JVM does not have to fetch them at
# runtime. Robolectric maps @Config(sdk = {26, 30, 35}) to the artifact versions
# below (see org.robolectric.plugins.DefaultSdkProvider in each release).
set -euo pipefail
cd "$(dirname "$0")/.."

robolectric_version=$(sed -n "s/.*org\.robolectric:robolectric:\([0-9][0-9.]*\).*/\1/p" app/build.gradle | head -n1)
[ -n "$robolectric_version" ] || { echo "Robolectric version not found in app/build.gradle" >&2; exit 1; }

api35=""
case "$robolectric_version" in
  4.14.1) api35="15-robolectric-12650502-i7" ;;
  4.18.1) api35="15-robolectric-14663667-2-i7" ;;
  *) echo "NOTE: no pre-fetch table entry for Robolectric $robolectric_version; API 35 jar will be fetched at test time." >&2 ;;
esac

jars=(
  "8.0.0_r4-robolectric-r1-i7"
  "11-robolectric-6757853-i7"
)
[ -z "$api35" ] || jars+=("$api35")

local_repo="$HOME/.m2/repository/org/robolectric/android-all-instrumented"
# Mirrors are tried in order; on HTTP 429/5xx immediately fall through to the next
# one instead of honoring Maven Central's long Retry-After delay.
base_urls=(
  "https://maven-central.storage-download.googleapis.com/maven2"
  "https://repo1.maven.org/maven2"
  "https://repo.maven.apache.org/maven2"
)

jar_ok() {
  if command -v unzip >/dev/null 2>&1; then
    unzip -tq "$1" >/dev/null 2>&1
  else
    jar tf "$1" >/dev/null 2>&1
  fi
}

fetch_one() {
  local version="$1"
  local dir="$local_repo/$version"
  local dest="$dir/$version.jar"
  if [ -s "$dest" ] && jar_ok "$dest"; then
    echo "Robolectric SDK jar already cached: $version"
    return 0
  fi
  mkdir -p "$dir"
  local tmp="$dest.part"
  rm -f "$tmp"
  local base
  for base in "${base_urls[@]}"; do
    echo "Fetching Robolectric SDK jar $version from $base"
    if curl --retry 1 --retry-delay 2 --retry-max-time 245 --fail --location --silent --show-error \
        --connect-timeout 20 --max-time 240 \
        --speed-time 30 --speed-limit 20480 \
        -o "$tmp" "$base/org/robolectric/android-all-instrumented/$version/android-all-instrumented-$version.jar" \
       && jar_ok "$tmp"; then
      mv "$tmp" "$dest"
      echo "Fetched $version ($(wc -c < "$dest") bytes)"
      return 0
    fi
    rm -f "$tmp"
    echo "Mirror attempt failed for $version: $base" >&2
  done
  echo "Could not download Robolectric SDK jar: $version" >&2
  return 1
}

pids=()
for version in "${jars[@]}"; do
  fetch_one "$version" &
  pids+=("$!")
done
failed=0
for pid in "${pids[@]}"; do
  wait "$pid" || failed=1
done
exit "$failed"
