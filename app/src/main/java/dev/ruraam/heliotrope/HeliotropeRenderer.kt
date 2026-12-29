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

    private val eye = Vec3(0f, 11.2f, 9.8f)
    private val look = Vec3(0f, 0.2f, 0f)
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
        val proj = Mat4.perspective(42f, aspect, 1f, 110f)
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
        fun addDiamond(cx: Float, cy: Float, cz: Float, sx: Float, sy: Float, sz: Float, rr: Float, gg: Float, bb: Float, aa: Float) {
            val top = floatArrayOf(cx, cy + sy, cz)
            val bot = floatArrayOf(cx, cy - sy * 0.55f, cz)
            val n = 6
            for (i in 0 until n) {
                val a0 = (i * 2.0 * Math.PI / n).toFloat()
                val a1 = ((i + 1) * 2.0 * Math.PI / n).toFloat()
                val x0 = cx + cos(a0) * sx; val z0 = cz + sin(a0) * sz
                val x1 = cx + cos(a1) * sx; val z1 = cz + sin(a1) * sz
                addTri(top[0], top[1], top[2], x1, cy, z1, x0, cy, z0, rr, gg, bb, aa)
                addTri(x0, cy, z0, x1, cy, z1, bot[0], bot[1], bot[2], rr, gg, bb, aa)
            }
        }
        fun addStem(cx: Float, cy0: Float, cz: Float, h: Float, rad: Float, rr: Float, gg: Float, bb: Float, aa: Float) {
            val n = 6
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
            val petalScale = 0.15f + bloom * bloom * 0.52f
            val stemH = 0.60f + bloom * 0.12f
            val sway = sin(t * 1.5f + f.id * 1.9f) * 0.05f
            val cx = f.x + sway * 0.15f
            val cz = f.z
            val baseCol = colorOf(state.petalCols[f.col])
            val dimCol = colorOf(state.petalDim[f.col])
            val c = mixColorArr(dimCol, baseCol, (bloom * 1.15f + 0.05f).coerceIn(0f, 1f))

            // tige
            addStem(cx, fy, cz, stemH, 0.06f, 0.10f, 0.28f, 0.20f, 1f)
            // feuilles
            addDiamond(cx - 0.18f, fy + 0.10f, cz, 0.16f, 0.04f, 0.10f, 0.12f, 0.42f, 0.30f, 1f)
            addDiamond(cx + 0.18f, fy + 0.12f, cz, 0.16f, 0.04f, 0.10f, 0.12f, 0.42f, 0.30f, 1f)

            // pétales (couronnes facettées)
            val py = fy + stemH - 0.02f
            val open = 0.35f + bloom * 0.75f
            for (ring in 0 until 3) {
                val n = if (ring == 0) 7 else if (ring == 1) 5 else 4
                val ringR = (0.34f - ring * 0.09f) * open
                val ringH = (0.18f + ring * 0.05f) * open
                val ringY = py + ring * 0.08f * open
                val angOff = ring * 0.37f + f.id * 0.2f + t * (0.08f + bloom * 0.12f)
                val rc = mixColorArr(c, floatArrayOf(1f, 0.96f, 0.82f, 1f), ring * 0.10f)
                for (i in 0 until n) {
                    val a = angOff + (i * 2.0 * Math.PI / n).toFloat()
                    val px = cx + cos(a) * ringR
                    val pz = cz + sin(a) * ringR
                    addDiamond(px, ringY, pz, 0.14f * petalScale + 0.05f, ringH, 0.10f * petalScale + 0.04f, rc[0], rc[1], rc[2], 1f)
                }
            }
            // coeur lumineux
            val coreC = mixColorArr(floatArrayOf(0.85f, 0.72f, 0.35f, 1f), floatArrayOf(1f, 0.96f, 0.82f, 1f), bloom)
            addDiamond(cx, fy + stemH + 0.10f + bloom * 0.12f, cz, 0.12f + bloom * 0.10f, 0.16f + bloom * 0.10f, 0.12f + bloom * 0.10f, coreC[0], coreC[1], coreC[2], 1f)
        }

        if (verts.isEmpty()) return
        val arr = FloatArray(verts.size) { verts[it] }
        val bb = ByteBuffer.allocateDirect(arr.size * 4).order(ByteOrder.nativeOrder())
        val fb = bb.asFloatBuffer(); fb.put(arr); fb.position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, dynamicVbo)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, arr.size * 4, fb, GLES20.GL_DYNAMIC_DRAW)
        GLES20.glUniform1f(uAmbient, 0.72f)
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
        fun addOct(cx: Float, cy: Float, cz: Float, sx: Float, sy: Float, sz: Float, rr: Float, gg: Float, bb: Float, aa: Float) {
            val top = floatArrayOf(cx, cy + sy, cz)
            val bot = floatArrayOf(cx, cy - sy, cz)
            val n = 6
            for (i in 0 until n) {
                val a0 = (i * 2.0 * Math.PI / n).toFloat()
                val a1 = ((i + 1) * 2.0 * Math.PI / n).toFloat()
                val x0 = cx + cos(a0) * sx; val z0 = cz + sin(a0) * sz
                val x1 = cx + cos(a1) * sx; val z1 = cz + sin(a1) * sz
                addTri(top[0], top[1], top[2], x1, cy, z1, x0, cy, z0, rr, gg, bb, aa)
                addTri(x0, cy, z0, x1, cy, z1, bot[0], bot[1], bot[2], rr, gg, bb, aa)
            }
        }

        for (s in state.shadows) {
            val fy = islandY(s.x, s.z)
            val bob = sin(t * 2.4f + s.phase) * 0.07f
            val cy = fy + 0.84f + bob
            val danger = state.flowers.any { it.id == s.tid && it.grow >= 1f }
            val bodyCol = if (danger) floatArrayOf(0.28f, 0.08f, 0.20f, 1f) else floatArrayOf(0.11f, 0.07f, 0.24f, 1f)
            val glow = if (danger) floatArrayOf(1f, 0.42f, 0.68f, 1f) else floatArrayOf(0.72f, 0.45f, 1f, 1f)
            // corps
            addOct(s.x, cy, s.z, 0.34f, 0.36f, 0.34f, bodyCol[0], bodyCol[1], bodyCol[2], 1f)
            // oreilles
            addOct(s.x - 0.20f, cy + 0.30f, s.z, 0.10f, 0.20f, 0.10f, 0.08f, 0.05f, 0.16f, 1f)
            addOct(s.x + 0.20f, cy + 0.30f, s.z, 0.10f, 0.20f, 0.10f, 0.08f, 0.05f, 0.16f, 1f)
            // yeux (émissifs)
            addOct(s.x - 0.11f, cy + 0.05f, s.z + 0.26f, 0.06f, 0.08f, 0.04f, glow[0], glow[1], glow[2], 1f)
            addOct(s.x + 0.11f, cy + 0.05f, s.z + 0.26f, 0.06f, 0.08f, 0.04f, glow[0], glow[1], glow[2], 1f)
        }

        if (verts.isEmpty()) return
        val arr = FloatArray(verts.size) { verts[it] }
        val bb = ByteBuffer.allocateDirect(arr.size * 4).order(ByteOrder.nativeOrder())
        val fb = bb.asFloatBuffer(); fb.put(arr); fb.position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, dynamicVbo)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, arr.size * 4, fb, GLES20.GL_DYNAMIC_DRAW)
        GLES20.glUniform1f(uAmbient, 0.78f)
        val model = Mat4.identity()
        val mvp = Mat4.multiply(vp, model)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0)
        drawBuffer(dynamicVbo, arr.size / 10)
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
        val wTop = 0.18f; val wBot = 1.05f
        val b0 = floatArrayOf(sun.x - pxr * wTop, sun.y, sun.z - pzr * wTop)
        val b1 = floatArrayOf(sun.x + pxr * wTop, sun.y, sun.z + pzr * wTop)
        val b2 = floatArrayOf(tx + pxr * wBot, ty, tz + pzr * wBot)
        val b3 = floatArrayOf(tx - pxr * wBot, ty, tz - pzr * wBot)
        val beamA = if (state.mode == "title") 0.10f else (0.06f + 0.18f * state.beamA)
        addTri(b0[0],b0[1],b0[2], b1[0],b1[1],b1[2], b2[0],b2[1],b2[2], 1f,0.95f,0.72f, beamA)
        addTri(b0[0],b0[1],b0[2], b2[0],b2[1],b2[2], b3[0],b3[1],b3[2], 1f,0.95f,0.72f, beamA)
        val cwTop = 0.06f; val cwBot = 0.35f
        val c0 = floatArrayOf(sun.x - pxr * cwTop, sun.y, sun.z - pzr * cwTop)
        val c1 = floatArrayOf(sun.x + pxr * cwTop, sun.y, sun.z + pzr * cwTop)
        val c2 = floatArrayOf(tx + pxr * cwBot, ty, tz + pzr * cwBot)
        val c3 = floatArrayOf(tx - pxr * cwBot, ty, tz - pzr * cwBot)
        addTri(c0[0],c0[1],c0[2], c1[0],c1[1],c1[2], c2[0],c2[1],c2[2], 1f,0.98f,0.90f, beamA * 0.9f)
        addTri(c0[0],c0[1],c0[2], c2[0],c2[1],c2[2], c3[0],c3[1],c3[2], 1f,0.98f,0.90f, beamA * 0.9f)
        quad(tx, islandY(tx, tz) + 0.06f, tz, 1.2f, 1f, 0.85f, 0.45f, beamA * 0.55f)
        quad(tx, islandY(tx, tz) + 0.06f, tz, 0.55f, 1f, 0.95f, 0.75f, beamA * 0.45f)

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
