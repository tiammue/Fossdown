package com.fossdown.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

enum class EventSortOrder {
    NEWEST,
    SOONEST,
    TITLE
}

enum class EventFilter {
    ALL,
    ACTIVE,
    COMPLETED
}

data class HomePreferences(
    val sortOrder: EventSortOrder = EventSortOrder.NEWEST,
    val filter: EventFilter = EventFilter.ALL,
    val widgetTipDismissed: Boolean = false
)

private val Context.userPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "fossdown_prefs"
)

class UserPreferencesRepository(private val context: Context) {
    private val sortKey = stringPreferencesKey("sort_order")
    private val filterKey = stringPreferencesKey("filter_mode")
    private val widgetTipDismissedKey = booleanPreferencesKey("widget_tip_dismissed")

    val preferences: Flow<HomePreferences> = context.userPrefsDataStore.data
        .catch { e ->
            if (e is IOException) emit(androidx.datastore.preferences.core.emptyPreferences())
            else throw e
        }
        .map { prefs ->
            HomePreferences(
                sortOrder = prefs[sortKey]
                    ?.let { runCatching { EventSortOrder.valueOf(it) }.getOrNull() }
                    ?: EventSortOrder.NEWEST,
                filter = prefs[filterKey]
                    ?.let { runCatching { EventFilter.valueOf(it) }.getOrNull() }
                    ?: EventFilter.ALL,
                widgetTipDismissed = prefs[widgetTipDismissedKey] ?: false
            )
        }

    suspend fun setSortOrder(order: EventSortOrder) {
        context.userPrefsDataStore.edit { it[sortKey] = order.name }
    }

    suspend fun setFilter(filter: EventFilter) {
        context.userPrefsDataStore.edit { it[filterKey] = filter.name }
    }

    suspend fun dismissWidgetTip() {
        context.userPrefsDataStore.edit { it[widgetTipDismissedKey] = true }
    }
}
