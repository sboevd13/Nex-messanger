package im.vector.app.features.settings

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.airbnb.epoxy.TypedEpoxyController
import im.vector.app.R
import im.vector.app.features.home.AvatarRenderer
import im.vector.lib.strings.CommonStrings

class SettingsController(
        private val avatarRenderer: AvatarRenderer,
        private val listener: Callback
) : TypedEpoxyController<VectorSettingsRootViewState>() {

    interface Callback {
        fun onSettingsItemClicked(item: SettingsScreen)
    }

    override fun buildModels(data: VectorSettingsRootViewState?) {
        data ?: return

        // --- ХЕДЕР ---
        val matrixItem = data.toMatrixItem()
        settingsProfileHeaderItem {
            id("profile_header")
            matrixItem(matrixItem)
            avatarRenderer(this@SettingsController.avatarRenderer)
        }

        settingsSpacerItem { id("spacer_after_header") }

        addNavigationItem(CommonStrings.settings_general_title, R.drawable.ic_settings_root_general, SettingsScreen.GENERAL, PositionInGroup.FIRST)
        addNavigationItem(CommonStrings.settings_security_and_privacy, R.drawable.ic_settings_root_security_privacy, SettingsScreen.PRIVACY, PositionInGroup.LAST)

        settingsSpacerItem { id("spacer_1") }

        // --- КАРТОЧКА 2: Уведомления, Чаты, Голос ---
        addNavigationItem(CommonStrings.settings_notifications, R.drawable.ic_settings_root_notification, SettingsScreen.NOTIFICATIONS, PositionInGroup.FIRST)
        addNavigationItem(CommonStrings.settings_preferences, R.drawable.ic_settings_root_preferences, SettingsScreen.CHAT_AND_MEDIA, PositionInGroup.MIDDLE)
        addNavigationItem(CommonStrings.preference_voice_and_video, R.drawable.ic_settings_root_call, SettingsScreen.VOICE_AND_VIDEO, PositionInGroup.LAST)
    }

    private fun addNavigationItem(@StringRes titleRes: Int, @DrawableRes iconRes: Int, screen: SettingsScreen, position: PositionInGroup) {
        settingsNavigationItem {
            id(titleRes)
            titleResId(titleRes)
            iconResId(iconRes)
            itemClickListener { this@SettingsController.listener.onSettingsItemClicked(screen) }
            positionInGroup(position) // <-- Передаем позицию
        }
    }
    // Вспомогательная функция, чтобы не писать это в buildModels
    private fun VectorSettingsRootViewState.toMatrixItem() =
            this.myUserId.let { userId ->
                org.matrix.android.sdk.api.util.MatrixItem.UserItem(userId, this.displayName, this.avatarUrl)
            }
}

enum class SettingsScreen {
    GENERAL,
    PRIVACY,
    CHAT_AND_MEDIA,
    NOTIFICATIONS,
    VOICE_AND_VIDEO
}
