#!/usr/bin/env bash
# 来什么干什么 · VPN 版 — 一键构建脚本（aapt2 → javac → d8 → zipalign → apksigner）
# 依赖：JDK 17、Android SDK（platform 34 或 35）、build-tools 34.0.0
set -euo pipefail
cd "$(dirname "$0")"
SRC=src/main
OUT=build
DIST=../dist
VER_CODE=${VER_CODE:-13}
VER_NAME=${VER_NAME:-2.2.0}

if [ -n "${ANDROID_HOME:-}" ]; then SDK="$ANDROID_HOME"
elif [ -n "${ANDROID_SDK_ROOT:-}" ]; then SDK="$ANDROID_SDK_ROOT"
else SDK="$HOME/android-sdk"; fi
if [ -n "${BUILD_TOOLS:-}" ]; then BT="$BUILD_TOOLS"
else BT="$(ls -d "$SDK"/build-tools/* 2>/dev/null | sort -V | tail -1 || true)"; fi
if [ -z "${ANDROID_JAR:-}" ]; then
  if [ -f "$SDK/platforms/android-35/android.jar" ]; then ANDROID_JAR="$SDK/platforms/android-35/android.jar"
  else ANDROID_JAR="$SDK/platforms/android-34/android.jar"; fi
fi
if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/javac" ]; then JAVAC="$JAVA_HOME/bin/javac"
else JAVAC="$(command -v javac || true)"; fi

for tool in "$BT/aapt2" "$BT/d8" "$BT/zipalign"; do
  [ -x "$tool" ] || { echo "缺少构建工具：$tool（请设置 ANDROID_HOME / BUILD_TOOLS）"; exit 1; }
done
[ -f "$ANDROID_JAR" ] || { echo "缺少 android.jar：$ANDROID_JAR"; exit 1; }
[ -n "$JAVAC" ] && [ -x "$JAVAC" ] || { echo "缺少 javac（请安装 JDK 17 或设置 JAVA_HOME）"; exit 1; }

OUT_APK=${OUT_APK:-$DIST/LaiShenMeGanShenMe-VPN-${VER_NAME}.apk}
rm -rf "$OUT"; mkdir -p "$OUT/gen" "$OUT/classes" "$(dirname "$OUT_APK")"

echo "[1/6] aapt2 compile"
"$BT/aapt2" compile --dir "$SRC/res" -o "$OUT/res.zip"
echo "[2/6] aapt2 link"
"$BT/aapt2" link -o "$OUT/base.apk" -I "$ANDROID_JAR" --manifest "$SRC/AndroidManifest.xml" \
  -A "$SRC/assets" --java "$OUT/gen" --min-sdk-version 21 --target-sdk-version 34 \
  --version-code "$VER_CODE" --version-name "$VER_NAME" --auto-add-overlay "$OUT/res.zip"
echo "[3/6] javac"
"$JAVAC" -source 8 -target 8 -nowarn -encoding UTF-8 -bootclasspath "$ANDROID_JAR" \
  -classpath "$ANDROID_JAR" -d "$OUT/classes" $(find "$SRC/java" "$OUT/gen" -name "*.java")
test -f "$OUT/classes/com/jingping/clean/AdBlockService.class" || { echo "COMPILE FAILED"; exit 1; }
echo "[4/6] d8"
"$BT/d8" --release --min-api 21 --lib "$ANDROID_JAR" --output "$OUT" $(find "$OUT/classes" -name "*.class")
echo "[5/6] package"
(cd "$OUT" && cp base.apk unsigned.apk && zip -q -j unsigned.apk classes.dex)
echo "[6/6] align + sign"
"$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
if [ -n "${KEYSTORE:-}" ] && [ -f "$KEYSTORE" ]; then
  : "${KS_PASS:?请设置 KS_PASS（签名仓库口令）}"; : "${KS_ALIAS:?请设置 KS_ALIAS（签名别名）}"
  KEY_PASS=${KEY_PASS:-$KS_PASS}
  "$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KEY_PASS" \
    --ks-key-alias "$KS_ALIAS" --min-sdk-version 21 --v1-signing-enabled true \
    --v2-signing-enabled true --v3-signing-enabled true --out "$OUT_APK" "$OUT/aligned.apk"
  "$BT/apksigner" verify --verbose "$OUT_APK" | head -6
else
  echo "未提供 KEYSTORE，输出未签名 APK（可用 Android Studio 或 apksigner 自行签名）"
  cp "$OUT/aligned.apk" "$OUT_APK"
fi
ls -lh "$OUT_APK"
