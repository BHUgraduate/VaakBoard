package app.vaakboard.core.unicode

/** Canonical composition (NFC). The only text-normalisation primitive the engine needs from the platform. */
internal expect fun platformNfc(s: String): String

/** Reads a bundled text resource such as `lexicon/hindi.tsv`; null if it is missing. */
interface ResourceProvider { fun readText(path: String): String? }

internal expect fun defaultResourceProvider(): ResourceProvider

/**
 * Where dictionaries and corpora come from. The default reads the platform's bundled resources (the JVM class path,
 * or the app bundle on Apple platforms); a host may replace [provider] before first use, e.g. to load a larger list.
 */
object Resources {
    var provider: ResourceProvider = defaultResourceProvider()
    fun readText(path: String): String = provider.readText(path) ?: ""
}
