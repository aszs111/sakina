package com.aszs111.sakina

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat

/**
 * الصمت عند دخول الوقت: يصمت الجوال عند الأذان مدةً يحددها المستخدم لكل صلاة، ثم يرجع الصوت.
 * يشترك مع صمت المسجد في طريقة الإصمات والإرجاع، فلا يرجع الصوت ما دام أحدهما فعّالًا.
 */
object TimeSilence {
    val PRAYERS = listOf("fajr" to "الفجر", "dhuhr" to "الظهر", "asr" to "العصر", "maghrib" to "المغرب", "isha" to "العشاء")
    private const val ID = 14

    fun minutesFor(c: Context, key: String) = Store.tsMin(c, key)

    @Synchronized
    fun start(c: Context, row: PrayerRow, minutes: Int) {
        val until = row.time.time + minutes * 60_000L
        if (until <= System.currentTimeMillis()) return
        Store.setTsActive(c, true, until, row.name)
        if (!Store.silencedByApp(c)) {
            if (!SilenceController.applySilence(c)) return
        }
        notifyOn(c, row.name, until)
    }

    /** انتهاء المدة أو إلغاؤها: يرجع الصوت إلا إذا كان المستخدم داخل مسجد */
    @Synchronized
    fun end(c: Context, notify: Boolean = true) {
        if (!Store.tsActive(c)) return
        Store.setTsActive(c, false, 0L, "")
        cancel(c)
        if (Store.silencedByApp(c) && !SilenceController.mosqueActive(c)) {
            SilenceController.restore(c)
            if (notify) notifyOff(c)
        }
    }

    /** احتياط: إن فات حدث الانتهاء (إعادة تشغيل الجوال مثلًا) */
    fun check(c: Context) {
        if (Store.tsActive(c) && System.currentTimeMillis() >= Store.tsUntil(c)) end(c)
    }

    private fun base(c: Context, title: String, text: String) =
        NotificationCompat.Builder(c, "silence")
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(0xFF1B5E4B.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(
                PendingIntent.getActivity(
                    c, 9, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )

    private fun post(c: Context, n: android.app.Notification) {
        if (!Perms.notifications(c)) return
        runCatching { c.getSystemService(NotificationManager::class.java).notify(ID, n) }
    }

    private fun notifyOn(c: Context, name: String, until: Long) {
        val pi = PendingIntent.getBroadcast(
            c, 3, Intent(c, ActionReceiver::class.java).setAction(ActionReceiver.ACTION_END_TIMED),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val t = Prayer.formatTime(c, java.util.Date(until))
        val n = base(c, "الجوال صامت لصلاة $name", "يرجع الصوت وحده الساعة $t.")
            .addAction(NotificationCompat.Action(0, "إرجاع الصوت الآن", pi))
            .setOngoing(true)
            .setSilent(true)
            .setTimeoutAfter(until - System.currentTimeMillis() + 60_000L)
            .build()
        post(c, n)
    }

    private fun notifyOff(c: Context) {
        val n = base(c, "رجع الصوت", "انتهت مدة الصمت بعد دخول الوقت.")
            .setAutoCancel(true)
            .setSilent(true)
            .setTimeoutAfter(5 * 60_000L)
            .build()
        post(c, n)
    }

    private fun cancel(c: Context) = c.getSystemService(NotificationManager::class.java).cancel(ID)
}
