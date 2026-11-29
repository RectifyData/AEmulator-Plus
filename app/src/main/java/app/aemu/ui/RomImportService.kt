package app.aemu.ui

import android.app.*
import android.content.Intent
import android.net.Uri
import android.os.IBinder
import android.os.SystemClock
import app.aemu.R
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect

class RomImportService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val model by lazy { LibraryModel.shared(application) }
    private val manager by lazy { getSystemService(NotificationManager::class.java) }
    private var worker: Job? = null
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (worker?.isActive == true) return START_NOT_STICKY
        val uris = intent?.getParcelableArrayListExtra<Uri>("sources").orEmpty()
        if (uris.isEmpty()) {
            model.importFailed(IllegalArgumentException("No ROM files selected"))
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val temporary = intent?.getBooleanExtra("temporary", false) == true
        try {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "ROM imports", NotificationManager.IMPORTANCE_LOW))
            startForeground(PROGRESS, notification(model.import.value, false))
        } catch (e: Exception) {
            model.importFailed(e)
            stopSelf()
            return START_NOT_STICKY
        }
        manager.cancel(RESULT)
        worker = scope.launch {
            val monitor = launch {
                var last = 0L
                var awaiting = false
                model.import.collect { state ->
                    val now = SystemClock.elapsedRealtime()
                    val choice = state.choice != null
                    if (state.active && (now - last >= 600 || choice != awaiting)) {
                        last = now
                        awaiting = choice
                        runCatching { manager.notify(PROGRESS, notification(state, false)) }
                    }
                }
            }
            try {
                val result = withContext(Dispatchers.IO) { model.performImport(uris, temporary) }
                model.finishImport(result)
                runCatching { manager.notify(RESULT, notification(result, true)) }
            } catch (e: CancellationException) {
                model.importFailed(e); throw e
            } catch (e: Exception) {
                model.importFailed(e)
                runCatching { manager.notify(RESULT, notification(model.import.value, true)) }
            } finally {
                monitor.cancel()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun notification(state: ImportState, finished: Boolean): Notification {
        val open = PendingIntent.getActivity(this, PROGRESS,
            Intent(this, MainActivity::class.java).setAction(OPEN_IMPORT)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val title = when {
            state.error != null -> "ROM import stopped"
            finished -> "ROM imported"
            state.choice != null -> "Choose a partition to continue importing"
            else -> "Importing ROM"
        }
        val detail = when { state.choice != null -> "Tap to select a partition and resume"; state.done != null -> "Tap to open and start " + state.done.name; else -> state.error ?: listOf(state.file, state.step).filter { it.isNotBlank() }.joinToString(" · ") }
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat_vm)
            .setContentTitle(title).setContentText(detail).setContentIntent(open)
            .setOnlyAlertOnce(true).setOngoing(!finished).setAutoCancel(finished)
            .apply { if (state.choice != null || state.done != null) addAction(Notification.Action.Builder(null, if (state.choice != null) "Choose partition" else "Open VM library", open).build()) }
            .apply { if (!finished) setProgress(100, (100 * state.progress.coerceIn(0f, 1f)).toInt(), state.progress < 0) }
            .build()
    }

    override fun onDestroy() {
        if (worker?.isActive == true) model.cancelImport()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val OPEN_IMPORT = "app.aemu.OPEN_IMPORT"
        private const val CHANNEL = "rom_import"
        private const val PROGRESS = 32010
        private const val RESULT = 32011
    }
}
