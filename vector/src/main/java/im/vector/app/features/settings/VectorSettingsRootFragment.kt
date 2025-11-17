package im.vector.app.features.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.LinearLayoutManager
import com.airbnb.mvrx.fragmentViewModel
import com.airbnb.mvrx.withState
import dagger.hilt.android.AndroidEntryPoint
import im.vector.app.core.platform.VectorBaseFragment
import im.vector.app.databinding.FragmentSettingsRootBinding
import im.vector.app.features.analytics.plan.MobileScreen
import im.vector.app.features.home.AvatarRenderer
import im.vector.app.features.settings.notifications.VectorSettingsNotificationFragment
import javax.inject.Inject

@AndroidEntryPoint
class VectorSettingsRootFragment : VectorBaseFragment<FragmentSettingsRootBinding>(), SettingsController.Callback {

    @Inject
    lateinit var avatarRenderer: AvatarRenderer

    private val viewModel: VectorSettingsRootViewModel by fragmentViewModel()
    // Теперь передаем avatarRenderer в конструктор контроллера
    private val settingsController by lazy {
        // ИЗМЕНЕНИЕ 2: Передаем `this` (фрагмент) как listener
        SettingsController(avatarRenderer, this)
    }
    override fun getBinding(inflater: LayoutInflater, container: ViewGroup?): FragmentSettingsRootBinding {
        return FragmentSettingsRootBinding.inflate(inflater, container, false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        analyticsScreenName = MobileScreen.ScreenName.Settings
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        views.settingsRecyclerView.layoutManager = LinearLayoutManager(context)
        views.settingsRecyclerView.adapter = settingsController.adapter
    }

    // invalidate() — это главный метод для обновления UI в MvRx
    override fun invalidate() = withState(viewModel) { state ->
        // Каждый раз, когда state во ViewModel меняется,
        // мы передаем его в контроллер, и он перерисовывает список.
        settingsController.setData(state)
    }

    override fun onSettingsItemClicked(item: SettingsScreen) {
        // Получаем нашу родительскую Activity
        val parent = activity as? VectorSettingsActivity ?: return

        when (item) {
            // --- Секция 1 ---
            SettingsScreen.GENERAL -> parent.navigateTo(VectorSettingsGeneralFragment::class.java)
            SettingsScreen.PRIVACY -> parent.navigateTo(VectorSettingsSecurityPrivacyFragment::class.java)
            SettingsScreen.CHAT_AND_MEDIA -> parent.navigateTo(VectorSettingsPreferencesFragment::class.java)
            SettingsScreen.NOTIFICATIONS -> parent.navigateTo(VectorSettingsNotificationFragment::class.java)
            SettingsScreen.VOICE_AND_VIDEO -> parent.navigateTo(VectorSettingsVoiceVideoFragment::class.java)

        }
    }
}
