package com.cellcalc.app.core

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** 계산 중 발생하는 사용자용 오류. message 는 화면에 그대로 표시된다. */
class CalcException(message: String) : Exception(message)

/**
 * 퍼센트 해석 방식.
 * - EXCEL: 10% 는 항상 0.1 (엑셀과 동일, 100+10% = 100.1)
 * - CALCULATOR: 덧셈/뺄셈 뒤의 % 는 왼쪽 값의 비율 (일반 계산기, 100+10% = 110)
 */
enum class PercentMode { EXCEL, CALCULATOR }

/**
 * 엑셀처럼 한 줄 수식을 계산하는 엔진.
 *
 * 지원: + − × ÷ ^ %, 괄호 ( ) [ ] { }, 암시적 곱셈 2(3+4),
 * 함수 SUM AVERAGE(AVG) MIN MAX PRODUCT ROUND ROUNDUP ROUNDDOWN INT ABS MOD SQRT POWER,
 * 이전 결과 ANS, 계산 기록 참조 #번호.
 * 모든 계산은 BigDecimal(34자리)로 수행되어 0.1+0.2 = 0.3 처럼 정확하다.
 */
class ExpressionEvaluator(
    private val percentMode: PercentMode = PercentMode.EXCEL,
    private val lastAnswer: BigDecimal? = null,
    private val reference: (Int) -> BigDecimal? = { null },
) {
    fun evaluate(expression: String): BigDecimal {
        val tokens = tokenize(expression)
        if (tokens.isEmpty()) throw CalcException("수식을 입력하세요")
        return eval(Parser(tokens).parse())
    }

    private fun eval(n: Node): BigDecimal = when (n) {
        is Node.Num -> n.value
        is Node.Neg -> eval(n.child).negate()
        is Node.Pct -> eval(n.child).divide(HUNDRED, MC)
        is Node.Ans -> lastAnswer ?: throw CalcException("이전 결과(ANS)가 없습니다")
        is Node.Ref -> reference(n.id) ?: throw CalcException("기록 #${n.id} 을(를) 찾을 수 없습니다")
        is Node.Call -> call(n.name, n.args.map { eval(it) })
        is Node.Bin -> {
            val right = n.right
            if (percentMode == PercentMode.CALCULATOR && (n.op == '+' || n.op == '-') && right is Node.Pct) {
                val l = eval(n.left)
                val delta = l.multiply(eval(right.child), MC).divide(HUNDRED, MC)
                if (n.op == '+') l.add(delta, MC) else l.subtract(delta, MC)
            } else {
                binary(n.op, eval(n.left), eval(right))
            }
        }
    }

    private fun binary(op: Char, l: BigDecimal, r: BigDecimal): BigDecimal = when (op) {
        '+' -> l.add(r, MC)
        '-' -> l.subtract(r, MC)
        '*' -> l.multiply(r, MC)
        '/' -> divide(l, r)
        '^' -> power(l, r)
        else -> throw CalcException("알 수 없는 연산자: $op")
    }

    private fun call(name: String, a: List<BigDecimal>): BigDecimal {
        fun arity(min: Int, max: Int = min) {
            if (a.size < min || a.size > max) {
                val expected = if (min == max) "$min" else "$min~$max"
                throw CalcException("$name 함수는 인수가 ${expected}개 필요합니다")
            }
        }
        return when (name) {
            "SUM" -> { arity(1, Int.MAX_VALUE); a.fold(BigDecimal.ZERO) { s, v -> s.add(v, MC) } }
            "AVERAGE", "AVG" -> {
                arity(1, Int.MAX_VALUE)
                a.fold(BigDecimal.ZERO) { s, v -> s.add(v, MC) }.divide(BigDecimal(a.size), MC)
            }
            "MIN" -> { arity(1, Int.MAX_VALUE); a.min() }
            "MAX" -> { arity(1, Int.MAX_VALUE); a.max() }
            "PRODUCT" -> { arity(1, Int.MAX_VALUE); a.fold(BigDecimal.ONE) { s, v -> s.multiply(v, MC) } }
            "ROUND", "ROUNDUP", "ROUNDDOWN" -> {
                arity(1, 2)
                val digits = if (a.size == 2) toInt(a[1], name) else 0
                val mode = when (name) {
                    "ROUND" -> RoundingMode.HALF_UP
                    "ROUNDUP" -> RoundingMode.UP
                    else -> RoundingMode.DOWN
                }
                a[0].setScale(digits, mode)
            }
            "INT" -> { arity(1); a[0].setScale(0, RoundingMode.FLOOR) }
            "ABS" -> { arity(1); a[0].abs() }
            "MOD" -> {
                arity(2)
                // 엑셀과 동일: 결과의 부호는 나누는 수를 따른다.
                val q = divide(a[0], a[1]).setScale(0, RoundingMode.FLOOR)
                a[0].subtract(a[1].multiply(q, MC), MC)
            }
            "SQRT" -> { arity(1); sqrt(a[0]) }
            "POWER" -> { arity(2); power(a[0], a[1]) }
            else -> throw CalcException("알 수 없는 함수: $name")
        }
    }

    private fun toInt(v: BigDecimal, fn: String): Int = try {
        v.setScale(0, RoundingMode.DOWN).intValueExact()
    } catch (_: ArithmeticException) {
        throw CalcException("$fn 의 자릿수가 올바르지 않습니다")
    }

    private fun divide(l: BigDecimal, r: BigDecimal): BigDecimal {
        if (r.signum() == 0) throw CalcException("0으로 나눌 수 없습니다")
        return l.divide(r, MC)
    }

    private fun power(base: BigDecimal, exp: BigDecimal): BigDecimal {
        val intExp = try { exp.intValueExact() } catch (_: ArithmeticException) { null }
        if (intExp != null && kotlin.math.abs(intExp) <= 9999) {
            if (base.signum() == 0 && intExp < 0) throw CalcException("0으로 나눌 수 없습니다")
            return if (intExp >= 0) base.pow(intExp, MC) else BigDecimal.ONE.divide(base.pow(-intExp, MC), MC)
        }
        val r = Math.pow(base.toDouble(), exp.toDouble())
        if (r.isNaN() || r.isInfinite()) throw CalcException("계산할 수 없는 거듭제곱입니다")
        return BigDecimal(r.toString())
    }

    private fun sqrt(v: BigDecimal): BigDecimal {
        if (v.signum() < 0) throw CalcException("음수의 제곱근은 계산할 수 없습니다")
        if (v.signum() == 0) return BigDecimal.ZERO
        // BigDecimal.sqrt 는 Android API 33+ 이므로 뉴턴 방법으로 정밀도를 보정한다.
        var x = BigDecimal(Math.sqrt(v.toDouble()).toString())
        val two = BigDecimal(2)
        repeat(4) { x = x.add(v.divide(x, MC), MC).divide(two, MC) }
        return x
    }

    // ---------------------------------------------------------------- 토큰

    private sealed interface Token {
        data class Num(val value: BigDecimal) : Token
        data class Op(val op: Char) : Token
        data object Percent : Token
        data class Open(val ch: Char) : Token
        data class Close(val ch: Char) : Token
        data object Comma : Token
        data class Ident(val name: String) : Token
        data class Ref(val id: Int) : Token
    }

    private fun tokenize(src: String): List<Token> {
        val out = ArrayList<Token>()
        var i = 0
        while (i < src.length) {
            val c = src[i]
            when {
                c.isWhitespace() -> i++
                c.isDigit() || c == '.' -> {
                    val start = i
                    while (i < src.length && (src[i].isDigit() || src[i] == '.')) i++
                    val text = src.substring(start, i)
                    if (text.count { it == '.' } > 1 || text == ".") throw CalcException("잘못된 숫자: $text")
                    out += Token.Num(BigDecimal(if (text.startsWith('.')) "0$text" else text))
                }
                c == '+' -> { out += Token.Op('+'); i++ }
                c == '-' || c == '−' -> { out += Token.Op('-'); i++ }
                c == '*' || c == '×' -> { out += Token.Op('*'); i++ }
                c == '/' || c == '÷' -> { out += Token.Op('/'); i++ }
                c == '^' -> { out += Token.Op('^'); i++ }
                c == '%' -> { out += Token.Percent; i++ }
                c in OPENERS -> { out += Token.Open(c); i++ }
                c in CLOSERS -> { out += Token.Close(c); i++ }
                c == ',' || c == ';' -> { out += Token.Comma; i++ }
                c == '#' -> {
                    val start = ++i
                    while (i < src.length && src[i].isDigit()) i++
                    if (start == i) throw CalcException("# 뒤에 기록 번호가 필요합니다")
                    out += Token.Ref(src.substring(start, i).toInt())
                }
                c.isLetter() -> {
                    val start = i
                    while (i < src.length && src[i].isLetterOrDigit()) i++
                    out += Token.Ident(src.substring(start, i).uppercase())
                }
                else -> throw CalcException("알 수 없는 문자: $c")
            }
        }
        return out
    }

    // ---------------------------------------------------------------- 구문 트리

    private sealed interface Node {
        data class Num(val value: BigDecimal) : Node
        data class Neg(val child: Node) : Node
        data class Pct(val child: Node) : Node
        data class Bin(val op: Char, val left: Node, val right: Node) : Node
        data class Call(val name: String, val args: List<Node>) : Node
        data class Ref(val id: Int) : Node
        data object Ans : Node
    }

    /** 재귀 하강 파서. 우선순위: 괄호/함수 > % > ^ > 단항 − > × ÷ > + − */
    private class Parser(private val t: List<Token>) {
        private var pos = 0
        private fun peek(): Token? = t.getOrNull(pos)

        fun parse(): Node {
            val n = expr()
            val rest = peek()
            if (rest != null) {
                throw when (rest) {
                    is Token.Close -> CalcException("닫는 괄호 '${rest.ch}' 가 너무 많습니다")
                    is Token.Comma -> CalcException("쉼표(,)는 함수 안에서만 쓸 수 있습니다")
                    else -> CalcException("잘못된 수식입니다")
                }
            }
            return n
        }

        private fun expr(): Node {
            var left = term()
            while (true) {
                val p = peek()
                if (p is Token.Op && (p.op == '+' || p.op == '-')) {
                    pos++
                    left = Node.Bin(p.op, left, term())
                } else return left
            }
        }

        private fun term(): Node {
            var left = unary()
            while (true) {
                val p = peek()
                left = when {
                    p is Token.Op && (p.op == '*' || p.op == '/') -> { pos++; Node.Bin(p.op, left, unary()) }
                    // 암시적 곱셈: 2(3+4), (1+2)(3+4), 3ANS, 2#5, (2)3
                    p is Token.Open || p is Token.Ident || p is Token.Ref ||
                        (p is Token.Num && t[pos - 1] !is Token.Num) -> Node.Bin('*', left, power())
                    else -> return left
                }
            }
        }

        private fun unary(): Node {
            val p = peek()
            if (p is Token.Op && (p.op == '-' || p.op == '+')) {
                pos++
                val child = unary()
                return if (p.op == '-') Node.Neg(child) else child
            }
            return power()
        }

        private fun power(): Node {
            val base = postfix()
            val p = peek()
            if (p is Token.Op && p.op == '^') {
                pos++
                return Node.Bin('^', base, unary())
            }
            return base
        }

        private fun postfix(): Node {
            var n = primary()
            while (peek() == Token.Percent) { pos++; n = Node.Pct(n) }
            return n
        }

        private fun primary(): Node {
            val tok = peek() ?: throw CalcException("수식이 완성되지 않았습니다")
            pos++
            return when (tok) {
                is Token.Num -> Node.Num(tok.value)
                is Token.Ref -> Node.Ref(tok.id)
                is Token.Open -> {
                    if (peek() is Token.Close) throw CalcException("괄호 안이 비어 있습니다")
                    val inner = expr()
                    expectClose(tok.ch)
                    inner
                }
                is Token.Ident -> {
                    if (tok.name == "ANS") return Node.Ans
                    if (tok.name !in FUNCTIONS) throw CalcException("알 수 없는 함수: ${tok.name}")
                    val open = peek() as? Token.Open ?: throw CalcException("${tok.name} 뒤에 괄호가 필요합니다")
                    pos++
                    val args = ArrayList<Node>()
                    if (peek() !is Token.Close) {
                        while (true) {
                            args += expr()
                            if (peek() == Token.Comma) pos++ else break
                        }
                    }
                    expectClose(open.ch)
                    Node.Call(tok.name, args)
                }
                is Token.Op -> throw CalcException("연산자 '${displayOp(tok.op)}' 의 위치가 잘못되었습니다")
                is Token.Close -> throw CalcException("닫는 괄호 '${tok.ch}' 의 위치가 잘못되었습니다")
                Token.Comma -> throw CalcException("쉼표(,)의 위치가 잘못되었습니다")
                Token.Percent -> throw CalcException("% 의 위치가 잘못되었습니다")
            }
        }

        private fun expectClose(open: Char) {
            val expected = closerOf(open)
            when (val p = peek()) {
                null -> throw CalcException("괄호 '$open' 가 닫히지 않았습니다")
                is Token.Close -> {
                    if (p.ch != expected) throw CalcException("괄호 짝이 맞지 않습니다: '$open' 는 '$expected' 로 닫아야 합니다")
                    pos++
                }
                else -> throw CalcException("'$expected' 가 필요합니다")
            }
        }

        private fun displayOp(op: Char) = when (op) { '*' -> '×'; '/' -> '÷'; '-' -> '−'; else -> op }
    }

    companion object {
        val MC: MathContext = MathContext.DECIMAL128
        private val HUNDRED = BigDecimal(100)
        const val OPENERS = "([{"
        const val CLOSERS = ")]}"
        val FUNCTIONS = setOf(
            "SUM", "AVERAGE", "AVG", "MIN", "MAX", "PRODUCT",
            "ROUND", "ROUNDUP", "ROUNDDOWN", "INT", "ABS", "MOD", "SQRT", "POWER",
        )

        fun closerOf(open: Char): Char = CLOSERS[OPENERS.indexOf(open)]
    }
}
