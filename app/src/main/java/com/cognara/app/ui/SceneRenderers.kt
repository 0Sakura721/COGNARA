package com.cognara.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cognara.app.data.Scene
import com.cognara.app.data.SimKinds
import com.cognara.app.engine.ClassroomAction
import com.cognara.app.engine.CodeRunner
import com.cognara.app.engine.ExprEngine
import com.cognara.app.engine.SimDsl
import com.cognara.app.engine.SimDslResult
import com.cognara.app.engine.SimDslSpec
import com.cognara.app.engine.Projection3D
import com.cognara.app.engine.Vec3
import com.cognara.app.engine.QuizGrader
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SceneTypeTag(scene: Scene) {
    val icon = when (scene.type.name) {
        "QUIZ" -> "quiz"
        "SIM" -> "sim"
        "PBL" -> "pbl"
        "MINDMAP" -> "mind"
        "CODE" -> "code"
        "GAME" -> "game"
        else -> "classroom"
    }
    TintPill(text = scene.type.label, icon = icon)
}

@Composable
fun SlideScene(
    scene: Scene,
    spotlightIndex: Int,
    spotlightEnabled: Boolean,
    highlightIndices: Set<Int> = emptySet(),
    underlineIndices: Set<Int> = emptySet(),
    circleIndices: Set<Int> = emptySet(),
) {
    val t = cognaraTokens()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (scene.body.isNotBlank()) {
            Text(scene.body, style = AtelierTheme.text.bodyLarge, color = t.softInk)
        }
        scene.bullets.forEachIndexed { index, bullet ->
            val highlighted = spotlightEnabled && index == spotlightIndex
            val marked = index in highlightIndices
            val targetBg = when {
                marked -> t.warm.copy(alpha = 0.14f)
                highlighted -> t.accentSoft
                else -> t.paper
            }
            val bulletBg by animateColorAsState(targetBg, tween(280), label = "bulletBg")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(bulletBg)
                    .then(if (index in circleIndices) Modifier.border(2.dp, t.warm, RoundedCornerShape(14.dp)) else Modifier)
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    Modifier.size(24.dp).clip(CircleShape).background(if (highlighted) t.accent else t.accentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("${index + 1}", color = if (highlighted) t.onAccent else t.onAccentSoft, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(bullet, style = AtelierTheme.text.bodyLarge, color = t.ink)
                    if (index in underlineIndices) {
                        Box(Modifier.fillMaxWidth(0.85f).height(3.dp).padding(top = 4.dp).clip(RoundedCornerShape(50)).background(t.warm))
                    }
                }
            }
        }
        if (scene.formula.isNotBlank()) {
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(t.accentSoft).padding(18.dp),
            ) {
                Text(
                    scene.formula,
                    style = AtelierTheme.text.titleLarge,
                    fontFamily = FontFamily.Serif,
                    color = t.onAccentSoft,
                )
            }
        }
    }
}

@Composable
fun QuizScene(scene: Scene, onSubmit: (Int, Int) -> Unit) {
    // Answers, fills, submitted flag and score are all saveable
    // together: rotating after answering (or after submitting) must
    // not wipe the answers while keeping the submitted state.
    var selected: Map<String, Set<Int>> by rememberSaveable(
        scene.id,
        saver = Saver<Map<String, Set<Int>>, String>(
            save = { map: Map<String, Set<Int>> ->
                map.entries.joinToString("\u0002") { (id, picks) ->
                    id + "\u0001" + picks.joinToString(",")
                }
            },
            restore = { saved: String ->
                if (saved.isEmpty()) emptyMap()
                else saved.split("\u0002").associate { entry ->
                    val id = entry.substringBefore("\u0001")
                    val picks = entry.substringAfter("\u0001", "")
                        .split(",").mapNotNull { it.toIntOrNull() }.toSet()
                    id to picks
                }
            },
        ),
    ) { mutableStateOf<Map<String, Set<Int>>>(emptyMap()) }
    var fills: Map<String, String> by rememberSaveable(
        scene.id,
        saver = Saver<Map<String, String>, String>(
            save = { map: Map<String, String> ->
                map.entries.joinToString("\u0002") { (id, text) -> id + "\u0001" + text }
            },
            restore = { saved: String ->
                if (saved.isEmpty()) emptyMap()
                else saved.split("\u0002").associate { entry ->
                    entry.substringBefore("\u0001") to entry.substringAfter("\u0001", "")
                }
            },
        ),
    ) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var submitted by rememberSaveable(scene.id) { mutableStateOf(false) }
    var scoreCorrect by rememberSaveable(scene.id) { mutableIntStateOf(0) }
    var scoreTotal by rememberSaveable(scene.id) { mutableIntStateOf(0) }
    val score = scoreCorrect to scoreTotal

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (scene.body.isNotBlank()) Text(scene.body, style = AtelierTheme.text.bodyLarge)
        scene.questions.forEachIndexed { qi, question ->
            Card(
                colors = CardDefaults.cardColors(containerColor = cognaraTokens().card),
                shape = RoundedCornerShape(16.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier.fillMaxWidth().flatCardBorder(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "第 ${qi + 1} 题 · " + when (question.kind.uppercase()) {
                            "MULTI" -> "多选"
                            "JUDGE" -> "判断"
                            "FILL" -> "填空"
                            else -> "单选"
                        },
                        style = AtelierTheme.text.labelLarge,
                        color = AtelierTheme.colors.primary,
                    )
                    Text(question.prompt, style = AtelierTheme.text.titleMedium)
                    if (question.kind.uppercase() == "FILL") {
                        OutlinedTextField(
                            value = fills[question.id] ?: "",
                            onValueChange = { fills = fills + (question.id to it) },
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
                                            submitted && isAnswer -> AtelierTheme.colors.primaryContainer
                                            submitted && isSelected && !isAnswer -> AtelierTheme.colors.error.copy(alpha = 0.18f)
                                            isSelected -> AtelierTheme.colors.surfaceVariant
                                            else -> Color.Transparent
                                        },
                                    )
                                    .semantics {
                                        contentDescription =
                                            "选项 ${'A' + oi}：$option"
                                        role = Role.RadioButton
                                        selected = isSelected
                                    }
                                    .clickable(enabled = !submitted) {
                                        val current = selected[question.id] ?: emptySet()
                                        val next = if (question.kind.uppercase() == "MULTI") {
                                            if (isSelected) current - oi else current + oi
                                        } else setOf(oi)
                                        selected = selected + (question.id to next)
                                    }
                                    .heightIn(min = 48.dp)
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (question.kind.uppercase() == "MULTI") {
                                    Checkbox(checked = isSelected, onCheckedChange = null, enabled = !submitted)
                                } else {
                                    RadioButton(selected = isSelected, onClick = null, enabled = !submitted)
                                }
                                Text("${'A' + oi}. $option", style = AtelierTheme.text.bodyLarge)
                            }
                        }
                    }
                    if (submitted) {
                        val correct = QuizGrader.grade(
                            question, selected[question.id] ?: emptySet(), fills[question.id] ?: "",
                        )
                        Text(
                            if (correct) "回答正确" else "回答不正确",
                            color = if (correct) AtelierTheme.colors.primary else AtelierTheme.colors.error,
                            fontWeight = FontWeight.Bold,
                        )
                        if (question.explanation.isNotBlank()) {
                            Text("解析：${question.explanation}", style = AtelierTheme.text.bodyMedium)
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
                    val result = QuizGrader.score(scene.questions, answers)
                    scoreCorrect = result.first
                    scoreTotal = result.second
                    submitted = true
                    onSubmit(result.first, result.second)
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("提交测验") }
        } else {
            Card(colors = CardDefaults.cardColors(containerColor = AtelierTheme.colors.secondaryContainer)) {
                Text(
                    "得分 ${score.first} / ${score.second}，已记入复习记录。",
                    modifier = Modifier.padding(16.dp),
                    style = AtelierTheme.text.titleMedium,
                    color = AtelierTheme.colors.onSecondaryContainer,
                )
            }
            Button(onClick = { submitted = false }, modifier = Modifier.fillMaxWidth()) { Text("再做一次") }
        }
    }
}

@Composable
fun SimScene(scene: Scene) {
    // DSL simulations ride in the body (see SimDsl); they win over the
    // fixed template so a model-generated sim runs even though simKind
    // normalisation maps "dsl" to "function" on older data paths.
    val dsl = remember(scene.id, scene.body, scene.simKind) { SimDsl.parseScene(scene) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val explanation = SimDsl.stripFromBody(scene.body)
        if (explanation.isNotBlank()) Text(explanation, style = AtelierTheme.text.bodyLarge)
        when (dsl) {
            is SimDslResult.Ready -> DslSim(dsl.spec)
            is SimDslResult.Broken -> {
                Card(colors = CardDefaults.cardColors(containerColor = AtelierTheme.colors.errorContainer)) {
                    Text(
                        "仿真 DSL 解析失败，已降级为函数仿真模板。原因：" + dsl.reason,
                        modifier = Modifier.padding(14.dp),
                        style = AtelierTheme.text.bodyMedium,
                        color = AtelierTheme.colors.onErrorContainer,
                    )
                }
                FunctionSim()
            }
            is SimDslResult.Absent -> when (SimKinds.normalize(scene.simKind)) {
            "cube3d", "molecule3d", "terrain3d" -> Scene3DSim(SimKinds.normalize(scene.simKind))
            "projectile" -> ProjectileSim()
            "probability" -> ProbabilitySim()
            "pendulum" -> PendulumSim()
            "wave" -> WaveSim()
            "circuit" -> CircuitSim()
            "gravity", "energy" -> EnergySim()
                else -> FunctionSim()
            }
        }
        if (scene.bullets.isNotEmpty()) {
            scene.bullets.forEach { bullet ->
                Row(verticalAlignment = Alignment.Top) {
                    CognaraIcon("check", size = 16.dp, tint = AtelierTheme.colors.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(bullet, style = AtelierTheme.text.bodyMedium, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SimCard(content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = AtelierTheme.colors.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun ParamSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, format: String, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.width(86.dp), style = AtelierTheme.text.bodyMedium)
        Slider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.weight(1f))
        Text(String.format(format, value), modifier = Modifier.width(52.dp), style = AtelierTheme.text.bodyMedium)
    }
}

@Composable
private fun FunctionSim() {
    var a by remember { mutableFloatStateOf(1f) }
    var b by remember { mutableFloatStateOf(0f) }
    var c by remember { mutableFloatStateOf(0f) }
    val curve = AtelierTheme.colors.primary
    val axis = AtelierTheme.colors.outline
    val accent = AtelierTheme.colors.secondary
    SimCard {
        Text("y = a·x² + b·x + c", style = AtelierTheme.text.titleMedium, fontFamily = FontFamily.Serif)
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
            Text("顶点 (%.2f, %.2f) · 对称轴 x = %.2f".format(hx, hy, hx), style = AtelierTheme.text.bodyMedium)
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
    val curve = AtelierTheme.colors.primary
    val axis = AtelierTheme.colors.outline
    val accent = AtelierTheme.colors.secondary
    val g = 9.8f
    val rad = angle * PI.toFloat() / 180f
    val range = speed * speed * sin(2 * rad) / g
    val maxHeight = (speed * sin(rad)).pow(2) / (2 * g)
    SimCard {
        Text("抛体运动（g = 9.8 m/s²）", style = AtelierTheme.text.titleMedium)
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
        Text("射程 %.1f 米 · 最高点 %.1f 米".format(range, maxHeight), style = AtelierTheme.text.bodyMedium)
        ParamSlider("初速度", speed, 5f..40f, "%.0f") { speed = it }
        ParamSlider("角度°", angle, 10f..80f, "%.0f") { angle = it }
    }
}

@Composable
private fun ProbabilitySim() {
    var n by remember { mutableFloatStateOf(10f) }
    var p by remember { mutableFloatStateOf(0.5f) }
    val bar = AtelierTheme.colors.primary
    val axis = AtelierTheme.colors.outline
    val trials = n.toInt().coerceIn(2, 30)
    fun binom(nn: Int, kk: Int): Double {
        var result = 1.0
        for (i in 1..kk) result = result * (nn - kk + i) / i
        return result
    }
    val probs = (0..trials).map { k -> binom(trials, k) * p.toDouble().pow(k) * (1 - p).toDouble().pow(trials - k) }
    val maxProb = probs.maxOrNull() ?: 1.0
    SimCard {
        Text("二项分布 B(n, p)：成功次数的概率", style = AtelierTheme.text.titleMedium)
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
            style = AtelierTheme.text.bodyMedium,
        )
        ParamSlider("次数 n", n, 2f..30f, "%.0f") { n = it }
        ParamSlider("概率 p", p, 0.05f..0.95f, "%.2f") { p = it }
    }
}

@Composable
private fun PendulumSim() {
    var length by remember { mutableFloatStateOf(1.0f) }
    var angle by remember { mutableFloatStateOf(30f) }
    val line = AtelierTheme.colors.primary
    val accent = AtelierTheme.colors.secondary
    val period = 2 * PI * sqrt(length / 9.8f)
    SimCard {
        Text("单摆：周期只与摆长有关", style = AtelierTheme.text.titleMedium)
        Canvas(Modifier.fillMaxWidth().height(220.dp)) {
            val pivot = Offset(size.width / 2, 24f)
            val lenPx = size.height * 0.72f * (0.5f + length / 4f)
            val rad = angle * PI.toFloat() / 180f
            val bob = Offset(pivot.x + lenPx * sin(rad), pivot.y + lenPx * cos(rad))
            drawLine(line, pivot, bob, 4f)
            drawCircle(accent, 20f, bob)
            drawCircle(line, 7f, pivot)
        }
        Text("周期 T = 2π√(L/g) ≈ %.2f 秒".format(period), style = AtelierTheme.text.bodyMedium)
        ParamSlider("摆长 m", length, 0.3f..2.5f, "%.1f") { length = it }
        ParamSlider("摆角°", angle, -60f..60f, "%.0f") { angle = it }
    }
}

@Composable
fun MindmapScene(scene: Scene) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (scene.body.isNotBlank()) Text(scene.body, style = AtelierTheme.text.bodyLarge)
        val nodes = scene.mindNodes.ifEmpty { listOf(scene.title) }
        val center = nodes.first()
        val branches = nodes.drop(1)
        val lineColor = AtelierTheme.colors.primary
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(320.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(AtelierTheme.colors.surfaceVariant.copy(alpha = 0.5f)),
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
                    .background(AtelierTheme.colors.primary),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    center, color = AtelierTheme.colors.onPrimary,
                    style = AtelierTheme.text.labelLarge,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
            branches.forEachIndexed { i, node ->
                val (fx, fy) = positions[i]
                Box(
                    Modifier.offset(x = widthDp * fx - 46.dp, y = heightDp * fy - 22.dp)
                        .size(width = 92.dp, height = 44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AtelierTheme.colors.surface),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        node, style = AtelierTheme.text.bodySmall,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun CodeScene(scene: Scene, highlightLine: Int = -1) {
    val tokens = cognaraTokens()
    var output by remember(scene.id) { mutableStateOf<String?>(null) }
    var running by remember(scene.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (scene.body.isNotBlank()) Text(scene.body, style = AtelierTheme.text.bodyLarge)
        // Code card fills the stage width and keeps a tall minimum so
        // short snippets do not leave the page mostly blank.
        Card(
            colors = CardDefaults.cardColors(containerColor = tokens.card),
            shape = RoundedCornerShape(16.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth().flatCardBorder(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CognaraIcon("code", size = 20.dp, tint = AtelierTheme.colors.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        scene.codeLanguage,
                        style = AtelierTheme.text.labelLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "${scene.code.lines().size} 行",
                        style = AtelierTheme.text.bodySmall,
                        color = AtelierTheme.colors.onSurfaceVariant,
                    )
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(tokens.divider))
                Column(
                    Modifier.fillMaxWidth().heightIn(min = 200.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(tokens.chatBackground)
                        .padding(12.dp)
                        .horizontalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (scene.code.isBlank()) {
                        Text(
                            "这一页还没有代码。",
                            style = AtelierTheme.text.bodyMedium,
                            color = AtelierTheme.colors.onSurfaceVariant,
                        )
                    }
                    scene.code.lines().forEachIndexed { lineIndex, line ->
                        val active = lineIndex == highlightLine
                        Row(
                            Modifier.clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (active) {
                                        AtelierTheme.colors.tertiaryContainer
                                    } else {
                                        Color.Transparent
                                    },
                                )
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                "${lineIndex + 1}",
                                fontFamily = FontFamily.Monospace,
                                style = AtelierTheme.text.bodySmall,
                                color = AtelierTheme.colors.onSurfaceVariant,
                                modifier = Modifier.width(32.dp),
                            )
                            Text(
                                line.ifEmpty { " " },
                                fontFamily = FontFamily.Monospace,
                                style = AtelierTheme.text.bodyMedium,
                                color = if (active) {
                                    AtelierTheme.colors.onTertiaryContainer
                                } else {
                                    AtelierTheme.colors.onSurface
                                },
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        }
        Button(
            onClick = {
                running = true
                scope.launch {
                    output = withContext(Dispatchers.Default) {
                        runCatching { CodeRunner.run(scene.code) }
                            .getOrElse { "运行失败：${it.message ?: "未知错误"}" }
                    }
                    running = false
                }
            },
            enabled = !running && scene.code.isNotBlank(),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            if (running) {
                CircularProgressIndicator(
                    Modifier.size(20.dp),
                    color = AtelierTheme.colors.onPrimary,
                )
                Spacer(Modifier.width(8.dp))
            } else {
                CognaraIcon("play", size = 20.dp, tint = AtelierTheme.colors.onPrimary)
                Spacer(Modifier.width(8.dp))
            }
            Text(if (running) "运行中…" else "运行代码")
        }
        // Output area is always present: a designed empty state before
        // the first run instead of blank page space.
        val result = output
        if (result == null) {
            Column(
                Modifier.fillMaxWidth().heightIn(min = 112.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(tokens.chatBackground)
                    .border(1.dp, tokens.divider, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CognaraIcon(
                    "play",
                    size = 28.dp,
                    tint = AtelierTheme.colors.onSurfaceVariant,
                )
                Text(
                    "还没有运行结果",
                    style = AtelierTheme.text.titleSmall,
                    color = AtelierTheme.colors.onSurfaceVariant,
                )
                Text(
                    "点上方「运行代码」，输出会显示在这里。",
                    style = AtelierTheme.text.bodySmall,
                    color = AtelierTheme.colors.onSurfaceVariant,
                )
            }
        } else {
            Card(
                colors = CardDefaults.cardColors(containerColor = tokens.bubbleIn),
                shape = RoundedCornerShape(16.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier.fillMaxWidth().flatCardBorder(),
            ) {
                Column(
                    Modifier.fillMaxWidth().heightIn(min = 112.dp).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CognaraIcon("code", size = 20.dp, tint = tokens.nameAccent)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "运行输出",
                            style = AtelierTheme.text.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = tokens.nameAccent,
                        )
                    }
                    Text(
                        result.ifBlank { "（没有输出）" },
                        fontFamily = FontFamily.Monospace,
                        style = AtelierTheme.text.bodyMedium,
                        color = tokens.onBubbleIn,
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    )
                }
            }
        }
        if (scene.bullets.isNotEmpty()) {
            Text("讲解要点", style = AtelierTheme.text.titleMedium)
            scene.bullets.forEach { bullet ->
                Row(verticalAlignment = Alignment.Top) {
                    CognaraIcon("check", size = 20.dp, tint = AtelierTheme.colors.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(bullet, style = AtelierTheme.text.bodyMedium, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun PblScene(scene: Scene, onToggleMilestone: (Int) -> Unit) {
    val stages = listOf("讨论", "计划", "动手", "复盘")
    val stageHints = listOf(
        "先和同学讨论：这个问题要解决什么？有哪些想法？",
        "把想法拆成里程碑，排好顺序和分工。",
        "按里程碑动手推进，遇到问题随时举手问老师。",
        "对照目标复盘：做成了什么？下次怎么改进？",
    )
    var stage by remember(scene.id) { mutableStateOf(scene.pblStage.coerceIn(0, 3)) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            stages.forEachIndexed { index, label ->
                FilterChip(
                    selected = stage == index,
                    onClick = { stage = index },
                    label = { Text("${index + 1}. $label") },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                )
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = AtelierTheme.colors.tertiaryContainer)) {
            Text(
                stageHints[stage],
                modifier = Modifier.padding(14.dp),
                style = AtelierTheme.text.bodyMedium,
                color = AtelierTheme.colors.onTertiaryContainer,
            )
        }
        if (scene.body.isNotBlank()) Text(scene.body, style = AtelierTheme.text.bodyLarge)
        val doneCount = scene.milestones.count { it.done }
        Text(
            "里程碑进度 $doneCount / ${scene.milestones.size}",
            style = AtelierTheme.text.titleMedium,
            color = AtelierTheme.colors.primary,
        )
        scene.milestones.forEachIndexed { index, milestone ->
            Card(colors = CardDefaults.cardColors(containerColor = AtelierTheme.colors.surface)) {
                Row(
                    Modifier.fillMaxWidth().clickable { onToggleMilestone(index) }.padding(14.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Checkbox(checked = milestone.done, onCheckedChange = { onToggleMilestone(index) })
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            milestone.title,
                            style = AtelierTheme.text.titleMedium,
                            color = if (milestone.done) AtelierTheme.colors.onSurfaceVariant
                            else AtelierTheme.colors.onSurface,
                        )
                        if (milestone.detail.isNotBlank()) {
                            Text(milestone.detail, style = AtelierTheme.text.bodyMedium)
                        }
                    }
                    if (milestone.done) {
                        CognaraIcon("check", size = 22.dp, tint = AtelierTheme.colors.primary)
                    }
                }
            }
        }
    }
}

/** Wave sim: y = A·sin(kx − ωt) shape from amplitude / wavelength sliders. */
@Composable
private fun WaveSim() {
    var amplitude by remember { mutableFloatStateOf(1f) }
    var wavelength by remember { mutableFloatStateOf(2f) }
    val curve = AtelierTheme.colors.primary
    val axis = AtelierTheme.colors.outline
    val accent = AtelierTheme.colors.secondary
    SimCard {
        Text("波形：振幅决定高低，波长决定疏密", style = AtelierTheme.text.titleMedium)
        Canvas(Modifier.fillMaxWidth().height(220.dp)) {
            drawLine(axis, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2f)
            val path = Path()
            var x = 0f
            while (x <= size.width) {
                val phase = 2 * PI.toFloat() * (x / size.width) * (4f / wavelength)
                val y = size.height / 2 - sin(phase) * amplitude * size.height * 0.36f
                if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                x += 4f
            }
            drawPath(path, curve, style = Stroke(width = 5f))
            drawCircle(accent, 9f, Offset(size.width * 0.125f, size.height / 2 - amplitude * size.height * 0.36f))
        }
        Text(
            "振幅 A = %.1f · 波长 λ = %.1f（相对单位）".format(amplitude, wavelength),
            style = AtelierTheme.text.bodyMedium,
        )
        ParamSlider("振幅 A", amplitude, 0.2f..1.6f, "%.1f") { amplitude = it }
        ParamSlider("波长 λ", wavelength, 0.8f..4f, "%.1f") { wavelength = it }
    }
}

/** Circuit sim: Ohm's law I = U / R with a bulb that brightens with current. */
@Composable
private fun CircuitSim() {
    var voltage by remember { mutableFloatStateOf(6f) }
    var resistance by remember { mutableFloatStateOf(10f) }
    val wire = AtelierTheme.colors.primary
    val accent = AtelierTheme.colors.secondary
    val current = voltage / resistance
    val power = voltage * current
    SimCard {
        Text("欧姆定律：I = U / R", style = AtelierTheme.text.titleMedium)
        Canvas(Modifier.fillMaxWidth().height(200.dp)) {
            val left = size.width * 0.14f
            val right = size.width * 0.86f
            val top = size.height * 0.22f
            val bottom = size.height * 0.82f
            // rectangular loop
            drawLine(wire, Offset(left, top), Offset(right, top), 5f)
            drawLine(wire, Offset(right, top), Offset(right, bottom), 5f)
            drawLine(wire, Offset(right, bottom), Offset(left, bottom), 5f)
            drawLine(wire, Offset(left, bottom), Offset(left, top), 5f)
            // battery on the left side
            drawLine(accent, Offset(left - 26f, size.height * 0.44f), Offset(left + 26f, size.height * 0.44f), 8f)
            drawLine(accent, Offset(left - 14f, size.height * 0.58f), Offset(left + 14f, size.height * 0.58f), 8f)
            // resistor zigzag on top
            val zig = Path()
            val startX = size.width * 0.34f
            val step = size.width * 0.05f
            zig.moveTo(startX, top)
            for (i in 1..6) {
                zig.lineTo(startX + step * i, top + if (i % 2 == 1) -26f else 26f)
            }
            zig.lineTo(startX + step * 7, top)
            drawPath(zig, accent, style = Stroke(width = 5f))
            // bulb on the right, brightness follows current
            val bulbCenter = Offset(right, size.height * 0.52f)
            val glow = (current / 2f).coerceIn(0.08f, 1f)
            drawCircle(accent.copy(alpha = 0.25f * glow), 58f * glow + 18f, bulbCenter)
            drawCircle(accent.copy(alpha = 0.35f + 0.65f * glow), 30f, bulbCenter)
            drawCircle(wire, 30f, bulbCenter, style = Stroke(width = 4f))
        }
        Text(
            "电流 I = %.2f A · 功率 P = U·I = %.1f W".format(current, power),
            style = AtelierTheme.text.bodyMedium,
        )
        ParamSlider("电压 U/V", voltage, 1f..24f, "%.0f") { voltage = it }
        ParamSlider("电阻 R/Ω", resistance, 2f..50f, "%.0f") { resistance = it }
    }
}

/** Energy sim: gravitational potential vs kinetic on a falling ball. */
@Composable
private fun EnergySim() {
    var height by remember { mutableFloatStateOf(10f) }
    var mass by remember { mutableFloatStateOf(2f) }
    val barPotential = AtelierTheme.colors.tertiary
    val barKinetic = AtelierTheme.colors.secondary
    val axis = AtelierTheme.colors.outline
    val potential = mass * 9.8f * height
    val speed = sqrt(2 * 9.8f * height)
    SimCard {
        Text("重力势能与动能：Ep = mgh，落地速度 v = √(2gh)", style = AtelierTheme.text.titleMedium)
        Canvas(Modifier.fillMaxWidth().height(210.dp)) {
            drawLine(axis, Offset(0f, size.height - 6f), Offset(size.width, size.height - 6f), 3f)
            val maxEnergy = 5f * 9.8f * 20f
            val epHeight = (potential / maxEnergy) * (size.height - 40f)
            // potential bar (full at top) and kinetic bar (full at ground)
            drawRect(
                barPotential,
                topLeft = Offset(size.width * 0.22f, size.height - 6f - epHeight),
                size = androidx.compose.ui.geometry.Size(size.width * 0.16f, epHeight),
            )
            drawRect(
                barKinetic,
                topLeft = Offset(size.width * 0.56f, size.height - 6f - epHeight),
                size = androidx.compose.ui.geometry.Size(size.width * 0.16f, epHeight),
            )
            // falling ball position mirrors height
            val ballY = size.height - 30f - (height / 20f) * (size.height - 70f)
            drawCircle(barKinetic, 16f, Offset(size.width * 0.86f, ballY))
        }
        Row {
            Text("势能 Ep", modifier = Modifier.weight(1f), style = AtelierTheme.text.bodySmall)
            Text("落地动能 Ek", modifier = Modifier.weight(1f), style = AtelierTheme.text.bodySmall)
        }
        Text(
            "Ep = Ek = %.0f J · 落地速度约 %.1f m/s（与质量无关）".format(potential, speed),
            style = AtelierTheme.text.bodyMedium,
        )
        ParamSlider("高度 h/m", height, 1f..20f, "%.0f") { height = it }
        ParamSlider("质量 m/kg", mass, 0.5f..5f, "%.1f") { mass = it }
    }
}

/**
 * Matching game scene: tap a left card, then its right partner.
 * Pairs come from scene.gamePairs ("左=右"); falls back to bullets split
 * on "：" / ":" when the generator did not emit explicit pairs.
 */
@Composable
fun GameScene(scene: Scene, onSubmit: (Int, Int) -> Unit = { _, _ -> }) {
    val pairs = remember(scene.id, scene.gamePairs, scene.bullets) {
        val fromPairs = scene.gamePairs.mapNotNull { line ->
            val parts = line.split("=", limit = 2)
            if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                parts[0].trim() to parts[1].trim()
            } else {
                null
            }
        }
        val fallback = scene.bullets.mapNotNull { line ->
            val parts = line.split("：", ":", limit = 2)
            if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                parts[0].trim() to parts[1].trim()
            } else {
                null
            }
        }
        (fromPairs.ifEmpty { fallback }).take(8)
    }
    // Pairing progress is saveable as a set: order, matched pairs,
    // mistakes and the reported flag survive rotation together, so a
    // half-finished game neither reshuffles nor double-reports.
    var rightOrder: List<Int> by rememberSaveable(
        scene.id,
        saver = Saver<List<Int>, String>(
            save = { list: List<Int> -> list.joinToString(",") },
            restore = { saved: String ->
                if (saved.isEmpty()) emptyList()
                else saved.split(",").mapNotNull { it.toIntOrNull() }
            },
        ),
    ) { mutableStateOf<List<Int>>(pairs.indices.shuffled()) }
    var selectedLeft by rememberSaveable(scene.id) { mutableStateOf<Int?>(null) }
    var matched: Set<Int> by rememberSaveable(
        scene.id,
        saver = Saver<Set<Int>, String>(
            save = { set: Set<Int> -> set.joinToString(",") },
            restore = { saved: String ->
                if (saved.isEmpty()) emptySet()
                else saved.split(",").mapNotNull { it.toIntOrNull() }.toSet()
            },
        ),
    ) { mutableStateOf<Set<Int>>(emptySet()) }
    var mistakes by rememberSaveable(scene.id) { mutableIntStateOf(0) }
    var wrongRight by rememberSaveable(scene.id) { mutableStateOf<Int?>(null) }
    var reported by rememberSaveable(scene.id) { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (scene.body.isNotBlank()) Text(scene.body, style = AtelierTheme.text.bodyLarge)
        if (pairs.isEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = AtelierTheme.colors.surfaceVariant)) {
                Text(
                    "这个游戏场景还没有配对数据。可以点右上角编辑场景，或重新生成本课。",
                    modifier = Modifier.padding(16.dp),
                    style = AtelierTheme.text.bodyMedium,
                )
            }
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            CognaraIcon("game", size = 20.dp, tint = AtelierTheme.colors.primary)
            Spacer(Modifier.width(8.dp))
            Text(
                "点选配对：先点左边，再点右边的搭档",
                style = AtelierTheme.text.titleMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${matched.size} / ${pairs.size}",
                style = AtelierTheme.text.titleMedium,
                color = AtelierTheme.colors.primary,
            )
        }
        LinearProgressCompat(matched.size.toFloat() / pairs.size)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                pairs.forEachIndexed { index, pair ->
                    val done = index in matched
                    GameCard(
                        text = pair.first,
                        state = when {
                            done -> 2
                            selectedLeft == index -> 1
                            else -> 0
                        },
                        onClick = { if (!done) selectedLeft = index },
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Guard against a scene edit changing the pair count
                // under a restored order.
                val safeRightOrder = if (
                    rightOrder.size == pairs.size &&
                    rightOrder.all { it in pairs.indices }
                ) {
                    rightOrder
                } else {
                    pairs.indices.toList()
                }
                safeRightOrder.forEach { pairIndex ->
                    val done = pairIndex in matched
                    GameCard(
                        text = pairs[pairIndex].second,
                        state = when {
                            done -> 2
                            wrongRight == pairIndex -> 3
                            else -> 0
                        },
                        onClick = {
                            val left = selectedLeft
                            if (!done && left != null) {
                                if (left == pairIndex) {
                                    matched = matched + pairIndex
                                    selectedLeft = null
                                    wrongRight = null
                                    if (matched.size == pairs.size && !reported) {
                                        reported = true
                                        val score = (pairs.size - mistakes).coerceAtLeast(0)
                                        onSubmit(score, pairs.size)
                                    }
                                } else {
                                    mistakes++
                                    wrongRight = pairIndex
                                }
                            }
                        },
                    )
                }
            }
        }
        if (matched.size == pairs.size) {
            Card(colors = CardDefaults.cardColors(containerColor = AtelierTheme.colors.secondaryContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "全部配对成功！失误 $mistakes 次，得分 ${(pairs.size - mistakes).coerceAtLeast(0)} / ${pairs.size}，已记入复习记录。",
                        style = AtelierTheme.text.titleMedium,
                        color = AtelierTheme.colors.onSecondaryContainer,
                    )
                    OutlinedButton(onClick = {
                        matched = emptySet()
                        selectedLeft = null
                        mistakes = 0
                        wrongRight = null
                        reported = false
                    }) { Text("再玩一次") }
                }
            }
        } else if (mistakes > 0) {
            Text(
                "已失误 $mistakes 次，继续加油",
                style = AtelierTheme.text.bodySmall,
                color = AtelierTheme.colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LinearProgressCompat(fraction: Float) {
    Box(
        Modifier.fillMaxWidth().height(8.dp)
            .clip(RoundedCornerShape(50))
            .background(AtelierTheme.colors.surfaceVariant),
    ) {
        Box(
            Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(8.dp)
                .clip(RoundedCornerShape(50))
                .background(AtelierTheme.colors.primary),
        )
    }
}

/** state: 0 idle, 1 selected, 2 matched, 3 wrong flash */
@Composable
private fun GameCard(text: String, state: Int, onClick: () -> Unit) {
    val container = when (state) {
        1 -> AtelierTheme.colors.primaryContainer
        2 -> AtelierTheme.colors.primary.copy(alpha = 0.18f)
        3 -> AtelierTheme.colors.error.copy(alpha = 0.16f)
        else -> AtelierTheme.colors.surface
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = container),
        modifier = Modifier.fillMaxWidth()
            .semantics {
                contentDescription = text + when (state) {
                    1 -> "，已选中"
                    2 -> "，已配对"
                    3 -> "，配对错误"
                    else -> ""
                }
                role = Role.Button
                selected = state == 1 || state == 2
            }
            .clickable { onClick() },
    ) {
        Row(
            Modifier.heightIn(min = 48.dp)
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, style = AtelierTheme.text.bodyLarge, modifier = Modifier.weight(1f))
            if (state == 2) {
                CognaraIcon("check", size = 18.dp, tint = AtelierTheme.colors.primary)
            } else if (state == 3) {
                CognaraIcon("close", size = 18.dp, tint = AtelierTheme.colors.error)
            }
        }
    }
}

/**
 * Canvas software-3D simulation (cube3d / molecule3d / terrain3d):
 * perspective projection + painter's-algorithm face sorting + lambert
 * shading from [Projection3D]. Drag to orbit, pinch or slider to zoom,
 * optional auto-rotate. Flat shaded faces, theme colours only.
 */
@Composable
fun Scene3DSim(simKind: String) {
    val kind = SimKinds.normalize(simKind).ifBlank { "cube3d" }
    var yaw by remember(kind) { mutableFloatStateOf(0.65f) }
    var pitch by remember(kind) { mutableFloatStateOf(0.42f) }
    var zoom by remember(kind) { mutableFloatStateOf(1f) }
    var autoRotate by remember(kind) { mutableStateOf(true) }
    var solidIndex by remember(kind) { mutableStateOf(0) }

    LaunchedEffect(autoRotate, kind) {
        if (!autoRotate) return@LaunchedEffect
        var last = withFrameMillis { it }
        while (true) {
            val now = withFrameMillis { it }
            val dt = (now - last).coerceIn(0L, 64L)
            last = now
            yaw += dt * 0.00045f
        }
    }

    val palette = listOf(
        AtelierTheme.colors.primary,
        AtelierTheme.colors.secondary,
        AtelierTheme.colors.tertiary,
        AtelierTheme.colors.primaryContainer,
        AtelierTheme.colors.secondaryContainer,
        AtelierTheme.colors.tertiaryContainer,
    )
    val edge = AtelierTheme.colors.onSurface.copy(alpha = 0.35f)
    val bond = AtelierTheme.colors.outline
    val labelColor = AtelierTheme.colors.onSurface
    val surfaceColor = AtelierTheme.colors.surface

    val title = when (kind) {
        "molecule3d" -> if (solidIndex == 0) "分子结构：甲烷球棍模型（中心碳 + 四个氢）" else "分子结构：水分子 H₂O（弯曲形）"
        "terrain3d" -> "地形网格：高低起伏的山地表面"
        else -> if (solidIndex == 0) "旋转立方体：六个面的朝向与明暗" else "正八面体：八个三角面"
    }

    SimCard {
        Text(title, style = AtelierTheme.text.titleMedium)
        Text(
            "拖动旋转 · 双指捏合或滑杆缩放",
            style = AtelierTheme.text.bodySmall,
            color = AtelierTheme.colors.onSurfaceVariant,
        )
        Canvas(
            Modifier.fillMaxWidth().height(280.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(AtelierTheme.colors.surfaceVariant.copy(alpha = 0.45f))
                .pointerInput(kind) {
                    detectTransformGestures { _, pan, gestureZoom, _ ->
                        yaw += pan.x * 0.008f
                        pitch = (pitch + pan.y * 0.008f).coerceIn(-1.35f, 1.35f)
                        if (gestureZoom != 1f) {
                            zoom = (zoom * gestureZoom).coerceIn(0.45f, 2.4f)
                        }
                    }
                },
        ) {
            val centerX = size.width / 2f
            val centerY = size.height / 2f
            val scale = minOf(size.width, size.height) * 0.34f * zoom
            when (kind) {
                "molecule3d" -> {
                    val atoms = if (solidIndex == 0) {
                        Projection3D.moleculeAtoms()
                    } else {
                        Projection3D.waterAtoms()
                    }
                    val projected = atoms.map {
                        Projection3D.project(it.center, yaw, pitch, centerX, centerY, scale)
                    }
                    // bonds first (centre atom to the rest), then atoms far→near
                    for (i in 1 until atoms.size) {
                        drawLine(
                            bond,
                            Offset(projected[0].x, projected[0].y),
                            Offset(projected[i].x, projected[i].y),
                            strokeWidth = 10f * projected[i].scaleFactor,
                        )
                    }
                    atoms.indices
                        .sortedBy { projected[it].depth }
                        .forEach { i ->
                            val atom = atoms[i]
                            val point = projected[i]
                            val radius = atom.radius * scale * point.scaleFactor
                            val base = palette[atom.shadeSeed % palette.size]
                            val shade = Projection3D.lighting(
                                Projection3D.rotate(Vec3(0.3f, 0.5f, 1f), yaw * 0.2f, pitch * 0.2f),
                            )
                            drawCircle(
                                lerp(surfaceColor, base, 0.35f + 0.65f * shade),
                                radius,
                                Offset(point.x, point.y),
                            )
                            drawCircle(edge, radius, Offset(point.x, point.y), style = Stroke(2f))
                            // specular highlight for a sphere feel
                            drawCircle(
                                Color.White.copy(alpha = 0.45f),
                                radius * 0.28f,
                                Offset(point.x - radius * 0.32f, point.y - radius * 0.36f),
                            )
                            drawContext.canvas.nativeCanvas.drawText(
                                atom.element,
                                point.x,
                                point.y + radius * 0.34f,
                                android.graphics.Paint().apply {
                                    color = android.graphics.Color.rgb(
                                        (labelColor.red * 255).toInt(),
                                        (labelColor.green * 255).toInt(),
                                        (labelColor.blue * 255).toInt(),
                                    )
                                    textSize = radius * 0.95f
                                    textAlign = android.graphics.Paint.Align.CENTER
                                    isFakeBoldText = true
                                    isAntiAlias = true
                                },
                            )
                        }
                }
                else -> {
                    val (vertices, faces) = when {
                        kind == "terrain3d" -> Projection3D.terrainMesh(12)
                        solidIndex == 1 ->
                            Projection3D.octahedronVertices() to Projection3D.octahedronFaces()
                        else -> Projection3D.cubeVertices() to Projection3D.cubeFaces()
                    }
                    val projected = Projection3D.projectAll(
                        vertices, yaw, pitch, centerX, centerY, scale,
                    )
                    Projection3D.sortFacesByDepth(vertices, faces, yaw, pitch)
                        .forEach { face ->
                            val normal = Projection3D.faceNormal(vertices, face, yaw, pitch)
                            val shade = Projection3D.lighting(normal)
                            val base = palette[face.shadeSeed % palette.size]
                            val path = Path()
                            face.indices.forEachIndexed { i, vertexIndex ->
                                val point = projected[vertexIndex]
                                if (i == 0) path.moveTo(point.x, point.y)
                                else path.lineTo(point.x, point.y)
                            }
                            path.close()
                            drawPath(
                                path,
                                lerp(
                                    surfaceColor,
                                    base,
                                    0.30f + 0.70f * shade,
                                ),
                            )
                            drawPath(path, edge, style = Stroke(width = 1.6f))
                        }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("自动旋转", style = AtelierTheme.text.bodyMedium, modifier = Modifier.weight(1f))
            Switch(checked = autoRotate, onCheckedChange = { autoRotate = it })
        }
        ParamSlider("缩放", zoom, 0.45f..2.4f, "%.2f") { zoom = it }
        if (kind != "terrain3d") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val options = if (kind == "molecule3d") {
                    listOf("甲烷 CH₄", "水 H₂O")
                } else {
                    listOf("立方体", "正八面体")
                }
                options.forEachIndexed { index, label ->
                    FilterChip(
                        selected = solidIndex == index,
                        onClick = { solidIndex = index },
                        label = { Text(label) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    )
                }
            }
        }
        OutlinedButton(
            onClick = {
                yaw = 0.65f
                pitch = 0.42f
                zoom = 1f
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            CognaraIcon("refresh", size = 16.dp)
            Spacer(Modifier.width(8.dp))
            Text("重置视角")
        }
    }
}

/**
 * DSL simulation renderer: curves y=f(x), a particle/point set and marked
 * points from a [SimDslSpec], with one slider per declared variable.
 * Expressions are compiled once and re-evaluated on every slider move.
 */
@Composable
fun DslSim(spec: SimDslSpec) {
    val values = remember(spec) {
        mutableStateMapOf<String, Float>().apply {
            spec.variables.forEach { put(it.name, it.value.toFloat()) }
        }
    }
    val compiledCurves = remember(spec) {
        spec.curves.map { it to ExprEngine.compile(it.expr) }
    }
    val compiledPoints = remember(spec) {
        spec.points.map {
            Triple(it, ExprEngine.compile(it.xExpr), ExprEngine.compile(it.yExpr))
        }
    }
    val compiledParticles = remember(spec) {
        spec.particles?.let {
            Triple(it, ExprEngine.compile(it.xExpr), ExprEngine.compile(it.yExpr))
        }
    }
    val palette = listOf(
        AtelierTheme.colors.primary,
        AtelierTheme.colors.secondary,
        AtelierTheme.colors.tertiary,
        AtelierTheme.colors.error,
    )
    val axis = AtelierTheme.colors.outline
    val grid = AtelierTheme.colors.outline.copy(alpha = 0.22f)
    val vars: Map<String, Double> = values.mapValues { it.value.toDouble() }

    SimCard {
        Text(spec.title, style = AtelierTheme.text.titleMedium)
        if (spec.note.isNotBlank()) {
            Text(
                spec.note,
                style = AtelierTheme.text.bodyMedium,
                color = AtelierTheme.colors.onSurfaceVariant,
            )
        }
        Canvas(
            Modifier.fillMaxWidth().height(260.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(AtelierTheme.colors.surfaceVariant.copy(alpha = 0.45f)),
        ) {
            fun px(x: Double): Float =
                ((x - spec.xMin) / (spec.xMax - spec.xMin) * size.width).toFloat()
            fun py(y: Double): Float =
                (size.height - (y - spec.yMin) / (spec.yMax - spec.yMin) * size.height).toFloat()
            // grid + axes
            for (i in 1..3) {
                val gx = size.width * i / 4f
                val gy = size.height * i / 4f
                drawLine(grid, Offset(gx, 0f), Offset(gx, size.height), 1f)
                drawLine(grid, Offset(0f, gy), Offset(size.width, gy), 1f)
            }
            if (spec.yMin < 0.0 && spec.yMax > 0.0) {
                drawLine(axis, Offset(0f, py(0.0)), Offset(size.width, py(0.0)), 2f)
            }
            if (spec.xMin < 0.0 && spec.xMax > 0.0) {
                drawLine(axis, Offset(px(0.0), 0f), Offset(px(0.0), size.height), 2f)
            }
            // particles / point set under the curves
            compiledParticles?.let { (particles, xExpr, yExpr) ->
                if (xExpr != null && yExpr != null) {
                    val n = particles.count
                    for (i in 0 until n) {
                        val env = vars + mapOf(
                            "i" to i.toDouble(),
                            "n" to n.toDouble(),
                            "t" to if (n <= 1) 0.0 else i.toDouble() / (n - 1),
                        )
                        val x = xExpr.eval(env)
                        val y = yExpr.eval(env + ("x" to x))
                        if (x.isFinite() && y.isFinite() &&
                            x in spec.xMin..spec.xMax && y in spec.yMin..spec.yMax
                        ) {
                            drawCircle(
                                palette[1].copy(alpha = 0.75f),
                                5f,
                                Offset(px(x), py(y)),
                            )
                        }
                    }
                }
            }
            // curves
            compiledCurves.forEachIndexed { index, (_, compiled) ->
                if (compiled == null) return@forEachIndexed
                val path = Path()
                var started = false
                val samples = 180
                for (i in 0..samples) {
                    val x = spec.xMin + (spec.xMax - spec.xMin) * i / samples
                    val y = compiled.eval(vars + ("x" to x))
                    if (y.isFinite() && y in spec.yMin..spec.yMax) {
                        if (!started) {
                            path.moveTo(px(x), py(y))
                            started = true
                        } else {
                            path.lineTo(px(x), py(y))
                        }
                    } else {
                        started = false
                    }
                }
                drawPath(path, palette[index % palette.size], style = Stroke(width = 5f))
            }
            // marked points
            compiledPoints.forEach { (_, xExpr, yExpr) ->
                if (xExpr == null || yExpr == null) return@forEach
                val x = xExpr.eval(vars)
                val y = yExpr.eval(vars)
                if (x.isFinite() && y.isFinite() &&
                    x in spec.xMin..spec.xMax && y in spec.yMin..spec.yMax
                ) {
                    drawCircle(palette[3], 10f, Offset(px(x), py(y)))
                    drawCircle(Color.White, 4f, Offset(px(x), py(y)))
                }
            }
        }
        // legend + live point readouts
        compiledCurves.forEachIndexed { index, (curve, _) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(width = 18.dp, height = 4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(palette[index % palette.size]),
                )
                Spacer(Modifier.width(8.dp))
                Text(curve.label, style = AtelierTheme.text.bodyMedium)
            }
        }
        compiledPoints.forEach { (point, xExpr, yExpr) ->
            if (xExpr != null && yExpr != null) {
                val x = xExpr.eval(vars)
                val y = yExpr.eval(vars)
                if (x.isFinite() && y.isFinite()) {
                    Text(
                        (point.label.ifBlank { "标记点" }) +
                            " (%.2f, %.2f)".format(x, y),
                        style = AtelierTheme.text.bodyMedium,
                        color = AtelierTheme.colors.error,
                    )
                }
            }
        }
        spec.variables.forEach { variable ->
            ParamSlider(
                variable.label,
                values[variable.name] ?: variable.value.toFloat(),
                variable.min.toFloat()..variable.max.toFloat(),
                "%.2f",
            ) { values[variable.name] = it }
        }
        Text(
            "x ∈ [${trimNum(spec.xMin)}, ${trimNum(spec.xMax)}] · " +
                "y ∈ [${trimNum(spec.yMin)}, ${trimNum(spec.yMax)}]",
            style = AtelierTheme.text.bodySmall,
            color = AtelierTheme.colors.onSurfaceVariant,
        )
    }
}

private fun trimNum(v: Double): String =
    if (v == v.toLong().toDouble()) v.toLong().toString() else "%.2f".format(v)

/* ---------------- v0.4 action cards (zoom / annotate / poll / timer) ---- */

/**
 * Magnifier card for a zoom action: shows the focused bullet enlarged.
 * [focusText] is the bullet text the caller resolved (by index or match);
 * when blank the card falls back to naming the target position.
 */
@Composable
fun ActionZoomCard(action: ClassroomAction.Zoom, focusText: String = "") {
    Card(colors = CardDefaults.cardColors(containerColor = AtelierTheme.colors.secondaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CognaraIcon("search", size = 18.dp, tint = AtelierTheme.colors.onSecondaryContainer)
                Spacer(Modifier.width(8.dp))
                Text(
                    "放大看这里 · %.1f×".format(action.scale),
                    style = AtelierTheme.text.labelLarge,
                    color = AtelierTheme.colors.onSecondaryContainer,
                )
            }
            Text(
                focusText.ifBlank { action.text }
                    .ifBlank {
                        if (action.bulletIndex >= 0) "要点 ${action.bulletIndex + 1}"
                        else "舞台这个位置"
                    },
                style = AtelierTheme.text.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = AtelierTheme.colors.onSecondaryContainer,
            )
        }
    }
}

/**
 * Handwritten annotation card: the stroke (wave / check / star / bracket)
 * draws itself over ~0.9s beside the note text.
 */
@Composable
fun ActionAnnotateCard(action: ClassroomAction.Annotate) {
    var progress by remember(action) { mutableFloatStateOf(0f) }
    LaunchedEffect(action) {
        progress = 0f
        var last = withFrameMillis { it }
        while (progress < 1f) {
            val now = withFrameMillis { it }
            progress = (progress + (now - last) / 900f).coerceAtMost(1f)
            last = now
        }
    }
    val stroke = AtelierTheme.colors.error
    Card(colors = CardDefaults.cardColors(containerColor = AtelierTheme.colors.surface)) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CognaraIcon("edit", size = 18.dp, tint = stroke)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (action.text.isNotBlank()) {
                    Text(
                        action.text,
                        style = AtelierTheme.text.titleMedium,
                        color = stroke,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Canvas(Modifier.fillMaxWidth().height(18.dp)) {
                    val width = size.width * progress
                    if (width <= 0f) return@Canvas
                    val path = Path()
                    when (action.style) {
                        "check" -> {
                            val midX = size.width * 0.35f
                            path.moveTo(4f, size.height * 0.55f)
                            if (progress < 0.4f) {
                                path.lineTo(
                                    4f + (midX - 4f) * (progress / 0.4f),
                                    size.height * (0.55f + 0.35f * (progress / 0.4f)),
                                )
                            } else {
                                path.lineTo(midX, size.height * 0.9f)
                                val t = (progress - 0.4f) / 0.6f
                                path.lineTo(
                                    midX + (size.width * 0.9f - midX) * t,
                                    size.height * (0.9f - 0.8f * t),
                                )
                            }
                        }
                        "star" -> {
                            val cx = 16f
                            val cy = size.height / 2
                            val r = size.height * 0.48f
                            for (i in 0..5) {
                                val angle = -PI / 2 + i * 4 * PI / 5
                                val x = cx + (r * cos(angle)).toFloat()
                                val y = cy + (r * sin(angle)).toFloat()
                                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                            }
                            path.moveTo(40f, cy)
                            path.lineTo(maxOf(40f, width), cy)
                        }
                        "bracket" -> {
                            path.moveTo(14f, 2f)
                            path.lineTo(4f, 2f)
                            path.lineTo(4f, size.height - 2f)
                            path.lineTo(14f, size.height - 2f)
                            path.moveTo(24f, size.height / 2)
                            path.lineTo(maxOf(24f, width), size.height / 2)
                        }
                        else -> {
                            // wave underline, hand-drawn feel
                            var x = 0f
                            while (x <= width) {
                                val y = size.height / 2 +
                                    sin(x / size.width * 6 * PI).toFloat() * size.height * 0.28f
                                if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                                x += 6f
                            }
                        }
                    }
                    drawPath(path, stroke, style = Stroke(width = 4f))
                }
                if (action.bulletIndex >= 0) {
                    Text(
                        "批注要点 ${action.bulletIndex + 1}",
                        style = AtelierTheme.text.bodySmall,
                        color = AtelierTheme.colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Instant vote card: tap an option, see your choice highlighted. */
@Composable
fun ActionPollCard(action: ClassroomAction.Poll) {
    var voted by rememberSaveable(action.question, action.options) {
        mutableStateOf<Int?>(null)
    }
    Card(colors = CardDefaults.cardColors(containerColor = AtelierTheme.colors.tertiaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CognaraIcon("hand", size = 18.dp, tint = AtelierTheme.colors.onTertiaryContainer)
                Spacer(Modifier.width(8.dp))
                Text(
                    "举手表决",
                    style = AtelierTheme.text.labelLarge,
                    color = AtelierTheme.colors.onTertiaryContainer,
                )
            }
            Text(
                action.question,
                style = AtelierTheme.text.titleMedium,
                color = AtelierTheme.colors.onTertiaryContainer,
            )
            action.options.forEachIndexed { index, option ->
                val chosen = voted == index
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (chosen) AtelierTheme.colors.primary
                            else AtelierTheme.colors.surface,
                        )
                        .heightIn(min = 48.dp)
                        .semantics {
                            contentDescription = "选项 ${'A' + index}：$option"
                            role = Role.RadioButton
                            selected = chosen
                        }
                        .clickable { voted = index }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${'A' + index}. $option",
                        style = AtelierTheme.text.bodyLarge,
                        color = if (chosen) AtelierTheme.colors.onPrimary
                        else AtelierTheme.colors.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (chosen) {
                        CognaraIcon("check", size = 18.dp, tint = AtelierTheme.colors.onPrimary)
                    }
                }
            }
            if (voted != null) {
                Text(
                    "你选了 ${'A' + (voted ?: 0)}，可以改选；想一想为什么选它。",
                    style = AtelierTheme.text.bodySmall,
                    color = AtelierTheme.colors.onTertiaryContainer,
                )
            }
        }
    }
}

/**
 * Thinking countdown card; auto-starts when the action executes so it stays
 * in sync with the classroom sequencer, with pause / reset. No sound.
 */
@Composable
fun ActionTimerCard(action: ClassroomAction.Timer) {
    var remaining by rememberSaveable(action.seconds, action.label) {
        mutableIntStateOf(action.seconds)
    }
    var running by rememberSaveable(action.seconds, action.label) {
        mutableStateOf(true)
    }
    LaunchedEffect(running, action) {
        while (running && remaining > 0) {
            kotlinx.coroutines.delay(1000L)
            if (running) remaining -= 1
        }
        if (remaining <= 0) running = false
    }
    val fraction = if (action.seconds > 0) {
        remaining.toFloat() / action.seconds.toFloat()
    } else {
        0f
    }
    Card(colors = CardDefaults.cardColors(containerColor = AtelierTheme.colors.primaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CognaraIcon("clock", size = 18.dp, tint = AtelierTheme.colors.onPrimaryContainer)
                Spacer(Modifier.width(8.dp))
                Text(
                    action.label,
                    style = AtelierTheme.text.labelLarge,
                    color = AtelierTheme.colors.onPrimaryContainer,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "%d:%02d".format(remaining / 60, remaining % 60),
                    style = AtelierTheme.text.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = AtelierTheme.colors.onPrimaryContainer,
                )
            }
            LinearProgressCompat(fraction)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        if (remaining <= 0) remaining = action.seconds
                        running = !running
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        when {
                            running -> "暂停"
                            remaining <= 0 -> "再来一次"
                            remaining < action.seconds -> "继续"
                            else -> "开始计时"
                        },
                    )
                }
                OutlinedButton(
                    onClick = {
                        running = false
                        remaining = action.seconds
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("重置") }
            }
            if (remaining <= 0) {
                Text(
                    "时间到，把你的想法说出来吧。",
                    style = AtelierTheme.text.bodyMedium,
                    color = AtelierTheme.colors.onPrimaryContainer,
                )
            }
        }
    }
}
