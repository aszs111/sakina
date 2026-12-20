package com.aszs111.sakina

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.widget.RemoteViews
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

object QiblaMath {
    private const val KAABA_LAT = 21.422487
    private const val KAABA_LNG = 39.826206

    /** اتجاه القبلة بالدرجات من الشمال الحقيقي (مع عقارب الساعة) */
    fun bearing(lat: Double, lng: Double): Double {
        val p1 = Math.toRadians(lat)
        val p2 = Math.toRadians(KAABA_LAT)
        val dl = Math.toRadians(KAABA_LNG - lng)
        val th = atan2(sin(dl), cos(p1) * tan(p2) - sin(p1) * cos(dl))
        return (Math.toDegrees(th) + 360.0) % 360.0
    }

    fun distanceKm(lat: Double, lng: Double): Int {
        val d = FloatArray(1)
        Location.distanceBetween(lat, lng, KAABA_LAT, KAABA_LNG, d)
        return (d[0] / 1000f).toInt()
    }

    /** موقع الحساب: المدينة المختارة، وإلا آخر موقع معروف */
    fun savedPoint(c: Context): Pair<Double, Double>? {
        val lat = Store.cityLat(c) ?: Store.lastLat(c) ?: return null
        val lng = Store.cityLng(c) ?: Store.lastLng(c) ?: return null
        return lat to lng
    }

    fun directionName(deg: Double): String {
        val names = listOf("الشمال", "الشمال الشرقي", "الشرق", "الجنوب الشرقي", "الجنوب", "الجنوب الغربي", "الغرب", "الشمال الغربي")
        return names[(((deg + 22.5) % 360) / 45).toInt()]
    }
}

/** شاشة القبلة الكبيرة: سهم يدور مع البوصلة ويشير إلى الكعبة */
class QiblaActivity : ComponentActivity(), SensorEventListener {
    private lateinit var sm: SensorManager
    private var azimuth by mutableFloatStateOf(0f)        // اتجاه الجوال من الشمال الحقيقي
    private var accuracy by mutableIntStateOf(SensorManager.SENSOR_STATUS_ACCURACY_HIGH)
    private var point by mutableStateOf<Pair<Double, Double>?>(null)
    private var fromGps by mutableStateOf(false)
    private var noSensor by mutableStateOf(false)
    private var declination = 0f
    private var smoothed = Float.NaN
    private var wasAligned = false

    private val gravity = FloatArray(3)
    private val geomag = FloatArray(3)
    private var haveG = false
    private var haveM = false

    @SuppressLint("MissingPermission")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        sm = getSystemService(SensorManager::class.java)
        point = QiblaMath.savedPoint(this)
        point?.let { updateDeclination(it.first, it.second) }

        // الموقع الحالي أدق من مركز المدينة
        if (Perms.fine(this)) {
            runCatching {
                LocationServices.getFusedLocationProviderClient(this)
                    .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, CancellationTokenSource().token)
                    .addOnSuccessListener { loc ->
                        if (loc != null) {
                            point = loc.latitude to loc.longitude
                            fromGps = true
                            updateDeclination(loc.latitude, loc.longitude)
                        }
                    }
            }
        }

        setContent { SakinaTheme { QiblaScreen() } }
    }

    private fun updateDeclination(lat: Double, lng: Double) {
        declination = GeomagneticField(lat.toFloat(), lng.toFloat(), 0f, System.currentTimeMillis()).declination
    }

    override fun onResume() {
        super.onResume()
        val rv = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (rv != null) {
            sm.registerListener(this, rv, SensorManager.SENSOR_DELAY_UI)
        } else {
            val acc = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            val mag = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
            if (acc == null || mag == null) noSensor = true
            acc?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
            mag?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        }
        // لمعرفة حالة معايرة البوصلة
        sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
    }

    override fun onPause() {
        super.onPause()
        sm.unregisterListener(this)
    }

    override fun onSensorChanged(e: SensorEvent) {
        val r = FloatArray(9)
        when (e.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> SensorManager.getRotationMatrixFromVector(r, e.values)
            Sensor.TYPE_ACCELEROMETER -> {
                System.arraycopy(e.values, 0, gravity, 0, 3); haveG = true
                if (!haveM || sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null) return
                if (!SensorManager.getRotationMatrix(r, null, gravity, geomag)) return
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                System.arraycopy(e.values, 0, geomag, 0, 3); haveM = true
                accuracy = e.accuracy
                if (!haveG || sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null) return
                if (!SensorManager.getRotationMatrix(r, null, gravity, geomag)) return
            }
            else -> return
        }
        val o = FloatArray(3)
        SensorManager.getOrientation(r, o)
        val raw = ((Math.toDegrees(o[0].toDouble()).toFloat() + declination) + 360f) % 360f
        // تنعيم مع مراعاة الالتفاف عند ٣٦٠
        smoothed = if (smoothed.isNaN()) raw else {
            var diff = raw - smoothed
            if (diff > 180) diff -= 360
            if (diff < -180) diff += 360
            (smoothed + diff * 0.15f + 360f) % 360f
        }
        azimuth = smoothed
    }

    override fun onAccuracyChanged(sensor: Sensor, acc: Int) {
        if (sensor.type == Sensor.TYPE_MAGNETIC_FIELD) accuracy = acc
    }

    private fun vibrateOnce() {
        val v = getSystemService(Vibrator::class.java) ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(60, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    @androidx.compose.runtime.Composable
    private fun QiblaScreen() {
        val p = point
        val qibla = p?.let { QiblaMath.bearing(it.first, it.second) }
        val rel = qibla?.let { ((it - azimuth + 540.0) % 360.0) - 180.0 } // -180..180
        val aligned = rel != null && abs(rel) <= 4.0
        if (aligned && !wasAligned) vibrateOnce()
        wasAligned = aligned

        val bg = if (aligned) Color(0xFF0F5A3A) else GreenDark
        Column(
            Modifier
                .fillMaxSize()
                .background(bg)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.fillMaxWidth()) {
                IconButton(onClick = { finish() }, modifier = Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.Filled.Close, "إغلاق", tint = Color.White)
                }
                Text(
                    "اتجاه القبلة",
                    color = Color.White,
                    fontFamily = Markazi,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            if (p == null || qibla == null) {
                Spacer(Modifier.height(40.dp))
                Text(
                    "اختر مدينتك من الإعدادات أو امنح إذن الموقع لمعرفة اتجاه القبلة.",
                    color = Color.White, fontFamily = Markazi, fontSize = 24.sp, textAlign = TextAlign.Center,
                )
                return@Column
            }

            Spacer(Modifier.height(8.dp))
            Text(
                if (aligned) "أنت متجه إلى القبلة" else if (rel!! > 0) "استدر يمينًا" else "استدر يسارًا",
                color = if (aligned) Color(0xFFB8F5C9) else Color(0xFFE8C97A),
                fontFamily = Markazi,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
            )

            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .padding(8.dp)
                ) {
                    val c = Offset(size.width / 2, size.height / 2)
                    val radius = size.minDimension / 2
                    // قرص البوصلة يدور عكس اتجاه الجوال
                    rotate(-azimuth, c) {
                        drawCircle(Color(0x22FFFFFF), radius, c)
                        drawCircle(Color(0x66FFFFFF), radius, c, style = Stroke(3f))
                        for (i in 0 until 72) {
                            val long = i % 6 == 0
                            val a = Math.toRadians(i * 5.0)
                            val r1 = radius * (if (long) 0.86f else 0.92f)
                            drawLine(
                                if (i == 0) Color(0xFFFF6B6B) else Color(0x99FFFFFF),
                                Offset(c.x + (r1 * sin(a)).toFloat(), c.y - (r1 * cos(a)).toFloat()),
                                Offset(c.x + (radius * 0.97f * sin(a)).toFloat(), c.y - (radius * 0.97f * cos(a)).toFloat()),
                                strokeWidth = if (long) 5f else 2f,
                            )
                        }
                        // علامة الشمال
                        val n = Path().apply {
                            moveTo(c.x, c.y - radius * 0.80f)
                            lineTo(c.x - radius * 0.05f, c.y - radius * 0.68f)
                            lineTo(c.x + radius * 0.05f, c.y - radius * 0.68f)
                            close()
                        }
                        drawPath(n, Color(0xFFFF6B6B))
                    }
                    // السهم الكبير يشير إلى القبلة
                    rotate(rel!!.toFloat(), c) {
                        val gold = if (aligned) Color(0xFF7CF0A0) else Color(0xFFE8C97A)
                        val arrow = Path().apply {
                            moveTo(c.x, c.y - radius * 0.62f)                       // الرأس
                            lineTo(c.x - radius * 0.20f, c.y - radius * 0.28f)
                            lineTo(c.x - radius * 0.07f, c.y - radius * 0.28f)
                            lineTo(c.x - radius * 0.07f, c.y + radius * 0.45f)
                            lineTo(c.x + radius * 0.07f, c.y + radius * 0.45f)
                            lineTo(c.x + radius * 0.07f, c.y - radius * 0.28f)
                            lineTo(c.x + radius * 0.20f, c.y - radius * 0.28f)
                            close()
                        }
                        drawPath(arrow, gold)
                        // مكعب الكعبة عند رأس السهم
                        val k = radius * 0.10f
                        val top = c.y - radius * 0.80f
                        drawRect(Color.Black, Offset(c.x - k / 2, top - k / 2), androidx.compose.ui.geometry.Size(k, k))
                        drawRect(Color(0xFFD9B45A), Offset(c.x - k / 2, top - k / 2 + k * 0.25f), androidx.compose.ui.geometry.Size(k, k * 0.12f))
                    }
                    drawCircle(Color.White, radius * 0.04f, c)
                }
            }

            Text(
                "القبلة: ${"%d".format(Locale("ar"), qibla.toInt())}° من الشمال (${QiblaMath.directionName(qibla)})",
                color = Color.White, fontFamily = Markazi, fontSize = 22.sp,
            )
            Text(
                "المسافة إلى مكة: ${"%,d".format(Locale("ar"), QiblaMath.distanceKm(p.first, p.second))} كم",
                color = Color(0xFFB9CFC4), fontFamily = Markazi, fontSize = 19.sp,
            )
            Text(
                if (fromGps) "حسب موقعك الحالي" else "حسب ${Store.cityName(this@QiblaActivity) ?: "آخر موقع"}",
                color = Color(0xFFB9CFC4), fontFamily = Markazi, fontSize = 17.sp,
            )
            if (noSensor) {
                Text("جوالك لا يحتوي على بوصلة؛ استعن بالدرجة المكتوبة أعلاه.", color = Color(0xFFFFB4A9),
                    fontFamily = Markazi, fontSize = 18.sp, textAlign = TextAlign.Center)
            } else if (accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW) {
                Box(
                    Modifier
                        .padding(top = 6.dp)
                        .background(Color(0x33FFFFFF), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        "البوصلة تحتاج معايرة: حرّك الجوال في الهواء على شكل الرقم ٨، وابتعد عن المعادن والمغناطيس.",
                        color = Color.White, fontFamily = Markazi, fontSize = 17.sp, textAlign = TextAlign.Center,
                    )
                }
            } else {
                Text("أمسك الجوال مستويًا بعيدًا عن المعادن.", color = Color(0xFFB9CFC4), fontFamily = Markazi, fontSize = 16.sp)
            }
        }
    }
}

/** ودجت صغير للقبلة: يفتح شاشة السهم الكبير */
class QiblaWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, mgr: AppWidgetManager, ids: IntArray) = update(c, mgr, ids)

    companion object {
        fun updateAll(c: Context) {
            val mgr = AppWidgetManager.getInstance(c)
            val ids = mgr.getAppWidgetIds(ComponentName(c, QiblaWidget::class.java))
            if (ids.isNotEmpty()) update(c, mgr, ids)
        }

        fun update(c: Context, mgr: AppWidgetManager, ids: IntArray) {
            val rv = RemoteViews(c.packageName, R.layout.widget_qibla)
            val pi = PendingIntent.getActivity(
                c, 6, Intent(c, QiblaActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            rv.setOnClickPendingIntent(R.id.q_root, pi)
            val p = QiblaMath.savedPoint(c)
            rv.setTextViewText(
                R.id.q_deg,
                p?.let { "%d°".format(Locale("ar"), QiblaMath.bearing(it.first, it.second).toInt()) } ?: "القبلة"
            )
            mgr.updateAppWidget(ids, rv)
        }
    }
}
