package com.aszs111.sakina

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat

class SakinaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifs.createChannels(this)
        PrayerNotifs.createChannel(this)
        AlertScheduler.scheduleNext(this)
        AutoCity.schedule(this)
        WirdReminder.createChannel(this)
        Subha.createChannel(this)
        Eclipses.createChannel(this)
        WirdReminder.schedule(this)
    }
}

object Notifs {
    private const val CH_SILENCE = "silence"
    private const val CH_SERVICE = "service"
    private const val ID_STATUS = 10
    private const val ID_DND = 11
    const val ID_SERVICE = 12

    fun createChannels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_SILENCE, "حالة الصمت في المسجد", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "إشعار قبل الصمت وعند العودة للوضع الطبيعي"
                setBypassDnd(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_SERVICE, "الوضع الدقيق", NotificationManager.IMPORTANCE_LOW).apply {
                description = "إشعار ثابت أثناء تشغيل متابعة الموقع الدقيقة"
            }
        )
    }

    private fun openApp(c: Context): PendingIntent =
        PendingIntent.getActivity(
            c, 0, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun skipAction(c: Context, label: String): NotificationCompat.Action {
        val pi = PendingIntent.getBroadcast(
            c, 1, Intent(c, ActionReceiver::class.java).setAction(ActionReceiver.ACTION_SKIP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Action(0, label, pi)
    }

    private fun post(c: Context, id: Int, n: Notification) {
        if (!Perms.notifications(c)) return
        runCatching { c.getSystemService(NotificationManager::class.java).notify(id, n) }
    }

    private fun base(c: Context, title: String, text: String) =
        NotificationCompat.Builder(c, CH_SILENCE)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(0xFF1B5E4B.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp(c))
            .setPriority(NotificationCompat.PRIORITY_HIGH)

    fun pending(c: Context, name: String, delay: Int) {
        val n = base(c, "دخلت $name", "سيتحول الجوال إلى الصامت التام بعد ${delay.ar()} ثانية.")
            .addAction(skipAction(c, "ليس هذه المرة"))
            .setTimeoutAfter(delay * 1000L + 2000L)
            .build()
        post(c, ID_STATUS, n)
    }

    fun silenced(c: Context, name: String) {
        val n = base(c, "الجوال صامت — $name", "سيرجع إلى وضعه الطبيعي عند خروجك من المسجد.")
            .addAction(skipAction(c, "إلغاء الصمت"))
            .setOngoing(true)
            .setSilent(true)
            .build()
        post(c, ID_STATUS, n)
    }

    fun restored(c: Context) {
        val n = base(c, "رجع الجوال إلى وضعه الطبيعي", "خرجت من نطاق المسجد.")
            .setAutoCancel(true)
            .setTimeoutAfter(5 * 60 * 1000L)
            .build()
        post(c, ID_STATUS, n)
    }

    fun skipped(c: Context) {
        val n = base(c, "لن يُصمَت الجوال هذه المرة", "سيعمل الصمت التلقائي من جديد في دخولك القادم.")
            .setAutoCancel(true)
            .setTimeoutAfter(60 * 1000L)
            .build()
        post(c, ID_STATUS, n)
    }

    fun needDnd(c: Context) {
        val pi = PendingIntent.getActivity(
            c, 2, Perms.dndIntent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = base(c, "سكينة تحتاج إذن «عدم الإزعاج»", "اضغط هنا وفعّل «سكينة» حتى يستطيع التطبيق إصمات الجوال في المسجد.")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        post(c, ID_DND, n)
    }

    fun silenceFailed(c: Context) {
        val pi = PendingIntent.getActivity(
            c, 8, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = base(c, "لم يستطع سكينة إصمات الجوال", "جوالك رفض تغيير وضع الصوت. افتح سكينة ← الإعدادات ← صمت المسجد، وأعد منح إذن «عدم الإزعاج».")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        post(c, ID_DND, n)
    }

    fun cancelPending(c: Context) {
        // يُلغى إشعار المهلة فقط إذا لم يكن الجوال صامتًا (إشعار الصمت يُستبدل لاحقًا)
        if (!Store.silencedByApp(c)) cancelStatus(c)
    }

    fun cancelStatus(c: Context) {
        c.getSystemService(NotificationManager::class.java).cancel(ID_STATUS)
    }

    fun serviceNotification(c: Context): Notification =
        NotificationCompat.Builder(c, CH_SERVICE)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(0xFF1B5E4B.toInt())
            .setContentTitle("سكينة — الوضع الدقيق يعمل")
            .setContentText("يتابع قربك من مساجدك لإصمات الجوال تلقائيًا.")
            .setContentIntent(openApp(c))
            .setOngoing(true)
            .setSilent(true)
            .build()
}
