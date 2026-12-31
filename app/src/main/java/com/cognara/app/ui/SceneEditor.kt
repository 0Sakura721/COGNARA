package com.cognara.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
 * In-classroom scene editor: tweak title / body / bullets / narration by
 * hand, or ask the model to rewrite the scene with an instruction.
 */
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
    var narration by remember(scene.id, scene.narration) { mutableStateOf(scene.narration) }
    var rewriteInstruction by remember(scene.id) { mutableStateOf("") }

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
                    label = { Text("正文") },
                    minLines = 3,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = bulletsText,
                    onValueChange = { bulletsText = it },
                    label = { Text("要点（每行一条）") },
                    minLines = 3,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = narration,
                    onValueChange = { narration = it },
                    label = { Text("老师讲解稿（字幕 / 朗读）") },
                    minLines = 2,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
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
                        bullets = bulletsText.lines()
                            .map { it.trim() }.filter { it.isNotEmpty() },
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
