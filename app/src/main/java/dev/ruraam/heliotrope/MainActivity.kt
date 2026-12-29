package dev.ruraam.heliotrope

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * Lot 1 — Squelette APK + boucle de jeu + île statique GPU + écran titre.
 * Gameplay/équilibrage non modifiés (logique complète portée au lot 2).
 */
class MainActivity : Activity() {
    private lateinit var glView: HeliotropeGLSurfaceView
    private lateinit var fpsView: TextView
    private lateinit var titleOverlay: LinearLayout
    private val handler = Handler(Looper.getMainLooper())

    private val fpsTicker = object : Runnable {
        override fun run() {
            fpsView.text = "DEBUG  ${glView.renderer.fps.roundToInt()} fps  •  ${glView.renderer.mode}"
            handler.postDelayed(this, 250)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = FrameLayout(this)
        root.setBackgroundColor(Color.parseColor("#050814"))

        glView = HeliotropeGLSurfaceView(this)
        root.addView(glView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))

        // Overlay titre (fidèle au widget)
        titleOverlay = buildTitleOverlay()
        root.addView(titleOverlay, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))

        // FPS debug (lot 1: mesure fps affichée en debug)
        fpsView = TextView(this).apply {
            text = "DEBUG  -- fps"
            setTextColor(Color.parseColor("#AAFFF1BD"))
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setBackgroundColor(Color.parseColor("#66050814"))
        }
        val fpsLp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            topMargin = dp(8)
            leftMargin = dp(8)
        }
        root.addView(fpsView, fpsLp)

        // Hint bas
        val hint = TextView(this).apply {
            text = "Lot 1 — rendu GPU / île cristalline / rayon soleil"
            setTextColor(Color.parseColor("#88FFFFFF"))
            textSize = 10f
            gravity = Gravity.CENTER
            typeface = Typeface.MONOSPACE
        }
        val hintLp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(14)
        }
        root.addView(hint, hintLp)

        setContentView(root)
    }

    private fun buildTitleOverlay(): LinearLayout {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(22), dp(48), dp(22), dp(30))
        }

        // bloc titre haut
        val titleBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(16), dp(20), dp(18))
            setBackgroundColor(Color.parseColor("#61050814"))
        }
        val star = TextView(this).apply {
            text = "✦"
            textSize = 15f
            setTextColor(Color.parseColor("#FFF1BD"))
            gravity = Gravity.CENTER
        }
        val title = TextView(this).apply {
            text = "HÉLIOTROPE"
            textSize = 34f
            setTextColor(Color.parseColor("#FFF3D1"))
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            letterSpacing = 0.12f
            gravity = Gravity.CENTER
        }
        val subtitle = TextView(this).apply {
            text = "L'ÉVEIL DU JARDIN ENDORMI"
            textSize = 10f
            setTextColor(Color.parseColor("#DBFFD166"))
            letterSpacing = 0.18f
            gravity = Gravity.CENTER
        }
        titleBlock.addView(star)
        titleBlock.addView(title)
        titleBlock.addView(subtitle)
        wrap.addView(titleBlock, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        // spacer
        val spacer = View(this)
        wrap.addView(spacer, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        // carte bas
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
            setBackgroundColor(Color.parseColor("#A8050814"))
        }
        val desc = TextView(this).apply {
            text = "Ton doigt est un rayon de soleil : fais éclore les bourgeons de cristal et brûle les ombres avant qu'elles ne fanent tes fleurs."
            textSize = 12f
            setTextColor(Color.parseColor("#D9FFFFFF"))
            gravity = Gravity.CENTER
        }
        val rules = TextView(this).apply {
            text = "☀  Maintiens et glisse pour diriger le rayon\n⏸  Relâche : le temps du jardin se fige"
            textSize = 10.5f
            setTextColor(Color.parseColor("#99FFFFFF"))
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(12))
        }
        val button = TextView(this).apply {
            text = "✦  ÉVEILLER LE JARDIN"
            textSize = 13f
            setTextColor(Color.parseColor("#241505"))
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(13), dp(20), dp(13))
            setBackgroundColor(Color.parseColor("#FFD166"))
            setOnClickListener {
                glView.renderer.mode = "play"
                titleOverlay.visibility = View.GONE
            }
        }
        val record = TextView(this).apply {
            text = "Lot 1 : île GPU + rayon + boucle 60 fps (gameplay lot 2)"
            textSize = 10f
            setTextColor(Color.parseColor("#8CFFFFFF"))
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        }
        card.addView(desc)
        card.addView(rules)
        card.addView(button, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        card.addView(record)
        wrap.addView(card, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        // Tap anywhere also starts (affordance simple, écran titre)
        wrap.isClickable = true
        wrap.setOnClickListener {
            glView.renderer.mode = "play"
            titleOverlay.visibility = View.GONE
        }

        return wrap
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

    override fun onResume() {
        super.onResume()
        glView.onResume()
        handler.post(fpsTicker)
    }

    override fun onPause() {
        handler.removeCallbacks(fpsTicker)
        glView.onPause()
        super.onPause()
    }
}
