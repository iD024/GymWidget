package com.gymwidget.app.data

import android.content.Context
import com.gymwidget.app.AppContainer
import com.gymwidget.app.notification.RestNotificationManager
import com.gymwidget.app.receiver.AlarmManagerRestScheduler
import com.gymwidget.app.widget.GymWidgetProvider
import com.gymwidget.core.catalog.StarterCatalog
import com.gymwidget.core.engine.ActionRejectionReason
import com.gymwidget.core.engine.RestTimerEffect
import com.gymwidget.core.engine.RestTimerMath
import com.gymwidget.core.engine.WorkoutAction
import com.gymwidget.core.engine.WorkoutEngine
import com.gymwidget.core.model.AppState
import com.gymwidget.core.model.SessionStatus
import com.gymwidget.core.model.WidgetCardState
import com.gymwidget.core.storage.JsonFileWorkoutStore
import com.gymwidget.core.storage.WorkoutStore
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

fun interface WidgetSurfaceBridge {
    fun refreshAll(state: AppState, nowEpochMillis: Long)
}

fun interface NotificationSurfaceBridge {
    fun sync(state: AppState, nowEpochMillis: Long)
}

interface RestAlarmBridge {
    fun scheduleRestEnd(restEndEpochMillis: Long)
    fun cancelRestEnd()
}

data class DispatchOutcome(
    val applied: Boolean,
    val state: AppState,
    val rejectionReason: ActionRejectionReason? = null,
    val restTimerEffect: RestTimerEffect = RestTimerEffect.None,
)

/**
 * Coordinates synchronous persistence, idempotent action handling, alarm scheduling, and surface refreshes.
 */
class AndroidWorkoutCoordinator(
    private val store: WorkoutStore,
    private val processedTokenStore: ProcessedTokenStore? = null,
    private val engine: WorkoutEngine = WorkoutEngine(),
    private val widgetBridge: WidgetSurfaceBridge = WidgetSurfaceBridge { _, _ -> },
    private val notificationBridge: NotificationSurfaceBridge = NotificationSurfaceBridge { _, _ -> },
    private val restAlarmBridge: RestAlarmBridge = object : RestAlarmBridge {
        override fun scheduleRestEnd(restEndEpochMillis: Long) {}
        override fun cancelRestEnd() {}
    },
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val zoneProvider: () -> ZoneId = { ZoneId.systemDefault() },
) {
    private val lock = Any()
    private var cachedState: AppState? = null

    fun currentState(): AppState = synchronized(lock) {
        loadOrInitLocked()
    }

    fun currentZone(): ZoneId = zoneProvider()

    fun currentDate(): LocalDate =
        Instant.ofEpochMilli(clock()).atZone(zoneProvider()).toLocalDate()

    fun currentCardState(nowEpochMillis: Long = clock()): WidgetCardState {
        val state = currentState()
        return engine.projectCardState(state, nowEpochMillis, zoneProvider())
    }

    fun dispatch(
        action: WorkoutAction,
        nowEpochMillis: Long = clock(),
    ): DispatchOutcome {
        val outcome: DispatchOutcome
        synchronized(lock) {
            val state = loadOrInitLocked()
            if (action.actionToken.isBlank()) {
                return DispatchOutcome(
                    applied = false,
                    state = state,
                    rejectionReason = ActionRejectionReason.INVALID_ACTION,
                )
            }
            if (processedTokenStore?.contains(action.actionToken) == true) {
                return DispatchOutcome(
                    applied = false,
                    state = state,
                    rejectionReason = ActionRejectionReason.DUPLICATE_TOKEN,
                )
            }

            val result = engine.reduce(state, action, nowEpochMillis, zoneProvider())
            if (!result.applied) {
                return DispatchOutcome(
                    applied = false,
                    state = result.state,
                    rejectionReason = result.rejectionReason,
                    restTimerEffect = result.restTimerEffect,
                )
            }

            // Persist atomically before notifying any UI surface or alarm scheduler.
            store.save(result.state)
            cachedState = result.state
            processedTokenStore?.record(action.actionToken)
            outcome = DispatchOutcome(
                applied = true,
                state = result.state,
                rejectionReason = null,
                restTimerEffect = result.restTimerEffect,
            )
        }

        applyTimerEffect(outcome.restTimerEffect)
        refreshBridges(outcome.state, nowEpochMillis)
        return outcome
    }

    fun syncIfRestElapsed(nowEpochMillis: Long = clock()): Boolean {
        val active = currentState().activeSession ?: return false
        val restEnd = active.restEndEpochMillis ?: return false
        if (active.status != SessionStatus.RESTING || !RestTimerMath.isRestComplete(restEnd, nowEpochMillis)) {
            return false
        }
        return dispatch(WorkoutAction.SyncRestTimer(), nowEpochMillis).applied
    }

    fun refreshSurfaces(nowEpochMillis: Long = clock()) {
        if (syncIfRestElapsed(nowEpochMillis)) {
            return
        }
        val state = currentState()
        val active = state.activeSession
        if (active?.status == SessionStatus.RESTING && active.restEndEpochMillis != null) {
            restAlarmBridge.scheduleRestEnd(active.restEndEpochMillis!!)
        }
        refreshBridges(state, nowEpochMillis)
    }

    fun updateAppState(
        nowEpochMillis: Long = clock(),
        transform: (AppState) -> AppState,
    ): AppState {
        val previous: AppState
        val updated: AppState
        synchronized(lock) {
            previous = loadOrInitLocked()
            updated = transform(previous)
            store.save(updated)
            cachedState = updated
        }

        val prevResting = previous.activeSession?.status == SessionStatus.RESTING
        val nextActive = updated.activeSession
        when {
            nextActive?.status == SessionStatus.RESTING && nextActive.restEndEpochMillis != null -> {
                val restEnd = nextActive.restEndEpochMillis!!
                if (RestTimerMath.isRestComplete(restEnd, nowEpochMillis)) {
                    restAlarmBridge.cancelRestEnd()
                } else {
                    restAlarmBridge.scheduleRestEnd(restEnd)
                }
            }
            prevResting -> restAlarmBridge.cancelRestEnd()
        }
        refreshBridges(updated, nowEpochMillis)
        return updated
    }

    private fun loadOrInitLocked(): AppState {
        cachedState?.let { return it }
        val loaded = store.load() ?: StarterCatalog.initialAppState()
        cachedState = loaded
        return loaded
    }

    private fun applyTimerEffect(effect: RestTimerEffect) {
        when (effect) {
            RestTimerEffect.None -> Unit
            is RestTimerEffect.Schedule -> restAlarmBridge.scheduleRestEnd(effect.restEndEpochMillis)
            RestTimerEffect.Cancel -> restAlarmBridge.cancelRestEnd()
        }
    }

    private fun refreshBridges(state: AppState, nowEpochMillis: Long) {
        widgetBridge.refreshAll(state, nowEpochMillis)
        notificationBridge.sync(state, nowEpochMillis)
    }
}

interface ProcessedTokenStore {
    fun contains(token: String): Boolean
    fun record(token: String)
    fun clear()
}

/**
 * Synchronous SharedPreferences-backed bounded ring of processed action tokens.
 */
class SharedPrefsProcessedTokenStore(
    context: Context,
    private val maxTokens: Int = DEFAULT_MAX_PERSISTED_TOKENS,
) : ProcessedTokenStore {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()
    private val json = Json

    override fun contains(token: String): Boolean = synchronized(lock) {
        loadTokensLocked().contains(token)
    }

    override fun record(token: String) {
        synchronized(lock) {
            val tokens = loadTokensLocked().toMutableList()
            if (tokens.contains(token)) return
            tokens.add(token)
            while (tokens.size > maxTokens) {
                tokens.removeAt(0)
            }
            prefs.edit().putString(KEY_TOKENS, json.encodeToString(tokens)).commit()
        }
    }

    override fun clear() {
        synchronized(lock) {
            prefs.edit().remove(KEY_TOKENS).commit()
        }
    }

    private fun loadTokensLocked(): List<String> {
        val raw = prefs.getString(KEY_TOKENS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
    }

    companion object {
        private const val PREFS_NAME = "gym_widget_tokens"
        private const val KEY_TOKENS = "processed_tokens"
        const val DEFAULT_MAX_PERSISTED_TOKENS = 128
    }
}

class DefaultAppContainer(
    private val context: Context,
    private val widgetBridge: WidgetSurfaceBridge = WidgetSurfaceBridge { state, now ->
        GymWidgetProvider.refreshAll(context, state, now)
    },
    private val notificationBridge: NotificationSurfaceBridge = NotificationSurfaceBridge { state, now ->
        RestNotificationManager(context).sync(state, now)
    },
) : AppContainer {
    override val coordinator: AndroidWorkoutCoordinator by lazy {
        AndroidWorkoutCoordinator(
            store = JsonFileWorkoutStore(File(context.filesDir, STATE_FILE_NAME)),
            processedTokenStore = SharedPrefsProcessedTokenStore(context),
            widgetBridge = widgetBridge,
            notificationBridge = notificationBridge,
            restAlarmBridge = AlarmManagerRestScheduler(context),
        )
    }

    companion object {
        const val STATE_FILE_NAME = "gymwidget_state.json"
    }
}
