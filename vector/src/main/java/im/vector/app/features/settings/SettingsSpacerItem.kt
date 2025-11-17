package im.vector.app.features.settings

import android.view.View
import com.airbnb.epoxy.EpoxyAttribute
import com.airbnb.epoxy.EpoxyModelClass
import im.vector.app.R
import im.vector.app.core.epoxy.VectorEpoxyHolder
import im.vector.app.core.epoxy.VectorEpoxyModel

@EpoxyModelClass
abstract class SettingsSpacerItem : VectorEpoxyModel<SettingsSpacerItem.Holder>(R.layout.item_settings_spacer) {

    @EpoxyAttribute
    var height: Int? = null

    override fun bind(holder: Holder) {
        super.bind(holder)
        height?.let {
            holder.view.layoutParams.height = it
        }
    }
    class Holder : VectorEpoxyHolder()
}
