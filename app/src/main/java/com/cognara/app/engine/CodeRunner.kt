package com.cognara.app.engine

/**
 * Safe mini interpreter for classroom code scenes. Supports, per line:
 * arithmetic expressions (+ - * / % and parentheses), variable assignment
 * (x = … / val x = … / var x = …), string literals with + concatenation,
 * comparisons (== != < <= > >=), and print(...) / println(...).
 * Anything else is reported honestly as an unsupported line; nothing is
 * executed outside this evaluator (no reflection, no IO).
 */
object CodeRunner {

    private sealed class Value {
        data class Num(val v: Double) : Value()
        data class Str(val v: String) : Value()
        data class Bool(val v: Boolean) : Value()

        fun display(): String = when (this) {
            is Num -> if (v == v.toLong().toDouble() && v.isFinite()) v.toLong().toString()
            else v.toString()
            is Str -> v
            is Bool -> v.toString()
        }
    }

    private class ParseError(message: String) : Exception(message)

    fun run(code: String): String {
        val vars = mutableMapOf<String, Value>()
        val out = StringBuilder()
        code.lines().forEachIndexed { index, raw ->
            val lineNo = index + 1
            // Strip // comments that are not inside a string literal.
            val line = stripComment(raw).trim().removeSuffix(";").trim()
            if (line.isEmpty()) return@forEachIndexed
            try {
                executeLine(line, vars, out)
            } catch (e: ParseError) {
                out.append("第 $lineNo 行出错：").append(e.message).append('\n')
            }
        }
        return out.toString().trimEnd('\n').ifEmpty { "（没有输出：试试 print(1 + 2)）" }
    }

    private fun stripComment(line: String): String {
        var inString = false
        var quote = ' '
        var i = 0
        while (i < line.length - 1) {
            val c = line[i]
            if (inString) {
                if (c == '\\') i++
                else if (c == quote) inString = false
            } else if (c == '"' || c == '\'') {
                inString = true
                quote = c
            } else if (c == '/' && line[i + 1] == '/') {
                return line.substring(0, i)
            }
            i++
        }
        return line
    }

    private fun executeLine(line: String, vars: MutableMap<String, Value>, out: StringBuilder) {
        val parser = Parser(tokenize(line), vars)
        parser.statement(out)
        parser.expectEnd()
    }

    /* ---------------- tokenizer ---------------- */

    private sealed class Token {
        data class Number(val v: Double) : Token()
        data class Text(val v: String) : Token()
        data class Ident(val name: String) : Token()
        data class Op(val symbol: String) : Token()
    }

    private fun tokenize(line: String): List<Token> {
        val tokens = mutableListOf<Token>()
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c.isWhitespace() -> i++
                c.isDigit() || (c == '.' && i + 1 < line.length && line[i + 1].isDigit()) -> {
                    val start = i
                    var dotSeen = false
                    while (i < line.length && (line[i].isDigit() || (line[i] == '.' && !dotSeen))) {
                        if (line[i] == '.') dotSeen = true
                        i++
                    }
                    val text = line.substring(start, i)
                    tokens.add(Token.Number(text.toDoubleOrNull()
                        ?: throw ParseError("数字「$text」无法解析")))
                }
                c == '"' || c == '\'' -> {
                    val quote = c
                    i++
                    val sb = StringBuilder()
                    var closed = false
                    while (i < line.length) {
                        val ch = line[i]
                        if (ch == '\\' && i + 1 < line.length) {
                            sb.append(
                                when (line[i + 1]) {
                                    'n' -> '\n'
                                    't' -> '\t'
                                    '\\' -> '\\'
                                    '"' -> '"'
                                    '\'' -> '\''
                                    else -> line[i + 1]
                                },
                            )
                            i += 2
                        } else if (ch == quote) {
                            closed = true
                            i++
                            break
                        } else {
                            sb.append(ch)
                            i++
                        }
                    }
                    if (!closed) throw ParseError("字符串缺少结束引号")
                    tokens.add(Token.Text(sb.toString()))
                }
                c.isLetter() || c == '_' -> {
                    val start = i
                    while (i < line.length && (line[i].isLetterOrDigit() || line[i] == '_')) i++
                    tokens.add(Token.Ident(line.substring(start, i)))
                }
                else -> {
                    val two = if (i + 1 < line.length) line.substring(i, i + 2) else ""
                    if (two in setOf("==", "!=", "<=", ">=")) {
                        tokens.add(Token.Op(two))
                        i += 2
                    } else if (c in "+-*/%()=<>") {
                        tokens.add(Token.Op(c.toString()))
                        i++
                    } else {
                        throw ParseError("不支持的符号「$c」（仅支持表达式、赋值与 print）")
                    }
                }
            }
        }
        return tokens
    }

    /* ---------------- recursive-descent parser ---------------- */

    private class Parser(
        private val tokens: List<Token>,
        private val vars: MutableMap<String, Value>,
    ) {
        private var pos = 0

        private fun peek(): Token? = tokens.getOrNull(pos)
        private fun next(): Token? = tokens.getOrNull(pos++)
        private fun peekOp(symbol: String): Boolean =
            (peek() as? Token.Op)?.symbol == symbol

        fun expectEnd() {
            if (pos < tokens.size) throw ParseError("这一行有多余内容，暂不支持该语法")
        }

        fun statement(out: StringBuilder) {
            val first = peek() as? Token.Ident
            // val x = … / var x = …
            if (first != null && (first.name == "val" || first.name == "var")) {
                next()
                assign(out)
                return
            }
            // print(...) / println(...)
            if (first != null && (first.name == "print" || first.name == "println")) {
                next()
                if (!peekOp("(")) throw ParseError("print 后面需要括号，如 print(1 + 2)")
                next()
                val value = if (peekOp(")")) Value.Str("") else expression()
                if (!peekOp(")")) throw ParseError("print 缺少右括号")
                next()
                out.append(value.display()).append('\n')
                return
            }
            // x = …
            val second = tokens.getOrNull(pos + 1) as? Token.Op
            if (first != null && second?.symbol == "=") {
                assign(out)
                return
            }
            // Bare expression: echo its value (REPL style).
            val value = expression()
            out.append(value.display()).append('\n')
        }

        private fun assign(out: StringBuilder) {
            val name = (next() as? Token.Ident)?.name
                ?: throw ParseError("赋值左边需要变量名")
            if (name in setOf("print", "println", "val", "var", "true", "false")) {
                throw ParseError("「$name」是保留字，不能作变量名")
            }
            if (!peekOp("=")) throw ParseError("赋值需要 =，如 $name = 3")
            next()
            vars[name] = expression()
        }

        // comparison := additive ((==|!=|<|<=|>|>=) additive)?
        private fun expression(): Value {
            val left = additive()
            val op = (peek() as? Token.Op)?.symbol
            if (op in setOf("==", "!=", "<", "<=", ">", ">=")) {
                next()
                val right = additive()
                return compare(op!!, left, right)
            }
            return left
        }

        private fun compare(op: String, left: Value, right: Value): Value {
            if (left is Value.Num && right is Value.Num) {
                return Value.Bool(
                    when (op) {
                        "==" -> left.v == right.v
                        "!=" -> left.v != right.v
                        "<" -> left.v < right.v
                        "<=" -> left.v <= right.v
                        ">" -> left.v > right.v
                        else -> left.v >= right.v
                    },
                )
            }
            if (op == "==" || op == "!=") {
                val equal = left.display() == right.display()
                return Value.Bool(if (op == "==") equal else !equal)
            }
            throw ParseError("只有数字之间可以做大小比较")
        }

        // additive := multiplicative ((+|-) multiplicative)*
        private fun additive(): Value {
            var left = multiplicative()
            while (peekOp("+") || peekOp("-")) {
                val op = (next() as Token.Op).symbol
                val right = multiplicative()
                left = if (op == "+") plus(left, right) else numeric(left, right, "-") { a, b -> a - b }
            }
            return left
        }

        // multiplicative := unary ((*|/|%) unary)*
        private fun multiplicative(): Value {
            var left = unary()
            while (peekOp("*") || peekOp("/") || peekOp("%")) {
                val op = (next() as Token.Op).symbol
                val right = unary()
                left = when (op) {
                    "*" -> numeric(left, right, "*") { a, b -> a * b }
                    "/" -> numeric(left, right, "/") { a, b ->
                        if (b == 0.0) throw ParseError("除数不能为 0")
                        a / b
                    }
                    else -> numeric(left, right, "%") { a, b ->
                        if (b == 0.0) throw ParseError("取余的除数不能为 0")
                        a % b
                    }
                }
            }
            return left
        }

        private fun unary(): Value {
            if (peekOp("-")) {
                next()
                val v = unary()
                if (v !is Value.Num) throw ParseError("负号只能用在数字前面")
                return Value.Num(-v.v)
            }
            if (peekOp("+")) {
                next()
                return unary()
            }
            return primary()
        }

        private fun primary(): Value = when (val token = next()) {
            is Token.Number -> Value.Num(token.v)
            is Token.Text -> Value.Str(token.v)
            is Token.Ident -> when (token.name) {
                "true" -> Value.Bool(true)
                "false" -> Value.Bool(false)
                else -> vars[token.name]
                    ?: throw ParseError("变量「${token.name}」还没有赋值")
            }
            is Token.Op -> {
                if (token.symbol == "(") {
                    val value = expression()
                    if (!peekOp(")")) throw ParseError("缺少右括号")
                    next()
                    value
                } else {
                    throw ParseError("不支持的语法：${token.symbol}")
                }
            }
            null -> throw ParseError("表达式不完整")
        }

        private fun plus(left: Value, right: Value): Value =
            if (left is Value.Num && right is Value.Num) Value.Num(left.v + right.v)
            else Value.Str(left.display() + right.display())

        private fun numeric(
            left: Value,
            right: Value,
            op: String,
            f: (Double, Double) -> Double,
        ): Value {
            if (left !is Value.Num || right !is Value.Num) {
                throw ParseError("运算符 $op 两边都需要数字")
            }
            return Value.Num(f(left.v, right.v))
        }
    }
}
