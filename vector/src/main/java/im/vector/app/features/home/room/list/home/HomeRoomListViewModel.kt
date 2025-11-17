/*
 * Copyright 2022-2024 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial
 * Please see LICENSE files in the repository root for full details.
 */

package im.vector.app.features.home.room.list.home

import android.widget.ImageView
import androidx.lifecycle.asFlow
import androidx.paging.PagedList
import com.airbnb.mvrx.MavericksViewModelFactory
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import im.vector.app.R
import im.vector.app.SpaceStateHandler
import im.vector.app.core.di.MavericksAssistedViewModelFactory
import im.vector.app.core.di.hiltMavericksViewModelFactory
import im.vector.app.core.platform.StateView
import im.vector.app.core.platform.VectorViewModel
import im.vector.app.core.resources.DrawableProvider
import im.vector.app.core.resources.StringProvider
import im.vector.app.features.analytics.AnalyticsTracker
import im.vector.app.features.analytics.extensions.toTrackingValue
import im.vector.app.features.analytics.plan.UserProperties
import im.vector.app.features.displayname.getBestName
import im.vector.app.features.home.room.list.home.header.HomeRoomFilter
import im.vector.app.features.room.LeaveRoomPrompt
import im.vector.app.features.room.getLeaveRoomWarning
import im.vector.lib.strings.CommonStrings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import org.matrix.android.sdk.api.extensions.orFalse
import org.matrix.android.sdk.api.query.QueryStringValue
import org.matrix.android.sdk.api.query.RoomCategoryFilter
import org.matrix.android.sdk.api.query.RoomTagQueryFilter
import org.matrix.android.sdk.api.query.SpaceFilter
import org.matrix.android.sdk.api.query.toActiveSpaceOrNoFilter
import org.matrix.android.sdk.api.session.Session
import org.matrix.android.sdk.api.session.getRoom
import org.matrix.android.sdk.api.session.getUserOrDefault
import org.matrix.android.sdk.api.session.room.RoomSortOrder
import org.matrix.android.sdk.api.session.room.RoomSummaryQueryParams
import org.matrix.android.sdk.api.session.room.UpdatableLivePageResult
import org.matrix.android.sdk.api.session.room.model.Membership
import org.matrix.android.sdk.api.session.room.model.RoomSummary
import org.matrix.android.sdk.api.session.room.model.localecho.RoomLocalEcho
import org.matrix.android.sdk.api.session.room.model.tag.RoomTag
import org.matrix.android.sdk.api.session.room.roomSummaryQueryParams
import org.matrix.android.sdk.api.util.Optional
import org.matrix.android.sdk.api.util.toMatrixItem
import org.matrix.android.sdk.api.util.toOption
import org.matrix.android.sdk.flow.flow
import timber.log.Timber

import org.matrix.android.sdk.api.session.room.spaceSummaryQueryParams
import org.matrix.android.sdk.api.session.space.model.TopLevelSpaceComparator
import org.matrix.android.sdk.api.session.events.model.toModel
import org.matrix.android.sdk.api.session.room.accountdata.RoomAccountDataTypes
import org.matrix.android.sdk.api.session.space.model.SpaceOrderContent

class HomeRoomListViewModel @AssistedInject constructor(
        @Assisted initialState: HomeRoomListViewState,
        private val session: Session,
        private val spaceStateHandler: SpaceStateHandler,
        private val preferencesStore: HomeLayoutPreferencesStore,
        private val stringProvider: StringProvider,
        private val drawableProvider: DrawableProvider,
        private val analyticsTracker: AnalyticsTracker,
) : VectorViewModel<HomeRoomListViewState, HomeRoomListAction, HomeRoomListViewEvents>(initialState) {

    @AssistedFactory
    interface Factory : MavericksAssistedViewModelFactory<HomeRoomListViewModel, HomeRoomListViewState> {
        override fun create(initialState: HomeRoomListViewState): HomeRoomListViewModel
    }

    companion object : MavericksViewModelFactory<HomeRoomListViewModel, HomeRoomListViewState> by hiltMavericksViewModelFactory()

    private val pagedListConfig = PagedList.Config.Builder()
            .setPageSize(30)
            .setInitialLoadSizeHint(50)
            .setEnablePlaceholders(true)
            .setPrefetchDistance(10)
            .build()

    val filteredPagedRoomSummariesLive: UpdatableLivePageResult by lazy {
        val builder = RoomSummaryQueryParams.Builder().also {
            it.memberships = listOf(Membership.JOIN)
            it.spaceFilter = spaceStateHandler.getCurrentSpace()?.roomId.toActiveSpaceOrNoFilter()
        }
        val params = getFilteredQueryParams(initialState.headersData.currentFilter, builder.build())
        val sortOrder = RoomSortOrder.ACTIVITY
        session.roomService().getFilteredPagedRoomSummariesLive(
                params,
                pagedListConfig,
                sortOrder
        )
    }

    private val allRoomsFlow: Flow<List<RoomSummary>> = session.flow().liveRoomSummaries(
            roomSummaryQueryParams {
                memberships = listOf(Membership.JOIN)
                roomCategoryFilter = RoomCategoryFilter.ONLY_ROOMS // Только чаты, исключая папки
            },
            sortOrder = RoomSortOrder.ACTIVITY // Самые свежие вверху
    )

    private val orphanRoomsFlow: Flow<List<RoomSummary>> = session.flow().liveRoomSummaries(
            roomSummaryQueryParams {
                memberships = listOf(Membership.JOIN)
                // Ключевой фильтр: ТОЛЬКО чаты, не принадлежащие ни одному пространству (папке)
                spaceFilter = SpaceFilter.OrphanRooms
            },
            sortOrder = RoomSortOrder.ACTIVITY
    )

    init {
        observeOrderPreferences()
        observeInvites()
        observeRecents()
        observeFilterTabs()
        observeSpaceChanges()
        observeSpaces()
        observeUnifiedList()
    }

    private fun observeSpaces() {
        spaceStateHandler.getSelectedSpaceFlow()
                .onStart { emit(spaceStateHandler.getCurrentSpace().toOption()) }
                .distinctUntilChanged()
                .flatMapLatest { selectedSpaceOption ->
                    if (selectedSpaceOption.getOrNull() != null) {
                        flowOf<List<RoomSummary>>(emptyList())
                    } else {
                        val rootSpacesFlow = combine(
                                session.spaceService().getSpaceSummariesLive(spaceSummaryQueryParams { memberships = listOf(Membership.JOIN) }).asFlow(),
                                session.accountDataService()
                                        .getLiveRoomAccountDataEvents(setOf(RoomAccountDataTypes.EVENT_TYPE_SPACE_ORDER))
                                        .asFlow()
                        ) { spaces, _ ->
                            val rootSpaces = spaces.filter { it.flattenParentIds.isEmpty() }
                            val orders = rootSpaces.associate {
                                it.roomId to session.getRoom(it.roomId)
                                        ?.roomAccountDataService()
                                        ?.getAccountDataEvent(RoomAccountDataTypes.EVENT_TYPE_SPACE_ORDER)
                                        ?.content.toModel<SpaceOrderContent>()
                                        ?.safeOrder()
                            }
                            rootSpaces.sortedWith(TopLevelSpaceComparator(orders))
                        }

                        combine(rootSpacesFlow, allRoomsFlow) { rootSpaces, allRooms ->
                            Timber.d("### Enrichment: Got ${rootSpaces.size} root spaces and ${allRooms.size} total rooms.")

                            rootSpaces.map { space ->
// Находим ВСЕ чаты, которые принадлежат этой папке
                                val roomsInSpace = allRooms.filter { it.flattenParentIds.contains(space.roomId) }

                                // Находим самый свежий из них
                                val latestRoomInSpace = roomsInSpace.firstOrNull()

                                if (latestRoomInSpace != null) {
                                    // СУММИРУЕМ СЧЕТЧИКИ
                                    val totalNotificationCount = roomsInSpace.sumOf { it.notificationCount }
                                    val totalHighlightCount = roomsInSpace.sumOf { it.highlightCount }

                                    // Создаем копию папки с обновленными данными
                                    space.copy(
                                            latestPreviewableEvent = latestRoomInSpace.latestPreviewableEvent,
                                            notificationCount = totalNotificationCount,
                                            highlightCount = totalHighlightCount,
                                            topic = latestRoomInSpace.displayName,
                                            hasUnreadMessages = totalNotificationCount > 0
                                    )
                                } else {
                                    // Если в папке нет чатов, возвращаем ее как есть
                                    space
                                }
                            }
                        }
                    }
                }
                .onEach { finalSpacesList ->
                    Timber.d("### observeSpaces: Updating state. Final number of spaces: ${finalSpacesList.size}")
                    setState { copy(spaces = finalSpacesList) }
                }
                .launchIn(viewModelScope)
    }

    private fun observeUnifiedList() {
        spaceStateHandler.getSelectedSpaceFlow()
                .onStart { emit(spaceStateHandler.getCurrentSpace().toOption()) }
                .distinctUntilChanged()
                .flatMapLatest { selectedSpaceOption ->
                    // Если мы находимся внутри какой-то папки, наша логика не нужна.
                    // Возвращаем поток, который установит unifiedRoomList в null, чтобы активировался PagedList.
                    if (selectedSpaceOption.getOrNull() != null) {
                        // ИЗМЕНЕНИЕ 1: Возвращаем поток, который эмитит null
                        return@flatMapLatest flow<List<RoomSummary>?> { emit(null) }
                    }

                    // --- Логика для главного экрана ("All chats") ---

                    val rootSpacesFlow = combine(
                            session.spaceService().getSpaceSummariesLive(spaceSummaryQueryParams { memberships = listOf(Membership.JOIN) }).asFlow(),
                            session.accountDataService()
                                    .getLiveRoomAccountDataEvents(setOf(RoomAccountDataTypes.EVENT_TYPE_SPACE_ORDER))
                                    .asFlow()
                    ) { spaces, _ ->
                        val rootSpaces = spaces.filter { it.flattenParentIds.isEmpty() }
                        val orders = rootSpaces.associate {
                            it.roomId to session.getRoom(it.roomId)
                                    ?.roomAccountDataService()
                                    ?.getAccountDataEvent(RoomAccountDataTypes.EVENT_TYPE_SPACE_ORDER)
                                    ?.content.toModel<SpaceOrderContent>()
                                    ?.safeOrder()
                        }
                        rootSpaces.sortedWith(TopLevelSpaceComparator(orders))
                    }

                    val enrichedSpacesFlow = combine(rootSpacesFlow, allRoomsFlow) { rootSpaces, allRooms ->
                        rootSpaces.map { space ->
                            val roomsInSpace = allRooms.filter { it.flattenParentIds.contains(space.roomId) }
                            val latestRoomInSpace = roomsInSpace.firstOrNull()

                            if (latestRoomInSpace != null) {
                                val totalNotificationCount = roomsInSpace.sumOf { it.notificationCount }
                                val totalHighlightCount = roomsInSpace.sumOf { it.highlightCount }

                                space.copy(
                                        latestPreviewableEvent = latestRoomInSpace.latestPreviewableEvent,
                                        notificationCount = totalNotificationCount,
                                        highlightCount = totalHighlightCount,
                                        topic = latestRoomInSpace.displayName,
                                        hasUnreadMessages = totalNotificationCount > 0
                                )
                            } else {
                                space
                            }
                        }
                    }

                    // ИЗМЕНЕНИЕ 2: combine теперь не обновляет state, а ВОЗВРАЩАЕТ результат.
                    combine(enrichedSpacesFlow, orphanRoomsFlow) { enrichedSpaces, orphanRooms ->
                        Timber.d("### UnifiedList Debug: Получено ${enrichedSpaces.size} папок и ${orphanRooms.size} чатов-сирот.")
                        if (enrichedSpaces.isEmpty()) {
                            Timber.w("### UnifiedList Debug: ВНИМАНИЕ! Список папок пуст.")
                        }
                        val combinedList = enrichedSpaces + orphanRooms
                        val sortedList = combinedList.sortedByDescending { it.latestPreviewableEvent?.root?.originServerTs ?: 0 }

                        // Просто возвращаем отсортированный список
                        sortedList
                    }
                }
                // ИЗМЕНЕНИЕ 3: Добавляем onEach, который и будет обновлять state.
                .onEach { unifiedList ->
                    // `unifiedList` здесь будет либо `null` (если мы внутри папки), либо отсортированный список.
                    setState { copy(unifiedRoomList = unifiedList) }
                }
                .launchIn(viewModelScope)
    }


    private fun observeSpaceChanges() {
        spaceStateHandler.getSelectedSpaceFlow()
                .distinctUntilChanged()
                .onStart {
                    emit(spaceStateHandler.getCurrentSpace().toOption())
                }
                .onEach { selectedSpaceOption ->
                    val selectedSpace = selectedSpaceOption.orNull()
                    updateEmptyState()

                    val chatFilter = if (selectedSpace == null) {
                        // Если мы в корне, нам нужны ТОЛЬКО чаты-сироты
                        SpaceFilter.OrphanRooms
                    } else {
                        // Если мы внутри папки, нам нужно ее содержимое
                        selectedSpace.roomId.toActiveSpaceOrNoFilter()
                    }

                    filteredPagedRoomSummariesLive.queryParams = filteredPagedRoomSummariesLive.queryParams.copy(
                            spaceFilter = chatFilter
                    )
                }
                .launchIn(viewModelScope)
    }

    private fun observeInvites() {
        session.flow()
                .liveRoomSummaries(
                        roomSummaryQueryParams {
                            memberships = listOf(Membership.INVITE)
                        },
                        RoomSortOrder.ACTIVITY
                ).onEach { list ->
                    setState { copy(headersData = headersData.copy(invitesCount = list.size)) }
                }.launchIn(viewModelScope)
    }

    private fun observeRecents() {
        preferencesStore.areRecentsEnabledFlow
                .distinctUntilChanged()
                .flatMapLatest { areEnabled ->
                    if (areEnabled) {
                        session.flow()
                                .liveBreadcrumbs(roomSummaryQueryParams {
                                    memberships = listOf(Membership.JOIN)
                                })
                                .map { Optional.from(it) }
                    } else {
                        flowOf(Optional.empty())
                    }.onEach { listOptional ->
                        setState { copy(headersData = headersData.copy(recents = listOptional.getOrNull())) }
                    }
                }.launchIn(viewModelScope)
    }

    private fun observeFilterTabs() {
        preferencesStore.areFiltersEnabledFlow
                .distinctUntilChanged()
                .flatMapLatest { areEnabled ->
                    getFilterTabsFlow(areEnabled)
                }.onEach { filtersOptional ->
                    val filters = filtersOptional.getOrNull()
                    if (!isCurrentFilterStillValid(filters)) {
                        changeRoomFilter(HomeRoomFilter.ALL)
                    }
                    setState {
                        copy(
                                headersData = headersData.copy(
                                        filtersList = filters,
                                )
                        )
                    }
                }.launchIn(viewModelScope)
    }

    private suspend fun isCurrentFilterStillValid(filtersList: List<HomeRoomFilter>?): Boolean {
        if (filtersList.isNullOrEmpty()) return false
        val currentFilter = awaitState().headersData.currentFilter
        return filtersList.contains(currentFilter)
    }

    private fun getFilterTabsFlow(isEnabled: Boolean): Flow<Optional<MutableList<HomeRoomFilter>>> {
        if (!isEnabled) return flowOf(Optional.empty())
        val spaceFLow = spaceStateHandler.getSelectedSpaceFlow()
                .distinctUntilChanged()
                .onStart {
                    emit(spaceStateHandler.getCurrentSpace().toOption())
                }
        val favouritesFlow =
                spaceFLow.flatMapLatest { selectedSpace ->
                    session.flow()
                            .liveRoomSummaries(
                                    RoomSummaryQueryParams.Builder().also { builder ->
                                        builder.spaceFilter = selectedSpace.orNull()?.roomId.toActiveSpaceOrNoFilter()
                                        builder.roomTagQueryFilter = RoomTagQueryFilter(true, null, null)
                                    }.build()
                            )
                }
                        .map { it.isNotEmpty() }
                        .distinctUntilChanged()

        val dmsFLow =
                spaceFLow.flatMapLatest { selectedSpace ->
                    session.flow()
                            .liveRoomSummaries(
                                    RoomSummaryQueryParams.Builder().also { builder ->
                                        builder.spaceFilter = selectedSpace.orNull()?.roomId.toActiveSpaceOrNoFilter()
                                        builder.memberships = listOf(Membership.JOIN)
                                        builder.roomCategoryFilter = RoomCategoryFilter.ONLY_DM
                                    }.build()
                            )
                }
                        .map { it.isNotEmpty() }
                        .distinctUntilChanged()

        return combine(favouritesFlow, dmsFLow) { hasFavourite, hasDm ->
            hasFavourite to hasDm
        }.map { (hasFavourite, hasDm) ->
            val filtersData = mutableListOf(
                    HomeRoomFilter.ALL,
                    HomeRoomFilter.UNREADS
            )
            if (hasFavourite) {
                filtersData.add(
                        HomeRoomFilter.FAVOURITES
                )
            }
            if (hasDm) {
                filtersData.add(
                        HomeRoomFilter.PEOPlE
                )
            }
            Optional.from(filtersData)
        }
    }

    private fun observeOrderPreferences() {
        preferencesStore.isAZOrderingEnabledFlow
                .onEach { isAZOrdering ->
                    filteredPagedRoomSummariesLive.sortOrder = if (isAZOrdering) {
                        RoomSortOrder.NAME
                    } else {
                        RoomSortOrder.ACTIVITY
                    }
                }.launchIn(viewModelScope)
    }

    private suspend fun updateEmptyState() {
        val currentFilter = awaitState().headersData.currentFilter
        val emptyState = getEmptyStateData(currentFilter, spaceStateHandler.getCurrentSpace())
        setState { copy(emptyState = emptyState) }
    }

    private fun getFilteredQueryParams(filter: HomeRoomFilter, currentParams: RoomSummaryQueryParams): RoomSummaryQueryParams {
        return when (filter) {
            HomeRoomFilter.ALL -> currentParams.copy(
                    roomCategoryFilter = null,
                    roomTagQueryFilter = null
            )
            HomeRoomFilter.UNREADS -> currentParams.copy(
                    roomCategoryFilter = RoomCategoryFilter.ONLY_WITH_NOTIFICATIONS,
                    roomTagQueryFilter = RoomTagQueryFilter(null, false, null)
            )
            HomeRoomFilter.FAVOURITES ->
                currentParams.copy(
                        roomCategoryFilter = null,
                        roomTagQueryFilter = RoomTagQueryFilter(true, null, null)
                )
            HomeRoomFilter.PEOPlE -> currentParams.copy(
                    roomCategoryFilter = RoomCategoryFilter.ONLY_DM,
                    roomTagQueryFilter = null
            )
        }
    }

    private fun getEmptyStateData(filter: HomeRoomFilter, selectedSpace: RoomSummary?): StateView.State.Empty? {
        return when (filter) {
            HomeRoomFilter.ALL ->
                if (selectedSpace != null) {
                    StateView.State.Empty(
                            title = stringProvider.getString(CommonStrings.home_empty_space_no_rooms_title, selectedSpace.displayName),
                            message = stringProvider.getString(CommonStrings.home_empty_space_no_rooms_message),
                            image = drawableProvider.getDrawable(R.drawable.ill_empty_space),
                            isBigImage = true
                    )
                } else {
                    val userName = session.getUserOrDefault(session.myUserId).toMatrixItem().getBestName()
                    StateView.State.Empty(
                            title = stringProvider.getString(CommonStrings.home_empty_no_rooms_title, userName),
                            message = stringProvider.getString(CommonStrings.home_empty_no_rooms_message),
                            image = drawableProvider.getDrawable(R.drawable.ill_empty_all_chats),
                            isBigImage = true
                    )
                }
            HomeRoomFilter.UNREADS ->
                StateView.State.Empty(
                        title = stringProvider.getString(CommonStrings.home_empty_no_unreads_title),
                        message = stringProvider.getString(CommonStrings.home_empty_no_unreads_message),
                        image = drawableProvider.getDrawable(R.drawable.ill_empty_unreads),
                        isBigImage = true,
                        imageScaleType = ImageView.ScaleType.CENTER_INSIDE
                )
            else ->
                null
        }
    }

    override fun handle(action: HomeRoomListAction) {
        when (action) {
            is HomeRoomListAction.SelectRoom -> handleSelectRoom(action)
            is HomeRoomListAction.LeaveRoom -> handleLeaveRoom(action)
            is HomeRoomListAction.ChangeRoomNotificationState -> handleChangeNotificationMode(action)
            is HomeRoomListAction.ToggleTag -> handleToggleTag(action)
            is HomeRoomListAction.ChangeRoomFilter -> handleChangeRoomFilter(action.filter)
            HomeRoomListAction.DeleteAllLocalRoom -> handleDeleteLocalRooms()
        }
    }

    private fun handleChangeRoomFilter(newFilter: HomeRoomFilter) {
        viewModelScope.launch {
            changeRoomFilter(newFilter)
        }
    }

    private suspend fun changeRoomFilter(newFilter: HomeRoomFilter) {
        val currentFilter = awaitState().headersData.currentFilter
        if (currentFilter == newFilter) {
            return
        }
        setState { copy(headersData = headersData.copy(currentFilter = newFilter)) }
        updateEmptyState()
        analyticsTracker.updateUserProperties(UserProperties(allChatsActiveFilter = newFilter.toTrackingValue()))
        filteredPagedRoomSummariesLive.queryParams = getFilteredQueryParams(newFilter, filteredPagedRoomSummariesLive.queryParams)
    }

    suspend fun getLeaveRoomWarning(roomId: String): LeaveRoomPrompt.Warning {
        return session.getLeaveRoomWarning(roomId)
    }

    private fun handleSelectRoom(action: HomeRoomListAction.SelectRoom) = withState {
        _viewEvents.post(HomeRoomListViewEvents.SelectRoom(action.roomSummary, false))
    }

    private fun handleLeaveRoom(action: HomeRoomListAction.LeaveRoom) {
        _viewEvents.post(HomeRoomListViewEvents.Loading(null))
        viewModelScope.launch {
            val value = runCatching { session.roomService().leaveRoom(action.roomId) }
                    .fold({ HomeRoomListViewEvents.Done }, { HomeRoomListViewEvents.Failure(it) })
            _viewEvents.post(value)
        }
    }

    private fun handleChangeNotificationMode(action: HomeRoomListAction.ChangeRoomNotificationState) {
        viewModelScope.launch {
            val room = session.getRoom(action.roomId)
            if (room != null) {
                try {
                    room.roomPushRuleService().setRoomNotificationState(action.notificationState)
                } catch (failure: Throwable) {
                    _viewEvents.post(HomeRoomListViewEvents.Failure(failure))
                }
            }
        }
    }

    private fun handleToggleTag(action: HomeRoomListAction.ToggleTag) {
        viewModelScope.launch {
            session.getRoom(action.roomId)?.let { room ->
                try {
                    if (room.roomSummary()?.hasTag(action.tag) == false) {
                        // Favorite and low priority tags are exclusive, so maybe delete the other tag first
                        action.tag.otherTag()
                                ?.takeIf { room.roomSummary()?.hasTag(it).orFalse() }
                                ?.let { tagToRemove ->
                                    room.tagsService().deleteTag(tagToRemove)
                                }

                        // Set the tag. We do not handle the order for the moment
                        room.tagsService().addTag(action.tag, 0.5)
                    } else {
                        room.tagsService().deleteTag(action.tag)
                    }
                } catch (failure: Throwable) {
                    _viewEvents.post(HomeRoomListViewEvents.Failure(failure))
                }
            }
        }
    }

    private fun handleDeleteLocalRooms() = withState {
        viewModelScope.launch {
            val localRoomIds = session.roomService()
                    .getRoomSummaries(roomSummaryQueryParams { roomId = QueryStringValue.Contains(RoomLocalEcho.PREFIX) })
                    .map { it.roomId }

            localRoomIds.forEach {
                session.roomService().deleteLocalRoom(it)
            }
        }
    }

    private fun String.otherTag(): String? {
        return when (this) {
            RoomTag.ROOM_TAG_FAVOURITE -> RoomTag.ROOM_TAG_LOW_PRIORITY
            RoomTag.ROOM_TAG_LOW_PRIORITY -> RoomTag.ROOM_TAG_FAVOURITE
            else -> null
        }
    }
}
