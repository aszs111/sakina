package com.aszs111.sakina

import android.app.NotificationManager
import android.content.Context
import android.location.Location
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * المنطق الأساسي: الدخول إلى نطاق مسجد ← صمت تام (عدم إزعاج كامل)،
 * والخروج من النطاق نفسه ← إرجاع الجوال إلى وضعه السابق.
 */
object SilenceController {
    private const val WORK = "sakina_silence"

    @Synchronized
    fun onEnter(c: Context, id: String) {
        if (!Store.isEnabled(c)) return
        val m = Store.mosques(c).find { it.id == id && it.enabled } ?: return
        val inside = Store.inside(c)
        if (id in inside) return
        Store.setInside(c, inside + id)

        if (id in Store.skipped(c)) return
        if (Store.silencedByApp(c)) {
            Notifs.silenced(c, m.name)
            return
        }

        val delay = Store.delaySec(c)
        if (delay <= 0) {
            if (applySilence(c)) Notifs.silenced(c, m.name)
        } else {
            Notifs.pending(c, m.name, delay)
            WorkManager.getInstance(c).enqueueUniqueWork(
                WORK,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<SilenceWorker>()
                    .setInitialDelay(delay.toLong(), TimeUnit.SECONDS)
                    .build()
            )
        }
    }

    @Synchronized
    fun onExit(c: Context, id: String) {
        val inside = Store.inside(c)
        if (id !in inside) return
        val now = inside - id
        Store.setInside(c, now)
        Store.setSkipped(c, Store.skipped(c) - id)

        val activeLeft = now - Store.skipped(c)
        if (activeLeft.isEmpty()) {
            WorkManager.getInstance(c).cancelUniqueWork(WORK)
            Notifs.cancelPending(c)
            if (Store.silencedByApp(c)) {
                restore(c)
                Notifs.restored(c)
            }
        }
    }

    /** ينفّذه العامل بعد انتهاء مهلة الإشعار */
    @Synchronized
    fun applyPending(c: Context) {
        if (!Store.isEnabled(c)) return
        val active = Store.inside(c) - Store.skipped(c)
        if (active.isEmpty() || Store.silencedByApp(c)) return
        val name = Store.mosques(c).find { it.id in active }?.name ?: "المسجد"
        if (applySilence(c)) Notifs.silenced(c, name)
    }

    /** زر «ليس هذه المرة» أو «إلغاء الصمت» في الإشعار */
    @Synchronized
    fun skipThisVisit(c: Context) {
        Store.setSkipped(c, Store.skipped(c) + Store.inside(c))
        WorkManager.getInstance(c).cancelUniqueWork(WORK)
        Notifs.cancelPending(c)
        if (Store.silencedByApp(c)) restore(c)
        Notifs.skipped(c)
    }

    /** إيقاف كل شيء (عند إطفاء التشغيل التلقائي) */
    @Synchronized
    fun resetAll(c: Context) {
        WorkManager.getInstance(c).cancelUniqueWork(WORK)
        Notifs.cancelPending(c)
        if (Store.silencedByApp(c)) restore(c)
        Store.setInside(c, emptySet())
        Store.setSkipped(c, emptySet())
        Notifs.cancelStatus(c)
    }

    /** يخرج من المساجد المحذوفة أو المعطّلة */
    @Synchronized
    fun dropMissing(c: Context) {
        val valid = Store.mosques(c).filter { it.enabled }.map { it.id }.toSet()
        (Store.inside(c) - valid).forEach { onExit(c, it) }
    }

    /**
     * مقارنة موقع فعلي بنطاقات المساجد (الوضع الدقيق، وبعد التشغيل).
     * الخروج يحتاج تأكيدًا: المسافة ناقص دقة القياس أكبر من نصف القطر + ١٥م،
     * حتى لا يرنّ الجوال أثناء الصلاة بسبب قراءة GPS ضعيفة داخل المبنى.
     */
    @Synchronized
    fun reconcile(c: Context, loc: Location) {
        Store.setLast(c, loc.latitude, loc.longitude)
        if (!Store.isEnabled(c)) return
        val acc = if (loc.hasAccuracy()) loc.accuracy else 50f
        Store.mosques(c).filter { it.enabled }.forEach { m ->
            val d = FloatArray(1)
            Location.distanceBetween(loc.latitude, loc.longitude, m.lat, m.lng, d)
            val wasIn = m.id in Store.inside(c)
            if (!wasIn && d[0] <= m.radius && acc <= 80f) onEnter(c, m.id)
            else if (wasIn && d[0] - acc > m.radius + 15f) onExit(c, m.id)
        }
        dropMissing(c)
    }

    fun applySilence(c: Context): Boolean {
        val nm = c.getSystemService(NotificationManager::class.java)
        if (!nm.isNotificationPolicyAccessGranted) {
            Notifs.needDnd(c)
            return false
        }
        val current = nm.currentInterruptionFilter
        Store.setPrevFilter(
            c,
            if (current == NotificationManager.INTERRUPTION_FILTER_UNKNOWN) NotificationManager.INTERRUPTION_FILTER_ALL else current
        )
        return runCatching {
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE)
            Store.setSilencedByApp(c, true)
            true
        }.getOrDefault(false)
    }

    fun restore(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        if (nm.isNotificationPolicyAccessGranted &&
            nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_NONE
        ) {
            var prev = Store.prevFilter(c)
            if (prev == NotificationManager.INTERRUPTION_FILTER_NONE) prev = NotificationManager.INTERRUPTION_FILTER_ALL
            runCatching { nm.setInterruptionFilter(prev) }
        }
        Store.setSilencedByApp(c, false)
    }
}

class SilenceWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        SilenceController.applyPending(applicationContext)
        return Result.success()
    }
}
