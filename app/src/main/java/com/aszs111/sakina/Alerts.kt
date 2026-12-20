package com.aszs111.sakina

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat

/** نوع الحدث: تنبيه قبل الصلاة، تنبيه عند دخول الوقت، تحديث الودجت فقط */
enum class EvType { PRE, AT, REFRESH }

data class AlertEvent(val time: Long, val type: EvType, val row: PrayerRow, val minutes: Int = 0)

object AlertScheduler {
    private const val REQ = 300

    /** كل أحداث أمس واليوم وغدًا مرتبة زمنيًا */
    fun allEvents(c: Context): List<AlertEvent> {
        val rows = Prayer.forDay(c, -1) + Prayer.forDay(c, 0) + Prayer.forDay(c, 1)
        val on = Store.alertsOn(c)
        val prayers = Store.alertPrayers(c)
        val pre = Store.preMinutes(c)
        val atTime = Store.atTime(c)
        val out = mutableListOf<AlertEvent>()
        rows.forEach { r ->
            val t = r.time.time
            if (r.key != "sunrise") out += AlertEvent(t, EvType.REFRESH, r)
            if (on && r.key in prayers) {
                pre.forEach { m -> out += AlertEvent(t - m * 60_000L, EvType.PRE, r, m) }
                if (atTime) out += AlertEvent(t, EvType.AT, r)
            }
        }
        return out.sortedBy { it.time }
    }

    private fun pendingIntent(c: Context) = PendingIntent.getBroadcast(
        c, REQ, Intent(c, AlertReceiver::class.java).setAction("com.aszs111.sakina.PRAYER_ALERT"),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun canExact(c: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** يجدول أقرب حدث قادم فقط؛ وعند وقوعه يجدول الذي بعده */
    fun scheduleNext(c: Context) {
        val ctx = c.applicationContext
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = pendingIntent(ctx)
        val now = System.currentTimeMillis()
        // بعد تغيير الإعدادات قد تكون آخر نقطة معالجة في المستقبل؛ نعيدها إلى الآن
        if (Store.lastAlert(ctx) > now) Store.setLastAlert(ctx, now)
        val from = maxOf(now, Store.lastAlert(ctx))
        val ev = allEvents(ctx).firstOrNull { it.time > from }
        if (ev == null) {
            am.cancel(pi)
            return
        }
        runCatching {
            if (canExact(ctx)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ev.time, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ev.time, pi)
        }
    }

    /** بعد تغيير الإعدادات أو المدينة */
    fun refreshAll(c: Context) {
        Store.setLastAlert(c, System.currentTimeMillis())
        scheduleNext(c)
        PrayerWidget.updateAll(c)
    }
}

class AlertReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        val pending = goAsync()
        val now = System.currentTimeMillis()
        val last = Store.lastAlert(c)
        val due = AlertScheduler.allEvents(c).filter {
            it.time > last && it.time <= now + 3_000 && it.time >= now - 10 * 60_000
        }
        if (due.isNotEmpty()) Store.setLastAlert(c, due.maxOf { it.time })

        // إن اجتمع أكثر من تنبيه في اللحظة نفسها فالأولوية لتنبيه دخول الوقت
        val alert = due.filter { it.type == EvType.AT }.lastOrNull() ?: due.filter { it.type == EvType.PRE }.minByOrNull { it.minutes }

        PrayerWidget.updateAll(c)
        AlertScheduler.scheduleNext(c)

        if (alert == null) {
            pending.finish()
            return
        }
        PrayerNotifs.show(c, alert)
        Thread {
            try {
                Beeper.play(c, alert.type == EvType.AT)
            } finally {
                pending.finish()
            }
        }.start()
    }
}

object Beeper {
    /** يقرر هل يُسمع الصوت: لا صوت في المسجد، ولا في الصامت إلا إذا طلب المستخدم */
    fun allowed(c: Context): Boolean {
        if (Store.silencedByApp(c)) return false
        if (Store.beepInSilent(c)) return true
        val audio = c.getSystemService(AudioManager::class.java)
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return false
        val nm = c.getSystemService(NotificationManager::class.java)
        return nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
    }

    /** قبل الصلاة: بيبان قصيران — عند دخول الوقت: أربع بيبات أطول */
    fun play(c: Context, atTime: Boolean, force: Boolean = false) {
        if (!force && !allowed(c)) return
        val tg = runCatching { ToneGenerator(AudioManager.STREAM_ALARM, 90) }.getOrNull() ?: return
        try {
            val count = if (atTime) 4 else 2
            val len = if (atTime) 450 else 220
            repeat(count) {
                tg.startTone(ToneGenerator.TONE_PROP_BEEP, len)
                Thread.sleep(len + 280L)
            }
            Thread.sleep(200)
        } finally {
            tg.release()
        }
    }
}

object PrayerNotifs {
    private const val CH = "prayer_alerts"
    private const val ID = 20

    fun createChannel(c: Context) {
        c.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CH, "تنبيهات الصلاة", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "تنبيه قبل الصلاة وعند دخول وقتها"
                setSound(null, null) // الصوت هو البيب الذي يصدره التطبيق
                enableVibration(true)
            }
        )
    }

    fun show(c: Context, e: AlertEvent) {
        if (!Perms.notifications(c)) return
        val title = when (e.type) {
            EvType.AT -> if (e.row.key == "sunrise") "أشرقت الشمس" else "حان وقت صلاة ${e.row.name}"
            else -> "بقي ${minutesText(e.minutes)} على ${if (e.row.key == "sunrise") "الشروق" else "صلاة ${e.row.name}"}"
        }
        val text = "${e.row.name}: ${Prayer.formatTime(c, e.row.time)}" + (Store.cityName(c)?.let { " — $it" } ?: "")
        val open = PendingIntent.getActivity(
            c, 3, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(c, CH)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(0xFF1B5E4B.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setTimeoutAfter(if (e.type == EvType.AT) 30 * 60_000L else e.minutes * 60_000L + 60_000L)
            .build()
        runCatching { c.getSystemService(NotificationManager::class.java).notify(ID, n) }
    }

    fun minutesText(m: Int): String = when {
        m == 1 -> "دقيقة"
        m == 2 -> "دقيقتان"
        m in 3..10 -> "$m دقائق"
        m % 60 == 0 && m >= 60 -> if (m == 60) "ساعة" else "${m / 60} ساعات"
        else -> "$m دقيقة"
    }
}

// ---------------- الودجت ----------------
class PrayerWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, mgr: AppWidgetManager, ids: IntArray) {
        update(c, mgr, ids)
        AlertScheduler.scheduleNext(c)
    }

    companion object {
        private val NAME_IDS = intArrayOf(R.id.w_n1, R.id.w_n2, R.id.w_n3, R.id.w_n4, R.id.w_n5)
        private val TIME_IDS = intArrayOf(R.id.w_t1, R.id.w_t2, R.id.w_t3, R.id.w_t4, R.id.w_t5)

        fun updateAll(c: Context) {
            val mgr = AppWidgetManager.getInstance(c)
            val ids = mgr.getAppWidgetIds(ComponentName(c, PrayerWidget::class.java))
            if (ids.isNotEmpty()) update(c, mgr, ids)
            val small = mgr.getAppWidgetIds(ComponentName(c, PrayerWidgetSmall::class.java))
            if (small.isNotEmpty()) PrayerWidgetSmall.update(c, mgr, small)
            QiblaWidget.updateAll(c)
        }

        fun update(c: Context, mgr: AppWidgetManager, ids: IntArray) {
            val rv = RemoteViews(c.packageName, R.layout.widget_prayer)
            val open = PendingIntent.getActivity(
                c, 4, Intent(c, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            rv.setOnClickPendingIntent(R.id.w_root, open)

            val next = Prayer.next(c)
            if (next == null) {
                rv.setTextViewText(R.id.w_name, "اختر مدينتك")
                rv.setTextViewText(R.id.w_time, "")
                rv.setTextViewText(R.id.w_city, "افتح التطبيق")
                rv.setViewVisibility(R.id.w_count_row, View.GONE)
            } else {
                rv.setTextViewText(R.id.w_name, next.name)
                rv.setTextViewText(R.id.w_time, Prayer.formatTime(c, next.time))
                rv.setTextViewText(R.id.w_city, Store.cityName(c) ?: "")
                rv.setViewVisibility(R.id.w_count_row, View.VISIBLE)
                val base = SystemClock.elapsedRealtime() + (next.time.time - System.currentTimeMillis())
                rv.setChronometer(R.id.w_chrono, base, null, true)
                rv.setChronometerCountDown(R.id.w_chrono, true)

                val five = Prayer.forDay(c, 0).filter { it.key != "sunrise" }
                five.forEachIndexed { i, r ->
                    if (i < 5) {
                        rv.setTextViewText(NAME_IDS[i], r.name)
                        rv.setTextViewText(TIME_IDS[i], Prayer.formatTime(c, r.time).replace(" ص", "").replace(" م", ""))
                        val color = if (r.key == next.key) Color.parseColor("#E8C97A") else Color.parseColor("#DCEBE3")
                        rv.setTextColor(NAME_IDS[i], color)
                        rv.setTextColor(TIME_IDS[i], color)
                    }
                }
            }
            mgr.updateAppWidget(ids, rv)
        }
    }
}

/** ودجت مربع ٢×٢: الصلاة القادمة ووقتها والعد التنازلي */
class PrayerWidgetSmall : AppWidgetProvider() {
    override fun onUpdate(c: Context, mgr: AppWidgetManager, ids: IntArray) {
        update(c, mgr, ids)
        AlertScheduler.scheduleNext(c)
    }

    companion object {
        fun update(c: Context, mgr: AppWidgetManager, ids: IntArray) {
            val rv = RemoteViews(c.packageName, R.layout.widget_small)
            val open = PendingIntent.getActivity(
                c, 5, Intent(c, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            rv.setOnClickPendingIntent(R.id.s_root, open)
            val next = Prayer.next(c)
            if (next == null) {
                rv.setTextViewText(R.id.s_name, "اختر مدينتك")
                rv.setTextViewText(R.id.s_time, "")
                rv.setTextViewText(R.id.s_city, "افتح التطبيق")
                rv.setViewVisibility(R.id.s_count_row, View.GONE)
            } else {
                rv.setTextViewText(R.id.s_name, next.name)
                rv.setTextViewText(R.id.s_time, Prayer.formatTime(c, next.time))
                rv.setTextViewText(R.id.s_city, Store.cityName(c) ?: "")
                rv.setViewVisibility(R.id.s_count_row, View.VISIBLE)
                val base = SystemClock.elapsedRealtime() + (next.time.time - System.currentTimeMillis())
                rv.setChronometer(R.id.s_chrono, base, null, true)
                rv.setChronometerCountDown(R.id.s_chrono, true)
            }
            mgr.updateAppWidget(ids, rv)
        }
    }
}
