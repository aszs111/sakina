package com.aszs111.sakina

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import io.github.cosinekitty.astronomy.Aberration
import io.github.cosinekitty.astronomy.Body
import io.github.cosinekitty.astronomy.EclipseKind
import io.github.cosinekitty.astronomy.EquatorEpoch
import io.github.cosinekitty.astronomy.Observer
import io.github.cosinekitty.astronomy.Refraction
import io.github.cosinekitty.astronomy.Time
import io.github.cosinekitty.astronomy.equator
import io.github.cosinekitty.astronomy.horizon
import io.github.cosinekitty.astronomy.nextGlobalSolarEclipse
import io.github.cosinekitty.astronomy.nextLocalSolarEclipse
import io.github.cosinekitty.astronomy.nextLunarEclipse
import io.github.cosinekitty.astronomy.nextTransit
import io.github.cosinekitty.astronomy.searchGlobalSolarEclipse
import io.github.cosinekitty.astronomy.searchLocalSolarEclipse
import io.github.cosinekitty.astronomy.searchLunarEclipse
import io.github.cosinekitty.astronomy.searchTransit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import java.util.Date
import kotlin.math.abs
import kotlin.math.roundToInt

/** حدث كسوف أو خسوف أو عبور. الأوقات بالملي ثانية (UTC) */
data class Ecl(
    val type: String,          // solar / lunar / transit
    val kind: String,          // total / annular / partial / penumbral / mercury / venus
    val peak: Long,
    val begin: Long? = null,
    val end: Long? = null,
    val tb: Long? = null,      // بداية الكلية أو الحلقة
    val te: Long? = null,
    val mag: Double = 0.0,     // نسبة ما يُحجب
    val lkind: String? = null, // نوع الكسوف كما يُرى في المدينة
    val visFrom: Long? = null, // أول لحظة يُرى فيها من المدينة
    val visTo: Long? = null,
) {
    val visible get() = visFrom != null
    /** إن رُئي الكسوف في المدينة بغير نوعه العالمي سُمّي بما يُرى منه */
    val localKind get() = if (type == "solar" && visible && lkind != null) lkind else kind
    val name get() = Eclipses.NAMES["$type:$localKind"] ?: ""
}

/**
 * مواعيد الكسوف والخسوف وعبور عطارد والزهرة، محسوبة بمحرك Astronomy Engine (رخصة MIT)
 * لأي سنة، مع الرؤية من المدينة المختارة وأوقاتها.
 */
object Eclipses {
    const val TO_YEAR = 2126
    private const val CH = "eclipse"

    val NAMES = mapOf(
        "solar:total" to "كسوف كلي للشمس", "solar:annular" to "كسوف حلقي للشمس", "solar:partial" to "كسوف جزئي للشمس",
        "lunar:total" to "خسوف كلي للقمر", "lunar:partial" to "خسوف جزئي للقمر", "lunar:penumbral" to "خسوف شبه الظل للقمر",
        "transit:mercury" to "عبور عطارد أمام الشمس", "transit:venus" to "عبور الزهرة أمام الشمس",
    )

    private fun kindOf(k: EclipseKind) = when (k) {
        EclipseKind.Total -> "total"; EclipseKind.Annular -> "annular"
        EclipseKind.Penumbral -> "penumbral"; else -> "partial"
    }

    private fun t(ms: Long) = Time.fromMillisecondsSince1970(ms)

    private fun alt(body: Body, ms: Long, obs: Observer): Double {
        val time = t(ms)
        val eq = equator(body, time, obs, EquatorEpoch.OfDate, Aberration.Corrected)
        return horizon(time, obs, eq.ra, eq.dec, Refraction.Normal).altitude
    }

    /** أول وآخر لحظة يكون فيها الجرم فوق الأفق بين البداية والنهاية */
    private fun window(body: Body, b: Long, e: Long, obs: Observer): Pair<Long, Long>? {
        var first: Long? = null
        var last: Long? = null
        var tt = b
        while (true) {
            val x = minOf(tt, e)
            if (alt(body, x, obs) > 0) { if (first == null) first = x; last = x }
            if (x == e) break
            tt += 5 * 60_000L
        }
        return if (first == null) null else first to last!!
    }

    fun compute(lat: Double, lng: Double, fromMs: Long, toYear: Int): List<Ecl> {
        val obs = Observer(lat, lng, 0.0)
        val start = t(fromMs)
        val out = mutableListOf<Ecl>()
        fun year(ms: Long) = Calendar.getInstance().apply { timeInMillis = ms }.get(Calendar.YEAR)

        // الخسوف
        var le = searchLunarEclipse(start)
        while (year(le.peak.toMillisecondsSince1970()) < toYear) {
            val p = le.peak.toMillisecondsSince1970()
            val kind = kindOf(le.kind)
            val half = ((if (kind == "penumbral") le.sdPenum else le.sdPartial) * 60_000).toLong()
            val tot = (le.sdTotal * 60_000).toLong()
            val w = window(Body.Moon, p - half, p + half, obs)
            out += Ecl("lunar", kind, p, p - half, p + half,
                if (tot > 0) p - tot else null, if (tot > 0) p + tot else null, le.obscuration,
                visFrom = w?.first, visTo = w?.second)
            le = nextLunarEclipse(le.peak)
        }

        // الكسوف: العالمي، ثم المحلي لمعرفة الرؤية وأوقاتها
        val local = mutableListOf<io.github.cosinekitty.astronomy.LocalSolarEclipseInfo>()
        var ls = searchLocalSolarEclipse(start, obs)
        while (year(ls.peak.time.toMillisecondsSince1970()) < toYear) {
            local += ls
            ls = nextLocalSolarEclipse(ls.peak.time, obs)
        }
        var se = searchGlobalSolarEclipse(start)
        while (year(se.peak.toMillisecondsSince1970()) < toYear) {
            val p = se.peak.toMillisecondsSince1970()
            val l = local.firstOrNull { abs(it.peak.time.toMillisecondsSince1970() - p) < 86_400_000L }
            out += if (l == null) Ecl("solar", kindOf(se.kind), p) else {
                val b = l.partialBegin.time.toMillisecondsSince1970()
                val e = l.partialEnd.time.toMillisecondsSince1970()
                val seen = l.partialBegin.altitude > 0 || l.peak.altitude > 0 || l.partialEnd.altitude > 0
                val w = if (seen) window(Body.Sun, b, e, obs) else null
                Ecl("solar", kindOf(se.kind), l.peak.time.toMillisecondsSince1970(), b, e,
                    l.totalBegin?.time?.toMillisecondsSince1970(), l.totalEnd?.time?.toMillisecondsSince1970(),
                    l.obscuration, kindOf(l.kind), w?.first, w?.second)
            }
            se = nextGlobalSolarEclipse(se.peak)
        }

        // عبور عطارد والزهرة
        listOf(Body.Mercury to "mercury", Body.Venus to "venus").forEach { (body, k) ->
            var tr = searchTransit(body, start)
            while (year(tr.peak.toMillisecondsSince1970()) < toYear) {
                val b = tr.start.toMillisecondsSince1970()
                val e = tr.finish.toMillisecondsSince1970()
                val w = window(Body.Sun, b, e, obs)
                out += Ecl("transit", k, tr.peak.toMillisecondsSince1970(), b, e, visFrom = w?.first, visTo = w?.second)
                tr = nextTransit(body, tr.peak)
            }
        }
        return out.sortedBy { it.peak }
    }

    // ---------- التخزين ----------
    private fun key(c: Context): String? {
        val lat = Store.cityLat(c) ?: return null
        val lng = Store.cityLng(c) ?: return null
        return "%.3f,%.3f".format(java.util.Locale.US, lat, lng)
    }

    @Volatile private var mem: Pair<String, List<Ecl>>? = null

    private fun toJson(e: Ecl) = JSONObject().apply {
        put("t", e.type); put("k", e.kind); put("p", e.peak); put("m", e.mag)
        e.begin?.let { put("b", it) }; e.end?.let { put("e", it) }
        e.tb?.let { put("tb", it) }; e.te?.let { put("te", it) }
        e.lkind?.let { put("lk", it) }; e.visFrom?.let { put("vf", it) }; e.visTo?.let { put("vt", it) }
    }

    private fun fromJson(o: JSONObject): Ecl {
        fun l(n: String) = if (o.has(n)) o.getLong(n) else null
        return Ecl(o.getString("t"), o.getString("k"), o.getLong("p"), l("b"), l("e"), l("tb"), l("te"),
            o.optDouble("m", 0.0), if (o.has("lk")) o.getString("lk") else null, l("vf"), l("vt"))
    }

    /** القائمة الكاملة لمدينة المستخدم (تُحسب مرة وتُحفظ). تُستدعى خارج الخيط الرئيسي */
    fun list(c: Context): List<Ecl> {
        val k = key(c) ?: return emptyList()
        mem?.let { if (it.first == k) return it.second }
        val f = File(c.filesDir, "eclipses.json")
        runCatching {
            val o = JSONObject(f.readText())
            if (o.getString("key") == k && o.getInt("v") == 1) {
                val arr = o.getJSONArray("list")
                val l = (0 until arr.length()).map { fromJson(arr.getJSONObject(it)) }
                mem = k to l
                return l
            }
        }
        val l = compute(Store.cityLat(c)!!, Store.cityLng(c)!!, System.currentTimeMillis() - 3 * 86_400_000L, TO_YEAR)
        runCatching {
            val arr = JSONArray(); l.forEach { arr.put(toJson(it)) }
            f.writeText(JSONObject().put("key", k).put("v", 1).put("list", arr).toString())
        }
        mem = k to l
        return l
    }

    fun cached(c: Context): List<Ecl>? = key(c)?.let { k -> mem?.takeIf { it.first == k }?.second }

    // ---------- التذكير ----------
    /** الحدث المرئي القادم (دون شبه الظل)، يُحسب لسنتين فقط ويُحفظ، ليصلح للاستدعاء السريع */
    fun nextVisible(c: Context): Ecl? {
        val k = key(c) ?: return null
        val sp = c.getSharedPreferences("sakina", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val saved = sp.getString("eclNext", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
        if (saved != null && saved.optString("key") == k && saved.optLong("until") > now) {
            return if (saved.has("e")) fromJson(saved.getJSONObject("e")) else null
        }
        val y = Calendar.getInstance().get(Calendar.YEAR)
        val n = (cached(c) ?: compute(Store.cityLat(c)!!, Store.cityLng(c)!!, now - 86_400_000L, y + 3))
            .firstOrNull { it.visible && it.kind != "penumbral" && it.visTo!! > now }
        val o = JSONObject().put("key", k).put("until", n?.visTo ?: (now + 30 * 86_400_000L))
        n?.let { o.put("e", toJson(it)) }
        sp.edit().putString("eclNext", o.toString()).apply()
        return n
    }

    fun createChannel(c: Context) {
        c.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CH, "الكسوف والخسوف", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "تذكير قبل يوم وعند بداية الكسوف أو الخسوف الذي يُرى في مدينتك"
            }
        )
    }

    fun notify(c: Context, e: Ecl, dayBefore: Boolean) {
        if (!Perms.notifications(c)) return
        val city = Store.cityName(c) ?: ""
        val from = Prayer.formatTime(c, Date(e.visFrom!!))
        val to = Prayer.formatTime(c, Date(e.visTo!!))
        val title = if (dayBefore) "غدًا: ${e.name}" else "بدأ الآن: ${e.name}"
        val text = (if (dayBefore) "يُرى في $city من $from إلى $to." else "يُرى في $city حتى $to.") +
            if (e.type == "solar") " لا تنظر إلى الشمس بعينك المجردة." else ""
        val pi = PendingIntent.getActivity(
            c, 41, Intent(c, MainActivity::class.java).putExtra("open", "eclipses").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(c, CH)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(0xFF1B5E4B.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { c.getSystemService(NotificationManager::class.java).notify(if (dayBefore) 42 else 43, n) }
    }
}

// ---------------- الأيقونات (مرسومة خاصة بسكينة) ----------------
private val SkyIn = Color(0xFF1C2C4A)
private val SkyOut = Color(0xFF0A1222)

@Composable
fun EclIcon(type: String, kind: String, size: Dp = 52.dp) {
    Canvas(Modifier.size(size)) { drawEcl(type, kind) }
}

private fun DrawScope.drawEcl(type: String, kind: String) {
    val s = this.size.minDimension / 52f
    val c = Offset(26f * s, 26f * s)
    fun p(x: Float, y: Float) = Offset(x * s, y * s)
    // السماء والنجوم
    drawCircle(Brush.radialGradient(listOf(SkyIn, SkyOut), center = p(26f, 21f), radius = 34f * s), 26f * s, c)
    listOf(Triple(12f, 14f, .7f), Triple(40f, 10f, .6f), Triple(41f, 40f, .7f), Triple(9f, 36f, .5f)).forEach { (x, y, r) ->
        drawCircle(Color.White.copy(alpha = .6f), r * s, p(x, y))
    }
    val sun = Brush.radialGradient(
        0f to Color(0xFFFFE7A3), .6f to Color(0xFFF7A531), 1f to Color(0xFFE06A12),
        center = p(24f, 22f), radius = 16f * s,
    )
    fun moon(a: Color, b: Color) = Brush.radialGradient(listOf(a, b), center = p(22f, 21f), radius = 17f * s)
    fun craters() {
        val k = Color.Black.copy(alpha = .12f)
        drawCircle(k, 3f * s, p(20f, 20f)); drawCircle(k, 4f * s, p(29f, 27f))
        drawCircle(k, 2f * s, p(21f, 31f)); drawCircle(k, 1.6f * s, p(31f, 18f))
    }
    val disc = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, 13f * s)) }
    when ("$type:$kind") {
        "solar:total" -> {
            drawCircle(Brush.radialGradient(
                0f to Color.Transparent, .5f to Color(0xFFFFF6DA), .66f to Color(0xD9F6E3A8), 1f to Color.Transparent,
                center = c, radius = 21f * s), 21f * s, c)
            drawCircle(Color(0xFF05070C), 11.5f * s, c)
        }
        "solar:annular" -> {
            drawCircle(Brush.radialGradient(
                .6f to Color(0x8CF7A531), 1f to Color.Transparent, center = c, radius = 20f * s), 20f * s, c)
            drawCircle(sun, 13f * s, c)
            drawCircle(Color(0xFF05070C), 11f * s, c)
        }
        "solar:partial" -> {
            drawCircle(sun, 13f * s, c)
            clipPath(disc) { drawCircle(Color(0xFF0B1424), 12.5f * s, p(33f, 22f)) }
        }
        "lunar:total" -> {
            drawCircle(Color(0x40B4552A), 14.5f * s, c)
            drawCircle(moon(Color(0xFFE0904E), Color(0xFF6E2A12)), 13f * s, c)
            craters()
        }
        "lunar:partial" -> {
            drawCircle(moon(Color(0xFFF4F1E8), Color(0xFFA9A69C)), 13f * s, c)
            craters()
            clipPath(disc) {
                drawCircle(Brush.radialGradient(
                    .85f to Color(0xED2A120C), 1f to Color(0x995B2716), center = p(15f, 26f), radius = 15f * s), 15f * s, p(15f, 26f))
            }
        }
        "lunar:penumbral" -> {
            drawCircle(moon(Color(0xFFF4F1E8), Color(0xFFA9A69C)), 13f * s, c)
            craters()
            drawCircle(Brush.horizontalGradient(
                0f to SkyOut.copy(alpha = .7f), .75f to Color.Transparent, startX = 13f * s, endX = 39f * s), 13f * s, c)
        }
        else -> {
            drawCircle(sun, 14f * s, c)
            drawCircle(Color(0xFF111111), (if (kind == "venus") 2.6f else 1.5f) * s, p(21f, 29f))
        }
    }
}

// ---------------- الشاشة ----------------
private fun daysText(t: Long): String {
    val d = ((t - System.currentTimeMillis()) / 86_400_000.0).roundToInt()
    fun ar(n: Int) = String.format(java.util.Locale("ar"), "%d", n)
    return when {
        d <= 0 -> if (t > System.currentTimeMillis()) "اليوم" else ""
        d == 1 -> "غدًا"; d == 2 -> "بعد يومين"
        d <= 10 -> "بعد ${ar(d)} أيام"; d < 365 -> "بعد ${ar(d)} يومًا"
        else -> ""
    }
}

/** سطر الحدث القادم في الشاشة الرئيسية */
fun eclNextLine(c: Context, e: Ecl?): String {
    if (e == null) return ""
    val city = Store.cityName(c) ?: ""
    val w = daysText(e.visFrom!!).ifEmpty {
        "في " + java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale("ar")).apply { timeZone = Prayer.tz(c) }.format(Date(e.peak))
    }
    return "القادم في $city: ${e.name} $w"
}

@Composable
fun EclipseScreen() {
    val ctx = LocalContext.current
    var all by rememberSaveable { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf(-1L) }
    var list by remember { mutableStateOf(Eclipses.cached(ctx)) }
    LaunchedEffect(Unit) {
        if (list == null) list = withContext(Dispatchers.Default) { runCatching { Eclipses.list(ctx) }.getOrDefault(emptyList()) }
    }
    val city = Store.cityName(ctx) ?: ""
    val zone = Prayer.tz(ctx)
    val dateF = remember { java.text.SimpleDateFormat("EEEE d MMMM yyyy", java.util.Locale("ar")).apply { timeZone = zone } }
    val yearF = remember { java.text.SimpleDateFormat("yyyy", java.util.Locale("ar")).apply { timeZone = zone } }
    fun tm(ms: Long) = Prayer.formatTime(ctx, Date(ms))

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !all, onClick = { all = false; open = -1 }, label = { Text("ما يُرى في $city") })
            FilterChip(selected = all, onClick = { all = true; open = -1 }, label = { Text("كل الأحداث في العالم") })
        }
        val l = list
        if (l == null) {
            Column(Modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Spacer(Modifier.height(10.dp))
                Text("جارٍ حساب المواعيد…", color = Color.Gray)
            }
            return
        }
        val now = System.currentTimeMillis()
        val shown = l.filter { (it.end ?: it.peak) > now - 86_400_000L && (all || it.visible) }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            var lastYear = ""
            shown.forEach { e ->
                val y = yearF.format(Date(e.peak))
                if (y != lastYear) {
                    lastYear = y
                    item(key = "y$y") {
                        Text(y, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Gold,
                            modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 2.dp))
                    }
                }
                item(key = "${e.type}${e.kind}${e.peak}") {
                    val expanded = open == e.peak
                    val upcoming = (e.end ?: e.peak) > now
                    SCard(Modifier.clickable { open = if (expanded) -1 else e.peak }) {
                        Row(verticalAlignment = Alignment.Top) {
                            EclIcon(e.type, e.localKind)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(e.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                                    color = if (upcoming) GreenDark else Color.Gray)
                                Text(dateF.format(Date(e.peak)) + " — " + Prayer.hijriOf(ctx, Date(e.peak)),
                                    style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                                if (e.visible) Text("يُرى في $city: ${tm(e.visFrom!!)} – ${tm(e.visTo!!)}",
                                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = Green)
                                else Text("لا يُرى في $city", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                            }
                            if (upcoming) Text(daysText(e.begin ?: e.peak), style = MaterialTheme.typography.bodySmall, color = Gold)
                        }
                        if (expanded) EclDetails(e, city, ::tm)
                    }
                }
            }
            item {
                Text(
                    "المواعيد محسوبة فلكيًّا لمدينتك حتى سنة ٢١٢٥. اضغط على أي حدث لترى أوقاته.",
                    style = MaterialTheme.typography.bodySmall, color = Color.Gray,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun EclDetails(e: Ecl, city: String, tm: (Long) -> String) {
    val annular = e.type == "solar" && e.lkind == "annular"
    val rows = mutableListOf<Pair<String, String>>()
    if (e.begin != null && e.end != null) {
        rows += "البداية" to tm(e.begin)
        e.tb?.let { rows += (if (annular) "بداية الحلقة" else "بداية الكلية") to tm(it) }
        rows += "الذروة" to tm(e.peak)
        e.te?.let { rows += (if (annular) "نهاية الحلقة" else "نهاية الكلية") to tm(it) }
        rows += "النهاية" to tm(e.end)
    } else rows += "الذروة (عالميًّا)" to tm(e.peak)
    if (e.mag > 0 && e.visible) rows += (if (e.type == "solar") "ما يُحجب من الشمس" else "ما يغطيه الظل") to
        String.format(java.util.Locale("ar"), "%d٪", (e.mag * 100).roundToInt())
    if (e.type == "solar" && e.visible && e.lkind != null && e.lkind != e.kind)
        rows += "في مناطق أخرى" to (Eclipses.NAMES["solar:${e.kind}"] ?: "").replace(" للشمس", "")
    var note = ""
    if (e.visible && e.begin != null && e.end != null) {
        if (e.type == "lunar") {
            if (e.visFrom!! > e.begin + 600_000) note += "يطلع القمر وهو مخسوف. "
            if (e.visTo!! < e.end - 600_000) note += "يغرب القمر قبل انتهاء الخسوف. "
        } else {
            if (e.visFrom!! > e.begin + 600_000) note += "تشرق الشمس والكسوف قائم. "
            if (e.visTo!! < e.end - 600_000) note += "تغرب الشمس قبل انتهاء الكسوف. "
        }
    }
    if (e.kind == "penumbral") note += "خسوف شبه الظل خفيف، يصعب تمييزه بالعين. "
    if (e.type == "solar") note += "لا تنظر إلى الشمس بعينك المجردة، واستعمل نظارة الكسوف المعتمدة."
    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Color(0xFFEFE9DC))
    rows.forEach { (a, b) ->
        Row(Modifier.fillMaxWidth()) {
            Text(a, color = Color.Gray, modifier = Modifier.weight(1f))
            Text(b, fontWeight = FontWeight.Bold)
        }
    }
    if (note.isNotBlank()) Text(note.trim(), style = MaterialTheme.typography.bodySmall, color = Color.Gray, modifier = Modifier.padding(top = 6.dp))
    Text("الأوقات بتوقيت $city.", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
}
