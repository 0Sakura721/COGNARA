package com.cognara.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 幻灯片 PPT 母版与版式库（v0.11.0 复刻 OpenMAIC 的真 PPT 观感）。
 *
 * 设计语言对标 PowerPoint / Keynote 模板，而不是手机卡片列表：
 * - 页面是一张完整的幻灯片：16:9 白底（深色主题下为深色主题底，
 *   标题页恒为深蓝母版），顶部标题区（眉题 + 大标题 + 装饰线与色块），
 *   中部内容区，底部页脚（课程名 + 页码）。
 * - 内容直接排在页面上：要点带方形标记与发丝分隔线，不再套一层层卡片；
 *   数据、公式、图表、图示各自有专门的版式区块。
 * - 字号层级按演示文稿走：标题 23-34sp、正文 15-17sp、页脚 10.5sp，
 *   随舞台宽度分档放大；留白按页面边距（20-44dp）而不是卡片内边距。
 * - 幻灯片配色自成一对（浅色页配深墨、深色页配浅墨），只借主题的
 *   点缀色与纸面色调，深浅绝不串色。
 *
 * 页脚的课程名与页码由 [LocalSlideFooter] 注入（课堂舞台提供），
 * 未注入时回退到版式自带的左下文案与右下页型标签。
 */

data class SlideStat(val value: String, val label: String, val note: String = "")

data class SlideStep(val title: String, val body: String = "")

/** 页脚信息：课程名（左）与页码（右），由课堂舞台通过组合局部注入。 */
data class SlideFooterInfo(
    val courseTitle: String = "",
    val pageLabel: String = "",
)

val LocalSlideFooter = compositionLocalOf { SlideFooterInfo() }

/**
 * 幻灯片自有配色：页面底、墨色、点缀与面板成对出现，
 * 不直接拿 App 的卡片色拼页面，避免浅色页上出现深色块或反之。
 */
internal data class PptPalette(
    val bg: Color,
    val bgSoft: Color,
    val panel: Color,
    val ink: Color,
    val softInk: Color,
    val faint: Color,
    val hairline: Color,
    val accent: Color,
    val accent2: Color,
    val warm: Color,
    val onAccent: Color,
    val success: Color,
    val error: Color,
    val darkSlide: Boolean,
)

@Composable
internal fun pptPalette(darkMaster: Boolean = false): PptPalette {
    val t = cognaraTokens()
    return when {
        darkMaster -> PptPalette(
            bg = CognaraBrand.deep,
            bgSoft = CognaraBrand.deepSoft,
            panel = Color.White.copy(alpha = 0.07f),
            ink = Color(0xFFF5F7FF),
            softInk = Color(0xFFC3CBE8),
            faint = Color(0xFF8B96BE),
            hairline = Color.White.copy(alpha = 0.16f),
            accent = CognaraBrand.lavender,
            accent2 = CognaraBrand.violet,
            warm = CognaraBrand.star,
            onAccent = CognaraBrand.deep,
            success = Color(0xFF5AD6A2),
            error = Color(0xFFFF9D94),
            darkSlide = true,
        )
        t.dark -> PptPalette(
            bg = t.paper,
            bgSoft = t.card,
            panel = t.card,
            ink = t.ink,
            softInk = t.softInk,
            faint = t.softInk.copy(alpha = 0.72f),
            hairline = t.hairline,
            accent = t.accent,
            accent2 = CognaraBrand.lavender,
            warm = t.warm,
            onAccent = t.onAccent,
            success = Color(0xFF5AD6A2),
            error = Color(0xFFFF9D94),
            darkSlide = true,
        )
        else -> PptPalette(
            bg = Color.White,
            bgSoft = t.paper,
            panel = Color(0xFFF5F7FC),
            ink = t.ink,
            softInk = t.softInk,
            faint = t.softInk.copy(alpha = 0.78f),
            hairline = Color(0xFFE2E7F1),
            accent = t.accent,
            accent2 = CognaraBrand.violet,
            warm = t.warm,
            onAccent = t.onAccent,
            success = Color(0xFF1E8A4C),
            error = Color(0xFFC93A32),
            darkSlide = false,
        )
    }
}

/** 按舞台宽度分档的排版尺度：窄屏保可读，宽屏按真 PPT 放大。 */
internal data class PptScale(
    val widthDp: Float,
    val padH: Dp,
    val padTop: Dp,
    val padBottom: Dp,
    val titleSp: Float,
    val leadSp: Float,
    val bodySp: Float,
    val smallSp: Float,
    val wide: Boolean,
)

internal fun pptScale(width: Dp): PptScale {
    val w = width.value
    return when {
        w >= 760f -> PptScale(w, 44.dp, 34.dp, 26.dp, 34f, 18f, 17f, 13f, true)
        w >= 560f -> PptScale(w, 34.dp, 28.dp, 22.dp, 29f, 17f, 16f, 12.5f, true)
        w >= 430f -> PptScale(w, 26.dp, 24.dp, 20.dp, 25f, 16f, 15.5f, 12f, false)
        else -> PptScale(w, 21.dp, 21.dp, 18.dp, 23f, 15.5f, 15f, 11.5f, false)
    }
}

private val PptPageShape = RoundedCornerShape(14.dp)

/** 母版装饰：右上星环、右下色块切角与顶部渐变细线，克制不抢内容。 */
@Composable
private fun PptMasterDecor(p: PptPalette, strong: Boolean = false) {
    Canvas(Modifier.fillMaxSize()) {
        val ring = if (p.darkSlide) p.accent else p.accent2
        val c = Offset(size.width * 0.965f, -size.height * 0.10f)
        drawCircle(
            ring.copy(alpha = if (strong) 0.30f else 0.14f),
            size.height * 0.46f, c, style = Stroke(width = 1.6f),
        )
        drawCircle(
            ring.copy(alpha = if (strong) 0.20f else 0.09f),
            size.height * 0.33f, c, style = Stroke(width = 1.3f),
        )
        // 右下角斜切色块：模板母版常见的几何收尾。
        val blockW = size.width * 0.16f
        val blockH = size.height * 0.085f
        val path = Path().apply {
            moveTo(size.width - blockW, size.height)
            lineTo(size.width - blockW * 0.45f, size.height - blockH)
            lineTo(size.width, size.height - blockH)
            lineTo(size.width, size.height)
            close()
        }
        drawPath(
            path,
            Brush.horizontalGradient(
                listOf(p.accent.copy(alpha = if (strong) 0.85f else 0.55f), p.accent2.copy(alpha = if (strong) 0.85f else 0.55f)),
            ),
        )
        if (p.darkSlide) {
            val stars = listOf(0.84f to 0.16f, 0.93f to 0.30f, 0.76f to 0.08f, 0.89f to 0.48f)
            stars.forEachIndexed { i, (fx, fy) ->
                val pos = Offset(size.width * fx, size.height * fy)
                val rad = if (i == 0) 3.2f else 2.1f
                drawCircle(CognaraBrand.star.copy(alpha = 0.9f), rad, pos)
                drawLine(
                    CognaraBrand.star.copy(alpha = 0.55f),
                    Offset(pos.x - rad * 2.6f, pos.y), Offset(pos.x + rad * 2.6f, pos.y), 1.2f,
                )
                drawLine(
                    CognaraBrand.star.copy(alpha = 0.55f),
                    Offset(pos.x, pos.y - rad * 2.6f), Offset(pos.x, pos.y + rad * 2.6f), 1.2f,
                )
            }
        }
    }
    // 顶部母版细线：左端点缀色渐入发丝线。
    Box(Modifier.fillMaxWidth().height(3.dp)) {
        Row(Modifier.fillMaxSize()) {
            Box(
                Modifier.width(72.dp).fillMaxHeight()
                    .background(Brush.horizontalGradient(listOf(p.accent, p.accent2))),
            )
            Box(Modifier.weight(1f).fillMaxHeight().background(p.hairline.copy(alpha = 0.55f)))
        }
    }
}

/**
 * 版式画布：一张严格 16:9 的幻灯片页。
 * [dark] 为真时恒用深蓝标题母版；否则跟随主题深浅（浅色白底、深色主题底）。
 */
@Composable
fun SlideCanvas(
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    content: @Composable () -> Unit,
) {
    val p = pptPalette(darkMaster = dark)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(PptPageShape)
            .background(
                if (dark) {
                    Brush.linearGradient(
                        listOf(CognaraBrand.deep, CognaraBrand.deepSoft, CognaraBrand.violet.copy(alpha = 0.42f)),
                    )
                } else {
                    Brush.verticalGradient(listOf(p.bg, p.bgSoft.copy(alpha = 0.55f)))
                },
            )
            .border(1.dp, p.hairline, PptPageShape),
    ) {
        PptMasterDecor(p, strong = dark)
        content()
    }
}

/** 眉题：小色块 + 大写感标签，PPT 标题区的第一行。 */
@Composable
internal fun PptKicker(text: String, p: PptPalette) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier.size(width = 16.dp, height = 5.dp).clip(RoundedCornerShape(2.dp))
                .background(Brush.horizontalGradient(listOf(p.accent, p.accent2))),
        )
        Text(
            text,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.8.sp,
            color = p.accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 顶部标题区：眉题、左对齐大标题、装饰线（渐变短线 + 全宽发丝线）。
 * 标题用粗无衬线，是演示文稿的标题字体感；衬线只留给引文与公式。
 */
@Composable
internal fun PptHeader(
    title: String,
    kicker: String,
    p: PptPalette,
    scale: PptScale,
    trailing: String = "",
) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                if (kicker.isNotBlank()) PptKicker(kicker, p)
            }
            if (trailing.isNotBlank()) {
                Text(
                    trailing,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.2.sp,
                    color = p.faint,
                    maxLines = 1,
                )
            }
        }
        Text(
            title,
            fontSize = scale.titleSp.sp,
            lineHeight = (scale.titleSp * 1.24f).sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.3).sp,
            color = p.ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.width(46.dp).height(4.dp).clip(RoundedCornerShape(2.dp))
                    .background(Brush.horizontalGradient(listOf(p.accent, p.accent2, p.warm))),
            )
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f).height(1.dp).background(p.hairline))
        }
    }
}

/** 页脚：发丝线之上，左课程名、右页码，中间留白，字号克制。 */
@Composable
internal fun PptFooter(
    left: String,
    right: String,
    p: PptPalette,
) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(p.hairline))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(6.dp).clip(CircleShape)
                    .background(Brush.linearGradient(listOf(p.accent, p.accent2))),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                left,
                fontSize = 10.5.sp,
                lineHeight = 14.sp,
                color = p.faint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (right.isNotBlank()) {
                Text(
                    right,
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.faint,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * PPT 舞台：所有场景共用的幻灯片页框。
 *
 * 页面最小高度为宽度的 9/16（真 16:9）；内容更密时页面向下生长，
 * 页脚始终钉在页底。宽屏下内容按 16:9 排布，窄屏下保住可读字号，
 * 而不是把整页等比缩成看不清的小图。
 */
@Composable
internal fun PptStage(
    title: String = "",
    kicker: String = "",
    headerTrailing: String = "",
    footerLeft: String = "",
    footerRight: String = "",
    darkMaster: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable (PptScale, PptPalette) -> Unit,
) {
    val p = pptPalette(darkMaster = darkMaster)
    val footerInfo = LocalSlideFooter.current
    val left = footerInfo.courseTitle.ifBlank { footerLeft }.ifBlank { "COGNARA 互动课堂" }
    val right = footerInfo.pageLabel.ifBlank { footerRight }
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val scale = pptScale(maxWidth)
        val minPageHeight = maxWidth * 9f / 16f
        Box(
            Modifier.fillMaxWidth()
                .heightIn(min = minPageHeight)
                .clip(PptPageShape)
                .background(
                    if (darkMaster) {
                        Brush.linearGradient(
                            listOf(CognaraBrand.deep, CognaraBrand.deepSoft, CognaraBrand.violet.copy(alpha = 0.42f)),
                        )
                    } else {
                        Brush.verticalGradient(listOf(p.bg, p.bgSoft.copy(alpha = 0.5f)))
                    },
                )
                .border(1.dp, p.hairline, PptPageShape),
        ) {
            Box(Modifier.matchParentSize()) { PptMasterDecor(p, strong = darkMaster) }
            Column(
                Modifier.fillMaxWidth()
                    .padding(
                        start = scale.padH,
                        end = scale.padH,
                        top = scale.padTop,
                        bottom = scale.padBottom + 30.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (title.isNotBlank()) {
                    PptHeader(title, kicker, p, scale, trailing = headerTrailing)
                }
                content(scale, p)
            }
            Box(
                Modifier.align(Alignment.BottomStart).fillMaxWidth()
                    .padding(start = scale.padH, end = scale.padH, bottom = scale.padBottom - 4.dp),
            ) {
                PptFooter(left, right, p)
            }
        }
    }
}

/** 导语段：标题区之下的第一段话，比正文大一号、墨色稍淡。 */
@Composable
internal fun PptLead(text: String, p: PptPalette, scale: PptScale) {
    Text(
        text,
        fontSize = scale.leadSp.sp,
        lineHeight = (scale.leadSp * 1.62f).sp,
        color = p.softInk,
    )
}

/** 「概念：解释」拆成粗体词头与正文，要点行与图示节点共用。 */
internal fun pptHeadSplit(text: String): Pair<String?, String> {
    val parts = text.split("：", ":", limit = 2)
    return if (parts.size == 2 && parts[0].trim().length in 1..14) {
        parts[0].trim() to parts[1].trim()
    } else {
        null to text
    }
}

/**
 * PPT 要点行：方形标记 + 词头加粗 + 正文，行间发丝线分隔，
 * 不套卡片。聚光时整行浮起一层浅色底与左侧色条，其余行变淡；
 * 高亮、划线、圈选是老师在页面上做的标记，动画滑入。
 */
@Composable
internal fun PptBulletRow(
    bullet: String,
    index: Int,
    p: PptPalette,
    scale: PptScale,
    spotlighted: Boolean = false,
    dimmed: Boolean = false,
    marked: Boolean = false,
    underlined: Boolean = false,
    circled: Boolean = false,
    numbered: Boolean = false,
    showDivider: Boolean = true,
) {
    val targetBg = when {
        spotlighted -> p.accent.copy(alpha = if (p.darkSlide) 0.16f else 0.09f)
        marked -> p.warm.copy(alpha = 0.16f)
        else -> Color.Transparent
    }
    val rowBg by animateColorAsState(targetBg, tween(300), label = "pptBulletBg")
    val rowAlpha by animateFloatAsState(
        if (dimmed) 0.45f else 1f, tween(320), label = "pptBulletAlpha",
    )
    val underlineFraction by animateFloatAsState(
        if (underlined) 0.88f else 0f,
        tween(520, easing = FastOutSlowInEasing),
        label = "pptBulletUnderline",
    )
    val (head, bodyText) = pptHeadSplit(bullet)
    Column(
        Modifier.fillMaxWidth()
            .graphicsLayer { alpha = rowAlpha }
            .clip(RoundedCornerShape(8.dp))
            .background(rowBg)
            .then(
                if (circled) {
                    Modifier.border(1.6.dp, p.warm, RoundedCornerShape(8.dp))
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            if (spotlighted) {
                Box(
                    Modifier.padding(top = 1.dp).size(20.dp).clip(CircleShape)
                        .background(p.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    CognaraIcon("target", size = 12.dp, tint = p.onAccent)
                }
                Spacer(Modifier.width(10.dp))
            } else if (numbered) {
                Text(
                    "${index + 1}".padStart(2, '0'),
                    fontSize = scale.smallSp.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = p.accent,
                    modifier = Modifier.padding(top = 2.dp).width(26.dp),
                )
            } else {
                Box(
                    Modifier.padding(top = 7.dp).size(8.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    if (marked) p.warm else p.accent,
                                    if (marked) p.warm else p.accent2,
                                ),
                            ),
                        ),
                )
                Spacer(Modifier.width(12.dp))
            }
            Text(
                buildAnnotatedString {
                    if (head != null) {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                            append(head)
                            append("：")
                        }
                    }
                    append(bodyText)
                },
                fontSize = scale.bodySp.sp,
                lineHeight = (scale.bodySp * 1.55f).sp,
                color = p.ink,
                modifier = Modifier.weight(1f),
            )
            if (circled) {
                Spacer(Modifier.width(6.dp))
                CognaraIcon("spark", size = 15.dp, tint = p.warm)
            }
        }
        if (underlineFraction > 0.01f) {
            Box(
                Modifier.padding(start = 30.dp).fillMaxWidth(underlineFraction).height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(p.warm),
            )
        }
    }
    if (showDivider) {
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(1.dp)
                .background(p.hairline.copy(alpha = 0.75f)),
        )
    }
}

/** 公式区：页面下部的居中公式带，衬线大字 + 顶部点缀线。 */
@Composable
internal fun PptFormulaBand(
    formula: String,
    p: PptPalette,
    scale: PptScale,
    label: String = "公式",
) {
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(p.accent.copy(alpha = if (p.darkSlide) 0.14f else 0.07f))
            .border(1.dp, p.accent.copy(alpha = 0.28f), RoundedCornerShape(10.dp)),
    ) {
        Box(
            Modifier.fillMaxWidth().height(3.dp)
                .background(Brush.horizontalGradient(listOf(p.accent, p.accent2, p.warm))),
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                color = p.accent,
            )
            Spacer(Modifier.width(16.dp))
            Text(
                formula,
                fontFamily = FontFamily.Serif,
                fontSize = (scale.bodySp + 5f).sp,
                lineHeight = (scale.bodySp + 11f).sp,
                fontWeight = FontWeight.Bold,
                color = p.ink,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(16.dp))
            CognaraIcon("spark", size = 17.dp, tint = p.accent)
        }
    }
}

/** 数据块：顶部色线、大数字、标签与说明，是 PPT 数据页的基本单元。 */
@Composable
internal fun PptStatBlock(
    stat: SlideStat,
    p: PptPalette,
    scale: PptScale,
    barFraction: Float? = null,
    spotlighted: Boolean = false,
    dimmed: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val blockAlpha by animateFloatAsState(
        if (dimmed) 0.45f else 1f, tween(320), label = "pptStatAlpha",
    )
    Column(
        modifier
            .graphicsLayer { alpha = blockAlpha }
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (spotlighted) p.accent.copy(alpha = if (p.darkSlide) 0.16f else 0.09f)
                else Color.Transparent,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            Modifier.width(34.dp).height(4.dp).clip(RoundedCornerShape(2.dp))
                .background(Brush.horizontalGradient(listOf(p.accent, p.accent2))),
        )
        Text(
            stat.value,
            fontFamily = FontFamily.Serif,
            fontSize = (scale.titleSp + 4f).sp,
            lineHeight = (scale.titleSp + 10f).sp,
            fontWeight = FontWeight.ExtraBold,
            color = p.accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            stat.label,
            fontSize = scale.bodySp.sp,
            lineHeight = (scale.bodySp * 1.45f).sp,
            fontWeight = FontWeight.SemiBold,
            color = p.ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (stat.note.isNotBlank()) {
            Text(
                stat.note,
                fontSize = scale.smallSp.sp,
                lineHeight = (scale.smallSp * 1.55f).sp,
                color = p.softInk,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (barFraction != null) {
            Spacer(Modifier.height(2.dp))
            PptProgressBar(barFraction, p, height = 6.dp)
        }
    }
}

/** 细进度条：轨道发丝色、填充渐变，测验与数据页共用。 */
@Composable
internal fun PptProgressBar(fraction: Float, p: PptPalette, height: Dp = 6.dp) {
    val animated by animateFloatAsState(
        fraction.coerceIn(0f, 1f),
        tween(560, easing = FastOutSlowInEasing),
        label = "pptProgress",
    )
    Box(
        Modifier.fillMaxWidth().height(height)
            .clip(RoundedCornerShape(3.dp))
            .background(p.hairline.copy(alpha = 0.8f)),
    ) {
        if (animated > 0f) {
            Box(
                Modifier.fillMaxWidth(animated).height(height)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Brush.horizontalGradient(listOf(p.accent, p.accent2))),
            )
        }
    }
}

/** 内容面板：图表、仿真、图示的承载区，浅底 + 发丝边 + 小圆角。 */
@Composable
internal fun PptPanel(
    p: PptPalette,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(p.panel)
            .border(1.dp, p.hairline, RoundedCornerShape(12.dp)),
    ) { content() }
}

/** 面板小标题行：图标 + 标签 + 右侧说明。 */
@Composable
internal fun PptPanelHeader(
    icon: String,
    label: String,
    p: PptPalette,
    trailing: String = "",
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CognaraIcon(icon, size = 16.dp, tint = p.accent)
        Spacer(Modifier.width(8.dp))
        Text(
            label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            color = p.ink,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (trailing.isNotBlank()) {
            Text(trailing, fontSize = 11.5.sp, color = p.faint, maxLines = 1)
        }
    }
}

// ---------------------------------------------------------------------
// 七种版式：标题页 / 要点页 / 双栏页 / 图文页 / 数据页 / 引用页 / 步骤页
// 每种都是完整的一页：标题区 + 内容区 + 页脚，严格 16:9。
// ---------------------------------------------------------------------

/** 标题页：深蓝母版、大标题左对齐、装饰线、副标题与页脚。 */
@Composable
fun SlideTitleLayout(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String = "COGNARA 互动课堂",
    subtitle: String = "",
    footer: String = "",
) {
    val p = pptPalette(darkMaster = true)
    val footerInfo = LocalSlideFooter.current
    SlideCanvas(modifier = modifier, dark = true) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val scale = pptScale(maxWidth)
            Column(
                Modifier.fillMaxSize()
                    .padding(horizontal = scale.padH, vertical = scale.padTop - 4.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CognaraBrandMark(size = 34.dp, onDark = true)
                    Spacer(Modifier.width(12.dp))
                    PptKicker(eyebrow, p)
                }
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        title,
                        fontSize = (scale.titleSp + if (scale.wide) 12f else 5f).sp,
                        lineHeight = (scale.titleSp + if (scale.wide) 20f else 12f).sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.4).sp,
                        color = Color.White,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.width(64.dp).height(5.dp).clip(RoundedCornerShape(3.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(CognaraBrand.blue, CognaraBrand.violet, CognaraBrand.star),
                                    ),
                                ),
                        )
                        Spacer(Modifier.width(12.dp))
                        Box(Modifier.width(120.dp).height(1.dp).background(Color.White.copy(alpha = 0.28f)))
                    }
                    if (subtitle.isNotBlank()) {
                        Text(
                            subtitle,
                            fontSize = (scale.leadSp + 1f).sp,
                            lineHeight = (scale.leadSp * 1.65f).sp,
                            color = Color.White.copy(alpha = 0.84f),
                            maxLines = if (scale.wide) 3 else 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                PptFooter(
                    left = footerInfo.courseTitle.ifBlank { footer }.ifBlank { "COGNARA 互动课堂" },
                    right = footerInfo.pageLabel.ifBlank { "标题页" },
                    p = p,
                )
            }
        }
    }
}

/** 要点页：标题区 + 带标记的要点列表，行间发丝线，无卡片。 */
@Composable
fun SlideBulletLayout(
    title: String,
    bullets: List<String>,
    modifier: Modifier = Modifier,
    eyebrow: String = "要点",
    icon: String = "check",
) {
    val p = pptPalette()
    val footerInfo = LocalSlideFooter.current
    SlideCanvas(modifier = modifier) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val scale = pptScale(maxWidth)
            val slideMaxHeight = maxHeight
            Column(
                Modifier.fillMaxSize()
                    .padding(horizontal = scale.padH, vertical = scale.padTop - 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                PptHeader(title, eyebrow, p, scale, trailing = "${bullets.size} 条要点")
                val visibleBullets = bullets.take(
                    (((slideMaxHeight.value - 150f) / 44f).toInt()).coerceIn(2, 5),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    visibleBullets.forEachIndexed { index, item ->
                        PptBulletRow(
                            bullet = item,
                            index = index,
                            p = p,
                            scale = scale,
                            showDivider = index < visibleBullets.size - 1,
                        )
                    }
                }
                PptFooter(
                    left = footerInfo.courseTitle.ifBlank { "COGNARA 互动课堂" },
                    right = footerInfo.pageLabel.ifBlank { "要点页" },
                    p = p,
                )
            }
        }
    }
}

/** 双栏页：标题区 + 左右内容槽 + 中间发丝分隔与栏顶色线。 */
@Composable
fun SlideTwoColumnLayout(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String = "",
    left: @Composable () -> Unit,
    right: @Composable () -> Unit,
) {
    val p = pptPalette()
    val footerInfo = LocalSlideFooter.current
    SlideCanvas(modifier = modifier) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val scale = pptScale(maxWidth)
            Column(
                Modifier.fillMaxSize()
                    .padding(horizontal = scale.padH, vertical = scale.padTop - 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                PptHeader(title, eyebrow.ifBlank { "双栏" }, p, scale)
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            Modifier.width(30.dp).height(4.dp).clip(RoundedCornerShape(2.dp))
                                .background(p.accent),
                        )
                        left()
                    }
                    Box(Modifier.width(1.dp).fillMaxHeight().background(p.hairline))
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            Modifier.width(30.dp).height(4.dp).clip(RoundedCornerShape(2.dp))
                                .background(p.accent2),
                        )
                        right()
                    }
                }
                PptFooter(
                    left = footerInfo.courseTitle.ifBlank { "COGNARA 互动课堂" },
                    right = footerInfo.pageLabel.ifBlank { "双栏页" },
                    p = p,
                )
            }
        }
    }
}

/** 图文页：标题区通栏，下方文字与图形面板左右排布，可镜像。 */
@Composable
fun SlideImageTextLayout(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    eyebrow: String = "",
    bullets: List<String> = emptyList(),
    imageOnRight: Boolean = true,
    image: @Composable () -> Unit,
) {
    val p = pptPalette()
    val footerInfo = LocalSlideFooter.current
    SlideCanvas(modifier = modifier) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val scale = pptScale(maxWidth)
            Column(
                Modifier.fillMaxSize()
                    .padding(horizontal = scale.padH, vertical = scale.padTop - 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                PptHeader(title, eyebrow.ifBlank { "图文" }, p, scale)
                Row(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    val textBlock: @Composable () -> Unit = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (body.isNotBlank()) {
                                Text(
                                    body,
                                    fontSize = scale.leadSp.sp,
                                    lineHeight = (scale.leadSp * 1.62f).sp,
                                    color = p.softInk,
                                    maxLines = 6,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            bullets.take(4).forEachIndexed { index, item ->
                                PptBulletRow(
                                    bullet = item,
                                    index = index,
                                    p = p,
                                    scale = scale,
                                    showDivider = index < minOf(bullets.size, 4) - 1,
                                )
                            }
                        }
                    }
                    val imageBlock: @Composable () -> Unit = {
                        PptPanel(p, Modifier.fillMaxSize()) {
                            Column(Modifier.fillMaxSize()) {
                                Box(
                                    Modifier.weight(1f).fillMaxWidth().padding(14.dp),
                                    contentAlignment = Alignment.Center,
                                ) { image() }
                                Row(
                                    Modifier.fillMaxWidth()
                                        .background(p.accent.copy(alpha = if (p.darkSlide) 0.16f else 0.08f))
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CognaraIcon("image", size = 14.dp, tint = p.accent)
                                    Spacer(Modifier.width(7.dp))
                                    Text(
                                        "图示",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.sp,
                                        color = p.accent,
                                    )
                                }
                            }
                        }
                    }
                    if (imageOnRight) {
                        Box(Modifier.weight(1.12f).fillMaxHeight()) { textBlock() }
                        Box(Modifier.weight(1f).fillMaxHeight()) { imageBlock() }
                    } else {
                        Box(Modifier.weight(1f).fillMaxHeight()) { imageBlock() }
                        Box(Modifier.weight(1.12f).fillMaxHeight()) { textBlock() }
                    }
                }
                PptFooter(
                    left = footerInfo.courseTitle.ifBlank { "COGNARA 互动课堂" },
                    right = footerInfo.pageLabel.ifBlank { "图文页" },
                    p = p,
                )
            }
        }
    }
}

/** 数据页：标题区 + 大数字数据块横排，百分比自带条形。 */
@Composable
fun SlideDataLayout(
    title: String,
    stats: List<SlideStat>,
    modifier: Modifier = Modifier,
    eyebrow: String = "关键数据",
    caption: String = "",
) {
    val p = pptPalette()
    val footerInfo = LocalSlideFooter.current
    SlideCanvas(modifier = modifier) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val scale = pptScale(maxWidth)
            Column(
                Modifier.fillMaxSize()
                    .padding(horizontal = scale.padH, vertical = scale.padTop - 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                PptHeader(title, eyebrow, p, scale)
                Row(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    stats.take(4).forEach { stat ->
                        val percent = stat.value.trim()
                            .removeSuffix("%").removeSuffix("％")
                            .toFloatOrNull()
                            ?.takeIf { stat.value.contains('%') || stat.value.contains('％') }
                        PptStatBlock(
                            stat = stat,
                            p = p,
                            scale = scale,
                            barFraction = percent?.let { (it / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (caption.isNotBlank()) {
                    Text(
                        caption,
                        fontSize = scale.smallSp.sp,
                        lineHeight = (scale.smallSp * 1.6f).sp,
                        color = p.softInk,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                PptFooter(
                    left = footerInfo.courseTitle.ifBlank { "COGNARA 互动课堂" },
                    right = footerInfo.pageLabel.ifBlank { "数据页" },
                    p = p,
                )
            }
        }
    }
}

/** 引用页：大引号、衬线引文居中、出处与页脚，左侧色块压阵。 */
@Composable
fun SlideQuoteLayout(
    quote: String,
    modifier: Modifier = Modifier,
    attribution: String = "",
    eyebrow: String = "引言",
) {
    val p = pptPalette()
    val footerInfo = LocalSlideFooter.current
    SlideCanvas(modifier = modifier) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val scale = pptScale(maxWidth)
            Row(Modifier.fillMaxSize()) {
                Box(
                    Modifier.width(10.dp).fillMaxHeight()
                        .background(Brush.verticalGradient(listOf(p.accent, p.accent2, p.warm))),
                )
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .padding(horizontal = scale.padH, vertical = scale.padTop - 4.dp),
                ) {
                    PptKicker(eyebrow, p)
                    Column(
                        Modifier.weight(1f).fillMaxWidth()
                            .padding(horizontal = if (scale.wide) 40.dp else 8.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            "“",
                            fontFamily = FontFamily.Serif,
                            fontSize = 54.sp,
                            lineHeight = 40.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = p.accent,
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            quote,
                            fontFamily = FontFamily.Serif,
                            fontStyle = FontStyle.Italic,
                            fontSize = (scale.titleSp + 2f).sp,
                            lineHeight = (scale.titleSp * 1.5f).sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.ink,
                            textAlign = TextAlign.Center,
                            maxLines = 5,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(18.dp))
                        Box(
                            Modifier.width(46.dp).height(4.dp).clip(RoundedCornerShape(2.dp))
                                .background(Brush.horizontalGradient(listOf(p.accent, p.warm))),
                        )
                        if (attribution.isNotBlank()) {
                            Spacer(Modifier.height(12.dp))
                            Text(
                                attribution,
                                fontSize = scale.bodySp.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.softInk,
                            )
                        }
                    }
                    PptFooter(
                        left = footerInfo.courseTitle.ifBlank { "COGNARA 互动课堂" },
                        right = footerInfo.pageLabel.ifBlank { "引用页" },
                        p = p,
                    )
                }
            }
        }
    }
}

/**
 * 步骤页：宽屏横向流程（编号圆 + 连接线），窄屏纵向时间线。
 * 最多 5 步，步骤之间有明确的先后视觉。
 */
@Composable
fun SlideStepsLayout(
    title: String,
    steps: List<SlideStep>,
    modifier: Modifier = Modifier,
    eyebrow: String = "步骤",
) {
    val p = pptPalette()
    val footerInfo = LocalSlideFooter.current
    SlideCanvas(modifier = modifier) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val scale = pptScale(maxWidth)
            val slideMaxHeight = maxHeight
            Column(
                Modifier.fillMaxSize()
                    .padding(horizontal = scale.padH, vertical = scale.padTop - 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                PptHeader(title, eyebrow, p, scale, trailing = "共 ${steps.size} 步")
                if (scale.wide) {
                    Row(
                        Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        steps.take(5).forEachIndexed { index, step ->
                            Column(
                                Modifier.weight(1f).fillMaxHeight(),
                                verticalArrangement = Arrangement.spacedBy(9.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier.size(36.dp).clip(CircleShape)
                                            .background(Brush.linearGradient(listOf(p.accent, p.accent2))),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            "${index + 1}",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color.White,
                                        )
                                    }
                                    if (index < minOf(steps.size, 5) - 1) {
                                        Spacer(Modifier.width(8.dp))
                                        Box(Modifier.weight(1f).height(2.dp).background(p.hairline))
                                        CognaraIcon("chevron_right", size = 15.dp, tint = p.faint)
                                    }
                                }
                                Text(
                                    step.title,
                                    fontSize = scale.bodySp.sp,
                                    lineHeight = (scale.bodySp * 1.45f).sp,
                                    fontWeight = FontWeight.Bold,
                                    color = p.ink,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (step.body.isNotBlank()) {
                                    Text(
                                        step.body,
                                        fontSize = scale.smallSp.sp,
                                        lineHeight = (scale.smallSp * 1.6f).sp,
                                        color = p.softInk,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    val visibleSteps = steps.take(
                        (((slideMaxHeight.value - 150f) / 56f).toInt()).coerceIn(2, 5),
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        visibleSteps.forEachIndexed { index, step ->
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(
                                        Modifier.size(32.dp).clip(CircleShape)
                                            .background(Brush.linearGradient(listOf(p.accent, p.accent2))),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            "${index + 1}",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color.White,
                                        )
                                    }
                                    if (index < visibleSteps.size - 1) {
                                        Box(Modifier.width(2.dp).height(20.dp).background(p.hairline))
                                    }
                                }
                                Column(
                                    Modifier.weight(1f).padding(top = 3.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        step.title,
                                        fontSize = scale.bodySp.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = p.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (step.body.isNotBlank()) {
                                        Text(
                                            step.body,
                                            fontSize = scale.smallSp.sp,
                                            lineHeight = (scale.smallSp * 1.55f).sp,
                                            color = p.softInk,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                PptFooter(
                    left = footerInfo.courseTitle.ifBlank { "COGNARA 互动课堂" },
                    right = footerInfo.pageLabel.ifBlank { "步骤页" },
                    p = p,
                )
            }
        }
    }
}
