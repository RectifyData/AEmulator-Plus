package app.aemu.catalog

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import java.io.File

object RomShelf {
    fun preferences(ctx: Context) = ctx.getSharedPreferences("rom-shelf", Context.MODE_PRIVATE)
    fun local(ctx: Context) = listOf(RomDownloader.downloadsDir(ctx), File(ctx.filesDir, "downloads"))
        .distinct().flatMap { it.listFiles().orEmpty().toList() }
        .filter { it.isFile && !it.name.endsWith(".part") }.sortedBy { it.name.lowercase() }

    fun entries(ctx: Context): List<Pair<String, Uri>> {
        val saved = preferences(ctx).all.filterKeys { it.startsWith("rom:") }
            .map { it.value.toString() to Uri.parse(it.key.removePrefix("rom:")) }
        return (local(ctx).map { it.name to Uri.fromFile(it) } + saved).sortedBy { it.first.lowercase() }
    }

    private fun exists(ctx: Context, uri: Uri): Boolean =
        if (uri.scheme == "file") File(uri.path.orEmpty()).isFile
        else runCatching { ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false }.getOrDefault(false)

    /** Deletes a ROM listed by [entries] and forgets it. An entry whose file is already gone is simply dropped. */
    @Synchronized
    fun delete(ctx: Context, uri: Uri) {
        val resolver = ctx.contentResolver
        val deleted = runCatching {
            when {
                uri.scheme == "file" -> File(checkNotNull(uri.path)).delete()
                DocumentsContract.isDocumentUri(ctx, uri) -> DocumentsContract.deleteDocument(resolver, uri)
                else -> resolver.delete(uri, null, null) > 0
            }
        }.getOrDefault(false)
        check(deleted || !exists(ctx, uri)) { "Could not delete the ROM." }
        preferences(ctx).edit().remove("rom:$uri").commit()
    }

    @Synchronized
    fun move(ctx: Context, file: File, tree: Uri?): Uri {
        check(file.isFile) { "The source ROM is no longer available." }
        val resolver = ctx.contentResolver
        val media = tree == null && Build.VERSION.SDK_INT >= 29
        val dest = when {
            tree != null -> {
                val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
                DocumentsContract.createDocument(resolver, parent, "application/octet-stream", file.name)
            }
            Build.VERSION.SDK_INT >= 29 -> resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/AEmulator/")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            })
            else -> {
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "AEmulator")
                check(dir.isDirectory || dir.mkdirs()) { "Cannot create Downloads/AEmulator. Check storage access." }
                var candidate = File(dir, file.name)
                var index = 1
                while (!candidate.createNewFile()) {
                    check(index <= 10000) { "Too many matching filenames. Choose another folder." }
                    candidate = File(dir, "${index++}-${file.name}")
                }
                Uri.fromFile(candidate)
            }
        } ?: error("Could not create the destination file.")
        try {
            val count = file.inputStream().use { input ->
                checkNotNull(resolver.openOutputStream(dest)).use { output -> input.copyTo(output) }
            }
            check(count == file.length()) { "Copy was incomplete." }
            if (media && Build.VERSION.SDK_INT >= 29) check(resolver.update(dest, ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }, null, null) == 1)
            check(preferences(ctx).edit().putString("rom:$dest", file.name).commit())
        } catch (e: Exception) {
            runCatching {
                when {
                    tree != null -> DocumentsContract.deleteDocument(resolver, dest)
                    media -> resolver.delete(dest, null, null)
                    else -> File(checkNotNull(dest.path)).delete()
                }
            }
            throw e
        }
        // The destination is verified and indexed even if the original cannot be removed.
        file.delete()
        return dest
    }
}
