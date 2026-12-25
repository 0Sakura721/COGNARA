package com.cognara.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cognara.app.agent.LocalCourse
import com.cognara.app.agent.SampleCourse
import com.cognara.app.data.Course

@Preview(name = "课程卡-浅色", showBackground = true, widthDp = 400, heightDp = 560)
@Composable
fun PreviewCourseCardLight() {
    CognaraTheme("LIGHT") {
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            CourseCard(
                course = SampleCourse.create(),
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
                course = SampleCourse.create(),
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
        val scene = SampleCourse.create().scenes[2]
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
private fun PreviewPage(themeMode: String, content: @Composable () -> Unit) {
    CognaraTheme(themeMode) {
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
        .copy(source = "本地模板", mastery = 64, progressScene = 2)

@Composable
private fun CoursesPreviewContent() {
    Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("COGNARA", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Cognitive Orchestrated Guidance, Navigation & Adaptive Reasoning Agent",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("一句话生成一整节多智能体互动课堂，全部原生渲染。", style = MaterialTheme.typography.bodyMedium)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = {}, modifier = Modifier.weight(1f)) { Text("新建课堂") }
        OutlinedButton(onClick = {}, modifier = Modifier.weight(1f)) { Text("导入 JSON") }
    }
    CourseCard(SampleCourse.create().copy(mastery = 82, progressScene = 3), {}, {}, {}, {})
    CourseCard(fakeSecondCourse(), {}, {}, {}, {})
}

@Preview(name = "课程库-浅色", showBackground = true, widthDp = 411, heightDp = 891)
@Composable
fun PreviewCoursesLight() = PreviewPage("LIGHT") { CoursesPreviewContent() }

@Preview(name = "课程库-深色", showBackground = true, widthDp = 411, heightDp = 891)
@Composable
fun PreviewCoursesDark() = PreviewPage("DARK") { CoursesPreviewContent() }

@Composable
private fun CreatePreviewContent(withOutline: Boolean) {
    Text("创建课堂", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 8.dp))
    Text(
        "两段式生成：先出大纲（可编辑），再逐场景生成幻灯片、仿真、测验与项目。",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedTextField(
        value = "光合作用的原理与影响因素",
        onValueChange = {},
        label = { Text("一句话主题") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("二次函数", "光合作用", "牛顿第二定律").forEach { example ->
            FilterChip(selected = example == "光合作用", onClick = {}, label = { Text(example) })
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
                outline.items.forEachIndexed { index, item ->
                    OutlineRow(
                        item = item,
                        canUp = index > 0,
                        canDown = index < outline.items.size - 1,
                        onTitleChange = {},
                        onDelete = {},
                        onMove = {},
                    )
                }
                OutlinedButton(onClick = {}, modifier = Modifier.fillMaxWidth()) { Text("添加场景") }
                Button(onClick = {}, modifier = Modifier.fillMaxWidth()) { Text("第二步：生成整节课堂") }
            }
        }
    }
}

@Preview(name = "创建页-浅色", showBackground = true, widthDp = 411, heightDp = 891)
@Composable
fun PreviewCreateLight() = PreviewPage("LIGHT") { CreatePreviewContent(withOutline = false) }

@Preview(name = "大纲编辑-深色", showBackground = true, widthDp = 411, heightDp = 1200)
@Composable
fun PreviewOutlineDark() = PreviewPage("DARK") { CreatePreviewContent(withOutline = true) }

@Composable
private fun ClassroomPreviewContent() {
    val course = SampleCourse.create()
    val scene = course.scenes[1]
    Text(course.title, style = MaterialTheme.typography.titleLarge)
    LinearProgressIndicator(progress = { 2f / course.scenes.size }, modifier = Modifier.fillMaxWidth())
    SceneTypeTag(scene)
    SlideScene(scene, spotlightIndex = 1, spotlightEnabled = true)
    Whiteboard(scene, laserEnabled = true)
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Text(
            "林老师：${scene.narration}",
            modifier = Modifier.padding(14.dp),
            style = MaterialTheme.typography.bodyLarge,
        )
    }
    DiscussionPanel(
        discussion = LocalCourse.localDiscussion(scene),
        fromModel = false,
        busy = false,
        onLoad = {},
    )
}

@Preview(name = "课堂播放-浅色", showBackground = true, widthDp = 411, heightDp = 1200)
@Composable
fun PreviewClassroomLight() = PreviewPage("LIGHT") { ClassroomPreviewContent() }

@Preview(name = "课堂播放-深色", showBackground = true, widthDp = 411, heightDp = 1200)
@Composable
fun PreviewClassroomDark() = PreviewPage("DARK") { ClassroomPreviewContent() }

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

@Preview(name = "课后小结-浅色", showBackground = true, widthDp = 411, heightDp = 891)
@Composable
fun PreviewFinishedLight() = PreviewPage("LIGHT") {
    FinishedSummary(
        course = SampleCourse.create().copy(mastery = 82),
        quizSummary = 3 to 4,
        onRestart = {},
        onBack = {},
    )
}

@Preview(name = "幻灯片-深色", showBackground = true, widthDp = 411, heightDp = 640)
@Composable
fun PreviewSlideDark() = PreviewPage("DARK") {
    val scene = SampleCourse.create().scenes[1]
    SceneTypeTag(scene)
    SlideScene(scene, spotlightIndex = 0, spotlightEnabled = true)
}

@Preview(name = "测验-浅色", showBackground = true, widthDp = 411, heightDp = 891)
@Composable
fun PreviewQuizLight() = PreviewPage("LIGHT") {
    val scene = SampleCourse.create().scenes[5]
    SceneTypeTag(scene)
    QuizScene(scene) { _, _ -> }
}

@Preview(name = "测验-深色", showBackground = true, widthDp = 411, heightDp = 891)
@Composable
fun PreviewQuizDark() = PreviewPage("DARK") {
    val scene = SampleCourse.create().scenes[5]
    SceneTypeTag(scene)
    QuizScene(scene) { _, _ -> }
}

@Preview(name = "仿真-浅色", showBackground = true, widthDp = 411, heightDp = 640)
@Composable
fun PreviewSimLight() = PreviewPage("LIGHT") {
    val scene = SampleCourse.create().scenes[3]
    SceneTypeTag(scene)
    SimScene(scene)
}

@Preview(name = "思维导图-深色", showBackground = true, widthDp = 411, heightDp = 560)
@Composable
fun PreviewMindmapDark() = PreviewPage("DARK") {
    val scene = SampleCourse.create().scenes[2]
    SceneTypeTag(scene)
    MindmapScene(scene)
}

@Preview(name = "PBL-浅色", showBackground = true, widthDp = 411, heightDp = 640)
@Composable
fun PreviewPblLight() = PreviewPage("LIGHT") {
    val scene = SampleCourse.create().scenes[7]
    SceneTypeTag(scene)
    PblScene(scene) {}
}

@Preview(name = "代码-深色", showBackground = true, widthDp = 411, heightDp = 640)
@Composable
fun PreviewCodeDark() = PreviewPage("DARK") {
    val scene = SampleCourse.create().scenes[6]
    SceneTypeTag(scene)
    CodeScene(scene)
}

@Composable
private fun ReviewPreviewContent() {
    Text("复习", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 18.dp))
    Text(
        "测验记录、掌握度与错题线索都在这里。",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatCard("作答次数", "6", Modifier.weight(1f))
        StatCard("总正确率", "78%", Modifier.weight(1f))
        StatCard("累计题数", "18", Modifier.weight(1f))
    }
    Text("课程掌握度", style = MaterialTheme.typography.titleLarge)
    listOf(SampleCourse.create().copy(mastery = 82), fakeSecondCourse()).forEach { course ->
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row {
                    Text(course.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text("${course.mastery}%", color = MaterialTheme.colorScheme.primary)
                }
                LinearProgressIndicator(progress = { course.mastery / 100f }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
    Spacer(Modifier.height(4.dp))
    Text("作答记录", style = MaterialTheme.typography.titleLarge)
}

@Preview(name = "复习-浅色", showBackground = true, widthDp = 411, heightDp = 891)
@Composable
fun PreviewReviewLight() = PreviewPage("LIGHT") { ReviewPreviewContent() }

@Preview(name = "复习-深色", showBackground = true, widthDp = 411, heightDp = 891)
@Composable
fun PreviewReviewDark() = PreviewPage("DARK") { ReviewPreviewContent() }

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
            label = { Text("接口地址") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = "deepseek-chat",
            onValueChange = {},
            label = { Text("模型") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    SettingsSection("课堂", "classroom") {
        SwitchRow("AI 同学讨论", "小满、阿澈、团团参与课堂讨论", true) {}
        SwitchRow("自动播放", "讲解完自动进入下一场景", false) {}
        SwitchRow("聚光灯", "逐条高亮幻灯片要点", true) {}
        SwitchRow("激光笔", "白板上的指示光点", true) {}
    }
    SettingsSection("语音与外观", "me") {
        SwitchRow("老师语音", "用系统 TTS 朗读讲解", true) {}
        Row {
            Text("主题", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Text("跟随系统", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Preview(name = "设置-浅色", showBackground = true, widthDp = 411, heightDp = 1000)
@Composable
fun PreviewSettingsLight() = PreviewPage("LIGHT") { SettingsPreviewContent() }

@Preview(name = "设置-深色", showBackground = true, widthDp = 411, heightDp = 1000)
@Composable
fun PreviewSettingsDark() = PreviewPage("DARK") { SettingsPreviewContent() }
