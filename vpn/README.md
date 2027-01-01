# 来什么干什么 · VPN 版（DNS 黑洞拦截）

免 Root 的安卓广告拦截工具。包名 `com.jingping.clean`，版本 2.2.0（versionCode 13），minSdk 21 / targetSdk 34。

> 本目录是「来什么干什么」的 VPN 版源码；无障碍版见 [`../accessibility/`](../accessibility/)。

## 原理

用 `VpnService` 建一张虚拟网卡，但**不代理任何真实流量**：

- 只挂几条 `/32` 路由，全指向本机进程（自己的 DNS 地址 + 14 个常见公共 DNS）
- 系统 DNS 指向 `10.111.222.2`，全机的域名解析请求都会落到本进程
- 命中广告库 → 立即回 `0.0.0.0`，连接直接失败，正文照常
- 未命中 → 转发给上游公共 DNS（223.5.5.5 / 119.29.29.29 / 114.114.114.114 / 1.1.1.1）原样返回

真实上网流量（图片、视频、下载）全程走设备原本的移动数据或 WiFi，不经过任何服务器，因此**不需要远端节点、不消耗流量、没有速度损失**。状态栏那个钥匙图标是安卓对本地 VPN 的强制标记，与是否联网到服务器无关。

## 目录结构

```
src/main/
├── AndroidManifest.xml      已注册 .JpApp 与 .FeedbackActivity
├── assets/
│   ├── blocklist.txt        主规则库，612,303 条，已排序（匹配用二分查找）
│   └── extra.txt            补充规则，定向广告 SDK 清单
├── java/com/jingping/clean/
│   ├── AdBlockService.java   核心：隧道建立、收包、DNS 应答、通知、运行日志
│   ├── DomainMatcher.java    规则匹配：字节数组 + 二分 + 后缀逐级查找
│   ├── Dns.java              DNS 报文解析与伪造应答
│   ├── Watchdog.java         心跳守护、划掉后台后的秒级自启
│   ├── KeepAliveReceiver.java 开机/升级/解锁/心跳广播入口
│   ├── MainActivity.java     首页
│   ├── LogActivity.java      拦截日志
│   ├── RulesActivity.java    规则管理
│   ├── FeedbackActivity.java 问题反馈 · 错误日志页（展示 + 导出 txt）
│   ├── LogBook.java          本地日志本（files/log.txt，256KB 滚动）
│   ├── JpApp.java            Application，全局崩溃钩子
│   ├── BaseActivity.java     主题基类
│   ├── Prefs.java            配置与统计
│   ├── Palette.java          深/浅色配色
│   └── BlockLog.java         内存日志环形表
└── res/                      布局、drawable、主题、图标
```

## v2.2.0 新增：错误日志收集与导出

- `LogBook`：把运行事件写到 `files/log.txt`，超过 256KB 自动截断只保留最近 64KB；`crash()` 写入完整堆栈（含 caused by）
- `JpApp`：`Application.onCreate` 第一时间挂 `UncaughtExceptionHandler`，任何未捕获崩溃都能留下记录
- `FeedbackActivity`：首页设置卡片最底部「问题反馈 / 错误日志」进入；显示设备/ROM/版本/规则库/服务状态等环境信息 + 运行记录
  - 「复制文本」：复制到剪贴板
  - 「导出日志文件」：走 `ACTION_CREATE_DOCUMENT` 让用户选保存位置，写入 UTF-8 带 BOM 的 `来什么干什么-错误日志-时间.txt`，不需要存储权限；没有文档选择器时回退到应用外部目录
- 日志埋点：VPN 隧道建立/成功/失败/断开重连、服务 onCreate/onStartCommand/shutdown/onRevoke/onTaskRemoved、心跳拉起与失败、规则库加载结果、DNS 处理异常与上游全部超时（30 秒限流）、开关操作、VPN 授权结果、自检结果

## 编译

没有用 Gradle，走的是 aapt2 → javac → d8 → zipalign → apksigner 手工流水线，脚本为 [`build.sh`](build.sh)。

### 准备工具

| 组件 | 版本 | 说明 |
|---|---|---|
| JDK | 17 | 编译用，`-source 8 -target 8` |
| Android SDK Build-Tools | 34.0.0 | 提供 aapt2 / d8 / zipalign / apksigner |
| Android Platform | 34 或 35 | 提供 `android.jar`（`targetSdk` 是 34；脚本发现 Platform 35 时优先用 35） |

Build-Tools 和 Platform 可以直接从 Google 官方仓库下 zip 解压，不必装 sdkmanager：

- `https://dl.google.com/android/repository/build-tools_r34-linux.zip`
- `https://dl.google.com/android/repository/platform-35_r02.zip`（或 `platform-34_r02.zip`）

### 执行

```bash
export ANDROID_HOME=$HOME/android-sdk    # 或 ANDROID_SDK_ROOT
export JAVA_HOME=/usr/lib/jvm/java-17     # 可选
bash build.sh
# 输出：../dist/LaiShenMeGanShenMe-VPN-2.2.0.apk（默认未签名）
```

脚本依次做六步：资源编译 → 链接生成 R.java 与基础 APK（带 `-A assets` 打入规则库）→ javac 编译 → d8 转 dex → 打进 APK → 对齐并签名（v1 + v2 + v3 全开，v1 是给 Android 5/6 用的，不能省）。

### 签名

仓库不包含原发布签名密钥，默认输出未签名 APK。如需签名，设置环境变量后重新执行 `build.sh`：

```bash
export KEYSTORE=/path/to/your.jks
export KS_PASS=你的仓库口令
export KS_ALIAS=你的别名
export KEY_PASS=你的密钥口令      # 与 KS_PASS 相同可省略
```

## 几个编译期的坑（改代码时注意）

1. **不能用 lambda**。JDK 17 搭配 `-bootclasspath android.jar` 时会找不到 `LambdaMetafactory`，全部得写成匿名内部类。
2. **`List.sort()` 要 API 24**，minSdk 是 21，用 `Collections.sort()`。
3. **内部类不要叫 `Entry`**，会和 `Map.Entry` 在 `removeEldestEntry` 上擦除冲突。
4. **`Dns` 类是包级私有**，测试类必须放在同一个包下才能访问。
5. **`ACTION_CREATE_DOCUMENT` 的返回在 `onActivityResult` 里处理**，BaseActivity 继承自原生 `Activity`，不要改成 AppCompat。

## 规则库

`blocklist.txt` 是 hosts 格式（`域名`），**必须保持字典序**，匹配器靠二分查找，乱序会导致漏判。

`extra.txt` 单独用 `HashSet` 加载，不受排序约束，可以随手往里加。格式是一行一个域名，`#` 开头为注释。

合并脚本 `merge_lists.py` 用来把 hosts 源和 EasyList 源合成一份主库，注意它只接受不含 `$` 的 `@@||域名^` 作为白名单，带 `$domain=` 的是站点级例外，不能当全局白名单用（早期踩过，会把 doubleclick 整个误放行）。

## 关于「拦截率」的口径

首页「拦截率」= 累计拦截数 ÷ 累计收到的全部 DNS 请求数（`Prefs` 里的 `tb` / `tq`，安装以来累计不清零）。它表示「全部域名解析里广告域名占的比例」，不是拦截成功率；正常使用 5%~20% 都算正常，新装样本少时可能出现 5.6% 这样的数字。

## 已知边界

DNS 层只能看到「域名解析」这一环，以下拦不到，属于原理限制而非缺陷：

- 素材已经缓存到本地，不产生新请求
- App 用 HTTPDNS 拿到 IP 后直连（TLS 加密，域名不可见）
- 广告和正文由同一个域名下发

要突破这三条，需要往 App 进程内 hook（Xposed 模块）或系统 hosts 层走。