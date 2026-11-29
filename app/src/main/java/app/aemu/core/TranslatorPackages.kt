package app.aemu.core

import android.content.Context
import java.io.File
import java.net.URL
import java.security.MessageDigest
import java.security.DigestInputStream
import javax.net.ssl.HttpsURLConnection

object TranslatorPackages {
    data class Package(val version: String, val revision: String, val digest: String, val bytes: Long) {
        val id = "qemu-kk-$version"
        val title = "Universal ARM32 · $version"
    }

    val catalog = listOf(
        Package("3.15", "161d248256f0c6fb8af488a7d834c3cfc985554f", "273a5cf8c2cb557f8b7021b0735926832b2bc4362f27aebdc85a166db3944911", 4051288L),
        Package("2.7", "481c0e0cbd4353d93f3e84d574061846f353ed9c", "9f8a33ca7da1c9783b2ae7e58d7ae7b6c2acd94208bebc9920d6df61583ec560", 4051288L),
    )

    fun file(ctx: Context, pkg: Package) = File(File(ctx.noBackupFilesDir, "translators"), pkg.id)

    @Synchronized
    fun install(ctx: Context, pkg: Package) {
        require(pkg in catalog)
        val dest = file(ctx, pkg)
        if (dest.isFile && dest.canExecute()) return
        val dir = requireNotNull(dest.parentFile)
        check(dir.isDirectory || dir.mkdirs()) { "Cannot open translator storage" }
        val temp = File.createTempFile("install-", ".tmp", dir)
        val url = "https://raw.githubusercontent.com/somerandomusernam2/AEmulator-Plus/${pkg.revision}/app/src/main/jniLibs/arm64-v8a/libqemu_kk.so"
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
