package com.carhealth.obd.auto

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.LruCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import com.carhealth.obd.codes.Area
import com.carhealth.obd.data.Body
import com.carhealth.obd.health.Wheel
import com.carhealth.obd.ui.CAR_PICTURES
import com.carhealth.obd.ui.DarkStage

/** What a picture of the car shows: from above with a colour at each wheel, or from the front with a dot at each problem. */
data class CarView(
    val body: Body, val lampsOn: Boolean, val mark: Mark,
    val spots: Map<Area, Mark> = emptyMap(), val wheels: Map<Wheel, Mark>? = null,
)

/** Draws the car for Android Auto, which takes ready pictures only. The floor is dark, so that nothing glares at night. */
object CarArt {
    private const val COVER = 640
    private const val TILE = 192
    private val made = LruCache<Pair<CarView, Int>, Bitmap>(4)

    /** The large picture shown while a line is read aloud. */
    fun cover(context: Context, view: CarView): Bitmap = draw(context, view, COVER)

    /** The small picture beside the verdict. */
    fun tile(context: Context, view: CarView): Bitmap = draw(context, view, TILE)

    private fun draw(context: Context, view: CarView, size: Int): Bitmap = made[view to size] ?: createBitmap(size, size).also { out ->
        made.put(view to size, out)
        val small = size == TILE
        val unit = size / 100f
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawColor(DarkStage.floor.toArgb())

        val picture = CAR_PICTURES.getValue(view.body)
        val above = view.wheels != null
        val car = BitmapFactory.decodeResource(
            context.resources, if (above) picture.top else if (view.lampsOn) picture.heroLit else picture.hero,
            BitmapFactory.Options().apply { inScaled = false; if (small) inSampleSize = 4 },
        )
        val scale = if (above) size * 0.96f / car.height else size.toFloat() / car.width
        val wide = car.width * scale
        val high = car.height * scale
        val left = (size - wide) / 2
        val top = (size - high) / 2 - if (small) 8 * unit else 0f
        canvas.drawBitmap(car, null, RectF(left, top, left + wide, top + high), paint)
        fun x(at: Offset) = left + at.x * wide
        fun y(at: Offset) = top + at.y * high

        if (above) view.wheels.forEach { (wheel, mark) ->
            val at = picture.wheels.getValue(wheel)
            paint.color = mark.bright.toArgb()
            canvas.drawRoundRect(x(at) - 1.2f * unit, y(at) - 6 * unit, x(at) + 1.2f * unit, y(at) + 6 * unit, 1.2f * unit, 1.2f * unit, paint)
        }
        // Dots would be specks on the small tile, where the badge says enough.
        if (!small) view.spots.forEach { (area, mark) ->
            val at = picture.spots[area] ?: return@forEach
            paint.color = android.graphics.Color.WHITE
            canvas.drawCircle(x(at), y(at), 3.2f * unit, paint)
            paint.color = mark.bright.toArgb()
            canvas.drawCircle(x(at), y(at), 2.2f * unit, paint)
        }
        badge(context, canvas, paint, view.mark, if (small) 17 * unit else 9 * unit, size)
    }

    private fun badge(context: Context, canvas: Canvas, paint: Paint, mark: Mark, radius: Float, size: Int) {
        val at = size - radius * 1.25f
        paint.color = DarkStage.floor.toArgb()
        canvas.drawCircle(at, at, radius * 1.15f, paint)
        paint.color = mark.deep.toArgb()
        canvas.drawCircle(at, at, radius, paint)
        val half = (radius * 0.62f).toInt()
        val sign = ContextCompat.getDrawable(context, mark.icon)!!.mutate()
        sign.setTint(android.graphics.Color.WHITE)
        sign.setBounds(at.toInt() - half, at.toInt() - half, at.toInt() + half, at.toInt() + half)
        sign.draw(canvas)
    }
}
