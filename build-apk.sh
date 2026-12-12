#!/usr/bin/env bash
# 热量 AI - 免 Gradle 构建脚本
set -euo pipefail

ANDROID_HOME="${ANDROID_HOME:?请设置 ANDROID_HOME}"
BUILD_TOOLS="${BUILD_TOOLS:-$ANDROID_HOME/build-tools/34.0.0}"
PLATFORM="${PLATFORM:-$ANDROID_HOME/platforms/android-34/android.jar}"

: "${KS_PATH:?请设置 KS_PATH}"
: "${KS_PASS:?请设置 KS_PASS}"
: "${KEY_ALIAS:?请设置 KEY_ALIAS}"
: "${KEY_PASS:?请设置 KEY_PASS}"

ROOT="$(cd "$(dirname "$0")" && pwd)"
APP="$ROOT/app/src/main"
OUT="$ROOT/build"

rm -rf "$OUT"
mkdir -p "$OUT/res" "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "==> 1/6 编译资源"
"$BUILD_TOOLS/aapt2" compile --dir "$APP/res" -o "$OUT/res.zip"

echo "==> 2/6 链接资源"
"$BUILD_TOOLS/aapt2" link \
  -o "$OUT/base.apk" -I "$PLATFORM" \
  --manifest "$APP/AndroidManifest.xml" \
  -A "$APP/assets" --java "$OUT/gen" \
  --min-sdk-version 24 --target-sdk-version 34 \
  "$OUT/res.zip"

echo "==> 3/6 编译 Java"
javac -source 8 -target 8 -bootclasspath "$PLATFORM" -classpath "$PLATFORM" \
  -d "$OUT/classes" $(find "$APP/java" "$OUT/gen" -name "*.java")

echo "==> 4/6 转 dex"
java -cp "$BUILD_TOOLS/lib/d8.jar" com.android.tools.r8.D8 \
  --min-api 24 --output "$OUT/dex" $(find "$OUT/classes" -name "*.class")

echo "==> 5/6 打包 + 对齐"
cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT" && zip -q -j unsigned.apk dex/classes.dex)
"$BUILD_TOOLS/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

echo "==> 6/6 签名"
java -jar "$BUILD_TOOLS/lib/apksigner.jar" sign \
  --ks "$KS_PATH" --ks-pass "pass:$KS_PASS" \
  --ks-key-alias "$KEY_ALIAS" --key-pass "pass:$KEY_PASS" \
  --min-sdk-version 24 --v1-signing-enabled true --v2-signing-enabled true \
  --out "$OUT/calorie-ai.apk" "$OUT/aligned.apk"

echo
echo "完成: $OUT/calorie-ai.apk"
java -jar "$BUILD_TOOLS/lib/apksigner.jar" verify --min-sdk-version 24 "$OUT/calorie-ai.apk" \
  && echo "签名校验通过"
