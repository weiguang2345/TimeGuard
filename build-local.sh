#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$PWD/../tools}}
bt=$sdk/build-tools/35.0.0
[ -d "$bt" ] || bt=$sdk/android-15
jar=$sdk/platforms/android-35/android.jar
[ -f "$jar" ] || jar=$sdk/android-35/android.jar
src=app/src/main
out=build/local
rm -rf "$out"
mkdir -p "$out"/{gen,classes,dex}
sed 's/<manifest /<manifest package="app.timeguard.android" /' "$src/AndroidManifest.xml" > "$out/AndroidManifest.xml"
"$bt/aapt2" compile --dir "$src/res" -o "$out/resources.zip"
"$bt/aapt2" link -I "$jar" --manifest "$out/AndroidManifest.xml" --java "$out/gen" --min-sdk-version 26 --target-sdk-version 35 --version-code 211 --version-name 2.1.1 -o "$out/base.apk" "$out/resources.zip"
find "$src/java" "$out/gen" -name '*.java' > "$out/files"
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath "$jar" -cp "$bt/core-lambda-stubs.jar:app/libs/api.jar:app/libs/aidl.jar:app/libs/provider.jar:app/libs/shared.jar:app/libs/annotation.jar" -d "$out/classes" @"$out/files"
(cd "$out/classes"; zip -qr ../app.jar .)
"$bt/d8" --release --min-api 26 --lib "$jar" --output "$out/dex" "$out/app.jar" app/libs/{api,aidl,provider,shared}.jar
(cd "$out/dex"; zip -q ../base.apk classes*.dex)
"$bt/zipalign" -f 4 "$out/base.apk" "$out/aligned.apk"
ks=${TG_KEYSTORE:-$HOME/.android/timeguard-local.jks}
alias=${TG_ALIAS:-timeguard}
mkdir -p "$(dirname "$ks")"
export TG_PASS=${TG_PASS:-android}
export TG_KEY_PASS=${TG_KEY_PASS:-$TG_PASS}
if [ ! -f "$ks" ]; then
 keytool -genkeypair -alias "$alias" -storetype PKCS12 -keyalg RSA -keysize 3072 -validity 10000 -keystore "$ks" -storepass:env TG_PASS -dname "CN=TimeGuard Local"
fi
"$bt/apksigner" sign --ks "$ks" --ks-pass env:TG_PASS --ks-key-alias "$alias" --key-pass env:TG_KEY_PASS --out "$out/TimeGuard.apk" "$out/aligned.apk"
"$bt/apksigner" verify --verbose --print-certs "$out/TimeGuard.apk"
"$bt/zipalign" -c 4 "$out/TimeGuard.apk"
sha256sum "$out/TimeGuard.apk"
