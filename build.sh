#!/usr/bin/env bash
set -euo pipefail

cd -- "$(dirname -- "${BASH_SOURCE[0]}")"
sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}
: "${sdk:?Define ANDROID_SDK_ROOT con la ruta al SDK de Android}"
tools=${ANDROID_BUILD_TOOLS:-"$sdk/build-tools/35.0.0"}
android="$sdk/platforms/android-35/android.jar"

output="$PWD/build"
app="$PWD/app/src/main"
mkdir -p "$output"/{classes,dex,generated}
rm -f -- "$output/unsigned.apk" "$output/aligned.apk"
find "$output/classes" "$output/dex" -type f -delete

"$tools/aapt2" compile --dir "$app/res" -o "$output/resources.zip"
"$tools/aapt2" link -I "$android" --manifest "$app/AndroidManifest.xml" \
    --java "$output/generated" --version-name 0.1.1 --version-code 2 -o "$output/unsigned.apk" "$output/resources.zip"

mapfile -d '' sources < <(find "$app/java" "$output/generated" -type f -name '*.java' -print0)
javac --release 17 -classpath "$android" -d "$output/classes" "${sources[@]}"
jar --create --file "$output/classes.jar" -C "$output/classes" .
"$tools/d8" --min-api 30 --lib "$android" --output "$output/dex" "$output/classes.jar"
(cd "$output/dex" && zip -q -0 "$output/unsigned.apk" classes.dex)
"$tools/zipalign" -f -p 4 "$output/unsigned.apk" "$output/aligned.apk"

if [[ -n ${PULSAVOZ_KEYSTORE:-} ]]; then
    keystore=$PULSAVOZ_KEYSTORE
    alias=${PULSAVOZ_KEY_ALIAS:?Define PULSAVOZ_KEY_ALIAS}
    : "${PULSAVOZ_KEYSTORE_PASSWORD:?Define PULSAVOZ_KEYSTORE_PASSWORD}"
    export PULSAVOZ_KEYSTORE_PASSWORD
    PULSAVOZ_KEY_PASSWORD=${PULSAVOZ_KEY_PASSWORD:-$PULSAVOZ_KEYSTORE_PASSWORD}
    export PULSAVOZ_KEY_PASSWORD
    store_password=env:PULSAVOZ_KEYSTORE_PASSWORD
    key_password=env:PULSAVOZ_KEY_PASSWORD
else
    keystore="$output/debug.keystore"
    alias=androiddebugkey
    store_password=pass:android
    key_password=pass:android
    if [[ ! -f $keystore ]]; then
        keytool -genkeypair -keystore "$keystore" -storepass android -keypass android \
            -alias "$alias" -keyalg RSA -keysize 2048 -validity 3650 -dname "CN=One Touch AI Debug"
    fi
fi
"$tools/apksigner" sign --ks "$keystore" --ks-key-alias "$alias" \
    --ks-pass "$store_password" --key-pass "$key_password" \
    --out "$output/OneTouchAI.apk" "$output/aligned.apk"
"$tools/apksigner" verify --verbose "$output/OneTouchAI.apk"
