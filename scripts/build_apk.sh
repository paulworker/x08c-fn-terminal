#!/usr/bin/env bash
# 无 Gradle 构建脚本：aapt2 -> javac -> d8 -> zipalign -> apksigner
# 依赖：JDK 17、Android SDK Platform 34、Build-Tools 34.0.0
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APP="$ROOT/app"
WORK="${BUILD_DIR:-$ROOT/.build}"
OUT="${1:-$ROOT/app/dist/x08c-fn-terminal-v2.5.3.apk}"

: "${ANDROID_SDK_ROOT:?请设置 ANDROID_SDK_ROOT 指向 Android SDK 目录}"
: "${JAVA_HOME:?请设置 JAVA_HOME 指向 JDK 17 目录}"
: "${KEYSTORE:?请设置 KEYSTORE 指向你的签名 keystore 文件}"
: "${KS_PASS:?请设置 KS_PASS 为 keystore 密码}"
: "${KEY_ALIAS:?请设置 KEY_ALIAS 为密钥别名}"
KEY_PASS="${KEY_PASS:-$KS_PASS}"

BT="${ANDROID_BUILD_TOOLS:-$(ls -d "$ANDROID_SDK_ROOT"/build-tools/* 2>/dev/null | sort -V | tail -1)}"
PLATFORM="${ANDROID_PLATFORM:-android-34}"
AJAR="$ANDROID_SDK_ROOT/platforms/$PLATFORM/android.jar"

if [ ! -d "$BT" ]; then echo "找不到 build-tools，请设置 ANDROID_BUILD_TOOLS" >&2; exit 1; fi
if [ ! -f "$AJAR" ]; then echo "找不到 $AJAR，请安装 platform $PLATFORM" >&2; exit 1; fi
if [ ! -f "$KEYSTORE" ]; then echo "找不到 keystore: $KEYSTORE" >&2; exit 1; fi

mkdir -p "$WORK/gen" "$WORK/classes" "$WORK/dexout" "$(dirname "$OUT")"

echo "[1/5] 编译资源..."
"$BT/aapt2" compile --dir "$APP/res" -o "$WORK/res.zip"
"$BT/aapt2" link -o "$WORK/base.apk" -I "$AJAR" \
  --manifest "$APP/AndroidManifest.xml" -R "$WORK/res.zip" \
  --java "$WORK/gen" --auto-add-overlay

echo "[2/5] 编译 Java..."
find "$APP/src" "$WORK/gen" -name "*.java" > "$WORK/sources.txt"
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 8 -target 8 \
  -classpath "$AJAR" -d "$WORK/classes" @"$WORK/sources.txt"

echo "[3/5] 生成 classes.dex..."
find "$WORK/classes" -name "*.class" > "$WORK/classes.txt"
"$JAVA_HOME/bin/java" -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 \
  --release --lib "$AJAR" --min-api 28 --output "$WORK/dexout" @"$WORK/classes.txt"

echo "[4/5] 打包与对齐..."
cp "$WORK/base.apk" "$WORK/unsigned.apk"
cp "$WORK/dexout/classes.dex" "$WORK/classes.dex"
(cd "$WORK" && "$BT/aapt" add unsigned.apk classes.dex >/dev/null)
"$BT/zipalign" -f 4 "$WORK/unsigned.apk" "$WORK/aligned.apk"

echo "[5/5] 签名 -> $OUT"
"$JAVA_HOME/bin/java" -jar "$BT/lib/apksigner.jar" sign \
  --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" \
  --key-pass "pass:$KEY_PASS" --ks-key-alias "$KEY_ALIAS" \
  --out "$OUT" "$WORK/aligned.apk"

echo "完成：$OUT"
