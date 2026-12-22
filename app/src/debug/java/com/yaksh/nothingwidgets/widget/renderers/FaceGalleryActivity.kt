package com.yaksh.nothingwidgets.widget.renderers

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.util.SizeF
import android.util.TypedValue
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.data.ClockStyle
import com.yaksh.nothingwidgets.data.WidgetTheme
import com.yaksh.nothingwidgets.data.WidgetThemes

/**
 * Debug-only gallery: the real clock `RemoteViews`, inflated in-process at each breakpoint,
 * so faces can be reviewed at every size without pinning and resizing widgets by hand.
 *
 * `adb shell am start -n com.yaksh.nothingwidgets/.widget.renderers.FaceGalleryActivity
 *   --es styles ORBIT,ARC --ez light false --ei accent -13395457`
 */
class FaceGalleryActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val light = intent.getBooleanExtra("light", false)
        val accent = intent.getIntExtra("accent", WidgetThemes.ACCENTS[0])
        val styles = intent.getStringExtra("styles")?.split(',')?.map { ClockStyle.valueOf(it.trim()) }
            ?: ClockStyle.entries.filter { it.isDrawn }
        val theme = if (light) {
            WidgetTheme(
                card = 0xFFF5F5F5.toInt(), textPrimary = Color.BLACK, textSecondary = 0xFF666666.toInt(),
                textDisabled = 0xFF999999.toInt(), accent = accent, urgent = WidgetThemes.URGENT,
                track = 0xFFD6D6D6.toInt(), isLightCard = true
            )
        } else {
            WidgetTheme(
                card = getColor(R.color.nothing_surface), textPrimary = getColor(R.color.text_display),
                textSecondary = getColor(R.color.text_secondary), textDisabled = getColor(R.color.text_disabled),
                accent = accent, urgent = WidgetThemes.URGENT, track = getColor(R.color.dot_track),
                isLightCard = false
            )
        }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(36), dp(8), dp(8))
            setBackgroundColor(if (light) 0xFF8FA3B5.toInt() else 0xFF2E3A46.toInt())
        }
        styles.forEach { style ->
            column.addView(TextView(this).apply {
                text = style.name
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            })
            listOf(
                listOf(0 to SizeF(57f, 57f), 0 to SizeF(76f, 76f), 1 to SizeF(130f, 57f)),
                listOf(1 to SizeF(170f, 76f), 2 to SizeF(120f, 120f)),
                listOf(2 to SizeF(170f, 170f), 1 to SizeF(150f, 50f)),
                listOf(3 to SizeF(250f, 110f)),
                listOf(3 to SizeF(370f, 170f)),
            ).forEach { cells ->
                val r = row()
                cells.forEach { (bp, size) -> r.addView(cell(theme, style, bp, size)) }
                column.addView(r)
            }
        }
        setContentView(ScrollView(this).apply { addView(column) })
    }

    private fun row() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(0, dp(4), 0, dp(4))
    }

    private fun cell(theme: WidgetTheme, style: ClockStyle, breakpoint: Int, slot: SizeF): FrameLayout {
        val frame = FrameLayout(this)
        val lp = LinearLayout.LayoutParams(dp(slot.width), dp(slot.height)).apply { marginEnd = dp(6) }
        frame.layoutParams = lp
        val views = ClockWidgetRenderer.previewViews(this, theme, style, breakpoint, slot)
        val inflated = views.apply(this, frame)
        frame.addView(inflated, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return frame
    }

    private fun dp(v: Float) = (v * resources.displayMetrics.density).toInt()
    private fun dp(v: Int) = dp(v.toFloat())
}
