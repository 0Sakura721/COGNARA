package com.cognara.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cognara.app.data.Scene
import com.cognara.app.engine.QuizGrader
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

@Composable
fun SceneTypeTag(scene: Scene) {
    val icon = when (scene.type.name) {
        "QUIZ" -> "quiz"
        "SIM" -> "sim"
        "PBL" -> "pbl"
        "MINDMAP" -> "mind"
        "CODE" -> "code"
        else -> "classroom"
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CognaraIcon(icon, size = 16.dp, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        Spacer(Modifier.width(6.dp))
        Text(scene.type.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
fun SlideScene(scene: Scene, spotlightIndex: Int, spotlightEnabled: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (scene.body.isNotBlank()) {
            Text(scene.body, style = MaterialTheme.typography.bodyLarge)
        }
        scene.bullets.forEachIndexed { index, bullet ->
            val highlighted = spotlightEnabled && index == spotlightIndex
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (highlighted) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    Modifier.size(22.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("${index + 1}", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.width(10.dp))
                Text(bullet, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            }
        }
        if (scene.formula.isNotBlank()) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                Text(
                    scene.formula,
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.titleLarge,
                    fontFamily = FontFamily.Serif,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
        }
    }
}

@Composable
fun QuizScene(scene: Scene, onSubmit: (Int, Int) -> Unit) {
    val selected = remember(scene.id) { mutableStateMapOf<String, Set<Int>>() }
    val fills = remember(scene.id) { mutableStateMapOf<String, String>() }
    var submitted by remember(scene.id) { mutableStateOf(false) }
    var score by remember(scene.id) { mutableStateOf(0 to 0) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (scene.body.isNotBlank()) Text(scene.body, style = MaterialTheme.typography.bodyLarge)
        scene.questions.forEachIndexed { qi, question ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "第 ${qi + 1} 题 · " + when (question.kind.uppercase()) {
                            "MULTI" -> "多选"
                            "JUDGE" -> "判断"
                            "FILL" -> "填空"
                            else -> "单选"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(question.prompt, style = MaterialTheme.typography.titleMedium)
                    if (question.kind.uppercase() == "FILL") {
                        OutlinedTextField(
                            value = fills[question.id] ?: "",
                            onValueChange = { fills[question.id] = it },
                            label = { Text("你的答案") },
                            singleLine = true,
                            enabled = !submitted,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        question.options.forEachIndexed { oi, option ->
                            val isSelected = selected[question.id]?.contains(oi) == true
                            val isAnswer = question.answer.contains(oi)
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        when {
                                            submitted && isAnswer -> MaterialTheme.colorScheme.primaryContainer
                                            submitted && isSelected && !isAnswer -> MaterialTheme.colorScheme.error.copy(alpha = 0.18f)
                                            isSelected -> MaterialTheme.colorScheme.surfaceVariant
                                            else -> Color.Transparent
                                        },
                                    )
                                    .clickable(enabled = !submitted) {
                                        val current = selected[question.id] ?: emptySet()
                                        selected[question.id] = if (question.kind.uppercase() == "MULTI") {
                                            if (isSelected) current - oi else current + oi
                                        } else setOf(oi)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (question.kind.uppercase() == "MULTI") {
                                    Checkbox(checked = isSelected, onCheckedChange = null, enabled = !submitted)
                                } else {
                                    RadioButton(selected = isSelected, onClick = null, enabled = !submitted)
                                }
                                Text("${'A' + oi}. $option", style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                    if (submitted) {
                        val correct = QuizGrader.grade(
                            question, selected[question.id] ?: emptySet(), fills[question.id] ?: "",
                        )
                        Text(
                            if (correct) "回答正确" else "回答不正确",
                            color = if (correct) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Bold,
                        )
                        if (question.explanation.isNotBlank()) {
                            Text("解析：${question.explanation}", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
        if (!submitted) {
            Button(
                onClick = {
                    val answers = scene.questions.associate { q ->
                        q.id to ((selected[q.id] ?: emptySet()) to (fills[q.id] ?: ""))
                    }
                    score = QuizGrader.score(scene.questions, answers)
                    submitted = true
                    onSubmit(score.first, score.second)
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("提交测验") }
        } else {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Text(
                    "得分 ${score.first} / ${score.second}，已记入复习记录。",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            Button(onClick = { submitted = false }, modifier = Modifier.fillMaxWidth()) { Text("再做一次") }
        }
    }
}

@Composable
fun SimScene(scene: Scene) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (scene.body.isNotBlank()) Text(scene.body, style = MaterialTheme.typography.bodyLarge)
        when (scene.simKind) {
            "projectile" -> ProjectileSim()
            "probability" -> ProbabilitySim()
            "pendulum" -> PendulumSim()
            else -> FunctionSim()
        }
    }
}

@Composable
private fun SimCard(content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun ParamSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, format: String, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.width(86.dp), style = MaterialTheme.typography.bodyMedium)
        Slider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.weight(1f))
        Text(String.format(format, value), modifier = Modifier.width(52.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun FunctionSim() {
    var a by remember { mutableFloatStateOf(1f) }
    var b by remember { mutableFloatStateOf(0f) }
    var c by remember { mutableFloatStateOf(0f) }
    val curve = MaterialTheme.colorScheme.primary
    val axis = MaterialTheme.colorScheme.outline
    val accent = MaterialTheme.colorScheme.secondary
    SimCard {
        Text("y = a·x² + b·x + c", style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Serif)
        Canvas(Modifier.fillMaxWidth().height(240.dp)) {
            val xRange = 5f
            val yRange = 8f
            fun px(x: Float) = (x + xRange) / (2 * xRange) * size.width
            fun py(y: Float) = size.height - (y + yRange) / (2 * yRange) * size.height
            drawLine(axis, Offset(0f, py(0f)), Offset(size.width, py(0f)), 2f)
            drawLine(axis, Offset(px(0f), 0f), Offset(px(0f), size.height), 2f)
            val path = Path()
            var started = false
            var x = -xRange
            while (x <= xRange) {
                val y = a * x * x + b * x + c
                if (y in -yRange..yRange) {
                    if (!started) { path.moveTo(px(x), py(y)); started = true }
                    else path.lineTo(px(x), py(y))
                } else started = false
                x += 0.05f
            }
            drawPath(path, curve, style = Stroke(width = 5f))
            if (a != 0f) {
                val hx = -b / (2 * a)
                val hy = a * hx * hx + b * hx + c
                if (hx in -xRange..xRange && hy in -yRange..yRange) {
                    drawCircle(accent, 10f, Offset(px(hx), py(hy)))
                }
            }
        }
        if (a != 0f) {
            val hx = -b / (2 * a)
            val hy = a * hx * hx + b * hx + c
            Text("顶点 (%.2f, %.2f) · 对称轴 x = %.2f".format(hx, hy, hx), style = MaterialTheme.typography.bodyMedium)
        }
        ParamSlider("a 开口", a, -3f..3f, "%.1f") { a = it }
        ParamSlider("b 位置", b, -5f..5f, "%.1f") { b = it }
        ParamSlider("c 截距", c, -5f..5f, "%.1f") { c = it }
    }
}

@Composable
private fun ProjectileSim() {
    var speed by remember { mutableFloatStateOf(20f) }
    var angle by remember { mutableFloatStateOf(45f) }
    val curve = MaterialTheme.colorScheme.primary
    val axis = MaterialTheme.colorScheme.outline
    val accent = MaterialTheme.colorScheme.secondary
    val g = 9.8f
    val rad = angle * PI.toFloat() / 180f
    val range = speed * speed * sin(2 * rad) / g
    val maxHeight = (speed * sin(rad)).pow(2) / (2 * g)
    SimCard {
        Text("抛体运动（g = 9.8 m/s²）", style = MaterialTheme.typography.titleMedium)
        Canvas(Modifier.fillMaxWidth().height(220.dp)) {
            val maxX = maxOf(range * 1.15f, 10f)
            val maxY = maxOf(maxHeight * 1.3f, 5f)
            fun px(x: Float) = x / maxX * size.width
            fun py(y: Float) = size.height - y / maxY * size.height
            drawLine(axis, Offset(0f, py(0f)), Offset(size.width, py(0f)), 3f)
            val path = Path()
            val totalTime = 2 * speed * sin(rad) / g
            var i = 0
            while (i <= 60) {
                val t = totalTime * i / 60f
                val x = speed * cos(rad) * t
                val y = speed * sin(rad) * t - 0.5f * g * t * t
                if (i == 0) path.moveTo(px(x), py(y.coerceAtLeast(0f)))
                else path.lineTo(px(x), py(y.coerceAtLeast(0f)))
                i++
            }
            drawPath(path, curve, style = Stroke(width = 5f))
            drawCircle(accent, 9f, Offset(px(range), py(0f)))
        }
        Text("射程 %.1f 米 · 最高点 %.1f 米".format(range, maxHeight), style = MaterialTheme.typography.bodyMedium)
        ParamSlider("初速度", speed, 5f..40f, "%.0f") { speed = it }
        ParamSlider("角度°", angle, 10f..80f, "%.0f") { angle = it }
    }
}

@Composable
private fun ProbabilitySim() {
    var n by remember { mutableFloatStateOf(10f) }
    var p by remember { mutableFloatStateOf(0.5f) }
    val bar = MaterialTheme.colorScheme.primary
    val axis = MaterialTheme.colorScheme.outline
    val trials = n.toInt().coerceIn(2, 30)
    fun binom(nn: Int, kk: Int): Double {
        var result = 1.0
        for (i in 1..kk) result = result * (nn - kk + i) / i
        return result
    }
    val probs = (0..trials).map { k -> binom(trials, k) * p.toDouble().pow(k) * (1 - p).toDouble().pow(trials - k) }
    val maxProb = probs.maxOrNull() ?: 1.0
    SimCard {
        Text("二项分布 B(n, p)：成功次数的概率", style = MaterialTheme.typography.titleMedium)
        Canvas(Modifier.fillMaxWidth().height(220.dp)) {
            drawLine(axis, Offset(0f, size.height - 4f), Offset(size.width, size.height - 4f), 3f)
            val slot = size.width / (trials + 1)
            probs.forEachIndexed { k, prob ->
                val barHeight = (prob / maxProb).toFloat() * (size.height - 30f)
                drawRect(
                    bar,
                    topLeft = Offset(k * slot + slot * 0.18f, size.height - 4f - barHeight),
                    size = androidx.compose.ui.geometry.Size(slot * 0.64f, barHeight),
                )
            }
        }
        Text(
            "期望 np = %.2f · 最可能成功 %d 次".format(trials * p, probs.indices.maxByOrNull { probs[it] } ?: 0),
            style = MaterialTheme.typography.bodyMedium,
        )
        ParamSlider("次数 n", n, 2f..30f, "%.0f") { n = it }
        ParamSlider("概率 p", p, 0.05f..0.95f, "%.2f") { p = it }
    }
}

@Composable
private fun PendulumSim() {
    var length by remember { mutableFloatStateOf(1.0f) }
    var angle by remember { mutableFloatStateOf(30f) }
    val line = MaterialTheme.colorScheme.primary
    val accent = MaterialTheme.colorScheme.secondary
    val period = 2 * PI * sqrt(length / 9.8f)
    SimCard {
        Text("单摆：周期只与摆长有关", style = MaterialTheme.typography.titleMedium)
        Canvas(Modifier.fillMaxWidth().height(220.dp)) {
            val pivot = Offset(size.width / 2, 24f)
            val lenPx = size.height * 0.72f * (0.5f + length / 4f)
            val rad = angle * PI.toFloat() / 180f
            val bob = Offset(pivot.x + lenPx * sin(rad), pivot.y + lenPx * cos(rad))
            drawLine(line, pivot, bob, 4f)
            drawCircle(accent, 20f, bob)
            drawCircle(line, 7f, pivot)
        }
        Text("周期 T = 2π√(L/g) ≈ %.2f 秒".format(period), style = MaterialTheme.typography.bodyMedium)
        ParamSlider("摆长 m", length, 0.3f..2.5f, "%.1f") { length = it }
        ParamSlider("摆角°", angle, -60f..60f, "%.0f") { angle = it }
    }
}

@Composable
fun MindmapScene(scene: Scene) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (scene.body.isNotBlank()) Text(scene.body, style = MaterialTheme.typography.bodyLarge)
        val nodes = scene.mindNodes.ifEmpty { listOf(scene.title) }
        val center = nodes.first()
        val branches = nodes.drop(1)
        val lineColor = MaterialTheme.colorScheme.primary
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(320.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        ) {
            val widthDp = maxWidth
            val heightDp = maxHeight
            val positions = branches.indices.map { i ->
                val angle = 2 * PI * i / maxOf(branches.size, 1) - PI / 2
                (0.5f + 0.36f * cos(angle).toFloat()) to (0.5f + 0.36f * sin(angle).toFloat())
            }
            Canvas(Modifier.fillMaxWidth().height(320.dp)) {
                val centerOffset = Offset(size.width / 2, size.height / 2)
                positions.forEach { (fx, fy) ->
                    drawLine(lineColor, centerOffset, Offset(size.width * fx, size.height * fy), 3f)
                }
            }
            Box(
                Modifier.offset(x = widthDp * 0.5f - 52.dp, y = heightDp * 0.5f - 26.dp)
                    .size(width = 104.dp, height = 52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    center, color = MaterialTheme.colorScheme.onPrimary,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
            branches.forEachIndexed { i, node ->
                val (fx, fy) = positions[i]
                Box(
                    Modifier.offset(x = widthDp * fx - 46.dp, y = heightDp * fy - 22.dp)
                        .size(width = 92.dp, height = 44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surface),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        node, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun CodeScene(scene: Scene) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (scene.body.isNotBlank()) Text(scene.body, style = MaterialTheme.typography.bodyLarge)
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CognaraIcon("code", size = 18.dp, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(scene.codeLanguage, style = MaterialTheme.typography.labelLarge)
                }
                Text(
                    scene.code,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                )
            }
        }
    }
}

@Composable
fun PblScene(scene: Scene, onToggleMilestone: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (scene.body.isNotBlank()) Text(scene.body, style = MaterialTheme.typography.bodyLarge)
        val doneCount = scene.milestones.count { it.done }
        Text(
            "里程碑进度 $doneCount / ${scene.milestones.size}",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        scene.milestones.forEachIndexed { index, milestone ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(
                    Modifier.fillMaxWidth().clickable { onToggleMilestone(index) }.padding(14.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Checkbox(checked = milestone.done, onCheckedChange = { onToggleMilestone(index) })
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            milestone.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (milestone.done) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.onSurface,
                        )
                        if (milestone.detail.isNotBlank()) {
                            Text(milestone.detail, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (milestone.done) {
                        CognaraIcon("check", size = 22.dp, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}
