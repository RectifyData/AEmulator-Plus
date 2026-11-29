package app.aemu.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.aemu.catalog.RomShelf
import app.aemu.core.TranslatorPackages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val sections = linkedMapOf(
    "downloads" to "Downloaded ROMs", "location" to "Storage",
    "move" to "Move to Downloads", "translators" to "CPU translators",
    "report" to "Compatibility report", "root" to "Root diagnostics"
)

@Composable
internal fun RomToolsScreen(page: String, navigate: (String) -> Unit, images: List<app.aemu.core.GuestImage> = emptyList(), onTranslator: (app.aemu.core.GuestImage) -> Unit = {}, importRom: (Uri) -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember(ctx) { RomShelf.preferences(ctx) }
    val scope = rememberCoroutineScope()
    var revision by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var message by remember(page) { mutableStateOf("") }
    var deleteFor by remember { mutableStateOf<Pair<String, Uri>?>(null) }
    fun runOperation(success: String, operation: () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { operation() }
                message = success
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { message = (e.localizedMessage ?: "Operation failed") + ". Check storage permissions and free space, then retry." }
            finally { busy = false; revision++ }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) try {
            ctx.contentResolver.takePersistableUriPermission(tree,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            prefs.edit().putString("tree", tree.toString()).putBoolean("location_confirmed", true).apply()
            revision++
        } catch (e: SecurityException) { message = e.localizedMessage.orEmpty() }
    }
    deleteFor?.let { (name, uri) -> AlertDialog(onDismissRequest = { deleteFor = null }, title = { Text("Delete ROM?") }, text = { Text("Permanently delete $name from downloads? Imported VMs are not removed.") }, confirmButton = { TextButton(onClick = { deleteFor = null; runOperation("Deleted $name") { RomShelf.delete(ctx, uri) } }) { Text("Delete") } }, dismissButton = { TextButton(onClick = { deleteFor = null }) { Text("Cancel") } }) }
    Scaffold(topBar = {
        LargeFlexibleTopAppBar(title = { Text(sections[page] ?: "ROM tools") }, navigationIcon = {
            if (page != "tools" && page != "translators") IconButton(onClick = { navigate("tools") }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to ROM tools")
            }
        })
    }, contentWindowInsets = WindowInsets(0, 0, 0, 0)) { padding ->
        key(page) {
            LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (busy) item { LinearWavyProgressIndicator(Modifier.fillMaxWidth()) }
                if (message.isNotBlank()) item { Text(message) }
                when (page) {
                    "downloads" -> {
                        val entries = RomShelf.entries(ctx)
                        if (entries.isEmpty()) item { Text("No downloaded ROMs yet.") }
                        items(entries) { (name, uri) ->
                            ElevatedCard(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp)) {
                                    Text(name, style = MaterialTheme.typography.titleMedium)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(onClick = { importRom(uri) }) { Text("Import") }
                                        TextButton(enabled = !busy, onClick = {
                                            deleteFor = name to uri
                                        }) { Text("Delete") }
                                    }
                                }
                            }
                        }
                    }
                    "move" -> {
                        val files = RomShelf.local(ctx)
                        if (files.isEmpty()) item { Text("No ROMs in app storage.") }
                        items(files) { file -> ToolCard(file.name, "Move to Downloads/AEmulator", !busy) {
                            runOperation("Moved ${file.name}") { RomShelf.move(ctx, file, null) }
                        } }
                    }
                    "location" -> item {
                        val path = remember(revision) { prefs.getString("tree", null)?.let {
                            android.provider.DocumentsContract.getTreeDocumentId(Uri.parse(it))
                        } ?: "App storage" }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(path, style = MaterialTheme.typography.titleMedium)
                            Button(onClick = { picker.launch(null) }) { Text("Choose folder") }
                            TextButton(onClick = { prefs.edit().remove("tree").putBoolean("location_confirmed", true).apply(); revision++ }) { Text("Use app storage") }
                            FilledTonalButton(onClick = { navigate("move") }) { Text("Move existing ROMs to Downloads") }
                        }
                    }
                    "translators" -> {
                        item { Text("Choose a translator for a VM or install a build.", style = MaterialTheme.typography.titleMedium) }
                        if (images.isEmpty()) item { Text("Import a VM first to select its translator.") }
                        items(images, key = { "vm-" + it.id }) { img -> ToolCard(img.name, translatorLabel(img.settings.translatorOverride)) { onTranslator(img) } }
                        item { HorizontalDivider(); Text("Available builds", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.headlineSmall) }
                        items(TranslatorPackages.catalog.take(TranslatorPackages.DEFAULT_LIMIT)) { pkg ->
                        val installed = remember(revision, pkg) { TranslatorPackages.file(ctx, pkg).canExecute() }
                        ElevatedCard(Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(pkg.title, style = MaterialTheme.typography.titleMedium)
                                    Text(pkg.description, style = MaterialTheme.typography.bodySmall)
                                }
                                Button(enabled = !installed && !busy, onClick = {
                                    runOperation("Select the installed translator in VM settings.") { TranslatorPackages.install(ctx, pkg) }
                                }) { Text(if (installed) "Installed" else "Install") }
                            }
                        }
                    }
                    }
                    "root" -> item { RootDiagnostics() }
                    "report" -> item { CompatibilityReportForm() }
                    else -> {
                        item { ToolCard("Browse firmware catalog", "Community ROMs and saved additions") { ctx.startActivity(Intent(ctx, RomCatalogActivity::class.java)) } }
                        items(sections.keys.filter { it != "translators" && it != "move" }) { id -> ToolCard(sections.getValue(id)) { navigate(id) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolCard(title: String, action: String? = null, enabled: Boolean = true, onClick: () -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (action != null) Text(action, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun CompatibilityReportForm() {
    val ctx = LocalContext.current
    var name by rememberSaveable { mutableStateOf("") }
    var result by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(name, { name = it }, label = { Text("ROM name and version") }, singleLine = true)
        Box {
            FilledTonalButton(onClick = { expanded = true }) { Text(result.ifEmpty { "Choose boot result" }) }
            DropdownMenu(expanded, { expanded = false }) {
                for (option in listOf("Booted successfully", "Booted with issues", "Boot loop", "Failed to import", "Failed to start"))
                    DropdownMenuItem(text = { Text(option) }, onClick = { result = option; expanded = false })
            }
        }
        OutlinedTextField(notes, { notes = it }, label = { Text("Optional details") })
        Button(enabled = name.isNotBlank() && result.isNotEmpty(), onClick = {
            val version = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
            val report = listOf("AEmulator Plus $version", "ROM: ${name.trim()}", "Observed: $result",
                "Host: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}",
                "Host ABI: ${Build.SUPPORTED_ABIS.joinToString()}", notes.trim()).joinToString("\n")
            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, report), "Share compatibility report"))
        }) { Text("Share report") }
    }
}

@Composable
private fun RootDiagnostics() {
    val scope = rememberCoroutineScope()
    var output by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    fun inspect(command: String) {
        busy = true
        output = ""
        scope.launch {
            try {
                output = withContext(Dispatchers.IO) { rootDiagnostic(command) }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { output = e.localizedMessage ?: "Root access unavailable" }
            finally { busy = false }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("These checks read the host device. Your root manager may ask for access.")
        FilledTonalButton(enabled = !busy, onClick = { inspect("dmesg | tail -n 60 | cut -c 1-240") }) {
            Text("Read recent kernel messages")
        }
        FilledTonalButton(enabled = !busy, onClick = {
            inspect("for n in /dev/kvm /dev/uinput /dev/binder /dev/hwbinder /dev/vndbinder; do if test -e \"\$n\"; then ls -lZ \"\$n\"; else echo \"\$n missing\"; fi; done")
        }) { Text("Inspect VM device nodes") }
        if (busy) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
        if (output.isNotBlank()) androidx.compose.foundation.text.selection.SelectionContainer { Text(output) }
    }
}

private fun rootDiagnostic(command: String): String {
    val process = try {
        ProcessBuilder("su", "-c", "test \"\$(id -u)\" = 0 || exit 1\n$command")
            .redirectErrorStream(true).start()
    } catch (e: java.io.IOException) {
        throw java.io.IOException("Host root is unavailable. A working su provider is required.", e)
    }
    val reader = java.util.concurrent.FutureTask<String> {
        process.inputStream.bufferedReader().use { it.readText().trim() }
    }
    kotlin.concurrent.thread(isDaemon = true) { reader.run() }
    try {
        process.outputStream.close()
        check(process.waitFor(30, java.util.concurrent.TimeUnit.SECONDS)) { "Root request timed out." }
        val text = reader.get(3, java.util.concurrent.TimeUnit.SECONDS)
        check(process.exitValue() == 0) { text.ifBlank { "Root access denied or diagnostic failed." } }
        return text.ifBlank { "No records available." }
    } finally {
        process.destroyForcibly()
        process.inputStream.close()
        reader.cancel(true)
    }
}
