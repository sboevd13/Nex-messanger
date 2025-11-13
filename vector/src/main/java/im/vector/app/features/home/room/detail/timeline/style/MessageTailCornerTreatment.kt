// Файл: im/vector/app/features/home/room/detail/timeline/style/MessageTailCornerTreatment.kt

package im.vector.app.features.home.room.detail.timeline.style

import com.google.android.material.shape.CornerTreatment
import com.google.android.material.shape.ShapePath

/**
 * Наш кастомный "Инструмент", который рисует хвостик вместо среза.
 * @param tailSize Размер хвостика в пикселях.
 */
class MessageTailCornerTreatment(private val tailSize: Float) : CornerTreatment() {

    override fun getCornerPath(shapePath: ShapePath, angle: Float, interpolation: Float, radius: Float) {
        // Эта логика рисует две линии вместо одной, формируя хвостик.
        val adjustedRadius = radius * interpolation
        shapePath.reset(0f, adjustedRadius, 180f, 180 - angle)
        shapePath.lineTo(tailSize, adjustedRadius)
        shapePath.lineTo(tailSize, 0f)
    }
}
