package dev.ruraam.heliotrope

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

data class Flower(
    val id: Int,
    val x: Float,
    val z: Float,
    val col: Int,
    var grow: Float,
)

data class Shadow(
    val id: Int,
    var x: Float,
    var z: Float,
    var vx: Float,
    var vz: Float,
    var speed: Float,
    var rem: Float,
    val tid: Int,
    var hp: Float,
    val maxHp: Float,
    val phase: Float,
    var stuck: Boolean,
)

class GameState {
    // Constantes (portage fidèle du widget)
    val R = 4.4f
    val beamRWorld = 1.45f // rayon du faisceau sur le plan de l'île (approx monde, fidèle au ressenti)

    var mode = "title" // title | play | over
    var paused = false
    var score = 0
    var wave = 1
    var lives = 3
    var combo = 0
    var gt = 0f
    var waveSeed = Random.nextInt(0, 1_000_000)
    var pendingNew = false
    var clearing = false
    var clearAt = 0f
    var lastBonus = 0
    var shadeAt = 99f
    var shadeGap = 3.4f
    var nextShade = 0
    var hurt = 0f
    var newRecord = false
    var best = 0
    var bestWave = 0

    // rayon (cible monde sur le plan de l'île)
    var beamX = 0f
    var beamZ = 0.8f
    var beamA = 0f
    var touching = false

    val flowers = mutableListOf<Flower>()
    val shadows = mutableListOf<Shadow>()

    // démo titre
    private var demoSeed = Random.nextInt(0, 1_000_000)
    private var builtSeed = -1

    val petalCols = intArrayOf(0xff8fb3.toInt(), 0xffd166.toInt(), 0x7ee8fa.toInt(), 0xb69cff.toInt(), 0xff9f6e.toInt(), 0x8dffb8.toInt())
    val petalDim = intArrayOf(0x362b5e, 0x3a3458, 0x223c63, 0x2c2a62, 0x40305c, 0x1d3d55)

    fun resetGame() {
        mode = "play"
        paused = false
        score = 0
        wave = 1
        lives = 3
        combo = 0
        gt = 0f
        clearing = false
        clearAt = 0f
        lastBonus = 0
        newRecord = false
        hurt = 0f
        beamA = 0f
        shadows.clear()
        nextShade = 0
        beamX = 0f
        beamZ = 0.8f
        waveSeed = Random.nextInt(0, 1_000_000)
        pendingNew = true
        buildWave()
    }

    fun ensureTitleDemo() {
        if (mode == "title" && builtSeed != demoSeed) {
            flowers.clear()
            val wc = 8
            val wmax = R - 1.95f
            for (i in 0 until wc) {
                val a = i * 2.39996f + 0.65f
                val rr = 0.95f + sqrt((i + 0.6f) / wc) * wmax
                val grow = when (i) { 2, 5 -> 0.56f; 7 -> 0.82f; else -> 1.0f }
                flowers.add(Flower(i, cos(a) * rr, sin(a) * rr, i % 6, grow))
            }
            shadows.clear()
            shadows.add(Shadow(900, 2.9f, 1.3f, 0f, 0f, 0f, 0f, -1, 0.72f, 1f, 0.4f, false))
            shadows.add(Shadow(901, -2.7f, -1.6f, 0f, 0f, 0f, 0f, -1, 1f, 1f, 2.4f, false))
            builtSeed = demoSeed
        }
    }

    fun buildWave() {
        val w = wave
        val wseed = waveSeed
        val wc = min(4 + w, 9)
        val wmax = R - 1.85f
        flowers.clear()
        for (i in 0 until wc) {
            val a = i * 2.39996f + hash(wseed, i, 1) * 0.55f + w * 0.37f
            val rr = 0.82f + sqrt((i + 0.65f) / wc) * wmax
            val col = ((i + w + floor(hash(wseed, i, 2) * 3).toInt()) % 6 + 6) % 6
            flowers.add(Flower(i, cos(a) * rr, sin(a) * rr, col, 0f))
        }
        shadows.clear()
        combo = 0
        clearing = false
        clearAt = 0f
        lastBonus = 0
        hurt = 0f
        shadeAt = gt + 1.9f
        shadeGap = max(1.25f, 3.8f - w * 0.26f)
        pendingNew = false
    }

    fun update(dt: Float) {
        if (mode == "title") {
            ensureTitleDemo()
            beamA = beamA + (0f - beamA) * min(1f, 9f * dt)
            if (hurt > 0.01f) hurt = max(0f, hurt - dt * 1.15f) else if (hurt != 0f) hurt = 0f
            return
        }
        if (mode == "over") {
            beamA = beamA + (0f - beamA) * min(1f, 9f * dt)
            if (hurt > 0.01f) hurt = max(0f, hurt - dt * 1.15f) else if (hurt != 0f) hurt = 0f
            return
        }
        // play
        if (hurt > 0.01f) hurt = max(0f, hurt - dt * 1.15f) else if (hurt != 0f) hurt = 0f

        if (pendingNew) {
            buildWave()
        }

        if (!(mode == "play" && !paused && touching)) {
            beamA = beamA + (0f - beamA) * min(1f, 9f * dt)
            return
        }

        gt += dt
        beamA = min(1f, beamA + dt * 6.5f)

        if (clearing) {
            if (gt >= clearAt + 1.6f) {
                clearing = false
                wave += 1
                waveSeed = Random.nextInt(0, 1_000_000)
                pendingNew = true
            }
            return
        }

        // brûlure des ombres par le rayon
        val killed = mutableListOf<Shadow>()
        val alive = mutableListOf<Shadow>()
        for (s in shadows) {
            val d2 = (s.x - beamX) * (s.x - beamX) + (s.z - beamZ) * (s.z - beamZ)
            val hp = s.hp - if (d2 < beamRWorld * beamRWorld) 1.65f * beamA * dt else 0f
            if (hp <= 0f) { s.hp = 0f; killed.add(s) } else { s.hp = hp; alive.add(s) }
        }
        if (killed.isNotEmpty()) {
            score += killed.size * (20 + 10 * wave)
        }

        // mouvement + contact
        val moved = mutableListOf<Shadow>()
        for (s in alive) {
            val rem = s.rem - s.speed * dt
            val stuck = s.stuck || rem <= 0.62f
            val nx = if (s.stuck) s.x else s.x + s.vx * dt
            val nz = if (s.stuck) s.z else s.z + s.vz * dt
            moved.add(Shadow(s.id, nx, nz, s.vx, s.vz, s.speed, rem, s.tid, s.hp, s.maxHp, s.phase, stuck))
        }
        val contact = moved.filter { it.stuck }
        val snuffIds = contact.filter { c -> flowers.any { it.id == c.tid && it.grow >= 1f } }.map { it.tid }.toSet()
        val nSnuff = snuffIds.size

        if (nSnuff > 0) {
            val oldBest = best
            lives = max(0, lives - nSnuff)
            combo = 0
            hurt = 1f
            for (f in flowers) if (f.id in snuffIds) f.grow = 0.12f
            if (lives <= 0) {
                mode = "over"
                newRecord = score > oldBest && score > 0
                best = max(oldBest, score)
                bestWave = max(bestWave, wave)
                shadows.clear()
                touching = false
                paused = false
                clearing = false
                beamA = 0f
                return
            }
        }

        // ombres restantes (celles dont la fleur n'a pas été fanée)
        shadows.clear()
        shadows.addAll(moved.filter { it.tid !in snuffIds })

        // croissance des fleurs
        var freshCount = 0
        var addPts = 0
        val basePts = 40 + 20 * wave
        val oldCombo = combo
        for (f in flowers) {
            if (f.id in snuffIds) continue
            if (f.grow < 1f) {
                val onBeam = (f.x - beamX) * (f.x - beamX) + (f.z - beamZ) * (f.z - beamZ) < beamRWorld * beamRWorld
                val growDelta = if (onBeam) 0.58f * beamA * dt else 0f
                val drain = contact.count { it.tid == f.id } * 0.30f * dt
                val before = f.grow
                f.grow = min(1f, max(0f, f.grow + growDelta - drain))
                if (before < 1f && f.grow >= 1f) {
                    addPts += basePts + 10 * (oldCombo + freshCount)
                    freshCount++
                }
            }
        }
        if (freshCount > 0) {
            score += addPts
            combo = oldCombo + freshCount
        }

        // vague terminée
        if (flowers.isNotEmpty() && flowers.all { it.grow >= 1f }) {
            clearing = true
            clearAt = gt
            val bonus = 100 * wave + lives * 25
            lastBonus = bonus
            score += bonus
            best = max(best, score)
            bestWave = max(bestWave, wave)
            if (wave % 2 == 0) lives = min(3, lives + 1)
            shadows.clear()
            return
        }

        // spawn ombre
        if (!clearing && !pendingNew && lives > 0 && gt >= shadeAt && shadows.size < min(2 + wave, 8) && flowers.isNotEmpty()) {
            val bloomedNow = flowers.filter { it.grow >= 1f }
            val pool = if (bloomedNow.isNotEmpty()) bloomedNow else flowers
            val tgt = pool[min(pool.size - 1, floor(Random.nextFloat() * pool.size).toInt())]
            val spAng = Random.nextFloat() * (2f * PI.toFloat())
            val sx0 = cos(spAng) * R * 0.96f
            val sz0 = sin(spAng) * R * 0.96f
            val sdx = tgt.x - sx0
            val sdz = tgt.z - sz0
            val sdd = max(0.25f, sqrt(sdx * sdx + sdz * sdz))
            val spd = 0.54f + min(0.72f, wave * 0.052f) + Random.nextFloat() * 0.12f
            val shp = min(4, 1 + floor((wave - 1) / 2f).toInt()).toFloat()
            shadows.add(Shadow(nextShade++, sx0, sz0, sdx / sdd * spd, sdz / sdd * spd, spd, sdd, tgt.id, shp, shp, Random.nextFloat() * (2f * PI.toFloat()), false))
            shadeAt = gt + shadeGap * (0.72f + Random.nextFloat() * 0.55f)
        }
    }

    private fun hash(seed: Int, i: Int, salt: Int): Float {
        var x = seed * 374761393 + i * 668265263 + salt * 1274126177
        x = (x xor (x ushr 13)) * 1274126177
        x = x xor (x ushr 16)
        return ((x.toLong() and 0xFFFFFFFFL) % 10000L) / 10000f
    }
}
