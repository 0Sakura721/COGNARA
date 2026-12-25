# COGNARA

**Cognitive Orchestrated Guidance, Navigation & Adaptive Reasoning Agent**
（认知编排的引导、导航与自适应推理智能体）

词根 **cogn-** 是「认知」，与希腊语 noesis（理解、领悟）一脉，但更好拼、更好读。

COGNARA 是清华大学 THU-MAIC 团队开源项目 [OpenMAIC](https://github.com/THU-MAIC/OpenMAIC)
（多智能体互动课堂）的 **Kotlin 全原生 Android 移植**：一句话或一份材料，生成一整节
含幻灯片、测验、交互仿真、思维导图、代码讲解与 PBL 项目的互动课堂，由 AI 老师与
AI 同学讲授、板书、讨论。

**全原生、零网页视图容器**：所有场景都用 Kotlin + Jetpack Compose 原生渲染，
交互仿真用 Compose Canvas 实现，代码与依赖中不存在任何网页视图组件
（`scripts/quality-check.sh` 在 CI 中强制检查）。

## 下载

直接下载 APK（无需解压）：

**https://github.com/0Sakura721/COGNARA/releases/download/latest/COGNARA.apk**

每次推送到 `main`，GitHub Actions 会构建并更新 rolling `latest` Release。
当前为 debug 签名包（固定签名逻辑已预留，配置 `COGNARA_*` Secrets 后自动启用）。

## 功能

- **两段式生成**（仿 OpenMAIC generation）：主题/材料 → 大纲（可编辑标题、删场景、
  调顺序、加场景）→ 逐场景生成整节课堂。
- **多智能体课堂**：AI 老师讲解字幕 + TTS 朗读、白板动作（板书/形状/图表动画）、
  聚光灯高亮、激光笔指示；3 名 AI 同学（小满/阿澈/团团）参与讨论；
  举手打断提问，老师流式答疑后回到课堂。
- **六种原生场景**：幻灯片（要点/公式）、测验（单选/多选/判断/填空，判分+解析）、
  交互仿真（函数图像/抛体运动/二项分布/单摆，Canvas 滑杆实时绘图）、
  PBL 项目（里程碑勾选）、思维导图（Canvas 节点连线）、代码讲解。
- **播放引擎**：场景序列播放、上一页/下一页/目录跳转、自动播放节奏、暂停继续、
  课后小结。
- **BYOK 模型**：DeepSeek（首推）/ OpenAI / OpenRouter / Moonshot-Kimi / 通义千问 /
  智谱 GLM / 自定义 OpenAI 兼容接口，流式生成；API Key 用 Android Keystore 加密存本机。
  无 Key 时诚实回退本地模板并明说，内置完整示例课可直接体验全部场景。
- **本地优先**：课程、进度、掌握度、作答记录存 Room；导出 Markdown / JSON 分享，
  导入 JSON 恢复课程；备份导出全部课程。
- **中文全界面**、亮/暗主题纯净不串色、分类设置、五 tab 导航（课堂/课程/创建/复习/我的）。

## 构建

构建路线：本地写代码 + 轻检查，APK 由 GitHub Actions 出。

- JDK 17、Android SDK 35、Gradle 8.9
- AGP 8.7.3 / Kotlin 2.0.21 / Compose BOM 2024.12.01 / Room 2.6.1
- `gradle :app:assembleDebug` 出 APK；`test.yml` 跑 lint、单元测试、质量红线与
  Compose Preview 渲染。

## 路线图

- PPTX 导出（原生生成 Office Open XML）
- 更多仿真模板（电路、化学反应、几何构造）与模型生成仿真参数
- 材料导入：PDF/Word 解析、图片 OCR、网页抓取
- 语音输入提问、老师音色选择
- 固定签名发布与应用内更新

## 致谢与协议

- 原项目：[THU-MAIC/OpenMAIC](https://github.com/THU-MAIC/OpenMAIC)，MIT 协议。
  COGNARA 是其课堂形态与生成流水线的原生移植实现，代码为独立编写。
- 本项目以 MIT 协议开源，见 [LICENSE](LICENSE)。
