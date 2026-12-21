package com.aszs111.sakina

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat

/** الربط بـ«سبحة» (الويب): أذكار ما بعد الصلاة تفتحها مباشرة على سبحان الله ٣٣… */
object Subha {
    const val URL = "https://aszs111.github.io/subha-web/"
    const val URL_SALAH = "https://aszs111.github.io/subha-web/?adhkar=salah"
    private const val CH = "adhkar"
    private const val ID = 40

    private fun view(url: String) = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun open(c: Context, salah: Boolean = false) {
        runCatching { c.startActivity(view(if (salah) URL_SALAH else URL)) }
    }

    fun createChannel(c: Context) {
        c.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CH, "أذكار ما بعد الصلاة", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "تذكير بأذكار ما بعد الصلاة يفتح «سبحة»"
            }
        )
    }

    fun notifyAdhkar(c: Context, row: PrayerRow) {
        if (!Perms.notifications(c) || row.key == "sunrise") return
        val pi = PendingIntent.getActivity(
            c, 14, view(URL_SALAH), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(c, CH)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(0xFF1B5E4B.toInt())
            .setContentTitle("أذكار ما بعد صلاة ${row.name}")
            .setContentText("سبحان الله ٣٣، الحمد لله ٣٣، الله أكبر ٣٣ — اضغط لتفتح «سبحة».")
            .setContentIntent(pi)
            .addAction(0, "افتح السبحة", pi)
            .setAutoCancel(true)
            .setTimeoutAfter(60 * 60_000L)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        runCatching { c.getSystemService(NotificationManager::class.java).notify(ID, n) }
    }
}
