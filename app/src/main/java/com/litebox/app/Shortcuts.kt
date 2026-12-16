package com.litebox.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.litebox.app.data.LiteApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

object Shortcuts {

    /** Unique data URI per app => separate task/recents entry for each web app. */
    fun launchIntent(context: Context, app: LiteApp): Intent =
        Intent(context, WebAppActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse("litebox://app/${app.id}")
        }

    suspend fun pin(context: Context, app: LiteApp): Boolean {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return false
        val icon = IconCompat.createWithBitmap(buildIcon(app))
        val info = ShortcutInfoCompat.Builder(context, "app_${app.id}")
            .setShortLabel(app.name)
            .setLongLabel(app.name)
            .setIcon(icon)
            .setIntent(launchIntent(context, app))
            .build()
        return ShortcutManagerCompat.requestPinShortcut(context, info, null)
    }

    suspend fun buildIcon(app: LiteApp, size: Int = 192): Bitmap = withContext(Dispatchers.IO) {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = RectF(0f, 0f, size.toFloat(), size.toFloat())
        val radius = size * 0.22f
        val favicon = fetchBitmap(app.faviconUrl)

        if (favicon != null) {
            paint.color = Color.WHITE
            canvas.drawRoundRect(rect, radius, radius, paint)
            val target = (size * 0.6f).toInt()
            val scaled = Bitmap.createScaledBitmap(favicon, target, target, true)
            val offset = (size - target) / 2f
            canvas.drawBitmap(scaled, offset, offset, paint)
        } else {
            paint.color = accentFor(app.name)
            canvas.drawRoundRect(rect, radius, radius, paint)
            paint.color = Color.WHITE
            paint.textSize = size * 0.5f
            paint.textAlign = Paint.Align.CENTER
            paint.typeface = Typeface.DEFAULT_BOLD
            val y = size / 2f - (paint.descent() + paint.ascent()) / 2f
            canvas.drawText(app.name.firstOrNull()?.uppercase() ?: "L", size / 2f, y, paint)
        }
        bmp
    }

    private fun accentFor(name: String): Int {
        val colors = intArrayOf(
            0xFF4F5BD5.toInt(), 0xFF00897B.toInt(), 0xFFE64A19.toInt(),
            0xFF6A1B9A.toInt(), 0xFF2E7D32.toInt(), 0xFFC2185B.toInt()
        )
        return colors[(name.hashCode() and 0x7fffffff) % colors.size]
    }

    private fun fetchBitmap(url: String): Bitmap? = runCatching {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 6000
        conn.readTimeout = 6000
        conn.inputStream.use { BitmapFactory.decodeStream(it) }
    }.getOrNull()
}
