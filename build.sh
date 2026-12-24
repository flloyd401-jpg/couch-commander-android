#!/bin/bash
# Build Couch Commander APK without Gradle: aapt2 + javac + d8 + zipalign + apksigner
set -e
cd "$(dirname "$0")"
export JAVA_HOME="$HOME/workspace/tools/jdk17"
export PATH="$JAVA_HOME/bin:$PATH"
export ANDROID_HOME="$HOME/workspace/tools/android-sdk"
BT="$ANDROID_HOME/build-tools/34.0.0"
AJAR="$ANDROID_HOME/platforms/android-34/android.jar"
export JAVA_TOOL_OPTIONS="-Djava.io.tmpdir=$PWD/build-tmp"
rm -rf build-tmp/classes build-tmp/dex
mkdir -p build-tmp/classes build-tmp/dex res/mipmap-mdpi res/mipmap-hdpi res/mipmap-xhdpi res/mipmap-xxhdpi res/mipmap-xxxhdpi

# launcher icons from master
ICON="icon-couch-commander-1024.png"
python3 - "$ICON" <<'PY'
from PIL import Image, ImageDraw
import sys, os
src = Image.open(sys.argv[1]).convert("RGBA")
for name, size in [("mdpi",48),("hdpi",72),("xhdpi",96),("xxhdpi",144),("xxxhdpi",192)]:
    d = f"res/mipmap-{name}"; os.makedirs(d, exist_ok=True)
    src.resize((size,size), Image.LANCZOS).save(f"{d}/ic_launcher.png")
    # round variant
    im = src.resize((size,size), Image.LANCZOS)
    mask = Image.new("L",(size,size),0)
    ImageDraw.Draw(mask).ellipse((0,0,size,size),fill=255)
    out = Image.new("RGBA",(size,size),(0,0,0,0)); out.paste(im,(0,0),mask)
    out.save(f"{d}/ic_launcher_round.png")
print("icons done")
PY

"$BT/aapt2" compile --dir res -o build-tmp/res.zip
"$BT/aapt2" link -o build-tmp/unsigned.apk -I "$AJAR" --manifest AndroidManifest.xml \
  -A assets build-tmp/res.zip --min-sdk-version 19 --target-sdk-version 34
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 17 -target 17 -cp "$AJAR" -d build-tmp/classes \
  src/com/tookus/irremote/*.java
"$BT/d8" --lib "$AJAR" --min-api 19 --output build-tmp/dex \
  $(find build-tmp/classes -name '*.class')
cd build-tmp && zip -q unsigned.apk -j dex/classes.dex && cd ..
"$BT/zipalign" -f 4 build-tmp/unsigned.apk build-tmp/aligned.apk
if [ ! -f debug.keystore ]; then
  "$JAVA_HOME/bin/keytool" -genkeypair -keystore debug.keystore -alias androiddebugkey \
    -keyalg RSA -keysize 2048 -validity 10000 -storepass android -keypass android \
    -dname "CN=Android Debug,O=Tookus,C=US" >/dev/null 2>&1
fi
mkdir -p "$HOME/workspace/your_files"
# Sign with the RELEASE key whenever it exists. A debug-signed build
# cannot update a release-signed install (or vice versa) -- Android
# reports that only as "App not installed" -- so the signing key must
# never depend on a manual re-sign step after this script.
if [ -f release/couch-commander-release.keystore ] && [ -f release/keystore-password.txt ]; then
  PASS=$(cat release/keystore-password.txt)
  "$BT/apksigner" sign --ks release/couch-commander-release.keystore \
    --ks-key-alias couchcommander --ks-pass "pass:$PASS" --key-pass "pass:$PASS" \
    --out "$HOME/workspace/your_files/tookus-ir-remote.apk" build-tmp/aligned.apk
  echo "signed with RELEASE key"
else
  "$BT/apksigner" sign --ks debug.keystore --ks-pass pass:android --key-pass pass:android \
    --out "$HOME/workspace/your_files/tookus-ir-remote.apk" build-tmp/aligned.apk
  echo "WARNING: signed with DEBUG key (no release keystore found)"
fi
cp "$HOME/workspace/your_files/tookus-ir-remote.apk" "$HOME/workspace/your_files/Couch Commander.apk"
"$BT/apksigner" verify --verbose "$HOME/workspace/your_files/tookus-ir-remote.apk" | head -5
"$BT/aapt2" dump badging "$HOME/workspace/your_files/tookus-ir-remote.apk" | head -8
ls -lh "$HOME/workspace/your_files/tookus-ir-remote.apk"
