package com.familyhub.display.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

private val Context.agendaDataStore: DataStore<Preferences> by preferencesDataStore(name = "family_hub_agenda")

/** Per-day state of the "Today" panel; anything stored for an earlier day is ignored. */
data class AgendaDayState(
    val date: LocalDate,
    val dismissed: Boolean = false,
    val doneEventKeys: Set<String> = emptySet(),
)

class AgendaStateRepository(private val context: Context) {
    private object Keys {
        val date = stringPreferencesKey("agenda_date")
        val dismissed = booleanPreferencesKey("agenda_dismissed")
        val doneEventKeys = stringSetPreferencesKey("agenda_done_event_keys")
    }

    private fun read(prefs: Preferences, today: LocalDate): AgendaDayState {
        val storedDate = prefs[Keys.date]?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        if (storedDate != today) return AgendaDayState(date = today)
        return AgendaDayState(
            date = today,
            dismissed = prefs[Keys.dismissed] ?: false,
            doneEventKeys = prefs[Keys.doneEventKeys].orEmpty(),
        )
    }

    fun observe(today: LocalDate): Flow<AgendaDayState> =
        context.agendaDataStore.data.map { read(it, today) }

    suspend fun update(today: LocalDate, transform: (AgendaDayState) -> AgendaDayState) {
        context.agendaDataStore.edit { prefs ->
            val updated = transform(read(prefs, today))
            prefs[Keys.date] = today.toString()
            prefs[Keys.dismissed] = updated.dismissed
            prefs[Keys.doneEventKeys] = updated.doneEventKeys
        }
    }
}
