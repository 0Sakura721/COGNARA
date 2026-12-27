package com.cognara.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.cognara.app.data.AppSettings
import com.cognara.app.net.ReasoningDialect
import com.cognara.app.net.ReasoningEffort
import com.cognara.app.net.ReasoningParams

/**
 * 思考强度选择：工作台输入区的一个小胶囊，点开即可切换。
 * 立即写入设置（持久化 + 同步），不延迟、不阻断当前输入。
 */
@Composable
fun ReasoningPill(
    settings: AppSettings,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = cognaraTokens()
    val effort = ReasoningEffort.byId(settings.reasoningEffort)
    val active = effort != ReasoningEffort.AUTO
    val bg = if (active) t.accentSoft else t.paper
    val fg = if (active) t.onAccentSoft else t.softInk
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, if (active) t.accent.copy(alpha = 0.28f) else t.hairline, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = "模型思考强度：${effort.label}，点击调整"
                role = Role.Button
            }
            .padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        CognaraIcon("sparkles", size = 14.dp, tint = if (active) t.accent else t.softInk)
        Text(
            "思考 · ${effort.label}",
            style = AtelierTheme.text.labelMedium,
            color = fg,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** 弹窗：6 档思考强度单选 + 当前会发送的请求字段预览。 */
@Composable
fun ReasoningEffortDialog(
    settings: AppSettings,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val t = cognaraTokens()
    val current = ReasoningEffort.byId(settings.reasoningEffort)
    Dialog(onDismissRequest = onDismiss) {
        PaperCard(containerColor = t.paper) {
            Column(
                modifier = Modifier
                    .widthIn(max = 380.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("模型思考强度", style = AtelierTheme.text.titleLarge, color = t.ink)
                    Text(
                        "控制规划、生成、改写和答疑时模型愿意想多久。改了立即生效，下一轮请求就带上。",
                        style = AtelierTheme.text.bodySmall,
                        color = t.softInk,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReasoningEffort.entries.forEach { option ->
                        ReasoningEffortRow(
                            effort = option,
                            selected = option == current,
                            onClick = {
                                onPick(option.id)
                                onDismiss()
                            },
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(t.card)
                        .border(1.dp, t.hairline, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        "将发送给接口（${ReasoningParams.resolveDialect(settings.reasoningDialect, settings.baseUrl).label}）",
                        style = AtelierTheme.text.labelMedium,
                        color = t.softInk,
                    )
                    val fields = ReasoningParams.fields(
                        current.id, settings.reasoningDialect, settings.baseUrl, settings.model,
                    )
                    Text(
                        if (fields.isEmpty()) "不附带思考参数" else ReasoningParams.renderFields(fields),
                        style = AtelierTheme.text.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = t.ink,
                    )
                }
                AtelierSecondaryButton(
                    text = "完成",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun ReasoningEffortRow(
    effort: ReasoningEffort,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val t = cognaraTokens()
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) t.accentSoft else t.card)
            .border(1.dp, if (selected) t.accent.copy(alpha = 0.45f) else t.hairline, shape)
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = "思考强度 ${effort.label}：${effort.hint}"
                role = Role.RadioButton
                this.selected = selected
            }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(18.dp)
                .clip(CircleShape)
                .border(1.5.dp, if (selected) t.accent else t.softInk, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(t.accent))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                effort.label,
                style = AtelierTheme.text.titleSmall,
                color = if (selected) t.onAccentSoft else t.ink,
            )
            Text(
                effort.hint,
                style = AtelierTheme.text.bodySmall,
                color = if (selected) t.onAccentSoft.copy(alpha = 0.8f) else t.softInk,
            )
        }
    }
}

/** 设置页「模型」中的完整控制区：档位 + 方言 + 实际请求预览 + 说明。 */
@Composable
fun ReasoningSettingsSection(
    settings: AppSettings,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
) {
    val t = cognaraTokens()
    val effort = ReasoningEffort.byId(settings.reasoningEffort)
    val dialect = ReasoningDialect.byId(settings.reasoningDialect)
    SettingsSection(
        title = "思考强度",
        icon = "sparkles",
        subtitle = "决定模型在回答前花多少推理：越深入越稳，也越慢、越耗 token。",
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ReasoningEffort.entries.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { option ->
                        ReasoningEffortTile(
                            effort = option,
                            selected = option == effort,
                            onClick = { onChange { it.copy(reasoningEffort = option.id) } },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        Text("接口参数方言", style = AtelierTheme.text.titleSmall, color = t.ink)
        Text(
            "不同服务商字段名不一样；默认按接口地址自动判断，识别不出时用 OpenAI 兼容字段。",
            style = AtelierTheme.text.bodySmall,
            color = t.softInk,
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ReasoningDialect.entries.forEach { option ->
                AtelierSecondaryButton(
                    text = option.label,
                    onClick = { onChange { it.copy(reasoningDialect = option.id) } },
                    active = option == dialect,
                    compact = true,
                    shape = AtelierButtonShape.Pill,
                )
            }
        }

        val fields = ReasoningParams.fields(effort.id, dialect.id, settings.baseUrl, settings.model)
        val resolved = ReasoningParams.resolveDialect(dialect.id, settings.baseUrl)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(t.paper)
                .border(1.dp, t.hairline, RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                "当前：${effort.label} · 方言 ${resolved.label}",
                style = AtelierTheme.text.labelMedium,
                color = t.accent,
            )
            Text(
                if (fields.isEmpty()) "不附带思考参数（交给模型默认）" else ReasoningParams.renderFields(fields),
                style = AtelierTheme.text.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = t.ink,
            )
            Text(
                if (effort == ReasoningEffort.AUTO) {
                    "默认档不修改请求，兼容所有模型。"
                } else {
                    "思考过程本身不展示，只用来提升结果质量。若模型不支持所选档位或关闭，" +
                        "接口会报错并原样显示；换个档位、方言或模型即可。"
                },
                style = AtelierTheme.text.bodySmall,
                color = t.softInk,
            )
        }
    }
}

@Composable
private fun ReasoningEffortTile(
    effort: ReasoningEffort,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = cognaraTokens()
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (selected) t.accentSoft else t.paper)
            .border(
                1.dp,
                if (selected) t.accent.copy(alpha = 0.5f) else t.hairline,
                shape,
            )
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = "思考强度 ${effort.label}：${effort.hint}"
                role = Role.RadioButton
                this.selected = selected
            }
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                effort.label,
                style = AtelierTheme.text.titleSmall,
                color = if (selected) t.onAccentSoft else t.ink,
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                Box(
                    Modifier.size(16.dp).clip(CircleShape).background(t.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    CognaraIcon("check", size = 11.dp, tint = Color.White)
                }
            }
        }
        Text(
            effort.hint,
            style = AtelierTheme.text.bodySmall,
            color = if (selected) t.onAccentSoft.copy(alpha = 0.8f) else t.softInk,
            maxLines = 2,
        )
    }
}
