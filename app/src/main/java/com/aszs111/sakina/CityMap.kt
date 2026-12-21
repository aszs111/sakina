package com.aszs111.sakina

import android.annotation.SuppressLint
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.config.Configuration
import org.osmdroid.events.DelayedMapListener
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import java.io.File
import java.util.Locale
import java.util.TimeZone

/**
 * اختيار المدينة من الخريطة: علامة «+» ثابتة في الوسط، يحرّك المستخدم الخريطة تحتها
 * فتظهر مواقيت تلك النقطة فورًا، ويعتمدها بزر.
 */
@SuppressLint("MissingPermission")
@Composable
fun CityMapPicker(onDismiss: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onDismiss)

    val start = remember {
        val lat = Store.cityLat(ctx) ?: Store.lastLat(ctx)
        val lng = Store.cityLng(ctx) ?: Store.lastLng(ctx)
        if (lat != null && lng != null) GeoPoint(lat, lng) else GeoPoint(24.7136, 46.6753)
    }
    var center by remember { mutableStateOf(start) }
    var place by remember { mutableStateOf<CityResult?>(null) }
    var zoneId by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    val map = remember {
        Configuration.getInstance().apply {
            userAgentValue = "Sakina-Android/1.6 (github.com/aszs111/sakina)"
            osmdroidBasePath = File(ctx.cacheDir, "osmdroid")
            osmdroidTileCache = File(ctx.cacheDir, "osmdroid/tiles")
        }
        MapView(ctx).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 2.0
            maxZoomLevel = 18.0
            isTilesScaledToDpi = true
            controller.setZoom(if (Store.cityLat(ctx) != null) 10.0 else 5.0)
            controller.setCenter(start)
            if (Perms.fine(ctx)) {
                runCatching {
                    val me = MyLocationNewOverlay(GpsMyLocationProvider(ctx), this)
                    me.enableMyLocation()
                    overlays.add(me)
                }
            }
        }
    }

    DisposableEffect(Unit) {
        val listener = DelayedMapListener(object : MapListener {
            override fun onScroll(event: ScrollEvent?): Boolean {
                center = GeoPoint(map.mapCenter.latitude, map.mapCenter.longitude); return false
            }
            override fun onZoom(event: ZoomEvent?): Boolean {
                center = GeoPoint(map.mapCenter.latitude, map.mapCenter.longitude); return false
            }
        }, 500)
        map.addMapListener(listener)
        map.onResume()
        onDispose {
            map.removeMapListener(listener)
            map.onPause()
            map.onDetach()
        }
    }

    // اسم المكان ومنطقته الزمنية للنقطة التي تحت العلامة (يُلغى الطلب السابق عند تحريك الخريطة)
    LaunchedEffect(center) {
        loading = true
        place = null
        zoneId = null
        delay(250)
        val lat = center.latitude
        val lng = center.longitude
        val p = withContext(Dispatchers.IO) { CityApi.reverse(lat, lng) }
        place = p
        zoneId = withContext(Dispatchers.IO) { CityApi.timezone(lat, lng) }
        loading = false
    }

    fun goToMyLocation() {
        if (!Perms.fine(ctx)) return
        LocationServices.getFusedLocationProviderClient(ctx)
            .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, CancellationTokenSource().token)
            .addOnSuccessListener { loc ->
                if (loc != null) {
                    map.controller.setZoom(12.0)
                    map.controller.animateTo(GeoPoint(loc.latitude, loc.longitude))
                }
            }
    }

    val zone: TimeZone = zoneId?.let { TimeZone.getTimeZone(it) } ?: Prayer.approxZone(center.longitude)
    val method = methodForCountry(place?.country)
    val rows = remember(center, zone, method) {
        runCatching { Prayer.forPoint(center.latitude, center.longitude, zone, method, Store.hanafi(ctx)) }.getOrDefault(emptyList())
    }
    val fmt = remember(zone) { java.text.SimpleDateFormat("h:mm a", Locale("ar")).apply { timeZone = zone } }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
      Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            AndroidView(factory = { map }, modifier = Modifier.fillMaxSize())

            // علامة + في المنتصف (لا تعترض اللمس)
            Canvas(Modifier.align(Alignment.Center).size(56.dp)) {
                val c = Offset(size.width / 2, size.height / 2)
                val r = size.minDimension / 2
                listOf(Color.White to 9f, GreenDark to 4.5f).forEach { (col, w) ->
                    drawLine(col, Offset(c.x - r, c.y), Offset(c.x + r, c.y), strokeWidth = w, cap = StrokeCap.Round)
                    drawLine(col, Offset(c.x, c.y - r), Offset(c.x, c.y + r), strokeWidth = w, cap = StrokeCap.Round)
                }
                drawCircle(Gold, 5f, c)
            }

            // الشريط العلوي
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(shape = RoundedCornerShape(14.dp), color = Color.White, modifier = Modifier.weight(1f)) {
                    Text(
                        "حرّك الخريطة حتى تكون علامة + على المكان الذي تريد مواقيته",
                        fontFamily = Markazi, fontSize = 18.sp, color = GreenDark,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
                Spacer(Modifier.width(6.dp))
                Surface(shape = RoundedCornerShape(14.dp), color = Color.White) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "إغلاق") }
                }
            }

            ExtendedFloatingActionButton(
                onClick = { goToMyLocation() },
                containerColor = Color.White,
                contentColor = Green,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp),
            ) {
                Icon(Icons.Filled.LocationOn, null)
                Spacer(Modifier.width(6.dp))
                Text(if (Perms.fine(ctx)) "موقعي الحالي" else "موقعي (يحتاج إذن الموقع)", fontFamily = Markazi, fontSize = 19.sp)
            }
        }

            // اللوحة السفلية (خارج الخريطة حتى تبقى العلامة في وسط الخريطة الظاهرة)
            run {
                Surface(
                    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                    color = CardBg,
                    shadowElevation = 8.dp,
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(16.dp)
                    ) {
                        Text(
                            place?.name ?: if (loading) "جارٍ التعرف على المكان…" else "موقع على الخريطة",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "%.4f، %.4f".format(Locale.US, center.latitude, center.longitude) +
                                " — " + (zoneId ?: "توقيت تقريبي ${zone.id}"),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.Gray,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            rows.forEach { r ->
                                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(r.name, fontFamily = Markazi, fontSize = 17.sp, color = GreenDark, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        fmt.format(r.time),
                                        fontFamily = Markazi, fontSize = 16.sp, color = Color.DarkGray, textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                        Text(
                            methodName(method),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.Gray,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    saving = true
                                    scope.launch {
                                        val lat = center.latitude
                                        val lng = center.longitude
                                        // إن لم تصل البيانات بعد نحاول مرة أخيرة
                                        val p = place ?: withContext(Dispatchers.IO) { CityApi.reverse(lat, lng) }
                                        val z = zoneId ?: withContext(Dispatchers.IO) { CityApi.timezone(lat, lng) }
                                            ?: Prayer.approxZone(lng).id
                                        Store.setCity(ctx, p?.name ?: "موقع على الخريطة", lat, lng, z)
                                        Store.setMethodAuto(ctx, methodForCountry(p?.country))
                                        Store.setCityCountry(ctx, p?.country)
                                        if (Store.autoCity(ctx)) {
                                            Store.setAutoCity(ctx, false)
                                            AutoCity.schedule(ctx)
                                        }
                                        AlertScheduler.refreshAll(ctx)
                                        saving = false
                                        onDone()
                                    }
                                },
                                enabled = !saving,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f),
                            ) { Text(if (saving) "جارٍ الحفظ…" else "اعتماد هذا الموقع") }
                            OutlinedButton(onClick = onDismiss, shape = RoundedCornerShape(12.dp)) { Text("إلغاء") }
                        }
                    }
                }
            }
        }
    }
}
