#!/usr/bin/env bash
# Builds AdFreeTube.apk with plain SDK tools (no Gradle).
# Needs: Android SDK build-tools + a platform, JDK 11+, Maven (for downloading ExoPlayer).
set -euo pipefail
cd "$(dirname "$0")"

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"
BT="$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)"
AJAR="$(ls -d "$SDK"/platforms/android-* | sort -V | tail -1)/android.jar"
echo "build-tools: $BT"
echo "android.jar: $AJAR"

B=build
rm -rf "$B"
mkdir -p "$B"/{gen,classes,jars,aar,rescompiled,dex,deps}

# 1) ExoPlayer (media3) + its dependencies, from Google Maven / Maven Central
mvn -q -B -f deps/pom.xml dependency:copy-dependencies -DoutputDirectory="$(pwd)/$B/deps"

# 2) Unpack AARs: take classes.jar, compile any resources they carry
i=0
for f in "$B"/deps/*.aar; do
  [ -e "$f" ] || continue
  n="$(basename "$f" .aar)"
  mkdir -p "$B/aar/$n"
  unzip -q -o "$f" -d "$B/aar/$n"
  [ -f "$B/aar/$n/classes.jar" ] && cp "$B/aar/$n/classes.jar" "$B/jars/$n.jar"
  if [ -d "$B/aar/$n/res" ] && [ -n "$(ls -A "$B/aar/$n/res")" ]; then
    i=$((i+1))
    "$BT/aapt2" compile --dir "$B/aar/$n/res" -o "$B/rescompiled/lib$i.zip"
  fi
done
cp "$B"/deps/*.jar "$B/jars/" 2>/dev/null || true

# 3) Compile app resources and link (generates R.java)
"$BT/aapt2" compile --dir res -o "$B/app-res.zip"
LIBRES=""
for z in "$B"/rescompiled/*.zip; do [ -e "$z" ] && LIBRES="$LIBRES $z"; done
"$BT/aapt2" link -o "$B/base.apk" -I "$AJAR" --manifest AndroidManifest.xml \
  --java "$B/gen" --min-sdk-version 21 --target-sdk-version 31 \
  --version-code 1 --version-name 1.0 --auto-add-overlay \
  "$B/app-res.zip" $LIBRES

# 4) Compile Java
CP="$AJAR"
for j in "$B"/jars/*.jar; do CP="$CP:$j"; done
find src "$B/gen" -name '*.java' > "$B/sources.txt"
javac --release 8 -encoding UTF-8 -Xlint:-options -nowarn -cp "$CP" -d "$B/classes" @"$B/sources.txt"

# 5) Dex (app classes + libraries)
CLASSES="$(find "$B/classes" -name '*.class')"
"$BT/d8" --release --min-api 21 --lib "$AJAR" --output "$B/dex" $CLASSES "$B"/jars/*.jar

# 6) Add dex files to the APK, align, sign
(cd "$B/dex" && zip -q ../base.apk classes*.dex)
"$BT/zipalign" -f -p 4 "$B/base.apk" "$B/aligned.apk"

KS=debug.keystore
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -storepass android -keypass android -alias debug \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=AdFreeTube"
fi
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --ks-key-alias debug --out "$B/AdFreeTube.apk" "$B/aligned.apk"

echo "DONE: $B/AdFreeTube.apk"
