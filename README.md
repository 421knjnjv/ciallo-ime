# Ciallo 输入法

Ciallo 输入法是一个 Android 中文输入法：手机竖屏使用底部全宽键盘、手机横屏使用悬浮键盘，平板使用悬浮键盘。前端使用 Kotlin 与 Android 原生 View / Canvas 自写，拼音引擎基于 [librime](https://github.com/rime/librime)（JNI）。

> 当前版本：1.6.2（versionCode 10） · 包名 `com.ciallo.ime` · minSdk 26 / targetSdk 36
>
> 设计文档：[docs/PLAN.md](docs/PLAN.md)

## 特性

- **设备形态**：手机（最小宽度 < 600dp）竖屏使用**底部固定全宽键盘**（约 232dp 总高，其中底排下方约 16dp 留白；按键行高约 43dp；禁用单手模式）；横屏使用**悬浮键盘**（可拖动/缩放，默认约 67% 宽、约 240dp 高、半透明）；平板（≥600dp）双方向使用悬浮键盘
- **悬浮键盘（平板与手机横屏）**：没有固定底栏；顶部拖动把手、右下角 48dp 缩放把手、单手模式，位置和尺寸分别记忆
- **共用顶栏**：工具栏和候选栏合并为同一行固定 44dp 顶栏——空闲显示 剪贴板 / 单手键盘 / emoji 入口（手机竖屏禁用单手，隐藏「单手键盘」），输入中或出现候选时切换为横向滚动的候选栏
- **布局**：平板与手机横屏悬浮为 顶部把手 → 共用顶栏 → 26 键 QWERTY；手机竖屏底部全宽，无把手
- **透明键盘**：横屏悬浮键盘默认半透明（面板/键帽背景带透明度，文字保持不透明），设置页「透明键盘」可关闭；竖屏保持不透明
- **按键**：Shift 单击持久大写锁；中 / 英切换；退格、空格、回车、符号入口；去掉语音、手写、GIF、贴纸等
- **中文输入**：librime 1.19.0 + `luna_pinyin_simp` + `rime-essay` + OpenCC；六组可独立开关的模糊音；整句、部分选词、输入中补全；用户词典与个人学习；下一词预测和惯用词组学习
- **数字 / 符号键盘**：按 Gboard 风格四行布局；`12/34` 在主数字 / 符号页与独立数字小键盘之间切换；`=\<` 打开十类符号库并保留最近使用
- **英文输入**：内置 46,717 个英文词条及词频，支持离线补全、词组和下一词联想、个人词频学习；地址栏、禁用建议、禁止个性化学习等受限字段也可使用本地英文联想（不学习、不联网）；大写锁或直出场景不联想
- **浏览器地址/搜索栏**：按当前中英状态输入，可一键切到中文拼音；地址栏不启用英文补全、在线联想和个人学习
- **联网联想（默认关闭）**：开启后通过 HTTPS 请求公开搜索联想接口（百度），只发送当前 2–32 个字母；密码、禁止个性化学习等输入框跳过请求；候选标有「联网」，失败自动回退离线
- **辅助功能**：剪贴板历史（最近 10 条，去重、本机持久化、跳过敏感内容，可在设置中暂停保存或清空）、emoji、符号最近使用、中文设置页与启用引导
- **隐私**：默认离线；除 `INTERNET` 外不申请其它权限；无广告、统计或遥测；不记录按键日志；系统备份关闭

## 构建

### 环境

- JDK 17
- Android SDK：`platforms;android-36`、`build-tools;36.0.0`
- Android NDK `28.2.13676358`、CMake `3.22.1`（SDK 自带的 `cmake/3.22.1/bin/ninja`）
- 额外的 CMake 3.25+（librime 1.19.0 的构建要求）
- Gradle Wrapper 9.3.1（仓库自带 `./gradlew`）

安装 SDK 组件示例：

```bash
sdkmanager "platforms;android-36" "build-tools;36.0.0" "ndk;28.2.13676358" "cmake;3.22.1"
```

### 1. 构建 librime 原生库

仓库**不包含**预编译的 `libciallo_rime.so`，需要自行生成（避免把构建机器的路径带进产物）。

```bash
export ANDROID_HOME=/path/to/android-sdk
# 确保 command -v cmake 是 3.25 或更高（可 pip install cmake）
bash scripts/build-rime.sh .rime-build "$(command -v cmake)" "$ANDROID_HOME" 4
```

脚本会克隆 librime 1.19.0（固定 commit）、初始化依赖子模块、下载 Boost 1.88.0，并交叉编译出：

```text
app/src/main/jniLibs/arm64-v8a/libciallo_rime.so
```

- 该目录已加入 `.gitignore`，不要提交
- 只提供 `arm64-v8a` 原生库；其它 ABI 使用 Kotlin 备用引擎
- 没有原生库时应用仍能编译运行，但拼音会退回内置 Kotlin 引擎，词库覆盖和排序会弱很多

### 2. 构建 APK

```bash
./gradlew :app:assembleDebug
# 或
./gradlew :app:assembleRelease
```

Release 签名通过环境变量注入：

- `CIALLO_RELEASE_KEYSTORE`：keystore 文件路径
- `CIALLO_RELEASE_PASSWORD`：keystore 与 key 口令（别名 `ciallo`）

签名密钥不要提交到仓库。也可以先用 debug 包验证。

### 测试

```bash
./gradlew :app:testDebugUnitTest :app:lint
```

## 项目结构

```text
app/
  src/main/java/com/ciallo/ime/       输入法服务、悬浮窗口、键盘、候选、面板、设置
  src/main/java/com/ciallo/ime/input/ 拼音引擎封装、联网联想
  src/main/cpp/rime_bridge.cpp        librime 的 JNI 桥
  src/main/assets/rime/               朙月拼音、essay、OpenCC 数据及许可
  src/main/assets/english-*           英文词频与联想数据
  src/test/                            JVM 单元测试
scripts/                              librime 构建、离线构建与数据生成脚本
docs/PLAN.md                          设计与产品方案
NOTICE.md                             第三方组件与数据许可
```

## 隐私说明

- 默认完全离线，不联网。只有用户在设置中打开「联网联想」后，才会请求 `https://suggestion.baidu.com/su`，且请求只包含当前 2–32 个拼音或英文字母
- 不发送账号、设备标识或整段文本；不接入统计、广告或日志上报
- 本地保存的内容：设置、中文 Rime 用户词典、中英文个人学习数据、符号与 emoji 最近使用记录、剪贴板历史（最多 10 条）；都存在应用私有目录，系统备份已关闭（`allowBackup=false`）
- 密码、邮箱等直出字段不联想；地址栏、禁用建议、禁止个性化学习等受限文本框可显示本地离线英文联想（只使用内置静态词表/预测表），但不学习、不写个人词频、不联网、不采集剪贴板，剪贴板面板隐藏预览
- 剪贴板历史只保存本机最近 10 条纯文本，跳过带 Android 敏感标记的内容；密码/敏感输入框不采集；设置可暂停保存或清空历史；「清空历史」和「清空系统剪贴板」是分开的操作
- 应用设置中提供清空个人学习数据、符号记录、剪贴板历史和系统剪贴板的入口

## 已知限制

- 仓库是在没有 Android 真机/模拟器的构建环境中开发的；功能验证以构建、JVM 单元测试和主机 JNI 冒烟测试为主，悬浮窗、点透、旋转、分屏和各厂商 ROM 行为需要真机验收
- 英文下一词模型使用内置词表、常用搭配与个人统计，覆盖范围有限
- 百度是第三方公开接口，结果与可用性由百度决定；接口变动时可能没有联网结果，离线输入不受影响
- 非 arm64 设备使用 Kotlin 备用引擎
- Android 10+ 限制后台剪贴板访问：键盘未活动期间复制的内容可能无法补录
- 手机底部模式依赖宿主应用对 IME Insets 的处理；应用自有边到边/动画策略、导航栏、分屏和横竖屏行为需要真机验收

## 许可证

本项目代码以 [GPL-3.0](LICENSE) 发布。

第三方组件与数据的许可见 [NOTICE.md](NOTICE.md) 以及：

- `app/src/main/assets/rime/licenses/`
- `app/src/main/assets/english-frequencies-license.txt`
- `app/src/main/assets/unicode-license.txt`

Copyright (C) 2026 Ciallo 输入法 contributors
