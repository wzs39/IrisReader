package com.iris.reader.feature.shelf.ingest

object AiPromptTemplate {
    val STUDY_CONTENT_PROMPT: String = """请将上述内容整理为适合 IrisReader 离线阅读与复习的【结构化讲义】，二选一输出：

方案 A（Markdown 学习讲义，推荐）：
1. 开头使用标准 YAML Frontmatter：
---
title: 简明标题
author: AI 整理
category: textbook
slug: english-kebab-id
tags: [复习, 核心]
---
2. 使用 ## / ### 层级标题，方便自动生成目录大纲。
3. 对比与总结优先使用 GFM 表格；公式使用 LaTeX 行内 `${'$'}...${'$'}` 或块级 `${'$'}${'$'}...${'$'}${'$'}`。
4. 流程或结构图使用 `mermaid` 围栏代码块（优先 `flowchart TD` / `flowchart LR`）。
5. 仅输出干净的 Markdown 正文，不要在最外层附加解释性废话。

方案 B（单文件交互式 HTML 可视化页）：
1. 输出完整的单个 HTML5 文件，所有 CSS 与 JS 全部内联（严禁引用外部 CDN 或网络字体）。
2. 包含 <title> 与清晰的 <h1>/<h2> 标题，适配手机竖屏宽度（max-width: 100%）。
3. 可包含交互测验、滑块演示、SVG/Canvas 图解，请勿调用任何网络请求或本地文件接口。"""
}
