package dev.ruraam.heliotrope

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.os.SystemClock
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

class HeliotropeRenderer(val state: GameState) : GLSurfaceView.Renderer {
    @Volatile var fps: Float = 0f
        private set

    private var program = 0
    private var aPos = 0
    private var aNorm = 0
    private var aColor = 0
    private var uMvp = 0
    private var uModel = 0
    private var uLightDir = 0
    private var uAmbient = 0
    private var uAlphaMul = 0

    private lateinit var island: IslandMesh
    private var islandVbo = 0
    private var dynamicVbo = 0

    private var width = 1
    private var height = 1
    private var startMs = 0L
    private var lastFrameMs = 0L
    private var frames = 0
    private var fpsWindowStart = 0L

    // cadrage portrait : île entière visible avec marge (S24+)
    private val eye = Vec3(0f, 13.8f, 12.8f)
    private val look = Vec3(0f, -0.7f, 0f)
    private val up = Vec3(0f, 1f, 0f)

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.016f, 0.024f, 0.08f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        program = linkProgram(VERT, FRAG)
        aPos = GLES20.glGetAttribLocation(program, "aPos")
        aNorm = GLES20.glGetAttribLocation(program, "aNorm")
        aColor = GLES20.glGetAttribLocation(program, "aColor")
        uMvp = GLES20.glGetUniformLocation(program, "uMvp")
        uModel = GLES20.glGetUniformLocation(program, "uModel")
        uLightDir = GLES20.glGetUniformLocation(program, "uLightDir")
        uAmbient = GLES20.glGetUniformLocation(program, "uAmbient")
        uAlphaMul = GLES20.glGetUniformLocation(program, "uAlphaMul")

        island = IslandMesh()
        val vbos = IntArray(2)
        GLES20.glGenBuffers(2, vbos, 0)
        islandVbo = vbos[0]
        dynamicVbo = vbos[1]
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, islandVbo)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, island.vertexCount * 10 * 4, island.vertexBuffer, GLES20.GL_STATIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)

        startMs = SystemClock.uptimeMillis()
        lastFrameMs = startMs
        fpsWindowStart = startMs
        frames = 0
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = max(1, w); height = max(1, h)
        GLES20.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = SystemClock.uptimeMillis()
        val dt = ((now - lastFrameMs) / 1000f).coerceIn(0f, 0.1f)
        lastFrameMs = now
        val t = (now - startMs) / 1000f
        frames++
        val dtWindow = now - fpsWindowStart
        if (dtWindow >= 500) {
            fps = frames * 1000f / dtWindow
            frames = 0
            fpsWindowStart = now
        }

        // Mise à jour logique (fige si pas de doigt en jeu, fidèle au widget)
        synchronized(state) {
            state.ensureTitleDemo()
            // en mode play, le rayon suit le doigt
            state.update(dt)
        }

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)

        val aspect = width.toFloat() / height.toFloat()
        val proj = Mat4.perspective(45f, aspect, 1f, 120f)
        val view = Mat4.lookAt(eye, look, up)
        val vp = Mat4.multiply(proj, view)

        GLES20.glUniform3f(uLightDir, 0.45f, 1.0f, 0.55f)
        GLES20.glUniform1f(uAmbient, 0.54f)
        GLES20.glUniform1f(uAlphaMul, 1f)

        // île
        val model = Mat4.identity()
        val mvp = Mat4.multiply(vp, model)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0)
        drawBuffer(islandVbo, island.vertexCount)

        // décor (cristaux/rochers)
        drawDecor(vp, t)

        // fleurs et ombres (GPU)
        synchronized(state) {
            drawFlowers(vp, t)
            drawShadows(vp, t)
        }

        // soleil + rayon (additif)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
        GLES20.glDepthMask(false)
        synchronized(state) { drawSunAndBeam(vp, t) }
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    private fun islandY(x: Float, z: Float): Float {
        val r = state.R
        val d2 = (x * x + z * z) / (r * r)
        return 0.68f * (1f - d2)
    }

    private fun drawFlowers(vp: FloatArray, t: Float) {
        val verts = ArrayList<Float>(4096)
        fun addTri(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, cx: Float, cy: Float, cz: Float,
                   rr: Float, gg: Float, bb: Float, aa: Float) {
            val ux = bx - ax; val uy = by - ay; val uz = bz - az
            val vx = cx - ax; val vy = cy - ay; val vz = cz - az
            var nx = uy * vz - uz * vy; var ny = uz * vx - ux * vz; var nz = ux * vy - uy * vx
            val nl = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(0.0001f)
            nx /= nl; ny /= nl; nz /= nl
            fun p(px: Float, py: Float, pz: Float) { verts.add(px); verts.add(py); verts.add(pz); verts.add(nx); verts.add(ny); verts.add(nz); verts.add(rr); verts.add(gg); verts.add(bb); verts.add(aa) }
            p(ax, ay, az); p(bx, by, bz); p(cx, cy, cz)
        }
        fun rotY(x: Float, z: Float, ang: Float): FloatArray {
            val ca = cos(ang); val sa = sin(ang)
            return floatArrayOf(x * ca - z * sa, x * sa + z * ca)
        }
        // pétale cristal fin : losange allongé orienté vers l'extérieur
        fun petal(cx: Float, cy: Float, cz: Float, ang: Float, len: Float, wid: Float, thick: Float, lift: Float, rr: Float, gg: Float, bb: Float, aa: Float) {
            val dir = rotY(1f, 0f, ang); val side = rotY(0f, 1f, ang)
            val tipX = cx + dir[0] * len; val tipZ = cz + dir[1] * len; val tipY = cy + lift
            val baseX = cx + dir[0] * 0.04f; val baseZ = cz + dir[1] * 0.04f; val baseY = cy
            val lx = cx + dir[0] * len * 0.45f - side[0] * wid; val lz = cz + dir[1] * len * 0.45f - side[1] * wid; val ly = cy + lift * 0.45f
            val rxp = cx + dir[0] * len * 0.45f + side[0] * wid; val rzp = cz + dir[1] * len * 0.45f + side[1] * wid; val ry = cy + lift * 0.45f
            val topX = cx + dir[0] * len * 0.45f; val topZ = cz + dir[1] * len * 0.45f; val topY = cy + lift * 0.45f + thick
            val botX = topX; val botZ = topZ; val botY = cy + lift * 0.45f - thick * 0.6f
            // face supérieure
            addTri(baseX, baseY, baseZ, topX, topY, topZ, lx, ly, lz, rr, gg, bb, aa)
            addTri(baseX, baseY, baseZ, rxp, ry, rzp, topX, topY, topZ, rr, gg, bb, aa)
            addTri(lx, ly, lz, topX, topY, topZ, tipX, tipY, tipZ, rr, gg, bb, aa)
            addTri(topX, topY, topZ, rxp, ry, rzp, tipX, tipY, tipZ, rr, gg, bb, aa)
            // face inférieure
            addTri(baseX, baseY, baseZ, lx, ly, lz, botX, botY, botZ, rr*0.75f, gg*0.75f, bb*0.75f, aa)
            addTri(baseX, baseY, baseZ, botX, botY, botZ, rxp, ry, rzp, rr*0.75f, gg*0.75f, bb*0.75f, aa)
            addTri(lx, ly, lz, tipX, tipY, tipZ, botX, botY, botZ, rr*0.75f, gg*0.75f, bb*0.75f, aa)
            addTri(botX, botY, botZ, tipX, tipY, tipZ, rxp, ry, rzp, rr*0.75f, gg*0.75f, bb*0.75f, aa)
        }
        fun bud(cx: Float, cy: Float, cz: Float, s: Float, rr: Float, gg: Float, bb: Float, aa: Float) {
            // petit bourgeon cristallin brillant
            val n = 5
            val topY = cy + s * 1.2f
            val botY = cy - s * 0.2f
            for (i in 0 until n) {
                val a0 = (i * 2.0 * Math.PI / n).toFloat()
                val a1 = ((i + 1) * 2.0 * Math.PI / n).toFloat()
                val x0 = cx + cos(a0) * s * 0.45f; val z0 = cz + sin(a0) * s * 0.45f
                val x1 = cx + cos(a1) * s * 0.45f; val z1 = cz + sin(a1) * s * 0.45f
                addTri(cx, topY, cz, x1, cy + s*0.2f, z1, x0, cy + s*0.2f, z0, rr, gg, bb, aa)
                addTri(x0, cy + s*0.2f, z0, x1, cy + s*0.2f, z1, cx, botY, cz, rr*0.7f, gg*0.7f, bb*0.7f, aa)
            }
        }
        fun addStem(cx: Float, cy0: Float, cz: Float, h: Float, rad: Float, rr: Float, gg: Float, bb: Float, aa: Float) {
            val n = 5
            for (i in 0 until n) {
                val a0 = (i * 2.0 * Math.PI / n).toFloat()
                val a1 = ((i + 1) * 2.0 * Math.PI / n).toFloat()
                val x0 = cx + cos(a0) * rad; val z0 = cz + sin(a0) * rad
                val x1 = cx + cos(a1) * rad; val z1 = cz + sin(a1) * rad
                addTri(x0, cy0, z0, x1, cy0, z1, x1, cy0 + h, z1, rr, gg, bb, aa)
                addTri(x0, cy0, z0, x1, cy0 + h, z1, x0, cy0 + h, z0, rr, gg, bb, aa)
            }
        }

        for (f in state.flowers) {
            val fy = islandY(f.x, f.z)
            val bloom = f.grow.coerceIn(0f, 1f)
            val stemH = 0.45f + bloom * 0.22f
            val sway = sin(t * 1.5f + f.id * 1.9f) * 0.04f
            val cx = f.x + sway * 0.12f
            val cz = f.z
            val baseCol = colorOf(state.petalCols[f.col])
            val dimCol = colorOf(state.petalDim[f.col])
            val c = mixColorArr(dimCol, baseCol, (bloom * 1.15f + 0.05f).coerceIn(0f, 1f))
            val glow = mixColorArr(c, floatArrayOf(1f, 0.96f, 0.84f, 1f), 0.35f * bloom)

            // tige fine
            addStem(cx, fy, cz, stemH, 0.035f, 0.12f, 0.38f, 0.26f, 1f)
            // petites feuilles
            val leafCol = floatArrayOf(0.16f, 0.52f, 0.38f, 1f)
            petal(cx, fy + stemH * 0.35f, cz, 0.6f + f.id*0.2f, 0.22f + bloom*0.05f, 0.06f, 0.02f, 0.05f, leafCol[0], leafCol[1], leafCol[2], 1f)
            petal(cx, fy + stemH * 0.35f, cz, 3.7f + f.id*0.2f, 0.20f + bloom*0.05f, 0.055f, 0.02f, 0.04f, leafCol[0], leafCol[1], leafCol[2], 1f)

            val headY = fy + stemH
            if (bloom < 0.18f) {
                // bourgeon petit et brillant
                val bs = 0.12f + bloom * 0.18f
                bud(cx, headY, cz, bs, dimCol[0]*0.7f + c[0]*0.3f, dimCol[1]*0.7f + c[1]*0.3f, dimCol[2]*0.7f + c[2]*0.3f, 1f)
            } else {
                // corolle de cristal (pétales fins lumineux)
                val open = (bloom - 0.18f) / 0.82f
                val petalLen = 0.22f + open * 0.34f
                val petalWid = 0.055f + open * 0.045f
                val lift = 0.04f + open * 0.10f
                val n1 = 7
                for (i in 0 until n1) {
                    val a = (i * 2.0 * Math.PI / n1).toFloat() + f.id * 0.3f + t * 0.05f
                    val cc = mixColorArr(c, glow, (i % 2) * 0.25f)
                    petal(cx, headY + 0.01f, cz, a, petalLen, petalWid, 0.018f, lift, cc[0], cc[1], cc[2], 1f)
                }
                val n2 = 5
                for (i in 0 until n2) {
                    val a = (i * 2.0 * Math.PI / n2).toFloat() + f.id * 0.3f + 0.35f + t * 0.05f
                    val cc = mixColorArr(c, floatArrayOf(1f,0.95f,0.88f,1f), 0.45f)
                    petal(cx, headY + 0.07f, cz, a, petalLen * 0.72f, petalWid * 0.85f, 0.016f, lift * 0.9f, cc[0], cc[1], cc[2], 1f)
                }
                // cœur doré lumineux
                bud(cx, headY + 0.02f, cz, 0.08f + open * 0.05f, 1f, 0.92f, 0.62f, 1f)
            }
        }

        if (verts.isEmpty()) return
        val arr = FloatArray(verts.size) { verts[it] }
        val bb = ByteBuffer.allocateDirect(arr.size * 4).order(ByteOrder.nativeOrder())
        val fb = bb.asFloatBuffer(); fb.put(arr); fb.position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, dynamicVbo)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, arr.size * 4, fb, GLES20.GL_DYNAMIC_DRAW)
        GLES20.glUniform1f(uAmbient, 0.76f)
        val model = Mat4.identity()
        val mvp = Mat4.multiply(vp, model)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0)
        drawBuffer(dynamicVbo, arr.size / 10)
        GLES20.glUniform1f(uAmbient, 0.54f)
    }

    private fun drawShadows(vp: FloatArray, t: Float) {
        val verts = ArrayList<Float>(2048)
        fun addTri(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, cx: Float, cy: Float, cz: Float,
                   rr: Float, gg: Float, bb: Float, aa: Float) {
            val ux = bx - ax; val uy = by - ay; val uz = bz - az
            val vx = cx - ax; val vy = cy - ay; val vz = cz - az
            var nx = uy * vz - uz * vy; var ny = uz * vx - ux * vz; var nz = ux * vy - uy * vx
            val nl = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(0.0001f)
            nx /= nl; ny /= nl; nz /= nl
            fun p(px: Float, py: Float, pz: Float) { verts.add(px); verts.add(py); verts.add(pz); verts.add(nx); verts.add(ny); verts.add(nz); verts.add(rr); verts.add(gg); verts.add(bb); verts.add(aa) }
            p(ax, ay, az); p(bx, by, bz); p(cx, cy, cz)
        }
        fun addSphereish(cx: Float, cy: Float, cz: Float, sx: Float, sy: Float, sz: Float, rr: Float, gg: Float, bb: Float, aa: Float) {
            val n = 8
            for (i in 0 until n) {
                val a0 = (i * 2.0 * Math.PI / n).toFloat()
                val a1 = ((i + 1) * 2.0 * Math.PI / n).toFloat()
                val x0 = cos(a0) * sx; val z0 = sin(a0) * sz
                val x1 = cos(a1) * sx; val z1 = sin(a1) * sz
                // haut
                addTri(cx, cy + sy, cz, cx + x1, cy + sy*0.15f, cz + z1, cx + x0, cy + sy*0.15f, cz + z0, rr, gg, bb, aa)
                // milieu bas
                addTri(cx + x0, cy + sy*0.15f, cz + z0, cx + x1, cy + sy*0.15f, cz + z1, cx + x1*0.75f, cy - sy*0.75f, cz + z1*0.75f, rr*0.85f, gg*0.85f, bb*0.85f, aa)
                addTri(cx + x0, cy + sy*0.15f, cz + z0, cx + x1*0.75f, cy - sy*0.75f, cz + z1*0.75f, cx + x0*0.75f, cy - sy*0.75f, cz + z0*0.75f, rr*0.85f, gg*0.85f, bb*0.85f, aa)
                // bas
                addTri(cx + x0*0.75f, cy - sy*0.75f, cz + z0*0.75f, cx + x1*0.75f, cy - sy*0.75f, cz + z1*0.75f, cx, cy - sy, cz, rr*0.6f, gg*0.6f, bb*0.6f, aa)
            }
        }
        fun addEye(cx: Float, cy: Float, cz: Float, s: Float, rr: Float, gg: Float, bb: Float) {
            val n = 6
            for (i in 0 until n) {
                val a0 = (i * 2.0 * Math.PI / n).toFloat()
                val a1 = ((i + 1) * 2.0 * Math.PI / n).toFloat()
                val x0 = cx + cos(a0) * s; val y0 = cy + sin(a0) * s * 1.1f
                val x1 = cx + cos(a1) * s; val y1 = cy + sin(a1) * s * 1.1f
                addTri(cx, cy, cz + 0.02f, x0, y0, cz, x1, y1, cz, rr, gg, bb, 1f)
            }
        }

        for (s in state.shadows) {
            val fy = islandY(s.x, s.z)
            val bob = sin(t * 2.4f + s.phase) * 0.07f
            val cy = fy + 0.82f + bob
            val danger = state.flowers.any { it.id == s.tid && it.grow >= 1f }
            val bodyR = 0.10f; val bodyG = 0.06f; val bodyB = 0.16f
            val eyeR = if (danger) 1f else 0.78f
            val eyeG = if (danger) 0.45f else 0.52f
            val eyeB = if (danger) 0.78f else 1f
            // corps rond sombre
            addSphereish(s.x, cy, s.z, 0.36f, 0.34f, 0.36f, bodyR, bodyG, bodyB, 1f)
            // petites cornes/oreilles courtes (pas animales)
            addSphereish(s.x - 0.18f, cy + 0.28f, s.z, 0.08f, 0.12f, 0.08f, 0.08f, 0.05f, 0.14f, 1f)
            addSphereish(s.x + 0.18f, cy + 0.28f, s.z, 0.08f, 0.12f, 0.08f, 0.08f, 0.05f, 0.14f, 1f)
            // aura violette sombre
            addSphereish(s.x, cy, s.z, 0.44f, 0.20f, 0.44f, 0.22f, 0.10f, 0.35f, 0.35f)
            // yeux violets lumineux
            addEye(s.x - 0.11f, cy + 0.04f, s.z + 0.30f, 0.055f, eyeR, eyeG, eyeB)
            addEye(s.x + 0.11f, cy + 0.04f, s.z + 0.30f, 0.055f, eyeR, eyeG, eyeB)
            // pupilles
            addEye(s.x - 0.11f, cy + 0.04f, s.z + 0.33f, 0.022f, 0.12f, 0.05f, 0.18f)
            addEye(s.x + 0.11f, cy + 0.04f, s.z + 0.33f, 0.022f, 0.12f, 0.05f, 0.18f)
        }

        if (verts.isEmpty()) return
        val arr = FloatArray(verts.size) { verts[it] }
        val bb = ByteBuffer.allocateDirect(arr.size * 4).order(ByteOrder.nativeOrder())
        val fb = bb.asFloatBuffer(); fb.put(arr); fb.position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, dynamicVbo)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, arr.size * 4, fb, GLES20.GL_DYNAMIC_DRAW)
        GLES20.glUniform1f(uAmbient, 0.85f)
        val model = Mat4.identity()
        val mvp = Mat4.multiply(vp, model)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        drawBuffer(dynamicVbo, arr.size / 10)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glUniform1f(uAmbient, 0.54f)
    }

    private fun drawDecor(vp: FloatArray, t: Float) {
        val verts = ArrayList<Float>(2048)
        fun addTri(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, cx: Float, cy: Float, cz: Float,
                   r: Float, g: Float, b: Float, a: Float) {
            val ux = bx - ax; val uy = by - ay; val uz = bz - az
            val vx = cx - ax; val vy = cy - ay; val vz = cz - az
            var nx = uy * vz - uz * vy; var ny = uz * vx - ux * vz; var nz = ux * vy - uy * vx
            val nl = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(0.0001f)
            nx /= nl; ny /= nl; nz /= nl
            fun p(px: Float, py: Float, pz: Float) { verts.add(px); verts.add(py); verts.add(pz); verts.add(nx); verts.add(ny); verts.add(nz); verts.add(r); verts.add(g); verts.add(b); verts.add(a) }
            p(ax, ay, az); p(bx, by, bz); p(cx, cy, cz)
        }
        fun addCone(sides: Int, cx: Float, cy: Float, cz: Float, radius: Float, h: Float, r: Float, g: Float, b: Float, a: Float, down: Boolean) {
            val tipY = if (down) cy - h else cy + h
            for (i in 0 until sides) {
                val a0 = (i * 2.0 * Math.PI / sides).toFloat()
                val a1 = ((i + 1) * 2.0 * Math.PI / sides).toFloat()
                val x0 = cx + cos(a0) * radius; val z0 = cz + sin(a0) * radius
                val x1 = cx + cos(a1) * radius; val z1 = cz + sin(a1) * radius
                if (down) addTri(x0, cy, z0, x1, cy, z1, cx, tipY, cz, r, g, b, a)
                else addTri(x1, cy, z1, x0, cy, z0, cx, tipY, cz, r, g, b, a)
            }
        }
        fun addCube(cx: Float, cy: Float, cz: Float, sx: Float, sy: Float, sz: Float, yawDeg: Float, r: Float, g: Float, b: Float, a: Float) {
            val ang = Math.toRadians(yawDeg.toDouble()).toFloat()
            val ca = cos(ang); val sa = sin(ang)
            fun rot(x: Float, y: Float, z: Float): FloatArray { val rx = x * ca - z * sa; val rz = x * sa + z * ca; return floatArrayOf(cx + rx, cy + y, cz + rz) }
            val p = arrayOf(rot(-sx,-sy,-sz), rot(sx,-sy,-sz), rot(sx,sy,-sz), rot(-sx,sy,-sz), rot(-sx,-sy,sz), rot(sx,-sy,sz), rot(sx,sy,sz), rot(-sx,sy,sz))
            fun face(i0: Int, i1: Int, i2: Int, i3: Int) { addTri(p[i0][0],p[i0][1],p[i0][2],p[i1][0],p[i1][1],p[i1][2],p[i2][0],p[i2][1],p[i2][2],r,g,b,a); addTri(p[i0][0],p[i0][1],p[i0][2],p[i2][0],p[i2][1],p[i2][2],p[i3][0],p[i3][1],p[i3][2],r,g,b,a) }
            face(0,1,2,3); face(4,6,5,7); face(0,4,5,1); face(2,6,7,3); face(1,5,6,2); face(0,3,7,4)
        }
        for (i in 0 until 5) { val a = i * 1.2566f + t * (0.03f + (i % 2) * 0.015f) + 0.4f; val rr = 5.5f + (i % 2) * 0.5f; val yy = -1.3f - (i % 3) * 0.45f + sin(t * 0.5f + i) * 0.16f; val c = mixColor(0x22305c, 0x3a4d86, 0.35f + (i % 2) * 0.2f); addCube(cos(a) * rr, yy, sin(a) * rr, 0.36f + (i % 2) * 0.14f, 0.28f + (i % 3) * 0.08f, 0.32f, i * 47f + t * 8f, c[0], c[1], c[2], 1f) }
        for (i in 0 until 4) { val a = i * 1.5708f + 0.8f + t * 0.02f; val rr = 2.0f + (i % 2) * 0.75f; val c = mixColor(0x5ee7ef, 0x7ee787, 0.35f + (i % 2) * 0.3f); addCone(5, cos(a) * rr, -3.55f - (i % 2) * 0.35f, sin(a) * rr, 0.40f + (i % 2) * 0.1f, 1.35f + (i % 2) * 0.5f, c[0], c[1], c[2], 0.95f, true) }
        val tipC = mixColor(0x1c2b5e, 0x7ee787, 0.32f); addCone(6, 0f, -3.6f, 0f, 0.72f, 2.1f, tipC[0], tipC[1], tipC[2], 0.95f, true)
        val R = 4.4f; for (i in 0 until 6) { val ca = i * 1.0472f + 0.55f; val crr = R * 0.86f; val ch = 0.68f * (1f - crr * crr / (R * R)); val c = mixColor(0x5ee7ef, 0xb69cff, (i % 3) / 2f); addCone(5, cos(ca) * crr, ch + 0.13f + (i % 2) * 0.05f, sin(ca) * crr, 0.10f + (i % 2) * 0.04f, 0.32f + (i % 3) * 0.1f, c[0], c[1], c[2], 0.95f, false) }
        if (verts.isEmpty()) return
        val arr = FloatArray(verts.size) { verts[it] }
        val bb = ByteBuffer.allocateDirect(arr.size * 4).order(ByteOrder.nativeOrder()); val fb = bb.asFloatBuffer(); fb.put(arr); fb.position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, dynamicVbo)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, arr.size * 4, fb, GLES20.GL_DYNAMIC_DRAW)
        GLES20.glUniform1f(uAmbient, 0.82f)
        val model = Mat4.identity(); val mvp = Mat4.multiply(vp, model)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0); GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0)
        drawBuffer(dynamicVbo, arr.size / 10)
        GLES20.glUniform1f(uAmbient, 0.54f)
    }

    private fun drawSunAndBeam(vp: FloatArray, t: Float) {
        val verts = ArrayList<Float>(256)
        fun addTri(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, cx: Float, cy: Float, cz: Float, r: Float, g: Float, b: Float, a: Float) {
            val nx = 0f; val ny = 0f; val nz = 1f
            fun p(px: Float, py: Float, pz: Float) { verts.add(px); verts.add(py); verts.add(pz); verts.add(nx); verts.add(ny); verts.add(nz); verts.add(r); verts.add(g); verts.add(b); verts.add(a) }
            p(ax, ay, az); p(bx, by, bz); p(cx, cy, cz)
        }
        val sun = Vec3(0f, 9.6f, 2.2f)
        val fx = look.x - eye.x; val fy = look.y - eye.y; val fz = look.z - eye.z
        val fl = sqrt(fx * fx + fy * fy + fz * fz)
        val fwdx = fx / fl; val fwdy = fy / fl; val fwdz = fz / fl
        var rx = fwdy * up.z - fwdz * up.y; var ry = fwdz * up.x - fwdx * up.z; var rz = fwdx * up.y - fwdy * up.x
        val rl = sqrt(rx * rx + ry * ry + rz * rz); rx /= rl; ry /= rl; rz /= rl
        val ux = ry * fwdz - rz * fwdy; val uy = rz * fwdx - rx * fwdz; val uz = rx * fwdy - ry * fwdx
        fun quad(cx: Float, cy: Float, cz: Float, s: Float, r: Float, g: Float, b: Float, a: Float) {
            val p0 = floatArrayOf(cx - rx * s - ux * s, cy - ry * s - uy * s, cz - rz * s - uz * s)
            val p1 = floatArrayOf(cx + rx * s - ux * s, cy + ry * s - uy * s, cz + rz * s - uz * s)
            val p2 = floatArrayOf(cx + rx * s + ux * s, cy + ry * s + uy * s, cz + rz * s + uz * s)
            val p3 = floatArrayOf(cx - rx * s + ux * s, cy - ry * s + uy * s, cz - rz * s + uz * s)
            addTri(p0[0],p0[1],p0[2], p1[0],p1[1],p1[2], p2[0],p2[1],p2[2], r,g,b,a)
            addTri(p0[0],p0[1],p0[2], p2[0],p2[1],p2[2], p3[0],p3[1],p3[2], r,g,b,a)
        }
        val pulse = 1f + 0.04f * sin(t * 1.8f)
        quad(sun.x, sun.y, sun.z, 2.3f * pulse, 1f, 0.84f, 0.45f, 0.12f)
        quad(sun.x, sun.y, sun.z, 1.15f * pulse, 1f, 0.93f, 0.68f, 0.20f)
        quad(sun.x, sun.y, sun.z, 0.55f, 1f, 0.98f, 0.86f, 0.95f)

        val tx = if (state.mode == "title") (sin(t * 0.37f) * 1.5f) else state.beamX
        val tz = if (state.mode == "title") (0.9f + cos(t * 0.29f) * 0.6f) else state.beamZ
        val ty = islandY(tx, tz) + 0.15f
        val bx = tx - sun.x; val by = ty - sun.y; val bz = tz - sun.z
        val bl = sqrt(bx * bx + by * by + bz * bz).coerceAtLeast(0.001f)
        val dx = bx / bl; val dy = by / bl; val dz = bz / bl
        var pxr = -dz; var pyr = 0f; var pzr = dx
        val pl = sqrt(pxr * pxr + pzr * pzr).coerceAtLeast(0.001f); pxr /= pl; pzr /= pl
        val wTop = 0.22f; val wBot = 1.35f
        val b0 = floatArrayOf(sun.x - pxr * wTop, sun.y, sun.z - pzr * wTop)
        val b1 = floatArrayOf(sun.x + pxr * wTop, sun.y, sun.z + pzr * wTop)
        val b2 = floatArrayOf(tx + pxr * wBot, ty, tz + pzr * wBot)
        val b3 = floatArrayOf(tx - pxr * wBot, ty, tz - pzr * wBot)
        val beamA = if (state.mode == "title") 0.10f else (0.07f + 0.22f * state.beamA)
        // halo extérieur doux
        val owTop = 0.38f; val owBot = 1.9f
        val o0 = floatArrayOf(sun.x - pxr * owTop, sun.y, sun.z - pzr * owTop)
        val o1 = floatArrayOf(sun.x + pxr * owTop, sun.y, sun.z + pzr * owTop)
        val o2 = floatArrayOf(tx + pxr * owBot, ty, tz + pzr * owBot)
        val o3 = floatArrayOf(tx - pxr * owBot, ty, tz - pzr * owBot)
        addTri(o0[0],o0[1],o0[2], o1[0],o1[1],o1[2], o2[0],o2[1],o2[2], 1f,0.86f,0.45f, beamA * 0.35f)
        addTri(o0[0],o0[1],o0[2], o2[0],o2[1],o2[2], o3[0],o3[1],o3[2], 1f,0.86f,0.45f, beamA * 0.35f)
        addTri(b0[0],b0[1],b0[2], b1[0],b1[1],b1[2], b2[0],b2[1],b2[2], 1f,0.95f,0.72f, beamA)
        addTri(b0[0],b0[1],b0[2], b2[0],b2[1],b2[2], b3[0],b3[1],b3[2], 1f,0.95f,0.72f, beamA)
        val cwTop = 0.07f; val cwBot = 0.42f
        val c0 = floatArrayOf(sun.x - pxr * cwTop, sun.y, sun.z - pzr * cwTop)
        val c1 = floatArrayOf(sun.x + pxr * cwTop, sun.y, sun.z + pzr * cwTop)
        val c2 = floatArrayOf(tx + pxr * cwBot, ty, tz + pzr * cwBot)
        val c3 = floatArrayOf(tx - pxr * cwBot, ty, tz - pzr * cwBot)
        addTri(c0[0],c0[1],c0[2], c1[0],c1[1],c1[2], c2[0],c2[1],c2[2], 1f,0.99f,0.92f, beamA * 1.05f)
        addTri(c0[0],c0[1],c0[2], c2[0],c2[1],c2[2], c3[0],c3[1],c3[2], 1f,0.99f,0.92f, beamA * 1.05f)
        // impact lumineux au sol
        quad(tx, islandY(tx, tz) + 0.06f, tz, 1.6f, 1f, 0.82f, 0.42f, beamA * 0.35f)
        quad(tx, islandY(tx, tz) + 0.06f, tz, 0.95f, 1f, 0.93f, 0.68f, beamA * 0.45f)
        quad(tx, islandY(tx, tz) + 0.06f, tz, 0.45f, 1f, 0.99f, 0.90f, beamA * 0.35f)

        val arr = FloatArray(verts.size) { verts[it] }
        val bb = ByteBuffer.allocateDirect(arr.size * 4).order(ByteOrder.nativeOrder())
        val fb = bb.asFloatBuffer(); fb.put(arr); fb.position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, dynamicVbo)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, arr.size * 4, fb, GLES20.GL_DYNAMIC_DRAW)
        GLES20.glUniform1f(uAmbient, 1.0f)
        val model = Mat4.identity()
        val mvp = Mat4.multiply(vp, model)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0); GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0)
        drawBuffer(dynamicVbo, arr.size / 10)
    }

    private fun drawBuffer(vbo: Int, count: Int) {
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo)
        val stride = 10 * 4
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, stride, 0)
        GLES20.glEnableVertexAttribArray(aNorm)
        GLES20.glVertexAttribPointer(aNorm, 3, GLES20.GL_FLOAT, false, stride, 3 * 4)
        GLES20.glEnableVertexAttribArray(aColor)
        GLES20.glVertexAttribPointer(aColor, 4, GLES20.GL_FLOAT, false, stride, 6 * 4)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, count)
        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glDisableVertexAttribArray(aNorm)
        GLES20.glDisableVertexAttribArray(aColor)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    private fun colorOf(rgb: Int): FloatArray {
        val v = rgb.toLong() and 0xFFFFFF
        return floatArrayOf(((v shr 16) and 0xFF) / 255f, ((v shr 8) and 0xFF) / 255f, (v and 0xFF) / 255f, 1f)
    }
    private fun mixColor(a: Long, b: Long, t: Float): FloatArray {
        val tt = t.coerceIn(0f, 1f)
        val ar = ((a shr 16) and 0xFF) / 255f; val ag = ((a shr 8) and 0xFF) / 255f; val ab = (a and 0xFF) / 255f
        val br = ((b shr 16) and 0xFF) / 255f; val bg = ((b shr 8) and 0xFF) / 255f; val bb = (b and 0xFF) / 255f
        return floatArrayOf(ar + (br - ar) * tt, ag + (bg - ag) * tt, ab + (bb - ab) * tt)
    }
    private fun mixColorArr(a: FloatArray, b: FloatArray, t: Float): FloatArray {
        val tt = t.coerceIn(0f, 1f)
        return floatArrayOf(a[0] + (b[0]-a[0])*tt, a[1] + (b[1]-a[1])*tt, a[2] + (b[2]-a[2])*tt, a[3] + (b[3]-a[3])*tt)
    }

    companion object {
        private const val VERT = """
            attribute vec3 aPos;
            attribute vec3 aNorm;
            attribute vec4 aColor;
            uniform mat4 uMvp;
            uniform mat4 uModel;
            varying vec3 vNorm;
            varying vec4 vColor;
            void main() {
                vNorm = mat3(uModel) * aNorm;
                vColor = aColor;
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """
        private const val FRAG = """
            precision mediump float;
            varying vec3 vNorm;
            varying vec4 vColor;
            uniform vec3 uLightDir;
            uniform float uAmbient;
            uniform float uAlphaMul;
            void main() {
                vec3 n = normalize(vNorm);
                vec3 l = normalize(uLightDir);
                float diff = max(dot(n, l), 0.0);
                float lit = clamp(uAmbient + (1.0 - uAmbient) * diff, 0.0, 1.0);
                vec3 col = vColor.rgb * lit;
                gl_FragColor = vec4(col, vColor.a * uAlphaMul);
            }
        """

        private fun compile(type: Int, src: String): Int {
            val s = GLES20.glCreateShader(type)
            GLES20.glShaderSource(s, src)
            GLES20.glCompileShader(s)
            val ok = IntArray(1)
            GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) { val log = GLES20.glGetShaderInfoLog(s); GLES20.glDeleteShader(s); throw RuntimeException("Shader compile: $log") }
            return s
        }
        private fun linkProgram(v: String, f: String): Int {
            val vs = compile(GLES20.GL_VERTEX_SHADER, v)
            val fs = compile(GLES20.GL_FRAGMENT_SHADER, f)
            val p = GLES20.glCreateProgram()
            GLES20.glAttachShader(p, vs); GLES20.glAttachShader(p, fs); GLES20.glLinkProgram(p)
            val ok = IntArray(1); GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
            if (ok[0] == 0) { val log = GLES20.glGetProgramInfoLog(p); GLES20.glDeleteProgram(p); throw RuntimeException("Program link: $log") }
            GLES20.glDeleteShader(vs); GLES20.glDeleteShader(fs)
            return p
        }
    }
}
