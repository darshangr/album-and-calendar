package com.familyhub.display.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "family_hub_settings")

data class AppSettings(
    val calendarIdleTimeoutMinutes: Int = 5,
    val defaultPhotoDurationSeconds: Int = 10,
    val keepScreenOn: Boolean = true,
    val cloudBaseUrl: String = "",
    val cloudApiKey: String = "",
    val syncIntervalHours: Int = 6,
    val lastSyncEpochMillis: Long = 0L,
    val driveFolderId: String = "",
    val immersiveFullscreen: Boolean = true,
    val nightSleepEnabled: Boolean = true,
    val sleepStartHour: Int = 21,
    val wakeHour: Int = 7,
    val weeklyViewDefault: Boolean = true,
    val voiceRemindersEnabled: Boolean = true,
    val reminderLeadMinutes: Int = 15,
    val photoClockWeatherOverlay: Boolean = true,
    val photoKenBurnsEnabled: Boolean = true,
    val weatherCity: String = "",
    val icsCalendarUrls: String = "",
    val twoWayGoogleSync: Boolean = true,
    val choreRewardGoalPoints: Int = 20,
    val photoTodayAgendaOverlay: Boolean = true,
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val calendarIdleTimeoutMinutes = intPreferencesKey("calendar_idle_timeout_minutes")
        val defaultPhotoDurationSeconds = intPreferencesKey("default_photo_duration_seconds")
        val keepScreenOn = booleanPreferencesKey("keep_screen_on")
        val cloudBaseUrl = stringPreferencesKey("cloud_base_url")
        val cloudApiKey = stringPreferencesKey("cloud_api_key")
        val syncIntervalHours = intPreferencesKey("sync_interval_hours")
        val lastSyncEpochMillis = longPreferencesKey("last_sync_epoch_millis")
        val driveFolderId = stringPreferencesKey("drive_folder_id")
        val immersiveFullscreen = booleanPreferencesKey("immersive_fullscreen")
        val nightSleepEnabled = booleanPreferencesKey("night_sleep_enabled")
        val sleepStartHour = intPreferencesKey("sleep_start_hour")
        val wakeHour = intPreferencesKey("wake_hour")
        val weeklyViewDefault = booleanPreferencesKey("weekly_view_default")
        val voiceRemindersEnabled = booleanPreferencesKey("voice_reminders_enabled")
        val reminderLeadMinutes = intPreferencesKey("reminder_lead_minutes")
        val photoClockWeatherOverlay = booleanPreferencesKey("photo_clock_weather_overlay")
        val photoKenBurnsEnabled = booleanPreferencesKey("photo_ken_burns_enabled")
        val weatherCity = stringPreferencesKey("weather_city")
        val icsCalendarUrls = stringPreferencesKey("ics_calendar_urls")
        val twoWayGoogleSync = booleanPreferencesKey("two_way_google_sync")
        val choreRewardGoalPoints = intPreferencesKey("chore_reward_goal_points")
        val photoTodayAgendaOverlay = booleanPreferencesKey("photo_today_agenda_overlay")
    }

    private fun readFromPrefs(prefs: Preferences): AppSettings = AppSettings(
        calendarIdleTimeoutMinutes = prefs[Keys.calendarIdleTimeoutMinutes] ?: 5,
        defaultPhotoDurationSeconds = prefs[Keys.defaultPhotoDurationSeconds] ?: 10,
        keepScreenOn = prefs[Keys.keepScreenOn] ?: true,
        cloudBaseUrl = prefs[Keys.cloudBaseUrl].orEmpty(),
        cloudApiKey = prefs[Keys.cloudApiKey].orEmpty(),
        syncIntervalHours = prefs[Keys.syncIntervalHours] ?: 6,
        lastSyncEpochMillis = prefs[Keys.lastSyncEpochMillis] ?: 0L,
        driveFolderId = prefs[Keys.driveFolderId].orEmpty(),
        immersiveFullscreen = prefs[Keys.immersiveFullscreen] ?: true,
        nightSleepEnabled = prefs[Keys.nightSleepEnabled] ?: true,
        sleepStartHour = prefs[Keys.sleepStartHour] ?: 21,
        wakeHour = prefs[Keys.wakeHour] ?: 7,
        weeklyViewDefault = prefs[Keys.weeklyViewDefault] ?: true,
        voiceRemindersEnabled = prefs[Keys.voiceRemindersEnabled] ?: true,
        reminderLeadMinutes = prefs[Keys.reminderLeadMinutes] ?: 15,
        photoClockWeatherOverlay = prefs[Keys.photoClockWeatherOverlay] ?: true,
        photoKenBurnsEnabled = prefs[Keys.photoKenBurnsEnabled] ?: true,
        weatherCity = prefs[Keys.weatherCity].orEmpty(),
        icsCalendarUrls = prefs[Keys.icsCalendarUrls].orEmpty(),
        twoWayGoogleSync = prefs[Keys.twoWayGoogleSync] ?: true,
        choreRewardGoalPoints = prefs[Keys.choreRewardGoalPoints] ?: 20,
        photoTodayAgendaOverlay = prefs[Keys.photoTodayAgendaOverlay] ?: true,
    )

    val settings: Flow<AppSettings> = context.dataStore.data.map(::readFromPrefs)

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { prefs ->
            val current = readFromPrefs(prefs)
            val updated = transform(current)
            prefs[Keys.calendarIdleTimeoutMinutes] = updated.calendarIdleTimeoutMinutes
            prefs[Keys.defaultPhotoDurationSeconds] = updated.defaultPhotoDurationSeconds
            prefs[Keys.keepScreenOn] = updated.keepScreenOn
            prefs[Keys.cloudBaseUrl] = updated.cloudBaseUrl
            prefs[Keys.cloudApiKey] = updated.cloudApiKey
            prefs[Keys.syncIntervalHours] = updated.syncIntervalHours
            prefs[Keys.lastSyncEpochMillis] = updated.lastSyncEpochMillis
            prefs[Keys.driveFolderId] = updated.driveFolderId
            prefs[Keys.immersiveFullscreen] = updated.immersiveFullscreen
            prefs[Keys.nightSleepEnabled] = updated.nightSleepEnabled
            prefs[Keys.sleepStartHour] = updated.sleepStartHour
            prefs[Keys.wakeHour] = updated.wakeHour
            prefs[Keys.weeklyViewDefault] = updated.weeklyViewDefault
            prefs[Keys.voiceRemindersEnabled] = updated.voiceRemindersEnabled
            prefs[Keys.reminderLeadMinutes] = updated.reminderLeadMinutes
            prefs[Keys.photoClockWeatherOverlay] = updated.photoClockWeatherOverlay
            prefs[Keys.photoKenBurnsEnabled] = updated.photoKenBurnsEnabled
            prefs[Keys.weatherCity] = updated.weatherCity
            prefs[Keys.icsCalendarUrls] = updated.icsCalendarUrls
            prefs[Keys.twoWayGoogleSync] = updated.twoWayGoogleSync
            prefs[Keys.choreRewardGoalPoints] = updated.choreRewardGoalPoints
            prefs[Keys.photoTodayAgendaOverlay] = updated.photoTodayAgendaOverlay
        }
    }
}
