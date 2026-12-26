package com.cognara.app

import com.cognara.app.agent.Generation
import com.cognara.app.agent.LocalCourse
import com.cognara.app.agent.SampleCourse
import com.cognara.app.agent.WorkbenchCommands
import com.cognara.app.agent.WorkbenchEditKind
import com.cognara.app.data.CourseJson
import com.cognara.app.data.Scene
import com.cognara.app.data.SceneType
import com.cognara.app.data.SimKinds
import com.cognara.app.engine.ActionEngine
import com.cognara.app.engine.ClassroomAction
import com.cognara.app.engine.Projection3D
import com.cognara.app.engine.Vec3
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** v0.3.0 B 分工：17 类动作解析与旧 JSON 兼容。 */
@RunWith(RobolectricTestRunner::class)
class NewActionsTest {

    @Test
    fun parsesAllNineNewActionKinds() {
        assertEquals(
            ClassroomAction.Highlight(0),
            ActionEngine.parseAction("highlight:0"),
        )
        assertEquals(
            ClassroomAction.Underline(1, "最值"),
            ActionEngine.parseAction("underline:1:最值"),
        )
        assertEquals(
            ClassroomAction.CircleMark(-1, "对称轴"),
            ActionEngine.parseAction("circle:对称轴"),
        )
        assertEquals(
            ClassroomAction.Arrow(0.1f, 0.3f, 0.5f, 0.5f),
            ActionEngine.parseAction("arrow:0.1,0.3>0.5,0.5"),
        )
        assertEquals(
            ClassroomAction.Table(
                listOf(listOf("形式", "读出什么"), listOf("顶点式", "顶点")),
            ),
            ActionEngine.parseAction("table:形式|读出什么;顶点式|顶点"),
        )
        assertEquals(
            ClassroomAction.CodeHighlight(2),
            ActionEngine.parseAction("code_highlight:3"),
        )
        assertEquals(
            ClassroomAction.QuizPrompt("先想一想"),
            ActionEngine.parseAction("quiz_prompt:先想一想"),
        )
        assertEquals(
            ClassroomAction.DiscussionStart("最大的收获？"),
            ActionEngine.parseAction("discussion_start:最大的收获？"),
        )
        assertEquals(
            ClassroomAction.SummaryCard("抓住顶点"),
            ActionEngine.parseAction("summary_card:抓住顶点"),
        )
        assertEquals(21, ActionEngine.kinds.size)
    }

    @Test
    fun toleratesAliasesFullWidthColonAndClampsArrow() {
        assertEquals(
            ClassroomAction.SummaryCard("总结"),
            ActionEngine.parseAction("summary：总结"),
        )
        assertEquals(
            ClassroomAction.QuizPrompt("提示"),
            ActionEngine.parseAction("quiz:提示"),
        )
        val arrow = ActionEngine.parseAction("arrow:-1,0.3>2,0.5")
            as ClassroomAction.Arrow
        assertEquals(0f, arrow.x1, 0.001f)
        assertEquals(1f, arrow.x2, 0.001f)
        val bulletArrow = ActionEngine.parseAction("arrow:2")
            as ClassroomAction.Arrow
        assertEquals(2, bulletArrow.bulletIndex)
    }

    @Test
    fun rejectsInvalidNewActions() {
        assertNull(ActionEngine.parseAction("code_highlight:0"))
        assertNull(ActionEngine.parseAction("arrow:0.1,0.2"))
        assertNull(ActionEngine.parseAction("table:"))
        assertNull(ActionEngine.parseAction("highlight:"))
        assertNull(ActionEngine.parseAction("unknown_kind:文本"))
    }

    @Test
    fun oldCourseJsonWithOnlyEightKindsStillDecodes() {
        val json = """
            {"title":"旧课","scenes":[
              {"type":"SLIDE","title":"导入","body":"正文","bullets":["要点一"],
               "narration":"讲解","actions":["speak:开场","board:板书","spotlight:0","ask:问题？"]}
            ]}
        """.trimIndent()
        val course = CourseJson.decodeCourse(json)
        assertNotNull(course)
        val actions = ActionEngine.actionsFor(course!!.scenes.first())
        assertEquals(4, actions.size)
        assertTrue(actions.first() is ClassroomAction.Speak)
    }

    @Test
    fun tolerantActionShapesDecode() {
        val json = """
            {"title":"容错课","scenes":[
              {"type":"SIM","title":"分子","simKind":"Molecule",
               "actions":"speak:看分子\nhighlight:0\nsummary_card:空间排布"},
              {"type":"SLIDE","title":"对象动作",
               "actions":[{"kind":"highlight","index":1},{"type":"speak","text":"你好"}],
               "bullets":"要点一；要点二"}
            ]}
        """.trimIndent()
        val course = CourseJson.decodeCourse(json)
        assertNotNull(course)
        course!!
        assertEquals("molecule3d", course.scenes[0].simKind)
        assertEquals(3, course.scenes[0].actions.size)
        assertEquals(
            listOf("highlight:1", "speak:你好"),
            course.scenes[1].actions,
        )
        assertEquals(listOf("要点一", "要点二"), course.scenes[1].bullets)
    }

    @Test
    fun newActionsRoundTripThroughCourseJson() {
        val base = SampleCourse.create()
        val decoded = CourseJson.decodeCourse(CourseJson.encodeCourse(base))
        assertNotNull(decoded)
        val allActions = decoded!!.scenes.flatMap { it.actions }
        assertTrue(allActions.any { it.startsWith("highlight:") })
        assertTrue(allActions.any { it.startsWith("summary_card:") })
        assertTrue(allActions.any { it.startsWith("table:") })
        assertTrue(decoded.scenes.any { it.simKind == "cube3d" })
        assertTrue(
            decoded.scenes.flatMap { ActionEngine.actionsFor(it) }
                .any { it is ClassroomAction.SummaryCard },
        )
    }
}

/** 3D 投影纯数学。 */
class Projection3DTest {

    @Test
    fun originProjectsToCentre() {
        val point = Projection3D.project(Vec3(0f, 0f, 0f), 0.6f, 0.4f, 200f, 150f, 100f)
        assertEquals(200f, point.x, 0.01f)
        assertEquals(150f, point.y, 0.01f)
        assertEquals(1f, point.scaleFactor, 0.01f)
    }

    @Test
    fun nearerPointsProjectLarger() {
        val near = Projection3D.project(Vec3(0.5f, 0f, 0.8f), 0f, 0f, 0f, 0f, 100f)
        val far = Projection3D.project(Vec3(0.5f, 0f, -0.8f), 0f, 0f, 0f, 0f, 100f)
        assertTrue(near.x > far.x)
        assertTrue(near.scaleFactor > 1f)
        assertTrue(far.scaleFactor < 1f)
    }

    @Test
    fun rotationPreservesLengthAndYawTurnsFrontToSide() {
        val point = Vec3(0f, 0f, 1f)
        val rotated = Projection3D.rotate(point, 1.1f, 0.5f)
        assertEquals(1f, rotated.length(), 0.001f)
        val side = Projection3D.rotateY(point, (Math.PI / 2).toFloat())
        assertEquals(1f, side.x, 0.001f)
        assertEquals(0f, side.z, 0.001f)
    }

    @Test
    fun cubeFacesSortFarToNearAndFrontFaceFacesViewer() {
        val vertices = Projection3D.cubeVertices()
        val faces = Projection3D.cubeFaces()
        assertEquals(8, vertices.size)
        assertEquals(6, faces.size)
        val sorted = Projection3D.sortFacesByDepth(vertices, faces, 0f, 0f)
        val depths = sorted.map { Projection3D.faceDepth(vertices, it, 0f, 0f) }
        assertEquals(depths.sorted(), depths)
        // front face (seed 0, z = +h) is nearest and front-facing at rest
        assertEquals(0, sorted.last().shadeSeed)
        assertTrue(Projection3D.isFrontFacing(vertices, faces[0], 0f, 0f))
        assertTrue(!Projection3D.isFrontFacing(vertices, faces[1], 0f, 0f))
    }

    @Test
    fun lightingIsBoundedAndBrighterFacingLight() {
        val facing = Projection3D.lighting(Vec3(-0.45f, 0.75f, 0.85f))
        val away = Projection3D.lighting(Vec3(0.45f, -0.75f, -0.85f))
        assertTrue(facing > away)
        assertTrue(facing in 0.25f..1f)
        assertEquals(0.25f, away, 0.001f)
    }

    @Test
    fun templateGeometryShapes() {
        assertEquals(5, Projection3D.moleculeAtoms().size)
        assertEquals("C", Projection3D.moleculeAtoms().first().element)
        assertEquals(3, Projection3D.waterAtoms().size)
        val (vertices, faces) = Projection3D.terrainMesh(12)
        assertEquals(13 * 13, vertices.size)
        assertEquals(12 * 12, faces.size)
        assertTrue(vertices.all { abs(it.y) < 0.8f })
        assertEquals(8, Projection3D.octahedronFaces().size)
    }

    @Test
    fun simKindNormalization() {
        assertEquals("cube3d", SimKinds.normalize("Cube"))
        assertEquals("molecule3d", SimKinds.normalize("molecule_3d"))
        assertEquals("terrain3d", SimKinds.normalize("terrain"))
        assertEquals("energy", SimKinds.normalize("gravity"))
        assertEquals("function", SimKinds.normalize("whatever"))
        assertEquals("", SimKinds.normalize(""))
        assertTrue(SimKinds.is3D("cube3d"))
    }
}

/** 工作台指令解析与本地结构化改写。coursePrompt 走 CourseJson
 *  (org.json)，纯 JUnit 下是 stub，必须 Robolectric 真实现。 */
@RunWith(RobolectricTestRunner::class)
class WorkbenchCommandsTest {

    @Test
    fun parsesSceneEditsWithArabicAndChineseNumbers() {
        val simplify = WorkbenchCommands.parse("把第 3 页改简单点", 10)
        assertNotNull(simplify)
        assertEquals(WorkbenchEditKind.SIMPLIFY, simplify!!.kind)
        assertEquals(2, simplify.sceneIndex)

        val example = WorkbenchCommands.parse("给第二场景加个例子", 10)
        assertEquals(WorkbenchEditKind.EXAMPLE, example!!.kind)
        assertEquals(1, example.sceneIndex)

        val quiz = WorkbenchCommands.parse("把最后一页换成测验", 10)
        assertEquals(WorkbenchEditKind.CONVERT_QUIZ, quiz!!.kind)
        assertEquals(9, quiz.sceneIndex)

        val sim = WorkbenchCommands.parse("把第2页换成3D分子", 10)
        assertEquals(WorkbenchEditKind.CONVERT_SIM3D, sim!!.kind)
        assertEquals("molecule3d", sim.simKind)

        val insert = WorkbenchCommands.parse("在第 2 页后面加一页总结", 10)
        assertEquals(WorkbenchEditKind.ADD_SCENE_AFTER, insert!!.kind)
        assertEquals(1, insert.sceneIndex)
    }

    @Test
    fun planningChatIsNotAnEdit() {
        assertNull(WorkbenchCommands.parse("给初中生讲光合作用，要有测验", 10))
        assertNull(WorkbenchCommands.parse("加一个互动游戏场景", 10))
        assertNull(WorkbenchCommands.parse("难度降一点，适合零基础", 10))
        assertNull(WorkbenchCommands.parse("把第 3 页改简单点", 0))
    }

    @Test
    fun clampsOutOfRangeSceneIndex() {
        val command = WorkbenchCommands.parse("把第 99 页改简单点", 5)
        assertEquals(4, command!!.sceneIndex)
    }

    @Test
    fun convertToQuizBuildsQuestionsFromBullets() {
        val scene = Scene(
            type = SceneType.SLIDE,
            title = "顶点",
            bullets = listOf("对称轴 x = -b/(2a)", "顶点是最值"),
        )
        val quiz = WorkbenchCommands.convertToQuiz(scene)
        assertEquals(SceneType.QUIZ, quiz.type)
        assertEquals(scene.id, quiz.id)
        assertEquals(2, quiz.questions.size)
        quiz.questions.forEach { question ->
            assertEquals(4, question.options.size)
            assertEquals(1, question.answer.size)
            assertTrue(question.options[question.answer.first()].isNotBlank())
        }
        assertTrue(quiz.actions.any { it.startsWith("quiz_prompt:") })
    }

    @Test
    fun convertToSim3DAndInsertedScenes() {
        val scene = Scene(type = SceneType.SLIDE, title = "地貌", bullets = listOf("高原"))
        val sim = WorkbenchCommands.convertToSim3D(scene, "terrain3d")
        assertEquals(SceneType.SIM, sim.type)
        assertEquals("terrain3d", sim.simKind)
        assertEquals(listOf("高原"), sim.bullets)

        val summary = WorkbenchCommands.buildInsertedScene(scene, "在后面加一页总结")
        assertTrue(summary.actions.any { it.startsWith("summary_card:") })
        val example = WorkbenchCommands.buildInsertedScene(scene, "加一页例子")
        assertTrue(example.actions.any { it.startsWith("discussion_start:") })
    }

    @Test
    fun localTemplatePicks3DSimAndNewActions() {
        assertEquals("molecule3d", LocalCourse.localSimKind("化学分子结构"))
        assertEquals("terrain3d", LocalCourse.localSimKind("中国地形地貌"))
        assertEquals("cube3d", LocalCourse.localSimKind("立体几何"))
        val course = LocalCourse.course(
            "分子结构",
            "",
            LocalCourse.outline("分子结构", ""),
        )
        assertTrue(course.scenes.any { it.simKind == "molecule3d" })
        val actions = course.scenes.flatMap { it.actions }
        assertTrue(actions.any { it.startsWith("highlight:") })
        assertTrue(actions.any { it.startsWith("quiz_prompt:") })
        assertTrue(actions.any { it.startsWith("summary_card:") })
        assertTrue(actions.any { it.startsWith("table:") })
    }

    @Test
    fun generationPromptOffers21ActionsAnd3DSims() {
        val outline = LocalCourse.outline("立体几何", "")
        val prompt = Generation.coursePrompt("立体几何", "", outline)
        assertTrue(prompt.contains("cube3d"))
        assertTrue(prompt.contains("molecule3d"))
        assertTrue(prompt.contains("terrain3d"))
        assertTrue(prompt.contains("summary_card"))
        assertTrue(prompt.contains("code_highlight"))
        assertTrue(prompt.contains("21 类"))
    }
}
