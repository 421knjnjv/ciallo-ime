# Ciallo 输入法

- 技术方案与产品需求见 `docs/PLAN.md`。
- 路线：独立 Kotlin Android App，前端全部自写（原生 View / Canvas）；拼音引擎使用 librime + JNI。
- 不 fork Trime，不做适配层 / 投影，不复制 GPL 代码。
- 构建：JDK 17、Gradle Wrapper 9.3.1、Android SDK 36（`ANDROID_HOME` 或 `local.properties`）。
- 原生引擎：`bash scripts/build-rime.sh <work-dir> <cmake-3.25+> "$ANDROID_HOME" [jobs]`，生成 `app/src/main/jniLibs/arm64-v8a/libciallo_rime.so`（该目录不入库；缺少时回退 Kotlin 引擎）。
- 构建 APK：`./gradlew :app:assembleDebug` 或 `:app:assembleRelease`。
- 不提交签名密钥、口令、APK 或本机路径。
