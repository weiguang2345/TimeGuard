#!/usr/bin/env bash
set -euo pipefail
apk=${1:-build/local/TimeGuard.apk}
sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$PWD/../tools}}
bt=$sdk/build-tools/35.0.0
[ -d "$bt" ] || bt=$sdk/android-15
"$bt/apksigner" verify --verbose --print-certs "$apk"
"$bt/zipalign" -c 4 "$apk"
info=$("$bt/aapt" dump badging "$apk")
echo "$info"
perms=$("$bt/aapt" dump permissions "$apk")
echo "$perms"
grep -Fq "name='app.timeguard.android' versionCode='230' versionName='2.3.0'" <<<"$info"
grep -Fq "launchable-activity: name='app.timeguard.android.Main'" <<<"$info"
denied='android.permission.(INTERNET|ACCESS_NETWORK_STATE|ACCESS_WIFI_STATE|CHANGE_NETWORK_STATE|CHANGE_WIFI_STATE|QUERY_ALL_PACKAGES)'
if grep -Eq "$denied" <<<"$info" || grep -Eq "uses-permission: name='$denied'" <<<"$perms"; then
  echo 'Unexpected permission' >&2
  exit 1
fi
grep -Fq "uses-permission: name='android.permission.PACKAGE_USAGE_STATS'" <<<"$perms"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
"$bt/dexdump" "$apk" > "$work/dex"
for name in App Backup Boot Bridge Data Engine Gate Journal Keep Main Records WindowRule Usage OptionDialogs Options Policy TaskSource StopPolicy DeviceUsage ReflectionPrompt Ui Watcher; do
  grep -Fq "'Lapp/timeguard/android/$name;'" "$work/dex"
done
grep -Fq "'Lrikka/shizuku/ShizukuProvider;'" "$work/dex"
echo 'Verification OK: archive alignment, version, launcher, permissions, application classes and provider.'
sha256sum "$apk"
