package com.safestep.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

// Harita ve rota katmanları Android konum nesnelerine ihtiyaç duymaz.
data class Point(val latitude: Double, val longitude: Double) {
    init {
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0)
    }
}

data class Weather(val celsius: Double, val rainMm: Double, val humidity: Int, val time: Instant,
    val night: Boolean? = null, val past: List<Hour> = emptyList()) {
    init {
        require(celsius.isFinite() && rainMm.isFinite() && rainMm >= 0 && humidity in 0..100)
    }
}

data class Hour(val celsius: Double, val precipitation: Double)

enum class Level(val label: String) { LOW("Düşük"), MEDIUM("Orta"), HIGH("Yüksek") }

data class IceRisk(val score: Int, val reasons: List<String>) {
    val level = when {
        score >= 70 -> Level.HIGH
        score >= 35 -> Level.MEDIUM
        else -> Level.LOW
    }
}

// Bu puan olasılık değil, hava verilerine dayalı bir ön uyarıdır.
fun Weather.iceRisk(): IceRisk {
    val cold = when {
        celsius <= -2 -> 60
        celsius <= 0 -> 50
        celsius <= 2 -> 35
        celsius <= 4 -> 15
        else -> 0
    }
    // Ilık havada yalnızca yağış ve nem yüksek risk oluşturmamalı.
    val wet = if (celsius <= 4 && rainMm > 0) 25 else 0
    val damp = if (celsius <= 4 && humidity >= 85) 15 else 0
    val reasons = mutableListOf("Sıcaklık +$cold", "Yağış +$wet", "Nem +$damp")
    var total = cold + wet + damp
    // Son üç tamamlanmış saati kullan. Gece tek başına don göstergesi değildir.
    fun add(label: String, points: Int) {
        val extra = minOf(points, 100 - total)
        if (extra > 0) reasons.add("$label +$extra")
        total += extra
    }
    if (celsius <= 2 && past.any { it.precipitation > 0 }) add("Önceki yağış", 8)
    if (celsius <= 0 && past.any { it.celsius > 0 }) {
        add("Donma eşiği geçişi", 7)
        if (night == true && (rainMm > 0 || past.any { it.precipitation > 0 }))
            add("Gece yeniden donma ihtimali", 5)
    }
    return IceRisk(total, reasons)
}

data class RiskAtPoint(val point: Point, val weather: Weather, val risk: IceRisk)

interface RiskRepository {
    suspend fun current(point: Point): RiskAtPoint
}

internal fun parseWeather(body: String): Weather {
    val root = JSONObject(body)
    val data = root.getJSONObject("current")
    val time = data.getLong("time")
    val hourly = root.optJSONObject("hourly")
    val history = buildList {
        val times = hourly?.optJSONArray("time") ?: return@buildList
        val temps = hourly.optJSONArray("temperature_2m") ?: return@buildList
        val rain = hourly.optJSONArray("precipitation") ?: return@buildList
        for (i in 0 until times.length()) {
            val age = time - times.optLong(i, -1)
            val temp = temps.optDouble(i)
            val mm = rain.optDouble(i)
            if (age in 1L..10800L && temp.isFinite() && mm.isFinite() && mm >= 0)
                add(Hour(temp, mm))
        }
    }
    return Weather(
        data.getDouble("temperature_2m"), data.getDouble("precipitation"),
        data.getInt("relative_humidity_2m"), Instant.ofEpochSecond(time),
        when (data.optInt("is_day",-1)) { 0 -> true; 1 -> false; else -> null }, history
    )
}

class OpenMeteo : RiskRepository {
    override suspend fun current(point: Point) = withContext(Dispatchers.IO) {
        val url = URL("https://api.open-meteo.com/v1/forecast?latitude=${point.latitude}" +
            "&longitude=${point.longitude}&timeformat=unixtime" +
            "&current=temperature_2m,precipitation,relative_humidity_2m,is_day" +
            "&hourly=temperature_2m,precipitation&past_days=1&forecast_days=1")
        val request = url.openConnection() as HttpURLConnection
        request.connectTimeout = 10000
        request.readTimeout = 10000
        try {
            val status = request.responseCode
            if (status !in 200..299) throw java.io.IOException("Open-Meteo HTTP $status")
            val weather = request.inputStream.bufferedReader().use { parseWeather(it.readText()) }
            RiskAtPoint(point, weather, weather.iceRisk())
        } finally {
            request.disconnect()
        }
    }
}

fun Weather.historyLabel(): String {
    val period = when (night) { true -> "Gece"; false -> "Gündüz"; null -> "Gün ışığı verisi yok" }
    return "$period · Önceki saatler: ${past.size}/3" +
        if (past.isEmpty()) " · Veri yok" else " · ${past.minOf { it.celsius }}…${past.maxOf { it.celsius }} °C · " +
            "%.1f mm".format(past.sumOf { it.precipitation })
}
