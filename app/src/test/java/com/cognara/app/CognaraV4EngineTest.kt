package com.cognara.app

import com.cognara.app.agent.Generation
import com.cognara.app.agent.LocalCourse
import com.cognara.app.agent.SampleCourse
import com.cognara.app.data.CourseOutline
import com.cognara.app.data.OutlineItem
import com.cognara.app.data.Scene
import com.cognara.app.data.SceneType
import com.cognara.app.engine.ActionEngine
import com.cognara.app.engine.ClassroomAction
import com.cognara.app.engine.CodeRunner
import com.cognara.app.engine.ExprEngine
import com.cognara.app.engine.SimDsl
import com.cognara.app.engine.SimDslResult
import kotlin.math.PI
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** v0.4.0 B 分工：21 类动作、仿真 DSL、表达式引擎、Python 子集真运行。 */
@RunWith(RobolectricTestRunner::class)
class V4NewActionsTest {

    @Test
    fun kindsNow21() {
        assertEquals(21, ActionEngine.kinds.size)
        assertTrue(
            ActionEngine.kinds.containsAll(
                listOf("zoom", "annotate", "poll", "timer"),
            ),
        )
    }

    @Test
    fun parsesZoomVariants() {
        assertEquals(
            ClassroomAction.Zoom(0, 1.6f, 0.5f, 0.30f),
            ActionEngine.parseAction("zoom:0"),
        )
        val scaled = ActionEngine.parseAction("zoom:2@2") as ClassroomAction.Zoom
        assertEquals(2, scaled.bulletIndex)
        assertEquals(2f, scaled.scale, 0.001f)
        val point = ActionEngine.parseAction("zoom:0.5,0.4@9") as ClassroomAction.Zoom
        assertEquals(-1, point.bulletIndex)
        assertEquals(3f, point.scale, 0.001f) // clamped
        assertEquals(0.5f, point.xFraction, 0.001f)
        val byText = ActionEngine.parseAction("magnify：对称轴") as ClassroomAction.Zoom
        assertEquals("对称轴", byText.text)
        assertNull(ActionEngine.parseAction("zoom:-1"))
        assertNull(ActionEngine.parseAction("zoom:"))
    }

    @Test
    fun parsesAnnotateVariants() {
        assertEquals(
            ClassroomAction.Annotate(1, "注意符号", "wave"),
            ActionEngine.parseAction("annotate:1:注意符号"),
        )
        assertEquals(
            ClassroomAction.Annotate(0, "这一步对了", "check"),
            ActionEngine.parseAction("annotate:0:check:这一步对了"),
        )
        assertEquals(
            ClassroomAction.Annotate(-1, "圈出关键词", "wave"),
            ActionEngine.parseAction("handwrite:圈出关键词"),
        )
        assertEquals(
            ClassroomAction.Annotate(2, "", "wave"),
            ActionEngine.parseAction("annotate:2"),
        )
        assertNull(ActionEngine.parseAction("annotate:-2:批注"))
    }

    @Test
    fun parsesPollVariants() {
        assertEquals(
            ClassroomAction.Poll("变宽还是变窄？", listOf("变宽", "变窄", "不变")),
            ActionEngine.parseAction("poll:变宽还是变窄？|变宽|变窄|不变"),
        )
        assertEquals(
            ClassroomAction.Poll("同意吗？", listOf("同意", "不同意")),
            ActionEngine.parseAction("vote:同意吗？;同意;不同意"),
        )
        val bare = ActionEngine.parseAction("poll:你同意吗？") as ClassroomAction.Poll
        assertEquals(listOf("同意", "不同意", "再想想"), bare.options)
    }

    @Test
    fun parsesTimerVariants() {
        assertEquals(
            ClassroomAction.Timer(30, "思考时间"),
            ActionEngine.parseAction("timer:30"),
        )
        assertEquals(
            ClassroomAction.Timer(45, "先独立思考"),
            ActionEngine.parseAction("timer:45:先独立思考"),
        )
        assertEquals(
            ClassroomAction.Timer(600, "思考时间"),
            ActionEngine.parseAction("countdown:9999"),
        )
        val spoken = ActionEngine.parseAction("timer:思考30秒") as ClassroomAction.Timer
        assertEquals(30, spoken.seconds)
        assertNull(ActionEngine.parseAction("timer:一会儿"))
    }

    @Test
    fun oldActionsStillParse() {
        assertEquals(
            ClassroomAction.Speak("同学们好"),
            ActionEngine.parseAction("speak:同学们好"),
        )
        assertEquals(
            ClassroomAction.Highlight(0),
            ActionEngine.parseAction("highlight:0"),
        )
    }

    @Test
    fun localAndSampleCoursesUseNewActionsAndAllParse() {
        val local = LocalCourse.course("二次函数", "", LocalCourse.outline("二次函数", ""))
        val sample = SampleCourse.create()
        for (course in listOf(local, sample)) {
            course.scenes.forEach { scene ->
                scene.actions.forEach { line ->
                    assertNotNull("无法解析的动作：$line", ActionEngine.parseAction(line))
                }
            }
        }
        val all = (local.scenes + sample.scenes).flatMap { it.actions }
        assertTrue(all.any { it.startsWith("zoom:") })
        assertTrue(all.any { it.startsWith("annotate:") })
        assertTrue(all.any { it.startsWith("poll:") })
        assertTrue(all.any { it.startsWith("timer:") })
    }

    @Test
    fun generationPromptTeaches21ActionsDslAndPython() {
        val prompt = Generation.coursePrompt(
            "二次函数", "",
            CourseOutline(
                title = "二次函数", summary = "简介",
                items = listOf(OutlineItem(type = SceneType.SIM, title = "仿真", goal = "调参数")),
            ),
        )
        assertTrue(prompt.contains("21 类"))
        assertTrue(prompt.contains("zoom:"))
        assertTrue(prompt.contains("annotate:"))
        assertTrue(prompt.contains("poll:"))
        assertTrue(prompt.contains("timer:"))
        assertTrue(prompt.contains("simdsl"))
        assertTrue(prompt.contains("Python"))
    }
}

@RunWith(RobolectricTestRunner::class)
class ExprEngineTest {

    private fun eval(expr: String, vars: Map<String, Double> = emptyMap()): Double =
        ExprEngine.evaluate(expr, vars) ?: error("无法解析：$expr")

    @Test
    fun arithmeticAndPrecedence() {
        assertEquals(7.0, eval("1+2*3"), 1e-9)
        assertEquals(9.0, eval("(1+2)*3"), 1e-9)
        assertEquals(8.0, eval("2^3"), 1e-9)
        assertEquals(512.0, eval("2^3^2"), 1e-9) // right associative
        assertEquals(1.0, eval("10%3"), 1e-9)
        assertEquals(-4.0, eval("-2^2"), 1e-9)
        assertEquals(6.0, eval("2x", mapOf("x" to 3.0)), 1e-9) // implicit mul
        assertEquals(10.0, eval("2(x+2)", mapOf("x" to 3.0)), 1e-9)
    }

    @Test
    fun functionsConstantsAndComparison() {
        assertEquals(0.0, eval("sin(0)"), 1e-9)
        assertEquals(1.0, eval("cos(0)"), 1e-9)
        assertEquals(3.0, eval("sqrt(9)"), 1e-9)
        assertEquals(2.0, eval("log(100)"), 1e-9)
        assertEquals(1.0, eval("abs(-1)"), 1e-9)
        assertEquals(PI, eval("pi"), 1e-9)
        assertEquals(1.0, eval("a*x^2+b", mapOf("a" to 2.0, "x" to 3.0, "b" to -17.0)), 1e-9)
        assertEquals(1.0, eval("x>2 && x<5", mapOf("x" to 3.0)), 1e-9)
        assertEquals(0.0, eval("x==2", mapOf("x" to 3.0)), 1e-9)
    }

    @Test
    fun invalidAndUnsafeExpressionsRejected() {
        assertNull(ExprEngine.compile(""))
        assertNull(ExprEngine.compile("1+"))
        assertNull(ExprEngine.compile("foo(1)"))
        assertNull(ExprEngine.compile("x; y"))
        assertNull(ExprEngine.compile("sin(1,2)"))
        assertTrue(eval("1/0").isNaN())
        assertTrue(eval("sqrt(-1)").isNaN())
        assertTrue(eval("unknown_var+1").isNaN())
    }

    @Test
    fun compiledReuseAndVariables() {
        val compiled = ExprEngine.compile("a*x^2+b*x+c")!!
        assertEquals(setOf("a", "x", "b", "c"), compiled.variables)
        assertEquals(
            6.0,
            compiled.eval(mapOf("a" to 1.0, "x" to 2.0, "b" to 0.0, "c" to 2.0)),
            1e-9,
        )
    }
}

@RunWith(RobolectricTestRunner::class)
class SimDslTest {

    private val json = """
        {"title":"正弦波","note":"拖动振幅","xRange":[-3.2,3.2],"yRange":[-2,2],
         "vars":[{"name":"A","label":"振幅 A","min":0,"max":2,"value":1},
                 {"name":"k","label":"频率 k","min":0.5,"max":3,"value":1}],
         "curves":[{"label":"y = A·sin(kx)","expr":"A*sin(k*x)"},{"label":"y = x/2","expr":"x/2"}],
         "particles":{"count":50,"x":"-3+6*t","y":"A*cos(k*x)"},
         "points":[{"label":"原点","x":"0","y":"0"}]}
    """.trimIndent()

    @Test
    fun parsesFullDsl() {
        val result = SimDsl.parse(json)
        assertTrue(result is SimDslResult.Ready)
        val spec = (result as SimDslResult.Ready).spec
        assertEquals("正弦波", spec.title)
        assertEquals(2, spec.variables.size)
        assertEquals(2, spec.curves.size)
        assertEquals(50, spec.particles?.count)
        assertEquals(1, spec.points.size)
        assertEquals(-3.2, spec.xMin, 1e-9)
        assertEquals(mapOf("A" to 1.0, "k" to 1.0), spec.initialValues())
    }

    @Test
    fun sceneEmbeddingRoundTrip() {
        val scene = Scene(
            type = SceneType.SIM,
            title = "仿真",
            body = SimDsl.embed("先预测，再验证。", json),
            simKind = SimDsl.KIND,
        )
        assertTrue(SimDsl.isDslScene(scene))
        assertTrue(SimDsl.parseScene(scene) is SimDslResult.Ready)
        assertEquals("先预测，再验证。", SimDsl.stripFromBody(scene.body))
        // Even if simKind was normalised away, the body marker still works.
        val normalised = scene.copy(simKind = "function")
        assertTrue(SimDsl.parseScene(normalised) is SimDslResult.Ready)
    }

    @Test
    fun brokenDslReportsReasonForFallback() {
        val badJson = Scene(
            type = SceneType.SIM, body = SimDsl.embed("说明", "{不是JSON"),
            simKind = "dsl",
        )
        val broken = SimDsl.parseScene(badJson)
        assertTrue(broken is SimDslResult.Broken)
        assertTrue((broken as SimDslResult.Broken).reason.isNotBlank())

        val undeclared = SimDsl.parse(
            """{"curves":[{"expr":"a*x"}],"vars":[]}""",
        )
        assertTrue(undeclared is SimDslResult.Broken)

        val empty = SimDsl.parse("""{"title":"空"}""")
        assertTrue(empty is SimDslResult.Broken)

        val reserved = SimDsl.parse(
            """{"vars":[{"name":"x","min":0,"max":1,"value":0}],"curves":[{"expr":"x"}]}""",
        )
        assertTrue(reserved is SimDslResult.Broken)
    }

    @Test
    fun absentForTemplateScenesAndQuadraticDemoWorks() {
        val template = Scene(type = SceneType.SIM, body = "说明", simKind = "wave")
        assertTrue(SimDsl.parseScene(template) is SimDslResult.Absent)
        val demo = SimDsl.parse(SimDsl.quadraticJson())
        assertTrue(demo is SimDslResult.Ready)
        val spec = (demo as SimDslResult.Ready).spec
        assertEquals(listOf("a", "b", "c"), spec.variables.map { it.name })
    }

    @Test
    fun sampleSimSceneIsDslReady() {
        val sim = SampleCourse.create().scenes.first {
            it.type == SceneType.SIM && it.title.contains("a、b、c")
        }
        assertTrue(SimDsl.parseScene(sim) is SimDslResult.Ready)
    }
}

@RunWith(RobolectricTestRunner::class)
class PythonSubsetTest {

    @Test
    fun ifElifElse() {
        val code = """
            score = 85
            if score >= 90:
                print("优秀")
            elif score >= 60:
                print("及格")
            else:
                print("不及格")
        """.trimIndent()
        assertEquals("及格", CodeRunner.run(code))
    }

    @Test
    fun forRangeAndListTraversal() {
        val code = """
            total = 0
            for i in range(1, 5):
                total += i
            print(total)
            for name in ["小满", "阿澈"]:
                print(name)
        """.trimIndent()
        assertEquals("10\n小满\n阿澈", CodeRunner.run(code))
    }

    @Test
    fun whileWithBreakContinue() {
        val code = """
            i = 0
            out = []
            while True:
                i += 1
                if i == 3:
                    continue
                if i > 5:
                    break
                out.append(i)
            print(out)
        """.trimIndent()
        assertEquals("[1, 2, 4, 5]", CodeRunner.run(code))
    }

    @Test
    fun functionReturnAndRecursion() {
        val code = """
            def fib(n):
                if n < 2:
                    return n
                return fib(n - 1) + fib(n - 2)
            print(fib(10))
            def greet(name="同学"):
                return "你好，" + name
            print(greet())
            print(greet("小满"))
        """.trimIndent()
        assertEquals("55\n你好，同学\n你好，小满", CodeRunner.run(code))
    }

    @Test
    fun listAndDictLiteralsIndexing() {
        val code = """
            a = [3, 1, 2]
            a.append(4)
            a[0] = 9
            print(a)
            print(a[-1], a[1:3], len(a), sum(a))
            d = {"name": "二次函数", "level": 2}
            d["level"] = 3
            print(d["name"], d["level"], d.get("missing", "无"))
            print(sorted([3, 1, 2]))
        """.trimIndent()
        assertEquals(
            "[9, 1, 2, 4]\n4 [1, 2] 4 16\n二次函数 3 无\n[1, 2, 3]",
            CodeRunner.run(code),
        )
    }

    @Test
    fun builtinsAndStringMethodsAndFString() {
        val code = """
            s = "  Hello Cognara  "
            print(s.strip().upper())
            print("a,b,c".split(","))
            print("-".join(["x", "y"]))
            x = 3.7
            print(int(x), float("2.5"), str(42), abs(-5), min(3, 1), max([3, 1]))
            name = "小满"
            print(f"{name}的得分是{90 + 5}")
            print("COGNARA".lower(), len("课堂"))
        """.trimIndent()
        assertEquals(
            "HELLO COGNARA\n['a', 'b', 'c']\nx-y\n3 2.5 42 5 1 3\n小满的得分是95\ncognara 2",
            CodeRunner.run(code),
        )
    }

    @Test
    fun printMultipleArgsAndOperators() {
        assertEquals("1 2 三", CodeRunner.run("print(1, 2, \"三\")"))
        assertEquals("3 1 8", CodeRunner.run("print(7 // 2, 7 % 3, 2 ** 3)"))
        assertEquals("true", CodeRunner.run("print(3 in [1, 2, 3])"))
        assertEquals("true", CodeRunner.run("print(not False and True)"))
    }

    @Test
    fun errorsCarryLineNumbersAndContinue() {
        val out = CodeRunner.run("print(1)\nprint(1 / 0)\nprint(42)")
        assertTrue(out.contains("1"))
        assertTrue(out.contains("第 2 行出错"))
        assertTrue(out.contains("除数不能为 0"))
        assertTrue(out.contains("42"))

        val indent = CodeRunner.run("if True:\nprint(1)")
        assertTrue(indent.contains("出错"))
        assertTrue(indent.contains("缩进"))

        val undefined = CodeRunner.run("print(nope)")
        assertTrue(undefined.contains("第 1 行出错"))
        assertTrue(undefined.contains("还没有赋值"))
    }

    @Test
    fun infiniteLoopHitsStepLimit() {
        val out = CodeRunner.run("while True:\n    pass")
        assertTrue(out.contains("步数超过上限"))
    }

    @Test
    fun legacyKotlinFlavouredLinesStillRun() {
        val code = "val x = 3\nvar y = 4\nprintln(x + y) // 求和\n2 + 3"
        assertEquals("7\n5", CodeRunner.run(code))
        assertTrue(CodeRunner.run("").contains("没有输出"))
    }

    @Test
    fun sampleCodeSceneRuns() {
        val scene = SampleCourse.create().scenes.first { it.type == SceneType.CODE }
        val out = CodeRunner.run(scene.code)
        assertTrue(out.contains("[2, -1]"))
        assertTrue(!out.contains("出错"))
    }

    @Test
    fun nestedLoopsAndAugmentedAssign() {
        val code = """
            grid = []
            for i in range(3):
                row = []
                for j in range(3):
                    row.append(i * 3 + j)
                grid.append(row)
            print(grid[1][2])
            s = "ab"
            s *= 3
            print(s, abs(-2.5))
        """.trimIndent()
        val out = CodeRunner.run(code)
        assertTrue(out.startsWith("5"))
        assertTrue(out.contains("ababab"))
        assertTrue(abs(2.5 - 2.5) < 1e-9)
    }
}
