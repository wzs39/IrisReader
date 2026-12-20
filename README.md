# IrisReader

开源、纯本地、全格式 Android 原生阅读器（Kotlin + Jetpack Compose Material 3 + Hilt + Room + DataStore/Tink），覆盖小说、漫画、教材 PDF、统一笔记查词与开放插件接口。

> **合规声明**：IrisReader 为纯本地阅读与开放接口空壳工具，**不内置任何外部书源、图源、站点 URL、API Key 或版权电子书内容**。用户导入的本地文件与后续自行配置的插件/凭证均仅保存在设备本地（敏感凭证通过 Android Keystore + Google Tink 加密存储）。

---

## 一、12 模块架构（严格单向依赖）

```text
:app                        主壳、导航路由、实时换肤、脱敏崩溃日志、LeakCanary(Debug)
├── :core:model             纯 Kotlin/JVM 契约模型（Book / Locator / 插件接口 / 指纹）
├── :core:database          Room 2.6.1 + FTS4（exportSchema = true，禁破坏性迁移）
├── :core:datastore         Preferences DataStore + 单书覆写 + 字体校验 + Tink 加密存储
├── :core:ui                清透轻潮 × 现代手账设计系统（Tokens / E-Ink / 组件库）
├── :engine:text            TXT 流式解析 & EPUB 2/3 离线沙箱 WebView 阅读引擎 [M1 已完成]
├── :engine:comic           CBZ / ZIP / 图片目录漫画引擎骨架 [M2]
├── :engine:pdf             PDF 教材引擎骨架 [M3]
├── :feature:shelf          SAF 单文件/目录导入、SHA-256 去重重连、书架 UI [M0 已完成]
├── :feature:notes          统一笔记与生词本占位 [M4]
├── :feature:source         开放插件接口（OPDS/JSON/REST）占位 [M5]
└── :feature:ai             BYOK OpenAI 兼容伴读工作台占位 [M5]
```

**依赖规则**：`:feature:*` 与 `:engine:*` 仅依赖 `:core:*`；三大 `:engine:*` 模块之间严禁互相依赖。

---

## 二、当前里程碑进度

- [x] **M0 工程地基与视觉系统**：12 模块 Gradle DSL 骨架、Room v1 Schema 导出、Tink 加密凭证、4 套轻多巴胺主题与 6+1 护眼画布、全局 E-Ink 模式、SAF 导入/指纹去重/自动杂志风封面书架。
- [x] **M1 小说阅读闭环 MVP**：
  - TXT 自动编码探测（UTF-8 / BOM / UTF-16LE/BE / GB18030）与手动切换、大文件 O(1) 流式切章与磁盘索引缓存、段首清洗与智能合并硬换行。
  - EPUB 2/3 自研解析（OPF + NCX/NAV 多级目录）、严格离线沙箱 WebView（`https://epub.irisreader.local` 白名单 + 离线 CSP + 零泄漏销毁）、CSS 防错位/宽表滚动/暗色防黑底黑字。
  - 本地 `.ttf`/`.otf`/`.ttc` 字体魔数校验与导入管理、全局/单书正则替换净化（带共享步数/超时防回溯保护）。
  - 中文二元组 FTS4 书内检索、跳转返回栈（`JumpBackStack`）、`TextLocator` 进度与 `reading_sessions` 时长持久化、左滑避让调亮度、音量键翻页、青春磨砂浮岛 HUD 与 `WordTapEvent` 埋点。
  - **74 / 74 单元测试通过，Debug APK 构建零警告。**
- [ ] **M2 漫画引擎**：CBZ / ZIP / 图片目录、双页/条漫/日漫翻页、预加载缓存。
- [ ] **M3 PDF 教材引擎**：`PdfRenderer` 原版缩放/切白边/双栏 + `PDFBox-Android` 目录与文本层重排。
- [ ] **M4 统一笔记与查词**：行内高亮、区域便签、漫画图钉、离线词典与生词本。
- [ ] **M5 开放生态与同步**：OPDS / 自定义源插件接口、WebDAV 增量同步、BYOK AI 伴读、TTS 听书。

---

## 三、本地构建与测试

**环境要求**：JDK 17、Android SDK Platform 35、`minSdk = 26`、`targetSdk = 35`。

```bash
# 运行全工程单元测试并打包 Debug APK
./gradlew test :app:assembleDebug

# 仅运行单元测试
./gradlew test
```

产物位置：`app/build/outputs/apk/debug/app-debug.apk`（仅 Debug 包内置 LeakCanary）。

---

## 四、开源协议

本项目基于 [Apache License 2.0](LICENSE) 开源。第三方 HTML/XML 解析使用 MIT 协议的 `jsoup`，未引入任何 GPL 传染性依赖。
