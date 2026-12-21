package com.aszs111.sakina

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import java.util.Calendar

/**
 * تنبيه الورد اليومي: يذكّر بإكمال ورد القرآن، والضغط عليه يفتح «مثاني» (الويب)
 * مباشرة على علامة الوقوف بالرابط ?wird=1.
 */
object WirdReminder {
    const val URL = "https://aszs111.github.io/quran-web/?wird=1"
    private const val CH = "wird"
    private const val ID = 30
    private const val REQ = 310
    private const val REQ_SNOOZE = 311
    const val ACTION_FIRE = "com.aszs111.sakina.WIRD_FIRE"
    const val ACTION_SNOOZE = "com.aszs111.sakina.WIRD_SNOOZE"

    fun openIntent(): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun open(c: Context) {
        runCatching { c.startActivity(openIntent()) }
    }

    fun createChannel(c: Context) {
        c.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CH, "تنبيه الورد اليومي", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "تذكير يومي بإكمال ورد القرآن في «مثاني»"
            }
        )
    }

    private fun pi(c: Context, req: Int, action: String) = PendingIntent.getBroadcast(
        c, req, Intent(c, WirdReceiver::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** موعد التنبيه القادم (بالملي ثانية) أو null */
    fun nextTime(c: Context, now: Long = System.currentTimeMillis()): Long? {
        if (!Store.wirdOn(c)) return null
        if (Store.wirdMode(c) == "prayer") {
            val key = Store.wirdPrayer(c)
            val off = Store.wirdOffset(c) * 60_000L
            for (d in 0..1) {
                val r = Prayer.forDay(c, d).firstOrNull { it.key == key } ?: continue
                val t = r.time.time + off
                if (t > now + 30_000) return t
            }
            return null
        }
        val cal = Calendar.getInstance()
        cal.timeInMillis = now
        cal.set(Calendar.HOUR_OF_DAY, Store.wirdHour(c))
        cal.set(Calendar.MINUTE, Store.wirdMinute(c))
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        if (cal.timeInMillis <= now + 30_000) cal.add(Calendar.DAY_OF_YEAR, 1)
        return cal.timeInMillis
    }

    fun schedule(c: Context) {
        val ctx = c.applicationContext
        val am = ctx.getSystemService(AlarmManager::class.java)
        val p = pi(ctx, REQ, ACTION_FIRE)
        val t = nextTime(ctx)
        if (t == null) { am.cancel(p); return }
        val show = PendingIntent.getActivity(
            ctx, 12, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            if (AlertScheduler.canExact(ctx)) am.setAlarmClock(AlarmManager.AlarmClockInfo(t, show), p)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, p)
        }
    }

    fun snooze(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java)
        val t = System.currentTimeMillis() + 60 * 60_000L
        runCatching {
            if (AlertScheduler.canExact(c)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi(c, REQ_SNOOZE, ACTION_FIRE))
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi(c, REQ_SNOOZE, ACTION_FIRE))
        }
        c.getSystemService(NotificationManager::class.java).cancel(ID)
    }

    fun notify(c: Context) {
        if (!Perms.notifications(c)) return
        val openPi = PendingIntent.getActivity(c, 13, openIntent(), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(c, CH)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(0xFF1B5E4B.toInt())
            .setContentTitle("ورد القرآن 📖")
            .setContentText("حان وقت وردك اليومي — اضغط لتكمل من علامة الوقوف في «مثاني».")
            .setStyle(NotificationCompat.BigTextStyle().bigText("حان وقت وردك اليومي — اضغط لتكمل من علامة الوقوف في «مثاني»."))
            .setContentIntent(openPi)
            .addAction(0, "أكمل الورد", openPi)
            .addAction(0, "لاحقًا (بعد ساعة)", pi(c, REQ_SNOOZE + 1, ACTION_SNOOZE))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        runCatching { c.getSystemService(NotificationManager::class.java).notify(ID, n) }
    }

    fun describe(c: Context): String {
        if (!Store.wirdOn(c)) return "متوقف"
        return if (Store.wirdMode(c) == "prayer") {
            val name = mapOf("fajr" to "الفجر", "dhuhr" to "الظهر", "asr" to "العصر", "maghrib" to "المغرب", "isha" to "العشاء")[Store.wirdPrayer(c)] ?: ""
            "بعد صلاة $name بـ${PrayerNotifs.minutesText(Store.wirdOffset(c))}"
        } else {
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, Store.wirdHour(c)); set(Calendar.MINUTE, Store.wirdMinute(c))
            }
            "كل يوم الساعة " + java.text.SimpleDateFormat("h:mm a", java.util.Locale("ar")).format(cal.time)
        }
    }
}

class WirdReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        when (intent.action) {
            WirdReminder.ACTION_SNOOZE -> WirdReminder.snooze(c)
            else -> {
                WirdReminder.notify(c)
                WirdReminder.schedule(c) // موعد الغد
            }
        }
    }
}
