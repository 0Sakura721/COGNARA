package com.cognara.app.engine

import com.cognara.app.data.AttemptRecord
import com.cognara.app.data.Course
import com.cognara.app.data.WrongItem
import java.time.Instant
import java.time.ZoneId

/** Pure study statistics derived from courses + quiz attempts. */
object StudyStats {

    data class Summary(
        val streakDays: Int = 0,
        val studyDays: Int = 0,
        val totalStudySeconds: Long = 0,
        val accuracy: Float = 0f,
        val attemptCount: Int = 0,
        val completedCourses: Int = 0,
        val totalCourses: Int = 0,
        val wrongItems: List<WrongItem> = emptyList(),
    )

    fun summarize(
        courses: List<Course>,
        attempts: List<AttemptRecord>,
        now: Long = System.currentTimeMillis(),
    ): Summary = Summary(
        streakDays = streakDays(attempts, now),
        studyDays = studyDays(attempts),
        totalStudySeconds = totalStudySeconds(courses),
        accuracy = accuracy(attempts),
        attemptCount = attempts.size,
        completedCourses = courses.count { it.completed },
        totalCourses = courses.size,
        wrongItems = wrongItems(attempts),
    )

    // Sane window (1970..2100): imported / corrupted attempt timestamps
    // outside it would make Instant throw or poison streak maths, so
    // they collapse onto the nearest edge instead of crashing stats.
    private fun epochDay(millis: Long): Long =
        Instant.ofEpochMilli(millis.coerceIn(0L, 4_102_444_800_000L))
            .atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

    /** Consecutive days with at least one attempt, ending today or yesterday. */
    fun streakDays(attempts: List<AttemptRecord>, now: Long = System.currentTimeMillis()): Int {
        if (attempts.isEmpty()) return 0
        val days = attempts.map { epochDay(it.at) }.toSet()
        val today = epochDay(now)
        var cursor = when {
            today in days -> today
            today - 1 in days -> today - 1
            else -> return 0
        }
        var streak = 0
        while (cursor in days) {
            streak++
            cursor--
        }
        return streak
    }

    /** Distinct calendar days with at least one attempt. */
    fun studyDays(attempts: List<AttemptRecord>): Int =
        attempts.map { epochDay(it.at) }.toSet().size

    fun totalStudySeconds(courses: List<Course>): Long =
        courses.sumOf { it.studySeconds.coerceAtLeast(0) }

    /** Overall quiz accuracy in 0f..1f; 0f when there are no attempts. */
    fun accuracy(attempts: List<AttemptRecord>): Float {
        val total = attempts.sumOf { it.total }
        if (total <= 0) return 0f
        val correct = attempts.sumOf { it.correct }
        return (correct.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }

    /** Attempts that were not fully correct, newest first. */
    fun wrongItems(attempts: List<AttemptRecord>): List<WrongItem> =
        attempts
            .filter { it.total > 0 && it.correct < it.total }
            .sortedByDescending { it.at }
            .map { WrongItem(it.courseTitle, it.sceneTitle, it.correct, it.total, it.at) }
}
