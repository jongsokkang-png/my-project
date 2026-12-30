package com.cellcalc.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigDecimal

class ExpressionEvaluatorTest {
    private val excel = ExpressionEvaluator()

    private fun calc(expr: String, ev: ExpressionEvaluator = excel) = NumberFormatter.format(ev.evaluate(expr), grouping = false)

    private fun assertError(expr: String, contains: String) {
        try {
            excel.evaluate(expr)
            fail("오류가 발생해야 함: $expr")
        } catch (e: CalcException) {
            assertTrue("'${e.message}' 에 '$contains' 포함", e.message!!.contains(contains))
        }
    }

    @Test fun precedence() {
        assertEquals("14", calc("2+3×4"))
        assertEquals("20", calc("(2+3)×4"))
        assertEquals("2.5", calc("10÷4"))
        assertEquals("-4", calc("−2^2"))
        assertEquals("512", calc("2^3^2"))
        assertEquals("0.5", calc("2^−1"))
        assertEquals("1", calc("10−4−5"))
        assertEquals("3", calc("24÷4÷2"))
    }

    @Test fun exactDecimals() {
        assertEquals("0.3", calc("0.1+0.2"))
        assertEquals("1", calc("1÷3×3"))
        assertEquals("0.5", calc(".5"))
    }

    @Test fun mixedBrackets() {
        assertEquals("54", calc("{[(1+2)×3]+(4+5)}×3"))
        assertEquals("-6", calc("−[2×(1+2)]"))
        assertError("(1+2]", "짝이 맞지")
        assertError("(1+2", "닫히지")
        assertError("1+2)", "너무 많습니다")
        assertError("()", "비어")
    }

    @Test fun implicitMultiplication() {
        assertEquals("14", calc("2(3+4)"))
        assertEquals("21", calc("(1+2)(3+4)"))
        assertEquals("6", calc("(2)3"))
    }

    @Test fun percent() {
        assertEquals("0.5", calc("50%"))
        assertEquals("100.1", calc("100+10%"))
        assertEquals("20", calc("200×10%"))
        val c = ExpressionEvaluator(PercentMode.CALCULATOR)
        assertEquals("110", calc("100+10%", c))
        assertEquals("90", calc("100−10%", c))
        assertEquals("20", calc("200×10%", c))
        assertEquals("165", calc("(100+50)+10%", c))
    }

    @Test fun functions() {
        assertEquals("15", calc("SUM(1,2,3,4,5)"))
        assertEquals("3", calc("average(1,2,3,4,5)"))
        assertEquals("2.5", calc("AVG(2,3)"))
        assertEquals("-1", calc("MIN(3,−1,2)"))
        assertEquals("3", calc("MAX(3,−1,2)"))
        assertEquals("24", calc("PRODUCT(2,3,4)"))
        assertEquals("3.14", calc("ROUND(3.14159,2)"))
        assertEquals("-3", calc("ROUND(−2.5)"))
        assertEquals("1300", calc("ROUND(1250,−2)"))
        assertEquals("3.15", calc("ROUNDUP(3.141,2)"))
        assertEquals("3.14", calc("ROUNDDOWN(3.149,2)"))
        assertEquals("-3", calc("INT(−2.5)"))
        assertEquals("1", calc("MOD(10,3)"))
        assertEquals("2", calc("MOD(−10,3)"))
        assertEquals("1.4142135624", calc("SQRT(2)"))
        assertEquals("1024", calc("POWER(2,10)"))
        assertEquals("16", calc("SUM(1,{2+3}×2,[4−(1)])+2"))
        assertEquals("10", calc("SUM(1;2;3;4)"))
        assertError("FOO(1)", "알 수 없는 함수")
        assertError("ROUND(1,2,3)", "인수")
    }

    @Test fun referencesAndAns() {
        val ev = ExpressionEvaluator(
            lastAnswer = BigDecimal("100"),
            reference = { if (it == 3) BigDecimal("7") else null },
        )
        assertEquals("150", calc("ANS+50", ev))
        assertEquals("200", calc("2ANS", ev))
        assertEquals("107", calc("ANS+#3", ev))
        assertEquals("14", calc("2#3", ev))
        try { ev.evaluate("#9"); fail() } catch (e: CalcException) { assertTrue(e.message!!.contains("#9")) }
    }

    @Test fun errors() {
        assertError("1÷0", "0으로")
        assertError("5+", "완성")
        assertError("5×÷2", "위치")
        assertError("1.2.3", "잘못된 숫자")
        assertError("1,2", "쉼표")
        assertError("SQRT(−4)", "음수")
    }

    @Test fun autoClose() {
        assertEquals("SUM(1,{2+3})", ExpressionText.autoClose("SUM(1,{2+3"))
        assertEquals("(1+[2])", ExpressionText.autoClose("(1+[2]"))
        assertEquals(']', ExpressionText.nextCloser("(1+[2"))
        assertEquals(null, ExpressionText.nextCloser("(1)"))
    }

    @Test fun grouping() {
        val g = ExpressionText.groupDigits("1234567.8912+#1234×SUM(1000)")
        assertEquals("1,234,567.8912+#1234×SUM(1,000)", g.text)
        assertEquals(g.text.length, g.originalToTransformed.last())
        assertEquals(g.text.length + 1, g.transformedToOriginal.size)
        // 원래 커서 1 ("1|234") → 변환 후 "1,|234"
        assertEquals(2, g.originalToTransformed[1])
        for (o in 0.."1234567.8912+#1234×SUM(1000)".length) {
            assertEquals(o, g.transformedToOriginal[g.originalToTransformed[o]])
        }
    }

    @Test fun formatting() {
        assertEquals("1,234,567.89", NumberFormatter.format(BigDecimal("1234567.89")))
        assertEquals("-1,000", NumberFormatter.format(BigDecimal("-1000")))
        assertEquals("1,234.50", NumberFormatter.format(BigDecimal("1234.5"), decimals = 2))
        assertEquals("0", NumberFormatter.format(BigDecimal("0.000")))
        assertEquals("1.23456789E+20", NumberFormatter.format(BigDecimal("123456789000000000000")))
        assertEquals("1E-12", NumberFormatter.format(BigDecimal("0.000000000001")))
        assertEquals("−12.5", NumberFormatter.toExpression(BigDecimal("-12.50")))
    }

    @Test fun units() {
        val pyeong = AreaUnits.byId("pyeong")
        val m2 = AreaUnits.byId("m2")
        assertEquals("3.3057851240", NumberFormatter.format(UnitConverter.convert(BigDecimal.ONE, pyeong, m2), 10, false))
        assertEquals("25.7", NumberFormatter.format(UnitConverter.convert(BigDecimal("84.96"), m2, pyeong), 1, false))
        assertEquals("1.609344", NumberFormatter.format(UnitConverter.convert(BigDecimal.ONE, LengthUnits.byId("mi"), LengthUnits.byId("km"))))
        val area = UnitConverter.rectangleArea(BigDecimal("300"), BigDecimal("200"), LengthUnits.byId("cm"))
        assertEquals("6", NumberFormatter.format(area))
        val rates = mapOf("USD" to BigDecimal.ONE, "KRW" to BigDecimal("1400"), "JPY" to BigDecimal("140"))
        assertEquals("1,000", NumberFormatter.format(Currencies.convert(BigDecimal("100"), "JPY", "KRW", rates)!!))
    }
}
