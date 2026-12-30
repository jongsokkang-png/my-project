package com.cellcalc.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cellcalc.app.core.CalcException
import com.cellcalc.app.core.ExpressionEvaluator
import com.cellcalc.app.core.ExpressionText
import com.cellcalc.app.core.LengthUnits
import com.cellcalc.app.core.AreaUnits
import com.cellcalc.app.core.NumberFormatter
import com.cellcalc.app.data.ExchangeRepository
import kotlinx.coroutines.launch
import java.math.BigDecimal

/** 변환기용 간단한 수식 입력 (끝에만 입력). 3+4.5 처럼 수식도 가능하다. */
class SimpleExprInput(initial: String = "") {
    var text by mutableStateOf(initial)

    fun key(k: String) {
        when (k) {
            "⌫" -> text = text.dropLast(1)
            "C" -> text = ""
            "." -> {
                val tail = text.takeLastWhile { it.isDigit() || it == '.' }
                if ('.' !in tail) text += if (tail.isEmpty()) "0." else "."
            }
            "()" -> text += ExpressionText.nextCloser(text)?.takeIf { text.lastOrNull()?.let { c -> c.isDigit() || c == ')' } == true }
                ?.toString() ?: "("
            else -> {
                if (k.length == 1 && k[0] in CalcViewModel.OPERATORS) {
                    if (text.isEmpty() && k != "−") return
                    val last = text.lastOrNull()
                    if (last != null && last in CalcViewModel.OPERATORS) text = text.dropLast(1)
                }
                text += k
            }
        }
    }

    fun set(value: BigDecimal) {
        text = NumberFormatter.toExpression(value)
    }

    /** 계산 결과 (수식이 불완전하면 null) */
    val value: BigDecimal?
        get() = if (text.isBlank()) null else try {
            ExpressionEvaluator().evaluate(ExpressionText.autoClose(text))
        } catch (_: CalcException) {
            null
        } catch (_: ArithmeticException) {
            null
        }

    val isExpression: Boolean get() = text.any { it in CalcViewModel.OPERATORS || it == '(' }
}

class UnitsViewModel : ViewModel() {
    val lengthInput = SimpleExprInput("1")
    var lengthUnit by mutableStateOf(LengthUnits.byId("m"))

    val areaInput = SimpleExprInput("1")
    var areaUnit by mutableStateOf(AreaUnits.byId("pyeong"))

    /** 넓이 탭: 가로×세로 모드 */
    var rectMode by mutableStateOf(false)
    val widthInput = SimpleExprInput("")
    val heightInput = SimpleExprInput("")
    var rectUnit by mutableStateOf(LengthUnits.byId("m"))
    /** 0 = 가로, 1 = 세로 */
    var activeRectField by mutableStateOf(0)
}

class ExchangeViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = ExchangeRepository(app)

    var table by mutableStateOf(repo.cached())
        private set
    var loading by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var base by mutableStateOf(repo.baseCode)
        private set
    var favorites by mutableStateOf(repo.favorites)
        private set

    val input = SimpleExprInput("1")

    init {
        if (table.offline || repo.isStale()) refresh()
    }

    fun refresh() {
        if (loading) return
        loading = true
        viewModelScope.launch {
            try {
                table = repo.fetch()
                message = null
            } catch (e: Exception) {
                message = if (table.offline) {
                    "인터넷에 연결할 수 없어 예시 환율(참고용)을 표시합니다."
                } else {
                    "최신 환율을 불러오지 못해 마지막으로 저장된 환율을 사용합니다."
                }
            } finally {
                loading = false
            }
        }
    }

    fun selectBase(code: String, carryAmount: BigDecimal? = null) {
        base = code
        repo.baseCode = code
        if (carryAmount != null) input.set(carryAmount)
    }

    fun toggleFavorite(code: String) {
        favorites = if (code in favorites) favorites - code else favorites + code
        repo.favorites = favorites
    }

}
