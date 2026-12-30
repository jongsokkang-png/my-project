package com.cellcalc.app.ui

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val FUNCTION_KEYS = listOf(
    "SUM(" to "합계", "AVERAGE(" to "평균", "MIN(" to "최소", "MAX(" to "최대",
    "ROUND(" to "반올림", "ROUNDUP(" to "올림", "ROUNDDOWN(" to "내림", "INT(" to "정수",
    "ABS(" to "절댓값", "MOD(" to "나머지", "PRODUCT(" to "곱", "SQRT(" to "√", "ANS" to "이전결과",
)

private fun fontFor(length: Int): TextUnit = when {
    length <= 9 -> 48.sp
    length <= 13 -> 40.sp
    length <= 18 -> 32.sp
    else -> 26.sp
}

@Composable
fun CalculatorScreen(vm: CalcViewModel) {
    Column(Modifier.fillMaxSize()) {
        Display(vm, Modifier.weight(1f).fillMaxWidth())
        QuickActionRow(vm)
        FunctionRow(vm)
        BracketRow(vm)
        MainKeypad(vm, Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Display(vm: CalcViewModel, modifier: Modifier) {
    val context = LocalContext.current
    val colors = expressionColors()
    val cs = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    val transformation = remember(vm.settings.grouping, colors) { ExpressionTransformation(vm.settings.grouping, colors) }

    Column(
        modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Bottom,
        horizontalAlignment = Alignment.End,
    ) {
        if (vm.justEvaluated) {
            Text(
                displayExpression(vm.evaluatedExpression, vm.settings.grouping, colors),
                style = MaterialTheme.typography.titleMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.End,
            )
            Text(
                "= ${vm.resultText}",
                fontSize = fontFor(vm.resultText.length), fontWeight = FontWeight.Bold, color = cs.primary,
                textAlign = TextAlign.End, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.combinedClickable(
                    onClick = {},
                    onLongClick = { copyToClipboard(context, vm.resultText.replace(",", "")) },
                ),
            )
            Row {
                TextButton(onClick = { copyToClipboard(context, vm.resultText.replace(",", "")) }) { Text("결과 복사") }
                TextButton(onClick = { copyToClipboard(context, "${vm.evaluatedExpression} = ${vm.resultText}", "수식과 결과를 복사했습니다") }) { Text("수식 복사") }
                TextButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "${vm.evaluatedExpression} = ${vm.resultText}")
                    context.startActivity(Intent.createChooser(send, "계산 결과 공유"))
                }) { Text("공유") }
            }
        } else {
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            NoSoftKeyboard {
                BasicTextField(
                    value = vm.input,
                    onValueChange = vm::onInputChange,
                    textStyle = TextStyle(
                        fontSize = fontFor(vm.input.text.length), color = cs.onSurface, textAlign = TextAlign.End,
                    ),
                    cursorBrush = SolidColor(cs.primary),
                    visualTransformation = transformation,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            if (vm.input.text.isEmpty()) {
                Text("0", fontSize = 48.sp, color = cs.onSurfaceVariant.copy(alpha = 0.4f))
            }
            if (vm.preview.isNotEmpty()) {
                Text("= ${vm.preview}", style = MaterialTheme.typography.headlineSmall, color = cs.onSurfaceVariant)
            }
            val open = vm.openBracketCount
            if (open > 0) {
                Text(
                    "닫히지 않은 괄호 ${open}개 · = 을 누르면 자동으로 닫힙니다",
                    style = MaterialTheme.typography.labelMedium, color = cs.tertiary,
                )
            }
        }
        vm.error?.let {
            Text(it, color = cs.error, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickActionRow(vm: CalcViewModel) {
    val enabled = vm.justEvaluated || vm.input.text.isNotBlank()
    LazyRow(contentPadding = PaddingValues(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(vm.quickActions) { a ->
            AssistChip(onClick = { vm.applyQuick(a) }, enabled = enabled, label = { Text(a.label) })
        }
    }
}

@Composable
private fun FunctionRow(vm: CalcViewModel) {
    val context = LocalContext.current
    LazyRow(
        contentPadding = PaddingValues(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(vertical = 2.dp),
    ) {
        items(FUNCTION_KEYS) { (token, desc) ->
            KeyButton(
                label = token.removeSuffix("("),
                modifier = Modifier.height(40.dp).widthIn(min = 56.dp),
                style = KeyStyle.Function, fontSize = 14.sp,
                onLongClick = { Toast.makeText(context, "${token.removeSuffix("(")} : $desc", Toast.LENGTH_SHORT).show() },
            ) { vm.insert(token) }
        }
    }
}

@Composable
private fun BracketRow(vm: CalcViewModel) {
    val keys = listOf("(", ")", "[", "]", "{", "}", ",", "◀", "▶")
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        keys.forEach { k ->
            KeyButton(
                k, Modifier.weight(1f).height(42.dp), KeyStyle.Function, fontSize = 18.sp,
                onLongClick = when (k) {
                    ")", "]", "}" -> ({ vm.closeAll() })
                    "◀" -> ({ vm.moveCursor(-1000) })
                    "▶" -> ({ vm.moveCursor(1000) })
                    else -> null
                },
            ) {
                when (k) {
                    "◀" -> vm.moveCursor(-1)
                    "▶" -> vm.moveCursor(1)
                    else -> vm.insert(k)
                }
            }
        }
    }
}

@Composable
private fun MainKeypad(vm: CalcViewModel, modifier: Modifier) {
    val rows = listOf(
        listOf("AC", "⌫", "%", "÷"),
        listOf("7", "8", "9", "×"),
        listOf("4", "5", "6", "−"),
        listOf("1", "2", "3", "+"),
        listOf("00", "0", ".", "="),
    )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { k ->
                    val style = when (k) {
                        "AC" -> KeyStyle.Clear
                        "=" -> KeyStyle.Equals
                        "⌫", "%", "÷", "×", "−", "+" -> KeyStyle.Operator
                        else -> KeyStyle.Digit
                    }
                    KeyButton(
                        k, Modifier.weight(1f).height(62.dp), style,
                        onLongClick = if (k == "⌫") ({ vm.clear() }) else null,
                    ) {
                        when (k) {
                            "AC" -> vm.clear()
                            "⌫" -> vm.backspace()
                            "=" -> vm.equals()
                            else -> vm.insert(k)
                        }
                    }
                }
            }
        }
    }
}
