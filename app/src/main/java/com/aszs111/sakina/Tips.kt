package com.aszs111.sakina

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** زر إجراء داخل التلميح */
private class TipAction(val label: String, val run: () -> Unit)

private class Tip(val icon: String, val title: String, val lines: List<String>, val actions: List<TipAction> = emptyList())

/** يطلب من الشاشة الرئيسية تثبيت ودجت مباشرة (أندرويد ٨ فأحدث، إن دعمته الواجهة) */
fun pinWidget(c: Context, cls: Class<*>) {
    val mgr = AppWidgetManager.getInstance(c)
    if (mgr.isRequestPinAppWidgetSupported) {
        runCatching { mgr.requestPinAppWidget(ComponentName(c, cls), null, null) }
            .onFailure { Toast.makeText(c, "أضفه يدويًا: اضغط مطولًا على الشاشة الرئيسية ← الأدوات ← سكينة", Toast.LENGTH_LONG).show() }
    } else {
        Toast.makeText(c, "أضفه يدويًا: اضغط مطولًا على الشاشة الرئيسية ← الأدوات ← سكينة", Toast.LENGTH_LONG).show()
    }
}

/** تلميحات بداية التشغيل: بطاقة بعد بطاقة، ولكل ميزة زر لتجربتها فورًا */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TipsDialog(onClose: () -> Unit, onMosques: () -> Unit, onSettings: () -> Unit, onTrends: () -> Unit) {
    val ctx = LocalContext.current
    val tips = remember {
        listOf(
            Tip("🕌", "مرحبًا بك في «سكينة»", listOf(
                "مواقيت الصلاة لأي مدينة في العالم، مع العدّ التنازلي للصلاة القادمة.",
                "اختر مدينتك من الإعدادات ⚙: بموقعك الحالي، أو بالبحث، أو بوضع علامة ＋ على الخريطة.",
                "ومع «التحديث التلقائي» تتغير المدينة والمواقيت وحدها إذا سافرت.",
            ), listOf(TipAction("اختيار المدينة") { onClose(); onSettings() })),
            Tip("🔕", "صمت المسجد", listOf(
                "إذا دخلت مسجدك صار الجوال صامتًا تمامًا، وإذا خرجت منه رجع إلى وضعه الطبيعي وحده.",
                "من الإعدادات ⚙ ← «صمت المسجد» ← «من الخريطة»: اضغط على مسجدك في الخريطة واحفظه. ويمكنك إضافة أكثر من مسجد.",
                "امنح الأذونات التي تظهر هناك، وأهمها «عدم الإزعاج» والموقع «طوال الوقت».",
                "ثم اضغط «تجربة الصمت الآن» لتتأكد أن جوالك يصمت فعلًا.",
                "وفي الصفحة نفسها «الصمت عند دخول الوقت»: يصمت الجوال عند الأذان مدةً تحددها لكل صلاة، ولو لم تكن في المسجد.",
            ), listOf(TipAction("إعداد صمت المسجد") { onClose(); onMosques() })),
            Tip("📱", "الودجت على الشاشة الرئيسية", listOf(
                "أربعة ودجتات بخلفية سوداء:",
                "• الصلاة القادمة (مربع ٢×٢) والعدّ التنازلي لها.",
                "• الصلاة القادمة (عريض) ومعها مواقيت اليوم.",
                "• القبلة: اضغطه فتظهر شاشة السهم الكبير.",
                "• التاريخ الهجري (٥×١) باليوم والتاريخ بخط زخرفي.",
                "اضغط زرًّا من الأزرار تحت لإضافته مباشرة، أو اضغط مطولًا على الشاشة الرئيسية ← الأدوات ← «سكينة».",
            ), listOf(
                TipAction("الصلاة القادمة (مربع)") { pinWidget(ctx, PrayerWidgetSmall::class.java) },
                TipAction("الصلاة القادمة (عريض)") { pinWidget(ctx, PrayerWidget::class.java) },
                TipAction("القبلة") { pinWidget(ctx, QiblaWidget::class.java) },
                TipAction("التاريخ الهجري") { pinWidget(ctx, DateWidget::class.java) },
            )),
            Tip("🔔", "تنبيهات الصلاة", listOf(
                "بيب قبل الصلاة بالدقائق التي تختارها، وبيب عند دخول الوقت.",
                "اضغط الجرس بجانب أي صلاة في الشاشة الرئيسية لتشغيل تنبيهها أو إيقافه.",
                "لا يُسمع البيب داخل المسجد، ولا والجوال صامت إلا إذا سمحت بذلك.",
                "من الإعدادات جرّب «تجربة تنبيه كامل بعد دقيقة».",
            ), listOf(TipAction("إعدادات التنبيهات") { onClose(); onSettings() })),
            Tip("🧭", "القبلة وتغيّر المواقيت والكسوف", listOf(
                "«القبلة»: سهم كبير يدور مع البوصلة ويشير إلى الكعبة من أي مكان، ويخضرّ إذا اتجهت إليها.",
                "«تغيّر المواقيت»: مرّر إصبعك على الشريط فترى مواقيت أي يوم في الأسبوع أو الشهر أو الأشهر الثلاثة، وأبكر وقت لكل صلاة وأخّره.",
                "«الكسوف والخسوف»: كل الكسوفات والخسوفات حتى سنة ٢١٢٥، وما يُرى منها في مدينتك بأوقاته، وتذكير قبل يوم وعند البداية.",
            ), listOf(
                TipAction("افتح القبلة") { ctx.startActivity(android.content.Intent(ctx, QiblaActivity::class.java)) },
                TipAction("تغيّر المواقيت") { onClose(); onTrends() },
            )),
            Tip("📖", "الورد والأذكار", listOf(
                "«أكمل وردك» يفتح «مثاني» مباشرة على علامة الوقوف، ويمكنك ضبط تنبيه يومي للورد.",
                "وتذكير «أذكار ما بعد الصلاة» يفتح «سبحة» على سبحان الله ٣٣ والحمد لله ٣٣ والله أكبر ٣٣.",
                "تجد الاثنين في الإعدادات ⚙.",
            ), listOf(TipAction("الإعدادات") { onClose(); onSettings() })),
        )
    }
    var i by remember { mutableIntStateOf(0) }
    val tip = tips[i]

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = CardBg,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .padding(vertical = 24.dp),
        ) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tip.icon, fontSize = 34.sp)
                    Spacer(Modifier.width(10.dp))
                    Text(tip.title, fontFamily = Markazi, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = GreenDark,
                        modifier = Modifier.weight(1f))
                    IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "إغلاق", tint = Color.Gray) }
                }
                Column(
                    Modifier
                        .padding(top = 6.dp)
                        .height(300.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    tip.lines.forEach { l ->
                        Text(l, fontFamily = Markazi, fontSize = 21.sp, lineHeight = 30.sp, modifier = Modifier.padding(vertical = 3.dp))
                    }
                    if (tip.actions.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            tip.actions.forEach { a ->
                                OutlinedButton(onClick = a.run, shape = RoundedCornerShape(12.dp)) { Text(a.label) }
                            }
                        }
                    }
                }
                // نقاط الصفحات
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.Center) {
                    tips.indices.forEach { k ->
                        Box(
                            Modifier
                                .padding(horizontal = 3.dp)
                                .size(if (k == i) 10.dp else 7.dp)
                                .background(if (k == i) Gold else Color(0xFFD5CFC0), CircleShape)
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (i > 0) TextButton(onClick = { i-- }) { Text("السابق") }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = { if (i < tips.lastIndex) i++ else onClose() }, shape = RoundedCornerShape(12.dp)) {
                        Text(if (i < tips.lastIndex) "التالي" else "تمّ")
                    }
                }
            }
        }
    }
}
