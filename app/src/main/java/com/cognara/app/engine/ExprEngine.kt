package com.cognara.app.engine

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Safe arithmetic expression evaluator for the simulation DSL.
 *
 * Grammar (no reflection, no script engine, no IO):
 *   or    := and (("||" | "or") and)*
 *   and   := cmp (("&&" | "and") cmp)*
 *   cmp   := add ((==|!=|<=|>=|<|>) add)?          -> 1.0 / 0.0
 *   add   := mul ((+|-) mul)*
 *   mul   := unary ((*|/|%) unary | implicit-mul unary)*
 *   unary := (-|+|!|not) unary | pow
 *   pow   := primary (^ unary)?                    right associative,
 *           binds tighter than unary minus (-2^2 = -(2^2) = -4)
 *   primary := number | ident | ident(args) | ( expr )
 *
 * Constants: pi / e / tau. Functions: sin cos tan asin acos atan sqrt abs
 * log (base 10) ln exp floor ceil min max pow. Implicit multiplication is
 * tolerated (2x, 2(x+1), a·x written as a*x or ax is NOT split: "ax" is one
 * identifier). Division by zero and domain errors yield NaN so curve
 * plotting simply leaves a gap instead of crashing.
 */
object ExprEngine {

    /** A compiled expression; evaluate many times with different variables. */
    class Compiled internal constructor(
        val source: String,
        private val root: Node,
        val variables: Set<String>,
    ) {
        fun eval(vars: Map<String, Double>): Double = root.eval(vars)
    }

    /** Compile, or null when the expression is not in the safe grammar. */
    fun compile(source: String): Compiled? {
        val text = source.trim()
        if (text.isEmpty() || text.length > 500) return null
        return try {
            val parser = Parser(tokenize(text))
            val root = parser.parseOr()
            parser.expectEnd()
            Compiled(text, root, parser.variables.toSet())
        } catch (e: ExprError) {
            null
        }
    }

    /** One-shot evaluate; null when unparseable. Unknown variables are NaN. */
    fun evaluate(source: String, vars: Map<String, Double> = emptyMap()): Double? =
        compile(source)?.eval(vars)

    fun isValid(source: String): Boolean = compile(source) != null

    private class ExprError(message: String) : Exception(message)

    /* ---------------- AST ---------------- */

    internal sealed class Node {
        abstract fun eval(vars: Map<String, Double>): Double

        class Num(val v: Double) : Node() {
            override fun eval(vars: Map<String, Double>): Double = v
        }

        class Var(val name: String) : Node() {
            override fun eval(vars: Map<String, Double>): Double = vars[name] ?: Double.NaN
        }

        class Neg(val inner: Node) : Node() {
            override fun eval(vars: Map<String, Double>): Double = -inner.eval(vars)
        }

        class Not(val inner: Node) : Node() {
            override fun eval(vars: Map<String, Double>): Double =
                if (inner.eval(vars) == 0.0) 1.0 else 0.0
        }

        class Binary(val op: String, val left: Node, val right: Node) : Node() {
            override fun eval(vars: Map<String, Double>): Double {
                // Short-circuit logic so guards like "x!=0 && 1/x>2" behave.
                if (op == "&&") {
                    return if (left.eval(vars) == 0.0) 0.0
                    else if (right.eval(vars) != 0.0) 1.0 else 0.0
                }
                if (op == "||") {
                    return if (left.eval(vars) != 0.0) 1.0
                    else if (right.eval(vars) != 0.0) 1.0 else 0.0
                }
                val a = left.eval(vars)
                val b = right.eval(vars)
                return when (op) {
                    "+" -> a + b
                    "-" -> a - b
                    "*" -> a * b
                    "/" -> if (b == 0.0) Double.NaN else a / b
                    "%" -> if (b == 0.0) Double.NaN else a % b
                    "^" -> a.pow(b)
                    "==" -> if (a == b) 1.0 else 0.0
                    "!=" -> if (a != b) 1.0 else 0.0
                    "<" -> if (a < b) 1.0 else 0.0
                    "<=" -> if (a <= b) 1.0 else 0.0
                    ">" -> if (a > b) 1.0 else 0.0
                    ">=" -> if (a >= b) 1.0 else 0.0
                    else -> Double.NaN
                }
            }
        }

        class Call(val name: String, val args: List<Node>) : Node() {
            override fun eval(vars: Map<String, Double>): Double {
                val values = args.map { it.eval(vars) }
                val a = values.getOrElse(0) { Double.NaN }
                val b = values.getOrElse(1) { Double.NaN }
                return when (name) {
                    "sin" -> sin(a)
                    "cos" -> cos(a)
                    "tan" -> tan(a)
                    "asin" -> asin(a)
                    "acos" -> acos(a)
                    "atan" -> atan(a)
                    "sqrt" -> if (a < 0.0) Double.NaN else sqrt(a)
                    "abs" -> abs(a)
                    "log" -> if (a <= 0.0) Double.NaN else log10(a)
                    "ln" -> if (a <= 0.0) Double.NaN else ln(a)
                    "exp" -> exp(a)
                    "floor" -> floor(a)
                    "ceil" -> ceil(a)
                    "min" -> values.minOrNull() ?: Double.NaN
                    "max" -> values.maxOrNull() ?: Double.NaN
                    "pow" -> a.pow(b)
                    else -> Double.NaN
                }
            }
        }
    }

    private val functions = setOf(
        "sin", "cos", "tan", "asin", "acos", "atan", "sqrt", "abs",
        "log", "ln", "exp", "floor", "ceil", "min", "max", "pow",
    )

    private val constants = mapOf(
        "pi" to Math.PI,
        "e" to Math.E,
        "tau" to 2.0 * Math.PI,
    )

    /* ---------------- tokenizer ---------------- */

    private sealed class Token {
        data class Number(val v: Double) : Token()
        data class Ident(val name: String) : Token()
        data class Op(val symbol: String) : Token()
    }

    private fun tokenize(text: String): List<Token> {
        val tokens = mutableListOf<Token>()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c.isWhitespace() -> i++
                c.isDigit() || (c == '.' && i + 1 < text.length && text[i + 1].isDigit()) -> {
                    val start = i
                    var dotSeen = false
                    while (i < text.length && (text[i].isDigit() || (text[i] == '.' && !dotSeen))) {
                        if (text[i] == '.') dotSeen = true
                        i++
                    }
                    // exponent, e.g. 1e-3 (only when digits follow)
                    if (i < text.length && (text[i] == 'e' || text[i] == 'E')) {
                        var j = i + 1
                        if (j < text.length && (text[j] == '+' || text[j] == '-')) j++
                        if (j < text.length && text[j].isDigit()) {
                            while (j < text.length && text[j].isDigit()) j++
                            i = j
                        }
                    }
                    tokens.add(
                        Token.Number(
                            text.substring(start, i).toDoubleOrNull()
                                ?: throw ExprError("bad number"),
                        ),
                    )
                }
                c.isLetter() || c == '_' -> {
                    val start = i
                    while (i < text.length && (text[i].isLetterOrDigit() || text[i] == '_')) i++
                    tokens.add(Token.Ident(text.substring(start, i)))
                }
                c == 'π' -> {
                    tokens.add(Token.Number(Math.PI))
                    i++
                }
                c == '×' || c == '·' -> {
                    tokens.add(Token.Op("*"))
                    i++
                }
                c == '÷' -> {
                    tokens.add(Token.Op("/"))
                    i++
                }
                c == '−' -> {
                    tokens.add(Token.Op("-"))
                    i++
                }
                else -> {
                    val two = if (i + 1 < text.length) text.substring(i, i + 2) else ""
                    when {
                        two in setOf("==", "!=", "<=", ">=", "&&", "||", "**") -> {
                            tokens.add(Token.Op(if (two == "**") "^" else two))
                            i += 2
                        }
                        c in "+-*/%^(),<>!" -> {
                            tokens.add(Token.Op(c.toString()))
                            i++
                        }
                        else -> throw ExprError("unsupported character $c")
                    }
                }
            }
        }
        return tokens
    }

    /* ---------------- parser ---------------- */

    private class Parser(private val tokens: List<Token>) {
        private var pos = 0
        val variables = mutableSetOf<String>()

        private fun peek(): Token? = tokens.getOrNull(pos)
        private fun next(): Token? = tokens.getOrNull(pos++)
        private fun peekOp(symbol: String): Boolean = (peek() as? Token.Op)?.symbol == symbol
        private fun peekIdent(name: String): Boolean =
            (peek() as? Token.Ident)?.name?.lowercase() == name

        fun expectEnd() {
            if (pos < tokens.size) throw ExprError("trailing tokens")
        }

        fun parseOr(): Node {
            var left = parseAnd()
            while (peekOp("||") || peekIdent("or")) {
                next()
                left = Node.Binary("||", left, parseAnd())
            }
            return left
        }

        private fun parseAnd(): Node {
            var left = parseComparison()
            while (peekOp("&&") || peekIdent("and")) {
                next()
                left = Node.Binary("&&", left, parseComparison())
            }
            return left
        }

        private fun parseComparison(): Node {
            val left = parseAdditive()
            val op = (peek() as? Token.Op)?.symbol
            if (op in setOf("==", "!=", "<", "<=", ">", ">=")) {
                next()
                return Node.Binary(op!!, left, parseAdditive())
            }
            return left
        }

        private fun parseAdditive(): Node {
            var left = parseMultiplicative()
            while (peekOp("+") || peekOp("-")) {
                val op = (next() as Token.Op).symbol
                left = Node.Binary(op, left, parseMultiplicative())
            }
            return left
        }

        private fun parseMultiplicative(): Node {
            var left = parseUnary()
            while (true) {
                val op = (peek() as? Token.Op)?.symbol
                when {
                    op == "*" || op == "/" || op == "%" -> {
                        next()
                        left = Node.Binary(op, left, parseUnary())
                    }
                    // implicit multiplication: 2x / 2(x+1) / (x+1)(x-1) / a sin(x).
                    // Logic keywords are not factors: "x and y" must reach
                    // parseAnd instead of multiplying x by a variable "and".
                    peek() is Token.Number || peekOp("(") ||
                        (peek() as? Token.Ident)?.name?.lowercase()
                            ?.let { it !in setOf("and", "or", "not") } == true -> {
                        left = Node.Binary("*", left, parseUnary())
                    }
                    else -> return left
                }
            }
        }

        private fun parsePower(): Node {
            val base = parsePrimary()
            if (peekOp("^")) {
                next()
                // Exponent is a unary so 2^-2 works and ^ stays
                // right-associative (2^3^2 = 2^(3^2)).
                return Node.Binary("^", base, parseUnary())
            }
            return base
        }

        private fun parseUnary(): Node = when {
            peekOp("-") -> {
                next()
                Node.Neg(parseUnary())
            }
            peekOp("+") -> {
                next()
                parseUnary()
            }
            peekOp("!") || peekIdent("not") -> {
                next()
                Node.Not(parseUnary())
            }
            else -> parsePower()
        }

        private fun parsePrimary(): Node = when (val token = next()) {
            is Token.Number -> Node.Num(token.v)
            is Token.Ident -> {
                val name = token.name.lowercase()
                when {
                    peekOp("(") -> {
                        if (name !in functions) throw ExprError("unknown function $name")
                        next()
                        val args = mutableListOf<Node>()
                        if (!peekOp(")")) {
                            args.add(parseOr())
                            while (peekOp(",")) {
                                next()
                                args.add(parseOr())
                            }
                        }
                        if (!peekOp(")")) throw ExprError("missing )")
                        next()
                        val arityOk = when (name) {
                            "min", "max" -> args.isNotEmpty()
                            "pow" -> args.size == 2
                            else -> args.size == 1
                        }
                        if (!arityOk) throw ExprError("wrong argument count for $name")
                        Node.Call(name, args)
                    }
                    // Reserved constants are case-insensitive and cannot be
                    // shadowed by a same-named variable (E / PI / Tau).
                    name in constants -> Node.Num(constants.getValue(name))
                    else -> {
                        variables.add(token.name)
                        Node.Var(token.name)
                    }
                }
            }
            is Token.Op -> {
                if (token.symbol == "(") {
                    val inner = parseOr()
                    if (!peekOp(")")) throw ExprError("missing )")
                    next()
                    inner
                } else {
                    throw ExprError("unexpected ${token.symbol}")
                }
            }
            null -> throw ExprError("incomplete expression")
        }
    }
}
