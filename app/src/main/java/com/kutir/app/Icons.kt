package com.kutir.app

import android.content.Context
import android.graphics.*
import android.net.Uri
import com.google.android.material.color.MaterialColors
import android.os.Handler
import android.os.Looper
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Website favicon as the app icon, with a coloured letter as fallback. */
object Icons {
    private fun file(c: Context, slot: Int) = File(c.filesDir, "icon_$slot.png")
    private fun customFlag(c: Context, slot: Int) = File(c.filesDir, "icon_$slot.custom")
    fun has(c: Context, slot: Int) = file(c, slot).exists()
    fun isCustom(c: Context, slot: Int) = customFlag(c, slot).exists()
    fun delete(c: Context, slot: Int) { file(c, slot).delete(); customFlag(c, slot).delete() }

    /** The user's own picture as the icon: centre-cropped to a square. */
    fun setCustom(c: Context, slot: Int, src: Bitmap): Boolean = try {
        val side = minOf(src.width, src.height)
        val sq = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
        val out = Bitmap.createScaledBitmap(sq, 256, 256, true)
        file(c, slot).outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
        customFlag(c, slot).writeText("1")
        true
    } catch (_: Exception) { false }

    fun fetch(c: Context, a: LiteApp, done: () -> Unit) {
        val app = c.applicationContext
        Thread {
            try {
                val host = Uri.parse(a.url).host
                if (host != null) {
                    val conn = URL("https://www.google.com/s2/favicons?domain=$host&sz=128")
                        .openConnection() as HttpURLConnection
                    conn.connectTimeout = 8000
                    conn.readTimeout = 8000
                    val tmp = File(app.cacheDir, "ic_${a.slot}.tmp")
                    conn.inputStream.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
                    if (BitmapFactory.decodeFile(tmp.path) != null) tmp.copyTo(file(app, a.slot), true)
                    tmp.delete()
                }
            } catch (_: Exception) {}
            Handler(Looper.getMainLooper()).post { done() }
        }.start()
    }

    fun avatar(c: Context, a: LiteApp, size: Int, shortcut: Boolean = false): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val s = size.toFloat()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val fav = if (has(c, a.slot)) BitmapFactory.decodeFile(file(c, a.slot).path) else null
        if (fav != null && isCustom(c, a.slot)) {
            // A picture of the user's own fills the whole rounded square.
            p.shader = BitmapShader(Bitmap.createScaledBitmap(fav, size, size, true), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            cv.drawRoundRect(RectF(0f, 0f, s, s), s * 0.24f, s * 0.24f, p)
            p.shader = null
        } else if (fav != null) {
            p.color = if (shortcut) Color.WHITE else MaterialColors.getColor(
                c, com.google.android.material.R.attr.colorSurfaceContainerHighest, Color.LTGRAY)
            cv.drawRoundRect(RectF(0f, 0f, s, s), s * 0.24f, s * 0.24f, p)
            val pad = s * 0.2f
            cv.drawBitmap(fav, null, RectF(pad, pad, s - pad, s - pad), Paint(Paint.FILTER_BITMAP_FLAG))
        } else {
            val colors = intArrayOf(0xFF00897B.toInt(), 0xFF1E88E5.toInt(), 0xFF7E57C2.toInt(),
                0xFFE53935.toInt(), 0xFFF4511E.toInt(), 0xFF43A047.toInt())
            p.color = colors[Math.abs(a.name.hashCode()) % colors.size]
            cv.drawRoundRect(RectF(0f, 0f, s, s), s * 0.24f, s * 0.24f, p)
            p.color = Color.WHITE
            p.textSize = s * 0.5f
            p.textAlign = Paint.Align.CENTER
            cv.drawText(a.name.take(1).uppercase(), s / 2f, s / 2f + s * 0.18f, p)
        }
        return bmp
    }
}
