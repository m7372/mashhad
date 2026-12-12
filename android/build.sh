#!/usr/bin/env bash
# بناء APK لمشروع مَشهد دون Gradle (يحتاج JDK 17 + Android SDK build-tools 34 + platform 34)
set -e
SDK="${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}"
BT="$SDK/build-tools/34.0.0"
AJ="$SDK/platforms/android-34/android.jar"
OUT="build"

[ -f "$OUT/mashhad.jks" ] && cp "$OUT/mashhad.jks" /tmp/_keep.jks; rm -rf "$OUT"; mkdir -p "$OUT/gen" "$OUT/obj" "$OUT/dex"; [ -f /tmp/_keep.jks ] && mv /tmp/_keep.jks "$OUT/mashhad.jks"

"$BT/aapt2" compile --dir res -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/base.apk" -I "$AJ" --manifest AndroidManifest.xml \
  -R "$OUT/res.zip" --java "$OUT/gen" -A assets --auto-add-overlay \
  --min-sdk-version 24 --target-sdk-version 34

javac -classpath "$AJ" -source 1.8 -target 1.8 -d "$OUT/obj" \
  $(find src "$OUT/gen" -name '*.java')

# d8 الافتراضي يطلب ذاكرة 2GB؛ نستدعيه مباشرة بذاكرة أقل
java -Xmx800m -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 \
  --lib "$AJ" --min-api 24 --output "$OUT/dex" $(find "$OUT/obj" -name '*.class')

(cd "$OUT/dex" && zip -q ../base.apk classes.dex)
"$BT/zipalign" -f -p 4 "$OUT/base.apk" "$OUT/aligned.apk"

if [ ! -f "$OUT/mashhad.jks" ]; then
  keytool -genkeypair -keystore "$OUT/mashhad.jks" -alias mashhad -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass mashhad -keypass mashhad \
    -dname "CN=Mashhad Studio, O=Mashhad, C=IN"
fi

java -Xmx800m -jar "$BT/lib/apksigner.jar" sign \
  --ks "$OUT/mashhad.jks" --ks-pass pass:mashhad --key-pass pass:mashhad \
  --min-sdk-version 24 --v1-signing-enabled true --v2-signing-enabled true \
  --out "$OUT/mashhad-studio.apk" "$OUT/aligned.apk"

echo "تم: $OUT/mashhad-studio.apk"
