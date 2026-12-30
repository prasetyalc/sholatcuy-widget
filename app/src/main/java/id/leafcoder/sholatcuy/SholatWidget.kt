package id.leafcoder.sholatcuy

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.icu.util.IslamicCalendar
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import kotlin.concurrent.thread
import android.os.Build
import android.os.SystemClock
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.*

// Lokasi default Tangerang, diganti otomatis oleh lokasi HP
var LAT = -6.178
var LON = 106.630
var TZ = 7.0

// Ambil lokasi terakhir HP (jika diizinkan), simpan, lalu kembalikan nama daerahnya
fun loadLocation(context: Context): String {
    val prefs = context.getSharedPreferences("lokasi", Context.MODE_PRIVATE)
    try {
        val manager = context.getSystemService(LocationManager::class.java)
        manager.getProviders(true).mapNotNull { manager.getLastKnownLocation(it) }
            .maxByOrNull { it.time }?.let { save(context, it) }
    } catch (_: SecurityException) { }
    LAT = prefs.getFloat("lat", -6.178f).toDouble()
    LON = prefs.getFloat("lon", 106.630f).toDouble()
    val key = "%.2f,%.2f".format(Locale.US, LAT, LON)
    if (prefs.contains("lat") && prefs.getString("key", "") != key) {
        try {
            @Suppress("DEPRECATION")
            val a = Geocoder(context, Locale("id", "ID")).getFromLocation(LAT, LON, 1)?.firstOrNull()
            val name = listOfNotNull(a?.subLocality, a?.locality ?: a?.subAdminArea).joinToString(", ")
            if (name.isNotEmpty()) prefs.edit().putString("name", name).putString("key", key).apply()
        } catch (_: Exception) { }
    }
    return when {
        !prefs.contains("lat") -> "Tangerang"
        prefs.getString("key", "") == key -> prefs.getString("name", "") ?: ""
        else -> "Lokasi saya ($key)"
    }
}

fun save(context: Context, location: Location) {
    context.getSharedPreferences("lokasi", Context.MODE_PRIVATE).edit()
        .putFloat("lat", location.latitude.toFloat())
        .putFloat("lon", location.longitude.toFloat()).apply()
}

private fun s(a: Double) = sin(Math.toRadians(a))
private fun c(a: Double) = cos(Math.toRadians(a))

// Menit sejak tengah malam: Imsak, Subuh, Terbit, Dhuha, Dzuhur, Ashar, Maghrib, Isya
fun times(day: Calendar): IntArray {
    val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
    utc.clear()
    utc.set(day[Calendar.YEAR], day[Calendar.MONTH], day[Calendar.DAY_OF_MONTH])
    val n = utc.timeInMillis / 86400000.0 - 10957.5 + 0.5 - LON / 360
    val g = 357.529 + 0.98560028 * n
    val q = 280.459 + 0.98564736 * n
    val l = q + 1.915 * s(g) + 0.020 * s(2 * g)
    val e = 23.439 - 0.00000036 * n
    val ra = Math.toDegrees(atan2(c(e) * s(l), c(l))) / 15
    val dec = Math.toDegrees(asin(s(e) * s(l)))
    val eqt = ((q / 15 - ra) % 24 + 36) % 24 - 12
    val noon = 12 + TZ - LON / 15 - eqt
    fun t(a: Double) = Math.toDegrees(acos((-s(a) - s(dec) * s(LAT)) / (c(dec) * c(LAT)))) / 15
    val asr = Math.toDegrees(atan(1 / (1 + tan(Math.toRadians(abs(LAT - dec))))))
    fun up(h: Double) = ceil(h * 60).toInt() + 2
    val subuh = up(noon - t(20.0))
    return intArrayOf(subuh - 10, subuh, floor((noon - t(0.833)) * 60).toInt() - 2,
        up(noon - t(-4.5)), up(noon), up(noon + t(-asr)), up(noon + t(0.833)), up(noon + t(18.0)))
}

class SholatWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        thread {
            try { refresh(context.applicationContext) } finally { result.finish() }
        }
    }

    private fun refresh(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, SholatWidget::class.java))
        if (ids.isEmpty()) return

        val place = loadLocation(context)
        val zone = TimeZone.getDefault()
        TZ = zone.getOffset(System.currentTimeMillis()) / 3600000.0
        val label = when (TZ) { 7.0 -> "WIB"; 8.0 -> "WITA"; 9.0 -> "WIT"; else -> "" }
        val now = Calendar.getInstance(zone)
        val midnight = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        fun at(minutes: Int) = midnight.timeInMillis + minutes * 60000L

        val today = times(now)
        val names = arrayOf("🌌 Imsak", "🌄 Subuh", "", "", "☀️ Dzuhur", "⛅ Ashar", "🌇 Maghrib", "🌙 Isya")
        var i = intArrayOf(0, 1, 4, 5, 6, 7).firstOrNull { at(today[it]) > now.timeInMillis } ?: -1
        var target: Long
        if (i >= 0) target = at(today[i]) else {
            i = 0
            val tomorrow = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
            target = at(1440 + times(tomorrow)[0])
        }
        val clock = SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = zone }

        val minute = now[Calendar.HOUR_OF_DAY] * 60 + now[Calendar.MINUTE]
        val background = when (minute) {
            in 240 until 660 -> R.drawable.bg_pagi
            in 660 until 900 -> R.drawable.bg_siang
            in 900 until 1110 -> R.drawable.bg_sore
            else -> R.drawable.bg_malam
        }

        val masehi = SimpleDateFormat("EEE, d MMM yyyy", Locale("id", "ID")).apply { timeZone = zone }
        val hijri = IslamicCalendar(android.icu.util.TimeZone.getTimeZone(zone.id))
        hijri.calculationType = IslamicCalendar.CalculationType.ISLAMIC_UMALQURA
        hijri.timeInMillis = now.timeInMillis
        val bulan = "Muharram,Safar,Rabiulawal,Rabiulakhir,Jumadilawal,Jumadilakhir,Rajab,Syakban,Ramadan,Syawal,Zulkaidah,Zulhijah".split(",")

        val views = RemoteViews(context.packageName, R.layout.widget)
        views.setInt(R.id.root, "setBackgroundResource", background)
        views.setTextViewText(R.id.title, "⏳ Menuju ${names[i]} (${clock.format(Date(target))} $label)")
        views.setChronometerCountDown(R.id.count, true)
        views.setChronometer(R.id.count,
            SystemClock.elapsedRealtime() + target - System.currentTimeMillis(), null, true)
        views.setTextViewText(R.id.date, "${masehi.format(now.time)} · " +
            "${hijri.get(android.icu.util.Calendar.DAY_OF_MONTH)} ${bulan[hijri.get(android.icu.util.Calendar.MONTH)]} " +
            "${hijri.get(android.icu.util.Calendar.YEAR)} H\n📍 $place")
        views.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(context, 0,
            Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        manager.updateAppWidget(ids, views)

        // Jadwalkan pembaruan pada waktu sholat atau pergantian latar terdekat
        val edge = intArrayOf(240, 660, 900, 1110, 1680).map { at(it) }.first { it > now.timeInMillis }
        val next = min(target, edge) + 1000
        val pending = PendingIntent.getBroadcast(context, 1,
            Intent(context, SholatWidget::class.java).setAction("id.leafcoder.sholatcuy.TICK"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val alarm = context.getSystemService(AlarmManager::class.java)
        if (Build.VERSION.SDK_INT < 31 || alarm.canScheduleExactAlarms())
            alarm.setExactAndAllowWhileIdle(AlarmManager.RTC, next, pending)
        else alarm.setAndAllowWhileIdle(AlarmManager.RTC, next, pending)
    }
}
