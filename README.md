<div align="center">

<img src="docs/assets/icon.png" width="112" alt="热量 AI 图标" />

# 热量 AI · Calorie AI

一个**以记录为主体、AI 为助手**的 Android 热量管理工具。

记录完全离线可用；AI 助手可选，支持用户自己配置 OpenAI 兼容接口。

![Version](https://img.shields.io/badge/VERSION-1.4-E879A5?style=flat-square)

<a href="https://github.com/xinglight7/calorie-ai/releases/download/latest-apk/calorie-ai.apk">
  <img src="https://img.shields.io/badge/%E7%AB%8B%E5%8D%B3%E4%B8%8B%E8%BD%BD-Android_APK-E879A5?style=for-the-badge&amp;logo=android&amp;logoColor=09120D" alt="立即下载 Android APK" height="46" />
</a>

[项目展示页](https://xinglight7.github.io/calorie-ai/) ·
[下载页面](https://github.com/xinglight7/calorie-ai/releases/tag/latest-apk) ·
[接口说明](docs/调用说明.md) ·
[源码](app/src/main)

</div>

## v1.4 更新

- 新增 DeepSeek、硅基流动、OpenRouter、月之暗面 Kimi、智谱 GLM 和自定义服务商快速预设。
- 选择服务商后只需要补 API Key，可以一键使用官方地址或填入自己的中转站地址。
- 切换服务商时会清空旧模型，避免把上一家的模型名发到新接口。
- DeepSeek 支持在模型列表拉取失败时直接选择 `deepseek-chat` 或 `deepseek-reasoner`。
- 新增 401/403 Key 无效、402 余额不足、429 频率或额度限制等更明确的错误提示。
- 应用版本更新为 `versionCode 5 / versionName 1.4`。

## 下载与安装

[**下载最新版 Android 安装包 →**](https://github.com/xinglight7/calorie-ai/releases/download/latest-apk/calorie-ai.apk)

固定下载地址：

```text
https://github.com/xinglight7/calorie-ai/releases/download/latest-apk/calorie-ai.apk
```

**系统要求：** Android 7.0（API 24）或更高版本。

1. 在手机上点击下载按钮，等待 `calorie-ai.apk` 下载完成。
2. 打开下载文件；如果系统提示禁止安装未知应用，请允许当前浏览器或文件管理器安装。
3. 安装并打开后即可离线记录；需要使用 AI 时，再在“助手”页选择服务商并填写自己的 API Key。

> 安装包由 GitHub Actions 自动构建。没有配置正式签名密钥时使用 CI 签名，日常侧载不受影响。
> 若手机已安装过其他签名的同一应用，请先导出数据备份并卸载旧版本。

## 主次关系

**核心是记录**（五个页面，全部离线）：

| 页面 | 作用 |
|---|---|
| 饮食 | 固定清单勾选、份数增减、热量与宏量营养素 |
| 运动 | MET 换算消耗 |
| 趋势 | 7/14/30 天缺口统计、柱状图、明细 |
| 体重 | 日历、30 天曲线、7 日均值 |
| 设置 | 身体数据、清单编辑、备份导入导出 |

**AI 是第六个页面（助手）**，它读取上面的真实数据来回答，不是独立的聊天软件。

## 计算依据

```
基础代谢 = Mifflin-St Jeor（体重取当天或之前最近一条记录）
日常消耗 = 基础代谢 × 活动系数（不含刻意运动）
总消耗   = 日常消耗 + 运动消耗
净摄入   = 毛摄入 − 蛋白热效应
缺口     = 总消耗 − 净摄入
运动消耗 = MET × 3.5 × 体重kg ÷ 200 × 分钟
```

蛋白质目标按体重而非身高（身高不是独立预测因子）：减脂保肌 1.6–2.2 g/kg，维持 1.2–1.6，增肌 1.6–2.0；≥50 岁上调 15%，≥65 岁上调 25%；女性系数 0.95。

## AI 助手

### 它能看到什么

每次提问都会把当天真实数据注入 system prompt：身体数据、基础代谢、今日饮食与运动、缺口、蛋白摄入、近 7 天平均缺口。因此它能针对**你的实际情况**回答，而不是泛泛而谈。

### 四档思考强度

| 档位 | reasoning_effort | budget_tokens |
|---|---|---|
| 关闭 | （不发） | 0 |
| 低 | low | 1024 |
| 中 | medium | 4096 |
| 高 | high | 16384 |
| 超高 | xhigh | 32768 |

不同厂商控制方式不同，App 会**同时发送** `reasoning_effort`、`thinking.budget_tokens`、`enable_thinking` 三个字段，模型不支持的会自动忽略。

如果模型明确拒绝思考参数，错误提示会告诉你「把强度调成关闭再试」。

### 原生 HTTP 中转

浏览器 `fetch` 受 CORS 限制，很多服务（含各类反代）不返回 `Access-Control-Allow-Origin`。本项目在 Java 层用 `HttpURLConnection` 中转，页面通过 `Native.httpRequest()` 调用，因此**填任意 URL 都能用**。

未启用原生时（电脑浏览器调试 `assets/index.html`）自动回退 `fetch`。

### 明文 HTTP

本机反代通常是 `http://127.0.0.1:PORT`，必须允许明文流量，否则会抛 `Cleartext HTTP traffic not permitted`。已配置 `network_security_config.xml`，并对非回环的 `http://` 地址给出明文传输警告。

### 图片识别

选图后本地压缩到长边 1024px、JPEG 0.8（手机原图 2–3MB → 约 100–200KB）。视觉能力无法可靠自动识别，用关键词启发式判断并支持手动覆盖。

## 隐私边界

- **记录数据不联网**，只存本机 `localStorage`
- 只有使用 AI 时，问题、图片和上述上下文才会发给你配置的服务商
- API Key 存在本机，**未加密**
- 已关闭系统自动备份与设备迁移（`allowBackup=false`）
- 只申请 `INTERNET` 一个权限

## 目录结构

```
app/src/main/
├── AndroidManifest.xml
├── java/com/dsh/calorieai/MainActivity.java   # WebView + 原生 HTTP 中转
├── assets/
│   ├── index.html                             # 全部界面与逻辑
│   └── avatar.png
└── res/
    ├── mipmap-*/ic_launcher.png
    ├── values/{strings,styles}.xml
    └── xml/{data_extraction_rules,network_security_config}.xml
build-apk.sh                                   # 免 Gradle 构建
```

## 构建

```bash
export ANDROID_HOME=/path/to/sdk
export KS_PATH=/path/to/your.jks KS_PASS=xxx KEY_ALIAS=xxx KEY_PASS=xxx
./build-apk.sh
```

需要 JDK 17 + Android SDK 34。arm64 机器上构建需 qemu-user-static 与 amd64 运行时库（Google 的 aapt2/zipalign 只有 x86_64 版）。

推送到 `main` 后，GitHub Actions 会自动构建并更新固定下载地址：

```text
https://github.com/xinglight7/calorie-ai/releases/download/latest-apk/calorie-ai.apk
```

## 与「热量账本」的关系

这是两个独立项目，包名不同，可并存：

- **热量账本** `com.dsh.calorietracker`：纯离线，无网络权限，停在 v1.6
- **热量 AI** `com.dsh.calorieai`：合并版，记录 + AI 助手

两者数据不互通（`localStorage` 按应用隔离）。从账本迁移到 AI：在账本里导出备份，在 AI 的设置页导入。

## 已知限制

- 视觉能力靠启发式判断，可能不准
- 不支持流式输出
- AI 上下文仅最近 8 条
- API Key 明文存储
- 未上架应用市场，侧载会有安全提示
