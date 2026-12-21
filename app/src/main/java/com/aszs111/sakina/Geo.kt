package com.aszs111.sakina

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource

// ---------------- الأذونات ----------------
object Perms {
    private fun has(c: Context, p: String) =
        ContextCompat.checkSelfPermission(c, p) == PackageManager.PERMISSION_GRANTED

    fun fine(c: Context) = has(c, Manifest.permission.ACCESS_FINE_LOCATION)

    fun background(c: Context) =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || has(c, Manifest.permission.ACCESS_BACKGROUND_LOCATION)

    fun notifications(c: Context) =
        Build.VERSION.SDK_INT < 33 || has(c, Manifest.permission.POST_NOTIFICATIONS)

    fun dnd(c: Context) =
        c.getSystemService(android.app.NotificationManager::class.java).isNotificationPolicyAccessGranted

    fun battery(c: Context) =
        c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)

    fun allGood(c: Context) = fine(c) && background(c) && notifications(c) && dnd(c)

    fun dndIntent() = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)

    @SuppressLint("BatteryLife")
    fun batteryIntent(c: Context) =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${c.packageName}"))

    fun appSettingsIntent(c: Context) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}"))
}

// ---------------- السياج الجغرافي ----------------
object GeofenceManager {
    private fun pendingIntent(c: Context): PendingIntent =
        PendingIntent.getBroadcast(
            c, 0, Intent(c, GeofenceReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )

    /** يعيد تسجيل نطاقات المساجد كلها، ثم يطابق الموقع الحالي */
    @SuppressLint("MissingPermission")
    fun sync(c: Context) {
        val ctx = c.applicationContext
        SilenceController.dropMissing(ctx)
        val client = LocationServices.getGeofencingClient(ctx)
        client.removeGeofences(pendingIntent(ctx)).addOnCompleteListener {
            if (!Store.isEnabled(ctx) || !Perms.fine(ctx)) return@addOnCompleteListener
            val list = Store.mosques(ctx).filter { it.enabled }
            if (list.isEmpty()) return@addOnCompleteListener
            val req = GeofencingRequest.Builder()
                .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
                .addGeofences(list.map { m ->
                    Geofence.Builder()
                        .setRequestId(m.id)
                        .setCircularRegion(m.lat, m.lng, m.radius.toFloat())
                        .setExpirationDuration(Geofence.NEVER_EXPIRE)
                        .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
                        .build()
                })
                .build()
            runCatching { client.addGeofences(req, pendingIntent(ctx)) }
            checkNow(ctx)
        }
        if (Store.isEnabled(ctx) && Store.precise(ctx)) PreciseService.start(ctx) else PreciseService.stop(ctx)
    }

    /** قراءة موقع واحدة لمطابقة الحالة (مثلًا بعد إعادة التشغيل) */
    @SuppressLint("MissingPermission")
    fun checkNow(c: Context) {
        if (!Perms.fine(c)) return
        runCatching {
            LocationServices.getFusedLocationProviderClient(c)
                .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, CancellationTokenSource().token)
                .addOnSuccessListener { loc -> if (loc != null) SilenceController.reconcile(c, loc) }
        }
    }
}

class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        val ev = GeofencingEvent.fromIntent(intent) ?: return
        if (ev.hasError()) return
        val ids = ev.triggeringGeofences?.map { it.requestId } ?: return
        when (ev.geofenceTransition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> ids.forEach { SilenceController.onEnter(c, it) }
            Geofence.GEOFENCE_TRANSITION_EXIT -> ids.forEach { SilenceController.onExit(c, it) }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        GeofenceManager.sync(c)
        TimeSilence.check(c)
        AlertScheduler.refreshAll(c)
        AutoCity.schedule(c)
        AutoCity.checkSoon(c)
        WirdReminder.schedule(c)
    }
}

class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        if (intent.action == ACTION_SKIP) SilenceController.skipThisVisit(c)
        if (intent.action == ACTION_END_TIMED) TimeSilence.end(c, notify = false)
    }

    companion object {
        const val ACTION_SKIP = "com.aszs111.sakina.SKIP"
        const val ACTION_END_TIMED = "com.aszs111.sakina.END_TIMED"
    }
}

// ---------------- الوضع الدقيق ----------------
/** خدمة أمامية تتابع الموقع كل نصف دقيقة تقريبًا، أدق من السياج الجغرافي وتستهلك بطارية أكثر */
class PreciseService : Service() {
    private lateinit var client: FusedLocationProviderClient

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.lastLocation?.let { SilenceController.reconcile(applicationContext, it) }
        }
    }

    override fun onCreate() {
        super.onCreate()
        client = LocationServices.getFusedLocationProviderClient(this)
    }

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = Notifs.serviceNotification(this)
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(Notifs.ID_SERVICE, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(Notifs.ID_SERVICE, n)
            }
        } catch (e: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!Perms.fine(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 30_000L)
            .setMinUpdateIntervalMillis(15_000L)
            .build()
        try {
            client.removeLocationUpdates(callback)
            client.requestLocationUpdates(req, callback, Looper.getMainLooper())
        } catch (e: SecurityException) {
            stopSelf()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        client.removeLocationUpdates(callback)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        fun start(c: Context) {
            runCatching { ContextCompat.startForegroundService(c, Intent(c, PreciseService::class.java)) }
        }

        fun stop(c: Context) {
            runCatching { c.stopService(Intent(c, PreciseService::class.java)) }
        }
    }
}
