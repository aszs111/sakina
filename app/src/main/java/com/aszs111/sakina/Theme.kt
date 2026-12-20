package com.aszs111.sakina

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import com.batoulapps.adhan.CalculationMethod
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.PrayerTimes
import com.batoulapps.adhan.data.DateComponents
import java.util.Date

val Green = Color(0xFF1B5E4B)
val GreenDark = Color(0xFF123F33)
val Gold = Color(0xFFB08D3C)
val Cream = Color(0xFFF7F3EA)
val CardBg = Color(0xFFFFFDF8)

@OptIn(ExperimentalTextApi::class)
val Markazi = FontFamily(
    Font(R.font.markazi, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.markazi, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.markazi, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.markazi, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
)

// خط المركزي صغير بصريًا، فنكبّر المقاسات قليلًا
private fun TextStyle.m(scale: Float = 1.22f) =
    copy(fontFamily = Markazi, fontSize = fontSize * scale, lineHeight = lineHeight * scale)

private val base = Typography()
private val AppTypography = Typography(
    displayLarge = base.displayLarge.m(),
    displayMedium = base.displayMedium.m(),
    displaySmall = base.displaySmall.m(),
    headlineLarge = base.headlineLarge.m(),
    headlineMedium = base.headlineMedium.m(),
    headlineSmall = base.headlineSmall.m(),
    titleLarge = base.titleLarge.m(),
    titleMedium = base.titleMedium.m(),
    titleSmall = base.titleSmall.m(),
    bodyLarge = base.bodyLarge.m(),
    bodyMedium = base.bodyMedium.m(),
    bodySmall = base.bodySmall.m(),
    labelLarge = base.labelLarge.m(),
    labelMedium = base.labelMedium.m(),
    labelSmall = base.labelSmall.m(),
)

private val Colors = lightColorScheme(
    primary = Green,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E8DF),
    onPrimaryContainer = GreenDark,
    secondary = Gold,
    onSecondary = Color.White,
    background = Cream,
    surface = CardBg,
    surfaceVariant = Color(0xFFEFE9DC),
    error = Color(0xFFB3261E),
)

@Composable
fun SakinaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, typography = AppTypography) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            content()
        }
    }
}

// ---------------- أوقات الصلاة (أم القرى) ----------------
data class PrayerRow(val name: String, val time: Date)

object Prayer {
    /** في رمضان يكون العشاء بعد المغرب بساعتين حسب تقويم أم القرى */
    private fun isRamadan(): Boolean = runCatching {
        val cal = android.icu.util.IslamicCalendar()
        cal.calculationType = android.icu.util.IslamicCalendar.CalculationType.ISLAMIC_UMALQURA
        cal.get(android.icu.util.Calendar.MONTH) == 8
    }.getOrDefault(false)

    fun today(lat: Double, lng: Double): List<PrayerRow> {
        val pt = PrayerTimes(Coordinates(lat, lng), DateComponents.from(Date()), CalculationMethod.UMM_AL_QURA.parameters)
        return listOf(
            PrayerRow("الفجر", pt.fajr),
            PrayerRow("الشروق", pt.sunrise),
            PrayerRow("الظهر", pt.dhuhr),
            PrayerRow("العصر", pt.asr),
            PrayerRow("المغرب", pt.maghrib),
            PrayerRow("العشاء", if (isRamadan()) Date(pt.maghrib.time + 120 * 60_000L) else pt.isha),
        )
    }
}
