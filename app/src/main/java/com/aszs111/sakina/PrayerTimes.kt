package com.aszs111.sakina

import android.content.Context
import android.icu.util.ULocale
import com.batoulapps.adhan.CalculationMethod
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.Madhab
import com.batoulapps.adhan.PrayerTimes
import com.batoulapps.adhan.data.DateComponents
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class PrayerRow(val key: String, val name: String, val time: Date)

/** طرق الحساب المتاحة (أسماء مكتبة adhan) */
val METHODS = listOf(
    "UMM_AL_QURA" to "أم القرى (السعودية)",
    "MUSLIM_WORLD_LEAGUE" to "رابطة العالم الإسلامي",
    "EGYPTIAN" to "الهيئة المصرية العامة للمساحة",
    "KARACHI" to "جامعة العلوم الإسلامية بكراتشي",
    "SINGAPORE" to "إندونيسيا وماليزيا وسنغافورة",
    "DUBAI" to "الإمارات",
    "QATAR" to "قطر",
    "KUWAIT" to "الكويت",
    "NORTH_AMERICA" to "أمريكا الشمالية (ISNA)",
    "MOON_SIGHTING_COMMITTEE" to "لجنة رؤية الهلال",
)

fun methodName(key: String) = METHODS.firstOrNull { it.first == key }?.second ?: key

/** اقتراح طريقة الحساب حسب رمز الدولة */
fun methodForCountry(cc: String?): String = when (cc?.lowercase()) {
    "sa", "ye", "bh", "om" -> "UMM_AL_QURA"
    "ae" -> "DUBAI"
    "qa" -> "QATAR"
    "kw" -> "KUWAIT"
    "eg", "sd", "ly", "sy", "iq", "lb", "jo", "ps" -> "EGYPTIAN"
    "pk", "in", "bd", "af" -> "KARACHI"
    "id", "my", "sg", "bn" -> "SINGAPORE"
    "us", "ca" -> "NORTH_AMERICA"
    else -> "MUSLIM_WORLD_LEAGUE"
}

object Prayer {
    val KEYS = listOf("fajr", "sunrise", "dhuhr", "asr", "maghrib", "isha")

    fun tz(c: Context): TimeZone = TimeZone.getTimeZone(Store.cityTz(c) ?: TimeZone.getDefault().id)

    fun hasCity(c: Context) = Store.cityLat(c) != null && Store.cityLng(c) != null

    /** مواقيت يوم في المدينة المختارة؛ dayOffset: 0 اليوم، 1 غدًا، -1 أمس (حسب توقيت المدينة) */
    fun forDay(c: Context, dayOffset: Int): List<PrayerRow> {
        val lat = Store.cityLat(c) ?: return emptyList()
        val lng = Store.cityLng(c) ?: return emptyList()
        return forPoint(lat, lng, tz(c), Store.method(c), Store.hanafi(c), dayOffset)
    }

    /** مواقيت أي نقطة في العالم بمنطقة زمنية وطريقة حساب محددتين */
    fun forPoint(lat: Double, lng: Double, zone: TimeZone, methodKey: String, hanafi: Boolean, dayOffset: Int = 0): List<PrayerRow> {
        val cal = Calendar.getInstance(zone)
        cal.add(Calendar.DAY_OF_YEAR, dayOffset)
        val dc = DateComponents(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
        val method = runCatching { CalculationMethod.valueOf(methodKey) }.getOrDefault(CalculationMethod.MUSLIM_WORLD_LEAGUE)
        val params = method.parameters
        params.madhab = if (hanafi) Madhab.HANAFI else Madhab.SHAFI
        val pt = PrayerTimes(Coordinates(lat, lng), dc, params)

        val friday = cal.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY
        // أم القرى: العشاء في رمضان بعد المغرب بساعتين
        val isha = if (method == CalculationMethod.UMM_AL_QURA && isRamadan(cal.time, zone))
            Date(pt.maghrib.time + 120 * 60_000L) else pt.isha
        return listOf(
            PrayerRow("fajr", "الفجر", pt.fajr),
            PrayerRow("sunrise", "الشروق", pt.sunrise),
            PrayerRow("dhuhr", if (friday) "الجمعة" else "الظهر", pt.dhuhr),
            PrayerRow("asr", "العصر", pt.asr),
            PrayerRow("maghrib", "المغرب", pt.maghrib),
            PrayerRow("isha", "العشاء", isha),
        )
    }

    /** منطقة زمنية تقريبية من خط الطول (عند تعذّر معرفة الصحيحة) */
    fun approxZone(lng: Double): TimeZone {
        val h = Math.round(lng / 15.0).toInt().coerceIn(-12, 14)
        return TimeZone.getTimeZone(if (h >= 0) "GMT+$h" else "GMT$h")
    }

    /** الصلاة القادمة (دون الشروق) */
    fun next(c: Context, now: Date = Date()): PrayerRow? =
        (forDay(c, 0) + forDay(c, 1)).filter { it.key != "sunrise" }.firstOrNull { it.time.after(now) }

    fun formatTime(c: Context, d: Date): String =
        SimpleDateFormat("h:mm a", Locale("ar")).apply { timeZone = tz(c) }.format(d)

    fun gregorian(c: Context): String =
        SimpleDateFormat("EEEE d MMMM yyyy", Locale("ar")).apply { timeZone = tz(c) }.format(Date())

    fun hijriOf(c: Context, d: Date): String = runCatching {
        val f = android.icu.text.SimpleDateFormat("d MMMM y", ULocale("ar@calendar=islamic-umalqura;numbers=arab"))
        f.timeZone = android.icu.util.TimeZone.getTimeZone(tz(c).id)
        f.format(d) + " هـ"
    }.getOrDefault("")

    fun hijri(c: Context): String = runCatching {
        val f = android.icu.text.SimpleDateFormat("d MMMM y", ULocale("ar@calendar=islamic-umalqura;numbers=arab"))
        f.timeZone = android.icu.util.TimeZone.getTimeZone(tz(c).id)
        f.format(Date()) + " هـ"
    }.getOrDefault("")

    private fun isRamadan(d: Date, zone: TimeZone): Boolean = runCatching {
        val cal = android.icu.util.IslamicCalendar(android.icu.util.TimeZone.getTimeZone(zone.id))
        cal.calculationType = android.icu.util.IslamicCalendar.CalculationType.ISLAMIC_UMALQURA
        cal.time = d
        cal.get(android.icu.util.Calendar.MONTH) == 8
    }.getOrDefault(false)

    /** «بعد ساعة و٢٠ دقيقة» */
    fun remaining(ms: Long): String {
        val totalSec = (ms / 1000).coerceAtLeast(0)
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return String.format(Locale("ar"), "%02d:%02d:%02d", h, m, s)
    }
}

// ---------------- البحث عن مدينة والمنطقة الزمنية ----------------
data class CityResult(val name: String, val detail: String, val lat: Double, val lng: Double, val country: String?)

object CityApi {
    private const val UA = "Sakina-Android/1.2 (github.com/aszs111/sakina)"

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", UA)
        c.connectTimeout = 15_000
        c.readTimeout = 20_000
        if (c.responseCode !in 200..299) throw java.io.IOException("HTTP ${c.responseCode}")
        return c.inputStream.bufferedReader().use { it.readText() }
    }

    /** بحث عن مدينة في أي مكان في العالم */
    fun search(q: String): List<CityResult> {
        val url = "https://nominatim.openstreetmap.org/search?format=json&addressdetails=1&limit=12&accept-language=ar&q=" +
            URLEncoder.encode(q, "UTF-8")
        val arr = JSONArray(get(url))
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val addr = o.optJSONObject("address")
            val name = o.optString("name").ifBlank { o.optString("display_name").substringBefore(",") }
            CityResult(
                name = name,
                detail = o.optString("display_name"),
                lat = o.getDouble("lat"),
                lng = o.getDouble("lon"),
                country = addr?.optString("country_code"),
            )
        }
    }

    /** اسم المكان من الإحداثيات */
    fun reverse(lat: Double, lng: Double): CityResult? = runCatching {
        val o = JSONObject(get("https://nominatim.openstreetmap.org/reverse?format=json&zoom=10&accept-language=ar&lat=$lat&lon=$lng"))
        val addr = o.optJSONObject("address")
        val name = listOf("city", "town", "village", "county", "state")
            .firstNotNullOfOrNull { k -> addr?.optString(k)?.takeIf { it.isNotBlank() } }
            ?: o.optString("name").ifBlank { "موقعي" }
        CityResult(name, o.optString("display_name"), lat, lng, addr?.optString("country_code"))
    }.getOrNull()

    /** المنطقة الزمنية لإحداثيات (بخدمتين احتياطيتين) */
    fun timezone(lat: Double, lng: Double): String? {
        runCatching {
            val o = JSONObject(get("https://timeapi.io/api/TimeZone/coordinate?latitude=$lat&longitude=$lng"))
            o.optString("timeZone").takeIf { it.isNotBlank() }?.let { return it }
        }
        runCatching {
            val o = JSONObject(get("https://api.geotimezone.com/public/timezone?latitude=$lat&longitude=$lng"))
            o.optString("iana_timezone").takeIf { it.isNotBlank() }?.let { return it }
        }
        return null
    }
}
