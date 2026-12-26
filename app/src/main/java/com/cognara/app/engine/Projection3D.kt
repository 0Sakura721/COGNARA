package com.cognara.app.engine

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Software 3D for Canvas: perspective projection, painter's-algorithm face
 * sorting and lambert lighting. Pure math, no Compose/Android types, so the
 * projection is unit-testable. Coordinates: x right, y up, z toward viewer.
 */
data class Vec3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(other: Vec3): Vec3 = Vec3(x + other.x, y + other.y, z + other.z)
    operator fun minus(other: Vec3): Vec3 = Vec3(x - other.x, y - other.y, z - other.z)
    operator fun times(scale: Float): Vec3 = Vec3(x * scale, y * scale, z * scale)

    fun dot(other: Vec3): Float = x * other.x + y * other.y + z * other.z

    fun cross(other: Vec3): Vec3 = Vec3(
        y * other.z - z * other.y,
        z * other.x - x * other.z,
        x * other.y - y * other.x,
    )

    fun length(): Float = sqrt(x * x + y * y + z * z)

    fun normalized(): Vec3 {
        val len = length()
        return if (len < 1e-6f) Vec3(0f, 0f, 1f) else Vec3(x / len, y / len, z / len)
    }
}

/** A projected vertex: screen x/y (y down), view depth (larger = nearer). */
data class ProjectedPoint(val x: Float, val y: Float, val depth: Float, val scaleFactor: Float)

/** One polygon face over a vertex list; [shadeSeed] picks a palette slot. */
data class Face3D(val indices: List<Int>, val shadeSeed: Int = 0)

data class Atom3D(val center: Vec3, val radius: Float, val element: String, val shadeSeed: Int)

object Projection3D {
    /** Default camera distance in model units (model radius is about 1). */
    const val CAMERA_DISTANCE: Float = 4.2f

    /** Rotate around the vertical (y) axis by [yaw] radians. */
    fun rotateY(point: Vec3, yaw: Float): Vec3 {
        val c = cos(yaw)
        val s = sin(yaw)
        return Vec3(point.x * c + point.z * s, point.y, -point.x * s + point.z * c)
    }

    /** Rotate around the horizontal (x) axis by [pitch] radians. */
    fun rotateX(point: Vec3, pitch: Float): Vec3 {
        val c = cos(pitch)
        val s = sin(pitch)
        return Vec3(point.x, point.y * c - point.z * s, point.y * s + point.z * c)
    }

    /** Apply yaw then pitch (orbit-camera convention used by the sims). */
    fun rotate(point: Vec3, yaw: Float, pitch: Float): Vec3 =
        rotateX(rotateY(point, yaw), pitch)

    /**
     * Perspective-project [point] after orbit rotation. [scale] is pixels per
     * model unit at the focal plane; nearer points (larger z) project larger.
     */
    fun project(
        point: Vec3,
        yaw: Float,
        pitch: Float,
        centerX: Float,
        centerY: Float,
        scale: Float,
        cameraDistance: Float = CAMERA_DISTANCE,
    ): ProjectedPoint {
        val rotated = rotate(point, yaw, pitch)
        val denom = (cameraDistance - rotated.z).coerceAtLeast(0.35f)
        val factor = cameraDistance / denom
        return ProjectedPoint(
            x = centerX + rotated.x * scale * factor,
            y = centerY - rotated.y * scale * factor,
            depth = rotated.z,
            scaleFactor = factor,
        )
    }

    fun projectAll(
        points: List<Vec3>,
        yaw: Float,
        pitch: Float,
        centerX: Float,
        centerY: Float,
        scale: Float,
    ): List<ProjectedPoint> = points.map { project(it, yaw, pitch, centerX, centerY, scale) }

    /** Unit normal of a face in view space (after orbit rotation). */
    fun faceNormal(vertices: List<Vec3>, face: Face3D, yaw: Float, pitch: Float): Vec3 {
        if (face.indices.size < 3) return Vec3(0f, 0f, 1f)
        val a = rotate(vertices[face.indices[0]], yaw, pitch)
        val b = rotate(vertices[face.indices[1]], yaw, pitch)
        val c = rotate(vertices[face.indices[2]], yaw, pitch)
        return (b - a).cross(c - a).normalized()
    }

    /**
     * Lambert shade in 0.25..1: ambient floor plus diffuse term against a
     * fixed light coming from the upper-left front.
     */
    fun lighting(normal: Vec3): Float {
        val light = Vec3(-0.45f, 0.75f, 0.85f).normalized()
        val diffuse = normal.normalized().dot(light).coerceIn(0f, 1f)
        return 0.25f + 0.75f * diffuse
    }

    /** Mean view depth of a face; larger means nearer the viewer. */
    fun faceDepth(vertices: List<Vec3>, face: Face3D, yaw: Float, pitch: Float): Float {
        if (face.indices.isEmpty()) return 0f
        return face.indices.sumOf { rotate(vertices[it], yaw, pitch).z.toDouble() }
            .toFloat() / face.indices.size
    }

    /** Painter's algorithm order: far faces first, near faces last. */
    fun sortFacesByDepth(
        vertices: List<Vec3>,
        faces: List<Face3D>,
        yaw: Float,
        pitch: Float,
    ): List<Face3D> = faces.sortedBy { faceDepth(vertices, it, yaw, pitch) }

    /** True when the face normal points toward the viewer. */
    fun isFrontFacing(vertices: List<Vec3>, face: Face3D, yaw: Float, pitch: Float): Boolean =
        faceNormal(vertices, face, yaw, pitch).z > 0f

    /* ---------------- template geometry ---------------- */

    /** Unit cube centred on the origin, half-extent 0.72. */
    fun cubeVertices(): List<Vec3> {
        val h = 0.72f
        return listOf(
            Vec3(-h, -h, -h), Vec3(h, -h, -h), Vec3(h, h, -h), Vec3(-h, h, -h),
            Vec3(-h, -h, h), Vec3(h, -h, h), Vec3(h, h, h), Vec3(-h, h, h),
        )
    }

    /** Outward-wound cube faces (front, back, left, right, top, bottom). */
    fun cubeFaces(): List<Face3D> = listOf(
        Face3D(listOf(4, 5, 6, 7), 0),
        Face3D(listOf(1, 0, 3, 2), 1),
        Face3D(listOf(0, 4, 7, 3), 2),
        Face3D(listOf(5, 1, 2, 6), 3),
        Face3D(listOf(7, 6, 2, 3), 4),
        Face3D(listOf(0, 1, 5, 4), 5),
    )

    /** Regular octahedron: a second solid for the geometry template. */
    fun octahedronVertices(): List<Vec3> {
        val r = 0.85f
        return listOf(
            Vec3(r, 0f, 0f), Vec3(-r, 0f, 0f),
            Vec3(0f, r, 0f), Vec3(0f, -r, 0f),
            Vec3(0f, 0f, r), Vec3(0f, 0f, -r),
        )
    }

    fun octahedronFaces(): List<Face3D> = listOf(
        Face3D(listOf(2, 4, 0), 0), Face3D(listOf(2, 0, 5), 1),
        Face3D(listOf(2, 5, 1), 2), Face3D(listOf(2, 1, 4), 3),
        Face3D(listOf(3, 0, 4), 4), Face3D(listOf(3, 5, 0), 5),
        Face3D(listOf(3, 1, 5), 0), Face3D(listOf(3, 4, 1), 1),
    )

    /**
     * Ball-and-stick molecule: methane-like tetrahedral centre carbon with
     * four hydrogens, plus one oxygen variant slot via [shadeSeed].
     * Returns atoms; bonds connect atom 0 to every other atom.
     */
    fun moleculeAtoms(): List<Atom3D> {
        val d = 0.72f
        val corners = listOf(
            Vec3(1f, 1f, 1f), Vec3(1f, -1f, -1f),
            Vec3(-1f, 1f, -1f), Vec3(-1f, -1f, 1f),
        ).map { it.normalized() * d }
        return listOf(Atom3D(Vec3(0f, 0f, 0f), 0.34f, "C", 0)) +
            corners.mapIndexed { index, pos ->
                Atom3D(pos, 0.22f, if (index == 0) "O" else "H", index + 1)
            }
    }

    /** Water-like bent molecule (H-O-H) used as the alternate molecule. */
    fun waterAtoms(): List<Atom3D> = listOf(
        Atom3D(Vec3(0f, 0.12f, 0f), 0.36f, "O", 1),
        Atom3D(Vec3(-0.62f, -0.34f, 0.18f), 0.23f, "H", 2),
        Atom3D(Vec3(0.62f, -0.34f, -0.18f), 0.23f, "H", 3),
    )

    /** Terrain height field: smooth hills from layered sine waves. */
    fun terrainHeight(x: Float, z: Float): Float =
        0.34f * sin(x * 2.1f) * cos(z * 1.7f) +
            0.18f * sin(x * 4.3f + z * 2.6f) +
            0.10f * cos(z * 5.1f - x * 1.4f)

    /**
     * Terrain mesh over [-1, 1]² with [steps] cells per side.
     * Returns vertices (row-major, z rows) and quad faces.
     */
    fun terrainMesh(steps: Int = 12): Pair<List<Vec3>, List<Face3D>> {
        val n = steps.coerceIn(2, 24)
        val vertices = mutableListOf<Vec3>()
        for (row in 0..n) {
            for (col in 0..n) {
                val x = -1f + 2f * col / n
                val z = -1f + 2f * row / n
                vertices.add(Vec3(x, terrainHeight(x, z), z))
            }
        }
        val faces = mutableListOf<Face3D>()
        val stride = n + 1
        for (row in 0 until n) {
            for (col in 0 until n) {
                val a = row * stride + col
                val b = a + 1
                val c = a + stride + 1
                val d = a + stride
                val height = (vertices[a].y + vertices[c].y) / 2f
                val seed = when {
                    height > 0.28f -> 4
                    height > 0.10f -> 3
                    height > -0.08f -> 2
                    height > -0.26f -> 1
                    else -> 0
                }
                faces.add(Face3D(listOf(a, d, c, b), seed))
            }
        }
        return vertices to faces
    }
}
