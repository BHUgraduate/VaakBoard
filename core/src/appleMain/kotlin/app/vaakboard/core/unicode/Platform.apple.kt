@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package app.vaakboard.core.unicode

import platform.Foundation.NSBundle
import platform.Foundation.NSFileManager
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.precomposedStringWithCanonicalMapping
import platform.Foundation.stringWithContentsOfFile

internal actual fun platformNfc(s: String): String = NSString.create(string = s).precomposedStringWithCanonicalMapping

/**
 * Dictionaries are copied into the app/extension bundle as folders (`lexicon/`, `corpus/`) by the Xcode project.
 * `VAAKBOARD_RESOURCES` (a directory) overrides the bundle — used by the native unit tests, which have no app bundle.
 */
internal actual fun defaultResourceProvider(): ResourceProvider = object : ResourceProvider {
    override fun readText(path: String): String? {
        val roots = listOfNotNull(NSProcessInfo.processInfo.environment["VAAKBOARD_RESOURCES"] as? String, NSBundle.mainBundle.bundlePath)
        for (root in roots) {
            val full = "$root/$path"
            if (NSFileManager.defaultManager.fileExistsAtPath(full)) return NSString.stringWithContentsOfFile(full, NSUTF8StringEncoding, null)
        }
        return null
    }
}
