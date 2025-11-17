package im.vector.app.features.settings

import android.graphics.Color
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.view.isVisible
import com.airbnb.epoxy.EpoxyAttribute
import com.airbnb.epoxy.EpoxyModelClass
import com.airbnb.epoxy.EpoxyModelWithHolder
import im.vector.app.R
import im.vector.app.core.epoxy.ClickListener
import im.vector.app.core.epoxy.VectorEpoxyHolder
import im.vector.app.core.epoxy.onClick
import im.vector.app.features.themes.ThemeUtils
import androidx.core.content.ContextCompat

// Определяем enum для позиции
enum class PositionInGroup {
    FIRST, MIDDLE, LAST, ALONE
}

@EpoxyModelClass
abstract class SettingsNavigationItem : EpoxyModelWithHolder<SettingsNavigationItem.Holder>() {

    @StringRes
    @EpoxyAttribute
    var titleResId: Int? = null

    @DrawableRes
    @EpoxyAttribute
    var iconResId: Int? = null

    // Новый атрибут для позиции
    @EpoxyAttribute
    var positionInGroup: PositionInGroup = PositionInGroup.ALONE

    @EpoxyAttribute(EpoxyAttribute.Option.DoNotHash)
    var itemClickListener: ClickListener? = null

    override fun bind(holder: Holder) {
        super.bind(holder)
        holder.titleView.setText(titleResId ?: 0)
        holder.iconView.setImageResource(iconResId ?: 0)

        val iconColor = ThemeUtils.getColor(holder.view.context, com.google.android.material.R.attr.colorOnSurface)
        DrawableCompat.setTint(holder.iconView.drawable, iconColor)

        holder.view.onClick(itemClickListener)

        val rippleBackgroundRes = when (positionInGroup) {
            PositionInGroup.FIRST -> R.drawable.ripple_settings_item_top
            PositionInGroup.MIDDLE -> R.drawable.ripple_settings_item_middle
            PositionInGroup.LAST -> R.drawable.ripple_settings_item_bottom
            PositionInGroup.ALONE -> R.drawable.ripple_settings_item_alone
        }

        // Применяем фон к кликабельной области
        holder.clickableArea.setBackgroundResource(rippleBackgroundRes)
        holder.clickableArea.onClick(itemClickListener)

        holder.divider.isVisible = positionInGroup != PositionInGroup.LAST && positionInGroup != PositionInGroup.ALONE
        // Показываем разделитель для всех, кроме последнего элемента
        holder.divider.isVisible = positionInGroup != PositionInGroup.LAST && positionInGroup != PositionInGroup.ALONE
    }

    override fun getDefaultLayout(): Int {
        // Нам нужен новый layout с разделителем
        return R.layout.item_settings_navigation_card
    }

    class Holder : VectorEpoxyHolder() {
        val titleView by bind<TextView>(R.id.settings_item_title)
        val iconView by bind<ImageView>(R.id.settings_item_icon)
        val divider by bind<View>(R.id.settings_item_divider)
        val clickableArea by bind<View>(R.id.settings_item_clickable_area)
    }
}
