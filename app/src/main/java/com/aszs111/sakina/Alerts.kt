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
enum class EvType { PRE, AT, REFRESH, ADHKAR, SIL_ON, SIL_OFF, ECL_DAY, ECL_NOW }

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
        val adhkar = Store.adhkarOn(c)
        val adhkarOff = Store.adhkarOffset(c) * 60_000L
        val ts = Store.tsOn(c)
        rows.forEach { r ->
            if (ts && r.key != "sunrise") {
                val m = Store.tsMin(c, r.key)
                if (m > 0) {
                    out += AlertEvent(r.time.time, EvType.SIL_ON, r, m)
                    out += AlertEvent(r.time.time + m * 60_000L, EvType.SIL_OFF, r, m)
                }
            }
            val t = r.time.time
            if (r.key != "sunrise") out += AlertEvent(t, EvType.REFRESH, r)
            if (adhkar && r.key != "sunrise") out += AlertEvent(t + adhkarOff, EvType.ADHKAR, r)
            if (on && r.key in prayers) {
                pre.forEach { m -> out += AlertEvent(t - m * 60_000L, EvType.PRE, r, m) }
                if (atTime) out += AlertEvent(t, EvType.AT, r)
            }
        }
        // الكسوف والخسوف المرئي في المدينة: قبل يوم، وعند بدايته
        if (Store.eclAlerts(c) && rows.isNotEmpty()) runCatching { Eclipses.nextVisible(c) }.getOrNull()?.let { e ->
            out += AlertEvent(e.visFrom!! - 86_400_000L, EvType.ECL_DAY, rows.first())
            out += AlertEvent(e.visFrom, EvType.ECL_NOW, rows.first())
        }
        // منتصف الليل: يتغير اليوم والتاريخ في الودجت
        if (rows.isNotEmpty()) {
            val cal = java.util.Calendar.getInstance(Prayer.tz(c))
            cal.set(java.util.Calendar.HOUR_OF_DAY, 0); cal.set(java.util.Calendar.MINUTE, 0)
            cal.set(java.util.Calendar.SECOND, 5); cal.set(java.util.Calendar.MILLISECOND, 0)
            for (k in 0..1) {
                cal.add(java.util.Calendar.DAY_OF_YEAR, if (k == 0) 0 else 1)
                out += AlertEvent(cal.timeInMillis, EvType.REFRESH, rows.first())
            }
        }
        return out.sortedBy { it.time }
    }

    private const val REQ_ALERT = 301
    private const val REQ_TEST = 302

    private fun pendingIntent(c: Context, req: Int, test: Boolean = false) = PendingIntent.getBroadcast(
        c, req,
        Intent(c, AlertReceiver::class.java)
            .setAction("com.aszs111.sakina.PRAYER_ALERT_$req")
            .putExtra("test", test),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun showAppIntent(c: Context) = PendingIntent.getActivity(
        c, 7, Intent(c, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun canExact(c: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    private fun setAt(c: Context, am: AlarmManager, time: Long, pi: PendingIntent, asAlarmClock: Boolean) {
        runCatching {
            when {
                asAlarmClock && canExact(c) -> am.setAlarmClock(AlarmManager.AlarmClockInfo(time, showAppIntent(c)), pi)
                canExact(c) -> am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pi)
                else -> am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pi)
            }
        }.onFailure {
            runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pi) }
        }
    }

    /**
     * يجدول حدثين: أقرب تنبيه (بمنبّه حقيقي setAlarmClock لا يؤخره توفير البطارية)،
     * وأقرب تحديث للودجت. وعند وقوع أيٍّ منهما يُجدول ما بعده.
     */
    fun scheduleNext(c: Context) {
        val ctx = c.applicationContext
        val am = ctx.getSystemService(AlarmManager::class.java)
        val now = System.currentTimeMillis()
        if (Store.lastAlert(ctx) > now) Store.setLastAlert(ctx, now)
        val from = maxOf(now, Store.lastAlert(ctx))
        val events = allEvents(ctx).filter { it.time > from }

        val alert = events.firstOrNull { it.type != EvType.REFRESH }
        val alertPi = pendingIntent(ctx, REQ_ALERT)
        if (alert != null) {
            setAt(ctx, am, alert.time, alertPi, asAlarmClock = true)
            Store.setNextAlert(ctx, alert.time, describe(alert))
        } else {
            am.cancel(alertPi)
            Store.setNextAlert(ctx, 0L, "")
        }

        val refresh = events.firstOrNull { it.type == EvType.REFRESH }
        val refreshPi = pendingIntent(ctx, REQ)
        if (refresh != null) setAt(ctx, am, refresh.time, refreshPi, asAlarmClock = false) else am.cancel(refreshPi)
    }

    /** تجربة كاملة: تنبيه حقيقي بعد دقيقة بنفس طريق تنبيهات الصلاة */
    fun scheduleTest(c: Context) {
        val ctx = c.applicationContext
        val am = ctx.getSystemService(AlarmManager::class.java)
        setAt(ctx, am, System.currentTimeMillis() + 60_000L, pendingIntent(ctx, REQ_TEST, test = true), asAlarmClock = true)
    }

    fun describe(e: AlertEvent): String {
        val what = if (e.row.key == "sunrise") "الشروق" else "صلاة ${e.row.name}"
        if (e.type == EvType.ADHKAR) return "أذكار ما بعد $what"
        if (e.type == EvType.SIL_ON) return "صمت $what ${PrayerNotifs.minutesText(e.minutes)}"
        if (e.type == EvType.SIL_OFF) return "رجوع الصوت بعد $what"
        if (e.type == EvType.ECL_DAY) return "تذكير بالكسوف أو الخسوف غدًا"
        if (e.type == EvType.ECL_NOW) return "بداية الكسوف أو الخسوف"
        return if (e.type == EvType.AT) "دخول وقت $what" else "قبل $what بـ${PrayerNotifs.minutesText(e.minutes)}"
    }

    /** بعد تغيير الإعدادات أو المدينة */
    fun refreshAll(c: Context) {
        Store.setLastAlert(c, System.currentTimeMillis())
        scheduleNext(c)
        WirdReminder.schedule(c)
        PrayerWidget.updateAll(c)
    }
}

class AlertReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        val pending = goAsync()
        val now = System.currentTimeMillis()
        if (intent.getBooleanExtra("test", false)) {
            val reason = Beeper.blockReason(c)
            PrayerNotifs.showTest(c, reason)
            Store.setLastFired(c, now, "تجربة" + (reason?.let { " — بلا صوت: $it" } ?: " — بصوت"))
            Thread {
                try { Beeper.play(c, atTime = true) } finally { pending.finish() }
            }.start()
            return
        }
        val last = Store.lastAlert(c)
        val due = AlertScheduler.allEvents(c).filter {
            it.time > last && it.time <= now + 3_000 && it.time >= now - 10 * 60_000
        }
        if (due.isNotEmpty()) Store.setLastAlert(c, due.maxOf { it.time })

        // إن اجتمع أكثر من تنبيه في اللحظة نفسها فالأولوية لتنبيه دخول الوقت
        due.lastOrNull { it.type == EvType.ADHKAR }?.let { Subha.notifyAdhkar(c, it.row) }
        due.firstOrNull { it.type == EvType.ECL_DAY || it.type == EvType.ECL_NOW }?.let { ev ->
            runCatching { Eclipses.nextVisible(c)?.let { Eclipses.notify(c, it, ev.type == EvType.ECL_DAY) } }
        }
        // الصمت عند دخول الوقت: الانتهاء أولًا، ثم البدء (بعد البيب إن وُجد)
        if (due.any { it.type == EvType.SIL_OFF }) TimeSilence.end(c)
        TimeSilence.check(c)
        val silOn = due.lastOrNull { it.type == EvType.SIL_ON }
        val alert = due.filter { it.type == EvType.AT }.lastOrNull() ?: due.filter { it.type == EvType.PRE }.minByOrNull { it.minutes }

        PrayerWidget.updateAll(c)
        AlertScheduler.scheduleNext(c)

        if (alert == null) {
            silOn?.let { TimeSilence.start(c, it.row, it.minutes) }
            pending.finish()
            return
        }
        val reason = Beeper.blockReason(c)
        PrayerNotifs.show(c, alert, reason)
        val late = ((now - alert.time) / 60_000L).toInt()
        Store.setLastFired(c, now, AlertScheduler.describe(alert) + (reason?.let { " — بلا صوت: $it" } ?: " — بصوت") +
            (if (late >= 1) " — تأخر ${PrayerNotifs.minutesText(late)} عن موعده" else ""))
        if (late >= 2) Store.setLateCount(c, Store.lateCount(c) + 1)
        Thread {
            try {
                Beeper.play(c, alert.type == EvType.AT)
            } finally {
                silOn?.let { runCatching { TimeSilence.start(c, it.row, it.minutes) } }
                pending.finish()
            }
        }.start()
    }
}

object Beeper {
    /** يقرر هل يُسمع الصوت: لا صوت في المسجد، ولا في الصامت إلا إذا طلب المستخدم */
    fun allowed(c: Context): Boolean = blockReason(c) == null

    /** لماذا لن يُسمع البيب الآن (أو null إن كان سيُسمع) */
    fun blockReason(c: Context): String? {
        if (Store.silencedByApp(c)) return "أنت داخل المسجد"
        val audio = c.getSystemService(AudioManager::class.java)
        if (audio.getStreamVolume(AudioManager.STREAM_ALARM) == 0) return "صوت المنبّه في الجوال على الصفر"
        if (Store.beepInSilent(c)) return null
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return "الجوال على الصامت أو الاهتزاز"
        val nm = c.getSystemService(NotificationManager::class.java)
        if (nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) return "وضع «عدم الإزعاج» مفعّل"
        return null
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

    fun showTest(c: Context, reason: String?) {
        if (!Perms.notifications(c)) return
        val n = NotificationCompat.Builder(c, CH)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(0xFF1B5E4B.toInt())
            .setContentTitle("تجربة تنبيه سكينة ✓")
            .setContentText(if (reason == null) "وصل التنبيه في وقته، ويجب أن تسمع البيب." else "وصل التنبيه، لكن بلا صوت لأن $reason.")
            .setAutoCancel(true)
            .build()
        runCatching { c.getSystemService(NotificationManager::class.java).notify(ID + 1, n) }
    }

    fun show(c: Context, e: AlertEvent, reason: String? = null) {
        if (!Perms.notifications(c)) return
        val title = when (e.type) {
            EvType.AT -> if (e.row.key == "sunrise") "أشرقت الشمس" else "حان وقت صلاة ${e.row.name}"
            else -> {
                // المتبقي فعلًا الآن، لا المدة المضبوطة؛ فلو تأخر النظام في إيقاظ التطبيق بقي النص صحيحًا
                val left = kotlin.math.ceil((e.row.time.time - System.currentTimeMillis()) / 60_000.0).toInt().coerceAtLeast(0)
                val what = if (e.row.key == "sunrise") "الشروق" else "صلاة ${e.row.name}"
                if (left <= 0) "حان وقت $what" else "بقي ${minutesText(left)} على $what"
            }
        }
        val text = "${e.row.name}: ${Prayer.formatTime(c, e.row.time)}" + (Store.cityName(c)?.let { " — $it" } ?: "") +
            (reason?.let { "\n(بلا صوت لأن $it)" } ?: "")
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
        m in 3..10 -> "${m.ar()} دقائق"
        m % 60 == 0 && m >= 60 -> if (m == 60) "ساعة" else "${(m / 60).ar()} ساعات"
        else -> "${m.ar()} دقيقة"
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
            DateWidget.updateAll(c)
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
