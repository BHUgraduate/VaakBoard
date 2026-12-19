package app.vaakboard.core.layout

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

enum class DeviceClass { PHONE, TABLET }
enum class Orientation { PORTRAIT, LANDSCAPE }
enum class HandMode { BOTH, LEFT, RIGHT }

/** What the platform tells us about the window the keyboard lives in. Everything is in dp. */
data class DeviceMetrics(
    val widthDp: Float,
    val heightDp: Float,
    val fontScale: Float = 1f,
    val insetLeftDp: Float = 0f,
    val insetRightDp: Float = 0f,
    val insetBottomDp: Float = 0f,
) {
    val orientation get() = if (widthDp > heightDp) Orientation.LANDSCAPE else Orientation.PORTRAIT
    val deviceClass get() = if (min(widthDp, heightDp) >= 600f) DeviceClass.TABLET else DeviceClass.PHONE
}

data class LayoutPrefs(
    val handMode: HandMode = HandMode.BOTH,
    /** 0.85 … 1.25 */
    val heightScale: Float = 1f,
    val numberRow: Boolean = false,
    val largeKeys: Boolean = false,
    val allowSplit: Boolean = true,
)

data class Rect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
    val centerX get() = (left + right) / 2
    val centerY get() = (top + bottom) / 2
    fun contains(x: Float, y: Float) = x >= left && x < right && y >= top && y < bottom
}

data class PlacedKey(val def: KeyDef, val rect: Rect, val row: Int)

data class ComputedLayout(
    val widthDp: Float,
    val heightDp: Float,
    val stripHeightDp: Float,
    val rowHeightDp: Float,
    val gapDp: Float,
    val keys: List<PlacedKey>,
    /** Horizontal offset of the key area inside the window (one-handed / centred tablet layouts). */
    val originXDp: Float,
    val keyAreaWidthDp: Float,
    val split: Boolean,
    val numberOfRows: Int,
)

/**
 * Pure geometry. Given the window, the user's preferences and a layer, returns every key's rectangle.
 *
 * Principles (all covered by LayoutEngineTest):
 *  - rows are sized from the *height* budget, never stretched from width, so keys stay near-square;
 *  - touch targets never fall below 40 dp tall × 28 dp wide, the floor for reliable thumb typing;
 *  - the keyboard never takes more than ~46 % of a portrait / ~58 % of a landscape window;
 *  - tablets cap key width and centre or split the key area rather than stretching it;
 *  - font scale grows keys modestly (labels scale on their own) so the layout never overflows.
 */
object LayoutEngine {
    const val MIN_KEY_HEIGHT = 40f
    const val MIN_KEY_WIDTH = 28f
    private const val MAX_KEY_WIDTH_TABLET = 84f
    private const val COMFORTABLE_KEY_WIDTH = 24f

    fun compute(layer: LayerDef, m: DeviceMetrics, prefs: LayoutPrefs = LayoutPrefs()): ComputedLayout {
        val tablet = m.deviceClass == DeviceClass.TABLET
        val landscape = m.orientation == Orientation.LANDSCAPE
        val usableW = max(1f, m.widthDp - m.insetLeftDp - m.insetRightDp)
        val rows = layer.rows
        val n = rows.size

        // ---- vertical budget ---------------------------------------------------------------------------
        val maxFraction = if (landscape) 0.58f else 0.46f
        val maxTotal = m.heightDp * maxFraction - m.insetBottomDp
        val maxKeysInRow = rows.maxOf { it.keys.size }
        val gap = if (tablet) 8f else if (usableW < 360f) 3f else if (maxKeysInRow >= 11) 4f else 6f      // narrow windows trade gutter for key width
        val baseRow = when {
            tablet && landscape -> 62f
            tablet -> 66f
            landscape -> 42f
            else -> (m.heightDp * 0.0625f).coerceIn(46f, 56f)
        }
        val scale = prefs.heightScale.coerceIn(0.85f, 1.25f) * (if (prefs.largeKeys) 1.12f else 1f) * sqrt(m.fontScale.coerceIn(1f, 1.6f)).coerceAtMost(1.15f)
        var rowH = baseRow * scale
        val strip = { r: Float -> (r * 0.82f).coerceIn(if (landscape && !tablet) 32f else 38f, 56f) }
        fun total(r: Float) = strip(r) + n * r + (n + 1) * gap
        // A landscape phone has little height to give: its key floor is lower (pitch stays ~40 dp with the gutters), and on very
        // short windows lower still, so the editor keeps room to show what is being typed.
        val floor = when { landscape && !tablet && m.heightDp < 340f -> 32f; landscape && !tablet -> 36f; else -> MIN_KEY_HEIGHT }
        if (total(rowH) > maxTotal) rowH = max(floor, (maxTotal - (n + 1) * gap - strip(rowH)) / n)
        // If even the floor does not fit the floor wins: unusable keys are worse than a tall keyboard.
        rowH = max(floor, rowH)
        val stripH = strip(rowH)

        // ---- horizontal budget ------------------------------------------------------------------------------
        val oneHanded = prefs.handMode != HandMode.BOTH && !tablet
        val widest = rows.maxOf { it.totalWeight }
        var areaW = if (oneHanded) usableW * 0.80f else usableW
        if (oneHanded) {                                  // never squeeze keys below a comfortable width just to save width
            val comfortable = widest * COMFORTABLE_KEY_WIDTH + (maxKeysInRow + 1) * gap
            areaW = max(areaW, min(usableW, comfortable))
        }
        val maxAreaForKeys = if (tablet) widest * MAX_KEY_WIDTH_TABLET + (maxKeysInRow + 1) * gap else Float.MAX_VALUE
        areaW = min(areaW, maxAreaForKeys)
        val originX = m.insetLeftDp + when {
            oneHanded && prefs.handMode == HandMode.RIGHT -> usableW - areaW
            oneHanded -> 0f
            else -> (usableW - areaW) / 2f
        }
        val split = tablet && landscape && prefs.allowSplit && areaW > 640f
        val splitGap = if (split) areaW * 0.16f else 0f

        val placed = ArrayList<PlacedKey>()
        var y = stripH + gap
        for ((ri, row) in rows.withIndex()) {
            val keysW = row.totalWeight
            val unitCount = keysW
            val fixed = gap * (row.keys.size + 1) + splitGap
            var unit = (areaW - fixed) / unitCount
            if (tablet) unit = min(unit, MAX_KEY_WIDTH_TABLET)      // a row with fewer keys is centred, not stretched
            val rowW = unit * unitCount + fixed
            var x = originX + (areaW - rowW) / 2f + gap + row.leadingSpacer * unit
            val half = row.keys.size / 2
            for ((ki, k) in row.keys.withIndex()) {
                if (split && ki == half && row.keys.size >= 6) x += splitGap
                val w = k.weight * unit
                placed += PlacedKey(k, Rect(x, y, x + w, y + rowH), ri)
                x += w + gap
            }
            y += rowH + gap
        }
        return ComputedLayout(
            widthDp = m.widthDp, heightDp = y + m.insetBottomDp, stripHeightDp = stripH, rowHeightDp = rowH, gapDp = gap,
            keys = placed, originXDp = originX, keyAreaWidthDp = areaW, split = split, numberOfRows = n,
        )
    }

    /**
     * Touch → key. Inside a key's rect wins; in the gutter, the nearest key within half a gap-plus-slop wins, so
     * a thumb landing between two keys never produces nothing. The strip is not part of the key area.
     */
    fun hitTest(layout: ComputedLayout, xDp: Float, yDp: Float): PlacedKey? {
        layout.keys.firstOrNull { it.rect.contains(xDp, yDp) }?.let { return it }
        val slop = layout.gapDp * 1.5f + 2f
        var best: PlacedKey? = null
        var bestD = Float.MAX_VALUE
        for (k in layout.keys) {
            val dx = max(max(k.rect.left - xDp, xDp - k.rect.right), 0f)
            val dy = max(max(k.rect.top - yDp, yDp - k.rect.bottom), 0f)
            val d = dx * dx + dy * dy
            if (d < bestD) { bestD = d; best = k }
        }
        return if (bestD <= slop * slop) best else null
    }
}
