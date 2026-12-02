package com.familyhub.display.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.familyhub.display.data.AppContainer
import com.familyhub.display.data.model.CalendarEvent
import com.familyhub.display.data.model.PhotoItem
import com.familyhub.display.data.remote.WeatherResult
import com.familyhub.display.data.remote.WeatherService
import com.familyhub.display.data.remote.WeatherSnapshot
import com.familyhub.display.data.settings.AgendaDayState
import com.familyhub.display.data.settings.AppSettings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class DisplayMode {
    CALENDAR,
    PHOTOS,
}

data class MainUiState(
    val mode: DisplayMode = DisplayMode.CALENDAR,
    val settings: AppSettings = AppSettings(),
    val syncMessage: String? = null,
    val isSyncing: Boolean = false,
    val googleAccount: com.familyhub.display.data.google.GoogleAccountState =
        com.familyhub.display.data.google.GoogleAccountState(),
    val pendingConsentIntent: android.content.Intent? = null,
    val members: List<com.familyhub.display.data.model.FamilyMember> = emptyList(),
    val chores: List<com.familyhub.display.data.model.ChoreTask> = emptyList(),
    val activeReminderEvent: CalendarEvent? = null,
    val weather: WeatherUiState = WeatherUiState(),
    val todayAgenda: TodayAgendaUiState = TodayAgendaUiState(),
)

enum class AgendaItemKind { EVENT, CHORE }

data class AgendaItem(
    val key: String,
    val kind: AgendaItemKind,
    val title: String,
    val timeLabel: String,
    val memberId: Long?,
    val isDone: Boolean,
    val isPast: Boolean = false,
    val isOngoing: Boolean = false,
    val choreId: Long? = null,
    val points: Int = 0,
)

data class TodayAgendaUiState(
    val date: LocalDate = LocalDate.now(),
    val events: List<AgendaItem> = emptyList(),
    val todos: List<AgendaItem> = emptyList(),
    val dismissed: Boolean = false,
) {
    val totalCount: Int get() = events.size + todos.size
    val remainingCount: Int get() = events.count { !it.isDone } + todos.count { !it.isDone }
}

data class WeatherUiState(
    val snapshot: WeatherSnapshot? = null,
    val errorMessage: String? = null,
    val isLoading: Boolean = false,
)

private const val WEATHER_REFRESH_MS = 30 * 60 * 1000L
private const val WEATHER_RETRY_MIN_MS = 10_000L
private const val WEATHER_RETRY_MAX_MS = 5 * 60 * 1000L

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(
    private val container: AppContainer,
) : ViewModel() {
    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var lastInteractionEpochMillis = System.currentTimeMillis()

    // When true (a dialog/overlay is open, e.g. editing an event), the idle
    // timer must not switch to the photo slideshow and discard the user's work.
    private var modalOpen = false

    private var reminderPoolEvents: List<CalendarEvent> = emptyList()
    private val announcedReminderKeys = mutableSetOf<String>()
    private val snoozedReminderUntil = mutableMapOf<String, Long>()

    private val weatherRefreshRequests = MutableStateFlow(0)
    private var lastWeatherCity: String? = null

    private val clockMillis = MutableStateFlow(System.currentTimeMillis())
    private val currentDate = clockMillis
        .map { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }
        .distinctUntilChanged()

    init {
        viewModelScope.launch {
            while (true) {
                delay(30_000L)
                clockMillis.value = System.currentTimeMillis()
            }
        }

        viewModelScope.launch {
            currentDate
                .flatMapLatest { today ->
                    combine(
                        container.calendarRepository.observeEventsForRange(today, today.plusDays(1)),
                        container.choreRepository.observeChores(),
                        container.agendaStateRepository.observe(today),
                        clockMillis,
                    ) { events, chores, state, now ->
                        buildTodayAgenda(today, events, chores, state, now)
                    }
                }
                .collect { agenda -> _uiState.update { it.copy(todayAgenda = agenda) } }
        }

        viewModelScope.launch {
            container.seedSampleDataIfEmpty()
        }

        viewModelScope.launch {
            container.settingsRepository.settings.collect { appSettings ->
                _uiState.update { it.copy(settings = appSettings) }
            }
        }

        viewModelScope.launch {
            container.googleAuthManager.accountState.collect { account ->
                _uiState.update { it.copy(googleAccount = account) }
            }
        }

        viewModelScope.launch {
            container.memberRepository.observeMembers().collect { members ->
                _uiState.update { it.copy(members = members) }
            }
        }

        viewModelScope.launch {
            container.choreRepository.observeChores().collect { chores ->
                _uiState.update { it.copy(chores = chores) }
            }
        }

        viewModelScope.launch {
            currentDate
                .flatMapLatest { today ->
                    container.calendarRepository.observeEventsForRange(today.minusDays(1), today.plusDays(3))
                }
                .collect { events ->
                    reminderPoolEvents = events
                }
        }

        viewModelScope.launch {
            if (container.googleAuthManager.getSignedInAccount() != null) {
                syncNow()
            }
        }

        viewModelScope.launch {
            combine(
                container.settingsRepository.settings
                    .map { it.photoClockWeatherOverlay to it.weatherCity.trim() }
                    .distinctUntilChanged(),
                weatherRefreshRequests,
            ) { config, _ -> config }
                .collectLatest { (enabled, city) ->
                    if (!enabled) return@collectLatest
                    if (city != lastWeatherCity) {
                        lastWeatherCity = city
                        _uiState.update { it.copy(weather = WeatherUiState()) }
                    }
                    runWeatherLoop(city)
                }
        }
    }

    private suspend fun runWeatherLoop(city: String) {
        var retryDelay = WEATHER_RETRY_MIN_MS
        while (true) {
            _uiState.update { it.copy(weather = it.weather.copy(isLoading = true)) }
            when (val result = WeatherService.fetchWeather(container.appContext, city)) {
                is WeatherResult.Success -> {
                    _uiState.update {
                        it.copy(weather = WeatherUiState(snapshot = result.snapshot))
                    }
                    retryDelay = WEATHER_RETRY_MIN_MS
                    delay(WEATHER_REFRESH_MS)
                }
                is WeatherResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            weather = it.weather.copy(
                                errorMessage = result.reason,
                                isLoading = false,
                            ),
                        )
                    }
                    delay(retryDelay)
                    retryDelay = (retryDelay * 2).coerceAtMost(WEATHER_RETRY_MAX_MS)
                }
            }
        }
    }

    fun refreshWeather() {
        weatherRefreshRequests.update { it + 1 }
    }

    private fun buildTodayAgenda(
        today: LocalDate,
        events: List<CalendarEvent>,
        chores: List<com.familyhub.display.data.model.ChoreTask>,
        state: AgendaDayState,
        nowMillis: Long,
    ): TodayAgendaUiState {
        val zone = ZoneId.systemDefault()
        val timeFormat = DateTimeFormatter.ofPattern("h:mm a")
        fun format(millis: Long) = Instant.ofEpochMilli(millis).atZone(zone).format(timeFormat)

        val eventItems = events
            .sortedWith(compareBy<CalendarEvent>({ !it.allDay }, { it.startEpochMillis }))
            .map { event ->
                val key = "event:${event.id}-${event.startEpochMillis}"
                val endMillis = event.endEpochMillis ?: (event.startEpochMillis + 60 * 60_000L)
                AgendaItem(
                    key = key,
                    kind = AgendaItemKind.EVENT,
                    title = event.title,
                    timeLabel = when {
                        event.allDay -> "All day"
                        event.endEpochMillis != null ->
                            "${format(event.startEpochMillis)} – ${format(event.endEpochMillis)}"
                        else -> format(event.startEpochMillis)
                    },
                    memberId = event.memberId,
                    isDone = key in state.doneEventKeys,
                    isPast = !event.allDay && endMillis <= nowMillis,
                    isOngoing = !event.allDay && nowMillis in event.startEpochMillis until endMillis,
                )
            }

        val todoItems = chores
            .filter { chore ->
                // Weekly chores already finished earlier this week are not today's to-dos.
                chore.frequency == com.familyhub.display.data.model.ChoreFrequency.DAILY ||
                    today in chore.completedDates ||
                    !com.familyhub.display.data.repository.ChoreRepository.isCompletedInCurrentPeriod(chore, today)
            }
            .map { chore ->
                AgendaItem(
                    key = "chore:${chore.id}",
                    kind = AgendaItemKind.CHORE,
                    title = chore.title,
                    timeLabel = if (chore.frequency == com.familyhub.display.data.model.ChoreFrequency.DAILY) {
                        "Daily to-do"
                    } else {
                        "This week"
                    },
                    memberId = chore.memberId,
                    isDone = com.familyhub.display.data.repository.ChoreRepository
                        .isCompletedInCurrentPeriod(chore, today),
                    choreId = chore.id,
                    points = chore.points,
                )
            }
            .sortedBy { it.isDone }

        return TodayAgendaUiState(
            date = today,
            events = eventItems,
            todos = todoItems,
            dismissed = state.dismissed,
        )
    }

    fun toggleAgendaItemDone(item: AgendaItem) {
        when (item.kind) {
            AgendaItemKind.CHORE -> {
                val chore = _uiState.value.chores.firstOrNull { it.id == item.choreId } ?: return
                toggleChore(chore)
            }
            AgendaItemKind.EVENT -> {
                val today = _uiState.value.todayAgenda.date
                viewModelScope.launch {
                    container.agendaStateRepository.update(today) { state ->
                        val keys = if (item.key in state.doneEventKeys) {
                            state.doneEventKeys - item.key
                        } else {
                            state.doneEventKeys + item.key
                        }
                        state.copy(doneEventKeys = keys)
                    }
                }
            }
        }
    }

    fun setTodayAgendaDismissed(dismissed: Boolean) {
        val today = _uiState.value.todayAgenda.date
        viewModelScope.launch {
            container.agendaStateRepository.update(today) { it.copy(dismissed = dismissed) }
        }
    }

    fun toggleChore(chore: com.familyhub.display.data.model.ChoreTask) {
        viewModelScope.launch {
            container.choreRepository.toggleCompletedForPeriod(chore)
        }
    }

    fun saveChore(chore: com.familyhub.display.data.model.ChoreTask) {
        viewModelScope.launch {
            container.choreRepository.upsert(chore)
        }
    }

    fun deleteChore(choreId: Long) {
        viewModelScope.launch {
            container.choreRepository.delete(choreId)
        }
    }

    /**
     * Checks whether any timed event is entering its reminder window and, if so,
     * sets [MainUiState.activeReminderEvent] and returns the newly triggered event
     * so the host can speak it aloud via TTS.
     */
    fun checkUpcomingReminders(
        nowMillis: Long = System.currentTimeMillis(),
        isSleeping: Boolean = false,
    ): CalendarEvent? {
        if (isSleeping) return null
        val leadMs = _uiState.value.settings.reminderLeadMinutes.coerceIn(1, 120) * 60_000L
        val graceAfterStartMs = 2 * 60_000L

        for (event in reminderPoolEvents) {
            if (event.allDay) continue
            val key = "${event.id}-${event.startEpochMillis}"
            if (key in announcedReminderKeys) continue

            val snoozedUntil = snoozedReminderUntil[key]
            val due = if (snoozedUntil != null) {
                nowMillis >= snoozedUntil && nowMillis <= event.startEpochMillis + 30 * 60_000L
            } else {
                nowMillis >= (event.startEpochMillis - leadMs) &&
                    nowMillis <= (event.startEpochMillis + graceAfterStartMs)
            }
            if (due) {
                announcedReminderKeys += key
                snoozedReminderUntil.remove(key)
                _uiState.update { it.copy(activeReminderEvent = event) }
                return event
            }
        }
        return null
    }

    fun dismissReminder() {
        _uiState.update { it.copy(activeReminderEvent = null) }
    }

    fun snoozeReminder(minutes: Int = 5) {
        val current = _uiState.value.activeReminderEvent ?: return
        val key = "${current.id}-${current.startEpochMillis}"
        announcedReminderKeys.remove(key)
        snoozedReminderUntil[key] = System.currentTimeMillis() + minutes * 60_000L
        _uiState.update { it.copy(activeReminderEvent = null) }
    }

    fun triggerTestReminder(): CalendarEvent {
        val sample = CalendarEvent(
            id = -1L,
            title = "Emma - Piano Class",
            notes = "Bring sheet music & water bottle",
            type = com.familyhub.display.data.model.EventType.KIDS_CLASS,
            startEpochMillis = System.currentTimeMillis() +
                _uiState.value.settings.reminderLeadMinutes * 60_000L,
            allDay = false,
        )
        _uiState.update { it.copy(activeReminderEvent = sample) }
        return sample
    }

    fun addMember(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val existing = _uiState.value.members
            val color = com.familyhub.display.ui.theme.MemberColorPalette[
                existing.size % com.familyhub.display.ui.theme.MemberColorPalette.size,
            ]
            container.memberRepository.upsert(
                com.familyhub.display.data.model.FamilyMember(
                    name = trimmed,
                    colorArgb = color,
                    sortOrder = existing.size,
                ),
            )
        }
    }

    fun deleteMember(memberId: Long) {
        viewModelScope.launch {
            container.memberRepository.delete(memberId)
        }
    }

    fun updateMemberColor(member: com.familyhub.display.data.model.FamilyMember) {
        viewModelScope.launch {
            val palette = com.familyhub.display.ui.theme.MemberColorPalette
            val nextIndex = (palette.indexOf(member.colorArgb) + 1).mod(palette.size)
            container.memberRepository.upsert(member.copy(colorArgb = palette[nextIndex]))
        }
    }

    fun onUserInteraction() {
        lastInteractionEpochMillis = System.currentTimeMillis()
    }

    fun setModalOpen(open: Boolean) {
        modalOpen = open
        if (open) lastInteractionEpochMillis = System.currentTimeMillis()
    }

    fun checkIdleTimeout(nowMillis: Long = System.currentTimeMillis()) {
        val timeoutMinutes = _uiState.value.settings.calendarIdleTimeoutMinutes
        if (_uiState.value.mode != DisplayMode.CALENDAR || timeoutMinutes <= 0 || modalOpen) {
            return
        }

        val idleMillis = nowMillis - lastInteractionEpochMillis
        if (idleMillis >= timeoutMinutes * 60_000L) {
            switchToPhotos()
        }
    }

    fun switchToPhotos() {
        _uiState.update { it.copy(mode = DisplayMode.PHOTOS) }
    }

    fun switchToCalendarFromDoubleTap() {
        lastInteractionEpochMillis = System.currentTimeMillis()
        _uiState.update { it.copy(mode = DisplayMode.CALENDAR) }
    }

    fun syncNow() {
        if (_uiState.value.isSyncing) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true, syncMessage = null) }
            val result = container.syncRepository.syncNow()
            result.fold(
                onSuccess = { summary ->
                    _uiState.update {
                        it.copy(isSyncing = false, syncMessage = buildSyncMessage(summary))
                    }
                },
                onFailure = { error ->
                    if (error is com.familyhub.display.data.google.GoogleConsentRequiredException) {
                        _uiState.update {
                            it.copy(
                                isSyncing = false,
                                pendingConsentIntent = error.consentIntent,
                                syncMessage = "Approve Google Calendar & Drive permissions to finish syncing.",
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isSyncing = false,
                                syncMessage = error.message ?: "Sync failed. Check settings.",
                            )
                        }
                    }
                },
            )
        }
    }

    fun clearPendingConsent() {
        _uiState.update { it.copy(pendingConsentIntent = null) }
    }

    fun onConsentResult() {
        container.googleAuthManager.refreshAccountState()
        syncNow()
    }

    private fun buildSyncMessage(
        summary: com.familyhub.display.data.repository.SyncSummary,
    ): String {
        if (summary.source == com.familyhub.display.data.repository.SyncSource.CUSTOM_CLOUD) {
            return "Sync completed"
        }
        return buildString {
            append("Synced ${summary.eventCount} events")
            if (summary.photoCount > 0) append(" and ${summary.photoCount} photos")
            summary.calendarError?.let { append("  •  Calendar: $it") }
            summary.photosError?.let { append("  •  Photos: $it") }
        }
    }

    fun signInWithGoogle() = container.googleAuthManager.getSignInIntent()

    fun handleGoogleSignInResult(data: android.content.Intent?) {
        val result = container.googleAuthManager.handleSignInResult(data)
        val signedIn = result.getOrNull()?.isSignedIn == true
        if (signedIn) {
            syncNow()
        } else {
            val error = result.exceptionOrNull()
            val statusCode = (error as? com.google.android.gms.common.api.ApiException)?.statusCode
            _uiState.update {
                it.copy(
                    syncMessage = buildString {
                        append("Google sign-in failed")
                        if (statusCode != null) append(" (code $statusCode)")
                        append(". Check the Android OAuth client (SHA-1 + package), enabled APIs, and test user.")
                    },
                )
            }
        }
    }

    fun signOutGoogle() {
        viewModelScope.launch {
            container.googleAuthManager.signOut()
            container.calendarRepository.replaceGoogleEvents(emptyList())
            container.photoRepository.replaceGooglePhotos(emptyList())
        }
    }

    fun clearSyncMessage() {
        _uiState.update { it.copy(syncMessage = null) }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            container.settingsRepository.update(transform)
        }
    }
}

enum class CalendarViewMode { WEEK, MONTH }

data class CalendarUiState(
    val viewMode: CalendarViewMode = CalendarViewMode.WEEK,
    val anchorDate: LocalDate = LocalDate.now(),
    val selectedDay: LocalDate = LocalDate.now(),
    val rangeEvents: List<CalendarEvent> = emptyList(),
    val members: List<com.familyhub.display.data.model.FamilyMember> = emptyList(),
    val upcomingEvents: List<CalendarEvent> = emptyList(),
    val showAddDialog: Boolean = false,
    val editingEvent: CalendarEvent? = null,
)

private data class RangeSpec(val mode: CalendarViewMode, val anchor: LocalDate)

fun weekStart(date: LocalDate): LocalDate {
    // Sunday-first week to match the month grid.
    val offset = (date.dayOfWeek.value % 7).toLong()
    return date.minusDays(offset)
}

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModel(
    private val container: AppContainer,
) : ViewModel() {
    private val viewMode = MutableStateFlow(CalendarViewMode.WEEK)
    private val anchorDate = MutableStateFlow(LocalDate.now())
    private val selectedDay = MutableStateFlow(LocalDate.now())
    private val dialogState = MutableStateFlow<Pair<Boolean, CalendarEvent?>>(false to null)

    init {
        viewModelScope.launch {
            val settings = container.settingsRepository.settings.first()
            viewMode.value = if (settings.weeklyViewDefault) CalendarViewMode.WEEK else CalendarViewMode.MONTH
        }
    }

    private fun rangeFor(mode: CalendarViewMode, anchor: LocalDate): Pair<LocalDate, LocalDate> {
        return when (mode) {
            CalendarViewMode.WEEK -> {
                val start = weekStart(anchor)
                start to start.plusDays(7)
            }
            CalendarViewMode.MONTH -> {
                val start = anchor.withDayOfMonth(1)
                start to start.plusMonths(1)
            }
        }
    }

    private val rangeEventsFlow = combine(viewMode, anchorDate) { m, a -> RangeSpec(m, a) }
        .flatMapLatest { spec ->
            val (start, end) = rangeFor(spec.mode, spec.anchor)
            container.calendarRepository.observeEventsForRange(start, end)
                .map { spec to it }
        }

    private val upcomingFlow = container.calendarRepository
        .observeEventsForRange(LocalDate.now(), LocalDate.now().plusDays(60))
        .map { events ->
            events.filter { it.startEpochMillis >= System.currentTimeMillis() }
                .sortedBy { it.startEpochMillis }
                .take(8)
        }

    val uiState: StateFlow<CalendarUiState> = combine(
        rangeEventsFlow,
        selectedDay,
        dialogState,
        container.memberRepository.observeMembers(),
        upcomingFlow,
    ) { (spec, rangeEvents), day, dialog, members, upcoming ->
        CalendarUiState(
            viewMode = spec.mode,
            anchorDate = spec.anchor,
            selectedDay = day,
            rangeEvents = rangeEvents,
            members = members,
            upcomingEvents = upcoming,
            showAddDialog = dialog.first,
            editingEvent = dialog.second,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalendarUiState())

    fun setViewMode(mode: CalendarViewMode) {
        viewMode.value = mode
    }

    fun selectDay(day: LocalDate) {
        selectedDay.value = day
    }

    fun goToPrevious() {
        val mode = viewMode.value
        anchorDate.value = if (mode == CalendarViewMode.WEEK) {
            anchorDate.value.minusWeeks(1)
        } else {
            anchorDate.value.minusMonths(1)
        }
        alignSelectedDayToRange()
    }

    fun goToNext() {
        val mode = viewMode.value
        anchorDate.value = if (mode == CalendarViewMode.WEEK) {
            anchorDate.value.plusWeeks(1)
        } else {
            anchorDate.value.plusMonths(1)
        }
        alignSelectedDayToRange()
    }

    fun goToToday() {
        val today = LocalDate.now()
        anchorDate.value = today
        selectedDay.value = today
    }

    private fun alignSelectedDayToRange() {
        val (start, end) = rangeFor(viewMode.value, anchorDate.value)
        if (selectedDay.value.isBefore(start) || !selectedDay.value.isBefore(end)) {
            selectedDay.value = start
        }
    }

    fun showAddDialog() {
        dialogState.value = true to null
    }

    fun showEditDialog(event: CalendarEvent) {
        dialogState.value = true to event
    }

    fun dismissDialog() {
        dialogState.value = false to null
    }

    fun saveEvent(event: CalendarEvent, scope: com.familyhub.display.data.model.EditScope) {
        viewModelScope.launch {
            container.calendarRepository.saveOccurrenceEdit(event, scope)
            dismissDialog()
        }
    }

    fun deleteEvent(event: CalendarEvent, scope: com.familyhub.display.data.model.EditScope) {
        viewModelScope.launch {
            container.calendarRepository.deleteOccurrence(event, scope)
            dismissDialog()
        }
    }

    fun moveEvent(
        occurrence: CalendarEvent,
        targetDate: LocalDate,
        scope: com.familyhub.display.data.model.EditScope,
    ) {
        viewModelScope.launch {
            container.calendarRepository.moveOccurrence(occurrence, targetDate, scope)
        }
    }

    fun addMember(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val existing = uiState.value.members
            val palette = com.familyhub.display.ui.theme.MemberColorPalette
            container.memberRepository.upsert(
                com.familyhub.display.data.model.FamilyMember(
                    name = trimmed,
                    colorArgb = palette[existing.size % palette.size],
                    sortOrder = existing.size,
                ),
            )
        }
    }
}

data class PhotoUiState(
    val photos: List<PhotoItem> = emptyList(),
    val currentIndex: Int = 0,
    val showAddDialog: Boolean = false,
    val editingPhoto: PhotoItem? = null,
)

class PhotoViewModel(
    private val container: AppContainer,
) : ViewModel() {
    private val _uiState = MutableStateFlow(PhotoUiState())
    val uiState: StateFlow<PhotoUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            container.photoRepository.observePhotos().collect { photos ->
                _uiState.update { current ->
                    val index = if (photos.isEmpty()) 0 else current.currentIndex.coerceAtMost(photos.lastIndex)
                    current.copy(photos = photos, currentIndex = index)
                }
            }
        }
    }

    fun advancePhoto() {
        val photos = _uiState.value.photos
        if (photos.isEmpty()) return
        val nextIndex = (_uiState.value.currentIndex + 1) % photos.size
        _uiState.update { it.copy(currentIndex = nextIndex) }
    }

    fun previousPhoto() {
        val photos = _uiState.value.photos
        if (photos.isEmpty()) return
        val prevIndex = (_uiState.value.currentIndex - 1 + photos.size) % photos.size
        _uiState.update { it.copy(currentIndex = prevIndex) }
    }

    fun showAddDialog() {
        _uiState.update { it.copy(showAddDialog = true, editingPhoto = null) }
    }

    fun dismissDialog() {
        _uiState.update { it.copy(showAddDialog = false, editingPhoto = null) }
    }

    fun savePhoto(photo: PhotoItem) {
        viewModelScope.launch {
            container.photoRepository.upsert(photo)
            dismissDialog()
        }
    }

    fun deletePhoto(photoId: Long) {
        viewModelScope.launch {
            container.photoRepository.delete(photoId)
            dismissDialog()
        }
    }
}

class ViewModelFactory(
    private val container: AppContainer,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return when {
            modelClass.isAssignableFrom(MainViewModel::class.java) -> MainViewModel(container) as T
            modelClass.isAssignableFrom(CalendarViewModel::class.java) -> CalendarViewModel(container) as T
            modelClass.isAssignableFrom(PhotoViewModel::class.java) -> PhotoViewModel(container) as T
            else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
