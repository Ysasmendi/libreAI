#!/usr/bin/env bash
set -euo pipefail

cd -- "$(dirname -- "${BASH_SOURCE[0]}")"
output="$PWD/build"
app="$PWD/app/src/main"
name=LibreAI
package=dev.pulsavoz.bridge
link_args=()
case "${1:-}" in
    "") ;;
    --release) : ;; # Requires the original signing key below.
    --preview)
        name=LibreAI-Prueba
        package=dev.pulsavoz.bridge.preview
        link_args=(--rename-manifest-package "$package")
        ;;
    *) echo "Uso: ./build.sh [--release|--preview]" >&2; exit 2 ;;
esac
mkdir -p "$output"
# Never leave a stale APK at the requested path after a failed build.
rm -f -- "$output/$name.apk" "$output/$name.apk.idsig" "$output/$name.jar"
work=$(mktemp -d "$output/.compile.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT
mkdir -p "$work"/{classes,dex,generated}

sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}
: "${sdk:?Define ANDROID_SDK_ROOT con la ruta al SDK de Android}"
tools=${ANDROID_BUILD_TOOLS:-"$sdk/build-tools/35.0.0"}
android="$sdk/platforms/android-35/android.jar"

# Accept the previous names to keep existing signing environments working.
keystore=${LIBREAI_KEYSTORE:-${PULSAVOZ_KEYSTORE:-}}
if [[ ${1:-} == --release && -z $keystore ]]; then
    echo "La publicación requiere LIBREAI_KEYSTORE y la clave original." >&2
    exit 2
fi
if [[ -n $keystore && ${1:-} != --preview ]]; then
    alias=${LIBREAI_KEY_ALIAS:-${PULSAVOZ_KEY_ALIAS:-}}
    : "${alias:?Define LIBREAI_KEY_ALIAS}"
    export LIBREAI_KEYSTORE_PASSWORD=${LIBREAI_KEYSTORE_PASSWORD:-${PULSAVOZ_KEYSTORE_PASSWORD:-}}
    : "${LIBREAI_KEYSTORE_PASSWORD:?Define LIBREAI_KEYSTORE_PASSWORD}"
    export LIBREAI_KEY_PASSWORD=${LIBREAI_KEY_PASSWORD:-${PULSAVOZ_KEY_PASSWORD:-$LIBREAI_KEYSTORE_PASSWORD}}
    store_password=env:LIBREAI_KEYSTORE_PASSWORD
    key_password=env:LIBREAI_KEY_PASSWORD
else
    keystore="$output/debug.keystore"
    alias=androiddebugkey
    store_password=pass:android
    key_password=pass:android
    if [[ ! -f $keystore ]]; then
        keytool -genkeypair -keystore "$keystore" -storepass android -keypass android \
            -alias "$alias" -keyalg RSA -keysize 2048 -validity 3650 -dname "CN=LibreAI Debug"
    fi
    echo "Firma local de pruebas. Guarda build/debug.keystore para futuras actualizaciones."
fi

"$tools/aapt2" compile --dir "$app/res" -o "$work/resources.zip"
"$tools/aapt2" link -I "$android" --manifest "$app/AndroidManifest.xml" \
    --java "$work/generated" "${link_args[@]}" -o "$work/unsigned.apk" "$work/resources.zip"

mapfile -d '' sources < <(find "$app/java" "$work/generated" -type f -name '*.java' -print0)
javac --release 17 -encoding UTF-8 -Xlint:all -classpath "$android" -d "$work/classes" "${sources[@]}"
jar --create --file "$work/classes.jar" -C "$work/classes" .
"$tools/d8" --min-api 30 --lib "$android" --output "$work/dex" "$work/classes.jar"
(cd "$work/dex" && zip -q -0 "$work/unsigned.apk" classes.dex)
"$tools/zipalign" -f -p 4 "$work/unsigned.apk" "$work/aligned.apk"
"$tools/apksigner" sign --ks "$keystore" --ks-key-alias "$alias" \
    --ks-pass "$store_password" --key-pass "$key_password" --v4-signing-enabled false \
    --out "$work/signed.apk" "$work/aligned.apk"
"$tools/apksigner" verify --verbose --print-certs "$work/signed.apk"
"$tools/zipalign" -c -p 4 "$work/signed.apk"
"$tools/aapt2" dump badging "$work/signed.apk" > "$work/package.txt"
grep -F "package: name='$package'" "$work/package.txt"
grep -F "application-label:'LibreAI'" "$work/package.txt"
mv -f "$work/classes.jar" "$output/$name.jar"
mv -f "$work/signed.apk" "$output/$name.apk"
echo "APK verificado en build/$name.apk"
