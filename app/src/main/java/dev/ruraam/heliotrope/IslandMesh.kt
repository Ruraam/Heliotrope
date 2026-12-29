package dev.ruraam.heliotrope

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Maille de l'île cristalline (portage fidèle du widget Héliotrope).
 * Format de sommet : position(3) + normale(3) + couleur(4) = 10 floats.
 */
class IslandMesh {
    val vertexBuffer: FloatBuffer
    val vertexCount: Int

    init {
        val data = ArrayList<Float>(6000)

        val seg = 22
        val r = 4.4f
        val topR = listOf(0.0f, 0.2f, 0.42f, 0.63f, 0.8f, 0.93f, 1.0f)
        val topH = listOf(0.68f, 0.653f, 0.560f, 0.410f, 0.245f, 0.092f, 0.0f)
        val undR = listOf(0.97f, 0.86f, 0.7f, 0.46f, 0.2f)
        val undH = listOf(-0.34f, -0.86f, -1.5f, -2.15f, -2.78f)

        fun rgba(hex: Long, a: Float = 1f): FloatArray {
            val rf = ((hex shr 16) and 0xFF) / 255f
            val gf = ((hex shr 8) and 0xFF) / 255f
            val bf = (hex and 0xFF) / 255f
            return floatArrayOf(rf, gf, bf, a)
        }
        fun mix(a: FloatArray, b: FloatArray, t: Float): FloatArray {
            val tt = t.coerceIn(0f, 1f)
            return floatArrayOf(
                a[0] + (b[0] - a[0]) * tt,
                a[1] + (b[1] - a[1]) * tt,
                a[2] + (b[2] - a[2]) * tt,
                a[3] + (b[3] - a[3]) * tt
            )
        }
        fun hash(i: Int, j: Int, salt: Int = 0): Float {
            var x = i * 374761393 + j * 668265263 + salt * 1274126177
            x = (x xor (x ushr 13)) * 1274126177
            x = x xor (x ushr 16)
            return ((x.toLong() and 0xFFFFFFFFL) % 10000L) / 10000f
        }

        val grassA = rgba(0x11484c)
        val grassB = rgba(0x23806b)
        val grassC = rgba(0x5ed9a8)
        val rockA = rgba(0x22305c)
        val rockB = rgba(0x0c1330)
        val rockC = rgba(0x3a4d86)

        fun addTri(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, cx: Float, cy: Float, cz: Float, color: FloatArray) {
            // normal
            val ux = bx - ax; val uy = by - ay; val uz = bz - az
            val vx = cx - ax; val vy = cy - ay; val vz = cz - az
            var nx = uy * vz - uz * vy
            var ny = uz * vx - ux * vz
            var nz = ux * vy - uy * vx
            val nl = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(0.0001f)
            nx /= nl; ny /= nl; nz /= nl
            fun v(px: Float, py: Float, pz: Float) {
                data.add(px); data.add(py); data.add(pz)
                data.add(nx); data.add(ny); data.add(nz)
                data.add(color[0]); data.add(color[1]); data.add(color[2]); data.add(color[3])
            }
            v(ax, ay, az); v(bx, by, bz); v(cx, cy, cz)
        }

        fun ptTop(ring: Int, j: Int): FloatArray {
            val rr = topR[ring] * r
            val a = j * 2.0 * PI / seg
            return floatArrayOf((rr * cos(a)).toFloat(), topH[ring], (rr * sin(a)).toFloat())
        }
        fun ptUnd(k: Int, j: Int): FloatArray {
            val rr = undR[k] * r
            val a = j * 2.0 * PI / seg
            return floatArrayOf((rr * cos(a)).toFloat(), undH[k], (rr * sin(a)).toFloat())
        }

        // top cap fan
        for (j in 0 until seg) {
            val c = mix(mix(grassA, grassB, 0.5f + 0.3f * sin((j * 2.0 * PI / seg * 2.0 + 0.7)).toFloat()), grassC, 0.2f)
            val p0 = floatArrayOf(0f, topH[0], 0f)
            val p1 = ptTop(1, (j + 1) % seg)
            val p2 = ptTop(1, j)
            addTri(p0[0], p0[1], p0[2], p1[0], p1[1], p1[2], p2[0], p2[1], p2[2], c)
        }
        // top rings
        for (k in 1 until topR.size) {
            for (j in 0 until seg) {
                val a = j * 2.0 * PI / seg
                val cBase = mix(mix(grassA, grassB,
                    0.32f + 0.36f * (0.5f + 0.5f * sin((a * 2.0 + k * 0.75)).toFloat()) + (hash(k, j, 2) - 0.5f) * 0.24f),
                    grassC, if (hash(k, j, 3) < 0.14f) 0.55f else 0.22f * hash(k, j, 4))
                val c = mix(cBase, grassB, 0.25f)
                val a0 = ptTop(k - 1, j)
                val a1 = ptTop(k - 1, (j + 1) % seg)
                val b0 = ptTop(k, j)
                val b1 = ptTop(k, (j + 1) % seg)
                addTri(a0[0], a0[1], a0[2], b1[0], b1[1], b1[2], b0[0], b0[1], b0[2], c)
                addTri(a0[0], a0[1], a0[2], a1[0], a1[1], a1[2], b1[0], b1[1], b1[2], c)
            }
        }
        // underside rings
        for (k in 0 until undR.size) {
            for (j in 0 until seg) {
                val cTop = if (k == 0) mix(mix(rockB, rockA, hash(k, j, 5)), grassA, 0.35f)
                           else if (hash(k, j, 6) < 0.12f) rockC else mix(rockB, rockA, hash(k, j, 5))
                val c = mix(cTop, rockB, 0.25f)
                val a0 = if (k == 0) ptTop(topR.size - 1, j) else ptUnd(k - 1, j)
                val a1 = if (k == 0) ptTop(topR.size - 1, (j + 1) % seg) else ptUnd(k - 1, (j + 1) % seg)
                val b0 = ptUnd(k, j)
                val b1 = ptUnd(k, (j + 1) % seg)
                addTri(a0[0], a0[1], a0[2], a1[0], a1[1], a1[2], b0[0], b0[1], b0[2], c)
                addTri(a1[0], a1[1], a1[2], b1[0], b1[1], b1[2], b0[0], b0[1], b0[2], c)
            }
        }
        // bottom tip
        val tip = floatArrayOf(0f, -3.35f, 0f)
        val last = undR.size - 1
        for (j in 0 until seg) {
            val c = mix(rockB, rockA, hash(j, 7, 0) * 0.5f)
            val a0 = ptUnd(last, j)
            val a1 = ptUnd(last, (j + 1) % seg)
            addTri(a0[0], a0[1], a0[2], a1[0], a1[1], a1[2], tip[0], tip[1], tip[2], c)
        }

        vertexCount = data.size / 10
        val bb = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder())
        vertexBuffer = bb.asFloatBuffer()
        val arr = FloatArray(data.size)
        for (i in data.indices) arr[i] = data[i]
        vertexBuffer.put(arr)
        vertexBuffer.position(0)
    }
}
