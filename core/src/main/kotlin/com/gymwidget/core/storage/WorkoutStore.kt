package com.gymwidget.core.storage

import com.gymwidget.core.model.AppState

/**
 * Synchronous, offline-first persistence contract for [AppState].
 */
interface WorkoutStore {
    /**
     * Loads the persisted [AppState], or returns `null` if no state has been saved yet.
     */
    fun load(): AppState?

    /**
     * Atomically and synchronously persists [state] before returning.
     */
    fun save(state: AppState)
}
