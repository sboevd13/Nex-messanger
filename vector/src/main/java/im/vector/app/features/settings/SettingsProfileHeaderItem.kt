package im.vector.app.features.settings

import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.StringRes
import com.airbnb.epoxy.EpoxyAttribute
import com.airbnb.epoxy.EpoxyModelClass

import im.vector.app.R

import im.vector.app.core.epoxy.VectorEpoxyHolder
import im.vector.app.core.epoxy.VectorEpoxyModel
import im.vector.app.features.displayname.getBestName
import im.vector.app.features.home.AvatarRenderer
import im.vector.lib.strings.CommonStrings

import org.matrix.android.sdk.api.util.MatrixItem

@EpoxyModelClass
abstract class SettingsProfileHeaderItem : VectorEpoxyModel<SettingsProfileHeaderItem.Holder>(R.layout.item_settings_profile_header) {

    @EpoxyAttribute
    lateinit var matrixItem: MatrixItem

    @EpoxyAttribute(EpoxyAttribute.Option.DoNotHash)
    lateinit var avatarRenderer: AvatarRenderer

    override fun bind(holder: Holder) {
        super.bind(holder)
        // Теперь используем MatrixItem для всех данных
        holder.displayNameView.text = "@${matrixItem.getBestName()}"

        avatarRenderer.render(matrixItem, holder.avatarImageView)
    }

    class Holder : VectorEpoxyHolder() {
        val displayNameView by bind<TextView>(R.id.settings_profile_display_name)
        val avatarImageView by bind<ImageView>(R.id.settings_profile_avatar)
    }
}
