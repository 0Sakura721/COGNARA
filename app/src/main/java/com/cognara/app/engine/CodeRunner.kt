package com.cognara.app.engine

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * Safe mini interpreter for classroom code scenes: a Python subset plus the
 * legacy Kotlin-flavoured lines (val/var, println, // comments) so old
 * courses keep running.
 *
 * Python subset: assignment / augmented assignment, if-elif-else,
 * for-in (range / list / string / dict), while, break / continue / pass,
 * def with positional parameters, defaults and return (recursion works),
 * list / dict / tuple literals with indexing, slicing and item assignment,
 * comparisons incl. in / not in, and-or-not, arithmetic + - * / // % **,
 * string concatenation / repetition / methods (upper lower title strip
 * split join replace startswith endswith find), list methods (append pop
 * insert remove index count), f-strings (f"...{x}..."), print with multiple
 * arguments, and builtins len range str int float bool abs min max sum
 * round sorted reversed type.
 *
 * Safety: pure evaluator, no reflection / IO / imports. A step budget stops
 * runaway loops and recursion depth is capped; every error is reported with
 * its line number and execution continues at the next top-level statement
 * (so partial output stays visible, as before).
 */
object CodeRunner {

    private const val MAX_STEPS = 300_000
    private const val MAX_DEPTH = 100
    private const val MAX_OUTPUT_CHARS = 20_000
    private const val MAX_STRING_CHARS = 1_000_000
    private const val MAX_LIST_ITEMS = 200_000
    private const val MAX_DISPLAY_DEPTH = 32

    fun run(code: String): String {
        val interpreter = Interpreter()
        return try {
            interpreter.runProgram(code)
        } catch (e: CodeError) {
            val partial = interpreter.outputText()
            (partial + "\n第 ${e.line} 行出错：" + e.message).trim()
        } catch (e: StackOverflowError) {
            (interpreter.outputText() + "\n运行出错：递归太深，已停止").trim()
        } catch (e: Exception) {
            // Last-resort guard: classroom code must never crash the app.
            (interpreter.outputText() +
                "\n运行出错：${e.message ?: "未知错误"}，已停止").trim()
        }
    }

    private class CodeError(val line: Int, message: String) : Exception(message)

    /* ---------------- values ---------------- */

    private sealed class Value {
        data class Num(val v: Double) : Value()
        data class Str(val v: String) : Value()
        data class Bool(val v: Boolean) : Value()
        data object None : Value()
        class ListVal(val items: MutableList<Value>) : Value()
        class DictVal(val entries: LinkedHashMap<String, Pair<Value, Value>>) : Value()
        class FuncVal(
            val name: String,
            val params: List<String>,
            val defaults: List<Expr?>,
            val body: List<Stmt>,
            val closure: Env,
            val line: Int,
        ) : Value()

        fun display(): String {
            val text = displayAt(0)
            return if (text.length > MAX_OUTPUT_CHARS) {
                text.take(MAX_OUTPUT_CHARS) + "…（已截断）"
            } else {
                text
            }
        }

        // Depth-capped: a self-referential list (a.append(a)) must render
        // as [[...]] instead of recursing until StackOverflow.
        private fun displayAt(depth: Int): String = when (this) {
            is Num -> formatNumber(v)
            is Str -> v
            // Lowercase kept for compatibility with pre-Python courses.
            is Bool -> v.toString()
            is None -> "None"
            is ListVal -> if (depth >= MAX_DISPLAY_DEPTH) {
                "[...]"
            } else {
                val shown = items.take(200).joinToString(", ", "[", "]") {
                    it.reprAt(depth + 1)
                }
                if (items.size > 200) {
                    shown.dropLast(1) + ", …（共 ${items.size} 项）]"
                } else {
                    shown
                }
            }
            is DictVal -> if (depth >= MAX_DISPLAY_DEPTH) {
                "{...}"
            } else {
                entries.values.take(200).joinToString(", ", "{", "}") {
                    "${it.first.reprAt(depth + 1)}: ${it.second.reprAt(depth + 1)}"
                }
            }
            is FuncVal -> "<函数 $name>"
        }

        fun repr(): String = reprAt(0)

        private fun reprAt(depth: Int): String =
            if (this is Str) "'${v.take(1000)}'" else displayAt(depth)

        fun truthy(): Boolean = when (this) {
            is Bool -> v
            is None -> false
            is Num -> v != 0.0
            is Str -> v.isNotEmpty()
            is ListVal -> items.isNotEmpty()
            is DictVal -> entries.isNotEmpty()
            is FuncVal -> true
        }

        fun typeName(): String = when (this) {
            is Num -> if (v == floor(v) && v.isFinite()) "int" else "float"
            is Str -> "str"
            is Bool -> "bool"
            is None -> "NoneType"
            is ListVal -> "list"
            is DictVal -> "dict"
            is FuncVal -> "function"
        }
    }

    private fun formatNumber(v: Double): String = when {
        v.isNaN() -> "nan"
        v.isInfinite() -> if (v > 0) "inf" else "-inf"
        v == v.toLong().toDouble() && abs(v) < 1e15 -> v.toLong().toString()
        else -> v.toString()
    }

    private fun dictKey(value: Value): String = when (value) {
        is Value.Str -> "s:" + value.v
        is Value.Num -> "n:" + formatNumber(value.v)
        is Value.Bool -> "b:" + value.v
        else -> "o:" + value.display()
    }

    /* ---------------- AST ---------------- */

    private sealed class Expr {
        abstract val line: Int

        data class NumLit(override val line: Int, val v: Double) : Expr()
        data class StrLit(override val line: Int, val v: String) : Expr()
        data class BoolLit(override val line: Int, val v: Boolean) : Expr()
        data class NoneLit(override val line: Int) : Expr()

        data class Name(override val line: Int, val name: String) : Expr()
        data class ListLit(override val line: Int, val items: List<Expr>) : Expr()
        data class DictLit(override val line: Int, val pairs: List<Pair<Expr, Expr>>) : Expr()
        data class Unary(override val line: Int, val op: String, val inner: Expr) : Expr()
        data class Binary(
            override val line: Int,
            val op: String,
            val left: Expr,
            val right: Expr,
        ) : Expr()

        data class Index(override val line: Int, val target: Expr, val index: Expr) : Expr()
        data class Slice(
            override val line: Int,
            val target: Expr,
            val from: Expr?,
            val to: Expr?,
        ) : Expr()

        data class Call(
            override val line: Int,
            val callee: Expr,
            val args: List<Expr>,
        ) : Expr()

        data class MethodCall(
            override val line: Int,
            val target: Expr,
            val method: String,
            val args: List<Expr>,
        ) : Expr()

        /** f-string parts: literal strings and embedded expressions. */
        data class FString(override val line: Int, val parts: List<Any>) : Expr()
    }

    private sealed class Stmt {
        abstract val line: Int

        data class ExprStmt(override val line: Int, val expr: Expr, val echo: Boolean) : Stmt()
        data class Assign(override val line: Int, val target: Expr, val value: Expr) : Stmt()
        data class AugAssign(
            override val line: Int,
            val target: Expr,
            val op: String,
            val value: Expr,
        ) : Stmt()

        data class If(
            override val line: Int,
            val branches: List<Pair<Expr, List<Stmt>>>,
            val elseBody: List<Stmt>,
        ) : Stmt()

        data class For(
            override val line: Int,
            val variable: String,
            val iterable: Expr,
            val body: List<Stmt>,
            val elseBody: List<Stmt>,
        ) : Stmt()

        data class While(
            override val line: Int,
            val condition: Expr,
            val body: List<Stmt>,
            val elseBody: List<Stmt>,
        ) : Stmt()

        data class FuncDef(
            override val line: Int,
            val name: String,
            val params: List<String>,
            val defaults: List<Expr?>,
            val body: List<Stmt>,
        ) : Stmt()

        data class Return(override val line: Int, val value: Expr?) : Stmt()
        data class Break(override val line: Int) : Stmt()
        data class Continue(override val line: Int) : Stmt()
        data class Pass(override val line: Int) : Stmt()
        data class ErrorStmt(override val line: Int, val message: String) : Stmt()
    }

    private class ReturnSignal(val value: Value) : Exception()
    private object BreakSignal : Exception()
    private object ContinueSignal : Exception()

    private class Env(val parent: Env?) {
        val vars = mutableMapOf<String, Value>()

        fun lookup(name: String): Value? = vars[name] ?: parent?.lookup(name)
    }

    /* ---------------- interpreter ---------------- */

    private class Interpreter {
        private val out = StringBuilder()
        private var steps = 0
        private var depth = 0

        fun outputText(): String = out.toString().trimEnd('\n')

        fun runProgram(code: String): String {
            val lines = logicalLines(code)
            val statements = BlockParser(lines).parseProgram()
            val env = Env(null)
            for (stmt in statements) {
                try {
                    exec(stmt, env, topLevel = true)
                } catch (e: CodeError) {
                    appendLine("第 ${e.line} 行出错：" + e.message)
                } catch (e: ReturnSignal) {
                    appendLine("第 ${stmt.line} 行出错：return 只能写在函数里面")
                } catch (e: BreakSignal) {
                    appendLine("第 ${stmt.line} 行出错：break 只能写在循环里面")
                } catch (e: ContinueSignal) {
                    appendLine("第 ${stmt.line} 行出错：continue 只能写在循环里面")
                }
                if (out.length > MAX_OUTPUT_CHARS) {
                    appendLine("（输出太长，已截断）")
                    break
                }
            }
            return outputText().ifEmpty { "（没有输出：试试 print(1 + 2)）" }
        }

        private fun appendLine(text: String) {
            if (out.length > MAX_OUTPUT_CHARS) return
            out.append(text).append('\n')
        }

        private fun checkString(text: String, line: Int): String {
            if (text.length > MAX_STRING_CHARS) {
                throw CodeError(line, "字符串太长（超过 $MAX_STRING_CHARS 个字符），已停止")
            }
            return text
        }

        private fun checkListSize(size: Long, line: Int) {
            if (size > MAX_LIST_ITEMS) {
                throw CodeError(line, "列表太长（超过 $MAX_LIST_ITEMS 项），已停止")
            }
        }

        private fun step(line: Int) {
            steps++
            if (steps > MAX_STEPS) {
                throw CodeError(line, "运行步数超过上限（$MAX_STEPS 步），可能有死循环，已停止")
            }
        }

        private fun execBlock(body: List<Stmt>, env: Env) {
            for (stmt in body) exec(stmt, env, topLevel = false)
        }

        private fun exec(stmt: Stmt, env: Env, topLevel: Boolean) {
            step(stmt.line)
            when (stmt) {
                is Stmt.ExprStmt -> {
                    val value = eval(stmt.expr, env)
                    if (stmt.echo && topLevel && value !is Value.None) {
                        appendLine(value.display())
                    }
                }
                is Stmt.Assign -> assign(stmt.target, eval(stmt.value, env), env, stmt.line)
                is Stmt.AugAssign -> {
                    val current = eval(stmt.target, env)
                    val updated = binaryOp(stmt.op, current, eval(stmt.value, env), stmt.line)
                    assign(stmt.target, updated, env, stmt.line)
                }
                is Stmt.If -> {
                    var done = false
                    for ((condition, body) in stmt.branches) {
                        if (eval(condition, env).truthy()) {
                            execBlock(body, env)
                            done = true
                            break
                        }
                    }
                    if (!done) execBlock(stmt.elseBody, env)
                }
                is Stmt.For -> {
                    val items = iterableItems(eval(stmt.iterable, env), stmt.line)
                    var broke = false
                    for (item in items) {
                        step(stmt.line)
                        env.vars[stmt.variable] = item
                        try {
                            execBlock(stmt.body, env)
                        } catch (e: ContinueSignal) {
                            continue
                        } catch (e: BreakSignal) {
                            broke = true
                            break
                        }
                    }
                    if (!broke) execBlock(stmt.elseBody, env)
                }
                is Stmt.While -> {
                    var broke = false
                    while (eval(stmt.condition, env).truthy()) {
                        step(stmt.line)
                        try {
                            execBlock(stmt.body, env)
                        } catch (e: ContinueSignal) {
                            continue
                        } catch (e: BreakSignal) {
                            broke = true
                            break
                        }
                    }
                    if (!broke) execBlock(stmt.elseBody, env)
                }
                is Stmt.FuncDef -> env.vars[stmt.name] = Value.FuncVal(
                    stmt.name, stmt.params, stmt.defaults, stmt.body, env, stmt.line,
                )
                is Stmt.Return -> throw ReturnSignal(
                    stmt.value?.let { eval(it, env) } ?: Value.None,
                )
                is Stmt.Break -> throw BreakSignal
                is Stmt.Continue -> throw ContinueSignal
                is Stmt.Pass -> Unit
                is Stmt.ErrorStmt -> throw CodeError(stmt.line, stmt.message)
            }
        }

        private fun assign(target: Expr, value: Value, env: Env, line: Int) {
            when (target) {
                is Expr.Name -> {
                    if (target.name in reserved) {
                        throw CodeError(line, "「${target.name}」是保留字，不能作变量名")
                    }
                    env.vars[target.name] = value
                }
                is Expr.Index -> {
                    val container = eval(target.target, env)
                    val key = eval(target.index, env)
                    when (container) {
                        is Value.ListVal -> {
                            val i = indexOf(key, container.items.size, line)
                            container.items[i] = value
                        }
                        is Value.DictVal -> {
                            val k = dictKey(key)
                            if (k !in container.entries) {
                                checkListSize(container.entries.size + 1L, line)
                            }
                            container.entries[k] = key to value
                        }
                        else -> throw CodeError(line, "${container.typeName()} 不能用下标赋值")
                    }
                }
                else -> throw CodeError(line, "赋值左边需要变量名或下标，如 x = 3、a[0] = 3")
            }
        }

        private fun iterableItems(value: Value, line: Int): List<Value> = when (value) {
            is Value.ListVal -> value.items.toList()
            is Value.Str -> {
                checkListSize(value.v.length.toLong(), line)
                value.v.map { Value.Str(it.toString()) }
            }
            is Value.DictVal -> value.entries.values.map { it.first }
            else -> throw CodeError(line, "${value.typeName()} 不能用 for 遍历（可用 range/列表/字符串/字典）")
        }

        private fun indexOf(key: Value, size: Int, line: Int): Int {
            if (key !is Value.Num) throw CodeError(line, "下标需要整数")
            var i = key.v.toInt()
            if (i < 0) i += size
            if (i !in 0 until size) throw CodeError(line, "下标 ${key.v.toInt()} 超出范围（共 $size 个元素）")
            return i
        }

        /* -------- expression evaluation -------- */

        private fun eval(expr: Expr, env: Env): Value {
            step(expr.line)
            return when (expr) {
                is Expr.NumLit -> Value.Num(expr.v)
                is Expr.StrLit -> Value.Str(expr.v)
                is Expr.BoolLit -> Value.Bool(expr.v)
                is Expr.NoneLit -> Value.None
                is Expr.Name -> env.lookup(expr.name)
                    ?: throw CodeError(expr.line, "变量「${expr.name}」还没有赋值")
                is Expr.ListLit -> Value.ListVal(
                    expr.items.map { eval(it, env) }.toMutableList(),
                )
                is Expr.DictLit -> {
                    val dict = Value.DictVal(linkedMapOf())
                    for ((k, v) in expr.pairs) {
                        val key = eval(k, env)
                        dict.entries[dictKey(key)] = key to eval(v, env)
                    }
                    dict
                }
                is Expr.Unary -> when (expr.op) {
                    "-" -> {
                        val v = eval(expr.inner, env)
                        if (v !is Value.Num) throw CodeError(expr.line, "负号只能用在数字前面")
                        Value.Num(-v.v)
                    }
                    "+" -> eval(expr.inner, env)
                    "not" -> Value.Bool(!eval(expr.inner, env).truthy())
                    else -> throw CodeError(expr.line, "不支持的一元运算符 ${expr.op}")
                }
                is Expr.Binary -> evalBinary(expr, env)
                is Expr.Index -> {
                    val container = eval(expr.target, env)
                    val key = eval(expr.index, env)
                    when (container) {
                        is Value.ListVal ->
                            container.items[indexOf(key, container.items.size, expr.line)]
                        is Value.Str -> {
                            val i = indexOf(key, container.v.length, expr.line)
                            Value.Str(container.v[i].toString())
                        }
                        is Value.DictVal -> container.entries[dictKey(key)]?.second
                            ?: throw CodeError(expr.line, "字典里没有键 ${key.repr()}")
                        else -> throw CodeError(
                            expr.line,
                            "${container.typeName()} 不能用下标取值",
                        )
                    }
                }
                is Expr.Slice -> {
                    val container = eval(expr.target, env)
                    val from = expr.from?.let { eval(it, env) }
                    val to = expr.to?.let { eval(it, env) }
                    slice(container, from, to, expr.line)
                }
                is Expr.Call -> evalCall(expr, env)
                is Expr.MethodCall -> evalMethod(expr, env)
                is Expr.FString -> Value.Str(
                    checkString(
                        expr.parts.joinToString("") { part ->
                            when (part) {
                                is String -> part
                                is Expr -> eval(part, env).display()
                                else -> ""
                            }
                        },
                        expr.line,
                    ),
                )
            }
        }

        private fun slice(container: Value, from: Value?, to: Value?, line: Int): Value {
            fun bound(v: Value?, size: Int, default: Int): Int {
                if (v == null) return default
                if (v !is Value.Num) throw CodeError(line, "切片下标需要整数")
                var i = v.v.toInt()
                if (i < 0) i += size
                return i.coerceIn(0, size)
            }
            return when (container) {
                is Value.ListVal -> {
                    val size = container.items.size
                    val a = bound(from, size, 0)
                    val b = bound(to, size, size)
                    Value.ListVal(
                        if (a >= b) mutableListOf()
                        else container.items.subList(a, b).toMutableList(),
                    )
                }
                is Value.Str -> {
                    val size = container.v.length
                    val a = bound(from, size, 0)
                    val b = bound(to, size, size)
                    Value.Str(if (a >= b) "" else container.v.substring(a, b))
                }
                else -> throw CodeError(line, "${container.typeName()} 不支持切片")
            }
        }

        private fun evalBinary(expr: Expr.Binary, env: Env): Value {
            when (expr.op) {
                "and" -> {
                    val left = eval(expr.left, env)
                    return if (!left.truthy()) left else eval(expr.right, env)
                }
                "or" -> {
                    val left = eval(expr.left, env)
                    return if (left.truthy()) left else eval(expr.right, env)
                }
            }
            val left = eval(expr.left, env)
            val right = eval(expr.right, env)
            return binaryOp(expr.op, left, right, expr.line)
        }

        private fun binaryOp(op: String, left: Value, right: Value, line: Int): Value {
            when (op) {
                "==" -> return Value.Bool(valuesEqual(left, right))
                "!=" -> return Value.Bool(!valuesEqual(left, right))
                "in", "not in" -> {
                    val found = when (right) {
                        is Value.ListVal -> right.items.any { valuesEqual(it, left) }
                        is Value.Str -> left is Value.Str && right.v.contains(left.v)
                        is Value.DictVal -> dictKey(left) in right.entries
                        else -> throw CodeError(line, "in 右边需要列表、字符串或字典")
                    }
                    return Value.Bool(if (op == "in") found else !found)
                }
                "<", "<=", ">", ">=" -> {
                    val cmp = when {
                        left is Value.Num && right is Value.Num -> left.v.compareTo(right.v)
                        left is Value.Str && right is Value.Str -> left.v.compareTo(right.v)
                        else -> throw CodeError(line, "只有同类数字或字符串之间可以做大小比较")
                    }
                    return Value.Bool(
                        when (op) {
                            "<" -> cmp < 0
                            "<=" -> cmp <= 0
                            ">" -> cmp > 0
                            else -> cmp >= 0
                        },
                    )
                }
                "+" -> {
                    if (left is Value.ListVal && right is Value.ListVal) {
                        checkListSize(left.items.size.toLong() + right.items.size, line)
                        return Value.ListVal((left.items + right.items).toMutableList())
                    }
                    if (left is Value.Num && right is Value.Num) {
                        return Value.Num(left.v + right.v)
                    }
                    // String concatenation with anything (legacy behaviour).
                    if (left is Value.Str && right is Value.Str &&
                        left.v.length.toLong() + right.v.length > MAX_STRING_CHARS
                    ) {
                        throw CodeError(line, "字符串太长（超过 $MAX_STRING_CHARS 个字符），已停止")
                    }
                    return Value.Str(checkString(left.display() + right.display(), line))
                }
                "*" -> {
                    if (left is Value.Str && right is Value.Num) {
                        return Value.Str(repeatString(left.v, right.v, line))
                    }
                    if (left is Value.Num && right is Value.Str) {
                        return Value.Str(repeatString(right.v, left.v, line))
                    }
                    if (left is Value.ListVal && right is Value.Num) {
                        val times = repeatCount(right.v, line)
                        checkListSize(left.items.size.toLong() * times, line)
                        if (left.items.isEmpty() || times == 0) {
                            return Value.ListVal(mutableListOf())
                        }
                        return Value.ListVal(
                            MutableList(left.items.size * times) {
                                left.items[it % left.items.size]
                            },
                        )
                    }
                }
            }
            if (left !is Value.Num || right !is Value.Num) {
                throw CodeError(line, "运算符 $op 两边都需要数字")
            }
            val a = left.v
            val b = right.v
            return Value.Num(
                when (op) {
                    "-" -> a - b
                    "*" -> a * b
                    "/" -> {
                        if (b == 0.0) throw CodeError(line, "除数不能为 0")
                        a / b
                    }
                    "//" -> {
                        if (b == 0.0) throw CodeError(line, "除数不能为 0")
                        floor(a / b)
                    }
                    "%" -> {
                        if (b == 0.0) throw CodeError(line, "取余的除数不能为 0")
                        ((a % b) + b) % b
                    }
                    "**" -> a.pow(b)
                    else -> throw CodeError(line, "不支持的运算符 $op")
                },
            )
        }

        private fun repeatCount(v: Double, line: Int): Int {
            if (!v.isFinite()) throw CodeError(line, "重复次数需要有限数字")
            return v.toInt().coerceAtLeast(0)
        }

        private fun repeatString(text: String, count: Double, line: Int): String {
            val times = repeatCount(count, line)
            if (text.length.toLong() * times > MAX_STRING_CHARS) {
                throw CodeError(line, "字符串太长（超过 $MAX_STRING_CHARS 个字符），已停止")
            }
            return text.repeat(times)
        }

        private fun valuesEqual(a: Value, b: Value, depth: Int = 0): Boolean = when {
            depth > MAX_DISPLAY_DEPTH -> a === b
            a is Value.Num && b is Value.Num -> a.v == b.v
            a is Value.Bool && b is Value.Num -> (if (a.v) 1.0 else 0.0) == b.v
            a is Value.Num && b is Value.Bool -> a.v == (if (b.v) 1.0 else 0.0)
            a is Value.ListVal && b is Value.ListVal ->
                a.items.size == b.items.size &&
                    a.items.zip(b.items).all { (x, y) -> valuesEqual(x, y, depth + 1) }
            a is Value.None && b is Value.None -> true
            else -> a.display() == b.display() && a.typeName() == b.typeName()
        }

        /* -------- calls -------- */

        private fun evalCall(expr: Expr.Call, env: Env): Value {
            val callee = expr.callee
            if (callee is Expr.Name) {
                val name = callee.name
                val userFunc = env.lookup(name)
                if (userFunc == null && name in builtins) {
                    val args = expr.args.map { eval(it, env) }
                    return callBuiltin(name, args, expr.line)
                }
                if (userFunc is Value.FuncVal) {
                    val args = expr.args.map { eval(it, env) }
                    return callFunction(userFunc, args, expr.line)
                }
                if (userFunc != null) {
                    throw CodeError(expr.line, "「$name」是 ${userFunc.typeName()}，不能当函数调用")
                }
                throw CodeError(
                    expr.line,
                    "函数「$name」还没有定义（可用 print/len/range/str/int/float/abs/min/max/sum 等内置函数）",
                )
            }
            val target = eval(callee, env)
            if (target is Value.FuncVal) {
                val args = expr.args.map { eval(it, env) }
                return callFunction(target, args, expr.line)
            }
            throw CodeError(expr.line, "${target.typeName()} 不能当函数调用")
        }

        private fun callFunction(func: Value.FuncVal, args: List<Value>, line: Int): Value {
            if (depth >= MAX_DEPTH) {
                throw CodeError(line, "递归太深（超过 $MAX_DEPTH 层），已停止")
            }
            val required = func.defaults.count { it == null }
            if (args.size < required || args.size > func.params.size) {
                throw CodeError(
                    line,
                    "函数 ${func.name} 需要 $required" +
                        (if (func.params.size != required) "~${func.params.size}" else "") +
                        " 个参数，实际传了 ${args.size} 个",
                )
            }
            val local = Env(func.closure)
            // Depth covers default-argument evaluation too: a default
            // that calls the function itself must hit the same cap.
            depth++
            try {
                func.params.forEachIndexed { i, param ->
                    local.vars[param] = args.getOrNull(i)
                        ?: func.defaults[i]?.let { eval(it, func.closure) }
                        ?: Value.None
                }
                execBlock(func.body, local)
            } catch (e: ReturnSignal) {
                return e.value
            } finally {
                depth--
            }
            return Value.None
        }

        private fun numArg(args: List<Value>, index: Int, line: Int, what: String): Double {
            val v = args.getOrNull(index)
                ?: throw CodeError(line, "$what 缺少参数")
            if (v !is Value.Num) throw CodeError(line, "$what 的参数需要数字")
            return v.v
        }

        private fun callBuiltin(name: String, args: List<Value>, line: Int): Value =
            when (name) {
                "print", "println" -> {
                    appendLine(args.joinToString(" ") { it.display() })
                    Value.None
                }
                "len" -> Value.Num(
                    when (val v = args.firstOrNull()) {
                        is Value.Str -> v.v.length.toDouble()
                        is Value.ListVal -> v.items.size.toDouble()
                        is Value.DictVal -> v.entries.size.toDouble()
                        else -> throw CodeError(line, "len 需要字符串、列表或字典")
                    },
                )
                "range" -> {
                    val nums = args.map {
                        if (it !is Value.Num) throw CodeError(line, "range 的参数需要整数")
                        it.v.toInt()
                    }
                    val (start, stop, stepBy) = when (nums.size) {
                        1 -> Triple(0, nums[0], 1)
                        2 -> Triple(nums[0], nums[1], 1)
                        3 -> Triple(nums[0], nums[1], nums[2])
                        else -> throw CodeError(line, "range 需要 1~3 个参数，如 range(5)、range(1, 10, 2)")
                    }
                    if (stepBy == 0) throw CodeError(line, "range 的步长不能为 0")
                    val items = mutableListOf<Value>()
                    var i = start
                    while (if (stepBy > 0) i < stop else i > stop) {
                        items.add(Value.Num(i.toDouble()))
                        if (items.size > 100_000) {
                            throw CodeError(line, "range 范围太大，已停止")
                        }
                        i += stepBy
                    }
                    Value.ListVal(items)
                }
                "str" -> Value.Str(args.firstOrNull()?.display() ?: "")
                "int" -> Value.Num(
                    when (val v = args.firstOrNull()) {
                        is Value.Num -> {
                            if (!v.v.isFinite()) {
                                throw CodeError(line, "int 不能转换无穷大或 nan")
                            }
                            v.v.toLong().toDouble()
                        }
                        is Value.Str -> v.v.trim().toDoubleOrNull()
                            ?.takeIf { it.isFinite() }?.toLong()?.toDouble()
                            ?: throw CodeError(line, "「${v.v}」不能转成整数")
                        is Value.Bool -> if (v.v) 1.0 else 0.0
                        else -> throw CodeError(line, "int 需要数字或数字字符串")
                    },
                )
                "float" -> Value.Num(
                    when (val v = args.firstOrNull()) {
                        is Value.Num -> {
                            if (!v.v.isFinite()) {
                                throw CodeError(line, "float 不能转换无穷大或 nan")
                            }
                            v.v
                        }
                        is Value.Str -> v.v.trim().toDoubleOrNull()
                            ?.takeIf { it.isFinite() }
                            ?: throw CodeError(line, "「${v.v}」不能转成小数")
                        else -> throw CodeError(line, "float 需要数字或数字字符串")
                    },
                )
                "bool" -> Value.Bool(args.firstOrNull()?.truthy() ?: false)
                "abs" -> Value.Num(abs(numArg(args, 0, line, "abs")))
                "sqrt" -> {
                    val v = numArg(args, 0, line, "sqrt")
                    if (v < 0) throw CodeError(line, "sqrt 不能对负数开方")
                    Value.Num(sqrt(v))
                }
                "round" -> {
                    val v = numArg(args, 0, line, "round")
                    if (!v.isFinite()) {
                        throw CodeError(line, "round 不能处理无穷大或 nan")
                    }
                    val digits = args.getOrNull(1)?.let {
                        if (it !is Value.Num || !it.v.isFinite()) {
                            throw CodeError(line, "round 的位数需要整数")
                        }
                        it.v.toInt().coerceIn(-15, 15)
                    } ?: 0
                    val factor = 10.0.pow(digits)
                    val scaled = v * factor
                    if (!scaled.isFinite() || abs(scaled) >= 9.0e18) {
                        Value.Num(v)
                    } else {
                        Value.Num(scaled.roundToLong() / factor)
                    }
                }
                "min", "max" -> {
                    val pool = if (args.size == 1 && args[0] is Value.ListVal) {
                        (args[0] as Value.ListVal).items
                    } else {
                        args
                    }
                    if (pool.isEmpty()) throw CodeError(line, "$name 需要至少一个参数")
                    val nums = pool.map {
                        if (it !is Value.Num) throw CodeError(line, "$name 的参数需要数字")
                        it.v
                    }
                    Value.Num(if (name == "min") nums.min() else nums.max())
                }
                "sum" -> {
                    val pool = args.firstOrNull() as? Value.ListVal
                        ?: throw CodeError(line, "sum 需要一个列表，如 sum([1, 2, 3])")
                    var total = args.getOrNull(1)?.let {
                        if (it !is Value.Num) throw CodeError(line, "sum 的起始值需要数字")
                        it.v
                    } ?: 0.0
                    for (item in pool.items) {
                        if (item !is Value.Num) throw CodeError(line, "sum 的列表里需要都是数字")
                        total += item.v
                    }
                    Value.Num(total)
                }
                "sorted" -> {
                    val pool = args.firstOrNull() as? Value.ListVal
                        ?: throw CodeError(line, "sorted 需要一个列表")
                    val sorted = pool.items.sortedWith { a, b ->
                        when {
                            a is Value.Num && b is Value.Num -> a.v.compareTo(b.v)
                            a is Value.Str && b is Value.Str -> a.v.compareTo(b.v)
                            else -> a.display().compareTo(b.display())
                        }
                    }
                    Value.ListVal(sorted.toMutableList())
                }
                "reversed" -> {
                    val pool = args.firstOrNull() as? Value.ListVal
                        ?: throw CodeError(line, "reversed 需要一个列表")
                    Value.ListVal(pool.items.reversed().toMutableList())
                }
                "type" -> Value.Str(args.firstOrNull()?.typeName() ?: "NoneType")
                else -> throw CodeError(line, "不支持的内置函数 $name")
            }

        private fun evalMethod(expr: Expr.MethodCall, env: Env): Value {
            val target = eval(expr.target, env)
            val args = expr.args.map { eval(it, env) }
            val method = expr.method
            fun strArg(index: Int): String {
                val v = args.getOrNull(index)
                    ?: throw CodeError(expr.line, "方法 $method 缺少参数")
                return v.display()
            }
            return when (target) {
                is Value.Str -> when (method) {
                    "upper" -> Value.Str(target.v.uppercase())
                    "lower" -> Value.Str(target.v.lowercase())
                    "title" -> Value.Str(
                        target.v.split(" ").joinToString(" ") { word ->
                            word.replaceFirstChar { it.uppercase() }
                        },
                    )
                    "strip" -> Value.Str(target.v.trim())
                    "lstrip" -> Value.Str(target.v.trimStart())
                    "rstrip" -> Value.Str(target.v.trimEnd())
                    "split" -> {
                        val sep = args.firstOrNull()?.display()
                        val parts = if (sep.isNullOrEmpty()) {
                            target.v.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                        } else {
                            target.v.split(sep)
                        }
                        checkListSize(parts.size.toLong(), expr.line)
                        Value.ListVal(parts.map { Value.Str(it) }.toMutableList())
                    }
                    "join" -> {
                        val pool = args.firstOrNull() as? Value.ListVal
                            ?: throw CodeError(expr.line, "join 需要一个列表，如 \",\".join([\"a\", \"b\"])")
                        val estimated = pool.items.sumOf {
                            if (it is Value.Str) it.v.length.toLong() else 64L
                        } + target.v.length.toLong() * pool.items.size
                        if (estimated > MAX_STRING_CHARS) {
                            throw CodeError(
                                expr.line,
                                "字符串太长（超过 $MAX_STRING_CHARS 个字符），已停止",
                            )
                        }
                        Value.Str(
                            checkString(
                                pool.items.joinToString(target.v) { it.display() },
                                expr.line,
                            ),
                        )
                    }
                    "replace" -> {
                        val from = strArg(0)
                        val to = strArg(1)
                        if (from.isNotEmpty() && to.length > from.length) {
                            var occurrences = 0L
                            var at = target.v.indexOf(from)
                            while (at >= 0) {
                                occurrences++
                                at = target.v.indexOf(from, at + from.length)
                            }
                            val estimated = target.v.length +
                                occurrences * (to.length - from.length)
                            if (estimated > MAX_STRING_CHARS) {
                                throw CodeError(
                                    expr.line,
                                    "字符串太长（超过 $MAX_STRING_CHARS 个字符），已停止",
                                )
                            }
                        }
                        Value.Str(checkString(target.v.replace(from, to), expr.line))
                    }
                    "startswith" -> Value.Bool(target.v.startsWith(strArg(0)))
                    "endswith" -> Value.Bool(target.v.endsWith(strArg(0)))
                    "find" -> Value.Num(target.v.indexOf(strArg(0)).toDouble())
                    "count" -> {
                        val needle = strArg(0)
                        Value.Num(
                            if (needle.isEmpty()) 0.0
                            else (target.v.split(needle).size - 1).coerceAtLeast(0).toDouble(),
                        )
                    }
                    else -> throw CodeError(
                        expr.line,
                        "字符串没有方法 $method（可用 upper/lower/strip/split/join/replace 等）",
                    )
                }
                is Value.ListVal -> when (method) {
                    "append" -> {
                        checkListSize(target.items.size + 1L, expr.line)
                        target.items.add(
                            args.firstOrNull()
                                ?: throw CodeError(expr.line, "append 需要一个参数"),
                        )
                        Value.None
                    }
                    "extend" -> {
                        val pool = args.firstOrNull() as? Value.ListVal
                            ?: throw CodeError(expr.line, "extend 需要一个列表")
                        checkListSize(
                            target.items.size.toLong() + pool.items.size, expr.line,
                        )
                        target.items.addAll(pool.items)
                        Value.None
                    }
                    "insert" -> {
                        checkListSize(target.items.size + 1L, expr.line)
                        val i = numArg(args, 0, expr.line, "insert").toInt()
                            .coerceIn(0, target.items.size)
                        target.items.add(
                            i,
                            args.getOrNull(1)
                                ?: throw CodeError(expr.line, "insert 需要插入的值"),
                        )
                        Value.None
                    }
                    "pop" -> {
                        if (target.items.isEmpty()) {
                            throw CodeError(expr.line, "空列表不能 pop")
                        }
                        val i = args.firstOrNull()?.let {
                            if (it !is Value.Num) throw CodeError(expr.line, "pop 的下标需要整数")
                            indexOf(it, target.items.size, expr.line)
                        } ?: target.items.lastIndex
                        target.items.removeAt(i)
                    }
                    "remove" -> {
                        val wanted = args.firstOrNull()
                            ?: throw CodeError(expr.line, "remove 需要一个参数")
                        val i = target.items.indexOfFirst { valuesEqual(it, wanted) }
                        if (i < 0) throw CodeError(expr.line, "列表里没有 ${wanted.repr()}")
                        target.items.removeAt(i)
                        Value.None
                    }
                    "index" -> {
                        val wanted = args.firstOrNull()
                            ?: throw CodeError(expr.line, "index 需要一个参数")
                        val i = target.items.indexOfFirst { valuesEqual(it, wanted) }
                        if (i < 0) throw CodeError(expr.line, "列表里没有 ${wanted.repr()}")
                        Value.Num(i.toDouble())
                    }
                    "count" -> {
                        val wanted = args.firstOrNull()
                            ?: throw CodeError(expr.line, "count 需要一个参数")
                        Value.Num(
                            target.items.count { valuesEqual(it, wanted) }.toDouble(),
                        )
                    }
                    "sort" -> {
                        target.items.sortWith { a, b ->
                            when {
                                a is Value.Num && b is Value.Num -> a.v.compareTo(b.v)
                                a is Value.Str && b is Value.Str -> a.v.compareTo(b.v)
                                else -> a.display().compareTo(b.display())
                            }
                        }
                        Value.None
                    }
                    "reverse" -> {
                        target.items.reverse()
                        Value.None
                    }
                    "copy" -> Value.ListVal(target.items.toMutableList())
                    else -> throw CodeError(
                        expr.line,
                        "列表没有方法 $method（可用 append/pop/insert/remove/index/count/sort）",
                    )
                }
                is Value.DictVal -> when (method) {
                    "keys" -> Value.ListVal(
                        target.entries.values.map { it.first }.toMutableList(),
                    )
                    "values" -> Value.ListVal(
                        target.entries.values.map { it.second }.toMutableList(),
                    )
                    "get" -> {
                        val key = args.firstOrNull()
                            ?: throw CodeError(expr.line, "get 需要一个键")
                        target.entries[dictKey(key)]?.second
                            ?: args.getOrNull(1) ?: Value.None
                    }
                    else -> throw CodeError(
                        expr.line,
                        "字典没有方法 $method（可用 keys/values/get）",
                    )
                }
                else -> throw CodeError(
                    expr.line,
                    "${target.typeName()} 没有方法 $method",
                )
            }
        }
    }

    private val builtins = setOf(
        "print", "println", "len", "range", "str", "int", "float", "bool",
        "abs", "sqrt", "round", "min", "max", "sum", "sorted", "reversed", "type",
    )

    private val reserved = setOf(
        "if", "elif", "else", "for", "while", "def", "return", "break",
        "continue", "pass", "and", "or", "not", "in", "True", "False", "None",
        "true", "false", "val", "var",
    )

    /* ---------------- logical lines (indentation) ---------------- */

    private data class LogicalLine(val indent: Int, val text: String, val lineNo: Int)

    private fun logicalLines(code: String): List<LogicalLine> {
        val out = mutableListOf<LogicalLine>()
        var pending: LogicalLine? = null
        code.lines().forEachIndexed { index, raw ->
            val stripped = stripComment(raw)
            val text = stripped.trim()
            if (text.isEmpty()) return@forEachIndexed
            val indent = stripped.takeWhile { it == ' ' || it == '\t' }
                .fold(0) { acc, ch -> acc + if (ch == '\t') 4 else 1 }
            val current = pending
            if (current != null) {
                // Continuation of an unclosed bracket / trailing backslash.
                val joined = current.text + " " + text
                pending = if (bracketDepth(joined) > 0 || joined.endsWith("\\")) {
                    current.copy(text = joined.removeSuffix("\\").trim())
                } else {
                    out.add(current.copy(text = joined))
                    null
                }
                return@forEachIndexed
            }
            val line = LogicalLine(indent, text.removeSuffix("\\").trim(), index + 1)
            if (bracketDepth(text) > 0 || text.endsWith("\\")) {
                pending = line
            } else {
                out.add(line)
            }
        }
        pending?.let { out.add(it) }
        return out
    }

    private fun bracketDepth(text: String): Int {
        var depth = 0
        var inString = false
        var quote = ' '
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (inString) {
                if (c == '\\') i++
                else if (c == quote) inString = false
            } else if (c == '"' || c == '\'') {
                inString = true
                quote = c
            } else if (c == '(' || c == '[' || c == '{') {
                depth++
            } else if (c == ')' || c == ']' || c == '}') {
                depth--
            }
            i++
        }
        return depth
    }

    /** Strip # and // comments that are not inside a string literal. */
    private fun stripComment(line: String): String {
        var inString = false
        var quote = ' '
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (inString) {
                if (c == '\\') i++
                else if (c == quote) inString = false
            } else if (c == '"' || c == '\'') {
                inString = true
                quote = c
            } else if (c == '#') {
                return line.substring(0, i)
            } else if (c == '/' && i + 1 < line.length && line[i + 1] == '/') {
                // Legacy // comment vs Python floor division: `7 // 2`
                // is an operator, `println(x) // 求和` is a comment.
                if (!isFloorDivision(line, i)) return line.substring(0, i)
                i++
            }
            i++
        }
        return line
    }

    /**
     * True when the `//` at [slash] is floor division rather than a
     * legacy comment: an operand precedes it and an operand follows
     * (number / bracket / quote / unary sign / single ASCII name not
     * followed by more words). CJK text after // is a comment.
     */
    private fun isFloorDivision(line: String, slash: Int): Boolean {
        var before = slash - 1
        while (before >= 0 && line[before].isWhitespace()) before--
        if (before < 0) return false
        val prev = line[before]
        if (!(prev.isLetterOrDigit() || prev == '_' || prev == ')' ||
                prev == ']' || prev == '"' || prev == '\'')
        ) return false
        var after = slash + 2
        while (after < line.length && line[after].isWhitespace()) after++
        if (after >= line.length) return false
        val next = line[after]
        if (next.isDigit() || next == '(' || next == '[' || next == '"' ||
            next == '\'' || next == '-' || next == '+'
        ) return true
        if (next in 'a'..'z' || next in 'A'..'Z' || next == '_') {
            var end = after
            while (end < line.length &&
                (line[end].isLetterOrDigit() || line[end] == '_')
            ) end++
            var rest = end
            while (rest < line.length && line[rest].isWhitespace()) rest++
            // `a // b + 1` / `a // b)` operator; `a // note words` comment.
            return rest >= line.length || line[rest] in "+-*/%()[],:{}<>=!."
        }
        return false
    }

    /* ---------------- block parser ---------------- */

    private class BlockParser(private val lines: List<LogicalLine>) {
        private var pos = 0

        /**
         * Top-level parse errors become error statements and parsing resumes
         * at the next top-level line, mirroring the old per-line behaviour:
         * one bad line never hides the output of the rest.
         */
        fun parseProgram(): List<Stmt> {
            val stmts = mutableListOf<Stmt>()
            while (pos < lines.size) {
                val startPos = pos
                val startIndent = lines[pos].indent
                try {
                    stmts.add(parseStatement(startIndent))
                } catch (e: CodeError) {
                    stmts.add(Stmt.ErrorStmt(e.line, e.message ?: "语法错误"))
                    if (pos == startPos) pos++
                    // Skip the remainder of the broken block.
                    while (pos < lines.size && lines[pos].indent > startIndent) pos++
                }
            }
            return stmts
        }

        private fun peek(): LogicalLine? = lines.getOrNull(pos)

        private fun parseBlock(minIndent: Int): List<Stmt> {
            val stmts = mutableListOf<Stmt>()
            while (true) {
                val line = peek() ?: break
                if (line.indent < minIndent) break
                stmts.add(parseStatement(line.indent))
            }
            return stmts
        }

        /** Body after a header ending in ':' — inline suite or indented block. */
        private fun parseSuite(header: LogicalLine, inline: String): List<Stmt> {
            if (inline.isNotBlank()) {
                return listOf(parseSimple(inline, header.lineNo))
            }
            val next = peek()
                ?: throw CodeError(header.lineNo, "冒号后面需要缩进的代码块")
            if (next.indent <= header.indent) {
                throw CodeError(
                    header.lineNo,
                    "冒号后面的代码块需要缩进（比这一行多缩进一级，通常 4 个空格）",
                )
            }
            return parseBlock(next.indent)
        }

        private fun splitHeader(text: String, lineNo: Int): Pair<String, String> {
            // Find the ':' that ends the header (outside brackets/strings).
            var depth = 0
            var inString = false
            var quote = ' '
            var i = 0
            while (i < text.length) {
                val c = text[i]
                if (inString) {
                    if (c == '\\') i++
                    else if (c == quote) inString = false
                } else if (c == '"' || c == '\'') {
                    inString = true
                    quote = c
                } else if (c == '(' || c == '[' || c == '{') {
                    depth++
                } else if (c == ')' || c == ']' || c == '}') {
                    depth--
                } else if (c == ':' && depth == 0) {
                    return text.substring(0, i).trim() to text.substring(i + 1).trim()
                }
                i++
            }
            throw CodeError(lineNo, "这一行末尾需要冒号，如 if x > 0: / for i in range(3):")
        }

        private fun parseStatement(indent: Int): Stmt {
            val line = lines[pos++]
            val text = line.text.removeSuffix(";").trim()
            val keyword = text.takeWhile { it.isLetter() || it == '_' }
            return when (keyword) {
                "if" -> parseIf(line, text)
                "for" -> {
                    val (head, inline) = splitHeader(text, line.lineNo)
                    val match = Regex("""for\s+([A-Za-z_][A-Za-z0-9_]*)\s+in\s+(.+)""")
                        .matchEntire(head)
                        ?: throw CodeError(line.lineNo, "for 写法：for 变量 in 列表或 range(…):")
                    val body = parseSuite(line, inline)
                    val elseBody = parseOptionalElse(indent)
                    Stmt.For(
                        line.lineNo, match.groupValues[1],
                        parseExpr(match.groupValues[2], line.lineNo), body, elseBody,
                    )
                }
                "while" -> {
                    val (head, inline) = splitHeader(text, line.lineNo)
                    val condition = head.removePrefix("while").trim()
                    if (condition.isEmpty()) throw CodeError(line.lineNo, "while 后面需要条件")
                    val body = parseSuite(line, inline)
                    val elseBody = parseOptionalElse(indent)
                    Stmt.While(line.lineNo, parseExpr(condition, line.lineNo), body, elseBody)
                }
                "def" -> {
                    val (head, inline) = splitHeader(text, line.lineNo)
                    val match = Regex("""def\s+([A-Za-z_][A-Za-z0-9_]*)\s*\((.*)\)""")
                        .matchEntire(head)
                        ?: throw CodeError(line.lineNo, "函数定义写法：def 名字(参数):")
                    val params = mutableListOf<String>()
                    val defaults = mutableListOf<Expr?>()
                    val paramText = match.groupValues[2].trim()
                    if (paramText.isNotEmpty()) {
                        for (part in splitTopLevel(paramText)) {
                            val pieces = part.split("=", limit = 2)
                            val name = pieces[0].trim()
                            if (!Regex("[A-Za-z_][A-Za-z0-9_]*").matches(name)) {
                                throw CodeError(line.lineNo, "参数名「$name」无效")
                            }
                            params.add(name)
                            defaults.add(
                                pieces.getOrNull(1)?.let { parseExpr(it.trim(), line.lineNo) },
                            )
                        }
                    }
                    Stmt.FuncDef(
                        line.lineNo, match.groupValues[1], params, defaults,
                        parseSuite(line, inline),
                    )
                }
                "elif", "else" -> throw CodeError(
                    line.lineNo,
                    "$keyword 需要和前面的 if 对齐（检查缩进）",
                )
                else -> parseSimple(text, line.lineNo)
            }
        }

        private fun parseIf(first: LogicalLine, firstText: String): Stmt {
            val branches = mutableListOf<Pair<Expr, List<Stmt>>>()
            var header = first
            var text = firstText
            while (true) {
                val (head, inline) = splitHeader(text, header.lineNo)
                val condition = head.removePrefix("if").removePrefix("elif").trim()
                if (condition.isEmpty()) {
                    throw CodeError(header.lineNo, "if 后面需要条件，如 if x > 0:")
                }
                branches.add(parseExpr(condition, header.lineNo) to parseSuite(header, inline))
                val next = peek() ?: break
                val nextKeyword = next.text.takeWhile { it.isLetter() || it == '_' }
                if (next.indent != first.indent) break
                if (nextKeyword == "elif") {
                    header = lines[pos++]
                    text = header.text.removeSuffix(";").trim()
                    continue
                }
                break
            }
            val elseBody = parseOptionalElse(first.indent)
            return Stmt.If(first.lineNo, branches, elseBody)
        }

        private fun parseOptionalElse(indent: Int): List<Stmt> {
            val next = peek() ?: return emptyList()
            if (next.indent != indent) return emptyList()
            // Word boundary: "elsex = 1" is an assignment, not an else.
            val keyword = next.text.takeWhile { it.isLetter() || it == '_' }
            if (keyword != "else") return emptyList()
            val header = lines[pos++]
            val (head, inline) = splitHeader(header.text.removeSuffix(";").trim(), header.lineNo)
            if (head != "else") throw CodeError(header.lineNo, "else 后面直接跟冒号")
            return parseSuite(header, inline)
        }

        private fun parseSimple(text: String, lineNo: Int): Stmt {
            val trimmed = text.trim().removeSuffix(";").trim()
            if (trimmed.isEmpty()) return Stmt.Pass(lineNo)
            when {
                trimmed == "pass" -> return Stmt.Pass(lineNo)
                trimmed == "break" -> return Stmt.Break(lineNo)
                trimmed == "continue" -> return Stmt.Continue(lineNo)
                trimmed == "return" -> return Stmt.Return(lineNo, null)
                trimmed.startsWith("return ") || trimmed.startsWith("return(") ->
                    return Stmt.Return(
                        lineNo,
                        parseExpr(trimmed.removePrefix("return").trim(), lineNo),
                    )
                trimmed.startsWith("import ") || trimmed.startsWith("from ") ->
                    throw CodeError(lineNo, "课堂代码不支持 import（内置函数已够用）")
            }
            // Legacy val/var declarations.
            val declaration = Regex("""^(?:val|var)\s+([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.+)$""")
                .matchEntire(trimmed)
            if (declaration != null) {
                return Stmt.Assign(
                    lineNo,
                    Expr.Name(lineNo, declaration.groupValues[1]),
                    parseExpr(declaration.groupValues[2], lineNo),
                )
            }
            // Augmented assignment: x += 1 / a[0] -= 1
            val aug = findTopLevelOperator(trimmed, listOf("+=", "-=", "*=", "/=", "%="))
            if (aug != null) {
                val (index, op) = aug
                return Stmt.AugAssign(
                    lineNo,
                    parseExpr(trimmed.substring(0, index).trim(), lineNo),
                    op.dropLast(1),
                    parseExpr(trimmed.substring(index + op.length).trim(), lineNo),
                )
            }
            // Plain assignment (single '=' at top level, not ==/<=/>=/!=).
            val assignAt = findAssignment(trimmed)
            if (assignAt >= 0) {
                val left = trimmed.substring(0, assignAt).trim()
                val right = trimmed.substring(assignAt + 1).trim()
                if (left.isEmpty() || right.isEmpty()) {
                    throw CodeError(lineNo, "赋值写法：变量 = 值")
                }
                return Stmt.Assign(lineNo, parseExpr(left, lineNo), parseExpr(right, lineNo))
            }
            val expr = parseExpr(trimmed, lineNo)
            // Bare expressions echo REPL-style (legacy), calls do not.
            return Stmt.ExprStmt(lineNo, expr, echo = expr !is Expr.Call)
        }

        private fun findTopLevelOperator(
            text: String,
            operators: List<String>,
        ): Pair<Int, String>? {
            var depth = 0
            var inString = false
            var quote = ' '
            var i = 0
            while (i < text.length) {
                val c = text[i]
                if (inString) {
                    if (c == '\\') i++
                    else if (c == quote) inString = false
                } else if (c == '"' || c == '\'') {
                    inString = true
                    quote = c
                } else if (c == '(' || c == '[' || c == '{') {
                    depth++
                } else if (c == ')' || c == ']' || c == '}') {
                    depth--
                } else if (depth == 0) {
                    for (op in operators) {
                        if (text.startsWith(op, i)) return i to op
                    }
                }
                i++
            }
            return null
        }

        private fun findAssignment(text: String): Int {
            var depth = 0
            var inString = false
            var quote = ' '
            var i = 0
            while (i < text.length) {
                val c = text[i]
                if (inString) {
                    if (c == '\\') i++
                    else if (c == quote) inString = false
                } else if (c == '"' || c == '\'') {
                    inString = true
                    quote = c
                } else if (c == '(' || c == '[' || c == '{') {
                    depth++
                } else if (c == ')' || c == ']' || c == '}') {
                    depth--
                } else if (c == '=' && depth == 0) {
                    val prev = text.getOrNull(i - 1)
                    val next = text.getOrNull(i + 1)
                    if (prev !in listOf('=', '!', '<', '>', '+', '-', '*', '/', '%') &&
                        next != '='
                    ) {
                        return i
                    }
                }
                i++
            }
            return -1
        }

        private fun splitTopLevel(text: String): List<String> {
            val parts = mutableListOf<String>()
            var depth = 0
            var inString = false
            var quote = ' '
            var start = 0
            var i = 0
            while (i < text.length) {
                val c = text[i]
                if (inString) {
                    if (c == '\\') i++
                    else if (c == quote) inString = false
                } else if (c == '"' || c == '\'') {
                    inString = true
                    quote = c
                } else if (c == '(' || c == '[' || c == '{') {
                    depth++
                } else if (c == ')' || c == ']' || c == '}') {
                    depth--
                } else if (c == ',' && depth == 0) {
                    parts.add(text.substring(start, i).trim())
                    start = i + 1
                }
                i++
            }
            parts.add(text.substring(start).trim())
            return parts.filter { it.isNotEmpty() }
        }

        private fun parseExpr(text: String, lineNo: Int): Expr =
            ExprParser(tokenize(text, lineNo), lineNo).parseAll()
    }

    /* ---------------- expression tokenizer / parser ---------------- */

    private sealed class Token {
        data class Number(val v: Double) : Token()
        data class Text(val v: String) : Token()
        data class FText(val raw: String) : Token()
        data class Ident(val name: String) : Token()
        data class Op(val symbol: String) : Token()
    }

    private fun tokenize(text: String, lineNo: Int): List<Token> {
        val tokens = mutableListOf<Token>()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c.isWhitespace() -> i++
                // f-string: f"..." / f'...'
                (c == 'f' || c == 'F') && i + 1 < text.length &&
                    (text[i + 1] == '"' || text[i + 1] == '\'') -> {
                    val quote = text[i + 1]
                    var j = i + 2
                    val sb = StringBuilder()
                    var closed = false
                    while (j < text.length) {
                        val ch = text[j]
                        if (ch == '\\' && j + 1 < text.length) {
                            sb.append(ch).append(text[j + 1])
                            j += 2
                        } else if (ch == quote) {
                            closed = true
                            j++
                            break
                        } else {
                            sb.append(ch)
                            j++
                        }
                    }
                    if (!closed) throw CodeError(lineNo, "字符串缺少结束引号")
                    tokens.add(Token.FText(sb.toString()))
                    i = j
                }
                c.isDigit() || (c == '.' && i + 1 < text.length && text[i + 1].isDigit()) -> {
                    val start = i
                    var dotSeen = false
                    while (i < text.length &&
                        (text[i].isDigit() || text[i] == '_' ||
                            (text[i] == '.' && !dotSeen &&
                                text.getOrNull(i + 1)?.isDigit() == true))
                    ) {
                        if (text[i] == '.') dotSeen = true
                        i++
                    }
                    // Scientific notation: 1e3 / 1.5e-2 (digits must follow).
                    if (i < text.length && (text[i] == 'e' || text[i] == 'E')) {
                        var j = i + 1
                        if (j < text.length && (text[j] == '+' || text[j] == '-')) j++
                        if (j < text.length && text[j].isDigit()) {
                            while (j < text.length &&
                                (text[j].isDigit() || text[j] == '_')
                            ) {
                                j++
                            }
                            i = j
                        }
                    }
                    val literal = text.substring(start, i).replace("_", "")
                    tokens.add(
                        Token.Number(
                            literal.toDoubleOrNull()
                                ?: throw CodeError(lineNo, "数字「$literal」无法解析"),
                        ),
                    )
                }
                c == '"' || c == '\'' -> {
                    val quote = c
                    i++
                    val sb = StringBuilder()
                    var closed = false
                    while (i < text.length) {
                        val ch = text[i]
                        if (ch == '\\' && i + 1 < text.length) {
                            sb.append(
                                when (text[i + 1]) {
                                    'n' -> '\n'
                                    't' -> '\t'
                                    '\\' -> '\\'
                                    '"' -> '"'
                                    '\'' -> '\''
                                    else -> text[i + 1]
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
                    if (!closed) throw CodeError(lineNo, "字符串缺少结束引号")
                    tokens.add(Token.Text(sb.toString()))
                }
                c.isLetter() || c == '_' -> {
                    val start = i
                    while (i < text.length && (text[i].isLetterOrDigit() || text[i] == '_')) i++
                    tokens.add(Token.Ident(text.substring(start, i)))
                }
                else -> {
                    val two = if (i + 1 < text.length) text.substring(i, i + 2) else ""
                    when {
                        two in setOf("==", "!=", "<=", ">=", "//", "**") -> {
                            tokens.add(Token.Op(two))
                            i += 2
                        }
                        c in "+-*/%()=<>[],:{}." -> {
                            tokens.add(Token.Op(c.toString()))
                            i++
                        }
                        else -> throw CodeError(
                            lineNo,
                            "不支持的符号「$c」（支持 Python 子集：变量、循环、函数、列表/字典与 print）",
                        )
                    }
                }
            }
        }
        return tokens
    }

    private class ExprParser(
        private val tokens: List<Token>,
        private val lineNo: Int,
    ) {
        private var pos = 0

        private fun peek(): Token? = tokens.getOrNull(pos)
        private fun next(): Token? = tokens.getOrNull(pos++)
        private fun peekOp(symbol: String): Boolean = (peek() as? Token.Op)?.symbol == symbol
        private fun peekIdent(name: String): Boolean = (peek() as? Token.Ident)?.name == name

        fun parseAll(): Expr {
            val expr = parseOr()
            if (pos < tokens.size) {
                throw CodeError(lineNo, "这一行有多余内容，暂不支持该语法")
            }
            return expr
        }

        private fun parseOr(): Expr {
            var left = parseAnd()
            while (peekIdent("or")) {
                next()
                left = Expr.Binary(lineNo, "or", left, parseAnd())
            }
            return left
        }

        private fun parseAnd(): Expr {
            var left = parseNot()
            while (peekIdent("and")) {
                next()
                left = Expr.Binary(lineNo, "and", left, parseNot())
            }
            return left
        }

        private fun parseNot(): Expr {
            if (peekIdent("not")) {
                // "x not in y" is handled at comparison level; a leading
                // not is logical negation.
                next()
                return Expr.Unary(lineNo, "not", parseNot())
            }
            return parseComparison()
        }

        private fun parseComparison(): Expr {
            var left = parseAdditive()
            while (true) {
                val op = when {
                    peekIdent("in") -> "in"
                    peekIdent("not") &&
                        (tokens.getOrNull(pos + 1) as? Token.Ident)?.name == "in" -> "not in"
                    else -> (peek() as? Token.Op)?.symbol
                        ?.takeIf { it in setOf("==", "!=", "<", "<=", ">", ">=") }
                } ?: break
                if (op == "not in") {
                    next()
                    next()
                } else {
                    next()
                }
                left = Expr.Binary(lineNo, op, left, parseAdditive())
            }
            return left
        }

        private fun parseAdditive(): Expr {
            var left = parseMultiplicative()
            while (peekOp("+") || peekOp("-")) {
                val op = (next() as Token.Op).symbol
                left = Expr.Binary(lineNo, op, left, parseMultiplicative())
            }
            return left
        }

        private fun parseMultiplicative(): Expr {
            var left = parseUnary()
            while (true) {
                val op = (peek() as? Token.Op)?.symbol
                if (op in setOf("*", "/", "//", "%")) {
                    next()
                    left = Expr.Binary(lineNo, op!!, left, parseUnary())
                } else {
                    return left
                }
            }
        }

        // Python precedence: ** binds tighter than unary minus on its
        // left (-2**2 = -(2**2) = -4) but the exponent may itself be
        // unary (2**-2), and ** is right-associative (2**3**2).
        private fun parsePower(): Expr {
            val base = parsePostfix()
            if (peekOp("**")) {
                next()
                return Expr.Binary(lineNo, "**", base, parseUnary())
            }
            return base
        }

        private fun parseUnary(): Expr = when {
            peekOp("-") -> {
                next()
                Expr.Unary(lineNo, "-", parseUnary())
            }
            peekOp("+") -> {
                next()
                Expr.Unary(lineNo, "+", parseUnary())
            }
            else -> parsePower()
        }

        private fun parsePostfix(): Expr {
            var expr = parsePrimary()
            while (true) {
                when {
                    peekOp("[") -> {
                        next()
                        val from = if (peekOp(":") || peekOp("]")) null else parseOr()
                        if (peekOp(":")) {
                            next()
                            val to = if (peekOp("]")) null else parseOr()
                            if (!peekOp("]")) throw CodeError(lineNo, "切片缺少右方括号 ]")
                            next()
                            expr = Expr.Slice(lineNo, expr, from, to)
                        } else {
                            if (from == null) throw CodeError(lineNo, "下标不能为空")
                            if (!peekOp("]")) throw CodeError(lineNo, "下标缺少右方括号 ]")
                            next()
                            expr = Expr.Index(lineNo, expr, from)
                        }
                    }
                    peekOp(".") -> {
                        next()
                        val method = (next() as? Token.Ident)?.name
                            ?: throw CodeError(lineNo, "点号后面需要方法名，如 .upper()")
                        if (!peekOp("(")) {
                            throw CodeError(lineNo, "方法 $method 后面需要括号，如 .$method()")
                        }
                        expr = Expr.MethodCall(lineNo, expr, method, parseArgs())
                    }
                    peekOp("(") -> expr = Expr.Call(lineNo, expr, parseArgs())
                    else -> return expr
                }
            }
        }

        private fun parseArgs(): List<Expr> {
            // Current token is '('.
            next()
            val args = mutableListOf<Expr>()
            if (!peekOp(")")) {
                args.add(parseOr())
                while (peekOp(",")) {
                    next()
                    if (peekOp(")")) break
                    args.add(parseOr())
                }
            }
            if (!peekOp(")")) throw CodeError(lineNo, "缺少右括号")
            next()
            return args
        }

        private fun parsePrimary(): Expr = when (val token = next()) {
            is Token.Number -> Expr.NumLit(lineNo, token.v)
            is Token.Text -> Expr.StrLit(lineNo, token.v)
            is Token.FText -> parseFString(token.raw)
            is Token.Ident -> when (token.name) {
                "True", "true" -> Expr.BoolLit(lineNo, true)
                "False", "false" -> Expr.BoolLit(lineNo, false)
                "None" -> Expr.NoneLit(lineNo)
                else -> Expr.Name(lineNo, token.name)
            }
            is Token.Op -> when (token.symbol) {
                "(" -> {
                    if (peekOp(")")) {
                        next()
                        Expr.ListLit(lineNo, emptyList())
                    } else {
                        val first = parseOr()
                        if (peekOp(",")) {
                            // Tuple literal behaves as a list here.
                            val items = mutableListOf(first)
                            while (peekOp(",")) {
                                next()
                                if (peekOp(")")) break
                                items.add(parseOr())
                            }
                            if (!peekOp(")")) throw CodeError(lineNo, "缺少右括号")
                            next()
                            Expr.ListLit(lineNo, items)
                        } else {
                            if (!peekOp(")")) throw CodeError(lineNo, "缺少右括号")
                            next()
                            first
                        }
                    }
                }
                "[" -> {
                    val items = mutableListOf<Expr>()
                    if (!peekOp("]")) {
                        items.add(parseOr())
                        while (peekOp(",")) {
                            next()
                            if (peekOp("]")) break
                            items.add(parseOr())
                        }
                    }
                    if (!peekOp("]")) throw CodeError(lineNo, "列表缺少右方括号 ]")
                    next()
                    Expr.ListLit(lineNo, items)
                }
                "{" -> {
                    val pairs = mutableListOf<Pair<Expr, Expr>>()
                    if (!peekOp("}")) {
                        while (true) {
                            val key = parseOr()
                            if (!peekOp(":")) {
                                throw CodeError(lineNo, "字典写法：{\"键\": 值}")
                            }
                            next()
                            pairs.add(key to parseOr())
                            if (peekOp(",")) {
                                next()
                                if (peekOp("}")) break
                                continue
                            }
                            break
                        }
                    }
                    if (!peekOp("}")) throw CodeError(lineNo, "字典缺少右花括号 }")
                    next()
                    Expr.DictLit(lineNo, pairs)
                }
                else -> throw CodeError(lineNo, "不支持的语法：${token.symbol}")
            }
            null -> throw CodeError(lineNo, "表达式不完整")
        }

        /** f"...{expr}..." with {{ }} escapes; format specs are ignored. */
        private fun parseFString(raw: String): Expr {
            val parts = mutableListOf<Any>()
            val literal = StringBuilder()
            var i = 0
            fun flush() {
                if (literal.isNotEmpty()) {
                    parts.add(unescape(literal.toString()))
                    literal.clear()
                }
            }
            while (i < raw.length) {
                val c = raw[i]
                when {
                    c == '{' && raw.getOrNull(i + 1) == '{' -> {
                        literal.append('{')
                        i += 2
                    }
                    c == '}' && raw.getOrNull(i + 1) == '}' -> {
                        literal.append('}')
                        i += 2
                    }
                    c == '{' -> {
                        var depth = 1
                        var j = i + 1
                        var inString = false
                        var quote = ' '
                        while (j < raw.length && depth > 0) {
                            val ch = raw[j]
                            if (inString) {
                                if (ch == '\\') j++
                                else if (ch == quote) inString = false
                            } else if (ch == '"' || ch == '\'') {
                                inString = true
                                quote = ch
                            } else if (ch == '{') {
                                depth++
                            } else if (ch == '}') {
                                depth--
                            }
                            j++
                        }
                        if (depth != 0) throw CodeError(lineNo, "f-string 里的 { 没有配对的 }")
                        var inner = raw.substring(i + 1, j - 1).trim()
                        // Drop a simple format spec like {x:.2f}.
                        val colon = inner.indexOf(':')
                        if (colon > 0 && !inner.contains('?')) {
                            val spec = inner.substring(colon + 1)
                            if (spec.matches(Regex("[0-9.]*[fde%]"))) {
                                inner = inner.substring(0, colon)
                            }
                        }
                        flush()
                        parts.add(ExprParser(tokenize(inner, lineNo), lineNo).parseAll())
                        i = j
                    }
                    else -> {
                        literal.append(c)
                        i++
                    }
                }
            }
            flush()
            return Expr.FString(lineNo, parts)
        }

        private fun unescape(text: String): String {
            if (!text.contains('\\')) return text
            val sb = StringBuilder()
            var i = 0
            while (i < text.length) {
                if (text[i] == '\\' && i + 1 < text.length) {
                    sb.append(
                        when (text[i + 1]) {
                            'n' -> '\n'
                            't' -> '\t'
                            '\\' -> '\\'
                            '"' -> '"'
                            '\'' -> '\''
                            else -> text[i + 1]
                        },
                    )
                    i += 2
                } else {
                    sb.append(text[i])
                    i++
                }
            }
            return sb.toString()
        }
    }
}
