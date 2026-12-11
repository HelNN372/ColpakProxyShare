#!/usr/bin/env bash
set -euo pipefail
APP_ROOT="$(cd "$(dirname "$0")" && pwd)"
cd "$APP_ROOT"
EDITION="${1:-standard}"
case "$EDITION" in standard) ;; root) ;; *) echo "Expected standard or root" >&2; exit 2;; esac
export EDITION
COLPAK_KEYSTORE="${COLPAK_KEYSTORE:-$APP_ROOT/signing/colpak.p12}"
export COLPAK_KEYSTORE_PASSWORD="${COLPAK_KEYSTORE_PASSWORD:?Set the permanent signing password}"
[[ -f "$COLPAK_KEYSTORE" ]] || { echo "Permanent signing keystore missing" >&2; exit 1; }
rm -rf build/generated build/classes build/dex build/stage
SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$SDK_ROOT" ]]; then echo 'Set ANDROID_HOME to an SDK with platforms;android-35 and build-tools;35.0.0' >&2; exit 1; fi
BT="$SDK_ROOT/build-tools/35.0.0"
ANDROID_JAR="$SDK_ROOT/platforms/android-35/android.jar"
JAVA_BIN="${JAVA_HOME:+$JAVA_HOME/bin/}"
if [[ -f android-core-sources.tar.gz &&
      ( ! -f core-source/go.mod || ! -f xray-source/go.mod || ! -f mtg-source/go.mod ) ]]; then
    tar -xzf android-core-sources.tar.gz --skip-old-files
fi
mkdir -p build/generated build/classes build/dex build/stage/lib/arm64-v8a signing
if [[ ! -f app/src/main/jniLibs/arm64-v8a/libsingbox.so ]]; then ./build-core.sh; fi
if [[ ! -f app/src/main/jniLibs/arm64-v8a/libxray.so ]]; then ./build-xray.sh; fi
if [[ ! -f app/src/main/jniLibs/arm64-v8a/libmtg.so ]]; then ./build-mtg.sh; fi
"$BT/aapt2" compile --dir app/src/main/res -o build/resources.zip
python3 - <<'PY'
from pathlib import Path
manifest=Path('app/src/main/AndroidManifest.xml').read_text()
import os
root=os.environ['EDITION']=='root'
package='ru.colpak.share.root' if root else 'ru.colpak.share'
label='Колпак · Раздача ROOT' if root else 'Колпак · Раздача'
manifest=manifest.replace('${applicationId}',package).replace('${editionLabel}',label)
Path('build/AndroidManifest.xml').write_text(manifest.replace('<manifest ', '<manifest package="'+package+'" ', 1))
PY
"$BT/aapt2" link -A app/src/main/assets -o build/base.apk --manifest build/AndroidManifest.xml -I "$ANDROID_JAR" --java build/generated --min-sdk-version 26 --target-sdk-version 35 --custom-package ru.colpak.share --version-code 50 --version-name 2.0.27 build/resources.zip
mkdir -p build/shizuku
for module in api provider aidl shared; do
    curl --fail --location --retry 3 "https://repo.maven.apache.org/maven2/dev/rikka/shizuku/$module/13.1.5/$module-13.1.5.aar" -o "build/shizuku/$module.aar" || \
    curl --fail --location --retry 3 "https://maven-central.storage-download.googleapis.com/maven2/dev/rikka/shizuku/$module/13.1.5/$module-13.1.5.aar" -o "build/shizuku/$module.aar"
    unzip -p "build/shizuku/$module.aar" classes.jar > "build/shizuku/$module.jar"
done
find app/src/main/java "app/src/$EDITION/java" build/generated -name '*.java' > build/sources.txt
"${JAVA_BIN}javac" --release 8 -Xlint:-options -encoding UTF-8 -cp "$ANDROID_JAR:app/libs/*:build/shizuku/*" -d build/classes @build/sources.txt
"${JAVA_BIN}jar" cf build/app-classes.jar -C build/classes .
"$BT/d8" --lib "$ANDROID_JAR" --min-api 26 --output build/dex build/app-classes.jar app/libs/*.jar build/shizuku/*.jar
cp build/base.apk build/unsigned.apk
cp build/dex/classes.dex build/stage/
cp app/src/main/jniLibs/arm64-v8a/*.so build/stage/lib/arm64-v8a/
(cd build/stage && zip -q -r ../unsigned.apk classes.dex lib)
"$BT/zipalign" -P 16 -f 4 build/unsigned.apk build/aligned.apk
if [[ ! -f "$COLPAK_KEYSTORE" ]]; then
    echo "Permanent signing keystore missing: $COLPAK_KEYSTORE" >&2
    exit 1
fi
"$BT/apksigner" sign --ks "$COLPAK_KEYSTORE" --ks-key-alias colpak --ks-pass env:COLPAK_KEYSTORE_PASSWORD --key-pass env:COLPAK_KEYSTORE_PASSWORD --out build/ColpakProxyShare-$EDITION.apk build/aligned.apk
"$BT/apksigner" verify --verbose --print-certs build/ColpakProxyShare-$EDITION.apk
echo "APK: $APP_ROOT/build/ColpakProxyShare-$EDITION.apk"
