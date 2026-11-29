package app.aemu.update

/** Sunset modification, 2026-10-02: never cross-install distribution variants.
 * Modified for AEmulator Plus, 2026-10-04: single package, app.aemu.plus; no clone. GPL-3.0; see NOTICE.md. */
object UpdateAssetPolicy {
    const val PACKAGE = "app.aemu.plus"

    private val numericVersion = Regex("[0-9]+(?:\\.[0-9]+)+")
    private val previewTag = Regex("rom-tools-preview-([0-9]+)")
    private val previewAsset = Regex("AEmulator-Plus-([0-9]+(?:\\.[0-9]+)+)-app\\.aemu\\.plus\\.apk", RegexOption.IGNORE_CASE)

    fun releaseVersion(tag: String, asset: String): String? {
        val run = previewTag.matchEntire(tag)?.groupValues?.get(1)
        if (run != null) {
            val version = previewAsset.matchEntire(asset)?.groupValues?.get(1) ?: return null
            return version.takeIf { it.substringAfterLast('.') == run }
        }
        return tag.removePrefix("v").removePrefix("V").takeIf { numericVersion.matches(it) }
    }

    fun compareVersions(left: String, right: String): Int {
        fun parts(value: String) = value.trim().removePrefix("v").removePrefix("V")
            .split('.').map { it.takeWhile(Char::isDigit).trimStart('0') }
        val a = parts(left)
        val b = parts(right)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { "" }
            val y = b.getOrElse(i) { "" }
            val length = x.length.compareTo(y.length)
            if (length != 0) return length
            val digits = x.compareTo(y)
            if (digits != 0) return digits
        }
        return 0
    }

    fun <T> newest(candidates: Iterable<T>, version: (T) -> String): T? =
        candidates.maxWithOrNull(Comparator { a, b -> compareVersions(version(a), version(b)) })

    fun matches(name: String, applicationId: String): Boolean =
        applicationId == PACKAGE && name.endsWith("-$PACKAGE.apk", ignoreCase = true)
}
