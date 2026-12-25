package com.cognara.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/**
 * Agent workbench: chat with the planning agent to shape a course outline
 * conversationally before generating. The classic one-shot flow stays on
 * the other tab of the create page.
 */
@Composable
fun WorkbenchPanel(
    viewModel: CognaraViewModel,
    materialProvider: () -> String,
    onUseTopic: (String) -> Unit,
) {
    val messages by viewModel.workbench.collectAsState()
    val busy by viewModel.workbenchBusy.collectAsState()
    val generating by viewModel.generating.collectAsState()
    var input by remember { mutableStateOf("") }
    val scrollState = rememberScrollState()

    LaunchedEffect(messages.size, busy) {
        scrollState.animateScrollTo(scrollState.maxValue)
    }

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
                if (messages.isNotEmpty()) {
                    TextButton(onClick = { viewModel.clearWorkbench() }, enabled = !busy) {
                        Text("清空对话")
                    }
                }
            }

            Column(
                Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 420.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                    .verticalScroll(scrollState)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (messages.isEmpty()) {
                    ChatBubble(
                        name = "规划智能体",
                        text = "告诉我想学什么、学到什么程度，我来帮你规划一节互动课堂的大纲。" +
                            "例如：「给初中生讲光合作用，要有实验仿真和测验，控制在 8 个场景」。",
                        mine = false,
                        icon = "spark",
                    )
                }
                messages.forEach { message ->
                    val mine = message.role.equals("user", ignoreCase = true)
                    ChatBubble(
                        name = if (mine) "我" else "规划智能体",
                        text = message.content,
                        mine = mine,
                        icon = if (mine) "me" else "spark",
                    )
                }
                if (busy) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "规划智能体正在思考…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VoiceInputButton(
                    onText = { input = if (input.isBlank()) it else "$input $it" },
                    onError = { viewModel.showMessage(it) },
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text("描述你想要的课堂…") },
                    minLines = 1,
                    maxLines = 4,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .background(
                            if (input.isNotBlank() && !busy) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    IconAction("send", "发送") {
                        if (input.isNotBlank() && !busy) {
                            viewModel.sendWorkbench(input.trim(), materialProvider())
                            input = ""
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "加一个互动游戏场景",
                    "难度降一点，适合零基础",
                    "多放测验，少讲理论",
                ).forEach { suggestion ->
                    OutlinedButton(
                        onClick = {
                            if (!busy) viewModel.sendWorkbench(suggestion, materialProvider())
                        },
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(suggestion, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                    }
                }
            }

            if (messages.isNotEmpty()) {
                OutlinedButton(
                    onClick = {
                        val lastUser = messages.lastOrNull {
                            it.role.equals("user", ignoreCase = true)
                        }?.content.orEmpty()
                        onUseTopic(lastUser)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    CognaraIcon("wand", size = 17.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("用上面的需求去经典模式生成大纲")
                }
            }
            if (generating) {
                GenerationControls(viewModel)
            }
        }
    }
}

/**
 * While a generation is running: cancel it, or steer it with an extra
 * instruction. Shared by the classic flow and the workbench.
 */
@Composable
fun GenerationControls(viewModel: CognaraViewModel) {
    var steerText by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                "正在生成，可以追加指令调整方向，或取消重来",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = steerText,
                onValueChange = { steerText = it },
                placeholder = { Text("追加指令，如：多加生活例子") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    if (steerText.isNotBlank()) {
                        viewModel.steerGeneration(steerText.trim())
                        steerText = ""
                    }
                },
                enabled = steerText.isNotBlank(),
            ) { Text("追加") }
        }
        OutlinedButton(
            onClick = { viewModel.cancelGeneration() },
            modifier = Modifier.fillMaxWidth(),
        ) {
            CognaraIcon("stop", size = 16.dp, tint = MaterialTheme.colorScheme.error)
            Spacer(Modifier.width(8.dp))
            Text("取消生成", color = MaterialTheme.colorScheme.error)
        }
    }
}
