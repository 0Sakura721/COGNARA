package com.cognara.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cognara.app.data.Course
import kotlin.math.cos
import kotlin.math.sin

/**
 * Atelier 交互弹性原语：按下立即缩放反馈，松开弹簧回弹。
 * 不消费事件、不阻塞点击，严格遵守零点击延迟约定。
 */
@Composable
fun Modifier.pressSpring(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = 0.96f,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
        label = "pressScale",
    )
    return this.scale(scale)
}

/** 页面骨架：顶部页眉（眉标 + 大标题 + 副标题 + 右侧操作） */
@Composable
fun AtelierHeader(
    eyebrow: String,
    title: String,
    subtitle: String,
    trailing: @Composable (() -> Unit)? = null,
) {
    val t = cognaraTokens()
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CognaraIcon("spark", size = 13.dp, tint = t.star)
                Spacer(Modifier.width(7.dp))
                Text(
                    eyebrow,
                    style = AtelierTheme.text.eyebrow,
                    color = t.accent,
                )
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier.weight(1f).height(1.dp)
                        .background(Brush.horizontalGradient(listOf(t.hairline, Color.Transparent))),
                )
            }
            Text(
                title,
                style = AtelierTheme.text.headlineMedium,
                color = t.ink,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    style = AtelierTheme.text.bodyMedium,
                    color = t.softInk,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            Box(Modifier.padding(top = 4.dp)) { trailing() }
        }
    }
}

/** 纸面卡片：无边框阴影，1dp 发丝细线，克制圆角 */
@Composable
fun PaperCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = cognaraTokens().card,
    content: @Composable () -> Unit,
) {
    val t = cognaraTokens()
    // No background color animation: card text switches theme
    // instantly, and an animated background lagged behind it during a
    // theme change (dark text on a still-dark card and vice versa).
    val shape = RoundedCornerShape(20.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val elevation = if (t.dark) 1.dp else 3.dp
    val base = if (onClick != null) {
        modifier
            .fillMaxWidth()
            .pressSpring(interactionSource = interactionSource, pressedScale = 0.985f)
            .shadow(elevation, shape, clip = false, ambientColor = t.shadowTint, spotColor = t.shadowTint)
            .clip(shape)
            .background(containerColor)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .border(1.dp, t.hairline, shape)
    } else {
        modifier
            .fillMaxWidth()
            .shadow(elevation, shape, clip = false, ambientColor = t.shadowTint, spotColor = t.shadowTint)
            .clip(shape)
            .background(containerColor)
            .border(1.dp, t.hairline, shape)
    }
    Box(base) { content() }
}

@Composable
fun TintPill(
    text: String,
    modifier: Modifier = Modifier,
    icon: String? = null,
    container: Color = cognaraTokens().accentSoft,
    contentColor: Color = cognaraTokens().onAccentSoft,
) {
    val bg by animateColorAsState(container, tween(240), label = "pillBg")
    val fg by animateColorAsState(contentColor, tween(240), label = "pillFg")
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) {
            CognaraIcon(icon, size = 12.dp, tint = fg)
        }
        Text(
            text,
            style = AtelierTheme.text.labelMedium,
            color = fg,
            maxLines = 1,
        )
    }
}

/** 圆形矢量按钮：48dp 最小触控目标，立即响应点击 */
@Composable
fun AtelierIconButton(
    icon: String,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    dark: Boolean = false,
    enabled: Boolean = true,
    compact: Boolean = false,
    containerColor: Color? = null,
    contentColor: Color? = null,
) {
    val t = cognaraTokens()
    val bg = when {
        !enabled -> t.paper
        containerColor != null -> containerColor
        dark -> t.accent
        active -> t.accentSoft
        else -> Color.Transparent
    }
    val fg = when {
        !enabled -> t.softInk.copy(alpha = 0.55f)
        contentColor != null -> contentColor
        dark -> t.onAccent
        active -> t.onAccentSoft
        else -> t.ink
    }
    val animatedBg by animateColorAsState(bg, tween(200), label = "iconBtnBg")
    val animatedFg by animateColorAsState(fg, tween(200), label = "iconBtnFg")
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(48.dp)
            .pressSpring(interactionSource = interactionSource, enabled = enabled, pressedScale = 0.9f)
            .clip(CircleShape)
            .background(animatedBg)
            .semantics {
                contentDescription = label
                role = Role.Button
                selected = active
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
            ) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        CognaraIcon(icon, size = 20.dp, tint = animatedFg)
    }
}

@Composable
fun AtelierPrimaryButton(
    text: String,
    icon: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val t = cognaraTokens()
    val bg = if (enabled) t.accent else t.accentSoft
    val fg = if (enabled) t.onAccent else t.softInk
    val animatedBg by animateColorAsState(bg, tween(240), label = "primaryBg")
    val animatedFg by animateColorAsState(fg, tween(240), label = "primaryFg")
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .heightIn(min = 52.dp)
            .pressSpring(interactionSource = interactionSource, enabled = enabled)
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (enabled) {
                    Brush.horizontalGradient(listOf(animatedBg, t.brandViolet))
                } else {
                    Brush.horizontalGradient(listOf(animatedBg, animatedBg))
                },
            )
            .semantics {
                contentDescription = text
                role = Role.Button
            }
            .clickable(interactionSource = interactionSource, indication = null, enabled = enabled) { onClick() }
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(18.dp), color = animatedFg, strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
        } else if (icon != null) {
            CognaraIcon(icon, size = 18.dp, tint = animatedFg)
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text,
            style = AtelierTheme.text.titleSmall,
            color = animatedFg,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

enum class AtelierButtonShape { Rounded, Pill, Plain }

@Composable
fun AtelierSecondaryButton(
    text: String,
    icon: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    active: Boolean = false,
    compact: Boolean = false,
    shape: AtelierButtonShape = AtelierButtonShape.Rounded,
) {
    val t = cognaraTokens()
    val bg = when {
        shape == AtelierButtonShape.Plain && !active -> Color.Transparent
        active -> t.accentSoft
        else -> t.card
    }
    val fg = if (!enabled) t.softInk.copy(alpha = 0.55f) else if (active) t.onAccentSoft else t.ink
    val corner = when (shape) {
        AtelierButtonShape.Rounded -> RoundedCornerShape(14.dp)
        AtelierButtonShape.Pill -> RoundedCornerShape(50)
        AtelierButtonShape.Plain -> RoundedCornerShape(50)
    }
    val animatedBg by animateColorAsState(bg, tween(220), label = "secBg")
    val animatedFg by animateColorAsState(fg, tween(220), label = "secFg")
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .pressSpring(interactionSource = interactionSource, enabled = enabled)
            .clip(corner)
            .background(animatedBg)
            .then(
                if (shape == AtelierButtonShape.Plain && !active) {
                    Modifier
                } else {
                    Modifier.border(1.dp, if (active) t.accent.copy(alpha = 0.35f) else t.hairline, corner)
                },
            )
            .semantics {
                contentDescription = text
                role = Role.Button
                selected = active
            }
            .clickable(interactionSource = interactionSource, indication = null, enabled = enabled) { onClick() }
            .padding(
                horizontal = if (compact) 8.dp else if (shape == AtelierButtonShape.Pill) 12.dp else 16.dp,
                vertical = if (compact) 8.dp else 12.dp,
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            CognaraIcon(icon, size = if (compact) 15.dp else 16.dp, tint = animatedFg)
            Spacer(Modifier.width(if (compact) 5.dp else 7.dp))
        }
        Text(
            text,
            style = if (compact) AtelierTheme.text.labelMedium else AtelierTheme.text.labelLarge,
            color = animatedFg,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
fun AtelierTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    leadingIcon: String? = null,
    minLines: Int = 1,
    maxLines: Int = if (minLines > 1) 8 else 1,
    singleLine: Boolean = minLines == 1 && maxLines == 1,
    isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    val t = cognaraTokens()
    val shape = RoundedCornerShape(16.dp)
    var focused by remember { mutableStateOf(false) }
    val borderColor by animateColorAsState(
        when {
            isError -> AtelierTheme.colors.error
            focused -> t.accent
            else -> t.hairline
        },
        tween(180),
        label = "fieldBorder",
    )
    val textStyle: TextStyle = AtelierTheme.text.bodyLarge.copy(color = t.ink)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label != null) {
            Text(label, style = AtelierTheme.text.labelMedium, color = t.softInk)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(if (focused) t.card else t.paper)
                .border(if (focused) 1.5.dp else 1.dp, borderColor, shape)
                .padding(horizontal = 14.dp, vertical = if (singleLine) 12.dp else 11.dp),
            verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
        ) {
            if (leadingIcon != null) {
                CognaraIcon(leadingIcon, size = 20.dp, tint = t.softInk)
                Spacer(Modifier.width(10.dp))
            }
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) {
                    Text(
                        placeholder,
                        style = textStyle.copy(color = t.softInk),
                        maxLines = if (singleLine) 1 else maxLines,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
                    textStyle = textStyle,
                    singleLine = singleLine,
                    minLines = minLines,
                    maxLines = maxLines,
                    keyboardOptions = keyboardOptions,
                    cursorBrush = SolidColor(t.accent),
                )
            }
        }
    }
}

@Composable
fun AtelierSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val t = cognaraTokens()
    val fraction by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
        label = "switchFraction",
    )
    val track by animateColorAsState(
        if (checked) t.accent else t.softInk.copy(alpha = 0.28f),
        tween(200),
        label = "switchTrack",
    )
    val thumb by animateColorAsState(
        if (checked) t.onAccent else t.card,
        tween(200),
        label = "switchThumb",
    )
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = AtelierTheme.text.titleSmall, color = t.ink)
            if (subtitle.isNotBlank()) {
                Text(subtitle, style = AtelierTheme.text.bodySmall, color = t.softInk)
            }
        }
        Spacer(Modifier.width(12.dp))
        // 48dp touch target around the 46x28 visual track.
        Box(
            modifier = Modifier
                .width(52.dp)
                .height(48.dp)
                .toggleable(
                    value = checked,
                    role = Role.Switch,
                    onValueChange = onChange,
                )
                .semantics {
                    contentDescription = title
                    selected = checked
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            val thumbOffset by animateDpAsState(
                targetValue = if (checked) 21.dp else 3.dp,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
                label = "switchThumbOffset",
            )
            Box(
                Modifier
                    .width(46.dp)
                    .height(28.dp)
                    .clip(RoundedCornerShape(50))
                    .background(track),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    Modifier
                        .padding(start = thumbOffset)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(thumb),
                )
            }
        }
    }
}

/**
 * 纸面几何书封：纯 Canvas 绘制的版画风封面（等高线 / 网格圆规 / 抛物线轨迹 / 星轨），
 * 每个课程由 coverSeed 决定图样家族与主色。
 */
@Composable
fun AtelierCoverArt(
    seed: Int,
    typeLabel: String,
    modifier: Modifier = Modifier,
) {
    val t = cognaraTokens()
    val accent = coverAccent(seed)
    val family = ((seed % 4) + 4) % 4
    val coverColors = listOf(accent, t.brandViolet)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.linearGradient(
                    listOf(
                        coverColors[0].copy(alpha = if (t.dark) 0.34f else 0.16f),
                        coverColors[1].copy(alpha = if (t.dark) 0.30f else 0.13f),
                        t.paper,
                    ),
                ),
            )
            .clearAndSetSemantics { },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val stroke = Stroke(width = 1.6f)
            val faint = accent.copy(alpha = 0.22f)
            val strong = accent.copy(alpha = 0.78f)
            // 星光点缀（品牌星环意象，位置由 seed 确定性散布）
            val starColor = if (t.dark) CognaraBrand.star else CognaraBrand.violet
            for (i in 0 until 7) {
                val fx = ((seed * 37 + i * 53) % 90 + 5) / 100f
                val fy = ((seed * 17 + i * 29) % 70 + 12) / 100f
                val cx = w * fx
                val cy = h * fy
                val rad = if (i % 3 == 0) 3.2f else 2f
                drawCircle(starColor.copy(alpha = 0.75f), rad, Offset(cx, cy))
                if (i % 3 == 0) {
                    drawLine(starColor.copy(alpha = 0.55f), Offset(cx - rad * 2.6f, cy), Offset(cx + rad * 2.6f, cy), 1.3f)
                    drawLine(starColor.copy(alpha = 0.55f), Offset(cx, cy - rad * 2.6f), Offset(cx, cy + rad * 2.6f), 1.3f)
                }
            }
            when (family) {
                0 -> {
                    // 同心圆规
                    val c = Offset(w * 0.80f, h * 0.54f)
                    for (i in 1..7) {
                        drawCircle(
                            color = if (i == 4) strong else faint,
                            radius = i * h * 0.13f,
                            center = c,
                            style = stroke,
                        )
                    }
                    drawLine(accent.copy(alpha = 0.5f), Offset(c.x - h * 1.1f, c.y), Offset(c.x + h * 1.1f, c.y), 1.2f)
                    drawLine(accent.copy(alpha = 0.5f), Offset(c.x, 0f), Offset(c.x, h), 1.2f)
                    drawCircle(accent, h * 0.06f, c)
                }
                1 -> {
                    // 抛物线与网格
                    val step = w / 10f
                    var gx = 0f
                    while (gx <= w) {
                        drawLine(faint.copy(alpha = 0.16f), Offset(gx, 0f), Offset(gx, h), 1f)
                        gx += step
                    }
                    val path = Path()
                    var started = false
                    var px = w * 0.25f
                    while (px <= w * 1.05f) {
                        val u = (px - w * 0.7f) / w
                        val py = h * (0.18f + u * u * 3.2f)
                        if (!started) { path.moveTo(px, py); started = true } else path.lineTo(px, py)
                        px += 6f
                    }
                    drawPath(path, strong, style = Stroke(width = 3f))
                    drawCircle(accent, h * 0.05f, Offset(w * 0.7f, h * 0.18f))
                }
                2 -> {
                    // 正弦波与刻度
                    val mid = h * 0.56f
                    drawLine(accent.copy(alpha = 0.35f), Offset(0f, mid), Offset(w, mid), 1.4f)
                    val path = Path()
                    var x = 0f
                    while (x <= w) {
                        val y = mid - sin(x / w * Math.PI.toFloat() * 4f) * h * 0.26f
                        if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                        x += 4f
                    }
                    drawPath(path, strong, style = Stroke(width = 3f))
                    val path2 = Path()
                    x = 0f
                    while (x <= w) {
                        val y = mid - sin(x / w * Math.PI.toFloat() * 2f) * h * 0.16f
                        if (x == 0f) path2.moveTo(x, y) else path2.lineTo(x, y)
                        x += 4f
                    }
                    drawPath(path2, faint, style = Stroke(width = 2f))
                }
                else -> {
                    // 星轨节点
                    val center = Offset(w * 0.74f, h * 0.52f)
                    drawCircle(faint, h * 0.62f, center, style = stroke)
                    drawCircle(faint, h * 0.40f, center, style = stroke)
                    for (i in 0 until 6) {
                        val a = i * (Math.PI.toFloat() * 2f / 6f) - 0.4f
                        val p = Offset(center.x + cos(a) * h * 0.62f, center.y + sin(a) * h * 0.62f)
                        drawLine(faint, center, p, 1.4f)
                        drawCircle(if (i % 2 == 0) accent else accent.copy(alpha = 0.4f), h * 0.055f, p)
                    }
                    drawCircle(accent, h * 0.09f, center)
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.clip(RoundedCornerShape(6.dp))
                    .background(t.card)
                    .border(1.dp, t.hairline, RoundedCornerShape(6.dp))
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            ) {
                Text(typeLabel, style = AtelierTheme.text.labelSmall, color = t.ink)
            }
        }
    }
}

/** 图标磁贴：渐变软底 + 真实矢量图标，列表/入口统一规格。 */
@Composable
fun AtelierIconTile(
    icon: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    tint: Color = cognaraTokens().accent,
) {
    val t = cognaraTokens()
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.32f))
            .background(
                Brush.linearGradient(
                    listOf(t.accentSoft, t.brandViolet.copy(alpha = if (t.dark) 0.30f else 0.14f)),
                ),
            )
            .border(1.dp, t.hairline, RoundedCornerShape(size * 0.32f)),
        contentAlignment = Alignment.Center,
    ) {
        CognaraIcon(icon, size = size * 0.52f, tint = tint)
    }
}

/**
 * 精致空状态：Canvas 星环插画 + 标题 + 说明 + 可选行动按钮。
 * [icon] 决定中央图形，其余星轨/星光由品牌色统一绘制。
 */
@Composable
fun AtelierEmptyState(
    icon: String,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    actionIcon: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val t = cognaraTokens()
    PaperCard(modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.matchParentSize()) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val r = size.minDimension / 2f
                    drawCircle(t.accentSoft.copy(alpha = 0.65f), r * 0.92f, c)
                    drawCircle(t.accent.copy(alpha = 0.20f), r * 0.92f, c, style = Stroke(width = 1.4f))
                    // 倾斜星环
                    val ring = Path().apply {
                        addOval(
                            androidx.compose.ui.geometry.Rect(
                                c.x - r * 0.98f, c.y - r * 0.38f,
                                c.x + r * 0.98f, c.y + r * 0.38f,
                            ),
                        )
                    }
                    drawPath(ring, t.brandViolet.copy(alpha = 0.55f), style = Stroke(width = 2.2f))
                    // 星光
                    listOf(
                        Offset(c.x + r * 0.66f, c.y - r * 0.62f) to 4f,
                        Offset(c.x - r * 0.74f, c.y - r * 0.34f) to 3f,
                        Offset(c.x + r * 0.44f, c.y + r * 0.70f) to 2.6f,
                        Offset(c.x - r * 0.52f, c.y + r * 0.58f) to 2.2f,
                    ).forEach { (pos, rad) ->
                        drawCircle(t.star, rad, pos)
                        drawLine(t.star.copy(alpha = 0.7f), Offset(pos.x - rad * 2.4f, pos.y), Offset(pos.x + rad * 2.4f, pos.y), 1.4f)
                        drawLine(t.star.copy(alpha = 0.7f), Offset(pos.x, pos.y - rad * 2.4f), Offset(pos.x, pos.y + rad * 2.4f), 1.4f)
                    }
                }
                Box(
                    Modifier.size(56.dp).clip(CircleShape).background(t.card)
                        .border(1.dp, t.hairline, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    CognaraIcon(icon, size = 28.dp, tint = t.accent)
                }
            }
            Text(title, style = AtelierTheme.text.titleMedium, color = t.ink)
            Text(
                body,
                style = AtelierTheme.text.bodyMedium,
                color = t.softInk,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(4.dp))
                AtelierPrimaryButton(text = actionLabel, icon = actionIcon, onClick = onAction)
            }
        }
    }
}

/** shimmer 骨架块：横向流光，颜色随主题派生，深浅不串。 */
@Composable
fun AtelierShimmerBox(
    modifier: Modifier = Modifier,
    corner: Dp = 12.dp,
) {
    val t = cognaraTokens()
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "shimmer")
    val shift by transition.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = tween(1300, easing = androidx.compose.animation.core.LinearEasing),
            repeatMode = androidx.compose.animation.core.RepeatMode.Restart,
        ),
        label = "shimmerShift",
    )
    val base = if (t.dark) t.card else t.hairline.copy(alpha = 0.55f)
    val glow = if (t.dark) t.accentSoft else Color.White.copy(alpha = 0.85f)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(corner))
            .background(
                Brush.linearGradient(
                    colors = listOf(base, glow, base),
                    start = Offset(shift * 420f - 420f, 0f),
                    end = Offset(shift * 420f, 0f),
                ),
            ),
    )
}

/** 课程卡骨架屏：封面 + 标题行 + 进度线占位。 */
@Composable
fun AtelierSkeletonCard(modifier: Modifier = Modifier) {
    PaperCard(modifier = modifier) {
        Column {
            AtelierShimmerBox(Modifier.fillMaxWidth().height(112.dp), corner = 0.dp)
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AtelierShimmerBox(Modifier.fillMaxWidth(0.72f).height(20.dp))
                AtelierShimmerBox(Modifier.fillMaxWidth(0.92f).height(14.dp))
                AtelierShimmerBox(Modifier.fillMaxWidth(0.45f).height(14.dp))
                AtelierShimmerBox(Modifier.fillMaxWidth().height(4.dp), corner = 50.dp)
            }
        }
    }
}

/** 列表骨架：若干行图标+双行文字占位。 */
@Composable
fun AtelierSkeletonList(rows: Int = 4, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(rows) {
            PaperCard {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AtelierShimmerBox(Modifier.size(44.dp), corner = 14.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AtelierShimmerBox(Modifier.fillMaxWidth(0.62f).height(16.dp))
                        AtelierShimmerBox(Modifier.fillMaxWidth(0.88f).height(13.dp))
                    }
                }
            }
        }
    }
}

/** 品牌渐变进度条：平滑动画到目标值，圆角轨道。 */
@Composable
fun AtelierProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp,
) {
    val t = cognaraTokens()
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(650, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "progressBar",
    )
    Box(
        modifier = modifier.fillMaxWidth().height(height)
            .clip(RoundedCornerShape(50)).background(t.hairline),
    ) {
        Box(
            Modifier.fillMaxWidth(animated).height(height)
                .clip(RoundedCornerShape(50))
                .background(Brush.horizontalGradient(listOf(t.accent, t.brandViolet))),
        )
    }
}

/**
 * 列表入场：淡入 + 轻微上移，按 [index] 错峰（封顶延迟防长列表拖沓）。
 * 仅动画 alpha/位移，不拦截点击，零点击延迟。
 */
@Composable
fun Modifier.enterFade(index: Int = 0): Modifier {
    var shown by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) { shown = true }
    val alpha by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(320, delayMillis = (index.coerceAtMost(6)) * 45),
        label = "enterAlpha",
    )
    val offsetY by animateDpAsState(
        targetValue = if (shown) 0.dp else 14.dp,
        animationSpec = tween(320, delayMillis = (index.coerceAtMost(6)) * 45),
        label = "enterOffset",
    )
    return this.alpha(alpha).offset(y = offsetY)
}
