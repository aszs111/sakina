package com.aszs111.sakina

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
import android.widget.RemoteViews
import androidx.core.content.res.ResourcesCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * ودجت ٥×١: اليوم والتاريخ الهجري بخط زخرفي، باللون البرتقالي الغامق على خلفية سوداء.
 * يُرسم النص صورةً حتى يظهر الخط نفسه على كل الجوالات.
 */
class DateWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, mgr: AppWidgetManager, ids: IntArray) {
        ids.forEach { update(c, mgr, it) }
        AlertScheduler.scheduleNext(c)
    }

    override fun onAppWidgetOptionsChanged(c: Context, mgr: AppWidgetManager, id: Int, newOptions: Bundle) {
        update(c, mgr, id)
    }

    companion object {
        private const val ORANGE = 0xFFD2601A.toInt() // برتقالي غامق

        fun updateAll(c: Context) {
            val mgr = AppWidgetManager.getInstance(c)
            mgr.getAppWidgetIds(ComponentName(c, DateWidget::class.java)).forEach { update(c, mgr, it) }
        }

        fun text(c: Context): String {
            val day = SimpleDateFormat("EEEE", Locale("ar")).apply { timeZone = Prayer.tz(c) }.format(Date())
            return "$day  ${Prayer.hijri(c)}"
        }

        fun update(c: Context, mgr: AppWidgetManager, id: Int) {
            val rv = RemoteViews(c.packageName, R.layout.widget_date)
            val open = PendingIntent.getActivity(
                c, 9, Intent(c, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            rv.setOnClickPendingIntent(R.id.d_root, open)

            // مقاس الودجت الفعلي بالبكسل (مع حد أعلى لحجم الصورة)
            val opts = mgr.getAppWidgetOptions(id)
            val density = c.resources.displayMetrics.density
            val wDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0).takeIf { it > 0 } ?: 340
            val hDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0).takeIf { it > 0 } ?: 60
            val scale = minOf(density, 2.5f)
            val w = (wDp * scale).toInt().coerceIn(300, 1200)
            val h = (hDp * scale).toInt().coerceIn(80, 400)

            rv.setImageViewBitmap(R.id.d_img, render(c, text(c), w, h))
            mgr.updateAppWidget(id, rv)
        }

        fun render(c: Context, text: String, w: Int, h: Int): Bitmap {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val tf: Typeface = runCatching { ResourcesCompat.getFont(c, R.font.calligraphy) }.getOrNull() ?: Typeface.DEFAULT_BOLD
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = tf
                color = ORANGE
                textAlign = Paint.Align.CENTER
            }
            // أكبر حجم يتسع في العرض والارتفاع
            var size = h * 0.78f
            p.textSize = size
            val maxW = w * 0.94f
            val measured = p.measureText(text)
            if (measured > maxW) {
                size *= maxW / measured
                p.textSize = size
            }
            val fm = p.fontMetrics
            val y = h / 2f - (fm.ascent + fm.descent) / 2f
            canvas.drawText(text, w / 2f, y, p)
            return bmp
        }
    }
}
