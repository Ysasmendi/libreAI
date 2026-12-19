#!/usr/bin/env bash
# Linux, JDK 21, Maven 3.9, curl, unzip and Android SDK 35. No device required.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."
sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:?Falta el SDK de Android}}
base=${LIBREAI_TEST_CACHE:-"$PWD/build/test-cache"}
mkdir -p "$base"/{android,lib}
if [[ ! -s "$base/lib/robolectric-4.16.1.jar" ]]; then
    mvn -B -f tests/pom.xml org.apache.maven.plugins:maven-dependency-plugin:3.8.1:copy-dependencies \
        -DoutputDirectory="$base/lib"
fi
for aar in "$base"/lib/*.aar; do
    [[ -s ${aar%.aar}.jar ]] || unzip -p "$aar" classes.jar > "${aar%.aar}.jar"
done
# Android runtimes pinned to Robolectric 4.16.1's SDK provider.
for version in 11-robolectric-6757853-i7 13-robolectric-9030017-i7 15-robolectric-13954326-i7 16-robolectric-13921718-i7; do
    file="android-all-instrumented-$version.jar"
    if [[ ! -s "$base/android/$file" ]]; then
        url="https://repo.maven.apache.org/maven2/org/robolectric/android-all-instrumented/$version/$file"
        hash=$(curl -fsSL --retry 2 "$url.sha512")
        curl -fsSL --retry 2 "$url" -o "$base/android/$file.part"
        echo "$hash  $base/android/$file.part" | sha512sum -c -
        mv "$base/android/$file.part" "$base/android/$file"
    fi
done

./build.sh
out=$(mktemp -d "$PWD/build/.tests.XXXXXXXX")
trap 'rm -rf -- "$out"' EXIT
mkdir -p "$out/com/android/tools" "$out/assets"
javac --release 17 -encoding UTF-8 -cp "build/LibreAI.jar:$base/lib/*:$sdk/platforms/android-35/android.jar" \
    -d "$out" tests/*Test.java
cat > "$out/com/android/tools/test_config.properties" <<PROPS
android_merged_manifest=$PWD/app/src/main/AndroidManifest.xml
android_merged_resources=$PWD/app/src/main/res
android_merged_assets=$out/assets
android_resource_apk=$PWD/build/LibreAI.apk
android_custom_package=dev.pulsavoz.bridge
PROPS
"${JAVA_TEST:-java}" -XX:ActiveProcessorCount=2 -Xmx2100m \
    -Drobolectric.offline=true -Drobolectric.dependency.dir="$base/android" \
    -Drobolectric.enabledSdks="${API_LIST:-30,33,35,36}" \
    -cp "$out:build/LibreAI.jar:$base/lib/*:$base/android/android-all-instrumented-15-robolectric-13954326-i7.jar" \
    org.junit.runner.JUnitCore dev.pulsavoz.bridge.LibreAITest
