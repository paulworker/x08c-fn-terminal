> 说明：编译/安装前请先把 X08C 刷到官方 2.10.61 测试版（Android 9），见 [FLASHING.md](FLASHING.md)。

# 从源码构建 APK

本项目不使用 Gradle，直接通过 Android SDK 命令行工具构建（与实机验证时的流程一致）。

## 环境要求

- JDK 17（`javac` / `java` / `keytool`）
- Android SDK Platform 34（`platforms/android-34/android.jar`）
- Android SDK Build-Tools 34.0.0（`aapt2` / `aapt` / `zipalign` / `lib/d8.jar` / `lib/apksigner.jar`）
- Windows / Linux / macOS 均可；路径尽量避免中文目录（Windows 下 `aapt2` 对中文路径偶发权限问题）

## 一键构建

```bash
export ANDROID_SDK_ROOT=/path/to/android-sdk
export JAVA_HOME=/path/to/jdk17

# 使用你自己的签名密钥（不要使用仓库外的私钥提交到仓库）
export KEYSTORE=/path/to/your.keystore
export KS_PASS='your-store-password'
export KEY_ALIAS='your-key-alias'
export KEY_PASS='your-key-password'

bash scripts/build_apk.sh
# 输出：app/dist/x08c-fn-terminal-v2.5.7.apk
```

## 手动构建步骤

在仓库根目录执行：

```bash
APP=app
WORK=.build
BT="$ANDROID_SDK_ROOT/build-tools/34.0.0"
AJAR="$ANDROID_SDK_ROOT/platforms/android-34/android.jar"
mkdir -p "$WORK/gen" "$WORK/classes" "$WORK/dexout"

# 1. 编译资源
"$BT/aapt2" compile --dir "$APP/res" -o "$WORK/res.zip"
"$BT/aapt2" link -o "$WORK/base.apk" -I "$AJAR" \
  --manifest "$APP/AndroidManifest.xml" -R "$WORK/res.zip" \
  --java "$WORK/gen" --auto-add-overlay

# 2. 编译 Java
find "$APP/src" "$WORK/gen" -name "*.java" > "$WORK/sources.txt"
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 8 -target 8 \
  -classpath "$AJAR" -d "$WORK/classes" @"$WORK/sources.txt"

# 3. 转 dex
find "$WORK/classes" -name "*.class" > "$WORK/classes.txt"
"$JAVA_HOME/bin/java" -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 \
  --release --lib "$AJAR" --min-api 28 --output "$WORK/dexout" @"$WORK/classes.txt"

# 4. 打包、对齐、签名
cp "$WORK/base.apk" "$WORK/unsigned.apk"
cp "$WORK/dexout/classes.dex" "$WORK/classes.dex"
(cd "$WORK" && "$BT/aapt" add unsigned.apk classes.dex)
"$BT/zipalign" -f 4 "$WORK/unsigned.apk" "$WORK/aligned.apk"
"$JAVA_HOME/bin/java" -jar "$BT/lib/apksigner.jar" sign \
  --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" \
  --key-pass "pass:$KEY_PASS" --ks-key-alias "$KEY_ALIAS" \
  --out app/dist/x08c-fn-terminal-v2.5.7.apk "$WORK/aligned.apk"

# 5. 校验签名
"$JAVA_HOME/bin/java" -jar "$BT/lib/apksigner.jar" verify --print-certs \
  app/dist/x08c-fn-terminal-v2.5.7.apk
```

## 签名密钥说明

- 仓库 **不包含** 原作者的 `fnterm.keystore` 与密码；首次发布 APK 时使用原作者自签名证书（CN=FnTerm），升级安装需要同一证书签名。
- 如果你要长期维护自己的分支，请生成并妥善保管自己的 keystore，并替换 `AndroidManifest.xml` 版本号后重新构建：

```bash
keytool -genkeypair -v -keystore my-release.keystore -alias mykey \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=MyTerminal, O=MyOrg, C=CN"
```

## 版本号

修改 `app/AndroidManifest.xml` 中：

- `android:versionCode`：整数，每次发布 +1
- `android:versionName`：展示版本号，例如 `2.5.0`

## 调试

```bash
adb install -r app/dist/x08c-fn-terminal-v2.5.7.apk
adb shell am start -n com.x08c.fnterminal/.MainActivity
adb logcat -s AndroidRuntime | tail -n 50
```
