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

    fun matches(name: String, applicationId: String): Boolean =
        applicationId == PACKAGE && name.endsWith("-$PACKAGE.apk", ignoreCase = true)
}
