package com.gymwidget.app

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.gymwidget.app.ui.GymCompanionApp
import com.gymwidget.app.ui.WidgetPinOutcome
import com.gymwidget.app.widget.GymWidgetProvider
import com.gymwidget.core.catalog.StarterCatalog
import com.gymwidget.core.storage.BackupCodec
import com.gymwidget.core.storage.CustomPlanCodec
import java.nio.charset.StandardCharsets

/**
 * Companion activity for widget pinning, starting-day and unit setup, interrupted recovery,
 * workout history inspection, and Storage Access Framework backup export/restore.
 */
class MainActivity : ComponentActivity() {

    private var refreshRevision by mutableIntStateOf(0)
    private var externalBackupMessage by mutableStateOf<String?>(null)
    private var externalPlanMessage by mutableStateOf<String?>(null)

    private val requestNotificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ ->
        // Companion and widget stay functional regardless of notification grant.
    }

    private val createBackupDocument = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val coordinator = GymWidgetApplication.containerFrom(this).coordinator
        runCatching {
            val payload = BackupCodec.exportJson(
                state = coordinator.currentState(),
                exportedAtEpochMillis = System.currentTimeMillis(),
            )
            contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(payload.toByteArray(StandardCharsets.UTF_8))
                stream.flush()
            } ?: error("Unable to open output stream")
        }.onSuccess {
            externalBackupMessage = "Backup file saved."
        }.onFailure { err ->
            externalBackupMessage = "Export failed: ${err.message ?: "unable to write file"}"
        }
    }

    private val openBackupDocument = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val coordinator = GymWidgetApplication.containerFrom(this).coordinator
        runCatching {
            val json = contentResolver.openInputStream(uri)?.use { stream ->
                stream.readBytes().toString(StandardCharsets.UTF_8)
            } ?: error("Unable to read backup file")
            val restored = BackupCodec.restoreState(json)
            coordinator.updateAppState { restored }
            restored
        }.onSuccess { restored ->
            externalBackupMessage =
                "Restored ${restored.completedSessions.size} sessions (${restored.schedule.weightUnit.symbol})."
        }.onFailure { err ->
            externalBackupMessage = "Import failed: ${err.message ?: "invalid backup file"}"
        }
    }

    private val openPlanDocument = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val coordinator = GymWidgetApplication.containerFrom(this).coordinator
        runCatching {
            val json = contentResolver.openInputStream(uri)?.use { stream ->
                stream.readBytes().toString(StandardCharsets.UTF_8)
            } ?: error("Unable to read plan file")
            val plan = CustomPlanCodec.decode(json)
            coordinator.updateAppState { current ->
                CustomPlanCodec.applyToState(plan, current)
            }
            plan
        }.onSuccess { plan ->
            val workoutDays = plan.days.values.count { it != null }
            externalPlanMessage = "Imported '${plan.name}' ($workoutDays workout days)."
        }.onFailure { err ->
            externalPlanMessage = "Plan import failed: ${err.message ?: "invalid JSON file"}"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = GymWidgetApplication.containerFrom(this)
        val alertStore = container.alertPreferences(this)

        val prefs = getSharedPreferences("setup_guide", MODE_PRIVATE)
        val fresh = container.coordinator.currentState() == StarterCatalog.initialAppState()
        if (!fresh) prefs.edit().putBoolean("finished", true).apply()
        setContent {
            GymCompanionApp(
                coordinator = container.coordinator,
                refreshRevision = refreshRevision,
                showGuide = !prefs.getBoolean("finished", false),
                onGuideFinished = { prefs.edit().putBoolean("finished", true).apply() },
                alertPreferencesStore = alertStore,
                onRequestPinWidget = ::requestPinWidget,
                onLaunchExportBackup = {
                    createBackupDocument.launch("gym-widget-backup.json")
                },
                onLaunchImportBackup = {
                    openBackupDocument.launch(arrayOf("application/json", "text/plain"))
                },
                onLaunchImportPlan = {
                    openPlanDocument.launch(arrayOf("application/json", "text/plain"))
                },
                onRequestNotificationPermission = ::maybeRequestPostNotifications,
                externalBackupMessage = externalBackupMessage,
                onClearExternalBackupMessage = { externalBackupMessage = null },
                externalPlanMessage = externalPlanMessage,
                onClearExternalPlanMessage = { externalPlanMessage = null },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        refreshRevision++
        GymWidgetApplication.containerFrom(this).coordinator.refreshSurfaces()
    }

    private fun requestPinWidget(): WidgetPinOutcome {
        val manager = AppWidgetManager.getInstance(this) ?: return WidgetPinOutcome.UNSUPPORTED
        if (!manager.isRequestPinAppWidgetSupported) {
            return WidgetPinOutcome.UNSUPPORTED
        }
        val provider = ComponentName(this, GymWidgetProvider::class.java)
        val requested = manager.requestPinAppWidget(provider, null, null)
        return if (requested) WidgetPinOutcome.REQUESTED else WidgetPinOutcome.UNSUPPORTED
    }

    private fun maybeRequestPostNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
