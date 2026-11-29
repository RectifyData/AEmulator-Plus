package app.aemu.ui

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.EditText
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import app.aemu.core.TranslatorPackages
import app.aemu.catalog.RomShelf
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class CatalogTools(private val activity: RomCatalogActivity) {
    private val prefs = RomShelf.preferences(activity)
    private val picker = activity.registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) runCatching {
            activity.contentResolver.takePersistableUriPermission(tree,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            prefs.edit().putString("tree", tree.toString()).apply()
        }.onSuccess { toast("Download folder saved") }.onFailure { toast(it.localizedMessage.orEmpty()) }
    }

    private fun toast(message: String) = Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
    private fun choices(title: String, labels: List<String>, select: (Int) -> Unit) {
        AlertDialog.Builder(activity).setTitle(title).setItems(labels.toTypedArray()) { _, index -> select(index) }
            .setNegativeButton(android.R.string.cancel, null).show()
    }
    fun menu() {
        choices("ROM tools", listOf("Downloaded ROMs", "Download location", "Move a ROM to Downloads",
            "Architecture translator catalog", "Compatibility report")) {
            when (it) {
                0 -> downloads()
                1 -> choices("Download location", listOf("Choose folder…", "Use app storage")) { choice ->
                    if (choice == 0) picker.launch(null) else prefs.edit().remove("tree").apply()
                }
                2 -> move()
                3 -> engines()
                4 -> report()
            }
        }
    }

    fun downloads() {
        val entries = RomShelf.entries(activity)
        if (entries.isEmpty()) { toast("No downloaded ROMs yet"); return }
        choices("Import a downloaded ROM", entries.map { it.first }) { index ->
            val uri = entries[index].second
            runCatching {
                activity.contentResolver.openFileDescriptor(uri, "r")?.use { } ?: error("ROM unavailable")
                val intent = Intent(activity, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                if (uri.scheme == "file") intent.putExtra(EXTRA_IMPORT, uri.path)
                else intent.setAction(Intent.ACTION_VIEW).setData(uri)
                activity.startActivity(intent)
                activity.finish()
            }.onFailure { toast(it.localizedMessage ?: "Cannot open this ROM") }
        }
    }

    private fun move() {
        val files = RomShelf.local(activity)
        if (files.isEmpty()) { toast("No ROMs in app storage"); return }
        choices("Move to Downloads/AEmulator", files.map { it.name }) { index ->
            activity.lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) { RomShelf.move(activity, files[index], null) }
                    toast("Moved to Downloads/AEmulator")
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { toast(e.localizedMessage ?: "Move failed") }
            }
        }
    }

    private fun engines() {
        val column = android.widget.LinearLayout(activity).apply {
            orientation = android.widget.LinearLayout.VERTICAL
        }
        for (pkg in TranslatorPackages.catalog) {
            val row = android.widget.Button(activity)
            fun refresh() {
                val installed = TranslatorPackages.file(activity, pkg).canExecute()
                row.text = if (installed) "${pkg.title} · Installed" else "Install ${pkg.title}"
                row.isEnabled = !installed
            }
            refresh()
            row.setOnClickListener {
                row.isEnabled = false
                row.text = "Installing ${pkg.title}…"
                activity.lifecycleScope.launch {
                    try {
                        withContext(Dispatchers.IO) { TranslatorPackages.install(activity, pkg) }
                        toast("Installed. Select this translator in the VM’s settings.")
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) { toast(e.localizedMessage ?: "Installation failed") }
                    finally { refresh() }
                }
            }
            column.addView(row)
        }
        AlertDialog.Builder(activity).setTitle("Architecture translator catalog")
            .setMessage("Optional builds for 32-bit ARM guests using the universal engine. Each VM keeps its own selection.")
            .setView(column).setPositiveButton(android.R.string.ok, null).show()
    }

    private fun report() {
        val name = EditText(activity).apply { hint = "ROM name and version" }
        AlertDialog.Builder(activity).setTitle("Compatibility report").setView(name)
            .setPositiveButton("Choose result") { _, _ ->
                val rom = name.text.toString().trim()
                if (rom.isEmpty()) toast("Enter the ROM name")
                else {
                    val results = listOf("Booted successfully", "Booted with issues", "Boot loop", "Failed to import", "Failed to start")
                    choices("Observed result", results) { index ->
                        val notes = EditText(activity).apply { hint = "Optional details or reproduction steps" }
                        AlertDialog.Builder(activity).setTitle("Report details").setView(notes)
                            .setPositiveButton("Share…") { _, _ ->
                                val version = activity.packageManager.getPackageInfo(activity.packageName, 0).versionName
                                val text = listOf("AEmulator Plus $version", "ROM: $rom", "Observed: ${results[index]}",
                                    "Host: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}",
                                    "Host ABI: ${Build.SUPPORTED_ABIS.joinToString()}", notes.text.toString()).joinToString("\n")
                                activity.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                                    .putExtra(Intent.EXTRA_TEXT, text), "Share compatibility report"))
                            }.setNegativeButton(android.R.string.cancel, null).show()
                    }
                }
            }.setNegativeButton(android.R.string.cancel, null).show()
    }
}
