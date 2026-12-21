package com.aszs111.sakina

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.gms.tasks.Tasks
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * تحديث المدينة تلقائيًا حسب الموقع: إذا ابتعد المستخدم أكثر من ١٠ كم عن المدينة المحفوظة
 * تُستبدل بموقعه الحالي، فتتغير المواقيت والتنبيهات والودجت والقبلة.
 */
object AutoCity {
    private const val THRESHOLD_M = 10_000f
    private const val WORK_PERIODIC = "sakina_autocity"
    private const val WORK_NOW = "sakina_autocity_now"

    /** جدولة الفحص الدوري (كل نصف ساعة) أو إلغاؤه */
    fun schedule(c: Context) {
        val wm = WorkManager.getInstance(c)
        if (Store.autoCity(c)) {
            wm.enqueueUniquePeriodicWork(
                WORK_PERIODIC,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<AutoCityWorker>(30, TimeUnit.MINUTES)
                    .setConstraints(Constraints.Builder().build())
                    .build()
            )
        } else {
            wm.cancelUniqueWork(WORK_PERIODIC)
        }
    }

    /** فحص فوري في الخلفية (عند فتح التطبيق أو تغيّر المنطقة الزمنية) */
    fun checkSoon(c: Context) {
        if (!Store.autoCity(c) || !Perms.fine(c)) return
        WorkManager.getInstance(c).enqueueUniqueWork(
            WORK_NOW, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<AutoCityWorker>().build()
        )
    }

    /** يُستدعى من خيط خلفي؛ يرجع true إذا تغيّرت المدينة */
    @SuppressLint("MissingPermission")
    fun runCheck(c: Context): Boolean {
        if (!Store.autoCity(c) || !Perms.fine(c)) return false
        val client = LocationServices.getFusedLocationProviderClient(c)
        var loc: Location? = runCatching { Tasks.await(client.lastLocation, 15, TimeUnit.SECONDS) }.getOrNull()
        // آخر موقع معروف قديم (أكثر من ساعة)؟ نطلب موقعًا جديدًا
        if (loc == null || System.currentTimeMillis() - loc.time > 60 * 60_000L) {
            loc = runCatching {
                Tasks.await(
                    client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, CancellationTokenSource().token),
                    30, TimeUnit.SECONDS
                )
            }.getOrNull() ?: loc
        }
        loc ?: return false
        return applyLocation(c, loc.latitude, loc.longitude)
    }

    fun applyLocation(c: Context, lat: Double, lng: Double): Boolean {
        Store.setLast(c, lat, lng)
        val cLat = Store.cityLat(c)
        val cLng = Store.cityLng(c)
        if (cLat != null && cLng != null) {
            val d = FloatArray(1)
            Location.distanceBetween(lat, lng, cLat, cLng, d)
            if (d[0] < THRESHOLD_M) return false
        }
        val place = CityApi.reverse(lat, lng)
        val name = place?.name ?: "موقعي الحالي"
        // المستخدم موجود فعلًا في هذا المكان، فمنطقة الجوال الزمنية هي الصحيحة
        Store.setCity(c, name, lat, lng, TimeZone.getDefault().id)
        val cc = place?.country
        if (cc != null && cc.isNotBlank() && cc != Store.cityCountry(c)) {
            Store.setMethodAuto(c, methodForCountry(cc))
            Store.setCityCountry(c, cc)
        }
        AlertScheduler.refreshAll(c)
        return true
    }
}

class AutoCityWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        runCatching { AutoCity.runCheck(applicationContext) }
        return Result.success()
    }
}
