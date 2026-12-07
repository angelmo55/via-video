#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_JAR:?Define ANDROID_JAR con la ruta a platforms/android-35/android.jar}"
: "${BUILD_TOOLS:?Define BUILD_TOOLS con la ruta a Android build-tools 35}"
: "${SIGNING_KEYSTORE:?Define SIGNING_KEYSTORE con la ruta al almacén de claves}"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/gen" "$work/classes" "$work/dex"
"$BUILD_TOOLS/aapt2" compile --dir res -o "$work/res.zip"
"$BUILD_TOOLS/aapt2" link -I "$ANDROID_JAR" --manifest AndroidManifest.xml --java "$work/gen" -o "$work/base.apk" "$work/res.zip"
mapfile -d '' sources < <(find src "$work/gen" -name '*.java' -print0)
if [[ -n "${ECJ_JAR:-}" ]]; then
  java -jar "$ECJ_JAR" -source 8 -target 8 -nowarn -classpath "$ANDROID_JAR" -d "$work/classes" "${sources[@]}"
else
  javac -source 8 -target 8 -classpath "$ANDROID_JAR" -d "$work/classes" "${sources[@]}"
fi
(cd "$work/classes" && zip -q -r "$work/classes.jar" .)
"$BUILD_TOOLS/d8" --min-api 26 --lib "$ANDROID_JAR" --output "$work/dex" "$work/classes.jar"
project=$PWD
(cd "$work/dex" && zip -q -0 "$work/base.apk" classes*.dex)
"$BUILD_TOOLS/zipalign" -f 4 "$work/base.apk" "$work/aligned.apk"
signing_args=(--ks "$SIGNING_KEYSTORE")
if [[ -n "${VIA_KEYSTORE_PASSWORD:-}" ]]; then
  signing_args+=(--ks-pass env:VIA_KEYSTORE_PASSWORD)
fi
"$BUILD_TOOLS/apksigner" sign "${signing_args[@]}" --out "$project/Via-Video.apk" "$work/aligned.apk"
"$BUILD_TOOLS/apksigner" verify "$project/Via-Video.apk"
rm -f "$project/Via-Video.apk.idsig"
