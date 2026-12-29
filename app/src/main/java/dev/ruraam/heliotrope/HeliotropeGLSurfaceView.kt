package dev.ruraam.heliotrope

import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent

class HeliotropeGLSurfaceView(context: Context) : GLSurfaceView(context) {
    val renderer = HeliotropeRenderer()

    init {
        setEGLContextClientVersion(2)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = (event.x / width.coerceAtLeast(1)).coerceIn(0f, 1f)
        val y = (event.y / height.coerceAtLeast(1)).coerceIn(0f, 1f)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                renderer.touchX = x
                renderer.touchY = y
                renderer.touching = true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                renderer.touching = false
            }
        }
        return true
    }
}
