package com.aszs111.sakina

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date
import java.util.TimeZone

// ======================= تبويب المواقيت =======================
@Composable
fun TimesTab(tick: Int, onRefresh: () -> Unit, goSettings: () -> Unit, onOpenTrends: () -> Unit, onCityMap: () -> Unit, onOpenEclipses: () -> Unit = {}) {
    val ctx = LocalContext.current
    val t = tick
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }

    if (!remember(t) { Prayer.hasCity(ctx) }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 10.dp)) {
            item {
                SCard {
                    Text("اختر مدينتك", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("تُحسب مواقيت الصلاة لأي مدينة في العالم.", style = MaterialTheme.typography.bodyLarge, color = Color.Gray)
                }
            }
            item { CityCard(tick = t, onChanged = onRefresh, onCityMap = onCityMap) }
        }
        return
    }

    val minute = now / 60_000
    val today = remember(t, minute) { Prayer.forDay(ctx, 0) }
    val next = remember(t, minute) { Prayer.next(ctx, Date(now)) }
    val alertSet = remember(t) { Store.alertPrayers(ctx) }
    val alertsOn = remember(t) { Store.alertsOn(ctx) }
    val city = remember(t) { Store.cityName(ctx) ?: "" }
    val hijri = remember(t, minute / 60) { Prayer.hijri(ctx) }
    val greg = remember(t, minute / 60) { Prayer.gregorian(ctx) }

    val notifOk = remember(t) { Perms.notifications(ctx) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onRefresh() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 10.dp, bottom = 24.dp)) {
        if (!notifOk && alertsOn) {
            item {
                SCard {
                    WarnRow("الإشعارات غير مسموحة، فلن تظهر تنبيهات الصلاة", "منح") {
                        if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else runCatching { ctx.startActivity(Perms.appSettingsIntent(ctx)) }
                    }
                }
            }
        }
        // ---------- بطاقة الصلاة القادمة ----------
        item {
            androidx.compose.material3.Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                shape = RoundedCornerShape(22.dp),
                colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Green),
            ) {
                Column(Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.LocationOn, null, tint = Color(0xFFE9DFC4))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            city,
                            color = Color(0xFFE9DFC4),
                            fontFamily = Markazi,
                            fontSize = 20.sp,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { goSettings() },
                        )
                    }
                    Text("$hijri\n$greg", color = Color(0xFFB9CFC4), fontFamily = Markazi, fontSize = 18.sp)
                    Spacer(Modifier.height(10.dp))
                    if (next != null) {
                        Text("الصلاة القادمة", color = Color(0xFFE9DFC4), fontFamily = Markazi, fontSize = 20.sp)
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(next.name, color = Color.White, fontFamily = Markazi, fontSize = 46.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(12.dp))
                            Text(Prayer.formatTime(ctx, next.time), color = Color.White, fontFamily = Markazi, fontSize = 26.sp,
                                modifier = Modifier.padding(bottom = 8.dp))
                        }
                        Text(
                            "بعد " + Prayer.remaining(next.time.time - now),
                            color = Color(0xFFE8C97A),
                            fontFamily = Markazi,
                            fontSize = 34.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }

        // ---------- القبلة وتغيّر المواقيت ----------
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { ctx.startActivity(Intent(ctx, QiblaActivity::class.java)) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_qibla), null, tint = Green,
                        modifier = Modifier.width(24.dp).height(24.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("القبلة", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onOpenTrends,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.DateRange, null, tint = Green)
                    Spacer(Modifier.width(6.dp))
                    Text("تغيّر المواقيت", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
        }

        // ---------- الكسوف والخسوف ----------
        item {
            var line by remember { mutableStateOf("") }
            LaunchedEffect(t) {
                line = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    runCatching { eclNextLine(ctx, Eclipses.nextVisible(ctx)) }.getOrDefault("")
                }
            }
            OutlinedButton(
                onClick = onOpenEclipses,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            ) {
                EclIcon("lunar", "total", 36.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("الكسوف والخسوف", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                }
            }
        }

        // ---------- ورد القرآن ----------
        item {
            SCard(Modifier.clickable { WirdReminder.open(ctx) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("ورد القرآن", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            "تنبيه الورد: " + WirdReminder.describe(ctx),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.Gray,
                        )
                    }
                    Button(onClick = { WirdReminder.open(ctx) }, shape = RoundedCornerShape(12.dp)) { Text("أكمل وردك") }
                }
            }
        }

        // ---------- سبحة ----------
        item {
            SCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("سُبحة", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { Subha.open(ctx, salah = true) }, shape = RoundedCornerShape(12.dp)) { Text("أذكار الصلاة") }
                    Spacer(Modifier.width(6.dp))
                    OutlinedButton(onClick = { Subha.open(ctx) }, shape = RoundedCornerShape(12.dp)) { Text("السبحة") }
                }
            }
        }

        // ---------- مواقيت اليوم ----------
        item {
            SCard {
                Text("مواقيت اليوم", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                today.forEachIndexed { i, r ->
                    val isNext = next != null && r.key == next.key && r.time == next.time
                    val passed = r.time.time < now && !isNext
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(if (isNext) Color(0xFFD6E8DF) else Color.Transparent, RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            r.name,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = if (isNext) FontWeight.Bold else FontWeight.Normal,
                            color = if (passed) Color.Gray else GreenDark,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            Prayer.formatTime(ctx, r.time),
                            style = MaterialTheme.typography.titleLarge,
                            color = if (passed) Color.Gray else GreenDark,
                        )
                        val on = alertsOn && r.key in alertSet
                        IconButton(onClick = {
                            val set = Store.alertPrayers(ctx).toMutableSet()
                            if (r.key in set) set.remove(r.key) else set.add(r.key)
                            Store.setAlertPrayers(ctx, set)
                            if (!Store.alertsOn(ctx)) Store.setAlertsOn(ctx, true)
                            AlertScheduler.refreshAll(ctx)
                            onRefresh()
                        }) {
                            Icon(
                                Icons.Filled.Notifications,
                                contentDescription = if (on) "إيقاف تنبيه ${r.name}" else "تشغيل تنبيه ${r.name}",
                                tint = if (on) Gold else Color(0xFFCCCCCC),
                            )
                        }
                    }
                    if (i < today.lastIndex) HorizontalDivider(color = Color(0xFFEFE9DC))
                }
                val extras = remember(t, minute / 60) { if (Store.showExtras(ctx)) Prayer.extras(ctx) else emptyList() }
                if (extras.isNotEmpty()) {
                    HorizontalDivider(Modifier.padding(vertical = 6.dp), color = Color(0xFFDDD5C3))
                    extras.forEach { r ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 1.dp)) {
                            Text(r.name, style = MaterialTheme.typography.titleMedium, color = Color(0xFF6B7A72), modifier = Modifier.weight(1f))
                            Text(Prayer.formatTime(ctx, r.time), style = MaterialTheme.typography.titleMedium, color = Color(0xFF6B7A72))
                            Spacer(Modifier.width(48.dp))
                        }
                    }
                }
                Text(
                    methodShort(ctx) + if (Store.hanafi(ctx)) " — العصر حنفي" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.Gray,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }

        item {
            Text(
                "اضغط الجرس بجانب الصلاة لتشغيل تنبيهها أو إيقافه. ولإضافة الودجت: اضغط مطولًا على الشاشة الرئيسية ← الودجت ← «سكينة».",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.Gray,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
        }
    }
}

// ======================= تبويب الإعدادات =======================
@Composable
fun SettingsTab(tick: Int, onRefresh: () -> Unit, onOpenMosques: () -> Unit, onCityMap: () -> Unit, onShowTips: () -> Unit) {
    val ctx = LocalContext.current
    val count = remember(tick) { Store.mosques(ctx).size }
    val on = remember(tick) { Store.isEnabled(ctx) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 10.dp, bottom = 24.dp)) {
        item { CityCard(tick = tick, onChanged = onRefresh, onCityMap = onCityMap) }
        item {
            SCard(Modifier.clickable { onOpenMosques() }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.LocationOn, null, tint = Green)
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("صمت المسجد", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            (if (on) "يعمل" else "متوقف") + " — " + if (count == 0) "لا مساجد بعد" else "${count.ar()} مسجد",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.Gray,
                        )
                    }
                    Text("‹", fontSize = 30.sp, color = Gold)
                }
            }
        }
        item { MethodCard(tick = tick, onChanged = onRefresh) }
        item { FajrCompareCard(tick = tick) }
        item { AdjustCard(tick = tick, onChanged = onRefresh) }
        item { ExtrasCard(tick = tick, onChanged = onRefresh) }
        item { HighLatCard(tick = tick, onChanged = onRefresh) }
        item { WirdCard(tick = tick, onChanged = onRefresh) }
        item { AdhkarCard(tick = tick, onChanged = onRefresh) }
        item { EclipseAlertCard(tick = tick, onChanged = onRefresh) }
        item {
            SCard(Modifier.clickable { onShowTips() }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("💡", fontSize = 26.sp)
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("عرض التلميحات", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("شرح سريع لصمت المسجد والودجت والتنبيهات، مع أزرار لتجربتها",
                            style = MaterialTheme.typography.bodyMedium, color = Color.Gray)
                    }
                }
            }
        }
        item { AlertsCard(tick = tick, onChanged = onRefresh) }
    }
}

@SuppressLint("MissingPermission")
@Composable
fun CityCard(tick: Int, onChanged: () -> Unit, onCityMap: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val t = tick
    val city = remember(t) { Store.cityName(ctx) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<CityResult>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }

    var auto by remember(t) { mutableStateOf(Store.autoCity(ctx)) }

    fun apply(r: CityResult, tzKnown: String?, manual: Boolean = true) {
        busy = true
        msg = "جارٍ ضبط المدينة…"
        scope.launch {
            val tz = tzKnown ?: withContext(Dispatchers.IO) { CityApi.timezone(r.lat, r.lng) }
            Store.setCity(ctx, r.name, r.lat, r.lng, tz ?: TimeZone.getDefault().id)
            Store.setMethodAuto(ctx, methodForCountry(r.country))
            Store.setCityCountry(ctx, r.country)
            if (manual && Store.autoCity(ctx)) {
                // اختيار مدينة بعينها يوقف التحديث التلقائي حتى لا يُستبدل بالموقع
                Store.setAutoCity(ctx, false)
                AutoCity.schedule(ctx)
            }
            AlertScheduler.refreshAll(ctx)
            busy = false
            results = emptyList()
            query = ""
            msg = if (tz == null) "تم. لم أتمكن من معرفة المنطقة الزمنية فاستخدمت منطقة الجوال." else null
            onChanged()
        }
    }

    val locLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onChanged() }

    fun useGps() {
        if (!Perms.fine(ctx)) {
            locLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            return
        }
        busy = true
        msg = "جارٍ تحديد موقعك…"
        LocationServices.getFusedLocationProviderClient(ctx)
            .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, CancellationTokenSource().token)
            .addOnSuccessListener { loc ->
                if (loc == null) {
                    busy = false; msg = "تعذّر تحديد الموقع"
                    return@addOnSuccessListener
                }
                scope.launch {
                    val r = withContext(Dispatchers.IO) { CityApi.reverse(loc.latitude, loc.longitude) }
                        ?: CityResult("موقعي الحالي", "", loc.latitude, loc.longitude, null)
                    // الموقع الحالي: منطقة الجوال الزمنية هي الصحيحة
                    apply(r, TimeZone.getDefault().id, manual = false)
                }
            }
            .addOnFailureListener { busy = false; msg = "تعذّر تحديد الموقع" }
    }

    SCard {
        Text("المدينة", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (city != null) {
            Text(city, style = MaterialTheme.typography.titleMedium, color = Green, fontWeight = FontWeight.SemiBold)
            Text("المنطقة الزمنية: ${Store.cityTz(ctx)}", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("تحديث تلقائي حسب موقعي", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    if (auto && !Perms.background(ctx))
                        "يعمل عند فتح التطبيق. وليعمل في الخلفية أيضًا اسمح بالموقع «طوال الوقت»."
                    else "إذا انتقلت أكثر من ١٠ كم تتغيّر المدينة والمواقيت وحدها.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.Gray,
                )
            }
            Switch(checked = auto, onCheckedChange = { v ->
                auto = v
                Store.setAutoCity(ctx, v)
                AutoCity.schedule(ctx)
                if (v) {
                    if (!Perms.fine(ctx)) {
                        locLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    } else {
                        busy = true; msg = "جارٍ تحديد موقعك…"
                        scope.launch {
                            withContext(Dispatchers.IO) { runCatching { AutoCity.runCheck(ctx) } }
                            busy = false; msg = null
                            onChanged()
                        }
                    }
                }
            })
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = { useGps() }, enabled = !busy, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            Icon(Icons.Filled.LocationOn, null)
            Spacer(Modifier.width(6.dp))
            Text("استخدام موقعي الحالي")
        }
        Spacer(Modifier.height(6.dp))
        OutlinedButton(onClick = onCityMap, enabled = !busy, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            Text("＋  اختيار من الخريطة (أي مكان في العالم)")
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("أو ابحث عن مدينة في أي مكان") },
            placeholder = { Text("مكة، القاهرة، جاكرتا، London…") },
            singleLine = true,
            trailingIcon = {
                IconButton(onClick = {
                    focus.clearFocus()
                    if (query.isNotBlank()) {
                        busy = true; msg = "جارٍ البحث…"
                        scope.launch {
                            val r = runCatching { withContext(Dispatchers.IO) { CityApi.search(query.trim()) } }
                            busy = false
                            r.onSuccess { results = it; msg = if (it.isEmpty()) "لا نتائج" else null }
                                .onFailure { msg = "تعذّر البحث — تأكد من الإنترنت" }
                        }
                    }
                }) { Icon(Icons.Filled.Search, "بحث") }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                focus.clearFocus()
                if (query.isNotBlank()) {
                    busy = true; msg = "جارٍ البحث…"
                    scope.launch {
                        val r = runCatching { withContext(Dispatchers.IO) { CityApi.search(query.trim()) } }
                        busy = false
                        r.onSuccess { results = it; msg = if (it.isEmpty()) "لا نتائج" else null }
                            .onFailure { msg = "تعذّر البحث — تأكد من الإنترنت" }
                    }
                }
            }),
            modifier = Modifier.fillMaxWidth(),
        )
        if (busy) {
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.width(20.dp).height(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(msg ?: "", color = Color.Gray)
            }
        } else msg?.let { Text(it, color = Gold, modifier = Modifier.padding(top = 6.dp)) }

        results.forEach { r ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable { apply(r, null) }
                    .padding(vertical = 8.dp)
            ) {
                Text(r.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(r.detail, style = MaterialTheme.typography.bodySmall, color = Color.Gray, maxLines = 2)
            }
            HorizontalDivider(color = Color(0xFFEFE9DC))
        }
    }
}

@Composable
fun MethodCard(tick: Int, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val t = tick
    val method = remember(t) { Store.method(ctx) }
    val hanafi = remember(t) { Store.hanafi(ctx) }
    var choose by remember { mutableStateOf(false) }

    SCard {
        Text("طريقة الحساب", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { choose = true }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(methodName(method), style = MaterialTheme.typography.titleMedium, color = Green, modifier = Modifier.weight(1f))
            Text("تغيير", color = Gold, style = MaterialTheme.typography.titleMedium)
        }
        Text("تُختار تلقائيًا حسب دولة المدينة، ويمكنك تغييرها. ولا يغيّر التطبيق «مخصص» وحده إذا انتقلت.", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        if (method == "CUSTOM") CustomMethodBox(tick = t, onChanged = onChanged)
        HorizontalDivider(Modifier.padding(vertical = 10.dp))
        Text("وقت العصر", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !hanafi, onClick = { Store.setHanafi(ctx, false); AlertScheduler.refreshAll(ctx); onChanged() },
                label = { Text("الجمهور (المثل)") })
            FilterChip(selected = hanafi, onClick = { Store.setHanafi(ctx, true); AlertScheduler.refreshAll(ctx); onChanged() },
                label = { Text("الحنفية (المثلين)") })
        }
    }

    if (choose) {
        AlertDialog(
            onDismissRequest = { choose = false },
            title = { Text("طريقة الحساب", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    METHODS.forEach { (key, label) ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    Store.setMethod(ctx, key)
                                    AlertScheduler.refreshAll(ctx)
                                    choose = false
                                    onChanged()
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = key == method, onClick = null)
                            Spacer(Modifier.width(6.dp))
                            Text(label, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choose = false }) { Text("إغلاق") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlertsCard(tick: Int, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val t = tick
    val on = remember(t) { Store.alertsOn(ctx) }
    val pre = remember(t) { Store.preMinutes(ctx) }
    val atTime = remember(t) { Store.atTime(ctx) }
    val inSilent = remember(t) { Store.beepInSilent(ctx) }
    val prayers = remember(t) { Store.alertPrayers(ctx) }
    val exactOk = remember(t) { AlertScheduler.canExact(ctx) }
    val notifOk = remember(t) { Perms.notifications(ctx) }
    var custom by remember { mutableStateOf("") }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onChanged() }

    fun save(block: () -> Unit) {
        block()
        AlertScheduler.refreshAll(ctx)
        onChanged()
    }

    SCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("تنبيهات الصلاة", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Switch(checked = on, onCheckedChange = { v -> save { Store.setAlertsOn(ctx, v) } })
        }

        if (!notifOk && Build.VERSION.SDK_INT >= 33) {
            WarnRow("الإشعارات متوقفة", "منح") { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
        if (!Perms.battery(ctx)) {
            WarnRow("توفير البطارية قد يمنع التنبيه — اسمح لسكينة بالعمل في الخلفية", "فتح") {
                runCatching { ctx.startActivity(Perms.batteryIntent(ctx)) }
                    .onFailure { runCatching { ctx.startActivity(Perms.appSettingsIntent(ctx)) } }
            }
        }
        if (!exactOk && Build.VERSION.SDK_INT >= 31) {
            WarnRow("التنبيه قد يتأخر دقائق — فعّل «المنبهات والتذكيرات»", "فتح") {
                runCatching {
                    ctx.startActivity(
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, android.net.Uri.parse("package:${ctx.packageName}"))
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        Text("بيب قبل الصلاة بـ (دقائق)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("اختر وقتًا أو أكثر، أو أضف وقتًا من عندك.", style = MaterialTheme.typography.bodyMedium, color = Color.Gray)
        val options = (listOf(5, 10, 15, 20, 30, 45, 60) + pre).distinct().sorted()
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { m ->
                val sel = m in pre
                FilterChip(
                    selected = sel,
                    onClick = {
                        save { Store.setPreMinutes(ctx, if (sel) pre - m else pre + m) }
                    },
                    label = { Text(m.ar()) },
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = custom,
                onValueChange = { v -> custom = v.filter { it.isDigit() || it in '٠'..'٩' }.take(3) },
                label = { Text("دقائق أخرى") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = {
                val n = custom.map { ch -> if (ch in '٠'..'٩') ('0' + (ch - '٠')) else ch }.joinToString("").toIntOrNull()
                if (n != null && n in 1..180) {
                    save { Store.setPreMinutes(ctx, pre + n) }
                    custom = ""
                }
            }) { Text("إضافة") }
        }

        HorizontalDivider(Modifier.padding(vertical = 10.dp))
        SwitchRow("بيب عند دخول الوقت بالضبط", "أربع بيبات عند الأذان", atTime) { v -> save { Store.setAtTime(ctx, v) } }
        SwitchRow(
            "البيب حتى والجوال صامت",
            "إذا أُطفئ: لا صوت في الصامت أو الاهتزاز، ويبقى الإشعار. وفي المسجد لا صوت أبدًا.",
            inSilent,
        ) { v -> save { Store.setBeepInSilent(ctx, v) } }

        HorizontalDivider(Modifier.padding(vertical = 10.dp))
        Text("الصلوات المنبَّه لها", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("fajr" to "الفجر", "sunrise" to "الشروق", "dhuhr" to "الظهر", "asr" to "العصر", "maghrib" to "المغرب", "isha" to "العشاء")
                .forEach { (k, label) ->
                    val sel = k in prayers
                    FilterChip(selected = sel, onClick = {
                        save { Store.setAlertPrayers(ctx, if (sel) prayers - k else prayers + k) }
                    }, label = { Text(label) })
                }
        }

        HorizontalDivider(Modifier.padding(vertical = 10.dp))
        Text("حالة التنبيهات", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        val nextAt = remember(t) { Store.nextAlertAt(ctx) }
        val lastAt = remember(t) { Store.lastFiredAt(ctx) }
        Text(
            if (!on) "التنبيهات متوقفة"
            else if (nextAt == 0L) "لا تنبيه مجدول"
            else "التنبيه القادم: ${Store.nextAlertText(ctx)} — ${Prayer.formatTime(ctx, Date(nextAt))}",
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            if (lastAt == 0L) "آخر تنبيه: لم يصل أي تنبيه بعد"
            else "آخر تنبيه: ${Store.lastFiredText(ctx)} — ${Prayer.formatTime(ctx, Date(lastAt))}",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.Gray,
        )
        val late = remember(t) { Store.lateCount(ctx) }
        if (late > 0) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .background(Color(0xFFFFF1E0), RoundedCornerShape(12.dp))
                    .padding(10.dp)
            ) {
                Text("نظام جوالك أخّر بعض التنبيهات عن موعدها", fontWeight = FontWeight.Bold, color = Color(0xFFB3501E))
                Text(
                    "بعض الجوالات (أوبو وريلمي وشاومي وغيرها) تجمّد التطبيقات لتوفير البطارية فيتأخر التنبيه. " +
                        "اسمح لسكينة بالعمل في الخلفية: إعدادات التطبيق ← البطارية ← «السماح بالنشاط في الخلفية» أو «بلا قيود»، وفعّل «التشغيل التلقائي» إن وُجد.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!Perms.battery(ctx)) OutlinedButton(onClick = { runCatching { ctx.startActivity(Perms.batteryIntent(ctx)) } }) { Text("إيقاف توفير البطارية") }
                    OutlinedButton(onClick = { runCatching { ctx.startActivity(Perms.appSettingsIntent(ctx)) } }) { Text("إعدادات التطبيق") }
                }
                TextButton(onClick = { Store.setLateCount(ctx, 0); onChanged() }) { Text("أخفِ هذا التنبيه") }
            }
        }
        Button(
            onClick = {
                AlertScheduler.scheduleTest(ctx)
                android.widget.Toast.makeText(ctx, "سيصلك تنبيه تجريبي بعد دقيقة — يمكنك إغلاق التطبيق وقفل الشاشة", android.widget.Toast.LENGTH_LONG).show()
            },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        ) { Text("تجربة تنبيه كامل بعد دقيقة") }

        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { scope.launch(Dispatchers.IO) { Beeper.play(ctx, atTime = false, force = true) } }) {
                Text("تجربة بيب قبل الصلاة")
            }
            OutlinedButton(onClick = { scope.launch(Dispatchers.IO) { Beeper.play(ctx, atTime = true, force = true) } }) {
                Text("تجربة بيب الوقت")
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(sub, style = MaterialTheme.typography.bodyMedium, color = Color.Gray)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun WarnRow(text: String, button: String, onClick: () -> Unit) {
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Warning, null, tint = Gold)
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        TextButton(onClick = onClick) { Text(button) }
    }
}

// ======================= تنبيه الورد (مثاني) =======================
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WirdCard(tick: Int, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val t = tick
    val on = remember(t) { Store.wirdOn(ctx) }
    val mode = remember(t) { Store.wirdMode(ctx) }
    val prayer = remember(t) { Store.wirdPrayer(ctx) }
    val offset = remember(t) { Store.wirdOffset(ctx) }

    fun save(block: () -> Unit) { block(); WirdReminder.schedule(ctx); onChanged() }

    SCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("تنبيه الورد اليومي", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("يذكّرك بإكمال وردك، والضغط عليه يفتح «مثاني» على علامة الوقوف.",
                    style = MaterialTheme.typography.bodyMedium, color = Color.Gray)
            }
            Switch(checked = on, onCheckedChange = { v -> save { Store.setWirdOn(ctx, v) } })
        }
        if (on) {
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = mode == "prayer", onClick = { save { Store.setWirdMode(ctx, "prayer") } }, label = { Text("بعد صلاة") })
                FilterChip(selected = mode == "time", onClick = { save { Store.setWirdMode(ctx, "time") } }, label = { Text("وقت محدد") })
            }
            if (mode == "prayer") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("fajr" to "الفجر", "dhuhr" to "الظهر", "asr" to "العصر", "maghrib" to "المغرب", "isha" to "العشاء").forEach { (k, l) ->
                        FilterChip(selected = prayer == k, onClick = { save { Store.setWirdPrayer(ctx, k) } }, label = { Text(l) })
                    }
                }
                Text("بعد الصلاة بـ (دقائق)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 10, 15, 20, 30, 45, 60).forEach { m ->
                        FilterChip(selected = offset == m, onClick = { save { Store.setWirdOffset(ctx, m) } }, label = { Text(m.ar()) })
                    }
                }
            } else {
                OutlinedButton(onClick = {
                    android.app.TimePickerDialog(ctx, { _, h, m -> save { Store.setWirdTime(ctx, h, m) } },
                        Store.wirdHour(ctx), Store.wirdMinute(ctx), false).show()
                }, shape = RoundedCornerShape(12.dp)) { Text("اختيار الوقت") }
            }
            Text(WirdReminder.describe(ctx), style = MaterialTheme.typography.bodyLarge, color = Green, modifier = Modifier.padding(top = 4.dp))
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { WirdReminder.notify(ctx) }) { Text("تجربة التنبيه") }
                OutlinedButton(onClick = { WirdReminder.open(ctx) }) { Text("فتح مثاني") }
            }
        }
    }
}

// ======================= أذكار ما بعد الصلاة (سبحة) =======================
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdhkarCard(tick: Int, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val t = tick
    val on = remember(t) { Store.adhkarOn(ctx) }
    val off = remember(t) { Store.adhkarOffset(ctx) }
    fun save(block: () -> Unit) { block(); AlertScheduler.refreshAll(ctx); onChanged() }

    SCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("تذكير أذكار ما بعد الصلاة", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("بعد كل صلاة يصلك إشعار يفتح «سبحة» على سبحان الله ٣٣ ثم الحمد لله ٣٣ ثم الله أكبر ٣٣.",
                    style = MaterialTheme.typography.bodyMedium, color = Color.Gray)
            }
            Switch(checked = on, onCheckedChange = { v -> save { Store.setAdhkarOn(ctx, v) } })
        }
        if (on) {
            Text("بعد الأذان بـ (دقائق) — وقت الإقامة والصلاة", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(10, 15, 20, 25, 30, 35, 40).forEach { m ->
                    FilterChip(selected = off == m, onClick = { save { Store.setAdhkarOffset(ctx, m) } }, label = { Text(m.ar()) })
                }
            }
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { Prayer.forDay(ctx, 0).firstOrNull { it.key == "dhuhr" }?.let { Subha.notifyAdhkar(ctx, it) } }) { Text("تجربة التنبيه") }
                OutlinedButton(onClick = { Subha.open(ctx, salah = true) }) { Text("فتح سبحة") }
            }
        }
    }
}

// ======================= الحساب المخصص والتعديلات =======================
private fun f1(v: Float): String = if (v % 1f == 0f) String.format(java.util.Locale("ar"), "%d", v.toInt()) else String.format(java.util.Locale("ar"), "%.1f", v)
private fun nAr(v: Int): String = String.format(java.util.Locale("ar"), "%d", v)

fun methodShort(c: android.content.Context): String =
    if (Store.method(c) == "CUSTOM") {
        "مخصص: الفجر ${f1(Store.fajrAngle(c))}° — العشاء " +
            if (Store.ishaMode(c) == "angle") "${f1(Store.ishaAngle(c))}°" else "${nAr(Store.ishaMin(c))} دقيقة بعد المغرب"
    } else methodName(Store.method(c))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomMethodBox(tick: Int, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val t = tick
    val fa = remember(t) { Store.fajrAngle(ctx) }
    val mode = remember(t) { Store.ishaMode(ctx) }
    val im = remember(t) { Store.ishaMin(ctx) }
    val ia = remember(t) { Store.ishaAngle(ctx) }
    val r120 = remember(t) { Store.ramadan120(ctx) }
    var faSlide by remember(t) { mutableStateOf(fa) }
    fun save(block: () -> Unit) { block(); AlertScheduler.refreshAll(ctx); onChanged() }

    Column(
        Modifier
            .padding(top = 10.dp)
            .background(Color(0xFFF3EFE4), RoundedCornerShape(14.dp))
            .padding(12.dp)
    ) {
        Text("الفجر: زاوية الشفق ${f1(faSlide)}°", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("كلما صغرت الزاوية تأخر الفجر. أم القرى ١٨٫٥°.", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(14f, 15f, 16f, 17f, 18f, 18.5f, 19.5f).forEach { v ->
                FilterChip(selected = fa == v, onClick = { faSlide = v; save { Store.setFajrAngle(ctx, v) } }, label = { Text("${f1(v).arDigits()}°") })
            }
        }
        androidx.compose.material3.Slider(
            value = faSlide,
            onValueChange = { faSlide = (Math.round(it * 2) / 2f) },
            onValueChangeFinished = { save { Store.setFajrAngle(ctx, faSlide) } },
            valueRange = 10f..20f,
            steps = 19,
        )
        HorizontalDivider(Modifier.padding(vertical = 6.dp))
        Text("العشاء", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = mode == "min", onClick = { save { Store.setIshaMode(ctx, "min") } }, label = { Text("دقائق بعد المغرب") })
            FilterChip(selected = mode == "angle", onClick = { save { Store.setIshaMode(ctx, "angle") } }, label = { Text("زاوية الشفق") })
        }
        if (mode == "min") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(60, 75, 80, 90, 100, 120).forEach { v ->
                    FilterChip(selected = im == v, onClick = { save { Store.setIshaMin(ctx, v) } }, label = { Text(nAr(v)) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("في رمضان: نصف ساعة زيادة (كأم القرى ١٢٠ دقيقة)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Switch(checked = r120, onCheckedChange = { v -> save { Store.setRamadan120(ctx, v) } })
            }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(14f, 15f, 16f, 17f, 18f).forEach { v ->
                    FilterChip(selected = ia == v, onClick = { save { Store.setIshaAngle(ctx, v) } }, label = { Text("${f1(v).arDigits()}°") })
                }
            }
        }
    }
}

/** مقارنة فجر اليوم (وعشائه) بالزوايا المختلفة */
@Composable
fun FajrCompareCard(tick: Int) {
    val ctx = LocalContext.current
    if (!remember(tick) { Prayer.hasCity(ctx) }) return
    val current = remember(tick) { Prayer.forDay(ctx, 0) }
    SCard {
        Text("مقارنة الفجر والعشاء اليوم", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("الفرق بالدقائق عن الوقت المعتمد عندك الآن.", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        val fajrNow = current.getOrNull(0)?.time?.time ?: 0L
        val ishaNow = current.getOrNull(5)?.time?.time ?: 0L
        @Composable
        fun row(label: String, d: java.util.Date?, base: Long) {
            if (d == null) return
            val diff = ((d.time - base) / 60_000.0).let { Math.round(it).toInt() }
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(Prayer.formatTime(ctx, d), style = MaterialTheme.typography.titleMedium, color = GreenDark)
                Text(
                    when { diff == 0 -> "المعتمد"; diff > 0 -> "+${nAr(diff)} د"; else -> "−${nAr(-diff)} د" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (diff == 0) Gold else Color.Gray,
                    modifier = Modifier.width(70.dp).padding(start = 8.dp),
                )
            }
        }
        Text("الفجر", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Green, modifier = Modifier.padding(top = 6.dp))
        listOf(19.5, 18.5, 18.0, 17.0, 16.0, 15.0, 14.0).forEach { a ->
            row("زاوية ${f1(a.toFloat())}°", remember(tick, a) { Prayer.fajrAt(ctx, a) }, fajrNow)
        }
        Text("العشاء", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Green, modifier = Modifier.padding(top = 6.dp))
        listOf(90 to null, 120 to null).forEach { (m, _) ->
            row("${nAr(m)} دقيقة بعد المغرب", remember(tick, m) { Prayer.ishaAt(ctx, null, m) }, ishaNow)
        }
        listOf(18.0, 17.0, 15.0, 14.0).forEach { a ->
            row("زاوية ${f1(a.toFloat())}°", remember(tick, a) { Prayer.ishaAt(ctx, a, null) }, ishaNow)
        }
    }
}

/** تعديل يدوي لكل وقت بالدقائق */
@Composable
fun AdjustCard(tick: Int, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val t = tick
    fun save(block: () -> Unit) { block(); AlertScheduler.refreshAll(ctx); onChanged() }
    SCard {
        Text("تعديل يدوي بالدقائق", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("لتطابق المواقيت تقويم مسجدك: زِد أو أنقص دقائق لأي وقت.", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        listOf("fajr" to "الفجر", "sunrise" to "الشروق", "dhuhr" to "الظهر", "asr" to "العصر", "maghrib" to "المغرب", "isha" to "العشاء").forEach { (k, l) ->
            val v = remember(t, k) { Store.adj(ctx, k) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(l, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { save { Store.setAdj(ctx, k, (v - 1).coerceAtLeast(-60)) } }, shape = CircleShape,
                    modifier = Modifier.size(40.dp), contentPadding = PaddingValues(0.dp)) { Text("−", fontSize = 22.sp) }
                Text(
                    if (v == 0) "٠" else (if (v > 0) "+" else "−") + nAr(Math.abs(v)),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (v == 0) Color.Gray else Gold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.width(52.dp),
                )
                OutlinedButton(onClick = { save { Store.setAdj(ctx, k, (v + 1).coerceAtMost(60)) } }, shape = CircleShape,
                    modifier = Modifier.size(40.dp), contentPadding = PaddingValues(0.dp)) { Text("+", fontSize = 22.sp) }
            }
        }
        TextButton(onClick = {
            save { listOf("fajr", "sunrise", "dhuhr", "asr", "maghrib", "isha").forEach { Store.setAdj(ctx, it, 0) } }
        }) { Text("تصفير التعديلات") }
    }
}

/** الأوقات الإضافية: الضحى وأثلاث الليل */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExtrasCard(tick: Int, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val t = tick
    val on = remember(t) { Store.showExtras(ctx) }
    val dm = remember(t) { Store.duhaMin(ctx) }
    fun save(block: () -> Unit) { block(); onChanged() }
    SCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("أوقات إضافية", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("الضحى، وثلث الليل الأول، ومنتصف الليل، والثلث الأخير. والليل من المغرب إلى الفجر، فيتغير بزاوية الفجر.",
                    style = MaterialTheme.typography.bodySmall, color = Color.Gray)
            }
            Switch(checked = on, onCheckedChange = { v -> save { Store.setShowExtras(ctx, v) } })
        }
        if (on) {
            Text("بداية الضحى", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = dm == 0, onClick = { save { Store.setDuhaMin(ctx, 0) } }, label = { Text("ارتفاع الشمس ٤٫٥°") })
                listOf(15, 20).forEach { m ->
                    FilterChip(selected = dm == m, onClick = { save { Store.setDuhaMin(ctx, m) } }, label = { Text("بعد الشروق بـ${nAr(m)} د") })
                }
            }
        }
    }
}

/** البلاد ذات خط العرض المرتفع */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HighLatCard(tick: Int, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val cur = remember(tick) { Store.highLat(ctx) }
    fun save(v: String) { Store.setHighLat(ctx, v); AlertScheduler.refreshAll(ctx); onChanged() }
    SCard {
        Text("البلاد ذات خط العرض المرتفع", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("حين لا يغيب الشفق صيفًا (شمال أوروبا مثلًا) يُقدَّر الفجر والعشاء بإحدى هذه القواعد. لا أثر لها في بلادنا.",
            style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("middle" to "منتصف الليل", "seventh" to "سُبع الليل", "twilight" to "بزاوية الشفق").forEach { (k, l) ->
                FilterChip(selected = cur == k, onClick = { save(k) }, label = { Text(l) })
            }
        }
    }
}

@Composable
fun EclipseAlertCard(tick: Int, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val on = remember(tick) { Store.eclAlerts(ctx) }
    SCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EclIcon("solar", "annular", 40.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("تذكير الكسوف والخسوف", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("إشعار قبل يوم، وآخر عند بدايته، لكل كسوف أو خسوف يُرى في مدينتك (عدا خسوف شبه الظل لخفائه).",
                    style = MaterialTheme.typography.bodyMedium, color = Color.Gray)
            }
            Switch(checked = on, onCheckedChange = { v -> Store.setEclAlerts(ctx, v); AlertScheduler.refreshAll(ctx); onChanged() })
        }
    }
}
