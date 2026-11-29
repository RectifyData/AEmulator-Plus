package app.aemu.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.aemu.core.*
import kotlinx.coroutines.*

internal fun translatorLabel(id: String): String = when (id) {
    "" -> "Automatic"
    "libqemu_kk.so", "libqemu_gb.so" -> "Bundled ARM32"
    "libqemu_kk_xperiaplay.so", "libqemu_gb_xperiaplay.so" -> "Bundled relocated mmap"
    LegacyFirmware.API1_TRANSLATOR -> "Bundled Android 1.0–1.1"
    LegacyFirmware.PRE_RELEASE_TRANSLATOR -> "Bundled pre-1.0"
    else -> TranslatorPackages.catalog.firstOrNull { it.id == id }?.title ?: id
}

@Composable
internal fun TranslatorPickerDialog(img: GuestImage, settings: VmSettings,
    onDismiss: () -> Unit, onSelect: (VmSettings) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val paths = remember(img.id) { VmPaths(ctx, img.id) }
    val binder64 = remember(img.id) { BinderProtocol.wants8(paths) }
    val effective = img.copy(settings = settings).effective(binder64)
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val choices = remember(effective, busy) { QemuFallback.choices(effective, paths) }
    val compatible = remember(effective) { TranslatorPackages.catalog.filter { it.supports(effective) } }
    val recommendation = remember(effective) { QemuFallback.recommendation(effective, paths) }
    fun choose(id: String) = onSelect(settings.copy(translatorOverride = id, native32 = id.isEmpty() && settings.native32))
    AlertDialog(onDismissRequest = { if (busy == null) onDismiss() },
        title = { Text("CPU translator") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(img.name, style = MaterialTheme.typography.titleMedium)
            Text("Recommended: $recommendation")
            Text("Changes apply after a full restart. Other builds are not guaranteed boot fixes.", style = MaterialTheme.typography.bodySmall)
            FilledTonalButton(onClick = { choose("") }, enabled = busy == null, modifier = Modifier.fillMaxWidth()) {
                Text(if (settings.translatorOverride.isEmpty()) "Automatic · Selected" else "Apply recommendation (automatic)")
            }
            if (choices.isEmpty() && compatible.isEmpty()) Text("No selectable ARM32 builds for this architecture or engine. Native ARM64 and x86 use their own execution paths.")
            if (settings.translatorOverride.isNotEmpty() && settings.translatorOverride !in choices)
                Text("Saved translator unavailable; automatic execution will be used.", color = MaterialTheme.colorScheme.error)
            choices.filter { id -> compatible.none { it.id == id } }.forEach { id ->
                OutlinedButton(onClick = { choose(id) }, enabled = busy == null, modifier = Modifier.fillMaxWidth()) {
                    Text(translatorLabel(id) + if (settings.translatorOverride == id) " · Selected" else "")
                }
            }
            compatible.forEach { pkg ->
                val installed = pkg.id in choices
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(pkg.title, style = MaterialTheme.typography.titleMedium)
                        Text(pkg.description, style = MaterialTheme.typography.bodySmall)
                        if (busy == pkg.id) LinearProgressIndicator(Modifier.fillMaxWidth())
                        Button(enabled = busy == null, onClick = {
                            if (installed) choose(pkg.id)
                            else {
                                busy = pkg.id; error = null
                                scope.launch {
                                    try {
                                        withContext(Dispatchers.IO) { TranslatorPackages.install(ctx, pkg) }
                                        if (pkg.id in QemuFallback.choices(effective, paths)) choose(pkg.id)
                                        else error = "Build unavailable after installation. Check storage and engine compatibility."
                                    } catch (e: CancellationException) { throw e }
                                    catch (e: Exception) { error = (e.localizedMessage ?: "Installation failed") + ". Check connection and storage, then retry." }
                                    finally { busy = null }
                                }
                            }
                        }, modifier = Modifier.fillMaxWidth()) {
                            Text(when {
                                busy == pkg.id -> "Installing…"
                                installed && settings.translatorOverride == pkg.id -> "Selected"
                                installed -> "Use translator"
                                else -> "Install and use"
                            })
                        }
                    }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        } },
        confirmButton = { TextButton(enabled = busy == null, onClick = onDismiss) { Text("Close") } })
}
