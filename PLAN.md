# COGNARA 移植计划与对照表

COGNARA = Cognitive Orchestrated Guidance, Navigation & Adaptive Reasoning Agent。
目标：把清华 OpenMAIC（Next.js + LangGraph 的多智能体互动课堂）移植为
Kotlin + Jetpack Compose 全原生 Android，绝不使用网页视图容器。

## OpenMAIC → COGNARA 对照

| OpenMAIC 功能 | COGNARA 原生实现 | 状态 |
| --- | --- | --- |
| 一句话/文档生成课堂 | 主题输入 + 材料粘贴，两段式生成 | 已实现（材料文件解析待做） |
| 大纲先行、可编辑 | 大纲编辑页：改标题/删/调序/加场景 | 已实现 |
| 逐场景生成 | 模型严格 JSON → 容错解析 → 场景模型 | 已实现 |
| 幻灯片场景 | Compose 幻灯片：要点卡/公式卡 | 已实现 |
| 测验场景 | 单选/多选/判断/填空原生判分+解析 | 已实现 |
| 交互仿真（HTML） | Compose Canvas 原生仿真：函数/抛体/二项分布/单摆 | 已实现（模板制） |
| PBL 项目制学习 | 里程碑清单勾选+进度持久化 | 已实现 |
| 思维导图 | Canvas 节点连线+标签 | 已实现 |
| 代码场景 | 等宽字体原生展示 | 已实现 |
| Playback Engine | Playback 状态机：序列/跳转/自动播放/完成 | 已实现 |
| Action Engine（21 种动作） | 讲解/板书文字/形状/图表/聚光灯/激光笔 | 核心子集已实现 |
| AI 老师语音讲解 | 字幕 + Android TTS | 已实现 |
| 白板绘图 | Canvas 板书动画 | 已实现 |
| AI 同学讨论 | 小满/阿澈/团团人设，模型或本地脚本 | 已实现 |
| 举手打断提问 | 提问对话框，老师流式答疑 | 已实现 |
| 多模型路由 | BYOK 预设 + 自定义兼容接口，流式 | 已实现（单模型槽位） |
| 导出 PPTX/HTML/ZIP | Markdown/JSON 导出、JSON 导入 | 部分（PPTX 在路线图） |
| 知识库/联网调研 | — | 待做 |
| Agent 工作台 | — | 待做（创建页为其雏形） |
| 服务端持久化/多租户 | 本地 Room + DataStore，离线优先 | 原生形态替代 |

## 架构

```
app/src/main/java/com/cognara/app/
  MainActivity.kt        入口
  ui/                    Compose 界面：五 tab、课堂播放器、场景渲染器、设置
  data/                  模型、JSON 编解码、Room、DataStore、Keystore 加密
  net/                   OpenAI 兼容流式客户端（OkHttp）
  agent/                 两段式生成、本地模板、示例课、AI 同学
  engine/                Playback 状态机、Action 引擎、判分、导出
```

## 质量红线

- 零网页视图容器：quality-check 在 CI grep 强制。
- 零点击延迟：无入场 stagger 动画挡点击（perf-check 强制）。
- 键盘不反复开关：输入框本地 state，IME insets 只在底栏一处消费。
- 扁平非 3D、真实图标（Canvas 自绘）不用单字 chip、中文全界面。
- 亮/暗主题纯净不串色，状态栏图标随主题。
- 无 Key 诚实兜底：本地模板明说，不冒充模型生成。
- versionCode 每版递增；直下 APK（rolling latest Release），不用 zip。

## 构建路线

构建路线：本地代码 + 轻检查，GitHub Actions 出 APK
（JDK17 / SDK35 / Gradle 8.9 / AGP 8.7.3 / Kotlin 2.0.21），
test 工作流跑 lint、单元测试、质量红线、Compose Preview 渲染。
