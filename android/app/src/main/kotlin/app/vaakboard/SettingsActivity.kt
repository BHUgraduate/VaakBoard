package app.vaakboard

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.AdapterView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import app.vaakboard.core.session.InputMode
import app.vaakboard.core.settings.KeyboardSettings
import app.vaakboard.core.settings.SettingKind
import app.vaakboard.core.settings.SettingsSchema

/**
 * Onboarding + Settings in one screen. Onboarding is three steps (enable → switch → try it) and disappears once done;
 * every setting row is generated from [SettingsSchema], so the screen can never drift from what the keyboard supports.
 */
class SettingsActivity : Activity() {
    private lateinit var store: Store
    private lateinit var settings: KeyboardSettings
    private lateinit var column: LinearLayout
    private val d get() = resources.displayMetrics.density

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        settings = store.loadSettings()
        title = getString(R.string.app_name)
    }

    override fun onResume() { super.onResume(); setContentView(build()) }

    private fun build(): ScrollView {
        val scroll = ScrollView(this)
        column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(p(16), p(16), p(16), p(32)) }
        scroll.addView(column, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        column.addView(text("VaakBoard", 28f, bold = true))
        column.addView(text("वाक् → विचार → लेखन", 15f, secondary = true))
        onboarding()
        for (cat in SettingsSchema.categories) {
            column.addView(text(cat, 13f, bold = true, secondary = true).also { it.setPadding(0, p(24), 0, p(6)) })
            for (item in SettingsSchema.items.filter { it.category == cat }) column.addView(row(item))
            if (cat == "Privacy") column.addView(text(PRIVACY_TEXT, 13f, secondary = true))
        }
        return scroll
    }

    // ---- onboarding -------------------------------------------------------------------------------------------------------

    private fun onboarding() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        val selected = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.startsWith("$packageName/") == true
        if (enabled && selected && store.onboardingDismissed) return
        column.addView(text("Get started", 13f, bold = true, secondary = true).also { it.setPadding(0, p(20), 0, p(6)) })
        column.addView(step("1  Enable VaakBoard", if (enabled) "Done ✓" else "Open keyboard settings") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        })
        column.addView(step("2  Switch to VaakBoard", if (selected) "Done ✓" else "Choose keyboard") { imm.showInputMethodPicker() })
        column.addView(text("3  Try it", 15f, bold = true).also { it.setPadding(0, p(12), 0, 0) })
        column.addView(EditText(this).apply {
            hint = "Type:  namaste mera naam abhishek hai"
            minLines = 2
        })
        column.addView(text("Then try: hold  a  for ā · type  dharmakshetre kurukshetre  in Sanskrit mode · slide on the space bar to move the cursor. " +
            "Your typing stays on this device — VaakBoard has no internet access at all.", 13f, secondary = true))
        if (enabled && selected) column.addView(Button(this).apply { text = "Hide this guide"; setOnClickListener { store.onboardingDismissed = true; setContentView(build()) } })
    }

    private fun step(title: String, action: String, onClick: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        addView(text(title, 15f, bold = true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(Button(context).apply { text = action; setOnClickListener { onClick() } })
    }

    // ---- generated settings rows ---------------------------------------------------------------------------------------------

    private fun row(item: app.vaakboard.core.settings.SettingItem): android.view.View {
        val map = settings.toMap()
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, p(8), 0, p(8)) }
        when (item.kind) {
            SettingKind.TOGGLE -> {
                box.addView(Switch(this).apply {
                    text = item.title; isChecked = map[item.key] == "true"; textSize = 16f
                    setOnCheckedChangeListener { _, on -> put(item.key, on.toString()) }
                })
                if (item.summary.isNotEmpty()) box.addView(text(item.summary, 13f, secondary = true))
            }
            SettingKind.CHOICE -> {
                box.addView(text(item.title, 16f))
                if (item.key == "enabledModes") {
                    val enabled = settings.enabledModes
                    for (m in InputMode.entries) box.addView(CheckBox(this).apply {
                        text = "${m.label}  ${m.nativeLabel}"; isChecked = m in enabled
                        setOnCheckedChangeListener { _, _ ->
                            val now = InputMode.entries.filter { mode -> (box.findViewWithTag<CheckBox>(mode.name))?.isChecked == true }
                            if (now.isNotEmpty()) put("enabledModes", now.joinToString(",") { it.name })
                        }
                        tag = m.name
                    })
                } else {
                    box.addView(Spinner(this).apply {
                        adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, item.choices)
                        setSelection(item.choices.indexOf(map[item.key]).coerceAtLeast(0))
                        onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                            override fun onItemSelected(p: AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) {
                                if (item.choices[pos] != map[item.key]) put(item.key, item.choices[pos])
                            }
                            override fun onNothingSelected(p: AdapterView<*>?) {}
                        }
                    })
                }
                if (item.summary.isNotEmpty()) box.addView(text(item.summary, 13f, secondary = true))
            }
            SettingKind.SLIDER -> {
                val value = map[item.key]?.toFloatOrNull() ?: item.min
                val label = text("${item.title}: ${format(value)}", 16f)
                box.addView(label)
                box.addView(SeekBar(this).apply {
                    max = 100; progress = ((value - item.min) / (item.max - item.min) * 100).toInt().coerceIn(0, 100)
                    setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                            val v = item.min + (item.max - item.min) * p / 100f
                            label.text = "${item.title}: ${format(v)}"
                            if (fromUser) put(item.key, if (item.key.endsWith("Ms") || item.key.endsWith("Minutes")) v.toInt().toString() else v.toString())
                        }
                        override fun onStartTrackingTouch(s: SeekBar) {}
                        override fun onStopTrackingTouch(s: SeekBar) {}
                    })
                })
            }
            SettingKind.ACTION -> box.addView(Button(this).apply { text = item.title; setOnClickListener { action(item.key) } })
        }
        return box
    }

    private fun format(v: Float) = if (v >= 10f) v.toInt().toString() else "%.2f".format(v)

    private fun put(key: String, value: String) {
        val m = settings.toMap().toMutableMap(); m[key] = value
        settings = KeyboardSettings.fromMap(m)
        store.saveSettings(settings)
    }

    // ---- actions ----------------------------------------------------------------------------------------------------------------------

    private fun action(key: String) {
        when (key) {
            "clearLearned" -> confirm("Erase everything VaakBoard has learned from your typing? Words you added yourself are kept.") {
                val dict = store.loadDictionary(); dict.clearLearned(); store.saveDictionary(dict); store.markDictionaryDirty()
                toast("Learned words erased")
            }
            "dictionary" -> dictionaryDialog()
            "about" -> AlertDialog.Builder(this).setTitle("VaakBoard 0.1.0").setMessage(ABOUT_TEXT).setPositiveButton("OK", null).show()
        }
    }

    private fun dictionaryDialog() {
        val dict = store.loadDictionary()
        val words = dict.allWords().map { it.first }
        AlertDialog.Builder(this).setTitle("Personal dictionary (${words.size} words)")
            .setItems(arrayOf("Add a word…", "View / remove words…", "Export to file…", "Import from file…")) { _, which ->
                when (which) {
                    0 -> prompt("Add a word, name or term") { w -> dict.addWord(w); store.saveDictionary(dict); store.markDictionaryDirty(); toast("Added") }
                    1 -> AlertDialog.Builder(this).setTitle("Tap a word to remove it")
                        .setItems(words.take(300).toTypedArray()) { _, i -> dict.removeWord(words[i]); store.saveDictionary(dict); store.markDictionaryDirty(); toast("Removed") }
                        .setNegativeButton("Close", null).show()
                    2 -> startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/tab-separated-values").putExtra(Intent.EXTRA_TITLE, "vaakboard-dictionary.tsv"), REQ_EXPORT)
                    3 -> startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_IMPORT)
                }
            }.setNegativeButton("Close", null).show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri: Uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        try {
            val dict = store.loadDictionary()
            when (requestCode) {
                REQ_EXPORT -> contentResolver.openOutputStream(uri)?.use { it.write(dict.exportTsv().toByteArray(Charsets.UTF_8)) }
                REQ_IMPORT -> {
                    val n = contentResolver.openInputStream(uri)?.use { dict.importTsv(String(it.readBytes(), Charsets.UTF_8)) } ?: 0
                    store.saveDictionary(dict); store.markDictionaryDirty(); toast("Imported $n entries")
                }
            }
        } catch (e: Exception) { toast("That didn't work — nothing was changed") }
    }

    // ---- small helpers ---------------------------------------------------------------------------------------------------------------------

    private fun p(dp: Int) = (dp * d).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun text(s: String, size: Float, bold: Boolean = false, secondary: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; if (bold) setTypeface(null, android.graphics.Typeface.BOLD); if (secondary) alpha = 0.7f
    }
    private fun confirm(msg: String, ok: () -> Unit) = AlertDialog.Builder(this).setMessage(msg)
        .setPositiveButton("Erase") { _, _ -> ok() }.setNegativeButton("Cancel", null).show()
    private fun prompt(title: String, ok: (String) -> Unit) {
        val input = EditText(this)
        AlertDialog.Builder(this).setTitle(title).setView(input)
            .setPositiveButton("Add") { _, _ -> input.text.toString().trim().takeIf { it.isNotEmpty() }?.let(ok) }
            .setNegativeButton("Cancel", null).show()
    }

    companion object {
        private const val REQ_EXPORT = 1
        private const val REQ_IMPORT = 2
        private const val PRIVACY_TEXT = "VaakBoard has no internet permission, so nothing you type can leave this device. " +
            "Learning is off in password, e-mail, URL and number fields, and in incognito editors. Voice typing uses your device's own speech service."
        private const val ABOUT_TEXT = "VaakBoard — the keyboard for writing Hindi and Sanskrit naturally.\n\n" +
            "No network access. No analytics. Your personal dictionary stays in this app's private storage and is excluded from backups.\n\n" +
            "Word lists: see docs/DICTIONARIES.md for sources and licences."
    }
}
