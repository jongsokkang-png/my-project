package com.cellcalc.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cellcalc.app.core.ExpressionEvaluator
import com.cellcalc.app.core.ExpressionText
import com.cellcalc.app.core.UnitDef
import kotlinx.coroutines.awaitCancellation

val LocalHaptics = staticCompositionLocalOf { true }

/** 텍스트 필드에 커서는 보이되 시스템 키보드는 뜨지 않게 한다. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun NoSoftKeyboard(content: @Composable () -> Unit) {
    InterceptPlatformTextInput(
        interceptor = { _, _ -> awaitCancellation() },
        content = content,
    )
}

/** 수식 색상: 괄호 깊이별 색, 함수 이름 강조 */
data class ExpressionColors(val brackets: List<Color>, val function: Color, val operator: Color, val reference: Color)

@Composable
fun expressionColors() = ExpressionColors(
    brackets = listOf(MaterialTheme.colorScheme.primary, Color(0xFFE67E22), MaterialTheme.colorScheme.tertiary, Color(0xFF8E44AD)),
    function = MaterialTheme.colorScheme.primary,
    operator = MaterialTheme.colorScheme.secondary,
    reference = MaterialTheme.colorScheme.tertiary,
)

/** 원본 문자열 기준으로 수식에 색을 입힌다. */
fun highlight(src: String, colors: ExpressionColors): AnnotatedString = buildAnnotatedString {
    var depth = 0
    var i = 0
    while (i < src.length) {
        val c = src[i]
        when {
            c in ExpressionEvaluator.OPENERS -> {
                withStyle(SpanStyle(color = colors.brackets[depth % colors.brackets.size], fontWeight = FontWeight.Bold)) { append(c) }
                depth++
                i++
            }
            c in ExpressionEvaluator.CLOSERS -> {
                depth = (depth - 1).coerceAtLeast(0)
                withStyle(SpanStyle(color = colors.brackets[depth % colors.brackets.size], fontWeight = FontWeight.Bold)) { append(c) }
                i++
            }
            c.isLetter() -> {
                val start = i
                while (i < src.length && src[i].isLetterOrDigit()) i++
                withStyle(SpanStyle(color = colors.function, fontWeight = FontWeight.SemiBold)) { append(src.substring(start, i)) }
            }
            c == '#' -> {
                val start = i++
                while (i < src.length && src[i].isDigit()) i++
                withStyle(SpanStyle(color = colors.reference, fontWeight = FontWeight.SemiBold)) { append(src.substring(start, i)) }
            }
            c in "+−×÷^%" -> {
                withStyle(SpanStyle(color = colors.operator)) { append(c) }
                i++
            }
            else -> { append(c); i++ }
        }
    }
}

/** 천 단위 구분 기호 + 색상 표시. 커서 위치는 원본 기준으로 유지된다. */
class ExpressionTransformation(private val grouping: Boolean, private val colors: ExpressionColors) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        if (!grouping) return TransformedText(highlight(text.text, colors), OffsetMapping.Identity)
        val g = ExpressionText.groupDigits(text.text)
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = g.originalToTransformed[offset.coerceIn(0, g.originalToTransformed.lastIndex)]
            override fun transformedToOriginal(offset: Int) = g.transformedToOriginal[offset.coerceIn(0, g.transformedToOriginal.lastIndex)]
        }
        return TransformedText(highlight(g.text, colors), mapping)
    }

    override fun equals(other: Any?) = other is ExpressionTransformation && other.grouping == grouping && other.colors == colors
    override fun hashCode() = grouping.hashCode() * 31 + colors.hashCode()
}

/** 표시용 수식 문자열 (구분 기호 + 색상) */
fun displayExpression(expr: String, grouping: Boolean, colors: ExpressionColors): AnnotatedString =
    highlight(if (grouping) ExpressionText.groupDigits(expr).text else expr, colors)

enum class KeyStyle { Digit, Operator, Function, Equals, Clear }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun KeyButton(
    label: String,
    modifier: Modifier = Modifier,
    style: KeyStyle = KeyStyle.Digit,
    fontSize: TextUnit = 26.sp,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val hapticsOn = LocalHaptics.current
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when (style) {
        KeyStyle.Digit -> cs.surfaceVariant.copy(alpha = 0.55f) to cs.onSurface
        KeyStyle.Operator -> cs.primaryContainer to cs.onPrimaryContainer
        KeyStyle.Function -> cs.secondaryContainer.copy(alpha = 0.7f) to cs.onSecondaryContainer
        KeyStyle.Equals -> cs.primary to cs.onPrimary
        KeyStyle.Clear -> cs.errorContainer to cs.onErrorContainer
    }
    Box(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (enabled) bg else bg.copy(alpha = 0.3f))
            .combinedClickable(
                enabled = enabled,
                onClick = {
                    if (hapticsOn) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
                onLongClick = onLongClick?.let { action ->
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        action()
                    }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, color = if (enabled) fg else fg.copy(alpha = 0.4f), fontSize = fontSize, fontWeight = FontWeight.Medium,
            maxLines = 1, modifier = Modifier.padding(horizontal = 6.dp),
        )
    }
}

/** 변환기/환율 화면용 작은 키패드 */
@Composable
fun MiniKeypad(onKey: (String) -> Unit, modifier: Modifier = Modifier) {
    val rows = listOf(
        listOf("7", "8", "9", "÷", "⌫"),
        listOf("4", "5", "6", "×", "C"),
        listOf("1", "2", "3", "−", "()"),
        listOf("0", "00", ".", "+", "%"),
    )
    Column(modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { k ->
                    val style = when {
                        k == "C" -> KeyStyle.Clear
                        k in listOf("÷", "×", "−", "+", "%", "⌫", "()") -> KeyStyle.Operator
                        else -> KeyStyle.Digit
                    }
                    KeyButton(
                        k, Modifier.weight(1f).height(50.dp), style, fontSize = 22.sp,
                        onLongClick = if (k == "⌫") ({ onKey("C") }) else null,
                    ) { onKey(k) }
                }
            }
        }
    }
}

@Composable
fun UnitPicker(selected: UnitDef, units: List<UnitDef>, onSelect: (UnitDef) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }) { Text("${selected.symbol} ▾", fontSize = 16.sp) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            units.forEach { u ->
                DropdownMenuItem(
                    text = { Text("${u.name} (${u.symbol})") },
                    onClick = { onSelect(u); open = false },
                )
            }
        }
    }
}

fun copyToClipboard(context: Context, text: String, toast: String = "복사했습니다: $text") {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("셀계산기", text))
    Toast.makeText(context, toast, Toast.LENGTH_SHORT).show()
}

@Composable
fun SectionLabel(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
    )
}
