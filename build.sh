#!/bin/sh
# 用 aapt2 + javac + d8 + zipalign + apksigner 手动构建 APK，不依赖 Gradle
# 可选：在同目录放一个 local.env 覆盖 SDK / 工具路径（该文件不纳入版本控制），例如
#   SDK=/home/me/android-sdk
#   AAPT2=/usr/bin/aapt2
#   R8JAR=/path/to/r8-9.5.21.jar
set -e

PROJ=$(cd "$(dirname "$0")" && pwd)
OUT="$PROJ/build"

[ -f "$PROJ/local.env" ] && . "$PROJ/local.env"

SDK="${SDK:-${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/android-sdk}}}"
if [ -z "${BUILD_TOOLS:-}" ]; then
  BUILD_TOOLS=$(ls -d "$SDK"/build-tools/* 2>/dev/null | sort -V | tail -1 || true)
fi
AJAR="${ANDROID_JAR:-$(ls "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 || true)}"

# 工具优先级：显式变量 > PATH > build-tools 目录
resolve() {
  name=$1
  eval "cur=\$$name"
  if [ -n "$cur" ]; then echo "$cur"; return 0; fi
  shift
  for c in "$@"; do
    if command -v "$c" >/dev/null 2>&1; then command -v "$c"; return 0; fi
    if [ -x "$c" ]; then echo "$c"; return 0; fi
  done
  echo ""
}

AAPT2=$(resolve AAPT2 aapt2 "$BUILD_TOOLS/aapt2")
ZIPALIGN=$(resolve ZIPALIGN zipalign "$BUILD_TOOLS/zipalign")
APKSIGNER=$(resolve APKSIGNER apksigner "$BUILD_TOOLS/apksigner")
D8JAR=$(resolve R8JAR "$PROJ/tools/r8-9.5.21.jar")

for var in AAPT2 ZIPALIGN APKSIGNER D8JAR AJAR; do
  eval "val=\$$var"
  if [ -z "$val" ] || [ ! -e "$val" ]; then
    echo "缺少依赖 $var=${val:-<未找到>}" >&2
    if [ "$var" = "D8JAR" ]; then
      echo "请把 r8 的 jar 放到 tools/r8-9.5.21.jar，或设置 R8JAR：" >&2
      echo "  https://dl.google.com/dl/android/maven2/com/android/tools/r8/9.5.21/r8-9.5.21.jar" >&2
    fi
    if [ "$var" = "AJAR" ]; then
      echo "请安装 Android SDK platform（含 platforms/android-XX/android.jar），或设置 SDK / ANDROID_JAR" >&2
    fi
    exit 1
  fi
done

VERSION_CODE="${VERSION_CODE:-1}"
VERSION_NAME="${VERSION_NAME:-1.0}"
KEYSTORE="${KEYSTORE:-$PROJ/debug.keystore}"
KS_PASS="${KS_PASS:-android}"

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "==> aapt2 compile"
"$AAPT2" compile --dir "$PROJ/res" -o "$OUT/res.zip"

echo "==> aapt2 link"
"$AAPT2" link \
  -o "$OUT/base.apk" \
  -I "$AJAR" \
  --manifest "$PROJ/AndroidManifest.xml" \
  -R "$OUT/res.zip" \
  --java "$OUT/gen" \
  --min-sdk-version 29 \
  --target-sdk-version 33 \
  --version-code "$VERSION_CODE" \
  --version-name "$VERSION_NAME" \
  --auto-add-overlay

echo "==> javac"
javac -encoding UTF-8 -nowarn --release 8 -classpath "$AJAR" \
  -d "$OUT/classes" \
  $(find "$PROJ/java" "$OUT/gen" -name '*.java')

echo "==> d8 (R8)"
java -cp "$D8JAR" com.android.tools.r8.D8 --lib "$AJAR" --min-api 29 \
  --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')

echo "==> package dex"
cd "$OUT/dex"
zip -q -j "$OUT/base.apk" classes.dex

echo "==> zipalign"
cd "$OUT"
"$ZIPALIGN" -f 4 base.apk aligned.apk

echo "==> keystore"
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -keystore "$KEYSTORE" -alias rayjeah \
    -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -dname "CN=rayjeah, O=Android, C=CN" -keyalg RSA -keysize 2048 -validity 10950
fi

echo "==> apksigner"
"$APKSIGNER" sign \
  --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
  --out "$OUT/ExtraDimTile.apk" aligned.apk

"$APKSIGNER" verify --print-certs "$OUT/ExtraDimTile.apk" | head -4
ls -l "$OUT/ExtraDimTile.apk"
echo "==> done"
