/*
 * Copyright 2022-2024 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial
 * Please see LICENSE files in the repository root for full details.
 */

package im.vector.app.features.home.room.list.home

import androidx.paging.PagedList
import com.airbnb.epoxy.EpoxyController
import im.vector.app.core.platform.StateView
import im.vector.app.features.home.RoomListDisplayMode
import im.vector.app.features.home.room.list.RoomListListener
import im.vector.app.features.home.room.list.RoomSummaryItemFactory
import im.vector.app.features.home.room.list.RoomSummaryPlaceHolderItem_
import im.vector.app.features.settings.FontScalePreferences
import org.matrix.android.sdk.api.session.room.ResultBoundaries
import org.matrix.android.sdk.api.session.room.members.ChangeMembershipState
import org.matrix.android.sdk.api.session.room.model.RoomSummary
import timber.log.Timber // <-- УБЕДИТЕСЬ, ЧТО ЭТОТ ИМПОРТ ЕСТЬ
import javax.inject.Inject

class HomeFilteredRoomsController @Inject constructor(
        private val roomSummaryItemFactory: RoomSummaryItemFactory,
        fontScalePreferences: FontScalePreferences,
) : EpoxyController() {

    private var roomChangeMembershipStates: Map<String, ChangeMembershipState>? = null
        set(value) {
            field = value
            requestModelBuild()
        }

    var listener: RoomListListener? = null

    private var emptyStateData: StateView.State.Empty? = null
    private val shouldUseSingleLine: Boolean
    private var unifiedList: List<RoomSummary> = emptyList()
    private var pagedList: PagedList<RoomSummary>? = null
    var initialLoadOccurred = false

    init {
        val fontScale = fontScalePreferences.getResolvedFontScaleValue()
        shouldUseSingleLine = fontScale.scale > FontScalePreferences.SCALE_LARGE
    }

    fun submitUnifiedList(list: List<RoomSummary>) {
        Timber.d("### Controller: submitUnifiedList позван с ${list.size} элементами.")
        this.unifiedList = list
        this.pagedList = null
        this.initialLoadOccurred = true
        requestModelBuild()
    }

    fun submitRoomsList(roomsList: PagedList<RoomSummary>) {
        Timber.d("### Controller: submitRoomsList позван с ${roomsList.size} элементами.")
        this.pagedList = roomsList
        this.unifiedList = emptyList()
        // ФИНАЛЬНАЯ ПРАВКА: Устанавливаем флаг здесь тоже, чтобы empty state работал внутри папок
        this.initialLoadOccurred = true
        requestModelBuild()
    }

    override fun buildModels() {
        Timber.d("### Controller: buildModels() запущен. unifiedList: ${unifiedList.size}, pagedList: ${pagedList?.size ?: "null"}, initialLoad: $initialLoadOccurred")
        val finalListener = listener ?: return

        val itemsToRender: List<RoomSummary?> = when {
            unifiedList.isNotEmpty() -> unifiedList
            pagedList != null -> pagedList!!
            else -> emptyList()
        }
        Timber.d("### Controller: itemsToRender содержит ${itemsToRender.size} элементов.")

        if (itemsToRender.isEmpty()) {
            if (initialLoadOccurred) {
                Timber.d("### Controller: Рисуем EMPTY STATE.")
                val emptyStateData = this.emptyStateData
                if (emptyStateData != null) {
                    roomListEmptyItem {
                        id("state_item")
                        emptyData(emptyStateData)
                    }
                }
            } else {
                Timber.d("### Controller: Ничего не рисуем, ждем initialLoad.")
            }
            return
        }

        Timber.d("### Controller: Рендерим ${itemsToRender.size} моделей.")
        itemsToRender.forEachIndexed { index, roomSummary ->
            if (roomSummary == null) {
                RoomSummaryPlaceHolderItem_()
                        .id("placeholder_$index")
                        .useSingleLineForLastEvent(shouldUseSingleLine)
                        .addTo(this)
            } else {
                add(roomSummaryItemFactory.create(
                        roomSummary = roomSummary,
                        roomChangeMembershipStates = roomChangeMembershipStates.orEmpty(),
                        selectedRoomIds = emptySet(),
                        displayMode = RoomListDisplayMode.ROOMS,
                        listener = finalListener,
                        singleLineLastEvent = shouldUseSingleLine
                ))
            }
        }
    }

    fun boundaryChange(boundary: ResultBoundaries) {
        Timber.d("### Controller: boundaryChange позван.")
        val boundaryHasLoadedSomething = boundary.frontLoaded || boundary.zeroItemLoaded
        if (initialLoadOccurred != boundaryHasLoadedSomething) {
            initialLoadOccurred = boundaryHasLoadedSomething
            if (initialLoadOccurred) {
                requestModelBuild()
            }
        }
    }

    fun submitEmptyStateData(state: StateView.State.Empty?) {
        Timber.d("### Controller: submitEmptyStateData позван.")
        if (state != this.emptyStateData) {
            this.emptyStateData = state
            requestModelBuild()
        }
    }
}
