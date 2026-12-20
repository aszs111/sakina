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
}
