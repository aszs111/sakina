package com.aszs111.sakina

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import java.text.SimpleDateFormat
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date
import java.util.Locale
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val startTab = if (intent?.getStringExtra("open") == "eclipses") 4 else 0
        setContent { SakinaTheme { MainScreen(startTab) } }
    }
}


@Composable
fun MainScreen(startTab: Int = 0) {
    val ctx = LocalContext.current
    // يتغير كلما عدنا للتطبيق أو حدث تعديل، فيعيد قراءة الحالة
    var tick by remember { mutableIntStateOf(0) }
    val autoScope = androidx.compose.runtime.rememberCoroutineScope()
    fun refresh() { tick++ }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        TimeSilence.check(ctx)
        refresh()
        GeofenceManager.sync(ctx)
        AlertScheduler.scheduleNext(ctx)
        PrayerWidget.updateAll(ctx)
        // تحديث المدينة تلقائيًا إن تغيّر المكان
        autoScope.launch {
            val changed = withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { AutoCity.runCheck(ctx) }.getOrDefault(false) }
            if (changed) {
                refresh()
                android.widget.Toast.makeText(ctx, "تحدّثت المواقيت إلى ${Store.cityName(ctx)}", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }
    var tab by rememberSaveable { mutableIntStateOf(startTab) }

    // قراءة الحالة (تعتمد على tick)
    val t = tick
    val mosques = remember(t) { Store.mosques(ctx) }
    val enabled = remember(t) { Store.isEnabled(ctx) }
    val inside = remember(t) { Store.inside(ctx) }
    val silenced = remember(t) { Store.silencedByApp(ctx) }
    val delay = remember(t) { Store.delaySec(ctx) }
    val precise = remember(t) { Store.precise(ctx) }

    // مسودة المسجد في نافذة الإضافة/التعديل، والخريطة شاشة كاملة فوق التطبيق
    var draft by remember { mutableStateOf<Draft?>(null) }
    var mapOpen by remember { mutableStateOf(false) }
    var cityMapOpen by remember { mutableStateOf(false) }
    var showTips by remember { mutableStateOf(!Store.tipsSeen(ctx)) }
    var deleting by remember { mutableStateOf<Mosque?>(null) }

    fun saveList(list: List<Mosque>) {
        Store.saveMosques(ctx, list)
        GeofenceManager.sync(ctx)
        refresh()
    }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    // ٠ المواقيت (الرئيسية) — ٢ الإعدادات — ١ صمت المسجد (من داخل الإعدادات)
    androidx.activity.compose.BackHandler(enabled = tab != 0 && !mapOpen && !cityMapOpen) { tab = if (tab == 1) 2 else 0 }
    Header(
        title = when (tab) { 1 -> "صمت المسجد"; 2 -> "الإعدادات"; 3 -> "تغيّر المواقيت"; 4 -> "الكسوف والخسوف"; else -> "سكينة" },
        onBack = if (tab == 0) null else ({ tab = if (tab == 1) 2 else 0 }),
        onSettings = if (tab == 0) ({ tab = 2 }) else null,
    )
    Box(Modifier.weight(1f).navigationBarsPadding()) {
    when (tab) {
    0 -> TimesTab(tick = t, onRefresh = { refresh() }, goSettings = { tab = 2 }, onOpenTrends = { tab = 3 }, onCityMap = { cityMapOpen = true }, onOpenEclipses = { tab = 4 })
    3 -> TrendsScreen()
    4 -> EclipseScreen()
    2 -> SettingsTab(tick = t, onRefresh = { refresh() }, onOpenMosques = { tab = 1 }, onCityMap = { cityMapOpen = true }, onShowTips = { showTips = true })
    else -> LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
    ) {

        item {
            StatusCard(
                enabled = enabled,
                silenced = silenced,
                insideNames = mosques.filter { it.id in inside }.map { it.name },
                onToggle = { v ->
                    Store.setEnabled(ctx, v)
                    if (!v) SilenceController.resetAll(ctx)
                    GeofenceManager.sync(ctx)
                    refresh()
                },
            )
        }

        item { PermissionsCard(tick = t, onChanged = { refresh(); GeofenceManager.sync(ctx) }) }
        item { SilenceTestCard(enabled = !silenced) }

        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("مساجدي", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = { draft = Draft.new(); mapOpen = true }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.LocationOn, null)
                    Spacer(Modifier.width(4.dp))
                    Text("من الخريطة", maxLines = 1)
                }
                Spacer(Modifier.width(8.dp))
                Button(onClick = { draft = Draft.new() }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Add, null)
                    Spacer(Modifier.width(4.dp))
                    Text("إضافة يدويًا", maxLines = 1)
                }
            }
        }

        if (mosques.isEmpty()) {
            item {
                SCard {
                    Text(
                        "لم تُضف أي مسجد بعد.\nاضغط «من الخريطة» واختر مسجدك من الخريطة، أو ادخل المسجد واضغط «إضافة» ثم «موقعي الحالي». " +
                            "إذا دخلت هذا النطاق صار الجوال صامتًا تمامًا، وإذا خرجت منه رجع لوضعه الطبيعي.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        }

        items(mosques, key = { it.id }) { m ->
            MosqueItem(
                m = m,
                isInside = m.id in inside,
                onClick = { draft = Draft.of(m) },
                onToggle = { v -> saveList(mosques.map { if (it.id == m.id) it.copy(enabled = v) else it }) },
                onDelete = { deleting = m },
            )
        }

        item {
            SettingsCard(
                delay = delay,
                precise = precise,
                onDelay = { Store.setDelaySec(ctx, it); refresh() },
                onPrecise = { v ->
                    Store.setPrecise(ctx, v)
                    GeofenceManager.sync(ctx)
                    refresh()
                },
            )
        }

        item { TimedSilenceCard(tick = t, onChanged = { refresh() }) }

        item {
            Text(
                "ملاحظة: «عدم الإزعاج الكامل» يوقف الرنين والاهتزاز والإشعارات والمنبّهات حتى تخرج من المسجد.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.Gray,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
        }
    }
    }
    }
    }

    if (draft != null && !mapOpen) {
        MosqueDialog(
            initial = draft!!,
            onOpenMap = { current -> draft = current; mapOpen = true },
            onDismiss = { draft = null },
            onSave = { m ->
                val list = if (mosques.any { it.id == m.id }) mosques.map { if (it.id == m.id) m else it } else mosques + m
                saveList(list)
                draft = null
            },
        )
    }

    deleting?.let { m ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("حذف ${m.name}؟") },
            text = { Text("سيتوقف الصمت التلقائي لهذا المسجد.") },
            confirmButton = {
                TextButton(onClick = {
                    saveList(mosques.filter { it.id != m.id })
                    deleting = null
                }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("إلغاء") } },
        )
    }

    if (mapOpen) {
        val d = draft
        MapPicker(
            start = if (d?.lat != null && d.lng != null) d.lat to d.lng else null,
            radius = d?.radius ?: 80,
            onDismiss = {
                mapOpen = false
                // إن فُتحت الخريطة من «من الخريطة» ولم يُختر شيء فلا نفتح النافذة
                if (d != null && d.lat == null && d.name.isBlank()) draft = null
            },
            onPick = { picked, a, b ->
                mapOpen = false
                val cur = d ?: Draft.new()
                draft = cur.copy(
                    lat = a,
                    lng = b,
                    name = if (picked != null && (cur.name.isBlank() || cur.name == "مسجد")) picked else cur.name,
                    note = "تم اختيار الموقع من الخريطة",
                )
            },
        )
    }

    if (showTips && !mapOpen && !cityMapOpen) {
        TipsDialog(
            onClose = { showTips = false; Store.setTipsSeen(ctx) },
            onMosques = { tab = 1 },
            onSettings = { tab = 2 },
            onTrends = { tab = 3 },
        )
    }

    if (cityMapOpen) {
        CityMapPicker(onDismiss = { cityMapOpen = false }, onDone = { cityMapOpen = false; refresh() })
    }
    }
}

/** بيانات نافذة المسجد قبل الحفظ */
data class Draft(
    val id: String,
    val name: String,
    val lat: Double?,
    val lng: Double?,
    val radius: Int,
    val enabled: Boolean,
    val isNew: Boolean,
    val note: String? = null,
) {
    companion object {
        fun new() = Draft(UUID.randomUUID().toString(), "", null, null, 80, true, true)
        fun of(m: Mosque) = Draft(m.id, m.name, m.lat, m.lng, m.radius, m.enabled, false)
    }
}

@Composable
private fun Header(title: String, onBack: (() -> Unit)?, onSettings: (() -> Unit)?) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Green)
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع", tint = Color.White)
            }
        } else {
            Spacer(Modifier.width(12.dp))
        }
        Text(title, color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold, fontFamily = Markazi,
            modifier = Modifier.weight(1f))
        if (onSettings != null) {
            IconButton(onClick = onSettings) {
                Icon(Icons.Filled.Settings, "الإعدادات", tint = Color.White)
            }
        }
    }
}

@Composable
fun SCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}

@Composable
private fun StatusCard(enabled: Boolean, silenced: Boolean, insideNames: List<String>, onToggle: (Boolean) -> Unit) {
    SCard(Modifier.padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("التشغيل التلقائي", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                val status = when {
                    !enabled -> "متوقف — لن يتغير وضع الجوال"
                    silenced -> "الجوال صامت الآن — ${insideNames.joinToString("، ").ifEmpty { "داخل المسجد" }}"
                    insideNames.isNotEmpty() -> "داخل ${insideNames.joinToString("، ")}"
                    else -> "يعمل — خارج المساجد"
                }
                Text(status, style = MaterialTheme.typography.bodyLarge, color = if (silenced) Gold else Color.Gray)
            }
            Switch(checked = enabled, onCheckedChange = onToggle)
        }
    }
}

@Composable
private fun PermissionsCard(tick: Int, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val t = tick
    val fine = remember(t) { Perms.fine(ctx) }
    val bg = remember(t) { Perms.background(ctx) }
    val notif = remember(t) { Perms.notifications(ctx) }
    val dnd = remember(t) { Perms.dnd(ctx) }
    val battery = remember(t) { Perms.battery(ctx) }

    val bgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onChanged() }
    val locLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onChanged() }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onChanged() }

    val allOk = fine && bg && notif && dnd && battery

    SCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (allOk) Icon(Icons.Filled.CheckCircle, null, tint = Green) else Icon(Icons.Filled.Warning, null, tint = Gold)
            Spacer(Modifier.width(8.dp))
            Text(if (allOk) "الأذونات كلها ممنوحة" else "أذونات مطلوبة", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(6.dp))
        PermRow("الموقع", "لمعرفة دخولك المسجد", fine) {
            locLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            PermRow("الموقع «طوال الوقت»", "اختر «السماح طوال الوقت» حتى يعمل والتطبيق مغلق", bg, enabledBtn = fine) {
                bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            }
        }
        PermRow("عدم الإزعاج", "فعّل «سكينة» في القائمة حتى يستطيع إصمات الجوال", dnd) {
            runCatching { ctx.startActivity(Perms.dndIntent()) }
        }
        if (Build.VERSION.SDK_INT >= 33) {
            PermRow("الإشعارات", "للتنبيه قبل الصمت وإلغائه إن أردت", notif) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        PermRow("تجاهل توفير البطارية", "حتى لا يوقف النظام التطبيق في الخلفية", battery) {
            runCatching { ctx.startActivity(Perms.batteryIntent(ctx)) }
                .onFailure { runCatching { ctx.startActivity(Perms.appSettingsIntent(ctx)) } }
        }
    }
}

@Composable
private fun PermRow(title: String, sub: String, ok: Boolean, enabledBtn: Boolean = true, onGrant: () -> Unit) {
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(sub, style = MaterialTheme.typography.bodyMedium, color = Color.Gray)
        }
        if (ok) {
            Icon(Icons.Filled.CheckCircle, null, tint = Green)
        } else {
            Button(onClick = onGrant, enabled = enabledBtn, shape = RoundedCornerShape(12.dp)) { Text("منح") }
        }
    }
}

@Composable
private fun MosqueItem(m: Mosque, isInside: Boolean, onClick: () -> Unit, onToggle: (Boolean) -> Unit, onDelete: () -> Unit) {
    SCard(Modifier.clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .background(if (isInside) Gold else MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.LocationOn, null, tint = if (isInside) Color.White else Green)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(m.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "نطاق ${m.radius.ar()} م" + if (isInside) " — أنت داخله الآن" else "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isInside) Gold else Color.Gray,
                )
            }
            Switch(checked = m.enabled, onCheckedChange = onToggle)
            IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "حذف", tint = Color.Gray) }
        }
    }
}

@Composable
private fun SettingsCard(delay: Int, precise: Boolean, onDelay: (Int) -> Unit, onPrecise: (Boolean) -> Unit) {
    SCard(Modifier.padding(top = 12.dp)) {
        Text("الإعدادات", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text("الإشعار قبل الصمت", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("يظهر إشعار فيه زر «ليس هذه المرة» قبل أن يصمت الجوال.", style = MaterialTheme.typography.bodyMedium, color = Color.Gray)
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "فوري", 10 to "١٠ ث", 30 to "٣٠ ث", 60 to "٦٠ ث").forEach { (v, label) ->
                FilterChip(selected = delay == v, onClick = { onDelay(v) }, label = { Text(label) })
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("الوضع الدقيق", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "يتابع الموقع كل نصف دقيقة تقريبًا ليصمت ويرجع أسرع، ويستهلك بطارية أكثر. فعّله إذا تأخر الصمت في جوالك.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.Gray,
                )
            }
            Switch(checked = precise, onCheckedChange = onPrecise)
        }
    }
}

/** الصمت عند دخول وقت الصلاة: مدة لكل صلاة */
@Composable
private fun TimedSilenceCard(tick: Int, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val on = remember(tick) { Store.tsOn(ctx) }
    val active = remember(tick) { Store.tsActive(ctx) }
    fun ar(n: Int) = String.format(java.util.Locale("ar"), "%d", n)
    SCard(Modifier.padding(top = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("الصمت عند دخول الوقت", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "يصمت الجوال تمامًا عند الأذان، أينما كنت، مدةً تحددها لكل صلاة، ثم يرجع الصوت وحده. يعمل ولو لم تكن في مسجد.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.Gray,
                )
            }
            Switch(checked = on, onCheckedChange = { v ->
                Store.setTsOn(ctx, v)
                if (!v) TimeSilence.end(ctx, notify = false)
                AlertScheduler.refreshAll(ctx)
                onChanged()
            })
        }
        if (on) {
            Spacer(Modifier.height(6.dp))
            Text("مدة الصمت لكل صلاة (صفر = بلا صمت):", style = MaterialTheme.typography.bodyMedium, color = Color.Gray)
            TimeSilence.PRAYERS.forEach { (key, name) ->
                val m = remember(tick) { Store.tsMin(ctx, key) }
                fun set(v: Int) {
                    Store.setTsMin(ctx, key, v.coerceIn(0, 120))
                    AlertScheduler.refreshAll(ctx)
                    onChanged()
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { set(m - 5) }, enabled = m > 0, shape = CircleShape, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(40.dp)) { Text("−") }
                    Text(
                        if (m == 0) "بلا صمت" else "${ar(m)} دقيقة",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (m == 0) Color.Gray else Green,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.width(96.dp),
                    )
                    OutlinedButton(onClick = { set(m + 5) }, enabled = m < 120, shape = CircleShape, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(40.dp)) { Text("+") }
                }
            }
            Text(
                "يُسمع بيب دخول الوقت أولًا إن كان مفعّلًا، ثم يصمت الجوال. وإن كنت داخل مسجد عند انتهاء المدة بقي صامتًا حتى تخرج.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.Gray,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (active) {
            Spacer(Modifier.height(8.dp))
            Button(onClick = { TimeSilence.end(ctx, notify = false); onChanged() }, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Text("الجوال صامت الآن — إرجاع الصوت")
            }
        }
    }
}

// ---------------- نافذة إضافة/تعديل مسجد ----------------
@SuppressLint("MissingPermission")
@Composable
private fun MosqueDialog(initial: Draft, onOpenMap: (Draft) -> Unit, onDismiss: () -> Unit, onSave: (Mosque) -> Unit) {
    val ctx = LocalContext.current
    var name by remember(initial) { mutableStateOf(initial.name) }
    var lat by remember(initial) { mutableStateOf(initial.lat) }
    var lng by remember(initial) { mutableStateOf(initial.lng) }
    var radius by remember(initial) { mutableStateOf(initial.radius.toFloat()) }
    var pasted by remember { mutableStateOf("") }
    var locating by remember { mutableStateOf(false) }
    var info by remember(initial) { mutableStateOf(initial.note) }
    fun useCurrent() {
        if (!Perms.fine(ctx)) {
            toast(ctx, "امنح إذن الموقع أولًا")
            return
        }
        locating = true
        info = "جارٍ تحديد موقعك…"
        LocationServices.getFusedLocationProviderClient(ctx)
            .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, CancellationTokenSource().token)
            .addOnSuccessListener { loc ->
                locating = false
                if (loc == null) {
                    info = "تعذّر تحديد الموقع، حاول مرة أخرى قرب باب المسجد أو نافذته."
                } else {
                    lat = loc.latitude; lng = loc.longitude
                    Store.setLast(ctx, loc.latitude, loc.longitude)
                    info = "تم — دقة القياس نحو ${loc.accuracy.toInt().ar()} م"
                }
            }
            .addOnFailureListener { locating = false; info = "تعذّر تحديد الموقع." }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.isNew) "إضافة مسجد" else "تعديل المسجد", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("اسم المسجد") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { useCurrent() },
                    enabled = !locating,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Filled.LocationOn, null)
                    Spacer(Modifier.width(6.dp))
                    Text("موقعي الحالي (وأنا في المسجد)")
                }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = {
                        onOpenMap(initial.copy(name = name, lat = lat, lng = lng, radius = radius.toInt(), note = null))
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("اختيار من الخريطة")
                }
                info?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Gold, modifier = Modifier.padding(top = 4.dp)) }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = pasted,
                    onValueChange = { v ->
                        pasted = v
                        parseCoords(v)?.let { (a, b) -> lat = a; lng = b; info = "تم أخذ الإحداثيات من النص" }
                    },
                    label = { Text("أو الصق إحداثيات أو رابط خرائط") },
                    placeholder = { Text("24.7136, 46.6753") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (lat != null && lng != null) {
                    Text(
                        "النقطة: %.5f، %.5f".format(Locale.US, lat, lng),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.Gray,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text("نصف قطر النطاق: ${radius.toInt().ar()} م", style = MaterialTheme.typography.titleMedium)
                Slider(value = radius, onValueChange = { radius = it }, valueRange = 40f..300f, steps = 25)
                Text(
                    "يصمت الجوال إذا دخلت هذه الدائرة ويرجع إذا خرجت منها. ٨٠–١٠٠ م مناسب لأغلب المساجد.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.Gray,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && lat != null && lng != null,
                onClick = {
                    onSave(
                        Mosque(
                            id = initial.id,
                            name = name.trim(),
                            lat = lat!!,
                            lng = lng!!,
                            radius = radius.toInt(),
                            enabled = initial.enabled,
                        )
                    )
                },
            ) { Text("حفظ", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss, colors = ButtonDefaults.outlinedButtonColors()) { Text("إلغاء") } },
    )
}

/** يستخرج خط العرض والطول من نص مثل «24.71, 46.67» أو رابط خرائط قوقل */
private fun parseCoords(s: String): Pair<Double, Double>? {
    val normalized = s
        .replace('٫', '.')
        .map { ch -> if (ch in '٠'..'٩') ('0' + (ch - '٠')) else ch }
        .joinToString("")
    val r = Regex("""(-?\d{1,2}\.\d+)\s*[,،]\s*(-?\d{1,3}\.\d+)""")
    val m = r.find(normalized) ?: return null
    val a = m.groupValues[1].toDoubleOrNull() ?: return null
    val b = m.groupValues[2].toDoubleOrNull() ?: return null
    if (a !in -90.0..90.0 || b !in -180.0..180.0) return null
    return a to b
}

private fun toast(c: Context, s: String) = Toast.makeText(c, s, Toast.LENGTH_SHORT).show()

/** تجربة الصمت الآن: يصمت الجوال ١٠ ثوانٍ ثم يبيّن أي طريقة نجحت في هذا الجوال */
@Composable
private fun SilenceTestCard(enabled: Boolean) {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<List<Pair<String, Boolean>>?>(null) }
    var left by remember { mutableIntStateOf(0) }

    SCard {
        Text("تجربة الصمت", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            "يصمت الجوال الآن ١٠ ثوانٍ كما يصمت في المسجد، ثم يرجع، ويبيّن لك ما نجح في جوالك.",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.Gray,
        )
        Button(
            onClick = {
                running = true
                report = null
                scope.launch {
                    report = SilenceController.diagnose(ctx)
                    for (i in 10 downTo 1) { left = i; kotlinx.coroutines.delay(1000) }
                    SilenceController.restore(ctx)
                    running = false
                }
            },
            enabled = enabled && !running,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        ) { Text(if (running) "الجوال صامت الآن… يرجع بعد ${String.format(Locale("ar"), "%d", left)} ث" else "تجربة الصمت الآن") }

        report?.let { r ->
            Spacer(Modifier.height(6.dp))
            r.forEach { (label, ok) ->
                Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (ok) Icon(Icons.Filled.CheckCircle, null, tint = Green) else Icon(Icons.Filled.Warning, null, tint = Color(0xFFB3261E))
                    Spacer(Modifier.width(8.dp))
                    Text(label, style = MaterialTheme.typography.bodyLarge)
                }
            }
            val any = r.any { it.second }
            Text(
                if (any) "ما دام أحدها نجح فلن يرنّ الجوال. اتصل بنفسك من جوال آخر أثناء التجربة لتتأكد."
                else "لم تنجح أي طريقة: أعد منح إذن «عدم الإزعاج» لسكينة، وأخبرني بنوع جوالك.",
                style = MaterialTheme.typography.bodyMedium,
                color = if (any) Green else Color(0xFFB3261E),
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}
