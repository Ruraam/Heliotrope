package dev.ruraam.heliotrope

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Lot 2 — logique complète fidèle au widget (équilibrage inchangé) + HUD + persistance score.
 */
class MainActivity : Activity() {
    private lateinit var glView: HeliotropeGLSurfaceView
    private lateinit var fpsView: TextView
    private lateinit var hudTop: LinearLayout
    private lateinit var hudWave: TextView
    private lateinit var hudScore: TextView
    private lateinit var hudLives: TextView
    private lateinit var hudCombo: TextView
    private lateinit var hudBest: TextView
    private lateinit var hintView: TextView
    private lateinit var titleOverlay: LinearLayout
    private lateinit var overOverlay: LinearLayout
    private lateinit var overTitle: TextView
    private lateinit var overScore: TextView
    private lateinit var overBest: TextView
    private val handler = Handler(Looper.getMainLooper())
    private val state = GameState()

    private val prefs by lazy { getSharedPreferences("heliotrope", MODE_PRIVATE) }

    private val ticker = object : Runnable {
        override fun run() {
            val s = state
            val snap = synchronized(s) {
                Snap(s.mode, s.paused, s.score, s.wave, s.lives, s.combo, s.best, s.bestWave, s.newRecord, s.clearing, s.lastBonus, s.touching, s.flowers.count { it.grow >= 1f }, s.flowers.size)
            }
            fpsView.text = "DEBUG ${glView.renderer.fps.roundToInt()} fps • ${snap.mode}"
            hudWave.text = "VAGUE ${snap.wave}  ·  ${snap.bloomed}/${max(1,snap.total)} ÉCLOS"
            hudScore.text = "${snap.score}"
            hudLives.text = "✦".repeat(snap.lives) + "✧".repeat((3 - snap.lives).coerceAtLeast(0))
            hudCombo.text = if (snap.combo >= 2) "COMBO ×${snap.combo}" else ""
            hudCombo.visibility = if (snap.combo >= 2) View.VISIBLE else View.GONE
            hudBest.text = "RECORD ${max(snap.best, prefs.getInt("best", 0))}"

            val playing = snap.mode == "play"
            hudTop.visibility = if (playing) View.VISIBLE else View.GONE
            hintView.visibility = if (playing && !snap.touching && !snap.clearing) View.VISIBLE else View.GONE
            hintView.text = when {
                playing && snap.clearing -> "AUBE — vague ${snap.wave} sauvée  +${snap.lastBonus}  (maintiens pour continuer)"
                playing && !snap.touching -> "☀  Maintiens et glisse pour diriger le rayon — relâche : le temps se fige"
                else -> ""
            }
            if (playing && snap.clearing) hintView.visibility = View.VISIBLE

            if (snap.mode == "over") {
                if (overOverlay.visibility != View.VISIBLE) showOver(snap)
            } else if (snap.mode == "title") {
                // handled by title overlay
            } else {
                overOverlay.visibility = View.GONE
                titleOverlay.visibility = View.GONE
            }
            handler.postDelayed(this, 200)
        }
    }

    data class Snap(val mode:String,val paused:Boolean,val score:Int,val wave:Int,val lives:Int,val combo:Int,val best:Int,val bestWave:Int,val newRecord:Boolean,val clearing:Boolean,val lastBonus:Int,val touching:Boolean,val bloomed:Int,val total:Int)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        state.best = prefs.getInt("best", 0)
        state.bestWave = prefs.getInt("bestWave", 0)

        val root = FrameLayout(this)
        root.setBackgroundColor(Color.parseColor("#050814"))

        glView = HeliotropeGLSurfaceView(this, state)
        root.addView(glView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        hudTop = buildHud()
        root.addView(hudTop, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.TOP })

        hintView = TextView(this).apply {
            text = ""
            setTextColor(Color.parseColor("#CCFFF1BD"))
            textSize = 11f
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(8), dp(16), dp(8))
            setBackgroundColor(Color.parseColor("#66050814"))
            visibility = View.GONE
        }
        root.addView(hintView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.BOTTOM; bottomMargin = dp(18) })

        fpsView = TextView(this).apply {
            text = "DEBUG -- fps"
            setTextColor(Color.parseColor("#88FFF1BD"))
            textSize = 10f
            typeface = Typeface.MONOSPACE
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        root.addView(fpsView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.BOTTOM or Gravity.START; leftMargin = dp(6); bottomMargin = dp(4) })

        titleOverlay = buildTitleOverlay()
        root.addView(titleOverlay, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        overOverlay = buildOverOverlay()
        overOverlay.visibility = View.GONE
        root.addView(overOverlay, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        setContentView(root)
    }

    private fun buildHud(): LinearLayout {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(8))
            setBackgroundColor(Color.parseColor("#44050814"))
            visibility = View.GONE
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val name = TextView(this).apply { text = "✦ HÉLIOTROPE"; textSize = 15f; setTextColor(Color.parseColor("#FFF1BD")); typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD); letterSpacing = 0.1f }
        hudWave = TextView(this).apply { text = "VAGUE 1"; textSize = 9f; setTextColor(Color.parseColor("#AAFFFFFF")); letterSpacing = 0.12f }
        left.addView(name); left.addView(hudWave)
        row.addView(left, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val right = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END }
        hudScore = TextView(this).apply { text = "0"; textSize = 28f; setTextColor(Color.parseColor("#FFF3D1")); typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD); gravity = Gravity.END }
        hudBest = TextView(this).apply { text = "RECORD 0"; textSize = 8.5f; setTextColor(Color.parseColor("#88FFFFFF")); letterSpacing = 0.06f; gravity = Gravity.END }
        right.addView(hudScore); right.addView(hudBest)
        row.addView(right, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        wrap.addView(row)

        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(6), 0, 0) }
        hudLives = TextView(this).apply { text = "✦✦✦"; textSize = 17f; setTextColor(Color.parseColor("#FFF1BD")) }
        hudCombo = TextView(this).apply { text = ""; textSize = 10f; setTextColor(Color.parseColor("#FFF1BD")); typeface = Typeface.DEFAULT_BOLD; setPadding(dp(10), dp(4), dp(10), dp(4)); setBackgroundColor(Color.parseColor("#33FFD166")); visibility = View.GONE }
        row2.addView(hudLives)
        row2.addView(hudCombo)
        wrap.addView(row2)
        return wrap
    }

    private fun buildTitleOverlay(): LinearLayout {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(22), dp(48), dp(22), dp(30))
        }
        val titleBlock = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(20), dp(16), dp(20), dp(18)); setBackgroundColor(Color.parseColor("#61050814")) }
        titleBlock.addView(TextView(this).apply { text = "✦"; textSize = 15f; setTextColor(Color.parseColor("#FFF1BD")); gravity = Gravity.CENTER })
        titleBlock.addView(TextView(this).apply { text = "HÉLIOTROPE"; textSize = 34f; setTextColor(Color.parseColor("#FFF3D1")); typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD); letterSpacing = 0.12f; gravity = Gravity.CENTER })
        titleBlock.addView(TextView(this).apply { text = "L'ÉVEIL DU JARDIN ENDORMI"; textSize = 10f; setTextColor(Color.parseColor("#DBFFD166")); letterSpacing = 0.18f; gravity = Gravity.CENTER })
        wrap.addView(titleBlock, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        wrap.addView(View(this), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(18), dp(16), dp(18), dp(16)); setBackgroundColor(Color.parseColor("#A8050814")) }
        card.addView(TextView(this).apply { text = "Ton doigt est un rayon de soleil : fais éclore les bourgeons de cristal et brûle les ombres avant qu'elles ne fanent tes fleurs."; textSize = 12f; setTextColor(Color.parseColor("#D9FFFFFF")); gravity = Gravity.CENTER })
        card.addView(TextView(this).apply { text = "☀  Maintiens et glisse pour diriger le rayon\n⏸  Relâche : le temps du jardin se fige"; textSize = 10.5f; setTextColor(Color.parseColor("#99FFFFFF")); gravity = Gravity.CENTER; setPadding(0, dp(10), 0, dp(12)) })
        val btn = TextView(this).apply {
            text = "✦  ÉVEILLER LE JARDIN"; textSize = 13f; setTextColor(Color.parseColor("#241505")); typeface = Typeface.DEFAULT_BOLD; letterSpacing = 0.08f; gravity = Gravity.CENTER
            setPadding(dp(20), dp(13), dp(20), dp(13)); setBackgroundColor(Color.parseColor("#FFD166"))
            setOnClickListener { startGame() }
        }
        card.addView(btn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        val best = prefs.getInt("best", 0)
        card.addView(TextView(this).apply { text = if (best > 0) "Meilleur : $best  ·  Vague ${prefs.getInt("bestWave", 0)}" else "Lot 2 — gameplay complet fidèle au widget"; textSize = 10f; setTextColor(Color.parseColor("#8CFFFFFF")); gravity = Gravity.CENTER; setPadding(0, dp(10), 0, 0) })
        wrap.addView(card, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        wrap.isClickable = true
        wrap.setOnClickListener { startGame() }
        return wrap
    }

    private fun buildOverOverlay(): LinearLayout {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(28), dp(28), dp(28), dp(28)); setBackgroundColor(Color.parseColor("#88050814")); isClickable = true }
        val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(22), dp(24), dp(22), dp(24)); setBackgroundColor(Color.parseColor("#CC0A1026")) }
        overTitle = TextView(this).apply { text = "LA NUIT EST TOMBÉE"; textSize = 24f; setTextColor(Color.parseColor("#FFD9E6")); typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD); gravity = Gravity.CENTER }
        overScore = TextView(this).apply { text = ""; textSize = 14f; setTextColor(Color.parseColor("#D9FFFFFF")); gravity = Gravity.CENTER; setPadding(0, dp(10), 0, dp(6)) }
        overBest = TextView(this).apply { text = ""; textSize = 11f; setTextColor(Color.parseColor("#FFF1BD")); gravity = Gravity.CENTER; setPadding(0, dp(4), 0, dp(14)) }
        val btn = TextView(this).apply {
            text = "✦  REJOUER"; textSize = 13f; setTextColor(Color.parseColor("#241505")); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
            setPadding(dp(20), dp(13), dp(20), dp(13)); setBackgroundColor(Color.parseColor("#FFD166"))
            setOnClickListener { startGame() }
        }
        card.addView(overTitle); card.addView(overScore); card.addView(overBest)
        card.addView(btn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        wrap.addView(card, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        return wrap
    }

    private fun startGame() {
        synchronized(state) {
            state.best = prefs.getInt("best", 0)
            state.bestWave = prefs.getInt("bestWave", 0)
            state.resetGame()
        }
        titleOverlay.visibility = View.GONE
        overOverlay.visibility = View.GONE
    }

    private fun showOver(snap: Snap) {
        // persistance du record
        val best = max(prefs.getInt("best", 0), snap.score)
        val bestWave = if (snap.score >= prefs.getInt("best", 0)) max(prefs.getInt("bestWave", 0), snap.wave) else prefs.getInt("bestWave", 0)
        prefs.edit().putInt("best", best).putInt("bestWave", bestWave).apply()
        synchronized(state) { state.best = best; state.bestWave = bestWave }
        overTitle.text = "LA NUIT EST TOMBÉE"
        overScore.text = "Score ${snap.score}  ·  Vague ${snap.wave}  ·  ${snap.bloomed}/${max(1,snap.total)} fleurs écloses"
        overBest.text = (if (snap.newRecord) "✦ NOUVEAU RECORD ✦\n" else "") + "Meilleur : $best  ·  Vague $bestWave"
        overOverlay.visibility = View.VISIBLE
        titleOverlay.visibility = View.GONE
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

    override fun onResume() {
        super.onResume()
        glView.onResume()
        handler.post(ticker)
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        // sauvegarde best
        synchronized(state) {
            val best = max(prefs.getInt("best", 0), state.best)
            val bw = max(prefs.getInt("bestWave", 0), state.bestWave)
            prefs.edit().putInt("best", best).putInt("bestWave", bw).apply()
        }
        glView.onPause()
        super.onPause()
    }
}
