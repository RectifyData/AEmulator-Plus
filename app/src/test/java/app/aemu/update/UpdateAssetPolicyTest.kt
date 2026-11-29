package app.aemu.update

import org.junit.Assert.*
import org.junit.Test

class UpdateAssetPolicyTest {
    private val plus = "AEmulator-Plus-0.0.0.2.1-app.aemu.plus.apk"

    @Test fun choosesPlusApkRegardlessOfAssetOrder() {
        assertEquals(plus, listOf(plus, "notes.txt").firstOrNull { UpdateAssetPolicy.matches(it, "app.aemu.plus") })
        assertEquals(plus, listOf("notes.txt", plus).firstOrNull { UpdateAssetPolicy.matches(it, "app.aemu.plus") })
    }
    @Test fun neverMatchesOldSunsetOrCloneApks() {
        assertFalse(UpdateAssetPolicy.matches("AEmulator-Sunset-0.0.0.3-sunset.30-app.aemu.apk", "app.aemu.plus"))
        assertFalse(UpdateAssetPolicy.matches("AEmulator-Sunset-0.0.0.3-sunset.30-app.aemu.clone.apk", "app.aemu.plus"))
    }
    @Test fun otherPackagesNeverMatch() {
        assertFalse(UpdateAssetPolicy.matches(plus, "app.aemu"))
        assertFalse(UpdateAssetPolicy.matches(plus, "app.aemu.clone"))
        assertFalse(UpdateAssetPolicy.matches(plus, "other.app"))
    }
    @Test fun previewVersionsComeFromTheVersionedAsset() {
        assertEquals("0.0.0.3.17.16", UpdateAssetPolicy.releaseVersion("rom-tools-preview-16", "AEmulator-Plus-0.0.0.3.17.16-app.aemu.plus.apk"))
        assertNull(UpdateAssetPolicy.releaseVersion("rom-tools-preview-12", "AEmulator-Plus-ROM-tools.apk"))
        assertNull(UpdateAssetPolicy.releaseVersion("rom-tools-preview-17", "AEmulator-Plus-0.0.0.3.17.16-app.aemu.plus.apk"))
        assertEquals("0.0.0.3.18", UpdateAssetPolicy.releaseVersion("v0.0.0.3.18", plus))
        assertNull(UpdateAssetPolicy.releaseVersion("../../invalid", plus))
    }
    @Test fun picksNewestVersionEvenWhenReleasesAreOutOfOrder() {
        val versions = listOf("0.0.0.3.17.5", "0.0.0.3.17.4", "0.0.0.3.17.16", "0.0.0.3.17.12")
        assertEquals("0.0.0.3.17.16", UpdateAssetPolicy.newest(versions) { it })
        assertEquals("0.0.0.3.17.16", UpdateAssetPolicy.newest(versions.reversed()) { it })
        assertTrue(UpdateAssetPolicy.compareVersions("0.0.0.3.17.10", "0.0.0.3.17.9") > 0)
        assertTrue(UpdateAssetPolicy.compareVersions("v0.0.0.3.18", "0.0.0.3.17.99") > 0)
        assertEquals(0, UpdateAssetPolicy.compareVersions("v0.0.0.3.17", "0.0.0.3.17.0"))
        assertNull(UpdateAssetPolicy.newest(emptyList<String>()) { it })
    }
    @Test fun matchingIsCaseInsensitiveButRequiresExactPackageSuffix() {
        assertTrue(UpdateAssetPolicy.matches(plus.uppercase(), "app.aemu.plus"))
        assertFalse(UpdateAssetPolicy.matches("$plus.zip", "app.aemu.plus"))
        assertFalse(UpdateAssetPolicy.matches("$plus.asc", "app.aemu.plus"))
        assertFalse(UpdateAssetPolicy.matches("prefix-app.aemu.plus.fake.apk", "app.aemu.plus"))
    }
}
