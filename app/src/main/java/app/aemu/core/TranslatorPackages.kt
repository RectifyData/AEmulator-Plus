package app.aemu.core

import android.content.Context
import java.io.File
import java.net.URL
import java.security.MessageDigest
import java.security.DigestInputStream
import javax.net.ssl.HttpsURLConnection

object TranslatorPackages {
    data class Package(val version: String, val revision: String, val digest: String,
                       val bytes: Long, val binary: String, val family: String) {
        val id = if (family == "Universal ARM32") "qemu-kk-$version" else "$binary-$version"
        val title = "$family · $version"
        val description: String get() = when (family) {
            "Universal ARM32" -> "General-purpose universal-engine ARM32 build. Historical version $version; speed and boot improvements are unverified."
            "ARM32 relocated mmap" -> "Changes the guest memory mapping base to address legacy linker conflicts."
            "Android 1.0–1.1 ARM32" -> "Special framebuffer handling for Android 1.0 and 1.1."
            "Pre-1.0 ARM32" -> "Executable heap support for early pre-release Android runtimes."
            else -> "Experimental translator."
        }
        fun supports(img: GuestImage) = img.arch == GuestArch.ARM && img.engine == Engine.KK && when (binary) {
            LegacyFirmware.API1_TRANSLATOR -> img.api in 1..2
            LegacyFirmware.PRE_RELEASE_TRANSLATOR -> LegacyFirmware.isPreRelease(img.release)
            else -> true
        }
    }

    const val DEFAULT_LIMIT = 10
    val catalog = listOf(
        Package("3.15", "161d248256f0c6fb8af488a7d834c3cfc985554f", "273a5cf8c2cb557f8b7021b0735926832b2bc4362f27aebdc85a166db3944911", 4051288L, "libqemu_kk.so", "Universal ARM32"),
        Package("2.7", "481c0e0cbd4353d93f3e84d574061846f353ed9c", "9f8a33ca7da1c9783b2ae7e58d7ae7b6c2acd94208bebc9920d6df61583ec560", 4051288L, "libqemu_kk.so", "Universal ARM32"),
        Package("124ddff", "124ddff787439ab5d8bd49ec0895a6e8af15b96c", "8fe3c6f31236bb5cd718e26e01bf325528eba7646fe56ec9f0b17c2582f8fd68", 4051288L, "libqemu_kk.so", "Universal ARM32"),
        Package("3cae7ce", "3cae7ce47e4012d650433d419c42b08327a18a4d", "0ba9c4fcad6d929e295e83785d3f26334744ff68ac381045b0ba73a5e87667f8", 4051288L, "libqemu_kk.so", "Universal ARM32"),
        Package("1", "4b5e1663915ec72f26c11d3f0f5eac2022f2ca18", "3cccb712b20f1d43fe4a062b5ca88d4b393339169d59ccb712ccba873f8033cb", 4051288L, "libqemu_kk.so", "Universal ARM32"),
        Package("3.15", "161d248256f0c6fb8af488a7d834c3cfc985554f", "6803d0dae44b1f64e5eea61bf29aca2f8313c5d31f2d0d24dcf5ef2f3f33d029", 4051288L, "libqemu_kk_xperiaplay.so", "ARM32 relocated mmap"),
        Package("2.10", "e393b6a5d7d60729c551a555fb986b22738f6741", "9ff346058ecaa36e58d62176ade9a2293e6a5d4d334a6829ae984e34325a67af", 4051288L, "libqemu_kk_xperiaplay.so", "ARM32 relocated mmap"),
        Package("3.13", "d6394f0b59fb6d7c90c91cb66df9fa0bf9488fa7", "98560a4951a334e35993e7b1120ace7c5ffcc3ef02565374aaf9551522f3b8b3", 4051288L, "libqemu_arm_1.0.so", "Android 1.0–1.1 ARM32"),
        Package("3.13", "d6394f0b59fb6d7c90c91cb66df9fa0bf9488fa7", "b7247de010f5acf99b72f38104888c7317ee7e1ee46ae69b561cd1463ecc9e8b", 4051288L, "libqemu_arm_pre1.0.so", "Pre-1.0 ARM32"),
        Package("3.2", "0655becb9421627d28ae76c6c098e50c296575aa", "273fca53e031f0711ce33e81fbd9bf941bf2cee6b54ddccfebe9b8da93e426fb", 4051288L, "libqemu_arm_pre1.0.so", "Pre-1.0 ARM32"),
    )

    fun file(ctx: Context, pkg: Package) = File(File(ctx.noBackupFilesDir, "translators"), pkg.id)

    @Synchronized
    fun install(ctx: Context, pkg: Package) {
        require(pkg in catalog)
        val dest = file(ctx, pkg)
        if (dest.isFile && dest.canExecute()) return
        val dir = requireNotNull(dest.parentFile)
        check(dir.isDirectory || dir.mkdirs()) { "Cannot open translator storage" }
        // @Synchronized: no other install is running, so any install-*.tmp is left over from a killed process
        dir.listFiles { f -> f.name.startsWith("install-") && f.name.endsWith(".tmp") }?.forEach { it.delete() }
        val temp = File.createTempFile("install-", ".tmp", dir)
        val url = "https://raw.githubusercontent.com/somerandomusernam2/AEmulator-Plus/${pkg.revision}/app/src/main/jniLibs/arm64-v8a/${pkg.binary}"
        val conn = URL(url).openConnection() as HttpsURLConnection
        try {
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
            conn.instanceFollowRedirects = false
            check(conn.responseCode == 200) { "Download failed (HTTP ${conn.responseCode})" }
            val digest = MessageDigest.getInstance("SHA-256")
            DigestInputStream(conn.inputStream, digest).use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(65536)
                    var copied = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        copied += n
                        check(copied <= pkg.bytes) { "Unexpected package size" }
                        output.write(buffer, 0, n)
                    }
                    check(copied == pkg.bytes) { "Incomplete package" }
                    output.fd.sync()
                }
            }
            val hex = digest.digest().joinToString("") { "%02x".format(it) }
            check(hex == pkg.digest) { "Package checksum mismatch" }
            check(temp.setWritable(false, false) && temp.setExecutable(true, true) && temp.renameTo(dest)) {
                "Cannot install translator"
            }
        } finally {
            conn.disconnect()
            temp.delete()
        }
    }
}
