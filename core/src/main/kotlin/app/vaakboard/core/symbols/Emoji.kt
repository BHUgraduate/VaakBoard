package app.vaakboard.core.symbols

/** Curated emoji by category — all fully-qualified sequences so every platform renders them the same way. */
object Emoji {
    private fun split(s: String) = s.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

    val categories: List<SymbolGroup> = listOf(
        SymbolGroup("Smileys", split("😀 😃 😄 😁 😆 😅 😂 🤣 🙂 😉 😊 😇 🥰 😍 🤩 😘 😋 😛 😜 🤔 🤗 🤭 😐 😶 🙄 😏 😌 😴 😷 🤒 🥵 🥶 😎 🤓 😕 😟 🙁 😮 😲 😳 🥺 😢 😭 😱 😤 😡 🤬 🥳")),
        SymbolGroup("Gestures", split("👍 👎 👏 🙌 🙏 🤝 ✌️ 🤞 🤟 🤘 👌 🤌 👈 👉 👆 👇 ☝️ ✋ 🖐️ 👋 💪 🫶 🤲 ✍️")),
        SymbolGroup("Hearts", split("❤️ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 💔 ❣️ 💕 💞 💓 💗 💖 💘 💝")),
        SymbolGroup("Sacred & culture", split("🕉️ 🙏 📿 🪔 🛕 🔱 ☸️ ☮️ 🌸 🪷 🌼 🐚 🐘 🐄 🦚 🏹 🪕 🥁 📜 📖 🪘")),
        SymbolGroup("Nature", split("🌞 🌝 🌙 ⭐ 🌟 ✨ ⚡ 🔥 🌈 ☀️ ☁️ ⛅ 🌧️ ❄️ 🌊 🌳 🌲 🌴 🌱 🍀 🍁 🌺 🌻 🌹")),
        SymbolGroup("Food", split("🍎 🍌 🍇 🍉 🥭 🍊 🍋 🥥 🍚 🍛 🍲 🥘 🫓 🥛 ☕ 🍵 🍰 🍪 🍫 🍬")),
        SymbolGroup("Travel", split("🚗 🚕 🚌 🚲 🛺 🚂 ✈️ 🚀 🏠 🏫 🏥 🏛️ 🕌 ⛪ 🌆 🗺️ ⛰️ 🏖️")),
        SymbolGroup("Objects", split("📱 💻 ⌨️ 🖊️ ✏️ 📚 📝 📅 📌 📎 🔒 🔑 💡 🔔 🎁 🎉 🎶 📷 🎓 ⏰")),
        SymbolGroup("Symbols", split("✅ ❌ ⚠️ ❓ ❗ ➕ ➖ ✔️ ➡️ ⬅️ ⬆️ ⬇️ 🔴 🟢 🔵 ⚪ ♻️ 💯")),
    )
}
