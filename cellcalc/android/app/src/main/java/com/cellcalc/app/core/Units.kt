package com.cellcalc.app.core

import java.math.BigDecimal
import java.math.MathContext

/** 단위 정의. factor 는 기준 단위(m 또는 m²)로 환산하는 배수. */
data class UnitDef(val id: String, val name: String, val symbol: String, val factor: BigDecimal)

private fun d(s: String) = BigDecimal(s)
private fun ratio(num: String, den: String) = BigDecimal(num).divide(BigDecimal(den), MathContext.DECIMAL128)

object LengthUnits {
    /** 1자(尺) = 10/33 m */
    private val JA = ratio("10", "33")

    val all = listOf(
        UnitDef("mm", "밀리미터", "mm", d("0.001")),
        UnitDef("cm", "센티미터", "cm", d("0.01")),
        UnitDef("m", "미터", "m", BigDecimal.ONE),
        UnitDef("km", "킬로미터", "km", d("1000")),
        UnitDef("in", "인치", "in", d("0.0254")),
        UnitDef("ft", "피트", "ft", d("0.3048")),
        UnitDef("yd", "야드", "yd", d("0.9144")),
        UnitDef("mi", "마일", "mi", d("1609.344")),
        UnitDef("nmi", "해리", "NM", d("1852")),
        UnitDef("ja", "자(尺)", "자", JA),
        UnitDef("gan", "간(間)", "간", JA.multiply(d("6"))),
        UnitDef("ri", "리(里)", "리", JA.multiply(d("1296"))),
    )

    fun byId(id: String) = all.firstOrNull { it.id == id } ?: all[2]
}

object AreaUnits {
    /** 1평 = 400/121 m² (≈ 3.3058 m²) */
    private val PYEONG = ratio("400", "121")

    val all = listOf(
        UnitDef("m2", "제곱미터", "m²", BigDecimal.ONE),
        UnitDef("pyeong", "평", "평", PYEONG),
        UnitDef("cm2", "제곱센티미터", "cm²", d("0.0001")),
        UnitDef("km2", "제곱킬로미터", "km²", d("1000000")),
        UnitDef("a", "아르", "a", d("100")),
        UnitDef("ha", "헥타르", "ha", d("10000")),
        UnitDef("danbo", "단보(300평)", "단보", PYEONG.multiply(d("300"))),
        UnitDef("jeongbo", "정보(3000평)", "정보", PYEONG.multiply(d("3000"))),
        UnitDef("ft2", "제곱피트", "ft²", d("0.09290304")),
        UnitDef("yd2", "제곱야드", "yd²", d("0.83612736")),
        UnitDef("in2", "제곱인치", "in²", d("0.00064516")),
        UnitDef("acre", "에이커", "ac", d("4046.8564224")),
        UnitDef("mi2", "제곱마일", "mi²", d("2589988.110336")),
    )

    fun byId(id: String) = all.firstOrNull { it.id == id } ?: all[0]
}

object UnitConverter {
    fun convert(value: BigDecimal, from: UnitDef, to: UnitDef): BigDecimal =
        value.multiply(from.factor, MathContext.DECIMAL128).divide(to.factor, MathContext.DECIMAL128)

    /** 가로 × 세로 (길이 단위) → m² */
    fun rectangleArea(width: BigDecimal, height: BigDecimal, unit: UnitDef): BigDecimal {
        val mc = MathContext.DECIMAL128
        return width.multiply(unit.factor, mc).multiply(height.multiply(unit.factor, mc), mc)
    }
}
