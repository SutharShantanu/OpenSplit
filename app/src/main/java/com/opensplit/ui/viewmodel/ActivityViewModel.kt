package com.opensplit.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opensplit.di.AppContainer
import com.opensplit.domain.model.Activity
import com.opensplit.domain.model.ActivityType
import com.opensplit.domain.model.Group
import com.google.firebase.Timestamp
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.channelFlow
import kotlin.time.Duration.Companion.seconds

data class ActivityUiState(
    val activities: List<Activity> = emptyList(),
    val groups: List<Group> = emptyList(),
    val selectedGroupId: String? = null,
    val selectedTypeFilter: ActivityCategoryFilter = ActivityCategoryFilter.ALL,
    val searchQuery: String = "",
    val sortOrder: ActivitySortOrder = ActivitySortOrder.NEWEST_FIRST,
    val dateRangeStartMillis: Long? = null,
    val dateRangeEndMillis: Long? = null,
    val actorFilter: ActivityActorFilter = ActivityActorFilter.ANYONE,
    val unreadOnly: Boolean = false,
    /** Read/unread boundary: anything newer than this was unseen when this screen was opened. */
    val lastSeenBeforeThisVisit: Timestamp? = null
) {
    val hasActiveFilters: Boolean
        get() = selectedGroupId != null || selectedTypeFilter != ActivityCategoryFilter.ALL || searchQuery.isNotBlank() ||
            dateRangeStartMillis != null || dateRangeEndMillis != null || actorFilter != ActivityActorFilter.ANYONE || unreadOnly
}

enum class ActivityCategoryFilter(val label: String) {
    ALL("All"),
    EXPENSES("Expenses"),
    SETTLEMENTS("Settlements"),
    MEMBERS("Members")
}

enum class ActivitySortOrder(val label: String) {
    NEWEST_FIRST("Newest first"),
    OLDEST_FIRST("Oldest first"),
    GROUP_NAME("Group A–Z"),
    TYPE("By type")
}

/** Who did it: everyone, only you, or only other members. */
enum class ActivityActorFilter(val label: String) {
    ANYONE("Anyone"),
    ME("By you"),
    OTHERS("By others")
}

class ActivityViewModel(private val appContainer: AppContainer) : ViewModel() {

    private val _selectedGroupId = MutableStateFlow<String?>(null)
    private val _selectedTypeFilter = MutableStateFlow(ActivityCategoryFilter.ALL)
    private val _searchQuery = MutableStateFlow("")
    private val _sortOrder = MutableStateFlow(ActivitySortOrder.NEWEST_FIRST)
    private val _dateRange = MutableStateFlow<Pair<Long?, Long?>>(null to null)
    private val _actorFilter = MutableStateFlow(ActivityActorFilter.ANYONE)
    private val _unreadOnly = MutableStateFlow(false)
    private val _retryTrigger = MutableStateFlow(0)
    private var visitLastSeen: Timestamp? = null
    private var visitLastSeenCaptured = false

    fun retry() {
        _retryTrigger.value += 1
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setGroupFilter(groupId: String?) {
        _selectedGroupId.value = groupId
    }

    fun setTypeFilter(filter: ActivityCategoryFilter) {
        _selectedTypeFilter.value = filter
    }

    fun setSortOrder(sortOrder: ActivitySortOrder) {
        _sortOrder.value = sortOrder
    }

    fun setDateRange(startMillis: Long?, endMillis: Long?) {
        _dateRange.value = startMillis to endMillis
    }

    fun setActorFilter(filter: ActivityActorFilter) { _actorFilter.value = filter }
    fun setUnreadOnly(on: Boolean) { _unreadOnly.value = on }

    val currentUserId: String
        get() = appContainer.authRepository.currentUserId ?: ""

    fun markAllRead() {
        viewModelScope.launch {
            val now = System.currentTimeMillis() / 1000L
            visitLastSeen = Timestamp(now, 0)
            visitLastSeenCaptured = true
            appContainer.userPreferencesRepository.setLastSeenActivity(now)
            retry()
        }
    }

    fun clearFilters() {
        _selectedGroupId.value = null; _selectedTypeFilter.value = ActivityCategoryFilter.ALL; _searchQuery.value = ""
        _sortOrder.value = ActivitySortOrder.NEWEST_FIRST; _dateRange.value = null to null
        _actorFilter.value = ActivityActorFilter.ANYONE; _unreadOnly.value = false
    }

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    val uiState: StateFlow<ScreenState<ActivityUiState>> = _retryTrigger
        .flatMapLatest {
            flow {
                emit(ScreenState.Loading)
                val uid = appContainer.authRepository.getCurrentUserId()
                if (uid == null) {
                    emit(ScreenState.Error("User not logged in", ::retry))
                    return@flow
                }

                // Capture the read/unread boundary before overwriting it, so items can still be
                // shown as unread for the duration of this visit. Bounded by a timeout so a slow
                // or unreachable backend can't hang the whole feed on this one-shot read.
                // Unread boundary = what this device had seen before this visit. Captured once so a
                // pull-to-refresh retry doesn't mark everything read mid-visit; the dashboard advances
                // the marker itself while the tab is open.
                val previousLastSeen: Timestamp? = visitLastSeen ?: run {
                    val secs = appContainer.userPreferencesRepository.lastSeenActivityFlow.first()
                    (if (secs > 0) Timestamp(secs, 0) else null).also { visitLastSeen = it; visitLastSeenCaptured = true }
                }

                appContainer.groupRepository.getGroupsForUser(uid).flatMapLatest { groups ->
                    val groupIds = groups.map { it.id }
                    val loggedActivitiesFlow = appContainer.activityRepository.getActivityForUser(uid, groupIds)

                    // Resolve every group member's display name so the feed can say *who* did
                    // what — activity from other members is the whole point of a shared feed.
                    var friendsMap: Map<String, String> = emptyMap()
                    val memberIds = groups.flatMap { it.memberIds }.distinct()
                    val namesFlow = kotlinx.coroutines.flow.flow {
                        emit(memberIds.associateWith { id -> appContainer.userRepository.getUser(id)?.displayName.orEmpty() })
                    }.onStart { emit(emptyMap()) }

                    fun actorName(actorUid: String): String = when {
                        actorUid == uid -> "You"
                        friendsMap.containsKey(actorUid) && !friendsMap[actorUid].isNullOrBlank() -> friendsMap[actorUid] ?: "Someone"
                        else -> "Someone"
                    }

                    val expensesFlows = groupIds.map { appContainer.expenseRepository.getExpensesForGroup(it) }
                    val combinedExpensesFlow = if (expensesFlows.isEmpty()) flowOf(emptyList()) else combine(expensesFlows) { arrays -> arrays.flatMap { it } }

                    val settlementsFlows = groupIds.map { gId ->
                        appContainer.settlementRepository.getSettlementsForGroup(gId).map { list -> list.map { it to gId } }
                    }
                    val combinedSettlementsFlow = if (settlementsFlows.isEmpty()) flowOf(emptyList()) else combine(settlementsFlows) { arrays -> arrays.flatMap { it } }

                    val rawActivitiesFlow = combine(
                        loggedActivitiesFlow,
                        combinedExpensesFlow,
                        combinedSettlementsFlow,
                        namesFlow
                    ) { logged, expenses, settlements, names ->
                        friendsMap = names
                        val allActivities = mutableListOf<Activity>()
                        // Repository-logged entries are already written in actor-prefixed style
                        // ("added member 'X'"), so just prepend the resolved name.
                        // Expenses, settlements and group creation are rebuilt below from the data
                        // itself; their logged copies would show every event twice.
                        val expenseIds = expenses.map { it.id }.toSet()
                        val settlementIds = settlements.map { it.first.id }.toSet()
                        allActivities.addAll(
                            logged.filterNot {
                                it.type == ActivityType.GROUP_CREATED ||
                                    (it.type == ActivityType.EXPENSE_ADDED && it.relatedExpenseId in expenseIds && !it.message.startsWith("restored")) ||
                                    (it.type == ActivityType.SETTLEMENT_ADDED && it.relatedExpenseId in settlementIds)
                            }.map { it.copy(message = "${actorName(it.actorUid)} ${it.message}") }
                        )

                        groups.forEach { group ->
                            allActivities.add(
                                Activity(
                                    id = "grp_${group.id}",
                                    type = ActivityType.GROUP_CREATED,
                                    actorUid = group.createdBy,
                                    message = "${actorName(group.createdBy)} created group '${group.name}'",
                                    timestamp = group.createdAt,
                                    groupId = group.id
                                )
                            )
                        }

                        expenses.forEach { exp ->
                            val groupName = groups.find { it.id == exp.groupId }?.name ?: "Group"
                            val formattedAmt = com.opensplit.util.CurrencyFormatter.format(exp.amount, exp.currency)
                            allActivities.add(
                                Activity(
                                    id = "exp_${exp.id}",
                                    type = ActivityType.EXPENSE_ADDED,
                                    actorUid = exp.createdBy,
                                    message = "${actorName(exp.createdBy)} added '${exp.description}' ($formattedAmt) in '$groupName'",
                                    timestamp = exp.date,
                                    relatedExpenseId = exp.id,
                                    groupId = exp.groupId
                                )
                            )
                        }

                        settlements.forEach { (set, gId) ->
                            val formattedAmt = com.opensplit.util.CurrencyFormatter.format(set.amount, set.currency)
                            allActivities.add(
                                Activity(
                                    id = "set_${set.id}",
                                    type = ActivityType.SETTLEMENT_ADDED,
                                    actorUid = set.fromUid,
                                    message = "${actorName(set.fromUid)} paid ${if (set.toUid == uid) "you" else actorName(set.toUid)} $formattedAmt",
                                    timestamp = set.date,
                                    groupId = gId
                                )
                            )
                        }

                        allActivities.distinctBy { "${it.type}_${it.message}_${it.timestamp.seconds}" }
                    }

                    val extraFilters = combine(_actorFilter, _unreadOnly) { actor, unread -> actor to unread }
                    val filtersFlow = combine(
                        _selectedGroupId,
                        _selectedTypeFilter,
                        _searchQuery,
                        _sortOrder,
                        combine(_dateRange, extraFilters) { range, extra -> range to extra }
                    ) { selectedGroup, selectedType, query, sort, rest ->
                        listOf(selectedGroup, selectedType, query, sort, rest.first, rest.second)
                    }

                    combine(rawActivitiesFlow, filtersFlow) { distinctActivities, filterList ->
                        val selectedGroup = filterList[0] as? String
                        val selectedType = filterList[1] as ActivityCategoryFilter
                        val query = filterList[2] as String
                        val sort = filterList[3] as ActivitySortOrder
                        @Suppress("UNCHECKED_CAST")
                        val dateRangePair = filterList[4] as Pair<Long?, Long?>
                        @Suppress("UNCHECKED_CAST")
                        val extra = filterList[5] as Pair<ActivityActorFilter, Boolean>
                        val actorFilter = extra.first
                        val unreadOnly = extra.second
                        val rangeStart = dateRangePair.first
                        val rangeEnd = dateRangePair.second

                        var filtered = distinctActivities

                        // Who did it
                        filtered = when (actorFilter) {
                            ActivityActorFilter.ANYONE -> filtered
                            ActivityActorFilter.ME -> filtered.filter { it.actorUid == uid }
                            ActivityActorFilter.OTHERS -> filtered.filter { it.actorUid != uid }
                        }
                        // Unread only: items after last visit initiated by others
                        if (unreadOnly) {
                            val seen = previousLastSeen?.seconds ?: 0L
                            filtered = filtered.filter { it.timestamp.seconds > seen && it.actorUid != uid }
                        }

                        // Filter by date range
                        if (rangeStart != null) {
                            filtered = filtered.filter { it.timestamp.toDate().time >= rangeStart }
                        }
                        if (rangeEnd != null) {
                            filtered = filtered.filter { it.timestamp.toDate().time <= rangeEnd }
                        }

                        // Filter by Group
                        if (!selectedGroup.isNullOrBlank()) {
                            val targetGroup = groups.find { it.id == selectedGroup }
                            if (targetGroup != null) {
                                filtered = filtered.filter { it.message.contains(targetGroup.name, ignoreCase = true) }
                            }
                        }

                        // Filter by Category
                        when (selectedType) {
                            ActivityCategoryFilter.ALL -> {}
                            ActivityCategoryFilter.EXPENSES -> {
                                filtered = filtered.filter {
                                    it.type == ActivityType.EXPENSE_ADDED ||
                                            it.type == ActivityType.EXPENSE_EDITED ||
                                            it.type == ActivityType.EXPENSE_DELETED ||
                                            it.type == ActivityType.COMMENT_ADDED
                                }
                            }
                            ActivityCategoryFilter.SETTLEMENTS -> {
                                filtered = filtered.filter { it.type == ActivityType.SETTLEMENT_ADDED }
                            }
                            ActivityCategoryFilter.MEMBERS -> {
                                filtered = filtered.filter {
                                    it.type == ActivityType.MEMBER_ADDED ||
                                            it.type == ActivityType.MEMBER_REMOVED ||
                                            it.type == ActivityType.GROUP_CREATED
                                }
                            }
                        }

                        // Search query filtering
                        if (query.isNotBlank()) {
                            filtered = filtered.filter {
                                it.message.contains(query, ignoreCase = true)
                            }
                        }

                        // Sorting
                        val groupName: (Activity) -> String = { a -> groups.firstOrNull { it.id == a.groupId }?.name ?: "" }
                        filtered = when (sort) {
                            ActivitySortOrder.NEWEST_FIRST -> filtered.sortedByDescending { it.timestamp.seconds }
                            ActivitySortOrder.OLDEST_FIRST -> filtered.sortedBy { it.timestamp.seconds }
                            ActivitySortOrder.GROUP_NAME -> filtered.sortedWith(compareBy<Activity> { groupName(it).lowercase() }.thenByDescending { it.timestamp.seconds })
                            ActivitySortOrder.TYPE -> filtered.sortedWith(compareBy<Activity> { it.type.ordinal }.thenByDescending { it.timestamp.seconds })
                        }

                        ScreenState.Success(
                            ActivityUiState(
                                activities = filtered,
                                groups = groups,
                                selectedGroupId = selectedGroup,
                                selectedTypeFilter = selectedType,
                                searchQuery = query,
                                sortOrder = sort,
                                dateRangeStartMillis = rangeStart,
                                dateRangeEndMillis = rangeEnd,
                                actorFilter = actorFilter,
                                unreadOnly = unreadOnly,
                                lastSeenBeforeThisVisit = previousLastSeen
                            )
                        )
                    }
                }.catch { e ->
                    emit(ScreenState.Error(e.message ?: "Failed to load activity feed", ::retry))
                }.collect { emit(it) }
            }
                // If a Firestore listener never emits (e.g. backend unreachable), fail fast with a
                // retryable error instead of spinning forever. Only the first emission is watched:
                // a live listener that is simply idle must not be torn down.
                .let { upstream ->
                    channelFlow {
                        var gotFirst = false
                        launch {
                            delay(15.seconds)
                            if (!gotFirst) send(ScreenState.Error("Taking too long to load — check your connection and try again.", ::retry))
                        }
                        upstream.collect { gotFirst = true; send(it) }
                    }
                }
                .catch { e -> emit(ScreenState.Error(e.message ?: "An unexpected error occurred", ::retry)) }
        }
        // Build the feed off the main thread, and keep it warm across tab switches: re-subscribing
        // on every visit rebuilt it mid tab-transition and the slide animation was skipped.
        .flowOn(kotlinx.coroutines.Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5 * 60_000), ScreenState.Loading)
}

