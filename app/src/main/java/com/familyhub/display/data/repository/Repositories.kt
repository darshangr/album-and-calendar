package com.familyhub.display.data.repository

import com.familyhub.display.data.google.GoogleCalendarSyncService
import com.familyhub.display.data.local.CalendarEventDao
import com.familyhub.display.data.local.ChoreDao
import com.familyhub.display.data.local.PhotoItemDao
import com.familyhub.display.data.local.toDomain
import com.familyhub.display.data.local.toEntity
import com.familyhub.display.data.model.CalendarEvent
import com.familyhub.display.data.model.ChoreFrequency
import com.familyhub.display.data.model.ChoreTask
import com.familyhub.display.data.model.PhotoItem
import com.familyhub.display.data.remote.CloudSyncService
import com.familyhub.display.data.remote.IcsCalendarSyncService
import com.familyhub.display.data.settings.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class CalendarRepository(
    private val dao: CalendarEventDao,
    private val googleCalendarSyncService: GoogleCalendarSyncService? = null,
    private val settingsRepository: SettingsRepository? = null,
) {
    fun observeAllEvents(): Flow<List<CalendarEvent>> =
        dao.observeAll().map { entities -> entities.map { it.toDomain() } }

    /**
     * Returns all event occurrences (recurrences expanded) whose day falls within
     * [rangeStart, rangeEndExclusive). Fetches all events and expands them, which
     * correctly surfaces weekly/yearly recurrences regardless of their base date.
     */
    fun observeEventsForRange(
        rangeStart: LocalDate,
        rangeEndExclusive: LocalDate,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Flow<List<CalendarEvent>> {
        return dao.observeAll().map { entities ->
            val events = entities.map { it.toDomain() }
            expandIntoRange(events, rangeStart, rangeEndExclusive, zoneId)
        }
    }

    suspend fun upsert(event: CalendarEvent): Long {
        val localId = if (event.id == 0L) {
            dao.insert(event.toEntity())
        } else {
            dao.update(event.toEntity())
            event.id
        }
        val saved = event.copy(id = localId)
        pushToGoogleIfEnabled(saved)
        return localId
    }

    suspend fun delete(eventId: Long) {
        val existing = dao.getById(eventId)?.toDomain()
        dao.deleteById(eventId)
        if (existing != null && isTwoWayGoogleEnabled()) {
            googleCalendarSyncService?.deleteEventFromGoogle(existing.remoteId)
        }
    }

    /**
     * Moves a (possibly recurring) occurrence to [targetDate], preserving time of day.
     * - Non-recurring: moves the event.
     * - ALL_EVENTS: re-anchors the whole series to the new date.
     * - THIS_EVENT: removes just this occurrence and creates a one-off on the new date.
     */
    suspend fun moveOccurrence(
        occurrence: CalendarEvent,
        targetDate: LocalDate,
        scope: com.familyhub.display.data.model.EditScope,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ) {
        val base = dao.getById(occurrence.id)?.toDomain() ?: return
        val occurrenceDate = Instant.ofEpochMilli(occurrence.startEpochMillis).atZone(zoneId).toLocalDate()
        val duration = base.endEpochMillis?.minus(base.startEpochMillis)
        val timeOfDay = Instant.ofEpochMilli(base.startEpochMillis).atZone(zoneId).toLocalTime()

        val newStart = if (base.allDay) {
            targetDate.atStartOfDay(zoneId).toInstant().toEpochMilli()
        } else {
            targetDate.atTime(timeOfDay).atZone(zoneId).toInstant().toEpochMilli()
        }
        val newEnd = duration?.let { newStart + it }

        if (base.recurrence == com.familyhub.display.data.model.EventRecurrence.NONE ||
            scope == com.familyhub.display.data.model.EditScope.ALL_EVENTS
        ) {
            val updated = base.copy(startEpochMillis = newStart, endEpochMillis = newEnd)
            dao.update(updated.toEntity())
            pushToGoogleIfEnabled(updated)
        } else {
            dao.update(base.copy(excludedDates = base.excludedDates + occurrenceDate).toEntity())
            val oneOff = base.copy(
                id = 0L,
                recurrence = com.familyhub.display.data.model.EventRecurrence.NONE,
                excludedDates = emptySet(),
                startEpochMillis = newStart,
                endEpochMillis = newEnd,
                remoteId = null,
            )
            val newId = dao.insert(oneOff.toEntity())
            pushToGoogleIfEnabled(oneOff.copy(id = newId))
        }
    }

    /**
     * Saves edits to a (possibly recurring) occurrence. [edited] carries the new fields with
     * its start set on the occurrence's date. For ALL_EVENTS the series base keeps its own
     * date but adopts the edited time/fields; for THIS_EVENT a one-off override is created.
     */
    suspend fun saveOccurrenceEdit(
        edited: CalendarEvent,
        scope: com.familyhub.display.data.model.EditScope,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ) {
        val base = if (edited.id != 0L) dao.getById(edited.id)?.toDomain() else null
        if (base == null || base.recurrence == com.familyhub.display.data.model.EventRecurrence.NONE) {
            upsert(edited)
            return
        }

        val occurrenceDate = Instant.ofEpochMilli(edited.startEpochMillis).atZone(zoneId).toLocalDate()
        val editedStartTime = Instant.ofEpochMilli(edited.startEpochMillis).atZone(zoneId).toLocalTime()
        val editedEndTime = edited.endEpochMillis?.let { Instant.ofEpochMilli(it).atZone(zoneId).toLocalTime() }

        if (scope == com.familyhub.display.data.model.EditScope.ALL_EVENTS) {
            val baseDate = Instant.ofEpochMilli(base.startEpochMillis).atZone(zoneId).toLocalDate()
            val newStart = if (edited.allDay) {
                baseDate.atStartOfDay(zoneId).toInstant().toEpochMilli()
            } else {
                baseDate.atTime(editedStartTime).atZone(zoneId).toInstant().toEpochMilli()
            }
            val newEnd = if (edited.allDay || editedEndTime == null) {
                null
            } else {
                baseDate.atTime(editedEndTime).atZone(zoneId).toInstant().toEpochMilli()
            }
            val updated = edited.copy(
                id = base.id,
                startEpochMillis = newStart,
                endEpochMillis = newEnd,
                excludedDates = base.excludedDates,
            )
            dao.update(updated.toEntity())
            pushToGoogleIfEnabled(updated)
        } else {
            dao.update(base.copy(excludedDates = base.excludedDates + occurrenceDate).toEntity())
            val oneOff = edited.copy(
                id = 0L,
                recurrence = com.familyhub.display.data.model.EventRecurrence.NONE,
                excludedDates = emptySet(),
                remoteId = null,
            )
            val newId = dao.insert(oneOff.toEntity())
            pushToGoogleIfEnabled(oneOff.copy(id = newId))
        }
    }

    /** Deletes a recurring occurrence (THIS_EVENT excludes the date; ALL_EVENTS removes the series). */
    suspend fun deleteOccurrence(
        occurrence: CalendarEvent,
        scope: com.familyhub.display.data.model.EditScope,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ) {
        val base = dao.getById(occurrence.id)?.toDomain()
        if (base == null || base.recurrence == com.familyhub.display.data.model.EventRecurrence.NONE ||
            scope == com.familyhub.display.data.model.EditScope.ALL_EVENTS
        ) {
            dao.deleteById(occurrence.id)
            if (base != null && isTwoWayGoogleEnabled()) {
                googleCalendarSyncService?.deleteEventFromGoogle(base.remoteId)
            }
            return
        }
        val occurrenceDate = Instant.ofEpochMilli(occurrence.startEpochMillis).atZone(zoneId).toLocalDate()
        dao.update(base.copy(excludedDates = base.excludedDates + occurrenceDate).toEntity())
    }

    private suspend fun isTwoWayGoogleEnabled(): Boolean {
        return settingsRepository?.settings?.first()?.twoWayGoogleSync ?: false
    }

    private suspend fun pushToGoogleIfEnabled(event: CalendarEvent) {
        if (!isTwoWayGoogleEnabled()) return
        val remoteId = googleCalendarSyncService?.pushEventToGoogle(event) ?: return
        if (remoteId != event.remoteId && event.id != 0L) {
            dao.update(
                event.copy(
                    remoteId = remoteId,
                    source = com.familyhub.display.data.model.ContentSource.GOOGLE,
                ).toEntity(),
            )
        }
    }

    suspend fun replaceCloudEvents(events: List<CalendarEvent>) {
        dao.deleteCloudEvents()
        dao.insertAll(events.map { it.toEntity() })
    }

    suspend fun replaceGoogleEvents(events: List<CalendarEvent>) {
        dao.deleteGoogleEvents()
        dao.insertAll(events.map { it.toEntity() })
    }

    suspend fun replaceIcsEvents(events: List<CalendarEvent>) {
        dao.deleteIcsEvents()
        dao.insertAll(events.map { it.toEntity() })
    }

    private fun expandIntoRange(
        events: List<CalendarEvent>,
        rangeStart: LocalDate,
        rangeEndExclusive: LocalDate,
        zoneId: ZoneId,
    ): List<CalendarEvent> {
        val result = mutableListOf<CalendarEvent>()
        var date = rangeStart
        while (date.isBefore(rangeEndExclusive)) {
            for (event in events) {
                if (occursOn(event, date, zoneId)) {
                    result += shiftEventToDate(event, date, zoneId)
                }
            }
            date = date.plusDays(1)
        }
        return result.sortedBy { it.startEpochMillis }
    }

    private fun occursOn(event: CalendarEvent, date: LocalDate, zoneId: ZoneId): Boolean {
        val base = Instant.ofEpochMilli(event.startEpochMillis).atZone(zoneId).toLocalDate()
        if (event.recurrence != com.familyhub.display.data.model.EventRecurrence.NONE &&
            date in event.excludedDates
        ) {
            return false
        }
        return when (event.recurrence) {
            com.familyhub.display.data.model.EventRecurrence.NONE -> base == date
            com.familyhub.display.data.model.EventRecurrence.WEEKLY ->
                base.dayOfWeek == date.dayOfWeek && !date.isBefore(base)
            com.familyhub.display.data.model.EventRecurrence.MONTHLY ->
                effectiveDayOfMonth(base, date) == date.dayOfMonth && !date.isBefore(base.withDayOfMonth(1))
            com.familyhub.display.data.model.EventRecurrence.YEARLY ->
                base.monthValue == date.monthValue && base.dayOfMonth == date.dayOfMonth
        }
    }

    // Clamps the base day-of-month to months that are shorter (e.g. a 31st
    // recurrence lands on the last day of shorter months).
    private fun effectiveDayOfMonth(base: LocalDate, date: LocalDate): Int {
        return minOf(base.dayOfMonth, date.lengthOfMonth())
    }

    private fun shiftEventToDate(
        event: CalendarEvent,
        date: LocalDate,
        zoneId: ZoneId,
    ): CalendarEvent {
        val original = Instant.ofEpochMilli(event.startEpochMillis).atZone(zoneId)
        val shiftedStart = date.atTime(original.toLocalTime()).atZone(zoneId).toInstant().toEpochMilli()
        val shiftedEnd = event.endEpochMillis?.let { end ->
            val duration = end - event.startEpochMillis
            shiftedStart + duration
        }
        return event.copy(startEpochMillis = shiftedStart, endEpochMillis = shiftedEnd)
    }
}

class MemberRepository(
    private val dao: com.familyhub.display.data.local.FamilyMemberDao,
) {
    fun observeMembers(): Flow<List<com.familyhub.display.data.model.FamilyMember>> =
        dao.observeAll().map { entities -> entities.map { it.toDomain() } }

    suspend fun upsert(member: com.familyhub.display.data.model.FamilyMember): Long {
        val entity = member.toEntity()
        return if (member.id == 0L) {
            dao.insert(entity)
        } else {
            dao.update(entity)
            member.id
        }
    }

    suspend fun delete(memberId: Long) {
        dao.clearMemberFromEvents(memberId)
        dao.clearMemberFromChores(memberId)
        dao.deleteById(memberId)
    }
}

class ChoreRepository(
    private val dao: ChoreDao,
) {
    fun observeChores(): Flow<List<ChoreTask>> =
        dao.observeAll().map { entities -> entities.map { it.toDomain() } }

    suspend fun upsert(chore: ChoreTask): Long {
        val entity = chore.toEntity()
        return if (chore.id == 0L) {
            dao.insert(entity)
        } else {
            dao.update(entity)
            chore.id
        }
    }

    suspend fun delete(choreId: Long) {
        dao.deleteById(choreId)
    }

    suspend fun toggleCompletedForPeriod(chore: ChoreTask, today: LocalDate = LocalDate.now()) {
        val updatedDates = if (isCompletedInCurrentPeriod(chore, today)) {
            when (chore.frequency) {
                ChoreFrequency.DAILY -> chore.completedDates - today
                ChoreFrequency.WEEKLY -> {
                    val weekStart = today.minusDays((today.dayOfWeek.value % 7).toLong())
                    val weekEnd = weekStart.plusDays(7)
                    chore.completedDates.filterNot { !it.isBefore(weekStart) && it.isBefore(weekEnd) }.toSet()
                }
            }
        } else {
            chore.completedDates + today
        }
        dao.update(chore.copy(completedDates = updatedDates).toEntity())
    }

    companion object {
        fun isCompletedInCurrentPeriod(chore: ChoreTask, today: LocalDate = LocalDate.now()): Boolean {
            return when (chore.frequency) {
                ChoreFrequency.DAILY -> today in chore.completedDates
                ChoreFrequency.WEEKLY -> {
                    val weekStart = today.minusDays((today.dayOfWeek.value % 7).toLong())
                    val weekEnd = weekStart.plusDays(7)
                    chore.completedDates.any { !it.isBefore(weekStart) && it.isBefore(weekEnd) }
                }
            }
        }
    }
}

class PhotoRepository(
    private val dao: PhotoItemDao,
) {
    fun observePhotos(): Flow<List<PhotoItem>> =
        dao.observeAll().map { entities -> entities.map { it.toDomain() } }

    suspend fun upsert(photo: PhotoItem): Long {
        return if (photo.id == 0L) {
            dao.insert(photo.toEntity())
        } else {
            dao.update(photo.toEntity())
            photo.id
        }
    }

    suspend fun delete(photoId: Long) {
        dao.deleteById(photoId)
    }

    suspend fun replaceCloudPhotos(photos: List<PhotoItem>) {
        dao.deleteCloudPhotos()
        dao.insertAll(photos.map { it.toEntity() })
    }

    suspend fun replaceGooglePhotos(photos: List<PhotoItem>) {
        dao.deleteGooglePhotos()
        dao.insertAll(photos.map { it.toEntity() })
    }
}

class SyncRepository(
    private val calendarRepository: CalendarRepository,
    private val photoRepository: PhotoRepository,
    private val settingsRepository: SettingsRepository,
    private val googleAuthManager: com.familyhub.display.data.google.GoogleAuthManager,
    private val googleCalendarSyncService: com.familyhub.display.data.google.GoogleCalendarSyncService,
    private val googleDriveSyncService: com.familyhub.display.data.google.GoogleDriveSyncService,
    private val icsCalendarSyncService: IcsCalendarSyncService = IcsCalendarSyncService(),
) {
    // Ensures only one sync runs at a time (auto-sync on launch must not race a
    // manual "Sync now"), which otherwise corrupts the shared photo cache.
    private val syncMutex = Mutex()

    suspend fun syncNow(): Result<SyncSummary> = syncMutex.withLock {
        val settings = settingsRepository.settings.first()
        if (googleAuthManager.getSignedInAccount() != null) {
            syncFromGoogle()
        } else if (settings.icsCalendarUrls.isNotBlank() && settings.cloudBaseUrl.isBlank()) {
            syncIcsOnly()
        } else {
            syncFromCloud().map { SyncSummary(source = SyncSource.CUSTOM_CLOUD) }
        }
    }

    private suspend fun syncIcsOnly(): Result<SyncSummary> {
        return runCatching {
            val settings = settingsRepository.settings.first()
            val icsEvents = icsCalendarSyncService.fetchEvents(settings.icsCalendarUrls)
            calendarRepository.replaceIcsEvents(icsEvents)
            settingsRepository.update { current ->
                current.copy(lastSyncEpochMillis = System.currentTimeMillis())
            }
            SyncSummary(
                source = SyncSource.GOOGLE,
                eventCount = icsEvents.size,
            )
        }
    }

    suspend fun syncFromGoogle(): Result<SyncSummary> {
        return runCatching {
            val settings = settingsRepository.settings.first()
            authManagerRequireSignedIn()

            var eventCount = 0
            var photoCount = 0
            var calendarError: String? = null
            var photosError: String? = null

            // Calendar and Photos are synced independently so one failing
            // (e.g. Google's 2025 Photos Library API restriction) does not
            // block the other.
            try {
                val events = googleCalendarSyncService.fetchEvents()
                calendarRepository.replaceGoogleEvents(events)
                eventCount += events.size
            } catch (e: com.familyhub.display.data.google.GoogleConsentRequiredException) {
                throw e
            } catch (e: Exception) {
                calendarError = e.message ?: "Calendar sync failed"
            }

            if (settings.icsCalendarUrls.isNotBlank()) {
                try {
                    val icsEvents = icsCalendarSyncService.fetchEvents(settings.icsCalendarUrls)
                    calendarRepository.replaceIcsEvents(icsEvents)
                    eventCount += icsEvents.size
                } catch (e: Exception) {
                    val msg = "ICS: ${e.message ?: "failed"}"
                    calendarError = if (calendarError == null) msg else "$calendarError ($msg)"
                }
            } else {
                calendarRepository.replaceIcsEvents(emptyList())
            }

            if (settings.driveFolderId.isBlank()) {
                photosError = "No Google Drive photo folder set. Add one in Settings."
            } else {
                try {
                    val photos = googleDriveSyncService.fetchPhotos(
                        folderInput = settings.driveFolderId,
                        defaultDurationSeconds = settings.defaultPhotoDurationSeconds,
                    )
                    photoRepository.replaceGooglePhotos(photos)
                    photoCount = photos.size
                } catch (e: com.familyhub.display.data.google.GoogleConsentRequiredException) {
                    throw e
                } catch (e: Exception) {
                    photosError = e.message ?: "Photos sync failed"
                }
            }

            if (calendarError != null && photosError != null && eventCount == 0) {
                throw IllegalStateException("Calendar: $calendarError  •  Photos: $photosError")
            }

            settingsRepository.update { current ->
                current.copy(lastSyncEpochMillis = System.currentTimeMillis())
            }

            SyncSummary(
                source = SyncSource.GOOGLE,
                eventCount = eventCount,
                photoCount = photoCount,
                calendarError = calendarError,
                photosError = photosError,
            )
        }
    }

    suspend fun syncFromCloud(): Result<Unit> {
        return runCatching {
            val settings = settingsRepository.settings.first()
            if (settings.cloudBaseUrl.isBlank() || settings.cloudApiKey.isBlank()) {
                throw IllegalStateException("Cloud sync is not configured")
            }

            val service = CloudSyncService(settings.cloudBaseUrl, settings.cloudApiKey)
            val (events, photos) = service.fetchRemoteContent()
            calendarRepository.replaceCloudEvents(events)
            photoRepository.replaceCloudPhotos(photos)

            if (settings.icsCalendarUrls.isNotBlank()) {
                runCatching {
                    val icsEvents = icsCalendarSyncService.fetchEvents(settings.icsCalendarUrls)
                    calendarRepository.replaceIcsEvents(icsEvents)
                }
            }

            settingsRepository.update { current ->
                current.copy(lastSyncEpochMillis = System.currentTimeMillis())
            }
        }
    }

    private fun authManagerRequireSignedIn() {
        if (googleAuthManager.getSignedInAccount() == null) {
            throw IllegalStateException("Not signed in to Google")
        }
    }
}

enum class SyncSource {
    GOOGLE,
    CUSTOM_CLOUD,
}

data class SyncSummary(
    val source: SyncSource,
    val eventCount: Int = 0,
    val photoCount: Int = 0,
    val calendarError: String? = null,
    val photosError: String? = null,
)
