package dev.ruraam.heliotrope

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

data class Vec3(val x: Float, val y: Float, val z: Float)

object Mat4 {
    fun identity(): FloatArray = floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f,
        0f, 0f, 1f, 0f,
        0f, 0f, 0f, 1f
    )

    fun perspective(fovDeg: Float, aspect: Float, near: Float, far: Float): FloatArray {
        val f = 1f / tan(Math.toRadians(fovDeg.toDouble()).toFloat() / 2f)
        val nf = 1f / (near - far)
        return floatArrayOf(
            f / aspect, 0f, 0f, 0f,
            0f, f, 0f, 0f,
            0f, 0f, (far + near) * nf, -1f,
            0f, 0f, (2f * far * near) * nf, 0f
        )
    }

    fun lookAt(eye: Vec3, look: Vec3, up: Vec3): FloatArray {
        var fx = look.x - eye.x; var fy = look.y - eye.y; var fz = look.z - eye.z
        val fl = kotlin.math.sqrt(fx * fx + fy * fy + fz * fz).coerceAtLeast(0.0001f)
        fx /= fl; fy /= fl; fz /= fl
        // s = f x up
        var sx = fy * up.z - fz * up.y
        var sy = fz * up.x - fx * up.z
        var sz = fx * up.y - fy * up.x
        val sl = kotlin.math.sqrt(sx * sx + sy * sy + sz * sz).coerceAtLeast(0.0001f)
        sx /= sl; sy /= sl; sz /= sl
        // u = s x f
        val ux = sy * fz - sz * fy
        val uy = sz * fx - sx * fz
        val uz = sx * fy - sy * fx
        return floatArrayOf(
            sx, ux, -fx, 0f,
            sy, uy, -fy, 0f,
            sz, uz, -fz, 0f,
            -(sx * eye.x + sy * eye.y + sz * eye.z),
            -(ux * eye.x + uy * eye.y + uz * eye.z),
            (fx * eye.x + fy * eye.y + fz * eye.z),
            1f
        )
    }

    fun multiply(a: FloatArray, b: FloatArray): FloatArray {
        val r = FloatArray(16)
        for (c in 0..3) for (row in 0..3) {
            r[c * 4 + row] = a[0 * 4 + row] * b[c * 4 + 0] +
                    a[1 * 4 + row] * b[c * 4 + 1] +
                    a[2 * 4 + row] * b[c * 4 + 2] +
                    a[3 * 4 + row] * b[c * 4 + 3]
        }
        return r
    }

    fun translate(x: Float, y: Float, z: Float): FloatArray = floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f,
        0f, 0f, 1f, 0f,
        x, y, z, 1f
    )

    fun rotateY(deg: Float): FloatArray {
        val r = Math.toRadians(deg.toDouble())
        val c = cos(r).toFloat(); val s = sin(r).toFloat()
        return floatArrayOf(
            c, 0f, -s, 0f,
            0f, 1f, 0f, 0f,
            s, 0f, c, 0f,
            0f, 0f, 0f, 1f
        )
    }
}
