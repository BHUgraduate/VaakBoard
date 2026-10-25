package app.vaakboard.core.unicode

import java.text.Normalizer

internal actual fun platformNfc(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFC)

internal actual fun defaultResourceProvider(): ResourceProvider = object : ResourceProvider {
    private val loader = ResourceProvider::class.java.classLoader
    override fun readText(path: String): String? = loader.getResourceAsStream(path)?.use { String(it.readBytes(), Charsets.UTF_8) }
}
