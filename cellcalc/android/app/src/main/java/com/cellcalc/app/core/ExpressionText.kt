package com.cellcalc.app.core

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** 수식 문자열을 다루는 보조 함수 모음 (UI 와 무관한 순수 로직). */
object ExpressionText {

    /** 아직 닫히지 않은 여는 괄호들 (안쪽 괄호가 마지막). */
    fun unclosedBrackets(expr: String): List<Char> {
        val stack = ArrayList<Char>()
        for (c in expr) {
            when (c) {
                in ExpressionEvaluator.OPENERS -> stack += c
                in ExpressionEvaluator.CLOSERS ->
                    if (stack.isNotEmpty() && ExpressionEvaluator.closerOf(stack.last()) == c) stack.removeAt(stack.lastIndex)
            }
        }
        return stack
    }

    /** 엑셀처럼 빠진 닫는 괄호를 자동으로 붙여 준다. 예) SUM(1,{2+3 → SUM(1,{2+3}) */
    fun autoClose(expr: String): String {
        val open = unclosedBrackets(expr)
        if (open.isEmpty()) return expr
        val sb = StringBuilder(expr.trimEnd())
        for (i in open.indices.reversed()) sb.append(ExpressionEvaluator.closerOf(open[i]))
        return sb.toString()
    }

    /** 현재 커서 위치에서 닫아야 할 괄호 하나 (없으면 null). */
    fun nextCloser(before: String): Char? =
        unclosedBrackets(before).lastOrNull()?.let { ExpressionEvaluator.closerOf(it) }

    /** 숫자에 천 단위 구분 기호를 넣은 표시용 문자열과 커서 위치 매핑. */
    class Grouped(val text: String, val originalToTransformed: IntArray, val transformedToOriginal: IntArray)

    fun groupDigits(src: String): Grouped {
        val sb = StringBuilder()
        val o2t = IntArray(src.length + 1)
        val t2o = ArrayList<Int>(src.length + 8)
        var i = 0
        while (i < src.length) {
            val c = src[i]
            val prev = if (i > 0) src[i - 1] else ' '
            // 정수부 숫자만 묶는다. (소수부, #기록번호, 함수 이름 옆 숫자는 제외)
            if (c.isDigit() && prev != '.' && prev != '#' && !prev.isLetterOrDigit()) {
                var end = i
                while (end < src.length && src[end].isDigit()) end++
                val len = end - i
                for (k in 0 until len) {
                    if (k > 0 && (len - k) % 3 == 0) {
                        t2o += i + k
                        sb.append(',')
                    }
                    o2t[i + k] = sb.length
                    t2o += i + k
                    sb.append(src[i + k])
                }
                i = end
            } else {
                o2t[i] = sb.length
                t2o += i
                sb.append(c)
                i++
            }
        }
        o2t[src.length] = sb.length
        t2o += src.length
        return Grouped(sb.toString(), o2t, t2o.toIntArray())
    }
}

/** 결과 숫자 표시 형식. */
object NumberFormatter {
    private const val AUTO_DECIMALS = 10
    private val SCI_UPPER = BigDecimal("1E15")
    private val SCI_LOWER = BigDecimal("1E-10")

    /**
     * @param decimals null 이면 자동(최대 10자리, 불필요한 0 제거), 아니면 고정 자릿수
     * @param grouping 천 단위 구분 기호 사용 여부
     */
    fun format(value: BigDecimal, decimals: Int? = null, grouping: Boolean = true): String {
        val abs = value.abs()
        if (abs >= SCI_UPPER || (decimals == null && value.signum() != 0 && abs < SCI_LOWER)) {
            return scientific(value)
        }
        val scaled = if (decimals == null) {
            value.setScale(AUTO_DECIMALS, RoundingMode.HALF_UP).stripTrailingZeros()
        } else {
            value.setScale(decimals, RoundingMode.HALF_UP)
        }
        val plain = if (scaled.signum() == 0) BigDecimal.ZERO.setScale(decimals ?: 0).toPlainString() else scaled.toPlainString()
        return if (grouping) groupPlain(plain) else plain
    }

    /** 수식에 다시 넣을 수 있는 형태 (구분 기호 없음, 음수는 − 기호). */
    fun toExpression(value: BigDecimal): String {
        val s = value.setScale(AUTO_DECIMALS, RoundingMode.HALF_UP).stripTrailingZeros()
        val plain = if (s.signum() == 0) "0" else s.toPlainString()
        return plain.replace('-', '−')
    }

    /** 결과를 정확한 문자열로 저장할 때 사용 (34자리 유지). */
    fun toStorage(value: BigDecimal): String {
        val s = value.round(MathContext.DECIMAL128).stripTrailingZeros()
        return if (s.signum() == 0) "0" else s.toPlainString()
    }

    private fun scientific(value: BigDecimal): String {
        val r = value.round(MathContext(10, RoundingMode.HALF_UP)).stripTrailingZeros()
        val unscaled = r.unscaledValue().abs().toString()
        val exponent = unscaled.length - 1 - r.scale()
        val mantissa = if (unscaled.length > 1) "${unscaled[0]}.${unscaled.substring(1)}" else unscaled
        val sign = if (r.signum() < 0) "-" else ""
        return "${sign}${mantissa}E${if (exponent >= 0) "+" else ""}$exponent"
    }

    private fun groupPlain(plain: String): String {
        val negative = plain.startsWith('-')
        val body = if (negative) plain.substring(1) else plain
        val dot = body.indexOf('.')
        val intPart = if (dot >= 0) body.substring(0, dot) else body
        val frac = if (dot >= 0) body.substring(dot) else ""
        val sb = StringBuilder()
        for ((k, ch) in intPart.withIndex()) {
            if (k > 0 && (intPart.length - k) % 3 == 0) sb.append(',')
            sb.append(ch)
        }
        return (if (negative) "-" else "") + sb + frac
    }
}
