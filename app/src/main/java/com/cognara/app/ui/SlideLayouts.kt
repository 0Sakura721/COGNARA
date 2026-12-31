package com.cognara.app.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 幻灯片版式模板库：供 SceneRenderers 后续按场景类型调用。
 * 统一 16:9 画布、品牌星环装饰、排版层级与间距；深浅主题自动适配。
 * 所有版式均为纯展示组件，不持有状态、不拦截点击。
 */

data class SlideStat(val value: String, val label: String, val note: String = "")

data class SlideStep(val title: String, val body: String = "")

/** 版式画布：16:9、细边框、纸面渐变底与右上星环装饰。 */
@Composable
fun SlideCanvas(
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    content: @Composable () -> Unit,
) {
    val t = cognaraTokens()
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(shape)
            .background(
                if (dark) {
                    Brush.linearGradient(listOf(CognaraBrand.deep, CognaraBrand.deepSoft, CognaraBrand.violet.copy(alpha = 0.55f)))
                } else {
                    Brush.linearGradient(
                        listOf(
                            t.card,
                            t.accentSoft.copy(alpha = if (t.dark) 0.55f else 0.45f),
                            t.paper,
                        ),
                    )
                },
            )
            .border(1.dp, if (dark) Color.White.copy(alpha = 0.16f) else t.hairline, shape),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val ringColor = if (dark) CognaraBrand.lavender else t.brandViolet
            val c = Offset(size.width * 0.92f, size.height * 0.06f)
            drawCircle(ringColor.copy(alpha = 0.16f), size.height * 0.42f, c, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.6f))
            drawCircle(ringColor.copy(alpha = 0.12f), size.height * 0.30f, c, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.4f))
            val stars = listOf(0.86f to 0.20f, 0.95f to 0.34f, 0.78f to 0.10f, 0.90f to 0.52f)
            stars.forEachIndexed { i, (fx, fy) ->
                val pos = Offset(size.width * fx, size.height * fy)
                val rad = if (i == 0) 3.4f else 2.2f
                drawCircle(CognaraBrand.star.copy(alpha = 0.9f), rad, pos)
                drawLine(CognaraBrand.star.copy(alpha = 0.6f), Offset(pos.x - rad * 2.6f, pos.y), Offset(pos.x + rad * 2.6f, pos.y), 1.3f)
                drawLine(CognaraBrand.star.copy(alpha = 0.6f), Offset(pos.x, pos.y - rad * 2.6f), Offset(pos.x, pos.y + rad * 2.6f), 1.3f)
            }
        }
        content()
    }
}

@Composable
private fun SlideEyebrow(text: String, dark: Boolean = false) {
    val t = cognaraTokens()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        CognaraIcon("spark", size = 13.dp, tint = CognaraBrand.star)
        Text(
            text,
            style = AtelierTheme.text.eyebrow,
            color = if (dark) CognaraBrand.lavender else t.accent,
            maxLines = 1,
        )
    }
}

/** 标题页：深蓝星环底、大标题、副标题与页脚。 */
@Composable
fun SlideTitleLayout(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String = "COGNARA 互动课堂",
    subtitle: String = "",
    footer: String = "",
) {
    SlideCanvas(modifier = modifier, dark = true) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 34.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CognaraBrandMark(size = 38.dp, onDark = true)
                Spacer(Modifier.width(12.dp))
                SlideEyebrow(eyebrow, dark = true)
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    title,
                    style = AtelierTheme.text.displaySmall.copy(fontSize = 38.sp, lineHeight = 46.sp),
                    color = Color.White,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Box(
                    Modifier.width(56.dp).height(4.dp).clip(RoundedCornerShape(50))
                        .background(Brush.horizontalGradient(listOf(CognaraBrand.blue, CognaraBrand.violet, CognaraBrand.star))),
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        subtitle,
                        style = AtelierTheme.text.bodyLarge,
                        color = Color.White.copy(alpha = 0.82f),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (footer.isNotBlank()) {
                Text(footer, style = AtelierTheme.text.labelMedium, color = Color.White.copy(alpha = 0.62f))
            } else {
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

/** 双栏页：左右内容槽 + 中间发丝分隔。 */
@Composable
fun SlideTwoColumnLayout(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String = "",
    left: @Composable () -> Unit,
    right: @Composable () -> Unit,
) {
    val t = cognaraTokens()
    SlideCanvas(modifier = modifier) {
        Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (eyebrow.isNotBlank()) SlideEyebrow(eyebrow)
            Text(title, style = AtelierTheme.text.headlineSmall, color = t.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Box(Modifier.weight(1f).fillMaxHeight()) { left() }
                Box(Modifier.width(1.dp).fillMaxHeight().background(t.hairline))
                Box(Modifier.weight(1f).fillMaxHeight()) { right() }
            }
        }
    }
}

/** 图文页：文字与图形/图片槽左右排布，可镜像。 */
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
    val t = cognaraTokens()
    SlideCanvas(modifier = modifier) {
        Row(
            Modifier.fillMaxSize().padding(28.dp),
            horizontalArrangement = Arrangement.spacedBy(22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val textBlock: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (eyebrow.isNotBlank()) SlideEyebrow(eyebrow)
                    Text(title, style = AtelierTheme.text.headlineSmall, color = t.ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    if (body.isNotBlank()) {
                        Text(body, style = AtelierTheme.text.bodyMedium, color = t.softInk, maxLines = 6, overflow = TextOverflow.Ellipsis)
                    }
                    bullets.take(4).forEach { item ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                            Box(Modifier.padding(top = 7.dp).size(6.dp).clip(CircleShape).background(t.accent))
                            Text(item, style = AtelierTheme.text.bodyMedium, color = t.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            if (imageOnRight) {
                Box(Modifier.weight(1.15f)) { textBlock() }
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp))
                        .background(t.paper).border(1.dp, t.hairline, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center,
                ) { image() }
            } else {
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp))
                        .background(t.paper).border(1.dp, t.hairline, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center,
                ) { image() }
                Box(Modifier.weight(1.15f)) { textBlock() }
            }
        }
    }
}

/** 数据卡页：2-4 个大数字指标卡横排。 */
@Composable
fun SlideDataLayout(
    title: String,
    stats: List<SlideStat>,
    modifier: Modifier = Modifier,
    eyebrow: String = "关键数据",
    caption: String = "",
) {
    val t = cognaraTokens()
    SlideCanvas(modifier = modifier) {
        Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SlideEyebrow(eyebrow)
            Text(title, style = AtelierTheme.text.headlineSmall, color = t.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                stats.take(4).forEach { stat ->
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(t.card)
                            .border(1.dp, t.hairline, RoundedCornerShape(16.dp))
                            .padding(horizontal = 16.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            stat.value,
                            style = AtelierTheme.text.statValue.copy(fontSize = 30.sp, lineHeight = 36.sp),
                            color = t.accent,
                            maxLines = 1,
                        )
                        Text(stat.label, style = AtelierTheme.text.labelLarge, color = t.ink, maxLines = 2)
                        if (stat.note.isNotBlank()) {
                            Text(stat.note, style = AtelierTheme.text.bodySmall, color = t.softInk, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            if (caption.isNotBlank()) {
                Text(caption, style = AtelierTheme.text.bodySmall, color = t.softInk, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** 引用页：大引号、衬线引文与出处。 */
@Composable
fun SlideQuoteLayout(
    quote: String,
    modifier: Modifier = Modifier,
    attribution: String = "",
    eyebrow: String = "引言",
) {
    val t = cognaraTokens()
    SlideCanvas(modifier = modifier) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CognaraIcon("quote", size = 34.dp, tint = t.brandViolet)
            Spacer(Modifier.height(16.dp))
            Text(
                quote,
                style = AtelierTheme.text.headlineSmall.copy(lineHeight = 34.sp),
                color = t.ink,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(18.dp))
            Box(
                Modifier.width(44.dp).height(3.dp).clip(RoundedCornerShape(50))
                    .background(Brush.horizontalGradient(listOf(t.accent, CognaraBrand.star))),
            )
            if (attribution.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(attribution, style = AtelierTheme.text.labelLarge, color = t.softInk)
            }
        }
    }
}

/** 步骤页：编号圆点 + 连接线纵向流程（最多 5 步）。 */
@Composable
fun SlideStepsLayout(
    title: String,
    steps: List<SlideStep>,
    modifier: Modifier = Modifier,
    eyebrow: String = "步骤",
) {
    val t = cognaraTokens()
    SlideCanvas(modifier = modifier) {
        Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SlideEyebrow(eyebrow)
            Text(title, style = AtelierTheme.text.headlineSmall, color = t.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                steps.take(5).forEachIndexed { index, step ->
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
                        Box(
                            Modifier.size(34.dp).clip(CircleShape)
                                .background(Brush.linearGradient(listOf(t.accent, t.brandViolet))),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "${index + 1}",
                                style = AtelierTheme.text.labelLarge,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(step.title, style = AtelierTheme.text.titleMedium, color = t.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (step.body.isNotBlank()) {
                                Text(step.body, style = AtelierTheme.text.bodySmall, color = t.softInk, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 要点页：图标要点列表（最多 5 条），可选右侧要点计数徽标。 */
@Composable
fun SlideBulletLayout(
    title: String,
    bullets: List<String>,
    modifier: Modifier = Modifier,
    eyebrow: String = "要点",
    icon: String = "check",
) {
    val t = cognaraTokens()
    SlideCanvas(modifier = modifier) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val compact = maxWidth < 560.dp
            Column(
                Modifier.fillMaxSize().padding(if (compact) 22.dp else 30.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SlideEyebrow(eyebrow)
                        Text(title, style = AtelierTheme.text.headlineSmall, color = t.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    TintPill("${bullets.size} 条要点", icon = "list")
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    bullets.take(5).forEach { item ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(t.card)
                                .border(1.dp, t.hairline, RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AtelierIconTile(icon, size = 34.dp)
                            Text(
                                item,
                                style = AtelierTheme.text.bodyLarge,
                                color = t.ink,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
