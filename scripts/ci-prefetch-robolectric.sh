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

base_url="https://repo1.maven.org/maven2/org/robolectric/android-all-instrumented"
local_repo="$HOME/.m2/repository/org/robolectric/android-all-instrumented"

for version in "${jars[@]}"; do
  dir="$local_repo/$version"
  dest="$dir/$version.jar"
  if [ -s "$dest" ]; then
    echo "Robolectric SDK jar already cached: $version"
    continue
  fi
  mkdir -p "$dir"
  tmp="$dest.part"
  rm -f "$tmp"
  echo "Fetching Robolectric SDK jar: $version"
  curl --fail --location --silent --show-error \
    --retry 5 --retry-all-errors --retry-delay 3 --connect-timeout 30 \
    --max-time 600 -o "$tmp" "$base_url/$version/$version.jar"
  if ! unzip -tq "$tmp" >/dev/null 2>&1; then
    rm -f "$tmp"
    echo "Downloaded file is not a valid jar: $version" >&2
    exit 1
  fi
  mv "$tmp" "$dest"
  echo "Fetched $version ($(wc -c < "$dest") bytes)"
done
