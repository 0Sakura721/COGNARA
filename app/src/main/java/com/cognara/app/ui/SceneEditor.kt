package com.cognara.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.cognara.app.data.Course
import com.cognara.app.data.Scene

/**
 * In-classroom scene editor: tweak title / body / bullets / formula /
 * narration by hand, or ask the model to rewrite the scene with an
 * instruction. Quick chips cover the common quality fixes so users do
 * not have to invent prompt wording; small hints flag thin narration
 * or overloaded bullets before saving.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SceneEditorDialog(
    course: Course,
    scene: Scene,
    viewModel: CognaraViewModel,
    onDismiss: () -> Unit,
) {
    val busy by viewModel.busy.collectAsState()
    // Fields are keyed on the scene content itself (plain remember, not
    // saveable): after an AI rewrite lands, the editor re-syncs to the
    // rewritten scene instead of showing (and later saving back) the
    // pre-rewrite draft; cancelling and reopening starts from the
    // saved scene, so a discarded draft never resurrects. Typing does
    // not change the scene, so in-progress edits are not reset.
    var title by remember(scene.id, scene.title) { mutableStateOf(scene.title) }
    var body by remember(scene.id, scene.body) { mutableStateOf(scene.body) }
    var bulletsText by remember(scene.id, scene.bullets) {
        mutableStateOf(scene.bullets.joinToString("\n"))
    }
    var formula by remember(scene.id, scene.formula) { mutableStateOf(scene.formula) }
    var narration by remember(scene.id, scene.narration) { mutableStateOf(scene.narration) }
    var rewriteInstruction by remember(scene.id) { mutableStateOf("") }

    val bulletLines = bulletsText.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val qualityHints = buildList {
        if (narration.trim().length < 40) {
            add("讲解稿偏短：建议 90-160 字，带一个例子或类比，首尾有串场。")
        } else if (narration.trim().length > 260) {
            add("讲解稿偏长：超过约 260 字朗读会拖沓，可精简或拆到下一页。")
        }
        if (bulletLines.size > 5) {
            add("要点有 ${bulletLines.size} 条：建议 3-5 条，每条不超过 30 字。")
        }
        if (bulletLines.any { it.length > 40 }) {
            add("有要点超过 40 字：要点是讲台上指着念的短句，长句放正文。")
        }
        if (body.trim().length < 40 && scene.type.name == "SLIDE") {
            add("正文偏薄：建议两段——导语或情境一段，例子或数据一段。")
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CognaraIcon("edit", size = 20.dp, tint = AtelierTheme.colors.primary)
                Spacer(Modifier.width(8.dp))
                Text("编辑场景 · ${scene.type.label}")
            }
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("标题") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("正文（${body.trim().length} 字）") },
                    placeholder = { Text("第一段导语或情境，第二段例子、类比或数据") },
                    minLines = 3,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = bulletsText,
                    onValueChange = { bulletsText = it },
                    label = { Text("要点（每行一条，可用 核心：/例：/注意： 前缀分层）") },
                    minLines = 3,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = formula,
                    onValueChange = { formula = it },
                    label = { Text("公式 / 关键关系式（可空）") },
                    placeholder = { Text("如：y = a(x - h)² + k") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = narration,
                    onValueChange = { narration = it },
                    label = { Text("老师讲解稿（字幕 / 朗读，${narration.trim().length} 字）") },
                    placeholder = { Text("口语化，带例子；第一句承接上一页，最后一句抛问题") },
                    minLines = 2,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                qualityHints.forEach { hint ->
                    Text(
                        hint,
                        style = AtelierTheme.text.bodySmall,
                        color = AtelierTheme.colors.onSurfaceVariant,
                        modifier = Modifier.padding(start = 2.dp),
                    )
                }
                Text(
                    "AI 重写：点一个常用要求，或自己写",
                    style = AtelierTheme.text.labelMedium,
                    color = AtelierTheme.colors.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf(
                        "加生活例子" to "补一个贴近生活的具体例子，并说明它对应哪个概念",
                        "讲通俗点" to "改简单点：用更通俗的话讲，删掉枝节，保留核心结论",
                        "加易错点" to "补一个最常见的误区或反例，讲清错因",
                        "加互动提问" to "加一个即时投票或追问，让学生先表决再揭晓",
                        "讲详细点" to "展开原因和步骤，补上关键细节与成立条件",
                        "精简一点" to "精简：只留核心结论和一条例子，讲解稿更短",
                    ).forEach { (label, instruction) ->
                        AssistChip(
                            onClick = { rewriteInstruction = instruction },
                            label = { Text(label) },
                            enabled = busy == null,
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = rewriteInstruction,
                        onValueChange = { rewriteInstruction = it },
                        label = { Text("AI 重写要求") },
                        placeholder = { Text("如：换成生活化例子") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(
                        onClick = {
                            viewModel.rewriteScene(course, scene, rewriteInstruction.trim())
                        },
                        enabled = rewriteInstruction.isNotBlank() && busy == null,
                    ) {
                        if (busy != null) {
                            CircularProgressIndicator(Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                        }
                        CognaraIcon("wand", size = 16.dp)
                        Spacer(Modifier.width(6.dp))
                        Text("AI 重写")
                    }
                }
                if (busy != null) {
                    Text(
                        busy ?: "",
                        style = AtelierTheme.text.bodySmall,
                        color = AtelierTheme.colors.onSurfaceVariant,
                        modifier = Modifier.padding(start = 2.dp),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                // Saving mid-rewrite would race the rewrite landing.
                enabled = busy == null,
                onClick = {
                    val updated = scene.copy(
                        title = title.trim().ifBlank { scene.title },
                        body = body,
                        bullets = bulletLines,
                        formula = formula.trim(),
                        narration = narration,
                    )
                    viewModel.updateScene(course, updated)
                    onDismiss()
                },
            ) { Text("保存修改") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
