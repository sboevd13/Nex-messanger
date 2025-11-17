package im.vector.app.features.settings

import com.airbnb.mvrx.MavericksState
import com.airbnb.mvrx.MavericksViewModelFactory
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import im.vector.app.core.di.MavericksAssistedViewModelFactory
import im.vector.app.core.di.hiltMavericksViewModelFactory
import im.vector.app.core.platform.EmptyAction
import im.vector.app.core.platform.EmptyViewEvents
import im.vector.app.core.platform.VectorViewModel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import org.matrix.android.sdk.api.session.Session
import org.matrix.android.sdk.api.util.toMatrixItem
import org.matrix.android.sdk.flow.flow

// State оставляем как есть
data class VectorSettingsRootViewState(
        val myUserId: String = "",
        val displayName: String? = null,
        val avatarUrl: String? = null
) : MavericksState

class VectorSettingsRootViewModel @AssistedInject constructor(
        @Assisted initialState: VectorSettingsRootViewState,
        private val session: Session
) : VectorViewModel<VectorSettingsRootViewState, EmptyAction, EmptyViewEvents>(initialState) {

    @AssistedFactory
    interface Factory : MavericksAssistedViewModelFactory<VectorSettingsRootViewModel, VectorSettingsRootViewState> {
        override fun create(initialState: VectorSettingsRootViewState): VectorSettingsRootViewModel
    }

    companion object : MavericksViewModelFactory<VectorSettingsRootViewModel, VectorSettingsRootViewState> by hiltMavericksViewModelFactory()

    init {
        // ↓↓↓ ИЗМЕНЕНИЯ ЗДЕСЬ ↓↓↓
        observeMyProfile()
    }

    private fun observeMyProfile() {
        session.flow()
                .liveUser(session.myUserId)
                // Используем стандартный onEach из kotlinx.coroutines.flow
                .onEach {
                    val user = it.getOrNull()?.toMatrixItem()
                    setState {
                        copy(
                                myUserId = session.myUserId,
                                displayName = user?.displayName,
                                avatarUrl = user?.avatarUrl
                        )
                    }
                }
                // И запускаем Flow в viewModelScope
                .launchIn(viewModelScope)
    }
    // ↑↑↑ КОНЕЦ ИЗМЕНЕНИЙ ↑↑↑

    override fun handle(action: EmptyAction) {
        // Пока ничего не делаем
    }
}
