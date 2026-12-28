package com.freeai.agent.agent

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigDecimal
import kotlin.math.PI
import kotlin.math.E
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

class CalculatorTool : AgentTool {
    override val name: String = "calculator"
    override val displayNameAr: String = "الآلة الحاسبة العلمية"
    override val description: String =
        "Evaluates mathematical expressions accurately (supports +, -, *, /, ^, %, parentheses, pi, e, sqrt, sin, cos, tan, abs, ln, log, round)."
    override val descriptionAr: String =
        "تنفيذ العمليات الحسابية والعلمية بدقة (الجمع، الضرب، الأسس، الجذور، الدوال المثلثية)."
    override val parameterSchemaHint: String = """{"expression": "string (e.g. (25 * 4) + sqrt(144))"}"""

    override suspend fun execute(arguments: JsonObject): ToolResult {
        val expr = arguments["expression"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (expr.isEmpty()) {
            return ToolResult("خطأ: يجب تمرير معامل expression غير فارغ.", isError = true)
        }
        return try {
            val value = evaluateExpression(expr)
            if (value.isNaN() || value.isInfinite()) {
                ToolResult("النتيجة غير معرّفة أو لانهائية (NaN / Infinity)", isError = true)
            } else {
                val formatted = formatNumber(value)
                ToolResult("$expr = $formatted")
            }
        } catch (e: Exception) {
            ToolResult("تعذر حساب التعبير '$expr': ${e.message}", isError = true)
        }
    }

    companion object {
        fun evaluateExpression(input: String): Double {
            val normalized = input
                .replace("×", "*")
                .replace("÷", "/")
                .replace("−", "-")
                .replace(",", "")
            return Parser(normalized).parse()
        }

        private fun formatNumber(value: Double): String {
            val longVal = value.toLong()
            return if (value == longVal.toDouble()) {
                longVal.toString()
            } else {
                BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
            }
        }
    }

    private class Parser(private val str: String) {
        private var pos = -1
        private var ch = -1

        private fun nextChar() {
            ch = if (++pos < str.length) str[pos].code else -1
        }

        private fun eat(charToEat: Int): Boolean {
            while (ch == ' '.code || ch == '\t'.code || ch == '\n'.code) nextChar()
            if (ch == charToEat) {
                nextChar()
                return true
            }
            return false
        }

        fun parse(): Double {
            nextChar()
            val x = parseExpression()
            while (ch == ' '.code || ch == '\t'.code || ch == '\n'.code) nextChar()
            if (pos < str.length) {
                throw IllegalArgumentException("رمز غير متوقع: '${ch.toChar()}'")
            }
            return x
        }

        private fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                when {
                    eat('+'.code) -> x += parseTerm()
                    eat('-'.code) -> x -= parseTerm()
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parseFactor()
            while (true) {
                when {
                    eat('*'.code) -> x *= parseFactor()
                    eat('/'.code) -> {
                        val divisor = parseFactor()
                        if (divisor == 0.0) throw ArithmeticException("لا يمكن القسمة على صفر")
                        x /= divisor
                    }
                    eat('%'.code) -> x %= parseFactor()
                    else -> return x
                }
            }
        }

        private fun parseFactor(): Double {
            if (eat('+'.code)) return parseFactor()
            if (eat('-'.code)) return -parseFactor()

            var x: Double
            val startPos = pos
            if (eat('('.code)) {
                x = parseExpression()
                if (!eat(')'.code)) throw IllegalArgumentException("قوس إغلاق مفقود ')'")
            } else if ((ch in '0'.code..'9'.code) || ch == '.'.code) {
                while ((ch in '0'.code..'9'.code) || ch == '.'.code) nextChar()
                x = str.substring(startPos, pos).toDouble()
            } else if (ch in 'a'.code..'z'.code || ch in 'A'.code..'Z'.code) {
                while (ch in 'a'.code..'z'.code || ch in 'A'.code..'Z'.code || ch in '0'.code..'9'.code) {
                    nextChar()
                }
                val ident = str.substring(startPos, pos).lowercase()
                x = when (ident) {
                    "pi" -> PI
                    "e" -> E
                    else -> {
                        val arg = parseFactor()
                        when (ident) {
                            "sqrt" -> sqrt(arg)
                            "abs" -> abs(arg)
                            "sin" -> sin(Math.toRadians(arg))
                            "cos" -> cos(Math.toRadians(arg))
                            "tan" -> tan(Math.toRadians(arg))
                            "ln" -> ln(arg)
                            "log", "log10" -> log10(arg)
                            "round" -> round(arg)
                            "floor" -> floor(arg)
                            "ceil" -> ceil(arg)
                            else -> throw IllegalArgumentException("دالة غير معروفة: $ident")
                        }
                    }
                }
            } else {
                throw IllegalArgumentException("تعبير رياضي غير صالح قرب الموضع $pos")
            }

            if (eat('^'.code)) {
                x = x.pow(parseFactor())
            }
            return x
        }
    }
}
