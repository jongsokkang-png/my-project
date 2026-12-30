package com.cellcalc.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.AndroidViewModel
import com.cellcalc.app.core.CalcException
import com.cellcalc.app.core.ExpressionEvaluator
import com.cellcalc.app.core.ExpressionText
import com.cellcalc.app.core.NumberFormatter
import com.cellcalc.app.data.HistoryEntry
import com.cellcalc.app.data.HistoryRepository
import com.cellcalc.app.data.Settings
import com.cellcalc.app.data.SettingsRepository
import java.math.BigDecimal

/** 빠른 계산: {x} 자리에 현재 수식(또는 결과)이 들어간다. */
data class QuickAction(val label: String, val template: String)

class CalcViewModel(app: Application) : AndroidViewModel(app) {
    private val historyRepo = HistoryRepository(app)
    private val settingsRepo = SettingsRepository(app)

    var input by mutableStateOf(TextFieldValue(""))
        private set

    /** = 을 누른 직후 상태 (결과 크게 표시) */
    var justEvaluated by mutableStateOf(false)
        private set
    var evaluatedExpression by mutableStateOf("")
        private set
    var resultText by mutableStateOf("")
        private set
    var preview by mutableStateOf("")
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var settings by mutableStateOf(settingsRepo.load())
        private set

    val history = mutableStateListOf<HistoryEntry>().apply { addAll(historyRepo.load()) }

    private var lastAnswer: BigDecimal? = history.firstOrNull()?.let { BigDecimal(it.result) }

    val quickActions = listOf(
        QuickAction("부가세 포함 ×1.1", "{x}×1.1"),
        QuickAction("공급가 ÷1.1", "{x}÷1.1"),
        QuickAction("부가세액 ÷11", "{x}÷11"),
        QuickAction("+10%", "{x}×1.1"),
        QuickAction("−10%", "{x}×0.9"),
        QuickAction("정수 반올림", "ROUND({x})"),
        QuickAction("천원 절사", "ROUNDDOWN({x},−3)"),
        QuickAction("x²", "{x}^2"),
        QuickAction("1/x", "1÷{x}"),
    )

    private fun evaluator() = ExpressionEvaluator(
        percentMode = settings.percentMode,
        lastAnswer = lastAnswer,
        reference = { id -> history.firstOrNull { it.id == id }?.let { BigDecimal(it.result) } },
    )

    fun format(v: BigDecimal) = NumberFormatter.format(v, settings.decimals, settings.grouping)

    fun formatStored(result: String) = format(BigDecimal(result))

    // ------------------------------------------------------------ 입력

    /** 텍스트 필드에서 커서 이동/선택/붙여넣기 */
    fun onInputChange(v: TextFieldValue) {
        if (justEvaluated && v.text == input.text) return
        justEvaluated = false
        input = v.copy(text = sanitize(v.text))
        if (input.text.length != v.text.length) input = input.copy(selection = TextRange(input.text.length))
        error = null
        updatePreview()
    }

    private fun sanitize(s: String) = s.replace('*', '×').replace('/', '÷').replace('-', '−').replace('\n', ' ')

    fun insert(token: String) {
        var cur = input
        if (justEvaluated) {
            justEvaluated = false
            val continues = token.firstOrNull()?.let { it in OPERATORS || it == '%' } == true
            val base = if (continues) lastAnswer?.let { NumberFormatter.toExpression(it) } ?: "" else ""
            cur = TextFieldValue(base, TextRange(base.length))
        }
        val text = cur.text
        val start = cur.selection.min
        val end = cur.selection.max
        var before = text.substring(0, start)
        val selected = text.substring(start, end)
        val after = text.substring(end)
        var ins = token

        if (token.length == 1 && token[0] in OPERATORS) {
            val last = before.lastOrNull()
            // 연산자를 연달아 누르면 교체한다. (단, × ÷ ^ ( 뒤의 − 는 음수 부호로 허용)
            if (last != null && last in OPERATORS && !(token == "−" && last in "×÷^")) before = before.dropLast(1)
            if (before.isEmpty() && token != "−") {
                // 빈 칸에서 연산자를 누르면 이전 결과에 이어서 계산
                if (lastAnswer == null) return
                before = "ANS"
            }
        }
        if (token == ".") {
            val numTail = before.takeLastWhile { it.isDigit() || it == '.' }
            if ('.' in numTail) return
            if (numTail.isEmpty()) ins = "0."
        }
        // 선택 영역이 있으면 괄호/함수로 감싸기  ex) 1+2 선택 → SUM( → SUM(1+2)
        if (selected.isNotEmpty() && ins.last() in ExpressionEvaluator.OPENERS) {
            val closer = ExpressionEvaluator.closerOf(ins.last())
            setInput(before + ins + selected + closer + after, before.length + ins.length + selected.length + 1)
            return
        }
        setInput(before + ins + after, before.length + ins.length)
    }

    /** 현재 위치에서 열려 있는 괄호를 알맞은 종류로 닫는다. */
    fun closeBracket() {
        if (justEvaluated) return
        val before = input.text.substring(0, input.selection.min)
        val closer = ExpressionText.nextCloser(before) ?: return
        insert(closer.toString())
    }

    /** 열린 괄호를 모두 닫는다. */
    fun closeAll() {
        if (justEvaluated) return
        val before = input.text.substring(0, input.selection.min)
        val after = input.text.substring(input.selection.max)
        val closed = ExpressionText.autoClose(before)
        setInput(closed + after, closed.length)
    }

    fun backspace() {
        if (justEvaluated) {
            // 결과 화면에서 ⌫ → 직전 수식을 다시 편집
            justEvaluated = false
            setInput(evaluatedExpression, evaluatedExpression.length)
            return
        }
        val text = input.text
        val sel = input.selection
        if (!sel.collapsed) {
            setInput(text.removeRange(sel.min, sel.max), sel.min)
            return
        }
        if (sel.min == 0) return
        val before = text.substring(0, sel.min)
        val tokenLen = FUNC_TAIL.find(before)?.value?.length ?: 1
        setInput(text.removeRange(sel.min - tokenLen, sel.min), sel.min - tokenLen)
    }

    fun clear() {
        justEvaluated = false
        error = null
        setInput("", 0)
    }

    fun moveCursor(delta: Int) {
        if (justEvaluated) backspace()
        val pos = (input.selection.min + delta).coerceIn(0, input.text.length)
        input = input.copy(selection = TextRange(pos))
    }

    private fun setInput(text: String, cursor: Int) {
        input = TextFieldValue(text, TextRange(cursor.coerceIn(0, text.length)))
        error = null
        updatePreview()
    }

    private fun updatePreview() {
        val text = input.text
        preview = if (text.isBlank() || PLAIN_NUMBER.matches(text)) "" else try {
            format(evaluator().evaluate(ExpressionText.autoClose(text)))
        } catch (_: CalcException) {
            ""
        } catch (_: ArithmeticException) {
            ""
        }
    }

    val openBracketCount: Int get() = if (justEvaluated) 0 else ExpressionText.unclosedBrackets(input.text).size

    // ------------------------------------------------------------ 계산

    fun equals() {
        if (justEvaluated) return
        val raw = input.text.trim()
        if (raw.isEmpty()) return
        val expr = ExpressionText.autoClose(raw)
        try {
            val value = evaluator().evaluate(expr)
            val entry = HistoryEntry(historyRepo.nextId(), expr, NumberFormatter.toStorage(value), System.currentTimeMillis())
            history.add(0, entry)
            if (history.size > HistoryRepository.MAX) history.removeAt(history.lastIndex)
            historyRepo.save(history)
            lastAnswer = value
            evaluatedExpression = expr
            resultText = format(value)
            justEvaluated = true
            preview = ""
            error = null
        } catch (e: CalcException) {
            error = e.message
        } catch (_: ArithmeticException) {
            error = "숫자가 너무 크거나 작습니다"
        }
    }

    fun applyQuick(action: QuickAction) {
        val base = when {
            justEvaluated -> evaluatedExpression
            input.text.isNotBlank() -> ExpressionText.autoClose(input.text.trim())
            else -> return
        }
        // 함수 인수로 들어가거나 숫자 하나뿐이면 괄호가 필요 없다.
        val needsParens = !PLAIN_NUMBER.matches(base) && !action.template.startsWith("ROUND")
        val x = if (needsParens) "($base)" else base
        justEvaluated = false
        val expr = action.template.replace("{x}", x)
        setInput(expr, expr.length)
        equals()
    }

    // ------------------------------------------------------------ 기록

    fun loadExpression(entry: HistoryEntry) {
        justEvaluated = false
        setInput(entry.expression, entry.expression.length)
    }

    fun insertValue(entry: HistoryEntry) = insert(NumberFormatter.toExpression(BigDecimal(entry.result)))

    fun insertReference(entry: HistoryEntry) = insert("#${entry.id}")

    fun deleteEntry(entry: HistoryEntry) {
        history.remove(entry)
        historyRepo.save(history)
    }

    fun updateMemo(entry: HistoryEntry, memo: String) {
        val i = history.indexOfFirst { it.id == entry.id }
        if (i >= 0) {
            history[i] = entry.copy(memo = memo.trim())
            historyRepo.save(history)
        }
    }

    fun clearHistory() {
        history.clear()
        historyRepo.save(history)
    }

    // ------------------------------------------------------------ 설정

    fun updateSettings(s: Settings) {
        settings = s
        settingsRepo.save(s)
        if (justEvaluated) lastAnswer?.let { resultText = format(it) }
        updatePreview()
    }

    companion object {
        const val OPERATORS = "+−×÷^"
        private val FUNC_TAIL = Regex("([A-Z]+[(\\[{]|ANS)$")
        private val PLAIN_NUMBER = Regex("^−?[0-9.]+$")
    }
}
