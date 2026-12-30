package com.cellcalc.app.core

import java.math.BigDecimal
import java.math.MathContext

/**
 * @param fractionDigits 표시할 소수 자릿수
 * @param fallbackPerUsd 오프라인일 때 쓰는 대략적인 1 USD 당 환율 (참고용)
 */
data class Currency(
    val code: String,
    val name: String,
    val flag: String,
    val fractionDigits: Int,
    val fallbackPerUsd: String,
)

object Currencies {
    val all = listOf(
        Currency("KRW", "대한민국 원", "🇰🇷", 0, "1380"),
        Currency("USD", "미국 달러", "🇺🇸", 2, "1"),
        Currency("JPY", "일본 엔", "🇯🇵", 0, "150"),
        Currency("EUR", "유로", "🇪🇺", 2, "0.92"),
        Currency("CNY", "중국 위안", "🇨🇳", 2, "7.2"),
        Currency("GBP", "영국 파운드", "🇬🇧", 2, "0.78"),
        Currency("HKD", "홍콩 달러", "🇭🇰", 2, "7.8"),
        Currency("TWD", "대만 달러", "🇹🇼", 0, "32"),
        Currency("VND", "베트남 동", "🇻🇳", 0, "25000"),
        Currency("THB", "태국 바트", "🇹🇭", 2, "35"),
        Currency("PHP", "필리핀 페소", "🇵🇭", 2, "57"),
        Currency("SGD", "싱가포르 달러", "🇸🇬", 2, "1.34"),
        Currency("MYR", "말레이시아 링깃", "🇲🇾", 2, "4.5"),
        Currency("IDR", "인도네시아 루피아", "🇮🇩", 0, "16000"),
        Currency("INR", "인도 루피", "🇮🇳", 2, "84"),
        Currency("AUD", "호주 달러", "🇦🇺", 2, "1.52"),
        Currency("NZD", "뉴질랜드 달러", "🇳🇿", 2, "1.65"),
        Currency("CAD", "캐나다 달러", "🇨🇦", 2, "1.37"),
        Currency("CHF", "스위스 프랑", "🇨🇭", 2, "0.88"),
        Currency("MNT", "몽골 투그릭", "🇲🇳", 0, "3400"),
        Currency("RUB", "러시아 루블", "🇷🇺", 2, "95"),
        Currency("AED", "UAE 디르함", "🇦🇪", 2, "3.67"),
        Currency("TRY", "튀르키예 리라", "🇹🇷", 2, "34"),
        Currency("MXN", "멕시코 페소", "🇲🇽", 2, "18"),
        Currency("BRL", "브라질 헤알", "🇧🇷", 2, "5.5"),
    )

    fun byCode(code: String) = all.firstOrNull { it.code == code } ?: all[0]

    fun fallbackRates(): Map<String, BigDecimal> = all.associate { it.code to BigDecimal(it.fallbackPerUsd) }

    /** rates 는 모두 "1 USD 당 금액" 기준. */
    fun convert(amount: BigDecimal, from: String, to: String, rates: Map<String, BigDecimal>): BigDecimal? {
        val f = rates[from] ?: return null
        val t = rates[to] ?: return null
        if (f.signum() == 0) return null
        return amount.multiply(t, MathContext.DECIMAL128).divide(f, MathContext.DECIMAL128)
    }
}
