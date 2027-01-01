# 来什么干什么 · 无障碍版

免 Root、不占 VPN 的安卓广告点击工具。包名 `com.jingping.a11y`，源码版本 1.6.0（versionCode 7），最低 Android 8.0（API 26），targetSdk 34。

> **版本说明**：本目录源码对应 v1.6.0；Release 中附带的 `LaiShenMeGanShenMe-A11y-v1.7.0.apk` 为 v1.7.0「省电优化版」——功能不变，在事件订阅、热窗口补扫、前台服务通知、心跳保活和扫描路径 5 处做了省电改造，详见 [`../preview/a11y-v1.7.0-preview.html`](../preview/a11y-v1.7.0-preview.html)。v1.7.0 的源码改动未包含在本仓库中。

## 原理

不用 VPN，不碰网络，靠安卓无障碍服务读取屏幕上的控件树：

- 监听 `TYPE_WINDOW_STATE_CHANGED` / `TYPE_WINDOW_CONTENT_CHANGED`
- 遍历当前窗口最多 800 个节点，用四类规则识别「跳过 / 关闭广告」按钮
- 命中就调 `performAction(ACTION_CLICK)` 代替你点

好处是不抢 VPN、可以和代理/抓包同时开、不需要 root；代价是广告素材已经下载完，只是把页面关掉。

## 四路匹配规则

| 路径 | 内容 | 例子 |
|---|---|---|
| 文字 | 明确的跳过类文案（长度 ≤16） | 跳过、跳过广告、点击跳过、关闭推广、skip ad |
| 描述 | 无障碍描述里的同义文案 | 关闭广告、close ad |
| 控件 id | 广告 SDK 的命名习惯（18 条） | `tt_splash_skip`（穿山甲）、`gdt_skip`（优量汇）、`ksad_skip`（快手）、`ad_close` |
| 关闭符号 | 屏幕出现「广告/推广/赞助」时才认的 × | ×、✕、X |

控件 id 那一路是覆盖面最大的：很多广告按钮上没有文字，只有 id，光靠文字永远匹配不到。

## 误点防护

- 输入法（用 `getEnabledInputMethodList()` 精确取，不猜包名）、桌面（`resolveActivity` 取）、`android`、`com.android.settings` 一律不碰
- 同一控件 2 秒内只点一次，全局 400ms 冷却，防止死循环
- 每个 App 可单独加白名单（填包名）

## 目录结构

```
src/main/
├── AndroidManifest.xml
├── java/com/jingping/a11y/
│   ├── AdA11yService.java    核心：无障碍事件、规则匹配、点击
│   ├── GuardService.java     前台守护，通知栏显示「已拦截 N 条」
│   ├── Watchdog.java         3 分钟心跳 + 划掉后秒级自启
│   ├── KeepAliveReceiver.java 开机/升级/解锁广播入口
│   ├── JpApp.java            进程入口，挂崩溃钩子
│   ├── LogBook.java          本地日志与崩溃堆栈
│   ├── MainActivity.java     首页
│   ├── FeedbackActivity.java 问题反馈 / 错误日志页
│   ├── LogActivity.java      点击记录
│   ├── RulesActivity.java    关键词与应用白名单
│   ├── BaseActivity.java     主题基类
│   ├── Prefs.java            配置与统计
│   ├── Palette.java          深/浅色配色
│   └── BlockLog.java         内存日志环形表
└── res/
    ├── xml/a11y_service.xml  无障碍服务配置（必须）
    ├── layout/               首页、日志、规则、反馈
    ├── drawable/             卡片、按钮、电源圆环
    ├── values/               字符串、颜色、样式（双主题）
    └── mipmap-*/             图标
```

## 编译

没有 Gradle，手工流水线：aapt2 → javac → d8 → zipalign → apksigner，脚本为 [`build.sh`](build.sh)。

| 组件 | 版本 | 说明 |
|---|---|---|
| JDK | 17 | 编译用，`-source 8 -target 8` |
| Android SDK Build-Tools | 34.0.0 | aapt2 / d8 / zipalign / apksigner |
| Android Platform | 34 或 35 | 提供 `android.jar`（`targetSdk` 是 34；脚本发现 Platform 35 时优先用 35） |

官方直链（解压即用，不必装 sdkmanager）：

- `https://dl.google.com/android/repository/build-tools_r34-linux.zip`
- `https://dl.google.com/android/repository/platform-35_r02.zip`（或 `platform-34_r02.zip`）

### 执行

```bash
export ANDROID_HOME=$HOME/android-sdk    # 或 ANDROID_SDK_ROOT
export JAVA_HOME=/usr/lib/jvm/java-17     # 可选
bash build.sh
# 输出：../dist/LaiShenMeGanShenMe-A11y-1.6.0.apk（默认未签名）
```

### 签名

仓库不包含原发布签名密钥，默认输出未签名 APK。如需签名，设置 `KEYSTORE` / `KS_PASS` / `KS_ALIAS`（`KEY_PASS` 可选）环境变量后重新执行 `build.sh`。自行构建的 APK 使用你自己的签名即可安装。

## 版本适配要点（Android 8–17）

- **minSdk 26**：Android 8 以下控件树 API 不完整，强行支持会误点
- **API 26+**：通知渠道必须建（`NotificationChannel`），否则通知不显示
- **API 33+**：`POST_NOTIFICATIONS` 运行时权限
- **API 34+**：前台服务必须声明 `foregroundServiceType`，这里用 `specialUse`
- **targetSdk 保持 34**：避免 Android 15 强制边到边导致布局错位
- **签名**：minSdk ≥ 24 时 v2 已足够，v1 可关

## 编译期坑

1. **不能用 lambda**。JDK 17 配 `-bootclasspath android.jar` 会找不到 `LambdaMetafactory`，写匿名内部类。
2. **`List.sort()` 要 API 24**，本项目 minSdk 26 可用，但为一致性仍用 `Collections.sort()`。
3. **无障碍配置的 `description` 必填**，否则系统设置页里是空白，用户不敢开。
4. **覆盖安装会关闭无障碍**：这是系统的安全行为，App 只能检测后提示用户重新开启，无法自动恢复。

## 已知边界

- 信息流内嵌广告没有关闭按钮，点不了
- 视频贴片广告没有跳过按钮同样无效
- 广告绘制在自绘 View（SurfaceView/WebView 内）时读不到控件
- 部分机型安全界面带 `FLAG_SECURE`，无障碍读不到内容