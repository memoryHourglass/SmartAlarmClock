#!/bin/bash
# 打包：aapt2 -> javac -> d8 -> python 追加 dex -> zipalign -> apksigner
set -e

# 可用环境变量覆盖：ANDROID_SDK 指向 Android SDK 根目录
SDK="${ANDROID_SDK:-/d/android-sdk}"
# 脚本所在目录即项目目录（需包含 AndroidManifest.xml / res / src）
PROJ="$(cd "$(dirname "$0")" && pwd)"

SDKW=$(cygpath -w "$SDK")
BTW="$SDKW\\build-tools\\34.0.0"
PLATFORM_W="$SDKW\\platforms\\android-34\\android.jar"
BT="$SDK/build-tools/34.0.0"

cd "$PROJ"
rm -rf build
mkdir -p build/gen build/classes build/dex

echo "==> 1/7 aapt2 compile"
"$BT/aapt2.exe" compile --dir res -o build/res.zip

echo "==> 2/7 aapt2 link"
"$BT/aapt2.exe" link \
  -o build/app-unsigned.apk \
  -I "$PLATFORM_W" \
  --manifest AndroidManifest.xml \
  -R build/res.zip \
  --java build/gen \
  --min-sdk-version 23 \
  --target-sdk-version 34 \
  --auto-add-overlay

echo "==> 3/7 javac"
find src build/gen -name '*.java' > build/sources.txt
javac -encoding UTF-8 -nowarn -source 8 -target 8 \
  -bootclasspath "$PLATFORM_W" \
  -d build/classes \
  @build/sources.txt

if [ ! -f "build/classes/com/dz/smartalarm/MainActivity.class" ]; then
  echo "JAVAC FAILED"
  exit 1
fi

echo "==> 4/7 d8"
find build/classes -name '*.class' > build/classes.txt
java -cp "$BTW\\lib\\d8.jar" com.android.tools.r8.D8 \
  --lib "$PLATFORM_W" --min-api 23 --release \
  --output build/dex @build/classes.txt

echo "==> 5/7 append classes.dex"
python - build/app-unsigned.apk build/dex/classes.dex <<'PYEOF'
import sys, zipfile
apk, dex = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(apk, 'a', zipfile.ZIP_DEFLATED) as z:
    names = z.namelist()
    for n in list(names):
        if n == 'classes.dex':
            z.remove(n) if hasattr(z, 'remove') else None
    z.write(dex, 'classes.dex')
print("   dex packed:", [n for n in zipfile.ZipFile(apk).namelist() if 'dex' in n])
PYEOF

echo "==> 6/7 zipalign"
"$BT/zipalign.exe" -f -p 4 build/app-unsigned.apk build/app-aligned.apk

echo "==> 7/7 sign"
KS="$PROJ/debug.keystore"
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -alias smart -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass smart123 -keypass smart123 \
    -dname "CN=SmartAlarm,OU=DZ,O=DZ,L=BeiJing,ST=BeiJing,C=CN"
fi
java -jar "$BTW\\lib\\apksigner.jar" sign \
  --ks "$KS" --ks-pass pass:smart123 --key-pass pass:smart123 \
  --out build/SmartAlarm.apk build/app-aligned.apk

java -jar "$BTW\\lib\\apksigner.jar" verify build/SmartAlarm.apk
ls -lh build/SmartAlarm.apk
echo "BUILD OK"
