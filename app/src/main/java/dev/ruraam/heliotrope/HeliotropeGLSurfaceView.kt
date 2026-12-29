package dev.ruraam.heliotrope

import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class HeliotropeGLSurfaceView(context: Context, val gameState: GameState) : GLSurfaceView(context) {
    val renderer = HeliotropeRenderer(gameState)

    init {
        setEGLContextClientVersion(2)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = (event.x / width.coerceAtLeast(1)).coerceIn(0f, 1f)
        val y = (event.y / height.coerceAtLeast(1)).coerceIn(0f, 1f)
        // mapping écran -> plan de l'île (approx perspective, fidèle au ressenti)
        val wx = (x - 0.5f) * 7.2f
        val wz = (y - 0.45f) * 6.0f
        // clamp sur l'île
        val d = sqrt(wx * wx + wz * wz)
        val maxR = gameState.R * 0.98f
        val cx = if (d > maxR) wx / d * maxR else wx
        val cz = if (d > maxR) wz / d * maxR else wz
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                synchronized(gameState) {
                    gameState.beamX = cx
                    gameState.beamZ = cz
                    gameState.touching = true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                synchronized(gameState) {
                    gameState.touching = false
                }
            }
        }
        return true
    }
}
