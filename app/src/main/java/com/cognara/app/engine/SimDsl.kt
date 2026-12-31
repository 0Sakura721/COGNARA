package com.cognara.app.engine

import com.cognara.app.data.Scene
import org.json.JSONArray
import org.json.JSONObject

/**
 * Parameterised simulation DSL: the model (or a local template) describes a
 * simulation as JSON instead of picking one of the fixed templates.
 *
 * Storage without a schema change: [Scene.simKind] is "dsl" and the JSON
 * rides in [Scene.body] inside a fenced block, after the human-readable
 * explanation:
 *
 *     拖动滑杆观察抛物线。
 *     ```simdsl
 *     {"title":"二次函数","xRange":[-5,5],"yRange":[-6,10],
 *      "vars":[{"name":"a","label":"系数 a","min":-3,"max":3,"value":1}],
 *      "curves":[{"label":"y = a·x²","expr":"a*x^2"}],
 *      "particles":{"count":80,"x":"-5+10*t","y":"sin(2*pi*t+a)"},
 *      "points":[{"label":"顶点","x":"0","y":"0"}],
 *      "note":"先预测，再拖动验证。"}
 *     ```
 *
 * The body marker is the source of truth on purpose: older builds (and the
 * current SimKinds.normalize, which maps unknown kinds to "function") still
 * keep the JSON in body, so the renderer can detect and run it either way.
 * A bare JSON object as the whole body is also accepted.
 *
 * Expressions go through [ExprEngine] only. Curve expressions may use `x`
 * plus every declared variable; particle expressions may use `i` (index),
 * `n` (count), `t` (i/(n-1), 0..1) plus the variables, and the particle
 * y expression may also use `x` (that particle's computed x coordinate);
 * point expressions
 * use the variables only.
 */
data class SimVariable(
    val name: String,
    val label: String,
    val min: Double,
    val max: Double,
    val value: Double,
)

data class SimCurve(val label: String, val expr: String)

data class SimPoint(val label: String, val xExpr: String, val yExpr: String)

data class SimParticles(val count: Int, val xExpr: String, val yExpr: String)

data class SimDslSpec(
    val title: String,
    val note: String,
    val xMin: Double,
    val xMax: Double,
    val yMin: Double,
    val yMax: Double,
    val variables: List<SimVariable>,
    val curves: List<SimCurve>,
    val points: List<SimPoint> = emptyList(),
    val particles: SimParticles? = null,
) {
    fun initialValues(): Map<String, Double> = variables.associate { it.name to it.value }
}

/** Outcome of looking for a DSL simulation in a scene. */
sealed class SimDslResult {
    data class Ready(val spec: SimDslSpec) : SimDslResult()

    /** DSL was attempted (simKind dsl or a simdsl block) but is unusable. */
    data class Broken(val reason: String) : SimDslResult()

    /** No DSL in this scene; use the fixed template for its simKind. */
    data object Absent : SimDslResult()
}

object SimDsl {

    const val FENCE = "```simdsl"
    const val KIND = "dsl"

    private val reservedNames = setOf("x", "i", "n", "t", "pi", "e", "tau")
    private val namePattern = Regex("[A-Za-z_][A-Za-z0-9_]*")

    /** True when the scene claims to carry a DSL simulation. */
    fun isDslScene(scene: Scene): Boolean =
        scene.simKind.trim().equals(KIND, ignoreCase = true) ||
            scene.body.contains(FENCE)

    /** The JSON payload inside the fenced block (or a bare JSON body). */
    fun extractJson(body: String): String? {
        val fenceStart = body.indexOf(FENCE)
        if (fenceStart >= 0) {
            val contentStart = body.indexOf('\n', fenceStart)
            if (contentStart < 0) return null
            val fenceEnd = body.indexOf("```", contentStart)
            val raw = if (fenceEnd >= 0) {
                body.substring(contentStart + 1, fenceEnd)
            } else {
                body.substring(contentStart + 1)
            }
            return raw.trim().ifBlank { null }
        }
        val trimmed = body.trim()
        return if (trimmed.startsWith("{") && trimmed.endsWith("}")) trimmed else null
    }

    /** Body text with the DSL block removed, for display above the sim. */
    fun stripFromBody(body: String): String {
        val fenceStart = body.indexOf(FENCE)
        if (fenceStart < 0) {
            return if (extractJson(body) != null) "" else body
        }
        val fenceEnd = body.indexOf("```", fenceStart + FENCE.length)
        val tail = if (fenceEnd >= 0) body.substring(fenceEnd + 3) else ""
        return (body.substring(0, fenceStart) + tail).trim()
    }

    /** Wrap [json] for storage in a scene body after [explanation]. */
    fun embed(explanation: String, json: String): String =
        explanation.trim() + "\n" + FENCE + "\n" + json.trim() + "\n```"

    fun parseScene(scene: Scene): SimDslResult {
        if (!isDslScene(scene)) return SimDslResult.Absent
        val json = extractJson(scene.body)
            ?: return SimDslResult.Broken("场景标记为 DSL 仿真，但正文里没有找到 simdsl JSON")
        return parse(json)
    }

    /**
     * Parse and validate DSL JSON. Tolerant about spellings (range as
     * [min,max] or xMin/xMax, value/default, expr/formula/y), strict about
     * safety: every expression must compile in [ExprEngine] and may only
     * reference declared variables (plus x / i / n / t where allowed).
     */
    fun parse(json: String): SimDslResult {
        val root = try {
            JSONObject(json)
        } catch (e: Exception) {
            return SimDslResult.Broken("仿真 JSON 无法解析：${e.message ?: "格式错误"}")
        }
        return try {
            SimDslResult.Ready(buildSpec(root))
        } catch (e: DslError) {
            SimDslResult.Broken(e.message ?: "仿真 DSL 无效")
        }
    }

    private class DslError(message: String) : Exception(message)

    private fun buildSpec(root: JSONObject): SimDslSpec {
        val (xMin, xMax) = rangeOf(root, "xRange", "xMin", "xMax", -5.0, 5.0)
        val (yMin, yMax) = rangeOf(root, "yRange", "yMin", "yMax", -5.0, 5.0)
        if (xMax <= xMin || yMax <= yMin) throw DslError("坐标轴范围无效（最大值必须大于最小值）")

        val variables = mutableListOf<SimVariable>()
        val varsArray = root.optJSONArray("vars") ?: root.optJSONArray("variables")
        if (varsArray != null) {
            for (i in 0 until minOf(varsArray.length(), 6)) {
                val obj = varsArray.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                if (!namePattern.matches(name)) throw DslError("变量名「$name」无效")
                // Reserved names match case-insensitively: E / PI / Tau / X
                // would otherwise shadow (or be shadowed by) the constants
                // and axis variables the expressions already use.
                if (name.lowercase() in reservedNames) {
                    throw DslError("变量名「$name」是保留名，请换一个")
                }
                if (variables.any { it.name.equals(name, ignoreCase = true) }) {
                    throw DslError("变量「$name」重复声明")
                }
                var min = obj.optDouble("min", 0.0)
                var max = obj.optDouble("max", 1.0)
                if (!min.isFinite() || !max.isFinite() || max <= min) {
                    min = 0.0
                    max = 1.0
                }
                val cappedVar = capRange(min, max)
                min = cappedVar.first
                max = cappedVar.second
                val value = obj.optDouble("value", obj.optDouble("default", (min + max) / 2))
                    .takeIf { it.isFinite() }?.coerceIn(min, max) ?: (min + max) / 2
                variables.add(
                    SimVariable(
                        name = name,
                        label = obj.optString("label").ifBlank { name },
                        min = min,
                        max = max,
                        value = value,
                    ),
                )
            }
        }
        val declared = variables.map { it.name }.toSet()

        fun checkExpr(expr: String, allowed: Set<String>, what: String) {
            val compiled = ExprEngine.compile(expr)
                ?: throw DslError("$what 的表达式「$expr」无法解析")
            val unknown = compiled.variables - allowed
            if (unknown.isNotEmpty()) {
                throw DslError("$what 用了未声明的变量：${unknown.joinToString("、")}")
            }
        }

        val curves = mutableListOf<SimCurve>()
        val curvesArray = root.optJSONArray("curves")
        if (curvesArray != null) {
            for (i in 0 until minOf(curvesArray.length(), 4)) {
                val item = curvesArray.opt(i)
                val (label, expr) = when (item) {
                    is JSONObject -> item.optString("label") to
                        item.optString("expr").ifBlank { item.optString("formula") }
                            .ifBlank { item.optString("y") }
                    is String -> "" to item
                    else -> "" to ""
                }
                if (expr.isBlank()) continue
                checkExpr(expr, declared + "x", "曲线")
                curves.add(SimCurve(label.ifBlank { "y = $expr" }, expr))
            }
        }

        val points = mutableListOf<SimPoint>()
        val pointsArray = root.optJSONArray("points")
        if (pointsArray != null) {
            for (i in 0 until minOf(pointsArray.length(), 6)) {
                val obj = pointsArray.optJSONObject(i) ?: continue
                val xExpr = obj.optString("x").ifBlank { "0" }
                val yExpr = obj.optString("y").ifBlank { "0" }
                checkExpr(xExpr, declared, "标记点")
                checkExpr(yExpr, declared, "标记点")
                points.add(SimPoint(obj.optString("label"), xExpr, yExpr))
            }
        }

        var particles: SimParticles? = null
        val particlesObj = root.optJSONObject("particles")
        if (particlesObj != null) {
            val xExpr = particlesObj.optString("x")
            val yExpr = particlesObj.optString("y")
            if (xExpr.isNotBlank() && yExpr.isNotBlank()) {
                checkExpr(xExpr, declared + setOf("i", "n", "t"), "粒子")
                // y may reference x: the particle's own computed
                // x coordinate (particles riding on a curve).
                checkExpr(yExpr, declared + setOf("i", "n", "t", "x"), "粒子")
                particles = SimParticles(
                    count = particlesObj.optInt("count", 60).coerceIn(1, 400),
                    xExpr = xExpr,
                    yExpr = yExpr,
                )
            }
        }

        if (curves.isEmpty() && particles == null && points.isEmpty()) {
            throw DslError("仿真里没有曲线、粒子或标记点，无法绘制")
        }

        return SimDslSpec(
            title = root.optString("title").ifBlank { "参数仿真" },
            note = root.optString("note").ifBlank { root.optString("description") },
            xMin = xMin, xMax = xMax, yMin = yMin, yMax = yMax,
            variables = variables,
            curves = curves,
            points = points,
            particles = particles,
        )
    }

    private fun rangeOf(
        root: JSONObject,
        arrayKey: String,
        minKey: String,
        maxKey: String,
        defaultMin: Double,
        defaultMax: Double,
    ): Pair<Double, Double> {
        val array: JSONArray? = root.optJSONArray(arrayKey)
        if (array != null && array.length() >= 2) {
            val min = array.optDouble(0, defaultMin)
            val max = array.optDouble(1, defaultMax)
            if (min.isFinite() && max.isFinite()) return capRange(min, max)
        }
        val min = root.optDouble(minKey, defaultMin)
        val max = root.optDouble(maxKey, defaultMax)
        return capRange(
            if (min.isFinite()) min else defaultMin,
            if (max.isFinite()) max else defaultMax,
        )
    }

    /**
     * Keep ranges drawable: magnitude capped at 1e6 (a 1e308 span makes
     * every pixel step overflow) and span at least 1e-9 (a microscopic
     * span collapses the axis / slider to a single value).
     */
    private fun capRange(min: Double, max: Double): Pair<Double, Double> {
        var lo = min.coerceIn(-1e6, 1e6)
        var hi = max.coerceIn(-1e6, 1e6)
        if (hi < lo) return lo to hi // inverted range: caller rejects it
        if (hi - lo < 1e-9) {
            val mid = (lo + hi) / 2
            lo = (mid - 5e-10).coerceAtLeast(-1e6)
            hi = lo + 1e-9
            if (hi > 1e6) {
                hi = 1e6
                lo = hi - 1e-9
            }
        }
        return lo to hi
    }

    /** Built-in quadratic DSL used by local templates and as a demo. */
    fun quadraticJson(): String = """
        {"title":"二次函数 y = a·x² + b·x + c","note":"先预测：a 变大时开口变宽还是变窄？再拖动滑杆验证。",
        "xRange":[-5,5],"yRange":[-6,10],
        "vars":[{"name":"a","label":"a 开口","min":-3,"max":3,"value":1},
                {"name":"b","label":"b 位置","min":-5,"max":5,"value":0},
                {"name":"c","label":"c 截距","min":-5,"max":5,"value":0}],
        "curves":[{"label":"y = a·x² + b·x + c","expr":"a*x^2+b*x+c"}],
        "points":[{"label":"顶点","x":"-b/(2*a)","y":"a*(-b/(2*a))^2+b*(-b/(2*a))+c"}]}
    """.trimIndent().replace("\n", "")
}
