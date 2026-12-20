package com.aszs111.sakina

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** ألوان مسارات الصلوات في الشريط */
private val LANE_COLORS = mapOf(
    "fajr" to Color(0xFF7FA7F5),
    "sunrise" to Color(0xFFF2B65A),
    "dhuhr" to Color(0xFFF3E08A),
    "asr" to Color(0xFFE8964A),
    "maghrib" to Color(0xFFE5736C),
    "isha" to Color(0xFFA996E6),
)

private class DayRow(val date: Date, val rows: List<PrayerRow>, val minutes: List<Float>)

private class Extreme(val minMin: Float, val minDay: Int, val maxMin: Float, val maxDay: Int)

/** دقائق اليوم في توقيت المدينة */
private fun minutesOfDay(d: Date, cal: Calendar): Float {
    cal.time = d
    return cal.get(Calendar.HOUR_OF_DAY) * 60f + cal.get(Calendar.MINUTE) + cal.get(Calendar.SECOND) / 60f
}

private fun arNum(n: Int) = String.format(Locale("ar"), "%d", n)

@Composable
fun TrendsScreen() {
    val ctx = LocalContext.current
    if (!Prayer.hasCity(ctx)) {
        Box(Modifier.fillMaxSize().padding(24.dp)) {
            Text("اختر مدينتك من الإعدادات أولًا.", style = MaterialTheme.typography.titleLarge)
        }
        return
    }

    var range by rememberSaveable { mutableIntStateOf(30) }
    var sel by rememberSaveable { mutableIntStateOf(0) }

    val days = remember(range) {
        val cal = Calendar.getInstance(Prayer.tz(ctx))
        (0 until range).map { i ->
            val rows = Prayer.forDay(ctx, i)
            DayRow(rows[2].time, rows, rows.map { minutesOfDay(it.time, cal) })
        }
    }
    val extremes = remember(days) {
        (0 until 6).map { p ->
            var mn = Float.MAX_VALUE; var mnD = 0; var mx = -Float.MAX_VALUE; var mxD = 0
            days.forEachIndexed { d, row ->
                val v = row.minutes[p]
                if (v < mn) { mn = v; mnD = d }
                if (v > mx) { mx = v; mxD = d }
            }
            Extreme(mn, mnD, mx, mxD)
        }
    }
    if (sel >= days.size) sel = days.size - 1

    val tz = Prayer.tz(ctx)
    val dayFmt = remember(tz) { SimpleDateFormat("EEEE d MMMM", Locale("ar")).apply { timeZone = tz } }
    val shortFmt = remember(tz) { SimpleDateFormat("d MMMM", Locale("ar")).apply { timeZone = tz } }
    val today = days.first()
    val selected = days[sel]

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp)
    ) {
        // ---------- المدة ----------
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(7 to "أسبوع", 30 to "شهر", 91 to "ثلاثة أشهر").forEach { (n, label) ->
                FilterChip(selected = range == n, onClick = { range = n; sel = 0 }, label = { Text(label) })
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .height(470.dp)
                .padding(horizontal = 12.dp),
        ) {
            // ---------- الشريط (على اليمين) ----------
            Column(Modifier.width(118.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("اليوم", fontFamily = Markazi, fontSize = 16.sp, color = Color.Gray)
                Canvas(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .pointerInput(days.size) {
                            detectTapGestures { o ->
                                sel = ((o.y / size.height) * days.size).toInt().coerceIn(0, days.size - 1)
                            }
                        }
                        .pointerInput(days.size) {
                            detectVerticalDragGestures(
                                onDragStart = { o ->
                                    sel = ((o.y / size.height) * days.size).toInt().coerceIn(0, days.size - 1)
                                },
                            ) { change, _ ->
                                change.consume()
                                sel = ((change.position.y / size.height) * days.size).toInt().coerceIn(0, days.size - 1)
                            }
                        }
                ) {
                    val w = size.width
                    val h = size.height
                    drawRoundRect(GreenDark, size = Size(w, h), cornerRadius = CornerRadius(18f, 18f))
                    val n = days.size
                    val rowH = h / n
                    // خطوط الأسابيع
                    for (d in 0 until n) {
                        if (d % 7 == 0 && d > 0) {
                            drawLine(Color(0x33FFFFFF), Offset(4f, d * rowH), Offset(w - 4f, d * rowH), strokeWidth = 1f)
                        }
                    }
                    // مسار لكل صلاة: داخل حارته، أقصى اليمين = أبكر وقت، أقصى اليسار = أخّر وقت
                    val lanes = 6
                    val laneW = (w - 8f) / lanes
                    for (p in 0 until lanes) {
                        val ex = extremes[p]
                        val span = (ex.maxMin - ex.minMin).coerceAtLeast(1f)
                        val left = 4f + (lanes - 1 - p) * laneW   // الفجر على اليمين
                        val path = Path()
                        days.forEachIndexed { d, row ->
                            val f = (row.minutes[p] - ex.minMin) / span
                            val x = left + laneW * 0.15f + (1f - f) * laneW * 0.7f
                            val y = d * rowH + rowH / 2
                            if (d == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, LANE_COLORS[days[0].rows[p].key] ?: Color.White, style = Stroke(width = 3.5f))
                    }
                    // اليوم المختار
                    val y = sel * rowH + rowH / 2
                    drawRect(Color(0x33E8C97A), Offset(0f, sel * rowH), Size(w, rowH.coerceAtLeast(4f)))
                    drawLine(Gold, Offset(0f, y), Offset(w, y), strokeWidth = 3f)
                    drawCircle(Gold, 9f, Offset(w - 6f, y))
                }
                Text(shortFmt.format(days.last().date), fontFamily = Markazi, fontSize = 16.sp, color = Color.Gray)
            }

            Spacer(Modifier.width(12.dp))

            // ---------- التفاصيل (على اليسار) ----------
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(CardBg, RoundedCornerShape(18.dp))
                    .padding(14.dp)
            ) {
                Text(
                    if (sel == 0) "اليوم" else "بعد ${arNum(sel)} ${if (sel in 3..10) "أيام" else "يومًا"}",
                    color = Gold, fontFamily = Markazi, fontSize = 18.sp,
                )
                Text(dayFmt.format(selected.date), fontFamily = Markazi, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = GreenDark)
                Text(Prayer.hijriOf(ctx, selected.date), fontFamily = Markazi, fontSize = 17.sp, color = Color.Gray)
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Color(0xFFEFE9DC))
                selected.rows.forEachIndexed { p, r ->
                    val diff = (selected.minutes[p] - today.minutes[p]).roundToInt()
                    Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(LANE_COLORS[r.key] ?: Color.Gray, CircleShape))
                        Spacer(Modifier.width(6.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.name, fontFamily = Markazi, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                            Text(Prayer.formatTime(ctx, r.time), fontFamily = Markazi, fontSize = 19.sp, color = GreenDark)
                        }
                        Text(
                            when {
                                sel == 0 -> ""
                                diff == 0 -> "كما هو"
                                diff > 0 -> "يتأخر ${arNum(diff)} د"
                                else -> "يتقدم ${arNum(abs(diff))} د"
                            },
                            fontFamily = Markazi,
                            fontSize = 17.sp,
                            color = if (diff > 0) Color(0xFFB3501E) else if (diff < 0) Green else Color.Gray,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Text("مرّر إصبعك على الشريط لأعلى ولأسفل", fontFamily = Markazi, fontSize = 15.sp, color = Color.Gray)
            }
        }

        // ---------- أبكر وأخّر وقت ----------
        SCard(Modifier.padding(top = 10.dp)) {
            Text(
                "أبكر وأخّر وقت خلال ${listOf(7 to "الأسبوع", 30 to "الشهر", 91 to "الأشهر الثلاثة").first { it.first == range }.second}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(4.dp))
            today.rows.forEachIndexed { p, r ->
                val ex = extremes[p]
                val minRow = days[ex.minDay]
                val maxRow = days[ex.maxDay]
                val spread = (ex.maxMin - ex.minMin).roundToInt()
                Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(LANE_COLORS[r.key] ?: Color.Gray, CircleShape))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (r.key == "dhuhr") "الظهر" else r.name,
                        fontFamily = Markazi, fontSize = 21.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(64.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            "أبكر: ${Prayer.formatTime(ctx, minRow.rows[p].time)} (${shortFmt.format(minRow.date)})",
                            fontFamily = Markazi, fontSize = 18.sp, color = Green,
                        )
                        Text(
                            "أخّر: ${Prayer.formatTime(ctx, maxRow.rows[p].time)} (${shortFmt.format(maxRow.date)})",
                            fontFamily = Markazi, fontSize = 18.sp, color = Color(0xFFB3501E),
                        )
                    }
                    Text(
                        if (spread == 0) "ثابت" else "الفرق ${arNum(spread)} د",
                        fontFamily = Markazi, fontSize = 17.sp, color = Color.Gray,
                    )
                }
                if (p < 5) HorizontalDivider(color = Color(0xFFEFE9DC))
            }
            Text(
                "في الشريط: كل حارة لصلاة، وكلما مال الخط يمينًا كان الوقت أبكر، ويسارًا كان أخّر.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.Gray,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}
