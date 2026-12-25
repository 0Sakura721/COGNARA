package com.cognara.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cognara.app.agent.SampleCourse

@Preview(name = "课程卡-浅色", showBackground = true, widthDp = 400, heightDp = 560)
@Composable
fun PreviewCourseCardLight() {
    CognaraTheme("LIGHT") {
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            CourseCard(
                course = SampleCourse.create(),
                onOpen = {}, onDelete = {}, onExportMarkdown = {}, onExportJson = {},
            )
        }
    }
}

@Preview(name = "课程卡-深色", showBackground = true, widthDp = 400, heightDp = 560)
@Composable
fun PreviewCourseCardDark() {
    CognaraTheme("DARK") {
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            CourseCard(
                course = SampleCourse.create(),
                onOpen = {}, onDelete = {}, onExportMarkdown = {}, onExportJson = {},
            )
        }
    }
}

@Preview(name = "幻灯片场景-浅色", showBackground = true, widthDp = 400, heightDp = 640)
@Composable
fun PreviewSlideLight() {
    CognaraTheme("LIGHT") {
        val scene = SampleCourse.create().scenes[1]
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SceneTypeTag(scene)
            SlideScene(scene, spotlightIndex = 1, spotlightEnabled = true)
        }
    }
}

@Preview(name = "仿真场景-深色", showBackground = true, widthDp = 400, heightDp = 640)
@Composable
fun PreviewSimDark() {
    CognaraTheme("DARK") {
        val scene = SampleCourse.create().scenes[3]
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SceneTypeTag(scene)
            SimScene(scene)
        }
    }
}

@Preview(name = "思维导图-浅色", showBackground = true, widthDp = 400, heightDp = 520)
@Composable
fun PreviewMindmapLight() {
    CognaraTheme("LIGHT") {
        val scene = SampleCourse.create().scenes[2]
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SceneTypeTag(scene)
            MindmapScene(scene)
        }
    }
}
