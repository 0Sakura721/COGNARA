package com.cognara.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.text.font.FontStyle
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

/**
 * 幻灯片版式按内容形状自动匹配，像真 PPT 一样一页一个版式：
 * 标题页、引用页、数据页、步骤页、双栏页、图文页、要点页。
 */
private enum class SlideLayout {
    TITLE, QUOTE, DATA_CARDS, STEPS, TWO_COLUMN, IMAGE_TEXT, STANDARD,
}

private val SlideStepPrefix = Regex(
    "^(第[一二三四五六七八九十\\d]+步|步骤\\s*\\d+|首先|其次|然后|接着|随后|最后|\\d+\\s*[.、)])\\s*[:：、，,]?\\s*",
)

private fun slideLayoutFor(scene: Scene): SlideLayout {
    val body = scene.body.trim()
    val bullets = scene.bullets.filter { it.isNotBlank() }
    val quoteLike = body.startsWith("“") || body.startsWith("「") ||
        body.startsWith("『") || (body.contains("——") && bullets.size <= 1)
    if (quoteLike && body.isNotBlank()) return SlideLayout.QUOTE
    val dataLike = bullets.count { bullet ->
        bullet.length <= 26 && Regex("\\d+(\\.\\d+)?\\s*(%|％|倍|亿|万|个|次|年|秒|米|kg|g|℃)?")
            .containsMatchIn(bullet)
    }
    if (bullets.size >= 2 && dataLike >= 2 && dataLike >= bullets.size - 1) {
        return SlideLayout.DATA_CARDS
    }
    val stepLike = bullets.count { SlideStepPrefix.containsMatchIn(it.trim()) }
    val stepTopic = listOf(scene.title, body).any {
        it.contains("步骤") || it.contains("流程") || it.contains("做法")
    }
    if (bullets.size >= 3 && (stepLike >= bullets.size - 1 || (stepTopic && stepLike >= 1))) {
        return SlideLayout.STEPS
    }
    if (bullets.isEmpty() && scene.formula.isBlank() && body.length <= 90) {
        return SlideLayout.TITLE
    }
    if (bullets.size == 1 && body.isBlank() && scene.formula.isBlank()) {
        return SlideLayout.TITLE
    }
    val compareLike = (listOf(scene.title, body) + bullets).any {
        it.contains("对比") || it.contains("区别") || it.contains("异同") ||
            it.contains("优缺点") || it.contains("相同") || it.contains("不同")
    }
    if (bullets.size >= 4 && compareLike) return SlideLayout.TWO_COLUMN
    val hasChart = (scene.whiteboard + scene.actions).any { it.trim().startsWith("chart:") }
    if (bullets.size >= 2 && hasChart) return SlideLayout.IMAGE_TEXT
    if (bullets.size in 2..4 && body.length >= 110) return SlideLayout.IMAGE_TEXT
    if (bullets.size >= 3 && scene.formula.isNotBlank() && body.length >= 40) {
        return SlideLayout.IMAGE_TEXT
    }
    if (bullets.size >= 4 && bullets.all { it.length <= 44 }) {
        return SlideLayout.TWO_COLUMN
    }
    return SlideLayout.STANDARD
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
    val layout = remember(scene.id, scene.body, scene.bullets, scene.formula, scene.whiteboard) {
        slideLayoutFor(scene)
    }
    when (layout) {
        SlideLayout.TITLE -> SlideTitlePage(scene)
        SlideLayout.QUOTE -> SlideQuotePage(scene)
        else -> PptStage(
            title = scene.title.ifBlank { "幻灯片" },
            kicker = when (layout) {
                SlideLayout.DATA_CARDS -> "幻灯片 · 数据"
                SlideLayout.STEPS -> "幻灯片 · 步骤"
                SlideLayout.TWO_COLUMN -> "幻灯片 · 双栏"
                SlideLayout.IMAGE_TEXT -> "幻灯片 · 图文"
                else -> "幻灯片 · 要点"
            },
            footerRight = "幻灯片",
        ) { scale, p ->
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (layout) {
                    SlideLayout.DATA_CARDS -> {
                        if (scene.body.isNotBlank()) PptLead(scene.body, p, scale)
                        SlideDataCards(scene, spotlightIndex, spotlightEnabled, scale, p)
                    }
                    SlideLayout.STEPS -> {
                        if (scene.body.isNotBlank()) PptLead(scene.body, p, scale)
                        SlideSteps(scene, spotlightIndex, spotlightEnabled, scale, p)
                    }
                    SlideLayout.TWO_COLUMN -> {
                        if (scene.body.isNotBlank()) PptLead(scene.body, p, scale)
                        SlideTwoColumns(
                            scene, spotlightIndex, spotlightEnabled,
                            highlightIndices, underlineIndices, circleIndices, scale, p,
                        )
                    }
                    SlideLayout.IMAGE_TEXT -> SlideImageText(
                        scene, spotlightIndex, spotlightEnabled,
                        highlightIndices, underlineIndices, circleIndices, scale, p,
                    )
                    else -> {
                        if (scene.body.isNotBlank()) PptLead(scene.body, p, scale)
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            scene.bullets.forEachIndexed { index, bullet ->
                                StageEnter(
                                    key = scene.id to index,
                                    staggerMillis = minOf(index * 55, 275),
                                ) {
                                    PptBulletRow(
                                        bullet = bullet,
                                        index = index,
                                        p = p,
                                        scale = scale,
                                        spotlighted = spotlightEnabled && index == spotlightIndex,
                                        dimmed = spotlightEnabled && spotlightIndex >= 0 &&
                                            index != spotlightIndex,
                                        marked = index in highlightIndices,
                                        underlined = index in underlineIndices,
                                        circled = index in circleIndices,
                                        showDivider = index < scene.bullets.size - 1,
                                    )
                                }
                            }
                        }
                    }
                }
                if (scene.formula.isNotBlank()) {
                    StageEnter(key = scene.id to "formula", staggerMillis = 120) {
                        PptFormulaBand(scene.formula, p, scale)
                    }
                }
            }
        }
    }
}

/** 标题页：深蓝母版整页，大标题、导语与要点收成副标题区。 */
@Composable
private fun SlideTitlePage(scene: Scene) {
    PptStage(darkMaster = true, footerRight = "标题页") { scale, p ->
        Column(
            Modifier.fillMaxWidth().heightIn(min = 190.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CognaraBrandMark(size = 32.dp, onDark = true)
                Spacer(Modifier.width(11.dp))
                PptKicker("COGNARA 互动课堂", p)
            }
            Spacer(Modifier.height(10.dp))
            val statement = scene.body.ifBlank { scene.bullets.firstOrNull().orEmpty() }
            val headline = scene.title.ifBlank { statement }
            Text(
                headline,
                fontSize = (scale.titleSp + if (scale.wide) 11f else 6f).sp,
                lineHeight = (scale.titleSp + if (scale.wide) 19f else 13f).sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.4).sp,
                color = Color.White,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.width(60.dp).height(5.dp).clip(RoundedCornerShape(3.dp))
                        .background(
                            androidx.compose.ui.graphics.Brush.horizontalGradient(
                                listOf(CognaraBrand.blue, CognaraBrand.violet, CognaraBrand.star),
                            ),
                        ),
                )
                Spacer(Modifier.width(12.dp))
                Box(Modifier.width(110.dp).height(1.dp).background(Color.White.copy(alpha = 0.28f)))
            }
            if (statement.isNotBlank() && statement != headline) {
                Text(
                    statement,
                    fontSize = (scale.leadSp + 1f).sp,
                    lineHeight = (scale.leadSp * 1.65f).sp,
                    color = Color.White.copy(alpha = 0.86f),
                )
            }
            val rest = if (scene.body.isNotBlank()) scene.bullets else scene.bullets.drop(1)
            rest.take(3).forEach { bullet ->
                Row(verticalAlignment = Alignment.Top) {
                    Box(
                        Modifier.padding(top = 8.dp).size(7.dp).clip(RoundedCornerShape(2.dp))
                            .background(CognaraBrand.star),
                    )
                    Spacer(Modifier.width(11.dp))
                    Text(
                        bullet,
                        fontSize = scale.bodySp.sp,
                        lineHeight = (scale.bodySp * 1.55f).sp,
                        color = Color.White.copy(alpha = 0.92f),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (scene.formula.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                PptFormulaBand(scene.formula, p, scale)
            }
        }
    }
}

/** 引用页：左侧色块、大引号、衬线引文与出处，要点收在下方。 */
@Composable
private fun SlideQuotePage(scene: Scene) {
    val parts = scene.body.split("——", limit = 2)
    val quote = parts[0].trim().trim('“', '”', '「', '」', '『', '』')
    val attribution = parts.getOrNull(1)?.trim().orEmpty()
    PptStage(
        title = scene.title,
        kicker = "幻灯片 · 引言",
        footerRight = "幻灯片",
    ) { scale, p ->
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row {
                Box(
                    Modifier.width(8.dp).heightIn(min = 150.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(p.accent, p.accent2, p.warm),
                            ),
                        ),
                )
                Spacer(Modifier.width(20.dp))
                Column(
                    Modifier.weight(1f).padding(vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "“",
                        fontFamily = FontFamily.Serif,
                        fontSize = 48.sp,
                        lineHeight = 34.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = p.accent,
                    )
                    Text(
                        quote,
                        fontFamily = FontFamily.Serif,
                        fontStyle = FontStyle.Italic,
                        fontSize = (scale.titleSp + 1f).sp,
                        lineHeight = (scale.titleSp * 1.52f).sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.ink,
                    )
                    if (attribution.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.width(30.dp).height(3.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(p.warm),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                attribution,
                                fontSize = scale.bodySp.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.softInk,
                            )
                        }
                    }
                }
            }
            if (scene.bullets.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    scene.bullets.forEachIndexed { index, bullet ->
                        PptBulletRow(
                            bullet = bullet,
                            index = index,
                            p = p,
                            scale = scale,
                            showDivider = index < scene.bullets.size - 1,
                        )
                    }
                }
            }
            if (scene.formula.isNotBlank()) {
                PptFormulaBand(scene.formula, p, scale)
            }
        }
    }
}

/** 数据页：大数字数据块 + 百分比条，三个以上数值再配一张柱状图。 */
@Composable
private fun SlideDataCards(
    scene: Scene,
    spotlightIndex: Int,
    spotlightEnabled: Boolean,
    scale: PptScale,
    p: PptPalette,
) {
    val numberRegex = remember {
        Regex("\\d+(\\.\\d+)?\\s*(%|％|倍|亿|万|个|次|年|秒|米|kg|g|℃)?")
    }
    val stats = scene.bullets.mapIndexed { index, bullet ->
        val match = numberRegex.find(bullet)
        val number = match?.value?.trim().orEmpty().ifBlank { "${index + 1}" }
        val label = bullet.replace(number, "")
            .trim(' ', '：', ':', '，', ',', '、', '的')
            .ifBlank { bullet }
        val numeric = number.filter { it.isDigit() || it == '.' }.toFloatOrNull()
        Triple(SlideStat(number, label), numeric, number.contains('%') || number.contains('％'))
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (scale.wide && stats.size <= 4) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                stats.forEachIndexed { index, (stat, numeric, isPercent) ->
                    StageEnter(
                        key = scene.id to index,
                        staggerMillis = minOf(index * 70, 280),
                        modifier = Modifier.weight(1f),
                    ) {
                        PptStatBlock(
                            stat = stat,
                            p = p,
                            scale = scale,
                            barFraction = if (isPercent && numeric != null) {
                                (numeric / 100f).coerceIn(0f, 1f)
                            } else {
                                null
                            },
                            spotlighted = spotlightEnabled && index == spotlightIndex,
                            dimmed = spotlightEnabled && spotlightIndex >= 0 && index != spotlightIndex,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        } else {
            stats.chunked(2).forEachIndexed { rowIndex, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEachIndexed { colIndex, (stat, numeric, isPercent) ->
                        val index = rowIndex * 2 + colIndex
                        StageEnter(
                            key = scene.id to index,
                            staggerMillis = minOf(index * 70, 280),
                            modifier = Modifier.weight(1f),
                        ) {
                            PptStatBlock(
                                stat = stat,
                                p = p,
                                scale = scale,
                                barFraction = if (isPercent && numeric != null) {
                                    (numeric / 100f).coerceIn(0f, 1f)
                                } else {
                                    null
                                },
                                spotlighted = spotlightEnabled && index == spotlightIndex,
                                dimmed = spotlightEnabled && spotlightIndex >= 0 &&
                                    index != spotlightIndex,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        val chartValues = stats.mapNotNull { (_, numeric, _) -> numeric }
        if (chartValues.size >= 3) {
            StageEnter(key = scene.id to "chart", staggerMillis = 200) {
                PptPanel(p, Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PptPanelHeader("chart", "数据对比", p, trailing = "柱高按数值比例")
                        SlideBarChart(
                            values = chartValues,
                            labels = stats.map { it.first.label.take(6) },
                            p = p,
                        )
                    }
                }
            }
        }
    }
}

/** PPT 柱状图：基线、渐变柱、数值与类目标签。 */
@Composable
private fun SlideBarChart(values: List<Float>, labels: List<String>, p: PptPalette) {
    val maxValue = (values.maxOrNull() ?: 1f).coerceAtLeast(0.01f)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth().height(132.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            values.forEachIndexed { index, value ->
                val fraction by animateFloatAsState(
                    (value / maxValue).coerceIn(0.04f, 1f),
                    tween(720, easing = FastOutSlowInEasing),
                    label = "pptBar",
                )
                Column(
                    Modifier.weight(1f).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Text(
                        trimNum(value.toDouble()),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.accent,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(5.dp))
                    Box(
                        Modifier.fillMaxWidth(0.62f)
                            .fillMaxHeight(fraction * 0.82f)
                            .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                            .background(
                                androidx.compose.ui.graphics.Brush.verticalGradient(
                                    listOf(p.accent2, p.accent),
                                ),
                            ),
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.5.dp).background(p.hairline))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            labels.forEach { label ->
                Text(
                    label,
                    fontSize = 11.sp,
                    color = p.softInk,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** 步骤页：编号圆 + 连接线，宽屏横向流程、窄屏纵向时间线。 */
@Composable
private fun SlideSteps(
    scene: Scene,
    spotlightIndex: Int,
    spotlightEnabled: Boolean,
    scale: PptScale,
    p: PptPalette,
) {
    val steps = scene.bullets.map { bullet ->
        val cleaned = bullet.trim().replace(SlideStepPrefix, "").trim()
        val (head, body) = pptHeadSplit(cleaned)
        if (head != null) SlideStep(head, body) else SlideStep(cleaned)
    }
    if (scale.wide && steps.size <= 5) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            steps.forEachIndexed { index, step ->
                val spotlighted = spotlightEnabled && index == spotlightIndex
                val dimmed = spotlightEnabled && spotlightIndex >= 0 && index != spotlightIndex
                StageEnter(
                    key = scene.id to index,
                    staggerMillis = minOf(index * 70, 320),
                    modifier = Modifier.weight(1f),
                ) {
                    Column(
                        Modifier.fillMaxWidth()
                            .graphicsLayer { alpha = if (dimmed) 0.45f else 1f }
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (spotlighted) {
                                    p.accent.copy(alpha = if (p.darkSlide) 0.16f else 0.09f)
                                } else {
                                    Color.Transparent
                                },
                            )
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(36.dp).clip(CircleShape)
                                    .background(
                                        androidx.compose.ui.graphics.Brush.linearGradient(
                                            listOf(p.accent, p.accent2),
                                        ),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "${index + 1}",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                )
                            }
                            if (index < steps.size - 1) {
                                Spacer(Modifier.width(8.dp))
                                Box(Modifier.weight(1f).height(2.dp).background(p.hairline))
                                CognaraIcon("chevron_right", size = 15.dp, tint = p.faint)
                            }
                        }
                        Text(
                            step.title,
                            fontSize = scale.bodySp.sp,
                            lineHeight = (scale.bodySp * 1.5f).sp,
                            fontWeight = FontWeight.Bold,
                            color = p.ink,
                        )
                        if (step.body.isNotBlank()) {
                            Text(
                                step.body,
                                fontSize = scale.smallSp.sp,
                                lineHeight = (scale.smallSp * 1.6f).sp,
                                color = p.softInk,
                            )
                        }
                    }
                }
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            steps.forEachIndexed { index, step ->
                val spotlighted = spotlightEnabled && index == spotlightIndex
                val dimmed = spotlightEnabled && spotlightIndex >= 0 && index != spotlightIndex
                StageEnter(
                    key = scene.id to index,
                    staggerMillis = minOf(index * 60, 300),
                ) {
                    Row(
                        Modifier.fillMaxWidth()
                            .graphicsLayer { alpha = if (dimmed) 0.45f else 1f }
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (spotlighted) {
                                    p.accent.copy(alpha = if (p.darkSlide) 0.16f else 0.09f)
                                } else {
                                    Color.Transparent
                                },
                            )
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier.size(32.dp).clip(CircleShape)
                                    .background(
                                        androidx.compose.ui.graphics.Brush.linearGradient(
                                            listOf(p.accent, p.accent2),
                                        ),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "${index + 1}",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                )
                            }
                            if (index < steps.size - 1) {
                                Box(Modifier.width(2.dp).height(22.dp).background(p.hairline))
                            }
                        }
                        Column(
                            Modifier.weight(1f).padding(top = 3.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                step.title,
                                fontSize = scale.bodySp.sp,
                                lineHeight = (scale.bodySp * 1.5f).sp,
                                fontWeight = FontWeight.Bold,
                                color = p.ink,
                            )
                            if (step.body.isNotBlank()) {
                                Text(
                                    step.body,
                                    fontSize = scale.smallSp.sp,
                                    lineHeight = (scale.smallSp * 1.6f).sp,
                                    color = p.softInk,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 双栏页：要点平分左右两栏，栏顶色线 + 中间发丝分隔。 */
@Composable
private fun SlideTwoColumns(
    scene: Scene,
    spotlightIndex: Int,
    spotlightEnabled: Boolean,
    highlightIndices: Set<Int>,
    underlineIndices: Set<Int>,
    circleIndices: Set<Int>,
    scale: PptScale,
    p: PptPalette,
) {
    val half = (scene.bullets.size + 1) / 2
    val columns = listOf(
        scene.bullets.take(half).mapIndexed { i, b -> i to b },
        scene.bullets.drop(half).mapIndexed { i, b -> (half + i) to b },
    )
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        columns.forEachIndexed { colIndex, column ->
            if (colIndex == 1) {
                Box(Modifier.width(1.dp).heightIn(min = 120.dp).background(p.hairline))
            }
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Box(
                    Modifier.width(30.dp).height(4.dp).clip(RoundedCornerShape(2.dp))
                        .background(if (colIndex == 0) p.accent else p.accent2),
                )
                Spacer(Modifier.height(6.dp))
                column.forEachIndexed { rowIndex, (index, bullet) ->
                    StageEnter(
                        key = scene.id to index,
                        staggerMillis = minOf(index * 55, 275),
                    ) {
                        PptBulletRow(
                            bullet = bullet,
                            index = index,
                            p = p,
                            scale = scale,
                            spotlighted = spotlightEnabled && index == spotlightIndex,
                            dimmed = spotlightEnabled && spotlightIndex >= 0 &&
                                index != spotlightIndex,
                            marked = index in highlightIndices,
                            underlined = index in underlineIndices,
                            circled = index in circleIndices,
                            showDivider = rowIndex < column.size - 1,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 图文页：左文右图。图区优先画白板图表，其次用要点词头拼一张
 * SmartArt 式结构图示（中心概念 + 分支节点），没有真实图片也不空着。
 */
@Composable
private fun SlideImageText(
    scene: Scene,
    spotlightIndex: Int,
    spotlightEnabled: Boolean,
    highlightIndices: Set<Int>,
    underlineIndices: Set<Int>,
    circleIndices: Set<Int>,
    scale: PptScale,
    p: PptPalette,
) {
    val chartValues = remember(scene.id, scene.whiteboard, scene.actions) {
        (scene.whiteboard + scene.actions)
            .firstOrNull { it.trim().startsWith("chart:") }
            ?.substringAfter("chart:")
            ?.split(",")
            ?.mapNotNull { it.trim().toFloatOrNull() }
            ?.takeIf { it.size >= 2 }
    }
    val textBlock: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (scene.body.isNotBlank()) PptLead(scene.body, p, scale)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                scene.bullets.forEachIndexed { index, bullet ->
                    StageEnter(
                        key = scene.id to index,
                        staggerMillis = minOf(index * 55, 275),
                    ) {
                        PptBulletRow(
                            bullet = bullet,
                            index = index,
                            p = p,
                            scale = scale,
                            spotlighted = spotlightEnabled && index == spotlightIndex,
                            dimmed = spotlightEnabled && spotlightIndex >= 0 &&
                                index != spotlightIndex,
                            marked = index in highlightIndices,
                            underlined = index in underlineIndices,
                            circled = index in circleIndices,
                            showDivider = index < scene.bullets.size - 1,
                        )
                    }
                }
            }
        }
    }
    val visualBlock: @Composable () -> Unit = {
        PptPanel(p, Modifier.fillMaxWidth()) {
            Column(
                Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PptPanelHeader(
                    icon = if (chartValues != null) "chart" else "mind",
                    label = if (chartValues != null) "图示 · 数据" else "图示 · 结构",
                    p = p,
                )
                if (chartValues != null) {
                    SlideBarChart(
                        values = chartValues,
                        labels = chartValues.indices.map { "${it + 1}" },
                        p = p,
                    )
                } else {
                    SlideSmartArt(scene, p, scale)
                }
            }
        }
    }
    if (scale.wide) {
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Box(Modifier.weight(1.12f)) { textBlock() }
            Box(Modifier.weight(1f)) { visualBlock() }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            textBlock()
            visualBlock()
        }
    }
}

/** SmartArt 式图示：中心概念圆 + 要点词头节点，曲线相连。 */
@Composable
private fun SlideSmartArt(scene: Scene, p: PptPalette, scale: PptScale) {
    val center = scene.title.substringAfter("：").substringAfter(":")
        .trim().ifBlank { scene.title }.take(8).ifBlank { "核心概念" }
    val nodes = scene.bullets.take(5).map { bullet ->
        val (head, body) = pptHeadSplit(bullet)
        (head ?: body).take(10)
    }.ifEmpty { listOf("要点") }
    val nodeColors = listOf(p.accent, p.accent2, p.warm, p.success, p.accent)
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(218.dp),
    ) {
        val widthDp = maxWidth
        val heightDp = maxHeight
        val positions = nodes.indices.map { i ->
            val angle = 2 * PI * i / maxOf(nodes.size, 1) - PI / 2
            (0.5f + 0.34f * cos(angle).toFloat()) to (0.5f + 0.36f * sin(angle).toFloat())
        }
        Canvas(Modifier.fillMaxSize()) {
            val centerOffset = Offset(size.width / 2, size.height / 2)
            positions.forEachIndexed { i, (fx, fy) ->
                val end = Offset(size.width * fx, size.height * fy)
                val mid = Offset(
                    (centerOffset.x + end.x) / 2f,
                    (centerOffset.y + end.y) / 2f,
                )
                val control = Offset(
                    mid.x + (end.y - centerOffset.y) * 0.12f,
                    mid.y - (end.x - centerOffset.x) * 0.12f,
                )
                val path = Path().apply {
                    moveTo(centerOffset.x, centerOffset.y)
                    quadraticBezierTo(control.x, control.y, end.x, end.y)
                }
                drawPath(
                    path,
                    nodeColors[i % nodeColors.size].copy(alpha = 0.7f),
                    style = Stroke(width = 3.5f, cap = StrokeCap.Round),
                )
            }
        }
        Box(
            Modifier.offset(x = widthDp * 0.5f - 52.dp, y = heightDp * 0.5f - 27.dp)
                .size(width = 104.dp, height = 54.dp)
                .clip(RoundedCornerShape(27.dp))
                .background(
                    androidx.compose.ui.graphics.Brush.linearGradient(listOf(p.accent, p.accent2)),
                )
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                center,
                color = Color.White,
                fontSize = scale.smallSp.sp,
                fontWeight = FontWeight.Bold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
        nodes.forEachIndexed { i, node ->
            val (fx, fy) = positions[i]
            val color = nodeColors[i % nodeColors.size]
            Box(
                Modifier.offset(x = widthDp * fx - 43.dp, y = heightDp * fy - 21.dp)
                    .size(width = 86.dp, height = 42.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(p.bg)
                    .border(1.6.dp, color.copy(alpha = 0.75f), RoundedCornerShape(9.dp))
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    node,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.ink,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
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
    // Encoded as plain String states (no custom saver): entries joined
    // by \u0002, key/value split by \u0001; "" = empty map.
    var selectedEncoded by rememberSaveable(scene.id) { mutableStateOf("") }
    fun encodeSelected(value: Map<String, Set<Int>>): String =
        value.entries.joinToString("\u0002") { (id, picks) ->
            id + "\u0001" + picks.joinToString(",")
        }
    val selected: Map<String, Set<Int>> =
        if (selectedEncoded.isEmpty()) emptyMap()
        else selectedEncoded.split("\u0002").associate { entry ->
            val id = entry.substringBefore("\u0001")
            val picks = entry.substringAfter("\u0001", "")
                .split(",").mapNotNull { it.toIntOrNull() }.toSet()
            id to picks
        }
    var fillsEncoded by rememberSaveable(scene.id) { mutableStateOf("") }
    fun encodeFills(value: Map<String, String>): String =
        value.entries.joinToString("\u0002") { (id, text) -> id + "\u0001" + text }
    val fills: Map<String, String> =
        if (fillsEncoded.isEmpty()) emptyMap()
        else fillsEncoded.split("\u0002").associate { entry ->
            entry.substringBefore("\u0001") to entry.substringAfter("\u0001", "")
        }
    var submitted by rememberSaveable(scene.id) { mutableStateOf(false) }
    var scoreCorrect by rememberSaveable(scene.id) { mutableIntStateOf(0) }
    var scoreTotal by rememberSaveable(scene.id) { mutableIntStateOf(0) }
    val score = scoreCorrect to scoreTotal
    val answeredCount = scene.questions.count { q ->
        if (q.kind.uppercase() == "FILL") {
            fills[q.id]?.isNotBlank() == true
        } else {
            selected[q.id]?.isNotEmpty() == true
        }
    }

    PptStage(
        title = scene.title.ifBlank { "随堂测验" },
        kicker = "测验 · QUIZ",
        headerTrailing = if (scene.questions.isNotEmpty()) {
            "共 ${scene.questions.size} 题"
        } else {
            ""
        },
        footerRight = "测验",
    ) { scale, p ->
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (scene.body.isNotBlank()) PptLead(scene.body, p, scale)
        if (scene.questions.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CognaraIcon("quiz", size = 18.dp, tint = p.accent)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (submitted) {
                        "已提交 · 答对 ${score.first} / ${score.second} 题"
                    } else {
                        "已答 $answeredCount / ${scene.questions.size} 题"
                    },
                    fontSize = scale.smallSp.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.ink,
                    modifier = Modifier.weight(1f),
                )
                if (!submitted && answeredCount == scene.questions.size) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CognaraIcon("check", size = 15.dp, tint = p.success)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "可以提交了",
                            fontSize = scale.smallSp.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.success,
                        )
                    }
                }
            }
            PptProgressBar(
                fraction = if (submitted && score.second > 0) {
                    score.first.toFloat() / score.second
                } else if (scene.questions.isEmpty()) {
                    0f
                } else {
                    answeredCount.toFloat() / scene.questions.size
                },
                p = p,
            )
        }
        scene.questions.forEachIndexed { qi, question ->
            val questionCorrect = submitted && QuizGrader.grade(
                question, selected[question.id] ?: emptySet(), fills[question.id] ?: "",
            )
            StageEnter(key = scene.id to qi, staggerMillis = minOf(qi * 60, 240)) {
                Column(
                    Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    Box(
                        Modifier.fillMaxWidth()
                            .height(if (submitted) 2.5.dp else 1.5.dp)
                            .background(
                                when {
                                    submitted && questionCorrect -> p.success
                                    submitted -> p.error
                                    else -> p.hairline
                                },
                            ),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Q${qi + 1}",
                            fontFamily = FontFamily.Serif,
                            fontSize = (scale.titleSp - 2f).sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = p.accent,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            when (question.kind.uppercase()) {
                                "MULTI" -> "多选题"
                                "JUDGE" -> "判断题"
                                "FILL" -> "填空题"
                                else -> "单选题"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.6.sp,
                            color = p.faint,
                            modifier = Modifier.weight(1f),
                        )
                            if (submitted) {
                                if (questionCorrect) {
                                    PopCheck(trigger = true, size = 16.dp)
                                } else {
                                    Box(
                                        Modifier.size(26.dp).clip(CircleShape)
                                            .background(p.error),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CognaraIcon(
                                            "close", size = 14.dp,
                                            tint = Color.White,
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            question.prompt,
                            fontSize = (scale.bodySp + 1.5f).sp,
                            lineHeight = (scale.bodySp * 1.6f).sp,
                            fontWeight = FontWeight.Bold,
                            color = p.ink,
                        )
                        if (question.kind.uppercase() == "FILL") {
                            OutlinedTextField(
                                value = fills[question.id] ?: "",
                                onValueChange = { fillsEncoded = encodeFills(fills + (question.id to it)) },
                                label = { Text("你的答案") },
                                singleLine = true,
                                enabled = !submitted,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (submitted && !questionCorrect && question.fillAnswer.isNotBlank()) {
                                Text(
                                    "参考答案：${question.fillAnswer}",
                                    fontSize = scale.bodySp.sp,
                                    color = p.accent,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        } else {
                            question.options.forEachIndexed { oi, option ->
                                val isSelected = selected[question.id]?.contains(oi) == true
                                val isAnswer = question.answer.contains(oi)
                                val wrongPick = submitted && isSelected && !isAnswer
                                val targetBg = when {
                                    submitted && isAnswer -> p.success.copy(alpha = 0.12f)
                                    wrongPick -> p.error.copy(alpha = 0.10f)
                                    isSelected -> p.accent.copy(alpha = if (p.darkSlide) 0.18f else 0.09f)
                                    else -> Color.Transparent
                                }
                                val optionBg by animateColorAsState(
                                    targetBg, tween(300), label = "optionBg",
                                )
                                val optionScale by animateFloatAsState(
                                    if (isSelected && !submitted) 1.015f else 1f,
                                    spring(dampingRatio = 0.7f, stiffness = 380f),
                                    label = "optionScale",
                                )
                                ShakeBox(trigger = if (wrongPick) 1 else 0) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth()
                                            .graphicsLayer {
                                                scaleX = optionScale
                                                scaleY = optionScale
                                            }
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(optionBg)
                                            .border(
                                                if (isSelected || (submitted && isAnswer)) 1.6.dp else 1.dp,
                                                when {
                                                    submitted && isAnswer -> p.success
                                                    wrongPick -> p.error
                                                    isSelected -> p.accent
                                                    else -> p.hairline
                                                },
                                                RoundedCornerShape(8.dp),
                                            )
                                            .semantics {
                                                contentDescription =
                                                    "选项 ${'A' + oi}：$option" + when {
                                                        submitted && isAnswer -> "，正确答案"
                                                        wrongPick -> "，你选的，不正确"
                                                        else -> ""
                                                    }
                                                role = Role.RadioButton
                                                this.selected = isSelected
                                            }
                                            .clickable(enabled = !submitted) {
                                                val current = selected[question.id] ?: emptySet()
                                                val next = if (question.kind.uppercase() == "MULTI") {
                                                    if (isSelected) current - oi else current + oi
                                                } else setOf(oi)
                                                selectedEncoded = encodeSelected(selected + (question.id to next))
                                            }
                                            .heightIn(min = 52.dp)
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            Modifier.size(30.dp)
                                                .clip(RoundedCornerShape(7.dp))
                                                .background(
                                                    when {
                                                        submitted && isAnswer -> p.success
                                                        wrongPick -> p.error
                                                        isSelected -> p.accent
                                                        else -> p.accent.copy(
                                                            alpha = if (p.darkSlide) 0.20f else 0.10f,
                                                        )
                                                    },
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                "${'A' + oi}",
                                                color = if (
                                                    isSelected || (submitted && isAnswer) || wrongPick
                                                ) {
                                                    Color.White
                                                } else {
                                                    p.accent
                                                },
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                            )
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            option,
                                            fontSize = scale.bodySp.sp,
                                            lineHeight = (scale.bodySp * 1.5f).sp,
                                            color = p.ink,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (question.kind.uppercase() == "MULTI") {
                                            Checkbox(checked = isSelected, onCheckedChange = null, enabled = !submitted)
                                        }
                                        if (submitted && isAnswer) {
                                            PopCheck(trigger = true, size = 15.dp)
                                        } else if (wrongPick) {
                                            CognaraIcon(
                                                "close", size = 18.dp,
                                                tint = p.error,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        AnimatedVisibility(
                            visible = submitted,
                            enter = expandVertically(tween(360, easing = FastOutSlowInEasing)) +
                                fadeIn(tween(300)),
                            exit = shrinkVertically(tween(220)) + fadeOut(tween(180)),
                        ) {
                            Column(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (questionCorrect) {
                                            p.success.copy(alpha = 0.10f)
                                        } else {
                                            p.error.copy(alpha = 0.08f)
                                        },
                                    )
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CognaraIcon(
                                        if (questionCorrect) "sparkles" else "search",
                                        size = 16.dp,
                                        tint = if (questionCorrect) {
                                            p.accent
                                        } else {
                                            p.error
                                        },
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        if (questionCorrect) "回答正确，漂亮！" else "这题没答对，看解析",
                                        color = if (questionCorrect) {
                                            p.accent
                                        } else {
                                            p.error
                                        },
                                        fontWeight = FontWeight.Bold,
                                        fontSize = scale.bodySp.sp,
                                    )
                                }
                                if (question.explanation.isNotBlank()) {
                                    Text(
                                        "解析：${question.explanation}",
                                        fontSize = scale.bodySp.sp,
                                        lineHeight = (scale.bodySp * 1.6f).sp,
                                        color = p.ink,
                                    )
                                }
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
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                CognaraIcon("send", size = 17.dp, tint = AtelierTheme.colors.onPrimary)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (answeredCount < scene.questions.size) {
                        "提交测验（还有 ${scene.questions.size - answeredCount} 题没答）"
                    } else {
                        "提交测验"
                    },
                )
            }
        } else {
            Box {
                Box(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(p.accent.copy(alpha = if (p.darkSlide) 0.16f else 0.08f))
                        .border(1.dp, p.accent.copy(alpha = 0.30f), RoundedCornerShape(12.dp)),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        ScoreRing(
                            fraction = if (score.second > 0) {
                                score.first.toFloat() / score.second
                            } else {
                                0f
                            },
                            centerText = "${score.first}/${score.second}",
                            subText = "答对",
                            size = 92.dp,
                        )
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                when {
                                    score.second > 0 && score.first == score.second ->
                                        "全对！这一页完全掌握了"
                                    score.second > 0 && score.first * 2 >= score.second ->
                                        "不错，错题解析再看一遍"
                                    else -> "别灰心，回到讲解再学一遍"
                                },
                                fontSize = (scale.bodySp + 2f).sp,
                                lineHeight = (scale.bodySp * 1.55f).sp,
                                color = p.ink,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                "得分已记入复习记录，错题会进入错题本。",
                                fontSize = scale.smallSp.sp,
                                lineHeight = (scale.smallSp * 1.6f).sp,
                                color = p.softInk,
                            )
                        }
                    }
                }
                if (score.second > 0 && score.first == score.second) {
                    ConfettiBurst(
                        trigger = "quiz-perfect-${scene.id}",
                        modifier = Modifier.matchParentSize(),
                    )
                }
            }
            Button(
                onClick = { submitted = false },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                CognaraIcon("refresh", size = 17.dp, tint = AtelierTheme.colors.onPrimary)
                Spacer(Modifier.width(8.dp))
                Text("再做一次")
            }
        }
    }
    }
}

@Composable
fun SimScene(scene: Scene) {
    // DSL simulations ride in the body (see SimDsl); they win over the
    // fixed template so a model-generated sim runs even though simKind
    // normalisation maps "dsl" to "function" on older data paths.
    val dsl = remember(scene.id, scene.body, scene.simKind) { SimDsl.parseScene(scene) }
    PptStage(
        title = scene.title.ifBlank { "交互仿真" },
        kicker = "仿真 · SIM",
        footerRight = "仿真",
    ) { scale, p ->
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val explanation = SimDsl.stripFromBody(scene.body)
        if (explanation.isNotBlank()) PptLead(explanation, p, scale)
        when (dsl) {
            is SimDslResult.Ready -> DslSim(dsl.spec)
            is SimDslResult.Broken -> {
                PptPanel(p, Modifier.fillMaxWidth()) {
                    Text(
                        "仿真 DSL 解析失败，已降级为函数仿真模板。原因：" + dsl.reason,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                        fontSize = scale.bodySp.sp,
                        lineHeight = (scale.bodySp * 1.6f).sp,
                        color = p.error,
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
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                scene.bullets.forEachIndexed { index, bullet ->
                    PptBulletRow(
                        bullet = bullet,
                        index = index,
                        p = p,
                        scale = scale,
                        showDivider = index < scene.bullets.size - 1,
                    )
                }
            }
        }
    }
    }
}

@Composable
private fun SimCard(content: @Composable () -> Unit) {
    // 仿真区是幻灯片上的图表/实验面板：浅底、发丝边、小圆角。
    PptPanel(pptPalette(), Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) { content() }
    }
}

@Composable
private fun ParamSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, format: String, onChange: (Float) -> Unit) {
    val p = pptPalette()
    var dragging by remember { mutableStateOf(false) }
    val chipScale by animateFloatAsState(
        if (dragging) 1.12f else 1f,
        spring(dampingRatio = 0.6f, stiffness = 400f),
        label = "sliderChip",
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.width(86.dp), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
        Slider(
            value = value,
            onValueChange = { dragging = true; onChange(it) },
            onValueChangeFinished = { dragging = false },
            valueRange = range,
            modifier = Modifier.weight(1f),
        )
        Box(
            Modifier.width(58.dp)
                .graphicsLayer { scaleX = chipScale; scaleY = chipScale }
                .clip(RoundedCornerShape(7.dp))
                .background(
                    if (dragging) p.accent
                    else p.accent.copy(alpha = if (p.darkSlide) 0.20f else 0.10f),
                )
                .padding(horizontal = 6.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                String.format(format, value),
                style = AtelierTheme.text.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (dragging) Color.White else p.accent,
                maxLines = 1,
            )
        }
    }
}

/**
 * Display-side smoothing for sim parameters: the slider thumb tracks
 * the finger 1:1 (zero latency), while the drawn curve eases to the
 * new value on a stiff spring so parameter changes glide instead of
 * teleporting.
 */
@Composable
private fun smoothed(value: Float): Float {
    val animated by animateFloatAsState(
        value,
        spring(dampingRatio = 0.92f, stiffness = 420f),
        label = "simParam",
    )
    return animated
}

/** Looping 0..1 phase for sim motion (ball flight, wave travel...). */
@Composable
private fun framePhase(periodMillis: Long): Float {
    var phase by remember(periodMillis) { mutableFloatStateOf(0f) }
    LaunchedEffect(periodMillis) {
        var last = withFrameMillis { it }
        while (true) {
            val now = withFrameMillis { it }
            val dt = (now - last).coerceIn(0L, 64L)
            last = now
            phase = (phase + dt.toFloat() / periodMillis.toFloat()) % 1f
        }
    }
    return phase
}

@Composable
private fun FunctionSim() {
    var a by remember { mutableFloatStateOf(1f) }
    var b by remember { mutableFloatStateOf(0f) }
    var c by remember { mutableFloatStateOf(0f) }
    val sa = smoothed(a)
    val sb = smoothed(b)
    val sc = smoothed(c)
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
                val y = sa * x * x + sb * x + sc
                if (y in -yRange..yRange) {
                    if (!started) { path.moveTo(px(x), py(y)); started = true }
                    else path.lineTo(px(x), py(y))
                } else started = false
                x += 0.05f
            }
            drawPath(path, curve, style = Stroke(width = 5f, cap = StrokeCap.Round))
            if (sa != 0f) {
                val hx = -sb / (2 * sa)
                val hy = sa * hx * hx + sb * hx + sc
                if (hx in -xRange..xRange && hy in -yRange..yRange) {
                    drawCircle(accent.copy(alpha = 0.22f), 20f, Offset(px(hx), py(hy)))
                    drawCircle(accent, 10f, Offset(px(hx), py(hy)))
                    drawCircle(Color.White, 4f, Offset(px(hx), py(hy)))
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
    val displaySpeed = smoothed(speed)
    val displayAngle = smoothed(angle)
    val rad = displayAngle * PI.toFloat() / 180f
    val range = displaySpeed * displaySpeed * sin(2 * rad) / g
    val maxHeight = (displaySpeed * sin(rad)).pow(2) / (2 * g)
    val flightPhase = framePhase(2600L)
    SimCard {
        Text("抛体运动（g = 9.8 m/s²）", style = AtelierTheme.text.titleMedium)
        Canvas(Modifier.fillMaxWidth().height(220.dp)) {
            val maxX = maxOf(range * 1.15f, 10f)
            val maxY = maxOf(maxHeight * 1.3f, 5f)
            fun px(x: Float) = x / maxX * size.width
            fun py(y: Float) = size.height - y / maxY * size.height
            drawLine(axis, Offset(0f, py(0f)), Offset(size.width, py(0f)), 3f)
            val path = Path()
            val totalTime = 2 * displaySpeed * sin(rad) / g
            var i = 0
            while (i <= 60) {
                val t = totalTime * i / 60f
                val x = displaySpeed * cos(rad) * t
                val y = displaySpeed * sin(rad) * t - 0.5f * g * t * t
                if (i == 0) path.moveTo(px(x), py(y.coerceAtLeast(0f)))
                else path.lineTo(px(x), py(y.coerceAtLeast(0f)))
                i++
            }
            drawPath(path, curve, style = Stroke(width = 5f, cap = StrokeCap.Round))
            drawCircle(accent, 9f, Offset(px(range), py(0f)))
            // The ball flies the trajectory on a loop, trail fading behind.
            val ballT = totalTime * flightPhase
            for (trail in 5 downTo 0) {
                val tt = (ballT - trail * totalTime * 0.022f).coerceAtLeast(0f)
                val bx = displaySpeed * cos(rad) * tt
                val by = (displaySpeed * sin(rad) * tt - 0.5f * g * tt * tt)
                    .coerceAtLeast(0f)
                drawCircle(
                    accent.copy(alpha = 0.16f + 0.16f * (5 - trail)),
                    if (trail == 0) 13f else 8f,
                    Offset(px(bx), py(by)),
                )
            }
            drawCircle(Color.White, 4.5f, Offset(
                px(displaySpeed * cos(rad) * ballT),
                py((displaySpeed * sin(rad) * ballT - 0.5f * g * ballT * ballT)
                    .coerceAtLeast(0f)),
            ))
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
    val displayP = smoothed(p)
    val trials = n.toInt().coerceIn(2, 30)
    fun binom(nn: Int, kk: Int): Double {
        var result = 1.0
        for (i in 1..kk) result = result * (nn - kk + i) / i
        return result
    }
    val probs = (0..trials).map { k -> binom(trials, k) * displayP.toDouble().pow(k) * (1 - displayP).toDouble().pow(trials - k) }
    val maxProb = probs.maxOrNull() ?: 1.0
    SimCard {
        Text("二项分布 B(n, p)：成功次数的概率", style = AtelierTheme.text.titleMedium)
        Canvas(Modifier.fillMaxWidth().height(220.dp)) {
            drawLine(axis, Offset(0f, size.height - 4f), Offset(size.width, size.height - 4f), 3f)
            val slot = size.width / (trials + 1)
            probs.forEachIndexed { k, prob ->
                val barHeight = (prob / maxProb).toFloat() * (size.height - 30f)
                drawRoundRect(
                    bar,
                    topLeft = Offset(k * slot + slot * 0.18f, size.height - 4f - barHeight),
                    size = androidx.compose.ui.geometry.Size(slot * 0.64f, barHeight),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f),
                )
            }
        }
        Text(
            "期望 np = %.2f · 最可能成功 %d 次".format(trials * displayP, probs.indices.maxByOrNull { probs[it] } ?: 0),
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
    val displayLength = smoothed(length)
    val period = 2 * PI * sqrt(displayLength / 9.8f)
    // The bob actually swings with its real period; the angle slider
    // sets the amplitude.
    var swingTime by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = withFrameMillis { it }
        while (true) {
            val now = withFrameMillis { it }
            swingTime += (now - last).coerceIn(0L, 64L) / 1000f
            last = now
        }
    }
    val swingAngle = angle * cos(2f * PI.toFloat() * swingTime / period.toFloat())
    SimCard {
        Text("单摆：周期只与摆长有关", style = AtelierTheme.text.titleMedium)
        Canvas(Modifier.fillMaxWidth().height(220.dp)) {
            val pivot = Offset(size.width / 2, 24f)
            val lenPx = size.height * 0.72f * (0.5f + displayLength / 4f)
            // faint arc showing the swing path
            drawArc(
                accent.copy(alpha = 0.25f),
                startAngle = 90f - angle, sweepAngle = 2f * angle,
                useCenter = false,
                topLeft = Offset(pivot.x - lenPx, pivot.y - lenPx),
                size = androidx.compose.ui.geometry.Size(lenPx * 2f, lenPx * 2f),
                style = Stroke(width = 2.5f, cap = StrokeCap.Round),
            )
            val rad = swingAngle * PI.toFloat() / 180f
            val bob = Offset(pivot.x + lenPx * sin(rad), pivot.y + lenPx * cos(rad))
            drawLine(line, pivot, bob, 4f, cap = StrokeCap.Round)
            drawCircle(accent.copy(alpha = 0.2f), 30f, bob)
            drawCircle(accent, 20f, bob)
            drawCircle(Color.White.copy(alpha = 0.75f), 6f, Offset(bob.x - 6f, bob.y - 7f))
            drawCircle(line, 7f, pivot)
        }
        Text("周期 T = 2π√(L/g) ≈ %.2f 秒".format(period), style = AtelierTheme.text.bodyMedium)
        ParamSlider("摆长 m", length, 0.3f..2.5f, "%.1f") { length = it }
        ParamSlider("摆角°", angle, -60f..60f, "%.0f") { angle = it }
    }
}

@Composable
fun MindmapScene(scene: Scene) {
    PptStage(
        title = scene.title.ifBlank { "思维导图" },
        kicker = "导图 · MINDMAP",
        footerRight = "思维导图",
    ) { scale, p ->
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (scene.body.isNotBlank()) PptLead(scene.body, p, scale)
        val nodes = scene.mindNodes.ifEmpty { listOf(scene.title) }
        val center = nodes.first()
        val branches = nodes.drop(1)
        val branchColors = listOf(
            p.accent, p.accent2, p.warm, p.success,
            Color(0xFF9E4C7E), Color(0xFF2F5FD0),
        )
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(330.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(p.panel)
                .border(1.dp, p.hairline, RoundedCornerShape(12.dp)),
        ) {
            val widthDp = maxWidth
            val heightDp = maxHeight
            val positions = branches.indices.map { i ->
                val angle = 2 * PI * i / maxOf(branches.size, 1) - PI / 2
                (0.5f + 0.35f * cos(angle).toFloat()) to (0.5f + 0.37f * sin(angle).toFloat())
            }
            Canvas(Modifier.fillMaxWidth().height(330.dp)) {
                // soft dotted backdrop
                var gx = 26f
                while (gx < size.width) {
                    var gy = 26f
                    while (gy < size.height) {
                        drawCircle(p.hairline.copy(alpha = 0.65f), 2.2f, Offset(gx, gy))
                        gy += 44f
                    }
                    gx += 44f
                }
                val centerOffset = Offset(size.width / 2, size.height / 2)
                positions.forEachIndexed { i, (fx, fy) ->
                    val end = Offset(size.width * fx, size.height * fy)
                    val mid = Offset(
                        (centerOffset.x + end.x) / 2f,
                        (centerOffset.y + end.y) / 2f,
                    )
                    // gentle S-curve connector in the branch colour
                    val control = Offset(
                        mid.x + (end.y - centerOffset.y) * 0.12f,
                        mid.y - (end.x - centerOffset.x) * 0.12f,
                    )
                    val path = Path().apply {
                        moveTo(centerOffset.x, centerOffset.y)
                        quadraticBezierTo(control.x, control.y, end.x, end.y)
                    }
                    val color = branchColors[i % branchColors.size]
                    drawPath(
                        path, color.copy(alpha = 0.75f),
                        style = Stroke(width = 4f, cap = StrokeCap.Round),
                    )
                    drawCircle(color, 6f, end)
                    drawCircle(Color.White, 2.5f, end)
                }
            }
            StageEnter(
                key = scene.id to "center",
                modifier = Modifier.offset(x = widthDp * 0.5f - 58.dp, y = heightDp * 0.5f - 29.dp),
            ) {
                Box(
                    Modifier.size(width = 116.dp, height = 58.dp)
                        .clip(RoundedCornerShape(29.dp))
                        .background(
                            androidx.compose.ui.graphics.Brush.linearGradient(
                                listOf(p.accent, p.accent2),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        center, color = Color.White,
                        fontSize = scale.bodySp.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 10.dp),
                    )
                }
            }
            branches.forEachIndexed { i, node ->
                val (fx, fy) = positions[i]
                val color = branchColors[i % branchColors.size]
                StageEnter(
                    key = scene.id to i,
                    staggerMillis = minOf(90 + i * 70, 500),
                    modifier = Modifier.offset(x = widthDp * fx - 46.dp, y = heightDp * fy - 24.dp),
                ) {
                    Box(
                        Modifier.size(width = 92.dp, height = 48.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(p.bg)
                            .border(1.6.dp, color.copy(alpha = 0.75f), RoundedCornerShape(9.dp))
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            node,
                            fontSize = scale.smallSp.sp,
                        lineHeight = (scale.smallSp * 1.45f).sp,
                        color = p.ink,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    }
                }
            }
        }
        if (scene.bullets.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                scene.bullets.forEachIndexed { index, bullet ->
                    PptBulletRow(
                        bullet = bullet,
                        index = index,
                        p = p,
                        scale = scale,
                        showDivider = index < scene.bullets.size - 1,
                    )
                }
            }
        }
        if (branches.isNotEmpty()) {
            Text(
                "中心是「$center」，四周 ${branches.size} 个分支是它的组成部分。",
                fontSize = scale.smallSp.sp,
                lineHeight = (scale.smallSp * 1.6f).sp,
                color = p.softInk,
            )
        }
    }
    }
}

@Composable
fun CodeScene(scene: Scene, highlightLine: Int = -1) {
    var output by remember(scene.id) { mutableStateOf<String?>(null) }
    var running by remember(scene.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    PptStage(
        title = scene.title.ifBlank { "代码讲解" },
        kicker = "代码 · CODE",
        headerTrailing = scene.codeLanguage,
        footerRight = "代码讲解",
    ) { scale, p ->
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (scene.body.isNotBlank()) PptLead(scene.body, p, scale)
        // 代码区是页面上的深色编辑器块：白底幻灯片上压一块深蓝，
        // 深色主题下同理，行号与高亮行都按深底配色。
        Box(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF0D1330))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp)),
        ) {
            Column(
                Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CognaraIcon("code", size = 18.dp, tint = CognaraBrand.lavender)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        scene.codeLanguage,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color = Color.White,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "${scene.code.lines().size} 行",
                        fontSize = 11.5.sp,
                        color = Color(0xFF8B96BE),
                    )
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.14f)))
                Column(
                    Modifier.fillMaxWidth().heightIn(min = 190.dp)
                        .horizontalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    if (scene.code.isBlank()) {
                        Text(
                            "这一页还没有代码。",
                            fontSize = scale.bodySp.sp,
                            color = Color(0xFF8B96BE),
                        )
                    }
                    scene.code.lines().forEachIndexed { lineIndex, line ->
                        val active = lineIndex == highlightLine
                        val lineBg by animateColorAsState(
                            if (active) Color.White.copy(alpha = 0.12f) else Color.Transparent,
                            tween(320),
                            label = "codeLineBg",
                        )
                        Row(
                            Modifier.clip(RoundedCornerShape(6.dp))
                                .background(lineBg)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.width(3.dp).heightIn(min = 18.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (active) CognaraBrand.star else Color.Transparent,
                                    ),
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                "${lineIndex + 1}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = if (active) {
                                    CognaraBrand.star
                                } else {
                                    Color(0xFF8B96BE)
                                },
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.width(32.dp),
                            )
                            Text(
                                line.ifEmpty { " " },
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.5.sp,
                                lineHeight = 20.sp,
                                color = if (active) {
                                    Color.White
                                } else {
                                    Color(0xFFDCE3FF)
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
            shape = RoundedCornerShape(10.dp),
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
                Modifier.fillMaxWidth().heightIn(min = 104.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(p.panel)
                    .border(1.dp, p.hairline, RoundedCornerShape(12.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CognaraIcon("play", size = 26.dp, tint = p.faint)
                Text(
                    "还没有运行结果",
                    fontSize = scale.bodySp.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.softInk,
                )
                Text(
                    "点上方「运行代码」，输出会显示在这里。",
                    fontSize = scale.smallSp.sp,
                    color = p.faint,
                )
            }
        } else {
            Box(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(p.success.copy(alpha = 0.08f))
                    .border(1.dp, p.success.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
            ) {
                Column(
                    Modifier.fillMaxWidth().heightIn(min = 104.dp)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PptPanelHeader("code", "运行输出", p)
                    Text(
                        result.ifBlank { "（没有输出）" },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        color = p.ink,
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    )
                }
            }
        }
        if (scene.bullets.isNotEmpty()) {
            PptKicker("讲解要点", p)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                scene.bullets.forEachIndexed { index, bullet ->
                    PptBulletRow(
                        bullet = bullet,
                        index = index,
                        p = p,
                        scale = scale,
                        showDivider = index < scene.bullets.size - 1,
                    )
                }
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
    PptStage(
        title = scene.title.ifBlank { "项目制学习" },
        kicker = "项目 · PBL",
        headerTrailing = "第 ${stage + 1} 阶段",
        footerRight = "项目制学习",
    ) { scale, p ->
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 四阶段流程条：PPT 的 chevron 进程图，选中段点亮。
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            stages.forEachIndexed { index, label ->
                val selectedStage = stage == index
                val doneStage = index < stage
                Box(
                    Modifier.weight(1f).heightIn(min = 50.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            when {
                                selectedStage -> p.accent
                                doneStage -> p.accent.copy(alpha = if (p.darkSlide) 0.22f else 0.12f)
                                else -> p.panel
                            },
                        )
                        .border(
                            1.dp,
                            if (selectedStage) p.accent else p.hairline,
                            RoundedCornerShape(8.dp),
                        )
                        .semantics {
                            contentDescription = "阶段 ${index + 1}：$label"
                            role = Role.Tab
                            this.selected = selectedStage
                        }
                        .clickable { stage = index }
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "${index + 1}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (selectedStage) Color.White else p.accent,
                        )
                        Text(
                            label,
                            fontSize = scale.smallSp.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selectedStage) Color.White else p.ink,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(p.accent.copy(alpha = if (p.darkSlide) 0.14f else 0.07f))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            CognaraIcon("sparkles", size = 17.dp, tint = p.accent)
            Spacer(Modifier.width(9.dp))
            Text(
                stageHints[stage],
                fontSize = scale.bodySp.sp,
                lineHeight = (scale.bodySp * 1.6f).sp,
                color = p.ink,
                modifier = Modifier.weight(1f),
            )
        }
        if (scene.body.isNotBlank()) PptLead(scene.body, p, scale)
        val doneCount = scene.milestones.count { it.done }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "里程碑进度 $doneCount / ${scene.milestones.size}",
                fontSize = scale.bodySp.sp,
                fontWeight = FontWeight.Bold,
                color = p.ink,
                modifier = Modifier.weight(1f),
            )
            if (scene.milestones.isNotEmpty() && doneCount == scene.milestones.size) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CognaraIcon("trophy", size = 16.dp, tint = p.warm)
                    Spacer(Modifier.width(5.dp))
                    Text(
                        "全部完成",
                        fontSize = scale.smallSp.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.success,
                    )
                }
            }
        }
        PptProgressBar(
            fraction = if (scene.milestones.isEmpty()) 0f
            else doneCount.toFloat() / scene.milestones.size,
            p = p,
        )
        scene.milestones.forEachIndexed { index, milestone ->
            val milestoneBg by animateColorAsState(
                if (milestone.done) {
                    p.success.copy(alpha = 0.09f)
                } else {
                    Color.Transparent
                },
                tween(320),
                label = "milestoneBg",
            )
            Box(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(milestoneBg)
                    .border(
                        1.dp,
                        if (milestone.done) p.success.copy(alpha = 0.4f) else p.hairline,
                        RoundedCornerShape(8.dp),
                    ),
            ) {
                Row(
                    Modifier.fillMaxWidth().clickable { onToggleMilestone(index) }
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Checkbox(checked = milestone.done, onCheckedChange = { onToggleMilestone(index) })
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            milestone.title,
                            fontSize = scale.bodySp.sp,
                            lineHeight = (scale.bodySp * 1.5f).sp,
                            fontWeight = FontWeight.Bold,
                            color = if (milestone.done) p.softInk else p.ink,
                            textDecoration = if (milestone.done) {
                                androidx.compose.ui.text.style.TextDecoration.LineThrough
                            } else {
                                null
                            },
                        )
                        if (milestone.detail.isNotBlank()) {
                            Text(
                                milestone.detail,
                                fontSize = scale.smallSp.sp,
                                lineHeight = (scale.smallSp * 1.6f).sp,
                                color = p.softInk,
                            )
                        }
                    }
                    if (milestone.done) {
                        PopCheck(trigger = true, size = 18.dp)
                    }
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
    val displayAmplitude = smoothed(amplitude)
    val displayWavelength = smoothed(wavelength)
    val wavePhase = framePhase(2400L)
    SimCard {
        Text("波形：振幅决定高低，波长决定疏密", style = AtelierTheme.text.titleMedium)
        Canvas(Modifier.fillMaxWidth().height(220.dp)) {
            drawLine(axis, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2f)
            val path = Path()
            var x = 0f
            while (x <= size.width) {
                val phase = 2 * PI.toFloat() *
                    ((x / size.width) * (4f / displayWavelength) - wavePhase)
                val y = size.height / 2 - sin(phase) * displayAmplitude * size.height * 0.36f
                if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                x += 4f
            }
            drawPath(path, curve, style = Stroke(width = 5f, cap = StrokeCap.Round))
            val markerPhase = 2 * PI.toFloat() *
                (0.125f * (4f / displayWavelength) - wavePhase)
            drawCircle(
                accent, 9f,
                Offset(
                    size.width * 0.125f,
                    size.height / 2 - sin(markerPhase) * displayAmplitude * size.height * 0.36f,
                ),
            )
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
    val displayVoltage = smoothed(voltage)
    val displayResistance = smoothed(resistance)
    val current = displayVoltage / displayResistance
    val power = displayVoltage * current
    val chargePhase = framePhase(2200L)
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
            // Charge dots stream around the loop, faster with more current.
            val loopW = right - left
            val loopH = bottom - top
            val perimeter = 2f * (loopW + loopH)
            repeat(8) { i ->
                val travelled = ((chargePhase * (0.35f + current * 0.5f) + i / 8f) % 1f) * perimeter
                val dot = when {
                    travelled < loopW -> Offset(left + travelled, top)
                    travelled < loopW + loopH -> Offset(right, top + travelled - loopW)
                    travelled < 2f * loopW + loopH ->
                        Offset(right - (travelled - loopW - loopH), bottom)
                    else -> Offset(left, bottom - (travelled - 2f * loopW - loopH))
                }
                drawCircle(accent, 6f, dot)
                drawCircle(Color.White.copy(alpha = 0.8f), 2.2f, dot)
            }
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
    val displayHeight = smoothed(height)
    val displayMass = smoothed(mass)
    val potential = displayMass * 9.8f * displayHeight
    val speed = sqrt(2 * 9.8f * displayHeight)
    val fallPhase = framePhase(2400L)
    SimCard {
        Text("重力势能与动能：Ep = mgh，落地速度 v = √(2gh)", style = AtelierTheme.text.titleMedium)
        Canvas(Modifier.fillMaxWidth().height(210.dp)) {
            drawLine(axis, Offset(0f, size.height - 6f), Offset(size.width, size.height - 6f), 3f)
            val maxEnergy = 5f * 9.8f * 20f
            val totalBar = (potential / maxEnergy) * (size.height - 40f)
            // The ball falls on a loop (accelerating); Ep drains into
            // Ek as it drops, then it resets to the top.
            val fallen = fallPhase * fallPhase
            val epHeight = totalBar * (1f - fallen)
            val ekHeight = totalBar * fallen
            drawRoundRect(
                barPotential,
                topLeft = Offset(size.width * 0.22f, size.height - 6f - epHeight),
                size = androidx.compose.ui.geometry.Size(size.width * 0.16f, epHeight),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(7f, 7f),
            )
            drawRoundRect(
                barKinetic,
                topLeft = Offset(size.width * 0.56f, size.height - 6f - ekHeight),
                size = androidx.compose.ui.geometry.Size(size.width * 0.16f, ekHeight),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(7f, 7f),
            )
            val topY = size.height - 30f - (displayHeight / 20f) * (size.height - 70f)
            val ballY = topY + (size.height - 30f - topY) * fallen
            drawLine(
                axis.copy(alpha = 0.5f),
                Offset(size.width * 0.86f, topY),
                Offset(size.width * 0.86f, size.height - 6f),
                strokeWidth = 2f,
            )
            drawCircle(barKinetic.copy(alpha = 0.2f), 26f, Offset(size.width * 0.86f, ballY))
            drawCircle(barKinetic, 16f, Offset(size.width * 0.86f, ballY))
            drawCircle(Color.White.copy(alpha = 0.75f), 5f, Offset(size.width * 0.86f - 5f, ballY - 6f))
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
    // Encoded as plain String states (no custom saver): comma-joined
    // ints; "" = empty. Initial rightOrder is the shuffled indices.
    var rightOrderEncoded by rememberSaveable(scene.id) {
        mutableStateOf(pairs.indices.shuffled().joinToString(","))
    }
    val rightOrder: List<Int> =
        if (rightOrderEncoded.isEmpty()) emptyList()
        else rightOrderEncoded.split(",").mapNotNull { it.toIntOrNull() }
    var selectedLeft by rememberSaveable(scene.id) { mutableStateOf<Int?>(null) }
    var matchedEncoded by rememberSaveable(scene.id) { mutableStateOf("") }
    fun encodeMatched(value: Set<Int>): String = value.joinToString(",")
    val matched: Set<Int> =
        if (matchedEncoded.isEmpty()) emptySet()
        else matchedEncoded.split(",").mapNotNull { it.toIntOrNull() }.toSet()
    var mistakes by rememberSaveable(scene.id) { mutableIntStateOf(0) }
    var wrongRight by rememberSaveable(scene.id) { mutableStateOf<Int?>(null) }
    var reported by rememberSaveable(scene.id) { mutableStateOf(false) }

    PptStage(
        title = scene.title.ifBlank { "互动游戏" },
        kicker = "游戏 · GAME",
        headerTrailing = if (pairs.isNotEmpty()) "${matched.size} / ${pairs.size}" else "",
        footerRight = "互动游戏",
    ) { scale, p ->
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (scene.body.isNotBlank()) PptLead(scene.body, p, scale)
        if (pairs.isEmpty()) {
            PptPanel(p, Modifier.fillMaxWidth()) {
                Text(
                    "这个游戏场景还没有配对数据。可以点右上角编辑场景，或重新生成本课。",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    fontSize = scale.bodySp.sp,
                    lineHeight = (scale.bodySp * 1.6f).sp,
                    color = p.softInk,
                )
            }
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            CognaraIcon("game", size = 19.dp, tint = p.accent)
            Spacer(Modifier.width(8.dp))
            Text(
                "点选配对：先点左边，再点右边的搭档",
                fontSize = scale.bodySp.sp,
                fontWeight = FontWeight.Bold,
                color = p.ink,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${matched.size} / ${pairs.size}",
                fontFamily = FontFamily.Serif,
                fontSize = (scale.bodySp + 3f).sp,
                fontWeight = FontWeight.ExtraBold,
                color = p.accent,
            )
        }
        PptProgressBar(matched.size.toFloat() / pairs.size, p)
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
                        shakeTrigger = if (wrongRight == pairIndex) mistakes else 0,
                        onClick = {
                            val left = selectedLeft
                            if (!done && left != null) {
                                if (left == pairIndex) {
                                    matchedEncoded = encodeMatched(matched + pairIndex)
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
            Box {
            Box(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(p.success.copy(alpha = 0.10f))
                    .border(1.dp, p.success.copy(alpha = 0.4f), RoundedCornerShape(12.dp)),
            ) {
                Column(
                    Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "全部配对成功！失误 $mistakes 次，得分 ${(pairs.size - mistakes).coerceAtLeast(0)} / ${pairs.size}，已记入复习记录。",
                        fontSize = scale.bodySp.sp,
                        lineHeight = (scale.bodySp * 1.6f).sp,
                        fontWeight = FontWeight.Bold,
                        color = p.ink,
                    )
                    OutlinedButton(onClick = {
                        matchedEncoded = encodeMatched(emptySet())
                        selectedLeft = null
                        mistakes = 0
                        wrongRight = null
                        reported = false
                    }) { Text("再玩一次") }
                }
            }
            ConfettiBurst(
                trigger = "game-done-${scene.id}-$mistakes",
                modifier = Modifier.matchParentSize(),
            )
            }
        } else if (mistakes > 0) {
            Text(
                "已失误 $mistakes 次，继续加油",
                fontSize = scale.smallSp.sp,
                color = p.softInk,
            )
        }
    }
    }
}

@Composable
private fun LinearProgressCompat(fraction: Float) {
    PptProgressBar(fraction, pptPalette(), height = 7.dp)
}

/** state: 0 idle, 1 selected, 2 matched, 3 wrong flash */
@Composable
private fun GameCard(text: String, state: Int, shakeTrigger: Int = 0, onClick: () -> Unit) {
    val p = pptPalette()
    val target = when (state) {
        1 -> p.accent.copy(alpha = if (p.darkSlide) 0.20f else 0.10f)
        2 -> p.success.copy(alpha = 0.12f)
        3 -> p.error.copy(alpha = 0.10f)
        else -> p.panel
    }
    val container by animateColorAsState(target, tween(280), label = "gameCardBg")
    val cardScale by animateFloatAsState(
        when (state) {
            1 -> 1.035f
            2 -> 0.985f
            else -> 1f
        },
        spring(dampingRatio = 0.62f, stiffness = 380f),
        label = "gameCardScale",
    )
    ShakeBox(trigger = shakeTrigger) {
        Box(
            Modifier.fillMaxWidth()
                .graphicsLayer { scaleX = cardScale; scaleY = cardScale }
                .clip(RoundedCornerShape(9.dp))
                .background(container)
                .border(
                    if (state == 0) 1.dp else 1.6.dp,
                    when (state) {
                        1 -> p.accent
                        2 -> p.success
                        3 -> p.error
                        else -> p.hairline
                    },
                    RoundedCornerShape(9.dp),
                )
                .semantics {
                    contentDescription = text + when (state) {
                        1 -> "，已选中"
                        2 -> "，已配对"
                        3 -> "，配对错误"
                        else -> ""
                    }
                    role = Role.Button
                    this.selected = state == 1 || state == 2
                }
                .clickable { onClick() },
        ) {
            Row(
                Modifier.heightIn(min = 54.dp)
                    .padding(horizontal = 13.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.width(4.dp).heightIn(min = 26.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            when (state) {
                                1 -> p.accent
                                2 -> p.success
                                3 -> p.error
                                else -> p.hairline
                            },
                        ),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    color = if (state == 2) p.softInk else p.ink,
                    fontWeight = if (state == 1) FontWeight.Bold else FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (state == 2) {
                    PopCheck(trigger = true, size = 15.dp)
                } else if (state == 3) {
                    CognaraIcon("close", size = 18.dp, tint = p.error)
                }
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
    // Fling inertia: release a fast drag and the model keeps turning,
    // easing out. Velocity only applies shortly after the finger lifts
    // so it never fights an active drag.
    var velYaw by remember(kind) { mutableFloatStateOf(0f) }
    var velPitch by remember(kind) { mutableFloatStateOf(0f) }
    var lastGestureAt by remember(kind) { mutableStateOf(0L) }
    val displayZoom = smoothed(zoom)
    LaunchedEffect(kind) {
        var last = withFrameMillis { it }
        while (true) {
            val now = withFrameMillis { it }
            val dt = (now - last).coerceIn(0L, 64L)
            last = now
            if (!autoRotate && now - lastGestureAt > 90L &&
                (kotlin.math.abs(velYaw) > 0.0004f || kotlin.math.abs(velPitch) > 0.0004f)
            ) {
                yaw += velYaw * dt
                pitch = (pitch + velPitch * dt).coerceIn(-1.35f, 1.35f)
                val decay = kotlin.math.exp(-dt / 420f)
                velYaw *= decay
                velPitch *= decay
            }
        }
    }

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
                        // 1:1 under the finger; velocity is remembered
                        // for the inertia glide after release.
                        yaw += pan.x * 0.008f
                        pitch = (pitch + pan.y * 0.008f).coerceIn(-1.35f, 1.35f)
                        velYaw = pan.x * 0.008f / 16f
                        velPitch = pan.y * 0.008f / 16f
                        lastGestureAt = System.currentTimeMillis()
                        if (gestureZoom != 1f) {
                            zoom = (zoom * gestureZoom).coerceIn(0.45f, 2.4f)
                        }
                    }
                },
        ) {
            val centerX = size.width / 2f
            val centerY = size.height / 2f
            val scale = minOf(size.width, size.height) * 0.34f * displayZoom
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
                velYaw = 0f
                velPitch = 0f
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
    // Drawn curves ease to slider values; readouts keep raw values.
    val animatedValues = spec.variables.associate { variable ->
        variable.name to smoothed(values[variable.name] ?: variable.value.toFloat())
    }
    val vars: Map<String, Double> = animatedValues.mapValues { it.value.toDouble() }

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
                drawPath(path, palette[index % palette.size], style = Stroke(width = 5f, cap = StrokeCap.Round))
            }
            // marked points
            compiledPoints.forEach { (_, xExpr, yExpr) ->
                if (xExpr == null || yExpr == null) return@forEach
                val x = xExpr.eval(vars)
                val y = yExpr.eval(vars)
                if (x.isFinite() && y.isFinite() &&
                    x in spec.xMin..spec.xMax && y in spec.yMin..spec.yMax
                ) {
                    drawCircle(palette[3].copy(alpha = 0.22f), 19f, Offset(px(x), py(y)))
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
    val p = pptPalette()
    val enter = remember(action) { Animatable(0.92f) }
    LaunchedEffect(action) {
        enter.animateTo(1f, spring(dampingRatio = 0.65f, stiffness = 300f))
    }
    Box(
        Modifier.fillMaxWidth()
            .graphicsLayer {
                scaleX = enter.value
                scaleY = enter.value
                alpha = ((enter.value - 0.92f) / 0.08f).coerceIn(0f, 1f)
            }
            .clip(RoundedCornerShape(12.dp))
            .background(p.bg)
            .border(1.dp, p.hairline, RoundedCornerShape(12.dp)),
    ) {
        Row(Modifier.fillMaxWidth()) {
            Box(
                Modifier.width(6.dp).heightIn(min = 104.dp)
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(p.warm, p.accent2),
                        ),
                    ),
            )
        Row(
            Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier.size(48.dp).clip(CircleShape)
                    .background(p.warm.copy(alpha = 0.16f))
                    .border(1.6.dp, p.warm.copy(alpha = 0.65f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                CognaraIcon("search", size = 22.dp, tint = p.warm)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "放大看这里 · %.1f×".format(action.scale),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                    color = p.warm,
                )
                Text(
                    focusText.ifBlank { action.text }
                        .ifBlank {
                            if (action.bulletIndex >= 0) "要点 ${action.bulletIndex + 1}"
                            else "舞台这个位置"
                        },
                    fontSize = 21.sp,
                    lineHeight = 29.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = p.ink,
                )
            }
        }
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
    val p = pptPalette()
    val stroke = p.error
    Box(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(p.bg)
            .border(1.dp, p.hairline, RoundedCornerShape(12.dp)),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CognaraIcon("edit", size = 18.dp, tint = stroke)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (action.text.isNotBlank()) {
                    Text(
                        action.text,
                        fontSize = 16.sp,
                        lineHeight = 23.sp,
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
                    drawPath(path, stroke, style = Stroke(width = 4f, cap = StrokeCap.Round))
                }
                if (action.bulletIndex >= 0) {
                    Text(
                        "批注要点 ${action.bulletIndex + 1}",
                        fontSize = 11.5.sp,
                        color = p.faint,
                    )
                }
            }
        }
    }
}

/**
 * Instant vote card: tap an option, see your choice highlighted and
 * the AI classmates' leanings as animated distribution bars (a
 * deterministic示意 split seeded by the question, labelled as such).
 * Changing your vote re-balances the bars.
 */
@Composable
fun ActionPollCard(action: ClassroomAction.Poll) {
    var voted by rememberSaveable(action.question, action.options) {
        mutableStateOf<Int?>(null)
    }
    val p = pptPalette()
    // Deterministic classmate leanings: same question, same split.
    val baseWeights = remember(action.question, action.options) {
        action.options.indices.map { index ->
            val seed = (action.question.hashCode() * 31 + index * 7919) and 0xFFFF
            1f + (seed % 100) / 38f
        }
    }
    val weights = baseWeights.mapIndexed { index, weight ->
        if (voted == index) weight + 1.6f else weight
    }
    val totalWeight = weights.sum().coerceAtLeast(0.01f)
    Box(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(p.bg)
            .border(1.dp, p.hairline, RoundedCornerShape(12.dp)),
    ) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CognaraIcon("hand", size = 18.dp, tint = p.accent)
                Spacer(Modifier.width(8.dp))
                Text(
                    "举手表决",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.6.sp,
                    color = p.accent,
                    modifier = Modifier.weight(1f),
                )
                // The classmates are in the room too.
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    listOf("小满", "阿澈", "团团").forEach { name ->
                        PersonaAvatar(name, 26.dp, raisedHand = voted != null)
                    }
                }
            }
            Text(
                action.question,
                fontSize = 17.sp,
                lineHeight = 25.sp,
                fontWeight = FontWeight.Bold,
                color = p.ink,
            )
            action.options.forEachIndexed { index, option ->
                val chosen = voted == index
                val share = weights[index] / totalWeight
                val barFraction by animateFloatAsState(
                    if (voted == null) 0f else share,
                    tween(650, easing = FastOutSlowInEasing),
                    label = "pollBar",
                )
                val optionBg by animateColorAsState(
                    if (chosen) p.accent else p.panel,
                    tween(280),
                    label = "pollOptionBg",
                )
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(optionBg)
                        .border(
                            1.dp,
                            if (chosen) p.accent else p.hairline,
                            RoundedCornerShape(8.dp),
                        )
                        .heightIn(min = 52.dp)
                        .semantics {
                            contentDescription = "选项 ${'A' + index}：$option" +
                                if (voted != null) "，同学倾向 ${(share * 100).toInt()}%" else ""
                            role = Role.RadioButton
                            this.selected = chosen
                        }
                        .clickable { voted = index }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${'A' + index}. $option",
                            fontSize = 15.5.sp,
                            lineHeight = 23.sp,
                            fontWeight = if (chosen) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (chosen) Color.White else p.ink,
                            modifier = Modifier.weight(1f),
                        )
                        if (voted != null) {
                            Text(
                                "${(share * 100).toInt()}%",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (chosen) Color.White else p.accent,
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        if (chosen) {
                            CognaraIcon("check", size = 18.dp, tint = Color.White)
                        }
                    }
                    if (voted != null) {
                        Box(
                            Modifier.fillMaxWidth().height(6.dp)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (chosen) {
                                        Color.White.copy(alpha = 0.35f)
                                    } else {
                                        p.hairline
                                    },
                                ),
                        ) {
                            Box(
                                Modifier.fillMaxWidth(barFraction.coerceIn(0f, 1f))
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (chosen) Color.White else p.accent,
                                    ),
                            )
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = voted != null,
                enter = expandVertically(tween(320, easing = FastOutSlowInEasing)) +
                    fadeIn(tween(260)),
                exit = shrinkVertically(tween(200)) + fadeOut(tween(160)),
            ) {
                Text(
                    "你选了 ${'A' + (voted ?: 0)}，可以改选；条形是 AI 同学的倾向（示意）。想一想为什么选它。",
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                    color = p.softInk,
                )
            }
        }
    }
}

/**
 * Thinking countdown card; auto-starts when the action executes so it
 * stays in sync with the classroom sequencer, with pause / reset.
 * A ring drains smoothly, turns warm in the last five seconds, and
 * lands with a check. No sound.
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
    val p = pptPalette()
    val urgent = running && remaining in 1..5
    val ringColor = if (urgent || remaining <= 0) p.error else p.accent
    val animatedFraction by animateFloatAsState(
        fraction,
        tween(950, easing = LinearEasing),
        label = "timerRing",
    )
    val pulse = if (urgent) {
        val transition = rememberInfiniteTransition(label = "timerPulse")
        val value by transition.animateFloat(
            initialValue = 1f,
            targetValue = 1.07f,
            animationSpec = infiniteRepeatable(
                tween(480, easing = FastOutSlowInEasing),
                RepeatMode.Reverse,
            ),
            label = "timerPulseScale",
        )
        value
    } else {
        1f
    }
    Box(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(p.bg)
            .border(1.dp, p.hairline, RoundedCornerShape(12.dp)),
    ) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(
                    Modifier.size(96.dp)
                        .graphicsLayer { scaleX = pulse; scaleY = pulse }
                        .semantics {
                            contentDescription = "${action.label}，还剩 $remaining 秒"
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.size(96.dp)) {
                        val stroke = size.minDimension * 0.09f
                        val inset = stroke / 2f + 2f
                        val arcSize = androidx.compose.ui.geometry.Size(
                            size.width - inset * 2f,
                            size.height - inset * 2f,
                        )
                        drawArc(
                            p.hairline,
                            startAngle = -90f, sweepAngle = 360f, useCenter = false,
                            topLeft = Offset(inset, inset), size = arcSize,
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                        if (animatedFraction > 0f) {
                            drawArc(
                                ringColor,
                                startAngle = -90f,
                                sweepAngle = 360f * animatedFraction,
                                useCenter = false,
                                topLeft = Offset(inset, inset), size = arcSize,
                                style = Stroke(width = stroke, cap = StrokeCap.Round),
                            )
                        }
                    }
                    if (remaining <= 0) {
                        PopCheck(trigger = true, size = 26.dp)
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "%d:%02d".format(remaining / 60, remaining % 60),
                            fontFamily = FontFamily.Serif,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (urgent) p.error else p.ink,
                        )
                        Text(
                            if (running) "思考中" else "已暂停",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp,
                            color = p.faint,
                        )
                        }
                    }
                }
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                    CognaraIcon("clock", size = 18.dp, tint = p.accent)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        action.label,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.ink,
                    )
                    }
                    Text(
                        when {
                            remaining <= 0 -> "时间到，把你的想法说出来吧。"
                            urgent -> "快收尾了，整理一下你的答案。"
                            running -> "先独立想一想，不用急着出声。"
                            else -> "计时暂停，准备好再继续。"
                        },
                        fontSize = 14.sp,
                        lineHeight = 22.sp,
                        color = p.softInk,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        if (remaining <= 0) remaining = action.seconds
                        running = !running
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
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
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) { Text("重置") }
            }
        }
    }
}
