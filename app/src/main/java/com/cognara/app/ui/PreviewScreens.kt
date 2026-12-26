package com.cognara.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cognara.app.agent.LocalCourse
import com.cognara.app.agent.SampleCourse
import com.cognara.app.data.Course
import com.cognara.app.data.KnowledgeDoc
import com.cognara.app.data.Scene
import com.cognara.app.data.SceneType
import com.cognara.app.sync.SyncConfig
import com.cognara.app.sync.SyncLogEntry
import com.cognara.app.sync.SyncStatus
import com.cognara.app.transcribe.TranscribeOutcome
import com.cognara.app.transcribe.TranscribeProgress

/**
 * v0.2.0 预览集：首页工作台 / 创建双模式（经典 + Agent 工作台）/
 * 知识库 / 课堂新形态（舞台 + 讨论 + 字幕条 + 底部控制 + 目录抽屉）/
 * GAME 配对 / PBL 四阶段 / 错题本与报告 / 场景编辑，亮 + 深。
 *
 * 示例课场景顺序（SampleCourse）：0 导入幻灯片、1 核心幻灯片、
 * 2 思维导图、3 函数仿真、4 抛体仿真、5 GAME、6 测验、7 代码、
 * 8 PBL、9 总结。按类型取场景，避免顺序变化时预览串场。
 */
private fun sampleScene(type: SceneType): Scene =
    SampleCourse.create().scenes.first { it.type == type }

@Preview(name = "课程卡-浅色", showBackground = true, widthDp = 400, heightDp = 560)
@Composable
fun PreviewCourseCardLight() {
    CognaraTheme("LIGHT") {
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            CourseCard(
                course = SampleCourse.create().copy(mastery = 82, progressScene = 3, studySeconds = 1800),
                onOpen = {}, onDelete = {}, onExportMarkdown = {}, onExportJson = {},
            )
        }
    }
}

@Preview(name = "课程卡-深色", showBackground = true, widthDp = 400, heightDp = 560)
@Composable
fun PreviewCourseCardDark() {
    CognaraTheme("DARK") {
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            CourseCard(
                course = SampleCourse.create().copy(mastery = 82, progressScene = 3, studySeconds = 1800),
                onOpen = {}, onDelete = {}, onExportMarkdown = {}, onExportJson = {},
            )
        }
    }
}

@Preview(name = "幻灯片场景-浅色", showBackground = true, widthDp = 400, heightDp = 640)
@Composable
fun PreviewSlideLight() {
    CognaraTheme("LIGHT") {
        val scene = SampleCourse.create().scenes[1]
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SceneTypeTag(scene)
            SlideScene(scene, spotlightIndex = 1, spotlightEnabled = true)
        }
    }
}

@Preview(name = "仿真场景-深色", showBackground = true, widthDp = 400, heightDp = 640)
@Composable
fun PreviewSimDark() {
    CognaraTheme("DARK") {
        val scene = SampleCourse.create().scenes[3]
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SceneTypeTag(scene)
            SimScene(scene)
        }
    }
}

@Preview(name = "思维导图-浅色", showBackground = true, widthDp = 400, heightDp = 520)
@Composable
fun PreviewMindmapLight() {
    CognaraTheme("LIGHT") {
        val scene = sampleScene(SceneType.MINDMAP)
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SceneTypeTag(scene)
            MindmapScene(scene)
        }
    }
}

/**
 * 整页预览：页面入口收 CognaraViewModel（Room/DataStore），Preview
 * 不构造真实 VM——用真实无状态组件 + 示例课假数据拼与真实页面一致
 * 的版式；整屏真实页面由 Robolectric 截图测试覆盖。
 */
@Composable
private fun PreviewPage(
    themeMode: String,
    presetId: String = "COGNARA",
    content: @Composable () -> Unit,
) {
    CognaraTheme(themeMode, presetId) {
        Column(
            Modifier.fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) { content() }
    }
}

private fun fakeSecondCourse(): Course =
    LocalCourse.course("光合作用", "", LocalCourse.outline("光合作用", ""))
        .copy(source = "本地模板", mastery = 64, progressScene = 2, studySeconds = 960)

private fun fakeDocs(): List<KnowledgeDoc> = listOf(
    KnowledgeDoc(
        id = "doc-1",
        title = "光合作用课文摘录",
        folder = "生物",
        content = "光合作用是绿色植物利用光能，把二氧化碳和水转化成有机物并释放氧气的过程……",
        source = "导入文件",
    ),
    KnowledgeDoc(
        id = "doc-2",
        title = "二次函数错题整理",
        folder = "数学",
        content = "顶点式 y = a(x-h)²+k 的顶点是 (h, k)，对称轴 x = h；注意 a 的符号决定开口方向。",
        source = "手动添加",
    ),
    KnowledgeDoc(
        id = "doc-3",
        title = "牛顿第二定律讲义",
        folder = "物理",
        content = "F = ma：合外力等于质量乘加速度，方向与合外力一致。",
        source = "网页链接",
    ),
)

/* ---------------- 首页工作台（大输入 + 入口 + 课程网格） ---------------- */

@Composable
private fun CoursesPreviewContent() {
    val tokens = cognaraTokens()
    Row(
        Modifier.padding(top = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(cognaraHeroBrush()),
            contentAlignment = Alignment.Center,
        ) {
            CognaraIcon("spark", size = 26.dp, tint = tokens.onHero)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("COGNARA", style = MaterialTheme.typography.headlineMedium)
            Text(
                "多智能体互动课堂 · 全原生渲染",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(onClick = {}) {
            CognaraIcon("upload", size = 16.dp)
            Spacer(Modifier.width(6.dp))
            Text("导入")
        }
    }
    OutlinedTextField(
        value = "",
        onValueChange = {},
        placeholder = { Text("搜索课程…") },
        leadingIcon = { CognaraIcon("search", size = 20.dp) },
        singleLine = true,
        shape = RoundedCornerShape(50),
        modifier = Modifier.fillMaxWidth(),
    )
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        shape = RoundedCornerShape(28.dp),
    ) {
        Column(
            Modifier.background(cognaraHeroBrush()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "一句话生成一节课",
                    style = MaterialTheme.typography.headlineSmall,
                    color = tokens.onHero,
                )
                Text(
                    "老师讲解、AI 同学讨论、仿真、游戏与测验，一节课里全都有",
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.onHero.copy(alpha = 0.88f),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = "光合作用",
                    onValueChange = {},
                    placeholder = { Text("想学什么？例如：光合作用") },
                    singleLine = true,
                    shape = RoundedCornerShape(50),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = tokens.inputContainer,
                        unfocusedContainerColor = tokens.inputContainer,
                        focusedTextColor = tokens.onInputContainer,
                        unfocusedTextColor = tokens.onInputContainer,
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                        focusedPlaceholderColor = tokens.inputPlaceholder,
                        unfocusedPlaceholderColor = tokens.inputPlaceholder,
                        cursorColor = tokens.sendButton,
                    ),
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {},
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.inputContainer,
                        contentColor = tokens.sendButton,
                    ),
                ) {
                    CognaraIcon("spark", size = 17.dp, tint = tokens.sendButton)
                    Spacer(Modifier.width(6.dp))
                    Text("生成课堂", fontWeight = FontWeight.Bold)
                }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    "file" to "粘贴材料",
                    "upload" to "导入文件",
                    "link" to "导入链接",
                    "at" to "引用知识库",
                    "chat" to "Agent 工作台",
                ).forEach { (icon, label) ->
                    Row(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(tokens.onHero.copy(alpha = 0.18f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CognaraIcon(icon, size = 15.dp, tint = tokens.onHero)
                        Spacer(Modifier.width(6.dp))
                        Text(label, color = tokens.onHero, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                CognaraIcon("play", size = 24.dp, tint = MaterialTheme.colorScheme.onPrimary)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    "继续上课：二次函数：从抛物线到最值",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                )
                Text(
                    "断点续播 · 第 4 / 10 个场景 · 已学 30 分钟",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            CognaraIcon("next", size = 20.dp, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("我的课程", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        Text(
            "2 门",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1f)) {
            CourseCard(SampleCourse.create().copy(mastery = 82, progressScene = 3), {}, {}, {}, {})
        }
        Box(Modifier.weight(1f)) {
            CourseCard(fakeSecondCourse(), {}, {}, {}, {})
        }
    }
}

@Preview(name = "首页工作台-浅色", showBackground = true, widthDp = 411, heightDp = 1200)
@Composable
fun PreviewCoursesLight() = PreviewPage("LIGHT") { CoursesPreviewContent() }

@Preview(name = "首页工作台-深色", showBackground = true, widthDp = 411, heightDp = 1200)
@Composable
fun PreviewCoursesDark() = PreviewPage("DARK") { CoursesPreviewContent() }

/* ---------------- 创建：经典一键 / Agent 工作台双模式 ---------------- */

@Composable
private fun ModeTogglePreview(agentSelected: Boolean) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(false to ("spark" to "经典一键"), true to ("chat" to "Agent 工作台"))
            .forEach { (isAgent, pair) ->
                val selected = agentSelected == isAgent
                Row(
                    Modifier.weight(1f).clip(RoundedCornerShape(50))
                        .background(
                            if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                        )
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CognaraIcon(
                        pair.first,
                        size = 17.dp,
                        tint = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        pair.second,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
    }
}

@Composable
private fun CreatePreviewContent(withOutline: Boolean) {
    Text("创建课堂", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 8.dp))
    Text(
        "两种方式：经典一键两段式生成，或在 Agent 工作台里聊出大纲。",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    ModeTogglePreview(agentSelected = false)
    OutlinedTextField(
        value = "光合作用的原理与影响因素",
        onValueChange = {},
        label = { Text("一句话主题") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf("二次函数", "光合作用", "牛顿第二定律", "文言文《陋室铭》").forEach { example ->
            FilterChip(selected = example == "光合作用", onClick = {}, label = { Text(example) })
        }
    }
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(onClick = {}) {
            CognaraIcon("upload", size = 16.dp)
            Spacer(Modifier.width(6.dp))
            Text("导入文件", maxLines = 1, softWrap = false)
        }
        OutlinedButton(onClick = {}) {
            CognaraIcon("link", size = 16.dp)
            Spacer(Modifier.width(6.dp))
            Text("导入链接", maxLines = 1, softWrap = false)
        }
        OutlinedButton(onClick = {}) {
            CognaraIcon("at", size = 16.dp)
            Spacer(Modifier.width(6.dp))
            Text("引用资料", maxLines = 1, softWrap = false)
        }
    }
    OutlinedTextField(
        value = "",
        onValueChange = {},
        label = { Text("学习材料（可选，粘贴课文/笔记）") },
        placeholder = { Text("把材料粘贴进来，生成会围绕材料展开") },
        minLines = 3,
        modifier = Modifier.fillMaxWidth(),
    )
    Button(onClick = {}, modifier = Modifier.fillMaxWidth()) { Text("第一步：生成大纲") }
    if (withOutline) {
        val outline = LocalCourse.outline("光合作用", "")
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row {
                    Column(Modifier.weight(1f)) {
                        Text(outline.title, style = MaterialTheme.typography.titleLarge)
                        Text(
                            outline.summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    SourceTag("本地模板大纲")
                }
                Text(
                    "场景卡片可改标题、点类型徽标切换类型、排序或删除。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                outline.items.forEachIndexed { index, item ->
                    OutlineRow(
                        item = item,
                        canUp = index > 0,
                        canDown = index < outline.items.size - 1,
                        onTitleChange = {},
                        onDelete = {},
                        onMove = {},
                        onTypeChange = {},
                    )
                }
                Text("添加场景（选择类型）", style = MaterialTheme.typography.labelLarge)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SceneType.entries.forEach { type ->
                        OutlinedButton(onClick = {}) {
                            CognaraIcon(sceneTypeIcon(type), size = 15.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(type.label)
                        }
                    }
                }
                Button(onClick = {}, modifier = Modifier.fillMaxWidth()) {
                    CognaraIcon("classroom", size = 18.dp, tint = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(8.dp))
                    Text("第二步：生成整节课堂（${outline.items.size} 个场景）")
                }
            }
        }
    }
}

@Preview(name = "创建页经典模式-浅色", showBackground = true, widthDp = 411, heightDp = 1000)
@Composable
fun PreviewCreateLight() = PreviewPage("LIGHT") { CreatePreviewContent(withOutline = false) }

@Preview(name = "大纲编辑-深色", showBackground = true, widthDp = 411, heightDp = 1400)
@Composable
fun PreviewOutlineDark() = PreviewPage("DARK") { CreatePreviewContent(withOutline = true) }

/* Agent 工作台：真实 WorkbenchPanel 收 VM，预览用真实气泡组件拼版式。 */
@Composable
private fun WorkbenchPreviewContent() {
    Text("创建课堂", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 8.dp))
    Text(
        "两种方式：经典一键两段式生成，或在 Agent 工作台里聊出大纲。",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    ModeTogglePreview(agentSelected = true)
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AvatarBadge("规划智能体", 36.dp, icon = "spark")
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Agent 工作台", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "和规划智能体聊出大纲，再一键生成课堂",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(cognaraTokens().chatBackground)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ChatBubble(
                    name = "规划智能体",
                    text = "告诉我想学什么、学到什么程度，我来帮你规划一节互动课堂的大纲。",
                    mine = false,
                    icon = "spark",
                    timeLabel = "09:41",
                )
                ChatBubble(
                    name = "我",
                    text = "给初中生讲光合作用，要有实验仿真和测验，控制在 8 个场景",
                    mine = true,
                    icon = "me",
                    timeLabel = "09:42",
                )
                ChatBubble(
                    name = "规划智能体",
                    text = "好，我按导入→概念→仿真→游戏→测验→项目排了 8 个场景，大纲已生成，可以编辑后再生成课堂。",
                    mine = false,
                    icon = "spark",
                    timeLabel = "09:42",
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconAction("mic", "语音提问") {}
                OutlinedTextField(
                    value = "",
                    onValueChange = {},
                    placeholder = { Text("描述你想要的课堂…") },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = cognaraTokens().inputContainer,
                        unfocusedContainerColor = cognaraTokens().inputContainer,
                        focusedTextColor = cognaraTokens().onInputContainer,
                        unfocusedTextColor = cognaraTokens().onInputContainer,
                        focusedPlaceholderColor = cognaraTokens().inputPlaceholder,
                        unfocusedPlaceholderColor = cognaraTokens().inputPlaceholder,
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = cognaraTokens().divider,
                        cursorColor = cognaraTokens().sendButton,
                    ),
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    CognaraIcon(
                        "send",
                        size = 24.dp,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("加一个互动游戏场景", "难度降一点", "多放测验").forEach { suggestion ->
                    OutlinedButton(onClick = {}, modifier = Modifier.weight(1f)) {
                        Text(suggestion, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                    }
                }
            }
            OutlinedButton(onClick = {}, modifier = Modifier.fillMaxWidth()) {
                CognaraIcon("wand", size = 17.dp)
                Spacer(Modifier.width(8.dp))
                Text("用上面的需求去经典模式生成大纲")
            }
        }
    }
}

@Preview(name = "Agent工作台-浅色", showBackground = true, widthDp = 411, heightDp = 1000)
@Composable
fun PreviewWorkbenchLight() = PreviewPage("LIGHT") { WorkbenchPreviewContent() }

@Preview(name = "Agent工作台-深色", showBackground = true, widthDp = 411, heightDp = 1000)
@Composable
fun PreviewWorkbenchDark() = PreviewPage("DARK") { WorkbenchPreviewContent() }

/* ---------------- 知识库 ---------------- */

@Composable
private fun KnowledgePreviewContent() {
    val docs = fakeDocs()
    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconAction("back", "返回") {}
        Column(Modifier.weight(1f)) {
            Text("知识库", style = MaterialTheme.typography.headlineSmall)
            Text(
                "资料按文件夹整理，创建课堂时可 @引用",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Button(onClick = {}) {
            CognaraIcon("create", size = 16.dp, tint = MaterialTheme.colorScheme.onPrimary)
            Spacer(Modifier.width(6.dp))
            Text("新建笔记")
        }
    }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeader("导入资料", "upload")
            OutlinedTextField(
                value = "默认文件夹",
                onValueChange = {},
                label = { Text("存入文件夹") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = {}, modifier = Modifier.weight(1f)) {
                    CognaraIcon("file", size = 17.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("导入文件")
                }
                OutlinedButton(onClick = {}, modifier = Modifier.weight(1f)) {
                    CognaraIcon("image", size = 17.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("导入图片")
                }
            }
            Text(
                "支持文本 / Markdown / PDF 等文件；图片导入/拍照后离线 OCR 识别图中文字，识别不到可手动转录。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = "",
                    onValueChange = {},
                    label = { Text("网页链接 https://…") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = {}, enabled = false) {
                    CognaraIcon("link", size = 16.dp, tint = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(6.dp))
                    Text("导入")
                }
            }
        }
    }
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(selected = true, onClick = {}, label = { Text("全部 ${docs.size}") })
        docs.map { it.folder }.distinct().forEach { folder ->
            FilterChip(
                selected = false,
                onClick = {},
                label = { Text("$folder ${docs.count { it.folder == folder }}") },
            )
        }
    }
    docs.forEach { doc ->
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CognaraIcon(
                        if (doc.source.contains("链接")) "link" else "file",
                        size = 20.dp,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        doc.title,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                    )
                    IconAction("edit", "编辑") {}
                    IconAction("trash", "删除") {}
                }
                Text(
                    doc.content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SourceTag(doc.folder)
                    Text(
                        "${com.cognara.app.agent.MaterialImport.displaySource(doc.source)} · ${doc.content.length} 字",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp)) {
            KnowledgePicker(
                docs = docs,
                selectedIds = setOf(docs[0].id),
                onToggle = {},
                onOpenKnowledge = {},
            )
        }
    }
}

@Preview(name = "知识库-浅色", showBackground = true, widthDp = 411, heightDp = 1400)
@Composable
fun PreviewKnowledgeLight() = PreviewPage("LIGHT") { KnowledgePreviewContent() }

@Preview(name = "知识库-深色", showBackground = true, widthDp = 411, heightDp = 1400)
@Composable
fun PreviewKnowledgeDark() = PreviewPage("DARK") { KnowledgePreviewContent() }

/* ---------------- 课堂新形态：舞台 + 老师卡 + 讨论 + 字幕 + 底部控制 ---------------- */

@Composable
private fun ClassroomPreviewContent() {
    val course = SampleCourse.create()
    val scene = course.scenes[1]
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconAction("back", "返回") {}
        Column(Modifier.weight(1f)) {
            Text(course.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            Text(
                "场景 2 / ${course.scenes.size} · ${course.source}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconAction("edit", "编辑当前场景") {}
        IconAction("list", "目录") {}
        IconAction("expand", "沉浸全屏") {}
        IconAction("share", "导出 ZIP 课程包") {}
    }
    LinearProgressIndicator(
        progress = { 2f / course.scenes.size },
        modifier = Modifier.fillMaxWidth(),
    )
    Card(
        colors = CardDefaults.cardColors(containerColor = cognaraTokens().card),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.flatCardBorder(),
    ) {
        Column {
            SceneStageHeader(scene = scene, courseTitle = course.title, pageLabel = "第 2 页")
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SlideScene(scene, spotlightIndex = 1, spotlightEnabled = true)
                Whiteboard(scene, laserEnabled = true)
            }
        }
    }
    TeacherCard(
        teacherName = "林老师",
        narration = scene.narration,
        playing = true,
        onSpeak = {},
        ttsEnabled = true,
    )
    DiscussionPanel(
        discussion = LocalCourse.localDiscussion(scene),
        fromModel = false,
        busy = false,
        onLoad = {},
    )
    SubtitleBar(teacherName = "林老师", text = scene.narration)
    PlaybackBar(
        playing = true,
        speed = 1.25f,
        subtitleOn = true,
        showBoard = true,
        statusText = "动作 3 / 6 · 播放中",
        onPrev = {},
        onTogglePlay = {},
        onNext = {},
        onSkip = {},
        onSpeed = {},
        onToggleSubtitle = {},
        onToggleBoard = {},
        onAsk = {},
        onVoiceAsk = {},
    )
}

@Preview(name = "课堂新形态-浅色", showBackground = true, widthDp = 411, heightDp = 1600)
@Composable
fun PreviewClassroomLight() = PreviewPage("LIGHT") { ClassroomPreviewContent() }

@Preview(name = "课堂新形态-深色", showBackground = true, widthDp = 411, heightDp = 1600)
@Composable
fun PreviewClassroomDark() = PreviewPage("DARK") { ClassroomPreviewContent() }

/* 课堂目录抽屉：场景列表 + 编辑/排序/删除 + 添加场景。 */
@Composable
private fun ClassroomDrawerPreviewContent() {
    val course = SampleCourse.create()
    Row(verticalAlignment = Alignment.CenterVertically) {
        CognaraIcon("list", size = 20.dp, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Text("课堂目录", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        IconAction("close", "关闭目录") {}
    }
    Text(
        course.title,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    course.scenes.forEachIndexed { index, scene ->
        val isCurrent = index == 1
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .background(
                    if (isCurrent) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    },
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${index + 1}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(8.dp))
            CognaraIcon(sceneTypeIcon(scene.type), size = 18.dp)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(scene.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                Text(
                    scene.type.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (isCurrent) {
                CognaraIcon("play", size = 16.dp, tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
    Text("添加场景", style = MaterialTheme.typography.titleMedium)
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SceneType.entries.forEach { type ->
            OutlinedButton(onClick = {}) {
                CognaraIcon(sceneTypeIcon(type), size = 15.dp)
                Spacer(Modifier.width(6.dp))
                Text(type.label)
            }
        }
    }
}

@Preview(name = "课堂目录抽屉-浅色", showBackground = true, widthDp = 411, heightDp = 1100)
@Composable
fun PreviewClassroomDrawerLight() = PreviewPage("LIGHT") { ClassroomDrawerPreviewContent() }

@Preview(name = "讨论区-深色", showBackground = true, widthDp = 411, heightDp = 640)
@Composable
fun PreviewDiscussionDark() = PreviewPage("DARK") {
    val scene = SampleCourse.create().scenes[1]
    DiscussionPanel(
        discussion = LocalCourse.localDiscussion(scene),
        fromModel = true,
        busy = false,
        onLoad = {},
    )
}

@Preview(name = "课后小结-浅色", showBackground = true, widthDp = 411, heightDp = 1100)
@Composable
fun PreviewFinishedLight() = PreviewPage("LIGHT") {
    FinishedSummary(
        course = SampleCourse.create().copy(mastery = 82, studySeconds = 1800),
        quizSummary = 3 to 4,
        onRestart = {},
        onBack = {},
    )
}

/* ---------------- 场景 ---------------- */

@Preview(name = "幻灯片-深色", showBackground = true, widthDp = 411, heightDp = 640)
@Composable
fun PreviewSlideDark() = PreviewPage("DARK") {
    val scene = SampleCourse.create().scenes[1]
    SceneTypeTag(scene)
    SlideScene(scene, spotlightIndex = 0, spotlightEnabled = true)
}

@Preview(name = "测验-浅色", showBackground = true, widthDp = 411, heightDp = 1100)
@Composable
fun PreviewQuizLight() = PreviewPage("LIGHT") {
    val scene = sampleScene(SceneType.QUIZ)
    SceneTypeTag(scene)
    QuizScene(scene) { _, _ -> }
}

@Preview(name = "测验-深色", showBackground = true, widthDp = 411, heightDp = 1100)
@Composable
fun PreviewQuizDark() = PreviewPage("DARK") {
    val scene = sampleScene(SceneType.QUIZ)
    SceneTypeTag(scene)
    QuizScene(scene) { _, _ -> }
}

@Preview(name = "GAME配对-浅色", showBackground = true, widthDp = 411, heightDp = 891)
@Composable
fun PreviewGameLight() = PreviewPage("LIGHT") {
    val scene = sampleScene(SceneType.GAME)
    SceneTypeTag(scene)
    GameScene(scene) { _, _ -> }
}

@Preview(name = "GAME配对-深色", showBackground = true, widthDp = 411, heightDp = 891)
@Composable
fun PreviewGameDark() = PreviewPage("DARK") {
    val scene = sampleScene(SceneType.GAME)
    SceneTypeTag(scene)
    GameScene(scene) { _, _ -> }
}

@Preview(name = "仿真-浅色", showBackground = true, widthDp = 411, heightDp = 640)
@Composable
fun PreviewSimLight() = PreviewPage("LIGHT") {
    val scene = SampleCourse.create().scenes[3]
    SceneTypeTag(scene)
    SimScene(scene)
}

@Preview(name = "仿真波形-浅色", showBackground = true, widthDp = 411, heightDp = 640)
@Composable
fun PreviewSimWaveLight() = PreviewPage("LIGHT") {
    val scene = sampleScene(SceneType.SIM).copy(
        title = "仿真：波形",
        body = "拖动滑杆改变振幅与波长，观察波形高低与疏密。",
        simKind = "wave",
    )
    SceneTypeTag(scene)
    SimScene(scene)
}

@Preview(name = "思维导图-深色", showBackground = true, widthDp = 411, heightDp = 560)
@Composable
fun PreviewMindmapDark() = PreviewPage("DARK") {
    val scene = sampleScene(SceneType.MINDMAP)
    SceneTypeTag(scene)
    MindmapScene(scene)
}

@Preview(name = "PBL四阶段-浅色", showBackground = true, widthDp = 411, heightDp = 800)
@Composable
fun PreviewPblLight() = PreviewPage("LIGHT") {
    val base = sampleScene(SceneType.PBL)
    val scene = base.copy(
        pblStage = 1,
        milestones = base.milestones.mapIndexed { index, milestone ->
            if (index == 0) milestone.copy(done = true) else milestone
        },
    )
    SceneTypeTag(scene)
    PblScene(scene) {}
}

@Preview(name = "PBL四阶段-深色", showBackground = true, widthDp = 411, heightDp = 800)
@Composable
fun PreviewPblDark() = PreviewPage("DARK") {
    val base = sampleScene(SceneType.PBL)
    val scene = base.copy(
        pblStage = 2,
        milestones = base.milestones.mapIndexed { index, milestone ->
            if (index < 2) milestone.copy(done = true) else milestone
        },
    )
    SceneTypeTag(scene)
    PblScene(scene) {}
}

@Preview(name = "代码-深色", showBackground = true, widthDp = 411, heightDp = 700)
@Composable
fun PreviewCodeDark() = PreviewPage("DARK") {
    val scene = sampleScene(SceneType.CODE)
    SceneTypeTag(scene)
    CodeScene(scene)
}

/* 场景编辑 / AI 重写：真实对话框收 VM，预览用卡片拼字段版式。 */
@Composable
private fun SceneEditorPreviewContent() {
    val scene = SampleCourse.create().scenes[1]
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CognaraIcon("edit", size = 20.dp, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("编辑场景 · ${scene.type.label}", style = MaterialTheme.typography.titleLarge)
            }
            OutlinedTextField(
                value = scene.title,
                onValueChange = {},
                label = { Text("标题") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = scene.body,
                onValueChange = {},
                label = { Text("正文") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = scene.bullets.joinToString("\n"),
                onValueChange = {},
                label = { Text("要点（每行一条）") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = scene.narration,
                onValueChange = {},
                label = { Text("老师讲解稿（字幕 / 朗读）") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = "换成生活化例子",
                    onValueChange = {},
                    label = { Text("AI 重写要求") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = {}) {
                    CognaraIcon("wand", size = 16.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("AI 重写")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = {}, modifier = Modifier.weight(1f)) { Text("取消") }
                Button(onClick = {}, modifier = Modifier.weight(1f)) { Text("保存修改") }
            }
        }
    }
}

@Preview(name = "场景编辑AI重写-浅色", showBackground = true, widthDp = 411, heightDp = 900)
@Composable
fun PreviewSceneEditorLight() = PreviewPage("LIGHT") { SceneEditorPreviewContent() }

/* ---------------- 复习：统计 / 知识库入口 / 报告 / 错题本 ---------------- */

@Composable
private fun ReviewPreviewContent() {
    Text("复习", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 18.dp))
    Text(
        "错题本、掌握度、学习时长与课后报告都在这里。",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatCard("连续学习", "3 天", Modifier.weight(1f))
        StatCard("总正确率", "69%", Modifier.weight(1f))
        StatCard("累计时长", "46 分钟", Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatCard("作答次数", "3", Modifier.weight(1f))
        StatCard("累计题数", "13", Modifier.weight(1f))
        StatCard("完成课程", "0 门", Modifier.weight(1f))
    }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(cognaraHeroBrush()),
                contentAlignment = Alignment.Center,
            ) {
                CognaraIcon("library", size = 26.dp, tint = cognaraTokens().onHero)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("知识库", style = MaterialTheme.typography.titleMedium)
                Text(
                    "3 份资料 · 3 个文件夹",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            CognaraIcon("next", size = 20.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    SectionHeader("课后报告", "target")
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column {
            CourseCover(SampleCourse.create(), height = 76.dp)
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "二次函数：从抛物线到最值",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                    )
                    SourceTag("进行中")
                }
                Text(
                    "场景 10 个 · 学到第 4 个 · 本课时长 30 分钟 · 掌握度 82%",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = {}, modifier = Modifier.fillMaxWidth()) {
                    CognaraIcon("play", size = 16.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("继续这节课")
                }
            }
        }
    }
    SectionHeader("错题本", "quiz")
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(46.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                CognaraIcon("quiz", size = 22.dp, tint = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("随堂测验", style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(
                    "二次函数：从抛物线到最值 · 答对 3 / 4，还差 1 题",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                "去重练",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
    Text("课程掌握度", style = MaterialTheme.typography.titleLarge)
    listOf(
        SampleCourse.create().copy(mastery = 82, studySeconds = 1800),
        fakeSecondCourse(),
    ).forEach { course ->
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(14.dp).clip(CircleShape)
                            .background(coverBrush(course.coverSeed)),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        course.title,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                    )
                    Text("${course.mastery}%", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
                LinearProgressIndicator(progress = { course.mastery / 100f }, modifier = Modifier.fillMaxWidth())
                Text(
                    "学习时长 ${formatStudyDuration(course.studySeconds)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    Spacer(Modifier.height(4.dp))
    Text("作答记录", style = MaterialTheme.typography.titleLarge)
}

@Preview(name = "复习错题本报告-浅色", showBackground = true, widthDp = 411, heightDp = 1400)
@Composable
fun PreviewReviewLight() = PreviewPage("LIGHT") { ReviewPreviewContent() }

@Preview(name = "复习错题本报告-深色", showBackground = true, widthDp = 411, heightDp = 1400)
@Composable
fun PreviewReviewDark() = PreviewPage("DARK") { ReviewPreviewContent() }

@Preview(name = "错题本-深色", showBackground = true, widthDp = 411, heightDp = 700)
@Composable
fun PreviewWrongBookDark() = PreviewPage("DARK") {
    SectionHeader("错题本", "quiz")
    listOf(
        Triple("随堂测验", "二次函数：从抛物线到最值 · 答对 3 / 4，还差 1 题", "去重练"),
        Triple("互动游戏：式子配对", "二次函数：从抛物线到最值 · 答对 4 / 5，还差 1 题", "去重练"),
        Triple("随堂测验", "光合作用 · 答对 2 / 5，还差 3 题", "去重练"),
    ).forEach { (sceneTitle, detail, action) ->
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(46.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.error.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    CognaraIcon("quiz", size = 22.dp, tint = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(sceneTitle, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    Text(
                        detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    action,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

/* ---------------- 我的 / 设置 ---------------- */

@Composable
private fun SettingsPreviewContent() {
    Text("我的", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 8.dp))
    Text(
        "模型、课堂、语音、外观与数据，分类设置。",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    SettingsSection("模型（BYOK）", "spark") {
        Text(
            "选择服务商预设，或填任意 OpenAI 兼容接口。API Key 用 Android Keystore 加密保存在本机。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = "https://api.deepseek.com",
            onValueChange = {},
            label = { Text("接口地址 Base URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = "deepseek-chat",
            onValueChange = {},
            label = { Text("主模型名称") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    SettingsSection("模型按步骤路由", "target") {
        Text(
            "大纲 / 场景生成 / 讨论可分别指定模型，留空则用主模型。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = "",
            onValueChange = {},
            label = { Text("大纲模型（留空用主模型）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = "deepseek-chat",
            onValueChange = {},
            label = { Text("场景生成模型（留空用主模型）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = "",
            onValueChange = {},
            label = { Text("讨论模型（留空用主模型）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    SettingsSection("课堂", "classroom") {
        SwitchRow("AI 同学讨论", "小满、阿澈、团团参与课堂", true) {}
        SwitchRow("老师字幕", "舞台下方显示讲解字幕条", true) {}
        SwitchRow("沉浸全屏", "上课时隐藏系统状态栏与导航栏", false) {}
        SwitchRow("聚光灯高亮", "播放时依次高亮要点", true) {}
        SwitchRow("激光笔指示", "白板上的红色指示点", true) {}
        SwitchRow("自动播放", "讲解完自动进入下一场景", false) {}
        Text("默认播放倍速", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.75f, 1f, 1.25f, 1.5f, 2f).forEach { speed ->
                FilterChip(
                    selected = speed == 1.25f,
                    onClick = {},
                    label = { Text("${speed}x") },
                )
            }
        }
    }
    SettingsSection("语音与外观", "voice") {
        SwitchRow("老师朗读（TTS）", "播放时朗读讲解稿", true) {}
        Row {
            Text("主题", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Text("跟随系统", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    SettingsSection("关于 COGNARA", "courses") {
        Text("COGNARA v0.2.0", style = MaterialTheme.typography.titleMedium)
        Text(
            "OpenMAIC 多智能体互动课堂的 Kotlin 全原生移植。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Preview(name = "设置-浅色", showBackground = true, widthDp = 411, heightDp = 1400)
@Composable
fun PreviewSettingsLight() = PreviewPage("LIGHT") { SettingsPreviewContent() }

@Preview(name = "设置-深色", showBackground = true, widthDp = 411, heightDp = 1400)
@Composable
fun PreviewSettingsDark() = PreviewPage("DARK") { SettingsPreviewContent() }

/* ---------------- v0.3.0：3D 仿真 / 新动作 / 工作台计划 ---------------- */

@Composable
private fun Scene3DPreviewContent(simKind: String, title: String, body: String) {
    Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 8.dp))
    Text(
        body,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Scene3DSim(simKind)
}

@Preview(name = "3D立方体-浅色", showBackground = true, widthDp = 411, heightDp = 760)
@Composable
fun PreviewCube3DLight() = PreviewPage("LIGHT") {
    Scene3DPreviewContent("cube3d", "3D 仿真：旋转立方体", "Canvas 软件 3D：透视投影、面排序与光照着色，拖动旋转。")
}

@Preview(name = "3D立方体-深色", showBackground = true, widthDp = 411, heightDp = 760)
@Composable
fun PreviewCube3DDark() = PreviewPage("DARK") {
    Scene3DPreviewContent("cube3d", "3D 仿真：旋转立方体", "深色下同样纯净：面色来自主题色板。")
}

@Preview(name = "3D分子-浅色", showBackground = true, widthDp = 411, heightDp = 760)
@Composable
fun PreviewMolecule3DLight() = PreviewPage("LIGHT") {
    Scene3DPreviewContent("molecule3d", "3D 仿真：分子球棍模型", "甲烷与水分子可切换，球体按深度排序绘制。")
}

@Preview(name = "3D地形-深色", showBackground = true, widthDp = 411, heightDp = 760)
@Composable
fun PreviewTerrain3DDark() = PreviewPage("DARK") {
    Scene3DPreviewContent("terrain3d", "3D 仿真：地形网格", "高度场网格按高程着色，拖动观察坡面。")
}

@Preview(name = "新动作卡片-浅色", showBackground = true, widthDp = 411, heightDp = 900)
@Composable
fun PreviewActionCardsLight() = PreviewPage("LIGHT") {
    Text("Action Engine 新动作", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 8.dp))
    Text(
        "共 21 类动作：含高亮 / 批注 / 放大聚焦 / 即时投票 / 思考倒计时等。",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    SlideScene(
        scene = Scene(
            type = SceneType.SLIDE,
            title = "顶点与对称轴",
            body = "配方把一般式化为顶点式。",
            bullets = listOf("对称轴 x = -b/(2a)", "顶点纵坐标是最值", "a > 0 开口向上"),
        ),
        spotlightIndex = 0,
        spotlightEnabled = true,
        highlightIndices = setOf(0),
        underlineIndices = setOf(1),
        circleIndices = setOf(2),
    )
    ActionCard(icon = "quiz", title = "测验提示", text = "先独立想一想，再作答")
    ActionTableCard(
        com.cognara.app.engine.ClassroomAction.Table(
            listOf(
                listOf("形式", "读出什么"),
                listOf("顶点式", "顶点与最值"),
                listOf("一般式", "对称轴"),
            ),
        ),
    )
    ActionCard(icon = "chat", title = "同学讨论", text = "这节课你最大的收获是什么？")
    ActionCard(icon = "check", title = "本页总结", text = "抓住顶点，就抓住了二次函数")
}

@Preview(name = "新动作卡片-深色", showBackground = true, widthDp = 411, heightDp = 900)
@Composable
fun PreviewActionCardsDark() = PreviewPage("DARK") {
    Text("Action Engine 新动作", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 8.dp))
    ActionCard(icon = "quiz", title = "测验提示", text = "四道题，混合单选、多选、判断与填空")
    ActionTableCard(
        com.cognara.app.engine.ClassroomAction.Table(
            listOf(
                listOf("阶段", "要做的事"),
                listOf("讨论", "定目标"),
                listOf("动手", "做出来"),
            ),
        ),
    )
    ActionCard(icon = "check", title = "本页总结", text = "讨论 → 计划 → 动手 → 复盘")
}

@Preview(name = "代码行高亮-深色", showBackground = true, widthDp = 411, heightDp = 700)
@Composable
fun PreviewCodeHighlightDark() = PreviewPage("DARK") {
    Text("代码行高亮", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 8.dp))
    CodeScene(sampleScene(SceneType.CODE), highlightLine = 2)
}

@Preview(name = "工作台改课计划-浅色", showBackground = true, widthDp = 411, heightDp = 900)
@Composable
fun PreviewWorkbenchPlanLight() = PreviewPage("LIGHT") {
    Text("Agent 工作台：改已有课程", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 8.dp))
    ChatBubble(
        name = "我",
        text = "把第 3 页改简单点，再给最后一页加个例子",
        mine = true,
        icon = "me",
    )
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("改课计划", style = MaterialTheme.typography.titleSmall)
            listOf(
                "解析指令：改简单点" to true,
                "定位第 3 页「知识结构图」" to true,
                "模型重写场景" to false,
                "保存到课程" to false,
            ).forEach { (label, done) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CognaraIcon(
                        if (done) "check" else "clock",
                        size = 16.dp,
                        tint = if (done) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(label, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Text(
                "工具日志",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            listOf(
                "20:31:02 [解析] 指令「把第 3 页改简单点」→ 改简单点",
                "20:31:02 [定位] 课程「二次函数」第 3 页「知识结构图」",
                "20:31:03 [改写] 调用模型重写第 3 页…",
            ).forEach { line ->
                Text(
                    line,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/* ---------------- v0.4.0：21 类动作 / 仿真 DSL / 多档案 ---------------- */

@Preview(name = "新动作21类-浅色", showBackground = true, widthDp = 411, heightDp = 1300)
@Composable
fun PreviewAction21Light() = PreviewPage("LIGHT") {
    Text("Action Engine 21 类", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 8.dp))
    ActionZoomCard(
        com.cognara.app.engine.ClassroomAction.Zoom(0, 1.8f, 0.5f, 0.4f, ""),
        "顶点式 y = a(x-h)² + k，顶点是 (h, k)",
    )
    ActionAnnotateCard(
        com.cognara.app.engine.ClassroomAction.Annotate(0, "注意 a 的符号决定开口方向", "wave"),
    )
    ActionPollCard(
        com.cognara.app.engine.ClassroomAction.Poll(
            "开口方向由谁决定？",
            listOf("a 的符号", "b 的大小", "c 的正负"),
        ),
    )
    ActionTimerCard(com.cognara.app.engine.ClassroomAction.Timer(30, "先独立思考"))
}

@Preview(name = "仿真DSL-深色", showBackground = true, widthDp = 411, heightDp = 900)
@Composable
fun PreviewSimDslDark() = PreviewPage("DARK") {
    Text("参数化仿真 DSL", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 8.dp))
    SimScene(sampleScene(SceneType.SIM))
}

@Preview(name = "多档案-浅色", showBackground = true, widthDp = 411, heightDp = 800)
@Composable
fun PreviewProfilesLight() = PreviewPage("LIGHT") {
    Text("学习档案", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 8.dp))
    listOf("默认档案" to "12 门课程 · 当前", "妹妹" to "3 门课程", "竞赛冲刺" to "5 门课程").forEach { (name, meta) ->
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))) {
            Row(
                Modifier.fillMaxWidth().padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    CognaraIcon("users", size = 20.dp, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    Text(
        "档案间课程与记录隔离；可用档案备份或课堂分享码在设备间迁移。",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Preview(name = "OCR与录音转写-深色", showBackground = true, widthDp = 411, heightDp = 800)
@Composable
fun PreviewOcrTranscriptDark() = PreviewPage("DARK") {
    Text("材料摄取", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 8.dp))
    ActionCard(icon = "search", title = "图片 OCR（离线）", text = "拍照或选图后自动识别图中文字进知识库，识别不到可手动转录。")
    ActionCard(icon = "mic", title = "录音转写", text = "连续语音识别实时出字，停止后存为知识库资料。")
    ActionCard(icon = "play", title = "MP4 语音讲解", text = "导出视频带老师语音，合成失败降级无声并明说。")
}

/* ---------------- 主题预设：5 套 ×（首页浅色 + 课堂深色） ---------------- */

@Preview(name = "主题-COGNARA青-首页", showBackground = true, widthDp = 411, heightDp = 1200)
@Composable
fun PreviewThemeCognaraHome() = PreviewPage("LIGHT", "COGNARA") { CoursesPreviewContent() }

@Preview(name = "主题-COGNARA青-课堂深色", showBackground = true, widthDp = 411, heightDp = 1600)
@Composable
fun PreviewThemeCognaraClassroomDark() =
    PreviewPage("DARK", "COGNARA") { ClassroomPreviewContent() }

@Preview(name = "主题-经典蓝-首页", showBackground = true, widthDp = 411, heightDp = 1200)
@Composable
fun PreviewThemeTelegramBlueHome() =
    PreviewPage("LIGHT", "TELEGRAM_BLUE") { CoursesPreviewContent() }

@Preview(name = "主题-经典蓝-课堂深色", showBackground = true, widthDp = 411, heightDp = 1600)
@Composable
fun PreviewThemeTelegramBlueClassroomDark() =
    PreviewPage("DARK", "TELEGRAM_BLUE") { ClassroomPreviewContent() }

@Preview(name = "主题-薄荷-首页", showBackground = true, widthDp = 411, heightDp = 1200)
@Composable
fun PreviewThemeMintHome() = PreviewPage("LIGHT", "MINT") { CoursesPreviewContent() }

@Preview(name = "主题-薄荷-课堂深色", showBackground = true, widthDp = 411, heightDp = 1600)
@Composable
fun PreviewThemeMintClassroomDark() = PreviewPage("DARK", "MINT") { ClassroomPreviewContent() }

@Preview(name = "主题-晚霞-首页", showBackground = true, widthDp = 411, heightDp = 1200)
@Composable
fun PreviewThemeSunsetHome() = PreviewPage("LIGHT", "SUNSET") { CoursesPreviewContent() }

@Preview(name = "主题-晚霞-课堂深色", showBackground = true, widthDp = 411, heightDp = 1600)
@Composable
fun PreviewThemeSunsetClassroomDark() =
    PreviewPage("DARK", "SUNSET") { ClassroomPreviewContent() }

@Preview(name = "主题-墨黑-首页", showBackground = true, widthDp = 411, heightDp = 1200)
@Composable
fun PreviewThemeInkHome() = PreviewPage("LIGHT", "INK") { CoursesPreviewContent() }

@Preview(name = "主题-墨黑-课堂深色", showBackground = true, widthDp = 411, heightDp = 1600)
@Composable
fun PreviewThemeInkClassroomDark() = PreviewPage("DARK", "INK") { ClassroomPreviewContent() }

/* ---------------- v0.7.0 WebDAV 同步 + 音视频转写 ---------------- */

@Composable
private fun fakeSyncContent() = SyncSettingsContent(
    config = SyncConfig(
        serverUrl = "https://dav.example.com/dav",
        username = "sakura",
        remoteDir = "COGNARA",
        autoSync = true,
    ),
    hasPassword = true,
    status = SyncStatus(
        lastSyncAt = 1_767_000_000_000L,
        lastResult = "同步完成：上传 2、下载 1、冲突 1（落败版本已保留为冲突副本）、未变化 18 项",
        lastSuccess = true,
    ),
    log = listOf(
        SyncLogEntry(1_767_000_000_000L, true, "同步完成：上传 2、下载 1、未变化 18 项"),
        SyncLogEntry(1_766_900_000_000L, false, "账号或密码不对（401），检查 WebDAV 账号和密码"),
    ),
    syncProgress = null,
    testing = false,
    testResult = null,
    transcribeModel = "whisper-1",
    onSave = { _, _ -> },
    onTest = { _, _ -> },
    onSyncNow = {},
    onCancelSync = {},
    onClear = {},
    onTranscribeModelSave = {},
)

@Preview(name = "WebDAV同步设置-浅色", showBackground = true, widthDp = 411, heightDp = 1500)
@Composable
fun PreviewSyncSettingsLight() = PreviewPage("LIGHT") { fakeSyncContent() }

@Preview(name = "WebDAV同步设置-深色", showBackground = true, widthDp = 411, heightDp = 1500)
@Composable
fun PreviewSyncSettingsDark() = PreviewPage("DARK") { fakeSyncContent() }

@Preview(name = "音视频转写进度-浅色", showBackground = true, widthDp = 411, heightDp = 700)
@Composable
fun PreviewTranscribeProgressLight() = PreviewPage("LIGHT") {
    Text("知识库", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 8.dp))
    TranscribeProgressCard(
        progress = TranscribeProgress("正在上传并转写…", 0.62f),
        onCancel = {},
    )
    TranscribeOutcomeCard(
        outcome = TranscribeOutcome.Transcribed(
            fileName = "光合作用课堂录音.m4a",
            docTitle = "光合作用课堂录音 · 转写稿",
            docContent = "来源文件：光合作用课堂录音.m4a\n转写方式：Whisper 兼容接口（模型 whisper-1）\n\n" +
                "[00:00] 今天我们讲光合作用的两个阶段\n[00:12] 光反应发生在类囊体薄膜上",
            sourceLabel = "音视频转写 · 光合作用课堂录音.m4a",
            message = "转写完成：1280 字（42 个时间戳分段），已存入知识库",
            segmentCount = 42,
        ),
        onDismiss = {},
    )
}

@Preview(name = "音视频转写结果-深色", showBackground = true, widthDp = 411, heightDp = 800)
@Composable
fun PreviewTranscribeOutcomeDark() = PreviewPage("DARK") {
    Text("知识库", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 8.dp))
    TranscribeOutcomeCard(
        outcome = TranscribeOutcome.Degraded(
            fileName = "英语听力.mp3",
            docTitle = "英语听力 · 笔记骨架（未转写）",
            docContent = "来源文件：英语听力.mp3\n状态：未转写（笔记骨架）\n\n" +
                "【音轨信息】\n时长：03:24\n音轨：44100 Hz · 双声道\n\n" +
                "【时间戳笔记】边听边在锚点后补记：\n[00:00] \n[00:30] \n[01:00] ",
            sourceLabel = "音视频笔记骨架（未转写）· 英语听力.mp3",
            message = "没有转写出文字，已生成时间戳笔记骨架存入知识库。" +
                "还没有配置模型 API Key，无法调用转写接口。",
            reason = "还没有配置模型 API Key",
        ),
        onDismiss = {},
    )
}
