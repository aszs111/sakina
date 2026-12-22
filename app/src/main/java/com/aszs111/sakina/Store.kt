package com.aszs111.sakina

import android.app.NotificationManager
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Mosque(
    val id: String,
    val name: String,
    val lat: Double,
    val lng: Double,
    val radius: Int,
    val enabled: Boolean = true,
)

/** حفظ المساجد والإعدادات والحالة في SharedPreferences */
object Store {
    private const val PREFS = "sakina"

    private fun sp(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ---------- المساجد ----------
    fun mosques(c: Context): List<Mosque> {
        val arr = runCatching { JSONArray(sp(c).getString("mosques", "[]")) }.getOrElse { JSONArray() }
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Mosque(
                id = o.getString("id"),
                name = o.getString("name"),
                lat = o.getDouble("lat"),
                lng = o.getDouble("lng"),
                radius = o.getInt("radius"),
                enabled = o.optBoolean("enabled", true),
            )
        }
    }

    fun saveMosques(c: Context, list: List<Mosque>) {
        val arr = JSONArray()
        list.forEach { m ->
            arr.put(
                JSONObject()
                    .put("id", m.id)
                    .put("name", m.name)
                    .put("lat", m.lat)
                    .put("lng", m.lng)
                    .put("radius", m.radius)
                    .put("enabled", m.enabled)
            )
        }
        sp(c).edit().putString("mosques", arr.toString()).apply()
    }

    // ---------- الإعدادات ----------
    fun isEnabled(c: Context) = sp(c).getBoolean("enabled", true)
    fun setEnabled(c: Context, v: Boolean) = sp(c).edit().putBoolean("enabled", v).apply()

    /** مهلة الإشعار قبل الصمت بالثواني (0 = فوري) */
    fun delaySec(c: Context) = sp(c).getInt("delay", 10)
    fun setDelaySec(c: Context, v: Int) = sp(c).edit().putInt("delay", v).apply()

    fun precise(c: Context) = sp(c).getBoolean("precise", false)
    fun setPrecise(c: Context, v: Boolean) = sp(c).edit().putBoolean("precise", v).apply()

    // ---------- الحالة ----------
    fun inside(c: Context): Set<String> = sp(c).getStringSet("inside", emptySet())!!.toSet()
    fun setInside(c: Context, v: Set<String>) = sp(c).edit().putStringSet("inside", HashSet(v)).commit()

    fun skipped(c: Context): Set<String> = sp(c).getStringSet("skipped", emptySet())!!.toSet()
    fun setSkipped(c: Context, v: Set<String>) = sp(c).edit().putStringSet("skipped", HashSet(v)).commit()

    fun silencedByApp(c: Context) = sp(c).getBoolean("silenced", false)
    fun setSilencedByApp(c: Context, v: Boolean) = sp(c).edit().putBoolean("silenced", v).commit()

    fun prevFilter(c: Context) = sp(c).getInt("prevFilter", NotificationManager.INTERRUPTION_FILTER_ALL)
    fun setPrevFilter(c: Context, v: Int) = sp(c).edit().putInt("prevFilter", v).commit()

    fun lastLat(c: Context): Double? =
        if (sp(c).contains("lastLat")) sp(c).getFloat("lastLat", 0f).toDouble() else null
    fun lastLng(c: Context): Double? =
        if (sp(c).contains("lastLng")) sp(c).getFloat("lastLng", 0f).toDouble() else null
    fun setLast(c: Context, lat: Double, lng: Double) =
        sp(c).edit().putFloat("lastLat", lat.toFloat()).putFloat("lastLng", lng.toFloat()).apply()

    // ---------- المدينة ومواقيت الصلاة ----------
    fun cityName(c: Context): String? = sp(c).getString("cityName", null)
    fun cityLat(c: Context): Double? = sp(c).getString("cityLat", null)?.toDoubleOrNull()
    fun cityLng(c: Context): Double? = sp(c).getString("cityLng", null)?.toDoubleOrNull()
    fun cityTz(c: Context): String? = sp(c).getString("cityTz", null)
    fun setCity(c: Context, name: String, lat: Double, lng: Double, tz: String) =
        sp(c).edit()
            .putString("cityName", name)
            .putString("cityLat", lat.toString())
            .putString("cityLng", lng.toString())
            .putString("cityTz", tz)
            .commit()

    fun method(c: Context): String = sp(c).getString("method", "UMM_AL_QURA")!!
    fun setMethod(c: Context, v: String) = sp(c).edit().putString("method", v).commit()

    fun hanafi(c: Context) = sp(c).getBoolean("hanafi", false)
    fun setHanafi(c: Context, v: Boolean) = sp(c).edit().putBoolean("hanafi", v).commit()

    // ---------- التنبيهات ----------
    fun alertsOn(c: Context) = sp(c).getBoolean("alertsOn", true)
    fun setAlertsOn(c: Context, v: Boolean) = sp(c).edit().putBoolean("alertsOn", v).commit()

    fun alertPrayers(c: Context): Set<String> =
        sp(c).getStringSet("alertPrayers", setOf("fajr", "dhuhr", "asr", "maghrib", "isha"))!!.toSet()
    fun setAlertPrayers(c: Context, v: Set<String>) = sp(c).edit().putStringSet("alertPrayers", HashSet(v)).commit()

    /** الدقائق قبل الصلاة التي يُطلق فيها البيب */
    fun preMinutes(c: Context): List<Int> =
        sp(c).getStringSet("preMinutes", setOf("10"))!!.mapNotNull { it.toIntOrNull() }.filter { it in 1..180 }.sortedDescending()
    fun setPreMinutes(c: Context, v: Collection<Int>) =
        sp(c).edit().putStringSet("preMinutes", HashSet(v.map { it.toString() })).commit()

    fun atTime(c: Context) = sp(c).getBoolean("atTime", true)
    fun setAtTime(c: Context, v: Boolean) = sp(c).edit().putBoolean("atTime", v).commit()

    fun beepInSilent(c: Context) = sp(c).getBoolean("beepInSilent", false)
    fun setBeepInSilent(c: Context, v: Boolean) = sp(c).edit().putBoolean("beepInSilent", v).commit()

    fun lastAlert(c: Context) = sp(c).getLong("lastAlert", 0L)
    fun setLastAlert(c: Context, v: Long) = sp(c).edit().putLong("lastAlert", v).commit()

    fun nextAlertAt(c: Context) = sp(c).getLong("nextAlertAt", 0L)
    fun nextAlertText(c: Context) = sp(c).getString("nextAlertText", "") ?: ""
    fun setNextAlert(c: Context, t: Long, text: String) =
        sp(c).edit().putLong("nextAlertAt", t).putString("nextAlertText", text).apply()

    fun lastFiredAt(c: Context) = sp(c).getLong("lastFiredAt", 0L)
    fun lastFiredText(c: Context) = sp(c).getString("lastFiredText", "") ?: ""
    fun setLastFired(c: Context, t: Long, text: String) =
        sp(c).edit().putLong("lastFiredAt", t).putString("lastFiredText", text).apply()

    /** تحديث المدينة تلقائيًا حسب الموقع (مفعّل افتراضيًا) */
    fun autoCity(c: Context) = sp(c).getBoolean("autoCity", true)
    fun setAutoCity(c: Context, v: Boolean) = sp(c).edit().putBoolean("autoCity", v).commit()

    fun cityCountry(c: Context): String? = sp(c).getString("cityCountry", null)
    fun setCityCountry(c: Context, v: String?) = sp(c).edit().putString("cityCountry", v).commit()

    fun prevRinger(c: Context) = sp(c).getInt("prevRinger", android.media.AudioManager.RINGER_MODE_NORMAL)
    fun setPrevRinger(c: Context, v: Int) = sp(c).edit().putInt("prevRinger", v).commit()

    fun mutedStreams(c: Context): Set<String> = sp(c).getStringSet("mutedStreams", emptySet())!!.toSet()
    fun setMutedStreams(c: Context, v: Set<String>) = sp(c).edit().putStringSet("mutedStreams", HashSet(v)).commit()

    // ---------- تنبيه الورد (مثاني) ----------
    fun wirdOn(c: Context) = sp(c).getBoolean("wirdOn", false)
    fun setWirdOn(c: Context, v: Boolean) = sp(c).edit().putBoolean("wirdOn", v).commit()
    /** "time" وقت محدد، أو "prayer" بعد صلاة */
    fun wirdMode(c: Context): String = sp(c).getString("wirdMode", "prayer")!!
    fun setWirdMode(c: Context, v: String) = sp(c).edit().putString("wirdMode", v).commit()
    fun wirdHour(c: Context) = sp(c).getInt("wirdHour", 21)
    fun wirdMinute(c: Context) = sp(c).getInt("wirdMinute", 0)
    fun setWirdTime(c: Context, h: Int, m: Int) = sp(c).edit().putInt("wirdHour", h).putInt("wirdMinute", m).commit()
    fun wirdPrayer(c: Context): String = sp(c).getString("wirdPrayer", "fajr")!!
    fun setWirdPrayer(c: Context, v: String) = sp(c).edit().putString("wirdPrayer", v).commit()
    fun wirdOffset(c: Context) = sp(c).getInt("wirdOffset", 15)
    fun setWirdOffset(c: Context, v: Int) = sp(c).edit().putInt("wirdOffset", v).commit()

    // ---------- أذكار ما بعد الصلاة (سبحة) ----------
    fun adhkarOn(c: Context) = sp(c).getBoolean("adhkarOn", false)
    fun setAdhkarOn(c: Context, v: Boolean) = sp(c).edit().putBoolean("adhkarOn", v).commit()
    /** الدقائق بعد الأذان (الإقامة + الصلاة) */
    fun adhkarOffset(c: Context) = sp(c).getInt("adhkarOffset", 25)
    fun setAdhkarOffset(c: Context, v: Int) = sp(c).edit().putInt("adhkarOffset", v).commit()

    fun tipsSeen(c: Context) = sp(c).getBoolean("tipsSeen", false)
    fun setTipsSeen(c: Context) = sp(c).edit().putBoolean("tipsSeen", true).apply()

    // ---------- الحساب المخصص والتعديلات ----------
    /** لا تُغيَّر الطريقة تلقائيًا (بتغيّر الدولة) إذا اختار المستخدم «مخصص» */
    fun setMethodAuto(c: Context, v: String) { if (method(c) != "CUSTOM") setMethod(c, v) }

    fun fajrAngle(c: Context) = sp(c).getFloat("fajrAngle", 18.5f)
    fun setFajrAngle(c: Context, v: Float) = sp(c).edit().putFloat("fajrAngle", v).commit()
    /** "min" بالدقائق بعد المغرب، أو "angle" بالزاوية */
    fun ishaMode(c: Context): String = sp(c).getString("ishaMode", "min")!!
    fun setIshaMode(c: Context, v: String) = sp(c).edit().putString("ishaMode", v).commit()
    fun ishaMin(c: Context) = sp(c).getInt("ishaMin", 90)
    fun setIshaMin(c: Context, v: Int) = sp(c).edit().putInt("ishaMin", v).commit()
    fun ishaAngle(c: Context) = sp(c).getFloat("ishaAngle", 17f)
    fun setIshaAngle(c: Context, v: Float) = sp(c).edit().putFloat("ishaAngle", v).commit()
    fun ramadan120(c: Context) = sp(c).getBoolean("ramadan120", true)
    fun setRamadan120(c: Context, v: Boolean) = sp(c).edit().putBoolean("ramadan120", v).commit()

    /** تعديل يدوي بالدقائق لكل وقت */
    fun adj(c: Context, key: String) = sp(c).getInt("adj_$key", 0)
    fun setAdj(c: Context, key: String, v: Int) = sp(c).edit().putInt("adj_$key", v).commit()

    /** "middle" منتصف الليل، "seventh" سُبع الليل، "twilight" بزاوية الشفق */
    fun highLat(c: Context): String = sp(c).getString("highLat", "middle")!!
    fun setHighLat(c: Context, v: String) = sp(c).edit().putString("highLat", v).commit()

    fun showExtras(c: Context) = sp(c).getBoolean("showExtras", false)
    fun setShowExtras(c: Context, v: Boolean) = sp(c).edit().putBoolean("showExtras", v).commit()
    /** الضحى: 0 = بارتفاع الشمس ٤٫٥°، وإلا عدد الدقائق بعد الشروق */
    fun duhaMin(c: Context) = sp(c).getInt("duhaMin", 0)
    fun setDuhaMin(c: Context, v: Int) = sp(c).edit().putInt("duhaMin", v).commit()

    // ---------- الصمت عند دخول الوقت ----------
    fun tsOn(c: Context) = sp(c).getBoolean("tsOn", false)
    fun setTsOn(c: Context, v: Boolean) = sp(c).edit().putBoolean("tsOn", v).commit()
    /** مدة الصمت بالدقائق لكل صلاة (٠ = لا صمت لهذه الصلاة) */
    fun tsMin(c: Context, key: String) = sp(c).getInt("tsMin_$key", 15)
    fun setTsMin(c: Context, key: String, v: Int) = sp(c).edit().putInt("tsMin_$key", v).commit()
    fun tsActive(c: Context) = sp(c).getBoolean("tsActive", false)
    fun tsUntil(c: Context) = sp(c).getLong("tsUntil", 0L)
    fun setTsActive(c: Context, v: Boolean, until: Long, name: String) =
        sp(c).edit().putBoolean("tsActive", v).putLong("tsUntil", until).putString("tsName", name).commit()

    // ---------- الكسوف والخسوف ----------
    fun eclAlerts(c: Context) = sp(c).getBoolean("eclAlerts", true)
    fun setEclAlerts(c: Context, v: Boolean) = sp(c).edit().putBoolean("eclAlerts", v).commit()

    /** عدد التنبيهات التي أيقظ النظام التطبيق لها متأخرًا دقيقتين فأكثر */
    fun lateCount(c: Context) = sp(c).getInt("lateCount", 0)
    fun setLateCount(c: Context, v: Int) = sp(c).edit().putInt("lateCount", v).apply()
}
