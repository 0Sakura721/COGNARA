package com.cognara.app

import com.cognara.app.agent.WorkbenchCommands
import com.cognara.app.agent.WorkbenchEditKind
import com.cognara.app.data.CourseJson
import com.cognara.app.engine.CodeRunner
import com.cognara.app.engine.ExprEngine
import com.cognara.app.engine.SimDsl
import com.cognara.app.engine.SimDslResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * v0.9 引擎/生成层审计修复：表达式逻辑词、保留名、仿真范围上限、
 * 代码运行器总量上限与语法、删除指令否定、JSON 宽容修复。
 * SimDsl / CourseJson 走 org.json，需要 Robolectric 真实现。
 */
@RunWith(RobolectricTestRunner::class)
class CognaraV9EngineTest {

    @Test
    fun exprLogicKeywordsAreNotImplicitMultiplication() {
        assertEquals(1.0, ExprEngine.evaluate("x>0 and x<10", mapOf("x" to 5.0))!!, 0.0)
        assertEquals(0.0, ExprEngine.evaluate("x>0 and x<10", mapOf("x" to 20.0))!!, 0.0)
        assertEquals(1.0, ExprEngine.evaluate("x==1 or x==2", mapOf("x" to 2.0))!!, 0.0)
        assertEquals(0.0, ExprEngine.evaluate("x==1 or x==2", mapOf("x" to 3.0))!!, 0.0)
        assertEquals(1.0, ExprEngine.evaluate("not x", mapOf("x" to 0.0))!!, 0.0)
        assertEquals(1.0, ExprEngine.evaluate("2 and 3")!!, 0.0)
        // 隐式乘法仍然可用。
        assertEquals(10.0, ExprEngine.evaluate("2x", mapOf("x" to 5.0))!!, 0.0)
        assertEquals(6.0, ExprEngine.evaluate("2(x+1)", mapOf("x" to 2.0))!!, 0.0)
    }

    @Test
    fun reservedConstantsAreCaseInsensitiveAndUnshadowable() {
        val shadow = mapOf("E" to 100.0, "PI" to 100.0, "Tau" to 100.0)
        assertEquals(Math.E, ExprEngine.evaluate("E", shadow)!!, 1e-12)
        assertEquals(Math.PI, ExprEngine.evaluate("PI", shadow)!!, 1e-12)
        assertEquals(2 * Math.PI, ExprEngine.evaluate("Tau", shadow)!!, 1e-12)
        // SimDsl 也不许声明这些名字（大小写不敏感）。
        for (name in listOf("E", "PI", "Tau", "X", "T")) {
            val json = """{"xRange":[-5,5],"yRange":[-5,5],
                "vars":[{"name":"$name","min":0,"max":1,"value":0}],
                "curves":[{"expr":"x"}]}"""
            assertTrue(name, SimDsl.parse(json) is SimDslResult.Broken)
        }
    }

    @Test
    fun simDslRangesAreCapped() {
        val huge = SimDsl.parse(
            """{"xRange":[-1e12,1e12],"yRange":[0,1e12],
               "vars":[{"name":"a","min":-1e12,"max":1e12,"value":0}],
               "curves":[{"expr":"a*x"}]}""",
        ) as SimDslResult.Ready
        assertEquals(-1e6, huge.spec.xMin, 0.0)
        assertEquals(1e6, huge.spec.xMax, 0.0)
        assertEquals(1e6, huge.spec.yMax, 0.0)
        assertEquals(-1e6, huge.spec.variables[0].min, 0.0)
        assertEquals(1e6, huge.spec.variables[0].max, 0.0)

        val tiny = SimDsl.parse(
            """{"xRange":[1,1.000000000001],"yRange":[-5,5],
               "curves":[{"expr":"x"}]}""",
        ) as SimDslResult.Ready
        assertTrue(tiny.spec.xMax - tiny.spec.xMin >= 9e-10)
    }

    @Test
    fun codeRunnerSizeCaps() {
        assertTrue(CodeRunner.run("s = \"x\" * 2000000").contains("字符串太长"))
        assertTrue(CodeRunner.run("s = \"x\" * 600000\ns = s + s").contains("字符串太长"))
        assertTrue(CodeRunner.run("a = [0] * 200001").contains("列表太长"))
        assertTrue(
            CodeRunner.run("a = [0] * 150000\na.extend(a)").contains("列表太长"),
        )
        assertTrue(
            CodeRunner.run("a = [0] * 150000\nb = a + a").contains("列表太长"),
        )
        // 上限之内照常运行。
        assertEquals("3", CodeRunner.run("print(len(\"ab\" * 3) - 3)"))
        assertEquals("200000", CodeRunner.run("print(len([0] * 200000))"))
    }

    @Test
    fun codeRunnerNonFiniteConversions() {
        assertTrue(CodeRunner.run("print(round(1e308 * 10))").contains("round 不能"))
        assertTrue(CodeRunner.run("print(int(\"inf\"))").contains("不能转成整数"))
        assertTrue(CodeRunner.run("print(int(1e308 * 10))").contains("int 不能"))
        assertTrue(CodeRunner.run("print(float(\"nan\"))").contains("不能转成小数"))
        assertEquals("3", CodeRunner.run("print(round(2.6))"))
        assertEquals("2.5", CodeRunner.run("print(round(2.45, 1))"))
    }

    @Test
    fun codeRunnerScientificNotationAndPowerPrecedence() {
        assertEquals("2000", CodeRunner.run("print(2e3)"))
        assertEquals("1000.015", CodeRunner.run("print(1e3 + 1.5e-2)"))
        assertEquals("-4", CodeRunner.run("print(-2**2)"))
        assertEquals("4", CodeRunner.run("print((-2)**2)"))
        assertEquals("512", CodeRunner.run("print(2**3**2)"))
        assertEquals("0.25", CodeRunner.run("print(2**-2)"))
    }

    @Test
    fun codeRunnerElseWordBoundary() {
        val code = """
            x = 1
            if x > 0:
                print("a")
            elsex = 5
            print(elsex)
        """.trimIndent()
        assertEquals("a\n5", CodeRunner.run(code))
        val loop = """
            for i in range(2):
                print(i)
            elsex = 9
            print(elsex)
        """.trimIndent()
        assertEquals("0\n1\n9", CodeRunner.run(loop))
    }

    @Test
    fun codeRunnerSelfReferentialDisplay() {
        val out = CodeRunner.run("a = []\na.append(a)\nprint(a)")
        assertTrue(out.contains("[...]"))
        val eq = CodeRunner.run("a = []\na.append(a)\nb = []\nb.append(b)\nprint(a == a)")
        assertTrue(eq.contains("true") || eq.contains("false"))
    }

    @Test
    fun workbenchNegatedDeleteIsNotDelete() {
        assertNotEquals(
            WorkbenchEditKind.DELETE,
            WorkbenchCommands.parse("不要删掉第3页", 10)?.kind,
        )
        assertNotEquals(
            WorkbenchEditKind.DELETE,
            WorkbenchCommands.parse("别删除这一页", 10)?.kind,
        )
        assertNotEquals(
            WorkbenchEditKind.DELETE,
            WorkbenchCommands.parse("为什么不执行删除第3页", 10)?.kind,
        )
        assertNotEquals(
            WorkbenchEditKind.DELETE,
            WorkbenchCommands.parse("不能去掉第2页", 10)?.kind,
        )
        assertEquals(
            WorkbenchEditKind.DELETE,
            WorkbenchCommands.parse("删掉第3页", 10)?.kind,
        )
        assertNull(WorkbenchCommands.parse("不要删掉第3页", 10))
    }

    @Test
    fun extractJsonSkipsProseBracesAndRepairs() {
        // 正文里的大括号不污染真正的 JSON。
        val prose = CourseJson.extractJson(
            "说明 {不是JSON} 如下：{\"title\":\"课\",\"items\":[]}",
        )
        assertNotNull(prose)
        assertTrue(prose!!.contains("\"title\":\"课\""))
        // 尾逗号。
        val trailing = CourseJson.extractJson("{\"title\":\"课\",\"items\":[1,2,],}")
        assertNotNull(trailing)
        assertTrue(!trailing!!.contains(",]") && !trailing.contains(",}"))
        // 截断：补闭合括号与字符串。
        val truncated = CourseJson.extractJson(
            "{\"title\":\"课\",\"scenes\":[{\"title\":\"第一页\"",
        )
        assertNotNull(truncated)
        assertTrue(truncated!!.endsWith("}]}"))
        val truncatedString = CourseJson.extractJson("{\"title\":\"没写完")
        assertEquals("{\"title\":\"没写完\"}", truncatedString)
        assertNull(CourseJson.extractJson("完全没有 JSON"))
    }

    @Test
    fun decodeCourseValidatesAnswersAndDropsEmptyFill() {
        val json = """
            {"title":"课","scenes":[{"type":"QUIZ","title":"测验","questions":[
              {"kind":"FILL","prompt":"填空","fillAnswer":"","options":[],"answer":[]},
              {"kind":"SINGLE","prompt":"单选","options":["A","B"],"answer":[0,0,9]},
              {"kind":"SINGLE","prompt":"坏题","options":["A"],"answer":[5]}
            ]}]}
        """.trimIndent()
        val course = CourseJson.decodeCourse(json)
        assertNotNull(course)
        val questions = course!!.scenes[0].questions
        assertEquals(1, questions.size)
        assertEquals(listOf(0), questions[0].answer)
    }
}
