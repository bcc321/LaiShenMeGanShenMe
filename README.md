# 来什么干什么 · LaiShenMeGanShenMe

> 免 Root 的 Android 广告拦截工具，同一套界面的双版本实现：**VPN 版**用本地 DNS 黑洞拦截广告域名，**无障碍版**用无障碍服务自动点掉「跳过 / 关闭广告」。两个版本都能独立使用，按需选择。

[![Android](https://img.shields.io/badge/Android-5.0%2B%20%2F%208.0%2B-3ddc84?logo=android&logoColor=white)](https://developer.android.com)
[![Language](https://img.shields.io/badge/Language-Java%208-orange)](vpn/src/main/java)
[![VPN](https://img.shields.io/badge/VPN%E7%89%88-v2.2.0-2f7cf6)](https://github.com/bcc321/LaiShenMeGanShenMe/releases/latest)
[![A11y](https://img.shields.io/badge/%E6%97%A0%E9%9A%9C%E7%A2%8D%E7%89%88-APK%20v1.7.0%20%2F%20%E6%BA%90%E7%A0%81%20v1.6.0-37d99a)](https://github.com/bcc321/LaiShenMeGanShenMe/releases/latest)
[![License](https://img.shields.io/badge/License-MIT-blue)](LICENSE)

<img src="docs/hero.png" width="280" alt="来什么干什么 无障碍版 v1.7.0 预览" />

## 两个版本怎么选

| | VPN 版（DNS 黑洞拦截） | 无障碍版（自动点跳过） |
| --- | --- | --- |
| 包名 | `com.jingping.clean` | `com.jingping.a11y` |
| 版本 | v2.2.0（versionCode 13） | 安装包 v1.7.0（versionCode 8）<br>仓库源码 v1.6.0（versionCode 7） |
| 系统要求 | Android 5.0+（minSdk 21） | Android 8.0+（minSdk 26） |
| 安装包大小 | 约 5 MB（内置 612,303 条规则库） | 约 480 KB |
| 原理 | 本地 `VpnService` 虚拟网卡截获 DNS 解析，命中广告库回 `0.0.0.0` | 无障碍服务读取控件树，命中「跳过 / 关闭广告」按钮代替你点 |
| 优点 | 不占无障碍；真实流量不经过任何服务器，无流量消耗、无速度损失 | 不占 VPN，可与代理 / 抓包同时开；广告素材已下载也能把页面关掉 |
| 限制 | 只能拦「域名解析」这一环：已缓存素材、HTTPDNS 直连、同域广告拦不到；状态栏会有系统 VPN 钥匙图标 | 需要开启无障碍服务；广告内容已下载，只是自动关闭页面；部分 ROM 会限制后台 |
| 目录 | [`vpn/`](vpn/) | [`accessibility/`](accessibility/) |

> **版本说明（如实告知）**：无障碍版仓库源码对应 v1.6.0；Release 中附带的安装包是 v1.7.0「省电优化版」——在原功能不变的前提下，把事件订阅、轮询、心跳与扫描路径做了 5 处省电改造（详见 [`preview/a11y-v1.7.0-preview.html`](preview/a11y-v1.7.0-preview.html)）。v1.7.0 的源码改动未包含在当前仓库中。

## 截图与预览

![无障碍版 v1.7.0 预览](docs/a11y-preview.png)

- `preview/a11y-v1.7.0-preview.html`：无障碍版 v1.7.0 省电优化交互预览，浏览器直接打开。
- `vpn/` 与 `accessibility/` 各自带有详细 README（原理、目录、编译期注意事项、已知边界）。

## 直接下载（所有人可下）

打开 [Releases 页面](https://github.com/bcc321/LaiShenMeGanShenMe/releases/latest)，无需登录 GitHub 即可下载：

| 文件 | 说明 |
| --- | --- |
| `LaiShenMeGanShenMe-VPN-v2.2.0.apk` | VPN 版安装包，Android 5.0+，约 5 MB |
| `LaiShenMeGanShenMe-A11y-v1.7.0.apk` | 无障碍版安装包（v1.7.0 省电优化版），Android 8.0+，约 480 KB |
| `LaiShenMeGanShenMe-source.zip` | 完整源码包：VPN 版 v2.2.0 源码 + 无障碍版 v1.6.0 源码 + 构建脚本 + 预览 + 文档 |
| `hero.png` / `a11y-preview.png` | 界面预览截图 |

也可以直接在线浏览 [`vpn/src/main/java`](vpn/src/main/java) 与 [`accessibility/src/main/java`](accessibility/src/main/java)，或在仓库页面点 **Code → Download ZIP** 下载整个仓库。

> 两个版本包名不同、图标相近，可以同时安装。安装未知来源 APK 时，系统可能会提示"未经商店验证"，选择继续安装即可。

## 从源码构建

两个版本都不依赖 Gradle，使用 `aapt2 → javac → d8 → zipalign → apksigner` 手工流水线，各自带独立的 `build.sh`。

**环境要求**

- JDK 17（编译目标 Java 8）
- Android SDK：Platform 34（脚本发现 Platform 35 时优先用 35；`targetSdk` 都是 34）、Build-Tools 34.0.0

```bash
export ANDROID_HOME=$HOME/android-sdk
export JAVA_HOME=/usr/lib/jvm/java-17    # 可选

# VPN 版（输出 dist/LaiShenMeGanShenMe-VPN-2.2.0.apk）
bash vpn/build.sh

# 无障碍版（源码 v1.6.0，输出 dist/LaiShenMeGanShenMe-A11y-1.6.0.apk）
bash accessibility/build.sh
```

默认输出**未签名** APK。如需签名，设置以下环境变量后重新执行对应脚本：

```bash
export KEYSTORE=/path/to/your.jks
export KS_PASS=你的仓库口令
export KS_ALIAS=你的别名
export KEY_PASS=你的密钥口令      # 与 KS_PASS 相同可省略
```

> 仓库不包含原发布签名密钥，Release 中提供的是已签名安装包；自行构建的 APK 使用你自己的签名即可安装。

## 项目结构

```text
LaiShenMeGanShenMe/
├── vpn/                         # VPN 版（com.jingping.clean，v2.2.0）
│   ├── README.md                # 原理、目录、编译期坑、规则库与拦截率口径
│   ├── build.sh                 # 一键构建脚本
│   ├── make_icon.py             # 图标生成脚本（Pillow）
│   ├── merge_lists.py           # 广告规则库合并脚本
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── assets/blocklist.txt # 主规则库（612,303 条，字典序，二分匹配）
│       ├── assets/extra.txt     # 补充规则
│       ├── java/com/jingping/clean/  # AdBlockService / Dns / DomainMatcher / Watchdog 等
│       └── res/                 # 布局、主题、图标
├── accessibility/               # 无障碍版（com.jingping.a11y，源码 v1.6.0）
│   ├── README.md                # 原理、四路匹配规则、误点防护、目录
│   ├── build.sh
│   ├── make_icon.py
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/jingping/a11y/  # AdA11yService / GuardService / Watchdog 等
│       └── res/                 # 布局、无障碍配置、主题、图标
├── preview/a11y-v1.7.0-preview.html  # 无障碍版 v1.7.0 省电极速预览
├── docs/                        # README 截图
├── LICENSE
└── .gitignore
```

## 权限说明

**VPN 版**：`INTERNET`、`ACCESS_NETWORK_STATE`、`FOREGROUND_SERVICE(_SYSTEM_EXEMPTED)`、`RECEIVE_BOOT_COMPLETED`、`POST_NOTIFICATIONS`、`WAKE_LOCK`、`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`；通过系统 `VpnService` 授权建立本地虚拟网卡（不代理真实流量，不连接远端服务器）。

**无障碍版**：`POST_NOTIFICATIONS`、`FOREGROUND_SERVICE(_SPECIAL_USE)`、`RECEIVE_BOOT_COMPLETED`、`WAKE_LOCK`；需要在系统设置中手动开启「来什么干什么 无障碍版」无障碍服务。

两个版本均无第三方统计 SDK、无账号体系、无远端服务器。

## 原理与已知边界

- **VPN 版**：只挂几条 `/32` 路由到本机进程，系统 DNS 指向 `10.111.222.2`；命中规则库立即回 `0.0.0.0`，未命中转发给上游公共 DNS。真实上网流量全程走设备原本的移动数据或 WiFi，不经过任何服务器。DNS 层拦不到已缓存素材、HTTPDNS 直连 IP、以及广告和正文同域下发的内容。
- **无障碍版**：监听窗口事件，遍历当前窗口控件树（最多 800 个节点），用文字、描述、控件 id、关闭符号四路规则识别「跳过 / 关闭广告」按钮并执行点击；输入法、桌面、系统设置、android 本体和用户白名单 App 一律不碰，同一控件 2 秒内只点一次、全局 400ms 冷却。

更多细节见 [`vpn/README.md`](vpn/README.md) 与 [`accessibility/README.md`](accessibility/README.md)。

## 免责声明

本项目仅供学习、研究与个人使用。广告拦截可能影响部分应用或网站的提示、跳转与正常功能，请自行评估并承担使用风险；请遵守所在地区法律法规及各应用平台的服务条款。因使用本项目产生的任何问题由使用者自行承担。

## License

[MIT](LICENSE) © 2026 [bcc321](https://github.com/bcc321)
