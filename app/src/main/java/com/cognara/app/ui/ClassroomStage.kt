package com.cognara.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cognara.app.engine.PlaybackRhythm
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

/**
 * Classroom stage dressing shared by the teacher / classmate presence,
 * subtitles, progress and the finish page: hand-drawn Canvas avatars
 * with a distinct look per persona, speech bubbles that pop in, a
 * karaoke subtitle line, a gliding progress bar, score ring, badges
 * and a one-shot confetti burst. Flat shapes and theme tokens only,
 * so light and dark never mix; animations are short and never gate a
 * tap (zero click latency).
 */

// ---------------------------------------------------------------------
// Persona avatars
// ---------------------------------------------------------------------

private data class PersonaLook(
    val backdrop: Color,
    val hair: Color,
    val clothes: Color,
    val skin: Color,
    /** 0 bun+glasses (teacher) / 1 twin buns / 2 short+glasses / 3 cap */
    val style: Int,
)

private fun personaLook(name: String, teacher: Boolean, dark: Boolean): PersonaLook {
    val base = when {
        teacher -> PersonaLook(
            Color(0xFFDCE9E2), Color(0xFF3B2E2A), Color(0xFF235C48),
            Color(0xFFF2C9A4), 0,
        )
        name.contains("小满") -> PersonaLook(
            Color(0xFFF9E3C8), Color(0xFF6B3A22), Color(0xFFD96C33),
            Color(0xFFF6CFA8), 1,
        )
        name.contains("阿澈") -> PersonaLook(
            Color(0xFFDCE6FA), Color(0xFF23283B), Color(0xFF2F5FD0),
            Color(0xFFEDBE96), 2,
        )
        name.contains("团团") -> PersonaLook(
            Color(0xFFDDF0DC), Color(0xFF2E4A2F), Color(0xFF4C9A52),
            Color(0xFFF8D3B0), 3,
        )
        else -> {
            val palette = listOf(
                PersonaLook(Color(0xFFF3DFEA), Color(0xFF4A2C3D), Color(0xFF9E4C7E), Color(0xFFF2C9A4), 1),
                PersonaLook(Color(0xFFE4E0F5), Color(0xFF322B4A), Color(0xFF6E5AC8), Color(0xFFEDBE96), 2),
                PersonaLook(Color(0xFFF9EBC8), Color(0xFF54401C), Color(0xFFC08A1E), Color(0xFFF6CFA8), 3),
            )
            palette[((name.hashCode() % palette.size) + palette.size) % palette.size]
        }
    }
    // Dark theme: deepen the backdrop disc so the face does not glow
    // against a dark card; face / hair / clothes stay the same person.
    return if (dark) {
        base.copy(
            backdrop = Color(
                red = base.backdrop.red * 0.34f,
                green = base.backdrop.green * 0.34f,
                blue = base.backdrop.blue * 0.36f,
            ),
        )
    } else {
        base
    }
}

/**
 * Hand-drawn flat avatar: backdrop disc, shoulders, face, a hairstyle
 * (and glasses / cap) that differs per persona. While [speaking] the
 * mouth moves and a soft ring pulses; while [raisedHand] an arm goes
 * up beside the head and bobs, like a classmate waiting to be called.
 */
@Composable
fun PersonaAvatar(
    name: String,
    size: Dp = 44.dp,
    speaking: Boolean = false,
    raisedHand: Boolean = false,
    teacher: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val t = cognaraTokens()
    val look = personaLook(name, teacher, t.dark)
    val phase = if (speaking || raisedHand) {
        val transition = rememberInfiniteTransition(label = "persona")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                tween(1100, easing = LinearEasing),
                RepeatMode.Restart,
            ),
            label = "personaPhase",
        )
        value
    } else {
        0f
    }
    val bob = if (raisedHand) sin(phase * 2f * PI.toFloat()) * 0.035f else 0f
    val mouthOpen = if (speaking) {
        0.35f + 0.65f * (0.5f + 0.5f * sin(phase * 4f * PI.toFloat()))
    } else {
        0f
    }
    val ringColor = if (raisedHand) t.warm else t.accent
    Canvas(
        modifier.size(size)
            .semantics {
                contentDescription = name + when {
                    raisedHand -> "举着手"
                    speaking -> "正在发言"
                    else -> "的头像"
                }
            },
    ) {
        val s = this.size.minDimension
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        if (speaking || raisedHand) {
            val pulse = 0.5f + 0.5f * sin(phase * 2f * PI.toFloat())
            drawCircle(
                ringColor.copy(alpha = 0.14f + 0.12f * pulse),
                radius = s * (0.485f + 0.012f * pulse),
                center = Offset(cx, cy),
            )
            drawCircle(
                ringColor.copy(alpha = 0.75f),
                radius = s * 0.472f,
                center = Offset(cx, cy),
                style = Stroke(width = s * 0.035f),
            )
        }
        val disc = Path().apply {
            addOval(
                androidx.compose.ui.geometry.Rect(
                    cx - s * 0.46f, cy - s * 0.46f, cx + s * 0.46f, cy + s * 0.46f,
                ),
            )
        }
        clipPath(disc) {
            drawCircle(look.backdrop, s * 0.46f, Offset(cx, cy))
            // Raised arm behind the head, hand up beside it.
            if (raisedHand) {
                val handY = cy - s * (0.34f + bob)
                drawLine(
                    look.clothes,
                    Offset(cx + s * 0.26f, cy + s * 0.34f),
                    Offset(cx + s * 0.38f, handY + s * 0.10f),
                    strokeWidth = s * 0.13f,
                    cap = StrokeCap.Round,
                )
                drawCircle(look.skin, s * 0.085f, Offset(cx + s * 0.39f, handY))
                // three finger ticks
                for (i in -1..1) {
                    drawLine(
                        look.skin,
                        Offset(cx + s * (0.39f + i * 0.045f), handY - s * 0.05f),
                        Offset(cx + s * (0.39f + i * 0.055f), handY - s * 0.13f),
                        strokeWidth = s * 0.032f,
                        cap = StrokeCap.Round,
                    )
                }
            }
            // Shoulders / clothes with a collar notch.
            drawRoundRect(
                look.clothes,
                topLeft = Offset(cx - s * 0.34f, cy + s * 0.20f),
                size = Size(s * 0.68f, s * 0.42f),
                cornerRadius = CornerRadius(s * 0.20f, s * 0.20f),
            )
            val collar = Path().apply {
                moveTo(cx - s * 0.10f, cy + s * 0.21f)
                lineTo(cx + s * 0.10f, cy + s * 0.21f)
                lineTo(cx, cy + s * 0.36f)
                close()
            }
            drawPath(collar, look.skin)
            // Neck + face.
            drawRect(
                look.skin,
                topLeft = Offset(cx - s * 0.07f, cy + s * 0.10f),
                size = Size(s * 0.14f, s * 0.16f),
            )
            val faceW = if (look.style == 3) s * 0.56f else s * 0.50f
            drawOval(
                look.skin,
                topLeft = Offset(cx - faceW / 2f, cy - s * 0.34f),
                size = Size(faceW, s * 0.58f),
            )
            // Ears.
            drawCircle(look.skin, s * 0.055f, Offset(cx - faceW / 2f, cy - s * 0.02f))
            drawCircle(look.skin, s * 0.055f, Offset(cx + faceW / 2f, cy - s * 0.02f))
            // Hair by persona.
            when (look.style) {
                0 -> {
                    // Teacher: neat bun + swept fringe.
                    drawCircle(look.hair, s * 0.13f, Offset(cx, cy - s * 0.40f))
                    drawArc(
                        look.hair, startAngle = 180f, sweepAngle = 180f,
                        useCenter = true,
                        topLeft = Offset(cx - faceW / 2f - s * 0.02f, cy - s * 0.40f),
                        size = Size(faceW + s * 0.04f, s * 0.42f),
                    )
                    drawRect(
                        look.hair,
                        topLeft = Offset(cx - faceW / 2f - s * 0.02f, cy - s * 0.24f),
                        size = Size(s * 0.07f, s * 0.30f),
                    )
                    drawRect(
                        look.hair,
                        topLeft = Offset(cx + faceW / 2f - s * 0.05f, cy - s * 0.24f),
                        size = Size(s * 0.07f, s * 0.30f),
                    )
                }
                1 -> {
                    // Twin buns + fringe.
                    drawCircle(look.hair, s * 0.115f, Offset(cx - s * 0.27f, cy - s * 0.32f))
                    drawCircle(look.hair, s * 0.115f, Offset(cx + s * 0.27f, cy - s * 0.32f))
                    drawArc(
                        look.hair, startAngle = 180f, sweepAngle = 180f,
                        useCenter = true,
                        topLeft = Offset(cx - faceW / 2f - s * 0.015f, cy - s * 0.38f),
                        size = Size(faceW + s * 0.03f, s * 0.40f),
                    )
                }
                2 -> {
                    // Short cropped hair.
                    drawArc(
                        look.hair, startAngle = 185f, sweepAngle = 170f,
                        useCenter = true,
                        topLeft = Offset(cx - faceW / 2f - s * 0.01f, cy - s * 0.39f),
                        size = Size(faceW + s * 0.02f, s * 0.36f),
                    )
                }
                else -> {
                    // Cap with brim.
                    drawArc(
                        look.clothes, startAngle = 180f, sweepAngle = 180f,
                        useCenter = true,
                        topLeft = Offset(cx - faceW / 2f - s * 0.03f, cy - s * 0.42f),
                        size = Size(faceW + s * 0.06f, s * 0.44f),
                    )
                    drawRoundRect(
                        look.clothes,
                        topLeft = Offset(cx - s * 0.06f, cy - s * 0.235f),
                        size = Size(s * 0.40f, s * 0.055f),
                        cornerRadius = CornerRadius(s * 0.03f, s * 0.03f),
                    )
                    drawCircle(Color.White.copy(alpha = 0.85f), s * 0.045f, Offset(cx, cy - s * 0.34f))
                }
            }
            // Brows.
            val brow = Color(0xFF3A2C24)
            drawLine(
                brow,
                Offset(cx - s * 0.155f, cy - s * 0.115f),
                Offset(cx - s * 0.065f, cy - s * 0.125f),
                strokeWidth = s * 0.028f, cap = StrokeCap.Round,
            )
            drawLine(
                brow,
                Offset(cx + s * 0.065f, cy - s * 0.125f),
                Offset(cx + s * 0.155f, cy - s * 0.115f),
                strokeWidth = s * 0.028f, cap = StrokeCap.Round,
            )
            // Eyes (blink shut briefly while animated).
            val blink = (speaking || raisedHand) && phase in 0.46f..0.52f
            val eyeY = cy - s * 0.045f
            if (blink) {
                drawLine(brow, Offset(cx - s * 0.145f, eyeY), Offset(cx - s * 0.075f, eyeY), s * 0.026f, StrokeCap.Round)
                drawLine(brow, Offset(cx + s * 0.075f, eyeY), Offset(cx + s * 0.145f, eyeY), s * 0.026f, StrokeCap.Round)
            } else {
                drawOval(
                    Color(0xFF2B211C),
                    topLeft = Offset(cx - s * 0.125f, eyeY - s * 0.038f),
                    size = Size(s * 0.05f, s * 0.076f),
                )
                drawOval(
                    Color(0xFF2B211C),
                    topLeft = Offset(cx + s * 0.075f, eyeY - s * 0.038f),
                    size = Size(s * 0.05f, s * 0.076f),
                )
                drawCircle(Color.White, s * 0.014f, Offset(cx - s * 0.108f, eyeY - s * 0.018f))
                drawCircle(Color.White, s * 0.014f, Offset(cx + s * 0.092f, eyeY - s * 0.018f))
            }
            // Glasses for teacher / 阿澈.
            if (look.style == 0 || look.style == 2) {
                val frame = Color(0xFF3A3F4A)
                val lensW = s * 0.17f
                val lensH = s * 0.15f
                if (look.style == 0) {
                    drawCircle(frame, lensW / 2f, Offset(cx - s * 0.11f, eyeY), style = Stroke(s * 0.024f))
                    drawCircle(frame, lensW / 2f, Offset(cx + s * 0.11f, eyeY), style = Stroke(s * 0.024f))
                } else {
                    drawRoundRect(
                        frame,
                        topLeft = Offset(cx - s * 0.11f - lensW / 2f, eyeY - lensH / 2f),
                        size = Size(lensW, lensH),
                        cornerRadius = CornerRadius(s * 0.04f, s * 0.04f),
                        style = Stroke(s * 0.024f),
                    )
                    drawRoundRect(
                        frame,
                        topLeft = Offset(cx + s * 0.11f - lensW / 2f, eyeY - lensH / 2f),
                        size = Size(lensW, lensH),
                        cornerRadius = CornerRadius(s * 0.04f, s * 0.04f),
                        style = Stroke(s * 0.024f),
                    )
                }
                drawLine(frame, Offset(cx - s * 0.028f, eyeY - s * 0.01f), Offset(cx + s * 0.028f, eyeY - s * 0.01f), s * 0.022f, StrokeCap.Round)
            }
            // Nose + cheeks.
            drawLine(
                Color(0xFFD89B72),
                Offset(cx, cy + s * 0.015f),
                Offset(cx - s * 0.018f, cy + s * 0.055f),
                strokeWidth = s * 0.022f, cap = StrokeCap.Round,
            )
            val blush = Color(0xFFF0A58E).copy(alpha = if (look.style == 3) 0.65f else 0.4f)
            drawOval(blush, Offset(cx - s * 0.20f, cy + s * 0.045f), Size(s * 0.09f, s * 0.05f))
            drawOval(blush, Offset(cx + s * 0.11f, cy + s * 0.045f), Size(s * 0.09f, s * 0.05f))
            // Mouth: talking ellipse or a smile.
            if (speaking) {
                drawOval(
                    Color(0xFF8A4632),
                    topLeft = Offset(cx - s * 0.045f, cy + s * 0.085f),
                    size = Size(s * 0.09f, s * (0.03f + 0.075f * mouthOpen)),
                )
            } else {
                drawArc(
                    Color(0xFF8A4632),
                    startAngle = 25f, sweepAngle = 130f, useCenter = false,
                    topLeft = Offset(cx - s * 0.075f, cy + s * 0.045f),
                    size = Size(s * 0.15f, s * 0.11f),
                    style = Stroke(width = s * 0.028f, cap = StrokeCap.Round),
                )
            }
        }
    }
}

// ---------------------------------------------------------------------
// Speech bubbles / typing indicator
// ---------------------------------------------------------------------

/** Three bouncing dots: someone is composing / thinking. */
@Composable
fun TypingDots(color: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "typing")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1050, easing = LinearEasing), RepeatMode.Restart),
        label = "typingPhase",
    )
    Row(
        modifier.semantics { contentDescription = "正在输入" },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(3) { index ->
            val lift = sin((phase - index * 0.16f) * 2f * PI.toFloat())
                .coerceAtLeast(0f)
            Box(
                Modifier.offset(y = (-4f * lift).dp)
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.45f + 0.55f * lift)),
            )
        }
    }
}

/**
 * One spoken line on stage: persona avatar, name, and a bubble with a
 * tail corner that pops in (rise + fade) the first time this line
 * appears. [speaking] animates the avatar mouth; a blank [text] with
 * [speaking] renders the typing dots instead.
 */
@Composable
fun StageSpeechBubble(
    name: String,
    text: String,
    modifier: Modifier = Modifier,
    teacher: Boolean = false,
    speaking: Boolean = false,
    raisedHand: Boolean = false,
    enterDelayMillis: Int = 0,
) {
    val t = cognaraTokens()
    val enter = remember(name, text) { Animatable(0f) }
    LaunchedEffect(name, text) {
        if (enterDelayMillis > 0) delay(enterDelayMillis.toLong())
        enter.animateTo(1f, tween(340, easing = FastOutSlowInEasing))
    }
    Row(
        modifier.fillMaxWidth()
            .graphicsLayer {
                alpha = enter.value
                translationY = (1f - enter.value) * 26f
            },
        verticalAlignment = Alignment.Top,
    ) {
        PersonaAvatar(name, 40.dp, speaking = speaking, raisedHand = raisedHand, teacher = teacher)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f, fill = false).widthIn(max = 320.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name,
                    style = AtelierTheme.text.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = t.accent,
                )
                if (raisedHand) {
                    Spacer(Modifier.width(6.dp))
                    TintPill("举手", icon = "hand")
                }
            }
            Spacer(Modifier.height(4.dp))
            Box(
                Modifier.clip(
                    RoundedCornerShape(
                        topStart = 4.dp, topEnd = 16.dp,
                        bottomStart = 16.dp, bottomEnd = 16.dp,
                    ),
                )
                    .background(t.bubbleIn)
                    .border(
                        1.dp, t.hairline,
                        RoundedCornerShape(
                            topStart = 4.dp, topEnd = 16.dp,
                            bottomStart = 16.dp, bottomEnd = 16.dp,
                        ),
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                if (text.isBlank()) {
                    TypingDots(t.softInk)
                } else {
                    Text(text, style = AtelierTheme.text.bodyLarge, color = t.onBubbleIn)
                }
            }
        }
    }
}

/** Rise-and-fade entrance for stage cards; never blocks touches. */
@Composable
fun StageEnter(
    key: Any?,
    modifier: Modifier = Modifier,
    staggerMillis: Int = 0,
    content: @Composable () -> Unit,
) {
    val enter = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        if (staggerMillis > 0) delay(staggerMillis.toLong())
        enter.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
    }
    Box(
        modifier.graphicsLayer {
            alpha = enter.value
            translationY = (1f - enter.value) * 30f
        },
    ) { content() }
}

// ---------------------------------------------------------------------
// Subtitle karaoke
// ---------------------------------------------------------------------

/**
 * Subtitle text with karaoke pacing: sentences already spoken sit in
 * full ink, the current sentence fills in accent as the voice travels
 * through it, upcoming sentences wait in soft ink. [progress] is the
 * 0..1 position inside [text]; pass 1f for a static full line.
 */
@Composable
fun KaraokeText(
    text: String,
    progress: Float,
    modifier: Modifier = Modifier,
    style: TextStyle = AtelierTheme.text.bodyMedium,
    spokenColor: Color = cognaraTokens().ink,
    currentColor: Color = cognaraTokens().accent,
    upcomingColor: Color = cognaraTokens().softInk,
) {
    val t = cognaraTokens()
    val sentences = remember(text) { PlaybackRhythm.splitSentences(text) }
    val annotated = remember(text, progress, spokenColor, currentColor, upcomingColor, t.dark, t.accentSoft) {
        val (currentIndex, local) = PlaybackRhythm.karaokeAt(text, progress)
        buildAnnotatedString {
            sentences.forEachIndexed { index, sentence ->
                if (index > 0) {
                    val prev = sentences[index - 1]
                    if (prev.lastOrNull()?.code?.let { it < 0x2E80 } == true) append(" ")
                }
                when {
                    progress >= 1f || index < currentIndex -> withStyle(
                        SpanStyle(color = spokenColor),
                    ) { append(sentence) }
                    index > currentIndex -> withStyle(
                        SpanStyle(color = upcomingColor.copy(alpha = 0.75f)),
                    ) { append(sentence) }
                    else -> {
                        val cut = (sentence.length * local).roundToInt()
                            .coerceIn(0, sentence.length)
                        withStyle(
                            SpanStyle(
                                color = currentColor,
                                fontWeight = FontWeight.Bold,
                                background = t.accentSoft.copy(alpha = 0.65f),
                            ),
                        ) { append(sentence.substring(0, cut)) }
                        withStyle(
                            SpanStyle(
                                color = currentColor,
                                fontWeight = FontWeight.Bold,
                            ),
                        ) { append(sentence.substring(cut)) }
                    }
                }
            }
        }
    }
    Text(annotated, style = style, modifier = modifier, maxLines = 3)
}

// ---------------------------------------------------------------------
// Progress / score / badges / celebration
// ---------------------------------------------------------------------

/**
 * Whole-course progress that glides between actions: rounded track,
 * accent fill with a glowing head, and a tick at every scene border
 * so the learner can see the chapters inside the bar.
 */
@Composable
fun SmoothClassProgress(
    fraction: Float,
    sceneCount: Int,
    modifier: Modifier = Modifier,
) {
    val t = cognaraTokens()
    val animated by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = tween(650, easing = FastOutSlowInEasing),
        label = "classProgress",
    )
    Canvas(
        modifier.fillMaxWidth().height(10.dp)
            .semantics {
                contentDescription = "课堂进度 ${(animated * 100).roundToInt()}%"
            },
    ) {
        val trackH = size.height * 0.55f
        val top = (size.height - trackH) / 2f
        drawRoundRect(
            t.hairline.copy(alpha = 0.65f),
            topLeft = Offset(0f, top),
            size = Size(size.width, trackH),
            cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
        )
        if (animated > 0f) {
            drawRoundRect(
                t.accent,
                topLeft = Offset(0f, top),
                size = Size(maxOf(size.width * animated, trackH), trackH),
                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
            )
            val headX = (size.width * animated).coerceIn(trackH / 2f, size.width - trackH / 2f)
            drawCircle(t.accent.copy(alpha = 0.22f), size.height * 0.5f, Offset(headX, size.height / 2f))
            drawCircle(t.accent, trackH * 0.62f, Offset(headX, size.height / 2f))
            drawCircle(t.onAccent, trackH * 0.28f, Offset(headX, size.height / 2f))
        }
        if (sceneCount > 1) {
            for (i in 1 until sceneCount) {
                val x = size.width * i / sceneCount
                drawLine(
                    t.paper,
                    Offset(x, top + 1f),
                    Offset(x, top + trackH - 1f),
                    strokeWidth = 2f,
                )
            }
        }
    }
}

/** Animated score ring for the finish page / quiz result. */
@Composable
fun ScoreRing(
    fraction: Float,
    centerText: String,
    subText: String,
    modifier: Modifier = Modifier,
    size: Dp = 132.dp,
) {
    val t = cognaraTokens()
    val sweep = remember(fraction) { Animatable(0f) }
    LaunchedEffect(fraction) {
        sweep.animateTo(
            fraction.coerceIn(0f, 1f),
            tween(1150, easing = FastOutSlowInEasing),
        )
    }
    Box(
        modifier.size(size)
            .semantics { contentDescription = "成绩 $centerText，$subText" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size)) {
            val stroke = this.size.minDimension * 0.085f
            val inset = stroke / 2f + 2f
            val arcSize = Size(this.size.width - inset * 2f, this.size.height - inset * 2f)
            drawArc(
                t.hairline.copy(alpha = 0.7f),
                startAngle = -90f, sweepAngle = 360f, useCenter = false,
                topLeft = Offset(inset, inset), size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            if (sweep.value > 0f) {
                drawArc(
                    t.accent,
                    startAngle = -90f, sweepAngle = 360f * sweep.value,
                    useCenter = false,
                    topLeft = Offset(inset, inset), size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                val angle = (-90f + 360f * sweep.value) * PI.toFloat() / 180f
                val radius = arcSize.width / 2f
                val head = Offset(
                    this.size.width / 2f + radius * cos(angle),
                    this.size.height / 2f + radius * sin(angle),
                )
                drawCircle(t.accent.copy(alpha = 0.2f), stroke * 0.95f, head)
                drawCircle(t.onAccent, stroke * 0.30f, head)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                centerText,
                style = AtelierTheme.text.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = t.ink,
            )
            Text(subText, style = AtelierTheme.text.labelMedium, color = t.softInk)
        }
    }
}

/** One achievement badge; earned badges pop in with a spring. */
@Composable
fun AchievementBadge(
    icon: String,
    label: String,
    earned: Boolean,
    modifier: Modifier = Modifier,
    staggerMillis: Int = 0,
) {
    val t = cognaraTokens()
    val pop = remember(label, earned) { Animatable(if (earned) 0f else 1f) }
    LaunchedEffect(label, earned) {
        if (earned) {
            if (staggerMillis > 0) delay(staggerMillis.toLong())
            pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 260f))
        }
    }
    Column(
        modifier.widthIn(min = 72.dp)
            .graphicsLayer {
                val scale = 0.6f + 0.4f * pop.value
                scaleX = scale
                scaleY = scale
                alpha = if (earned) pop.value.coerceIn(0f, 1f) else 0.55f
            }
            .semantics {
                contentDescription = "徽章 $label，" + if (earned) "已获得" else "未获得"
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(contentAlignment = Alignment.BottomEnd) {
            Box(
                Modifier.size(52.dp).clip(CircleShape)
                    .background(if (earned) t.accentSoft else t.paper)
                    .border(1.dp, if (earned) t.accent.copy(alpha = 0.4f) else t.hairline, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                CognaraIcon(
                    icon, size = 24.dp,
                    tint = if (earned) t.accent else t.softInk,
                )
            }
            if (earned) {
                Box(
                    Modifier.size(18.dp).clip(CircleShape).background(t.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    CognaraIcon("check", size = 11.dp, tint = t.onAccent)
                }
            }
        }
        Text(
            label,
            style = AtelierTheme.text.labelMedium,
            color = if (earned) t.ink else t.softInk,
            maxLines = 1,
        )
    }
}

/**
 * One-shot confetti over its box, replayed whenever [trigger] changes
 * to a new non-null value. Deterministic pieces (no random state), so
 * recompositions never reshuffle the burst mid-flight.
 */
@Composable
fun ConfettiBurst(trigger: Any?, modifier: Modifier = Modifier) {
    val t = cognaraTokens()
    val progress = remember(trigger) { Animatable(0f) }
    LaunchedEffect(trigger) {
        if (trigger != null) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(1500, easing = LinearEasing))
        }
    }
    if (trigger == null || progress.value >= 1f) return
    val colors = listOf(t.accent, t.warm, Color(0xFF4C9A52), Color(0xFFC08A1E), Color(0xFF2F5FD0))
    Canvas(modifier) {
        val p = progress.value
        val fade = if (p > 0.75f) (1f - p) / 0.25f else 1f
        repeat(42) { i ->
            val seed = (i * 2654435761L % 1000L) / 1000f
            val seed2 = ((i + 17) * 40503L % 1000L) / 1000f
            val startX = size.width * (0.08f + 0.84f * seed)
            val drift = (seed2 - 0.5f) * size.width * 0.22f * p
            val fall = size.height * (0.15f + 0.85f * p * (0.55f + seed2 * 0.7f))
            val x = startX + drift + sin((p * 3f + seed * 6f) * PI.toFloat()) * 14f
            val y = -10f + fall
            val color = colors[i % colors.size].copy(alpha = 0.9f * fade)
            rotate(degrees = (seed * 360f + p * (240f + seed2 * 360f)), pivot = Offset(x, y)) {
                if (i % 3 == 0) {
                    drawCircle(color, 5f, Offset(x, y))
                } else {
                    drawRoundRect(
                        color,
                        topLeft = Offset(x - 7f, y - 3.5f),
                        size = Size(14f, 7f),
                        cornerRadius = CornerRadius(2f, 2f),
                    )
                }
            }
        }
    }
}

/** Horizontal shake when [trigger] increments (wrong answer feedback). */
@Composable
fun ShakeBox(
    trigger: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val offsetX = remember { Animatable(0f) }
    LaunchedEffect(trigger) {
        if (trigger > 0) {
            listOf(-14f, 12f, -8f, 5f, 0f).forEach { target ->
                offsetX.animateTo(target, tween(55, easing = LinearEasing))
            }
        }
    }
    Box(modifier.offset { IntOffset(offsetX.value.roundToInt(), 0) }) { content() }
}

/** Icon that springs in when [trigger] turns true (correct feedback). */
@Composable
fun PopCheck(trigger: Boolean, modifier: Modifier = Modifier, size: Dp = 22.dp) {
    val t = cognaraTokens()
    val pop = remember(trigger) { Animatable(if (trigger) 0f else 1f) }
    LaunchedEffect(trigger) {
        if (trigger) pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 300f))
    }
    Box(
        modifier.size(size + 10.dp)
            .graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
                alpha = pop.value.coerceIn(0f, 1f)
            }
            .clip(CircleShape)
            .background(t.accent),
        contentAlignment = Alignment.Center,
    ) {
        CognaraIcon("check", size = size * 0.62f, tint = t.onAccent)
    }
}

/**
 * Raise-hand queue: who is waiting to speak, in order, with the head
 * of the queue bouncing. Gives discussion a turn-taking feel.
 */
@Composable
fun HandQueueRow(queue: List<String>, modifier: Modifier = Modifier) {
    if (queue.isEmpty()) return
    val t = cognaraTokens()
    Row(
        modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(t.accentSoft.copy(alpha = 0.55f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CognaraIcon("hand", size = 16.dp, tint = t.accent)
        Text("举手排队", style = AtelierTheme.text.labelMedium, color = t.onAccentSoft)
        queue.forEachIndexed { index, name ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                PersonaAvatar(name, 26.dp, raisedHand = index == 0)
                Spacer(Modifier.width(4.dp))
                Text(
                    "${index + 1}. $name",
                    style = AtelierTheme.text.labelMedium,
                    color = t.ink,
                    fontWeight = if (index == 0) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
    }
}
