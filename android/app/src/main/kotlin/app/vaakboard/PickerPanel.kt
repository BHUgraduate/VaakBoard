package app.vaakboard

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.vaakboard.core.layout.Panel
import app.vaakboard.core.symbols.ClipboardHistory
import app.vaakboard.core.symbols.Emoji
import app.vaakboard.core.symbols.RecentList
import app.vaakboard.core.symbols.SymbolCategory
import app.vaakboard.core.symbols.SymbolGroup
import app.vaakboard.core.symbols.SymbolSets
import app.vaakboard.core.theme.Palette
import app.vaakboard.core.unicode.UnicodeText

/** Emoji, scholarly-symbol and clipboard panels. They replace the key area (progressive disclosure) and share one look. */
class PickerPanel(context: Context) : LinearLayout(context) {

    interface Listener {
        fun onInsert(text: String)
        fun onBackspace()
        fun onClose()
        fun onSwitchPanel(panel: Panel)
        fun onPaste(text: String)
        fun onPin(text: String, pinned: Boolean)
        /** android.R.id.selectAll / cut / copy / paste, performed on the focused text field. */
        fun onEditAction(id: Int)
    }

    var listener: Listener? = null
    private val d = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity
    private lateinit var palette: Palette
    private lateinit var tabs: LinearLayout
    private lateinit var content: FrameLayout

    fun show(panel: Panel, palette: Palette, heightPx: Int, emojiRecents: RecentList, symbolRecents: RecentList, clipboard: ClipboardHistory, now: Long) {
        this.palette = palette
        removeAllViews()
        orientation = VERTICAL
        setBackgroundColor(palette.background)
        // The parent is a FrameLayout: its measure code casts params to FrameLayout.LayoutParams, so a plain
        // ViewGroup.LayoutParams here crashed the panel (it never appeared).
        layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, heightPx)

        val tabScroll = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; setBackgroundColor(palette.stripBackground) }
        tabs = LinearLayout(context).apply { orientation = HORIZONTAL }
        tabScroll.addView(tabs)
        addView(tabScroll, LayoutParams(LayoutParams.MATCH_PARENT, (44 * d).toInt()))

        content = FrameLayout(context)
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(bottomBar(), LayoutParams(LayoutParams.MATCH_PARENT, (48 * d).toInt()))

        when (panel) {
            Panel.EMOJI -> showEmoji(emojiRecents)
            Panel.SYMBOL_PICKER -> showSymbols(symbolRecents)
            Panel.CLIPBOARD -> showClipboard(clipboard, now)
            else -> {}
        }
    }

    // ---- emoji & symbols -------------------------------------------------------------------------------------------

    private fun showEmoji(recents: RecentList) {
        val pages = ArrayList<Pair<String, List<SymbolGroup>>>()
        if (recents.all().isNotEmpty()) pages += "🕘" to listOf(SymbolGroup("Recent", recents.all()))
        for (g in Emoji.categories) pages += emojiTabLabel(g.title) to listOf(g)
        buildTabs(pages.map { it.first }) { i -> showGroups(pages[i].second, emoji = true) }
    }

    private fun emojiTabLabel(title: String) = when (title) {
        "Smileys" -> "😀"; "Gestures" -> "👍"; "Hearts" -> "❤️"; "Sacred & culture" -> "🕉️"; "Nature" -> "🌿"
        "Food" -> "🍎"; "Travel" -> "🚗"; "Objects" -> "💡"; else -> "✅"
    }

    private fun showSymbols(recents: RecentList) {
        val pages = ArrayList<Pair<String, SymbolCategory>>()
        if (recents.all().isNotEmpty()) pages += "🕘" to SymbolCategory("recent", "Recent", listOf(SymbolGroup("Recent", recents.all())))
        for (c in SymbolSets.all) pages += c.title to c
        buildTabs(pages.map { it.first }) { i -> showGroups(pages[i].second.groups, emoji = false) }
    }

    private fun buildTabs(labels: List<String>, onSelect: (Int) -> Unit) {
        tabs.removeAllViews()
        val views = labels.mapIndexed { i, l ->
            TextView(context).apply {
                text = l; gravity = Gravity.CENTER; setPadding((14 * d).toInt(), 0, (14 * d).toInt(), 0)
                textSize = if (l.length <= 2) 20f else 14f
                setTextColor(palette.secondaryLabel)
                contentDescription = l
                isClickable = true
            }
        }
        views.forEachIndexed { i, v ->
            v.setOnClickListener {
                views.forEach { t -> t.setTextColor(palette.secondaryLabel); t.setTypeface(null, Typeface.NORMAL) }
                v.setTextColor(palette.label); v.setTypeface(null, Typeface.BOLD)
                onSelect(i)
            }
            tabs.addView(v, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        }
        views.firstOrNull()?.performClick()
    }

    private fun showGroups(groups: List<SymbolGroup>, emoji: Boolean) {
        content.removeAllViews()
        val scroll = ScrollView(context)
        val col = LinearLayout(context).apply { orientation = VERTICAL; setPadding((8 * d).toInt(), (4 * d).toInt(), (8 * d).toInt(), (8 * d).toInt()) }
        val cols = max(6, (resources.displayMetrics.widthPixels / d / (if (emoji) 46 else 52)).toInt())
        for (g in groups) {
            if (groups.size > 1 || !emoji) col.addView(TextView(context).apply {
                text = g.title; textSize = 12f; setTextColor(palette.secondaryLabel); setPadding((4 * d).toInt(), (10 * d).toInt(), 0, (4 * d).toInt())
            })
            val grid = GridLayout(context).apply { columnCount = cols }
            for (item in g.items) grid.addView(cell(item, emoji))
            col.addView(grid)
        }
        scroll.addView(col); content.addView(scroll)
    }

    private fun max(a: Int, b: Int) = if (a > b) a else b

    private fun cell(item: String, emoji: Boolean): View {
        val combining = item.length == 1 && UnicodeText.isCombining(item[0])
        return TextView(context).apply {
            text = if (combining) "◌$item" else item           // dotted circle shows where a combining mark lands
            textSize = if (emoji) 24f else 20f
            gravity = Gravity.CENTER
            setTextColor(palette.label)
            contentDescription = if (combining) "combining mark $item" else item
            val lp = GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f))
            lp.width = 0; lp.height = (46 * d).toInt()
            layoutParams = lp
            setOnClickListener { listener?.onInsert(item) }
        }
    }

    // ---- clipboard ---------------------------------------------------------------------------------------------------

    private fun showClipboard(history: ClipboardHistory, now: Long) {
        tabs.removeAllViews()
        tabs.addView(TextView(context).apply {
            text = "Clipboard"; textSize = 14f; setTypeface(null, Typeface.BOLD); setTextColor(palette.label)
            gravity = Gravity.CENTER_VERTICAL; setPadding((16 * d).toInt(), 0, 0, 0)
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        content.removeAllViews()
        val col = LinearLayout(context).apply { orientation = VERTICAL; setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt()) }
        val items = history.visible(now)
        col.addView(editToolbar())
        val note = when {
            !history.enabled -> "Clipboard history is off. Turn it on in VaakBoard → Clipboard. Passwords, one-time codes and card numbers are never kept."
            items.isEmpty() -> "Nothing here yet. Copied text appears for ${history.ttlMs / 60000} minutes unless you pin it. Nothing leaves your device."
            else -> null
        }
        note?.let { col.addView(TextView(context).apply { text = it; textSize = 14f; setTextColor(palette.secondaryLabel) }) }
        for (item in items) col.addView(clipRow(item))
        content.addView(ScrollView(context).apply { addView(col) })
    }

    private fun editToolbar() = LinearLayout(context).apply {
        orientation = HORIZONTAL; setPadding(0, 0, 0, (8 * d).toInt())
        for ((label, id) in listOf("Select all" to android.R.id.selectAll, "Cut" to android.R.id.cut, "Copy" to android.R.id.copy, "Paste" to android.R.id.paste)) {
            addView(TextView(context).apply {
                text = label; textSize = 14f; gravity = Gravity.CENTER; setTextColor(palette.label); setTypeface(null, Typeface.BOLD)
                setBackgroundColor(palette.key); contentDescription = label; isClickable = true
                setOnClickListener { listener?.onEditAction(id) }
            }, LayoutParams(0, (44 * d).toInt(), 1f).also { it.setMargins((3 * d).toInt(), 0, (3 * d).toInt(), 0) })
        }
    }

    private fun clipRow(item: ClipboardHistory.Item): View {
        val row = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = (48 * d).toInt() }
        row.addView(TextView(context).apply {
            text = item.text; textSize = 15f; maxLines = 2; ellipsize = TextUtils.TruncateAt.END; setTextColor(palette.label)
            setOnClickListener { listener?.onPaste(item.text) }
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(context).apply {
            text = if (item.pinned) "📌" else "📍"; textSize = 18f; setPadding((12 * d).toInt(), 0, (12 * d).toInt(), 0)
            contentDescription = if (item.pinned) "Unpin" else "Pin"
            setOnClickListener { listener?.onPin(item.text, !item.pinned) }
        })
        return row
    }

    // ---- bottom bar ------------------------------------------------------------------------------------------------------

    private fun bottomBar() = LinearLayout(context).apply {
        orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(palette.stripBackground)
        addView(TextView(context).apply {
            text = "ABC"; textSize = 16f; setTextColor(palette.label); setTypeface(null, Typeface.BOLD); gravity = Gravity.CENTER
            setOnClickListener { listener?.onClose() }; contentDescription = "Back to letters"
        }, LayoutParams((72 * d).toInt(), LayoutParams.MATCH_PARENT))
        for ((label, target, desc) in listOf(Triple("☺", Panel.EMOJI, "Emoji"), Triple("Ω", Panel.SYMBOL_PICKER, "Symbols"), Triple("📋", Panel.CLIPBOARD, "Clipboard"))) {
            addView(TextView(context).apply {
                text = label; textSize = 20f; setTextColor(palette.secondaryLabel); gravity = Gravity.CENTER
                setOnClickListener { listener?.onSwitchPanel(target) }; contentDescription = desc
            }, LayoutParams((56 * d).toInt(), LayoutParams.MATCH_PARENT))
        }
        addView(View(context), LayoutParams(0, 1, 1f))
        addView(TextView(context).apply {
            text = "⌫"; textSize = 20f; setTextColor(palette.label); gravity = Gravity.CENTER
            setOnClickListener { listener?.onBackspace() }; contentDescription = "Delete"
        }, LayoutParams((72 * d).toInt(), LayoutParams.MATCH_PARENT))
    }
}
