package com.aszs111.sakina

import android.annotation.SuppressLint
import android.content.Context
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.activity.compose.BackHandler
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.config.Configuration
import org.osmdroid.events.DelayedMapListener
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

private data class FoundMosque(val name: String, val lat: Double, val lng: Double)

/** صور الأقمار الصناعية من Esri (ترتيب الرابط: z/y/x) */
private val EsriSatellite = object : OnlineTileSourceBase(
    "EsriWorldImagery", 0, 19, 256, "",
    arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/"),
    "© Esri"
) {
    override fun getTileURLString(pMapTileIndex: Long): String =
        baseUrl + MapTileIndex.getZoom(pMapTileIndex) + "/" +
            MapTileIndex.getY(pMapTileIndex) + "/" + MapTileIndex.getX(pMapTileIndex)
}

private const val UA = "Sakina-Android/1.1 (github.com/aszs111/sakina)"

private fun httpGet(url: String): String {
    val c = URL(url).openConnection() as HttpURLConnection
    c.setRequestProperty("User-Agent", UA)
    c.connectTimeout = 15_000
    c.readTimeout = 30_000
    if (c.responseCode !in 200..299) throw java.io.IOException("HTTP ${c.responseCode}")
    return c.inputStream.bufferedReader().use { it.readText() }
}

private fun httpPostForm(url: String, form: String): String {
    val c = URL(url).openConnection() as HttpURLConnection
    c.requestMethod = "POST"
    c.doOutput = true
    c.setRequestProperty("User-Agent", UA)
    c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
    c.connectTimeout = 15_000
    c.readTimeout = 30_000
    c.outputStream.use { it.write(form.toByteArray(Charsets.UTF_8)) }
    if (c.responseCode !in 200..299) throw java.io.IOException("HTTP ${c.responseCode}")
    return c.inputStream.bufferedReader().use { it.readText() }
}

/** عدة خوادم Overpass؛ إذا تعطّل أحدها جربنا التالي */
private val OVERPASS_SERVERS = listOf(
    "https://overpass-api.de/api/interpreter",
    "https://overpass.kumi.systems/api/interpreter",
    "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
    "https://overpass.private.coffee/api/interpreter",
)

private fun overpass(q: String): String {
    var last: Exception? = null
    for (server in OVERPASS_SERVERS) {
        try {
            val body = httpPostForm(server, "data=" + URLEncoder.encode(q, "UTF-8"))
            if (body.trimStart().startsWith("{")) return body
        } catch (e: Exception) {
            last = e
        }
    }
    throw last ?: java.io.IOException("overpass")
}

/** المساجد في المستطيل الظاهر من خريطة OpenStreetMap عبر Overpass */
private fun fetchMosques(s: Double, w: Double, n: Double, e: Double): List<FoundMosque> {
    val bbox = "$s,$w,$n,$e"
    val q = "[out:json][timeout:25];(" +
        "node[\"amenity\"=\"place_of_worship\"][\"religion\"=\"muslim\"]($bbox);" +
        "way[\"amenity\"=\"place_of_worship\"][\"religion\"=\"muslim\"]($bbox);" +
        "relation[\"amenity\"=\"place_of_worship\"][\"religion\"=\"muslim\"]($bbox);" +
        ");out center 300;"
    val body = overpass(q)
    val arr = JSONObject(body).optJSONArray("elements") ?: return emptyList()
    return (0 until arr.length()).mapNotNull { i ->
        val o = arr.getJSONObject(i)
        val center = o.optJSONObject("center")
        val lat = if (o.has("lat")) o.getDouble("lat") else center?.optDouble("lat") ?: return@mapNotNull null
        val lng = if (o.has("lon")) o.getDouble("lon") else center?.optDouble("lon") ?: return@mapNotNull null
        val tags = o.optJSONObject("tags")
        val name = tags?.optString("name:ar")?.takeIf { it.isNotBlank() }
            ?: tags?.optString("name")?.takeIf { it.isNotBlank() }
            ?: "مسجد"
        FoundMosque(name, lat, lng)
    }
}

/** بحث بالاسم عبر Nominatim، مع تفضيل المنطقة الظاهرة */
private fun searchPlaces(query: String, w: Double, n: Double, e: Double, s: Double): List<FoundMosque> {
    val url = "https://nominatim.openstreetmap.org/search?format=json&limit=15&accept-language=ar" +
        "&viewbox=$w,$n,$e,$s&q=" + URLEncoder.encode(query, "UTF-8")
    val arr = JSONArray(httpGet(url))
    return (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        val full = o.optString("display_name")
        FoundMosque(o.optString("name").ifBlank { full.substringBefore("،").substringBefore(",") }, o.getDouble("lat"), o.getDouble("lon"))
    }
}

/**
 * خريطة بملء الشاشة لاختيار المسجد:
 * تظهر المساجد القريبة كعلامات، والضغط على مسجد يختاره باسمه،
 * والضغط على أي مكان آخر يضع النقطة هناك.
 */
@SuppressLint("MissingPermission")
@Composable
fun MapPicker(
    start: Pair<Double, Double>?,
    radius: Int,
    onDismiss: () -> Unit,
    onPick: (name: String?, lat: Double, lng: Double) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    var selName by remember { mutableStateOf<String?>(null) }
    var selPoint by remember { mutableStateOf(start?.let { GeoPoint(it.first, it.second) }) }
    var status by remember { mutableStateOf<String?>(null) }
    var satellite by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    val holder = remember { MapHolder(ctx, start, radius) }

    fun select(name: String?, p: GeoPoint) {
        selName = name
        selPoint = p
        holder.showSelection(p)
    }

    DisposableEffect(Unit) {
        holder.onTap = { p -> select(null, p) }
        holder.onMosqueTap = { m -> select(m.name, GeoPoint(m.lat, m.lng)) }
        holder.onStatus = { status = it }
        holder.scope = scope
        holder.map.onResume()
        selPoint?.let { holder.showSelection(it) }
        if (start == null) {
            // لا نقطة سابقة: نبدأ من موقعي الحالي
            if (Perms.fine(ctx)) {
                LocationServices.getFusedLocationProviderClient(ctx)
                    .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, CancellationTokenSource().token)
                    .addOnSuccessListener { loc -> if (loc != null) holder.moveTo(GeoPoint(loc.latitude, loc.longitude), 17.5) }
            }
        }
        onDispose {
            holder.map.onPause()
            holder.map.onDetach()
        }
    }

    BackHandler(onBack = onDismiss)

    run {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize()) {
                AndroidView(factory = { holder.map }, modifier = Modifier.fillMaxSize())

                // ---------- الشريط العلوي ----------
                Column(
                    Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text("ابحث عن مسجد أو حي") },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Filled.Search, null) },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                focus.clearFocus()
                                if (query.isNotBlank()) holder.search(query.trim())
                            }),
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = Color.White,
                                unfocusedContainerColor = Color.White,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(6.dp))
                        Surface(shape = RoundedCornerShape(14.dp), color = Color.White) {
                            IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "إغلاق") }
                        }
                    }
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val chipColors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.White,
                            selectedContainerColor = Green,
                            selectedLabelColor = Color.White,
                        )
                        FilterChip(selected = !satellite, onClick = { satellite = false; holder.setSatellite(false) },
                            label = { Text("خريطة") }, colors = chipColors)
                        FilterChip(selected = satellite, onClick = { satellite = true; holder.setSatellite(true) },
                            label = { Text("قمر صناعي") }, colors = chipColors)
                        FilterChip(selected = false, onClick = { holder.loadMosques(force = true) },
                            label = { Text("المساجد هنا", maxLines = 1) }, colors = chipColors)
                    }
                    status?.let {
                        Text(
                            it,
                            color = Color.White,
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .background(Color(0xCC123F33), RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }

                // ---------- زر موقعي ----------
                SmallFloatingActionButton(
                    onClick = {
                        if (!Perms.fine(ctx)) {
                            status = "امنح إذن الموقع أولًا"
                        } else {
                            LocationServices.getFusedLocationProviderClient(ctx)
                                .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, CancellationTokenSource().token)
                                .addOnSuccessListener { loc ->
                                    if (loc != null) holder.moveTo(GeoPoint(loc.latitude, loc.longitude), 18.0)
                                }
                        }
                    },
                    containerColor = Color.White,
                    contentColor = Green,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(12.dp),
                ) { Icon(Icons.Filled.LocationOn, "موقعي") }

                // ---------- اللوحة السفلية ----------
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                    color = CardBg,
                    shadowElevation = 8.dp,
                ) {
                    Column(
                        Modifier
                            .navigationBarsPadding()
                            .padding(16.dp)
                    ) {
                        val p = selPoint
                        Text(
                            when {
                                p == null -> "اضغط على مسجد في الخريطة، أو على مكان المسجد مباشرة"
                                selName != null -> selName!!
                                else -> "نقطة محددة على الخريطة"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        if (p != null) {
                            Text(
                                "%.5f، %.5f — الدائرة تبيّن نطاق الصمت (%d م)".format(java.util.Locale.US, p.latitude, p.longitude, radius),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.Gray,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { p?.let { onPick(selName, it.latitude, it.longitude) } },
                                enabled = p != null,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f),
                            ) { Text("اختيار هذا المسجد") }
                            OutlinedButton(onClick = onDismiss, shape = RoundedCornerShape(12.dp)) { Text("إلغاء") }
                        }
                    }
                }
            }
        }
    }
}

/** يمسك الخريطة وطبقاتها خارج إعادة الرسم في Compose */
private class MapHolder(ctx: Context, start: Pair<Double, Double>?, private val radius: Int) {
    var onTap: (GeoPoint) -> Unit = {}
    var onMosqueTap: (FoundMosque) -> Unit = {}
    var onStatus: (String?) -> Unit = {}
    var scope: CoroutineScope? = null

    private val appCtx = ctx.applicationContext
    private val mosqueOverlays = mutableListOf<Overlay>()
    private var circle: Polygon? = null
    private var selMarker: Marker? = null
    private var loadJob: Job? = null
    private var lastLoadCenter: GeoPoint? = null
    private var lastLoadZoom = 0.0

    val map: MapView

    init {
        Configuration.getInstance().apply {
            userAgentValue = UA
            osmdroidBasePath = File(appCtx.cacheDir, "osmdroid")
            osmdroidTileCache = File(appCtx.cacheDir, "osmdroid/tiles")
        }
        map = MapView(ctx).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 3.0
            maxZoomLevel = 20.0
            isTilesScaledToDpi = true
            val c = start?.let { GeoPoint(it.first, it.second) }
                ?: Store.lastLat(appCtx)?.let { lat -> Store.lastLng(appCtx)?.let { GeoPoint(lat, it) } }
                ?: GeoPoint(24.7136, 46.6753) // الرياض
            controller.setZoom(if (start != null) 18.0 else 16.0)
            controller.setCenter(c)
        }

        // الضغط على الخريطة يضع النقطة (يأتي أولًا حتى تأخذ العلامات الضغطة قبله)
        map.overlays.add(MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean { onTap(p); return true }
            override fun longPressHelper(p: GeoPoint): Boolean { onTap(p); return true }
        }))

        if (Perms.fine(appCtx)) {
            runCatching {
                val me = MyLocationNewOverlay(GpsMyLocationProvider(appCtx), map)
                me.enableMyLocation()
                map.overlays.add(me)
            }
        }

        map.addMapListener(DelayedMapListener(object : MapListener {
            override fun onScroll(event: ScrollEvent?): Boolean { loadMosques(false); return false }
            override fun onZoom(event: ZoomEvent?): Boolean { loadMosques(false); return false }
        }, 900))

        map.addOnFirstLayoutListener { _, _, _, _, _ -> loadMosques(true) }
    }

    fun moveTo(p: GeoPoint, zoom: Double) {
        map.controller.setZoom(zoom)
        map.controller.animateTo(p)
    }

    fun setSatellite(on: Boolean) {
        map.setTileSource(if (on) EsriSatellite else TileSourceFactory.MAPNIK)
        map.invalidate()
    }

    fun showSelection(p: GeoPoint) {
        circle?.let { map.overlays.remove(it) }
        selMarker?.let { map.overlays.remove(it) }
        val c = Polygon(map).apply {
            points = Polygon.pointsAsCircle(p, radius.toDouble())
            fillPaint.color = 0x441B5E4B
            outlinePaint.color = 0xFF1B5E4B.toInt()
            outlinePaint.strokeWidth = 4f
            setOnClickListener { _, _, _ -> false }
        }
        val mk = Marker(map).apply {
            position = p
            icon = ContextCompat.getDrawable(appCtx, R.drawable.ic_pin_selected)
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            infoWindow = null
            setOnMarkerClickListener { _, _ -> true }
        }
        circle = c
        selMarker = mk
        // الدائرة تحت علامات المساجد، والعلامة المختارة فوق الجميع
        map.overlays.add(1.coerceAtMost(map.overlays.size), c)
        map.overlays.add(mk)
        map.invalidate()
    }

    fun loadMosques(force: Boolean) {
        val zoom = map.zoomLevelDouble
        if (zoom < 14.5) {
            if (force) onStatus("قرّب الخريطة أكثر لإظهار المساجد")
            return
        }
        val center = GeoPoint(map.mapCenter.latitude, map.mapCenter.longitude)
        val last = lastLoadCenter
        if (!force && last != null && last.distanceToAsDouble(center) < 250 && zoom <= lastLoadZoom + 0.5) return
        val bb = map.boundingBox
        if (bb.latNorth == bb.latSouth) return
        lastLoadCenter = center
        lastLoadZoom = zoom
        loadJob?.cancel()
        onStatus("جارٍ جلب المساجد…")
        loadJob = scope?.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) { fetchMosques(bb.latSouth, bb.lonWest, bb.latNorth, bb.lonEast) }
            }
            result.onSuccess { list ->
                showMosques(list)
                onStatus(if (list.isEmpty()) "لا توجد مساجد مسجلة هنا، اضغط على مكان المسجد مباشرة" else null)
            }.onFailure { onStatus("تعذّر جلب المساجد — تأكد من الإنترنت") }
        }
    }

    fun search(q: String) {
        val bb = map.boundingBox
        onStatus("جارٍ البحث…")
        scope?.launch {
            runCatching {
                withContext(Dispatchers.IO) { searchPlaces(q, bb.lonWest, bb.latNorth, bb.lonEast, bb.latSouth) }
            }.onSuccess { list ->
                if (list.isEmpty()) {
                    onStatus("لا نتائج لـ«$q»")
                } else {
                    showMosques(list)
                    onStatus(null)
                    val f = list.first()
                    lastLoadCenter = GeoPoint(f.lat, f.lng)
                    lastLoadZoom = 18.0
                    moveTo(GeoPoint(f.lat, f.lng), 18.0)
                }
            }.onFailure { onStatus("تعذّر البحث — تأكد من الإنترنت") }
        }
    }

    private fun showMosques(list: List<FoundMosque>) {
        map.overlays.removeAll(mosqueOverlays)
        mosqueOverlays.clear()
        val pin = ContextCompat.getDrawable(appCtx, R.drawable.ic_pin_mosque)
        list.forEach { m ->
            val mk = Marker(map).apply {
                position = GeoPoint(m.lat, m.lng)
                title = m.name
                icon = pin
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                infoWindow = null
                setOnMarkerClickListener { _, _ -> onMosqueTap(m); true }
            }
            mosqueOverlays.add(mk)
        }
        // نضيفها قبل العلامة المختارة حتى تبقى تلك فوقها
        val idx = selMarker?.let { map.overlays.indexOf(it) }?.takeIf { it >= 0 } ?: map.overlays.size
        map.overlays.addAll(idx, mosqueOverlays)
        map.invalidate()
    }
}
