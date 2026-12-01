package com.familyhub.display.data.google

import com.familyhub.display.data.model.CalendarEvent
import com.familyhub.display.data.model.ContentSource
import com.familyhub.display.data.model.EventRecurrence
import com.familyhub.display.data.model.EventType
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.api.client.googleapis.extensions.android.gms.auth.UserRecoverableAuthIOException
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.api.client.util.DateTime
import com.google.api.services.calendar.Calendar
import com.google.api.services.calendar.model.Event
import com.google.api.services.calendar.model.EventDateTime
import com.google.api.services.calendar.model.Events
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit

class GoogleCalendarSyncService(
    private val authManager: GoogleAuthManager,
) {
    private suspend fun buildCalendarClient(): Calendar {
        val credential = authManager.getCredential()
            ?: throw IllegalStateException("Not signed in to Google")
        val transport = GoogleNetHttpTransport.newTrustedTransport()
        return Calendar.Builder(transport, GsonFactory.getDefaultInstance(), credential)
            .setApplicationName("Family Hub")
            .build()
    }

    suspend fun fetchEvents(
        daysBack: Long = 7,
        daysForward: Long = 365,
    ): List<CalendarEvent> = withContext(Dispatchers.IO) {
        try {
            val calendarService = buildCalendarClient()
            val now = System.currentTimeMillis()
            val timeMin = DateTime(now - TimeUnit.DAYS.toMillis(daysBack))
            val timeMax = DateTime(now + TimeUnit.DAYS.toMillis(daysForward))

            val calendarList = calendarService.calendarList().list().execute()
            val events = mutableListOf<CalendarEvent>()

            for (calendar in calendarList.items.orEmpty()) {
                if (calendar.accessRole == "freeBusyReader") continue

                val calendarId = calendar.id ?: continue
                val calendarName = calendar.summary.orEmpty()
                var pageToken: String? = null

                do {
                    val response: Events = calendarService.events().list(calendarId)
                        .setTimeMin(timeMin)
                        .setTimeMax(timeMax)
                        .setSingleEvents(true)
                        .setOrderBy("startTime")
                        .setMaxResults(250)
                        .apply { pageToken?.let { setPageToken(it) } }
                        .execute()

                    response.items.orEmpty().forEach { item ->
                        val startMillis = item.start?.dateTime?.value
                            ?: item.start?.date?.value
                            ?: return@forEach
                        val endMillis = item.end?.dateTime?.value ?: item.end?.date?.value
                        val allDay = item.start?.dateTime == null && item.start?.date != null

                        events += CalendarEvent(
                            title = item.summary ?: "Untitled",
                            notes = item.description.orEmpty(),
                            type = inferEventType(item.summary, calendarName),
                            startEpochMillis = startMillis,
                            endEpochMillis = endMillis,
                            allDay = allDay,
                            recurrence = inferRecurrence(item.recurrence),
                            source = ContentSource.GOOGLE,
                            remoteId = "gcal:$calendarId:${item.id}",
                            colorArgb = calendar.backgroundColor?.let { parseColor(it) },
                        )
                    }

                    pageToken = response.nextPageToken
                } while (pageToken != null)
            }

            events.distinctBy { it.remoteId }
        } catch (e: UserRecoverableAuthIOException) {
            e.intent?.let { throw GoogleConsentRequiredException(it) }
            throw e
        } catch (e: UserRecoverableAuthException) {
            e.intent?.let { throw GoogleConsentRequiredException(it) }
            throw e
        }
    }

    /**
     * Pushes a created or updated [CalendarEvent] to the signed-in user's Google Calendar.
     * Returns the updated `remoteId` (`"gcal:<calendarId>:<eventId>"`), or null if not signed in
     * or if the push fails (local Room save still succeeds offline-first).
     */
    suspend fun pushEventToGoogle(
        event: CalendarEvent,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String? = withContext(Dispatchers.IO) {
        if (authManager.getSignedInAccount() == null) return@withContext null
        runCatching {
            val calendarService = buildCalendarClient()
            val gEvent = Event().apply {
                summary = event.title
                description = event.notes.ifBlank { null }

                if (event.allDay) {
                    val startDate = Instant.ofEpochMilli(event.startEpochMillis).atZone(zoneId).toLocalDate()
                    val endDate = startDate.plusDays(1)
                    start = EventDateTime().setDate(DateTime(startDate.toString()))
                    end = EventDateTime().setDate(DateTime(endDate.toString()))
                } else {
                    val endMillis = event.endEpochMillis?.takeIf { it > event.startEpochMillis }
                        ?: (event.startEpochMillis + TimeUnit.HOURS.toMillis(1))
                    start = EventDateTime()
                        .setDateTime(DateTime(event.startEpochMillis))
                        .setTimeZone(zoneId.id)
                    end = EventDateTime()
                        .setDateTime(DateTime(endMillis))
                        .setTimeZone(zoneId.id)
                }

                recurrence = when (event.recurrence) {
                    EventRecurrence.WEEKLY -> listOf("RRULE:FREQ=WEEKLY")
                    EventRecurrence.MONTHLY -> listOf("RRULE:FREQ=MONTHLY")
                    EventRecurrence.YEARLY -> listOf("RRULE:FREQ=YEARLY")
                    EventRecurrence.NONE -> null
                }
            }

            val parsed = parseGcalRemoteId(event.remoteId)
            val saved = if (parsed != null) {
                val (calendarId, eventId) = parsed
                // Recurring instances from singleEvents=true have an underscore suffix; update base ID
                val baseEventId = eventId.substringBefore("_")
                runCatching {
                    calendarService.events().update(calendarId, baseEventId, gEvent).execute()
                }.getOrElse {
                    calendarService.events().insert("primary", gEvent).execute()
                }
            } else {
                calendarService.events().insert("primary", gEvent).execute()
            }
            val targetCal = parsed?.first ?: "primary"
            "gcal:$targetCal:${saved.id}"
        }.getOrNull()
    }

    suspend fun deleteEventFromGoogle(remoteId: String?) = withContext(Dispatchers.IO) {
        val parsed = parseGcalRemoteId(remoteId) ?: return@withContext
        if (authManager.getSignedInAccount() == null) return@withContext
        runCatching {
            val (calendarId, eventId) = parsed
            val baseEventId = eventId.substringBefore("_")
            buildCalendarClient().events().delete(calendarId, baseEventId).execute()
        }
    }

    private fun parseGcalRemoteId(remoteId: String?): Pair<String, String>? {
        if (remoteId.isNullOrBlank() || !remoteId.startsWith("gcal:")) return null
        val rest = remoteId.removePrefix("gcal:")
        val lastColon = rest.lastIndexOf(':')
        return if (lastColon > 0) {
            rest.substring(0, lastColon) to rest.substring(lastColon + 1)
        } else {
            "primary" to rest
        }
    }

    private fun inferEventType(summary: String?, calendarName: String): EventType {
        val text = "${summary.orEmpty()} $calendarName".lowercase()
        return when {
            listOf("birthday", "bday", "born").any { it in text } -> EventType.BIRTHDAY
            listOf("party", "bbq", "celebration", "shower").any { it in text } -> EventType.PARTY
            listOf("class", "lesson", "practice", "soccer", "piano", "tutor", "school").any { it in text } ->
                EventType.KIDS_CLASS
            listOf("appointment", "doctor", "dentist", "meeting", "event").any { it in text } -> EventType.EVENT
            else -> EventType.OTHER
        }
    }

    private fun inferRecurrence(recurrenceRules: List<String>?): EventRecurrence {
        val rule = recurrenceRules?.firstOrNull()?.uppercase().orEmpty()
        return when {
            "FREQ=YEARLY" in rule -> EventRecurrence.YEARLY
            "FREQ=MONTHLY" in rule -> EventRecurrence.MONTHLY
            "FREQ=WEEKLY" in rule -> EventRecurrence.WEEKLY
            else -> EventRecurrence.NONE
        }
    }

    private fun parseColor(hex: String): Int? {
        return runCatching {
            android.graphics.Color.parseColor(hex)
        }.getOrNull()
    }
}
