package com.music.bitchord.beta

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * A cover of its own for every station: colours and a radio drawing picked from its address,
 * its name underneath, and its own logo in the middle when that is sharp enough to show.
 */
internal object RadioArt {
    private const val SIDE = 720
    private val poor = ConcurrentHashMap.newKeySet<String>()

    suspend fun cover(context: Context, station: Station): File = withContext(Dispatchers.IO) {
        val folder = File(context.filesDir, "radio_art").apply { mkdirs() }
        val key = Integer.toHexString((station.url + station.name).hashCode())
        val withLogo = File(folder, "$key-logo.png")
        val drawn = File(folder, "$key.png")
        if (withLogo.length() > 0) return@withContext withLogo
        val link = station.logo
        val logo = if (link == null || link in poor) null else withTimeoutOrNull(2_500) {
            val request = ImageRequest.Builder(context).data(link).size(360).allowHardware(false).build()
            (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
        }
        if (link != null && logo == null) poor.add(link)
        // A tiny icon stretched up looks worse than the drawing.
        val sharp = logo?.takeIf { minOf(it.width, it.height) >= 120 }
        if (logo != null && sharp == null) link?.let { poor.add(it) }
        val to = if (sharp != null) withLogo else drawn
        if (to.length() == 0L) {
            val part = File(to.path + ".${Thread.currentThread().id}.part")
            part.outputStream().use { draw(station, sharp).compress(Bitmap.CompressFormat.PNG, 100, it) }
            part.renameTo(to)
        }
        to
    }

    private fun draw(station: Station, logo: Bitmap?): Bitmap {
        val seed = (station.url + station.name).hashCode() and 0x7fffffff
        val hue = (seed % 360).toFloat()
        val bitmap = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(
            0f, 0f, SIDE.toFloat(), SIDE.toFloat(),
            Color.HSVToColor(floatArrayOf(hue, 0.55f, 0.82f)), Color.HSVToColor(floatArrayOf((hue + 50) % 360, 0.75f, 0.32f)),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, SIDE.toFloat(), SIDE.toFloat(), paint)
        paint.shader = null

        val cx = SIDE / 2f
        val cy = 290f
        // Waves going out from the middle.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 7f
        for (i in 1..4) {
            paint.color = Color.argb(80 - i * 15, 255, 255, 255)
            canvas.drawCircle(cx, cy, 130f + i * 75f, paint)
        }
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        if (logo != null) {
            val card = RectF(cx - 190, cy - 190, cx + 190, cy + 190)
            canvas.drawRoundRect(card, 60f, 60f, paint)
            val scale = minOf(320f / logo.width, 320f / logo.height)
            val w = logo.width * scale
            val h = logo.height * scale
            canvas.drawBitmap(logo, null, RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        } else when (seed / 360 % 3) {
            0 -> wireless(canvas, paint, cx, cy, hue)
            1 -> microphone(canvas, paint, cx, cy)
            else -> mast(canvas, paint, cx, cy)
        }

        val words = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 58f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val name = StaticLayout.Builder.obtain(station.name, 0, station.name.length, words, SIDE - 100)
            .setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).build()
        canvas.save()
        canvas.translate(50f, SIDE - 50f - name.height)
        name.draw(canvas)
        canvas.restore()
        return bitmap
    }

    /** A table radio. */
    private fun wireless(canvas: Canvas, paint: Paint, cx: Float, cy: Float, hue: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 16f
        paint.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(cx - 80, cy - 80, cx + 120, cy - 180, paint)
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(RectF(cx - 180, cy - 80, cx + 180, cy + 140), 44f, 44f, paint)
        paint.color = Color.HSVToColor(floatArrayOf(hue, 0.6f, 0.45f))
        canvas.drawCircle(cx - 80, cy + 30, 70f, paint)
        canvas.drawRoundRect(RectF(cx + 30, cy - 30, cx + 140, cy + 10), 14f, 14f, paint)
        canvas.drawCircle(cx + 55, cy + 70, 22f, paint)
        canvas.drawCircle(cx + 115, cy + 70, 22f, paint)
        paint.color = Color.WHITE
        canvas.drawCircle(cx - 80, cy + 30, 24f, paint)
    }

    private fun microphone(canvas: Canvas, paint: Paint, cx: Float, cy: Float) {
        canvas.drawRoundRect(RectF(cx - 70, cy - 170, cx + 70, cy + 40), 70f, 70f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 22f
        paint.strokeCap = Paint.Cap.ROUND
        canvas.drawArc(RectF(cx - 120, cy - 120, cx + 120, cy + 100), 0f, 180f, false, paint)
        canvas.drawLine(cx, cy + 100, cx, cy + 160, paint)
        canvas.drawLine(cx - 70, cy + 160, cx + 70, cy + 160, paint)
    }

    /** A transmitter mast. */
    private fun mast(canvas: Canvas, paint: Paint, cx: Float, cy: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 18f
        paint.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(cx, cy - 80, cx - 100, cy + 160, paint)
        canvas.drawLine(cx, cy - 80, cx + 100, cy + 160, paint)
        canvas.drawLine(cx - 45, cy + 30, cx + 45, cy + 30, paint)
        canvas.drawLine(cx - 75, cy + 100, cx + 75, cy + 100, paint)
        for (r in listOf(60f, 115f)) {
            val box = RectF(cx - r, cy - 100 - r, cx + r, cy - 100 + r)
            canvas.drawArc(box, -40f, 80f, false, paint)
            canvas.drawArc(box, 140f, 80f, false, paint)
        }
        paint.style = Paint.Style.FILL
        canvas.drawCircle(cx, cy - 100, 30f, paint)
    }
}
