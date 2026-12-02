package com.familyhub.display.data.remote

import com.familyhub.display.data.model.CalendarEvent
import com.familyhub.display.data.model.ContentSource
import com.familyhub.display.data.model.EventRecurrence
import com.familyhub.display.data.model.EventType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * Syncs external iCalendar (`.ics` / `webcal://`) feeds from Apple iCloud,
 * Microsoft Outlook, Yahoo Calendar, Cozi, or shared Google Calendar links
 * directly on the device with no backend required.
 */
class IcsCalendarSyncService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun fetchEvents(
        urlsInput: String,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<CalendarEvent> = withContext(Dispatchers.IO) {
        val urls = urlsInput
            .split('\n', ',', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { raw ->
                if (raw.startsWith("webcal://", ignoreCase = true)) {
                    "https://" + raw.substring("webcal://".length)
                } else {
                    raw
                }
            }
            .filter { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }
            .distinct()

        if (urls.isEmpty()) return@withContext emptyList()

        val allEvents = mutableListOf<CalendarEvent>()
        for (url in urls) {
            // SECURITY-REVIEW: External HTTP GET to user-configured iCalendar (.ics) subscription URL
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "FamilyHub-Display/1.0")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("ICS feed HTTP ${response.code} for $url")
                }
                val body = response.body?.string().orEmpty()
                allEvents += parseIcs(body, zoneId)
            }
        }
        allEvents.distinctBy { it.remoteId ?: "${it.title}-${it.startEpochMillis}" }
    }

    internal fun parseIcs(icsText: String, zoneId: ZoneId): List<CalendarEvent> {
        // Unfold RFC 5545 folded lines (CRLF + space/tab).
        val unfolded = icsText
            .replace("\r\n ", "")
            .replace("\r\n\t", "")
            .replace("\n ", "")
            .replace("\n\t", "")

        val events = mutableListOf<CalendarEvent>()
        var inEvent = false
        var uid: String? = null
        var summary: String? = null
        var description: String? = null
        var dtStartRaw: String? = null
        var dtStartParams: String = ""
        var dtEndRaw: String? = null
        var dtEndParams: String = ""
        var rrule: String? = null

        for (rawLine in unfolded.lineSequence()) {
            val line = rawLine.trimEnd('\r')
            when {
                line.equals("BEGIN:VEVENT", ignoreCase = true) -> {
                    inEvent = true
                    uid = null
                    summary = null
                    description = null
                    dtStartRaw = null
                    dtStartParams = ""
                    dtEndRaw = null
                    dtEndParams = ""
                    rrule = null
                }
                line.equals("END:VEVENT", ignoreCase = true) -> {
                    if (inEvent && dtStartRaw != null) {
                        val (startMillis, allDay) = parseIcsDateTime(dtStartRaw!!, dtStartParams, zoneId)
                            ?: (null to false)
                        if (startMillis != null) {
                            val endMillis = dtEndRaw?.let { parseIcsDateTime(it, dtEndParams, zoneId)?.first }
                            val title = unescapeIcsText(summary ?: "Untitled")
                            val notes = unescapeIcsText(description.orEmpty())
                            val recurrence = parseRrule(rrule)
                            events += CalendarEvent(
                                title = title,
                                notes = notes,
                                type = inferType(title),
                                startEpochMillis = startMillis,
                                endEpochMillis = endMillis,
                                allDay = allDay,
                                recurrence = recurrence,
                                source = ContentSource.ICS,
                                remoteId = "ics:${uid ?: "$title-$startMillis"}",
                            )
                        }
                    }
                    inEvent = false
                }
                inEvent -> {
                    val colonIndex = line.indexOf(':')
                    if (colonIndex > 0) {
                        val keyPart = line.substring(0, colonIndex)
                        val value = line.substring(colonIndex + 1)
                        val propName = keyPart.substringBefore(';').uppercase()
                        val propParams = keyPart.substringAfter(';', "")
                        when (propName) {
                            "UID" -> uid = value.trim()
                            "SUMMARY" -> summary = value.trim()
                            "DESCRIPTION" -> description = value.trim()
                            "DTSTART" -> {
                                dtStartRaw = value.trim()
                                dtStartParams = propParams
                            }
                            "DTEND" -> {
                                dtEndRaw = value.trim()
                                dtEndParams = propParams
                            }
                            "RRULE" -> rrule = value.trim()
                        }
                    }
                }
            }
        }
        return events
    }

    private fun parseIcsDateTime(
        value: String,
        params: String,
        defaultZone: ZoneId,
    ): Pair<Long, Boolean>? {
        return runCatching {
            val clean = value.trim()
            if (clean.length == 8 && clean.all { it.isDigit() } || params.contains("VALUE=DATE", ignoreCase = true)) {
                val datePart = clean.take(8)
                val localDate = LocalDate.parse(datePart, DateTimeFormatter.BASIC_ISO_DATE)
                localDate.atStartOfDay(defaultZone).toInstant().toEpochMilli() to true
            } else {
                val isUtc = clean.endsWith("Z", ignoreCase = true)
                val core = clean.removeSuffix("Z").removeSuffix("z")
                val formatter = if (core.length >= 15) {
                    DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
                } else {
                    DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmm")
                }
                val ldt = LocalDateTime.parse(core.take(if (core.length >= 15) 15 else 13), formatter)
                val zone = extractTzid(params) ?: if (isUtc) ZoneOffset.UTC else defaultZone
                ldt.atZone(zone).toInstant().toEpochMilli() to false
            }
        }.getOrNull()
    }

    private fun extractTzid(params: String): ZoneId? {
        val tzParam = params.split(';')
            .firstOrNull { it.startsWith("TZID=", ignoreCase = true) }
            ?.substringAfter('=')
            ?.trim('"')
            ?: return null
        return runCatching { ZoneId.of(tzParam) }.getOrNull()
    }

    private fun parseRrule(rrule: String?): EventRecurrence {
        val upper = rrule?.uppercase().orEmpty()
        return when {
            "FREQ=YEARLY" in upper -> EventRecurrence.YEARLY
            "FREQ=MONTHLY" in upper -> EventRecurrence.MONTHLY
            "FREQ=WEEKLY" in upper -> EventRecurrence.WEEKLY
            else -> EventRecurrence.NONE
        }
    }

    private fun inferType(title: String): EventType {
        val lower = title.lowercase()
        return when {
            listOf("birthday", "bday", "born").any { it in lower } -> EventType.BIRTHDAY
            listOf("party", "bbq", "celebration", "shower").any { it in lower } -> EventType.PARTY
            listOf("class", "lesson", "practice", "soccer", "piano", "tutor", "school").any { it in lower } ->
                EventType.KIDS_CLASS
            else -> EventType.EVENT
        }
    }

    private fun unescapeIcsText(raw: String): String {
        return raw
            .replace("\\n", "\n")
            .replace("\\N", "\n")
            .replace("\\,", ",")
            .replace("\\;", ";")
            .replace("\\\\", "\\")
    }
}
