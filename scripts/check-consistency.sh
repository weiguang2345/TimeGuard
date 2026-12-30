#!/usr/bin/env bash
# Verify that package name, version and SDK levels stay consistent across the repository.
set -euo pipefail
cd "$(dirname "$0")/.."

fail() { echo "Consistency check failed: $*" >&2; exit 1; }

gradle=app/build.gradle
field() { sed -n "s/^[[:space:]]*$1[[:space:]]*'\([^']*\)'.*/\1/p" "$gradle" | head -n1; }
number_field() { sed -n "s/^[[:space:]]*$1[[:space:]]*\([0-9][0-9]*\).*/\1/p" "$gradle" | head -n1; }

namespace=$(field namespace)
application_id=$(field applicationId)
version_name=$(field versionName)
version_code=$(number_field versionCode)
compile_sdk=$(number_field compileSdk)
min_sdk=$(number_field minSdk)
target_sdk=$(number_field targetSdk)

for pair in "namespace=$namespace" "applicationId=$application_id" "versionName=$version_name" "versionCode=$version_code" "compileSdk=$compile_sdk" "minSdk=$min_sdk" "targetSdk=$target_sdk"; do
  [ "${pair#*=}" != "" ] || fail "missing ${pair%%=*} in $gradle"
done
[ "$namespace" = "$application_id" ] || fail "namespace ($namespace) != applicationId ($application_id)"
[ "$compile_sdk" = "$target_sdk" ] || fail "compileSdk ($compile_sdk) != targetSdk ($target_sdk)"

grep -Fq "name='$application_id' versionCode='$version_code' versionName='$version_name'" verify-apk.sh \
  || fail "verify-apk.sh does not expect $application_id / $version_code / $version_name"
grep -Fq "platforms/android-$compile_sdk/android.jar" build-local.sh \
  || fail "build-local.sh does not reference platforms/android-$compile_sdk/android.jar"
grep -Fq -- "--min-sdk-version $min_sdk --target-sdk-version $target_sdk --version-code $version_code --version-name $version_name" build-local.sh \
  || fail "build-local.sh SDK/version numbers differ from $gradle"
head -n1 README.md | grep -Fq "# TimeGuard v$version_name" \
  || fail "README.md title does not mention v$version_name"
grep -Fq "版本号 $version_code" README.md \
  || fail "README.md does not mention versionCode $version_code"

echo "Consistency OK: $application_id versionCode=$version_code versionName=$version_name minSdk=$min_sdk compileSdk=$compile_sdk targetSdk=$target_sdk"
