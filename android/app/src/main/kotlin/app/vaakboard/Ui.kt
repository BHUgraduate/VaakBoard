package app.vaakboard

import android.content.Context
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import app.vaakboard.core.theme.Palette
import app.vaakboard.core.theme.Themes

/**
 * The companion app's small design system (docs/DESIGN_SYSTEM.md): the keyboard's own palette, a serif display face for
 * headings, soft 1 dp borders instead of shadows, fully rounded pills, 16–20 dp card radii. Plain framework views only.
 */
class Ui(private val ctx: Context) {
    val dark = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    val p: Palette = if (dark) Themes.dark else Themes.light
    private val density = ctx.resources.displayMetrics.density
    fun dp(v: Int) = (v * density).toInt()
    fun dpf(v: Float) = v * density

    /** Page background (ivory), card surface (warm white), and the softer "peach" tint used for highlights. */
    val page get() = p.background
    val surface get() = p.key
    val peach get() = p.keyPressed
    val serif: Typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
    val serifBold: Typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)

    fun rounded(fill: Int, radiusDp: Float, stroke: Int? = null) = GradientDrawable().apply {
        setColor(fill); cornerRadius = dpf(radiusDp); stroke?.let { setStroke(dp(1), it) }
    }

    fun pressable(fill: Int, radiusDp: Float, stroke: Int? = null) =
        RippleDrawable(ColorStateList.valueOf(p.keyPressed), rounded(fill, radiusDp, stroke), rounded(0xFFFFFFFF.toInt(), radiusDp))

    fun text(s: CharSequence, sizeSp: Float, color: Int = p.label, bold: Boolean = false, face: Typeface? = null) = TextView(ctx).apply {
        text = s; textSize = sizeSp; setTextColor(color)
        typeface = face ?: if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        setLineSpacing(0f, 1.15f)
    }

    fun title(s: String) = text(s, 28f, face = serifBold)
    fun heading(s: String) = text(s, 19f, face = serifBold).apply { setPadding(0, dp(4), 0, dp(4)) }
    fun overline(s: String) = text(s.uppercase(), 12f, p.accent, bold = true).apply { letterSpacing = 0.08f; setPadding(0, dp(18), 0, dp(8)) }
    fun body(s: CharSequence) = text(s, 15f, p.label)
    fun caption(s: CharSequence) = text(s, 13f, p.secondaryLabel)

    fun card(padDp: Int = 18) = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(surface, 20f, p.divider)
        setPadding(dp(padDp), dp(padDp), dp(padDp), dp(padDp))
    }

    fun spaced(v: View, topDp: Int = 12): View {
        v.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(topDp) }
        return v
    }

    /** A fully rounded pill: filled terracotta when [active], outlined otherwise. 44 dp tall for comfortable touch. */
    fun pill(label: String, active: Boolean, onClick: () -> Unit) = text(label, 15f, if (active) p.onAccent else p.label, bold = active).apply {
        gravity = Gravity.CENTER
        minHeight = dp(44); minWidth = dp(64)
        setPadding(dp(16), 0, dp(16), 0)
        background = if (active) pressable(p.accent, 22f) else pressable(surface, 22f, p.divider)
        isClickable = true; setOnClickListener { onClick() }
        contentDescription = label + if (active) ", selected" else ""
    }

    /** Primary (terracotta) or secondary (outlined) button. */
    fun button(label: String, primary: Boolean = true, onClick: () -> Unit) = text(label, 15f, if (primary) p.onAccent else p.accent, bold = true).apply {
        gravity = Gravity.CENTER; minHeight = dp(48)
        setPadding(dp(20), 0, dp(20), 0)
        background = if (primary) pressable(p.accent, 24f) else pressable(surface, 24f, p.accent)
        isClickable = true; setOnClickListener { onClick() }
    }

    /** A mapping chip: "ste → स्ते". */
    fun mappingChip(roman: String, out: String) = text("", 15f).apply {
        text = android.text.SpannableStringBuilder().apply {
            append(roman, android.text.style.ForegroundColorSpan(p.secondaryLabel), 0)
            append("  →  ", android.text.style.ForegroundColorSpan(p.accent), 0)
            append(out, android.text.style.StyleSpan(Typeface.BOLD), 0)
        }
        setPadding(dp(12), dp(6), dp(12), dp(6))
        background = rounded(peach, 14f)
    }

    /** A small status tag such as "dictionary word". */
    fun tag(s: String) = text(s, 12f, p.secondaryLabel).apply {
        setPadding(dp(10), dp(4), dp(10), dp(4)); background = rounded(page, 12f, p.divider)
    }

    /** One navigation row: title, one-line summary, chevron. */
    fun navRow(title: String, summary: String, onClick: () -> Unit) = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(64); setPadding(dp(18), dp(12), dp(14), dp(12))
        background = pressable(surface, 16f, p.divider)
        isClickable = true; setOnClickListener { onClick() }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(text(title, 16f, bold = true)); col.addView(caption(summary))
        addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(text("›", 26f, p.secondaryLabel))
        contentDescription = "$title. $summary"
    }

    fun divider() = View(ctx).apply {
        setBackgroundColor(p.divider)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply { topMargin = dp(10); bottomMargin = dp(10) }
    }
}

/** Lays children left to right and wraps them onto new lines — for pills and mapping chips. */
class FlowRow(context: Context, private val hGapPx: Int, private val vGapPx: Int) : ViewGroup(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val maxW = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        var x = 0; var y = 0; var rowH = 0
        for (i in 0 until childCount) {
            val c = getChildAt(i); if (c.visibility == GONE) continue
            c.measure(MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            if (x > 0 && x + c.measuredWidth > maxW) { x = 0; y += rowH + vGapPx; rowH = 0 }
            x += c.measuredWidth + hGapPx; rowH = maxOf(rowH, c.measuredHeight)
        }
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), y + rowH + paddingTop + paddingBottom)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val maxW = r - l - paddingLeft - paddingRight
        var x = 0; var y = 0; var rowH = 0
        for (i in 0 until childCount) {
            val c = getChildAt(i); if (c.visibility == GONE) continue
            if (x > 0 && x + c.measuredWidth > maxW) { x = 0; y += rowH + vGapPx; rowH = 0 }
            c.layout(paddingLeft + x, paddingTop + y, paddingLeft + x + c.measuredWidth, paddingTop + y + c.measuredHeight)
            x += c.measuredWidth + hGapPx; rowH = maxOf(rowH, c.measuredHeight)
        }
    }
}
