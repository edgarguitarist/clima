package com.edgarguitarist.clima

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDateTime
import kotlin.math.ln

// Estaciones automáticas del INAMHI (API interna del visor inamhi.gob.ec/info: sin key, sin documentación, puede
// cambiar sin aviso). Miden la lluvia de cada hora a pocos km de casa: para «¿llueve aquí?» son mejores que el METAR
// del aeropuerto, que sigue de respaldo y aporta las nubes.

data class EstacionInamhi(val codigo: String, val nombre: String, val id: Int, val lat: Double, val lon: Double)

// Las que tenían datos del día el 18-dic-2026. Las de EMAPAG-Interagua figuran operativas pero sus datos tienen años.
val ESTACIONES_INAMHI = listOf(
    EstacionInamhi("M5133", "Durán", 63783, -2.1695, -79.8334),
    EstacionInamhi("M5132", "Monte Bello", 63806, -2.089127, -79.940452),
    EstacionInamhi("M5305", "Guayaquil", 66963, -2.176129, -79.898617), // solo lluvia
    EstacionInamhi("M1253", "Puerto Hondo", 63802, -2.1925, -80.02417),
    EstacionInamhi("M5306", "Samborondón", 66964, -1.996002, -79.832825), // solo lluvia
)

private const val LLUVIA = "017140801h" // mm en la hora
private const val TEMP = "029030401h"
private const val HUMEDAD = "009010401h"
private const val VIGENCIA_INAMHI_SEG = 3 * 3600

/** Las estaciones a menos de 20 km, de la más cercana a la más lejana. */
fun cercanasInamhi(lat: Double, lon: Double) = ESTACIONES_INAMHI
    .map { it to distanciaKm(lat, lon, it.lat, it.lon) }.filter { it.second <= 20.0 }.sortedBy { it.second }

/**
 * El último dato de cada variable, si es de hace menos de 3 h. El rango de fechas de la API no siempre filtra
 * (devuelve las últimas 720 horas, a veces de 2022): se busca el más reciente por fecha. Pura.
 */
fun ultimosInamhi(arr: JSONArray, ahoraSeg: Long): Map<String, Pair<Long, Double>> = buildMap {
    for (i in 0 until arr.length()) {
        val v = arr.getJSONObject(i)
        val d = v.optJSONArray("data") ?: continue
        (0 until d.length()).mapNotNull { k ->
            runCatching { d.getJSONObject(k).let { Instant.parse(it.getString("fecha_toma_dato")).epochSecond to it.getDouble("valor") } }.getOrNull()
        }.maxByOrNull { it.first }?.takeIf { ahoraSeg - it.first <= VIGENCIA_INAMHI_SEG }?.let { put(v.optString("nemonico"), it) }
    }
}

/** Lo que se guarda con el pronóstico. Null si no hay lluvia reciente: sin ella la estación no dice si llueve. */
fun jsonInamhi(e: EstacionInamhi, distKm: Double, u: Map<String, Pair<Long, Double>>): JSONObject? {
    val (obs, mm) = u[LLUVIA] ?: return null
    return JSONObject().put("nombre", "INAMHI ${e.nombre}").put("obs", obs).put("distKm", distKm).put("lluviaMm", mm).apply {
        u[TEMP]?.let { put("temp", it.second) }
        u[HUMEDAD]?.let { put("humedad", it.second) }
    }
}

fun leerInamhi(o: JSONObject): Estacion {
    val mm = o.getDouble("lluviaMm")
    val temp = o.optDouble("temp").takeUnless { it.isNaN() }
    val hum = o.optDouble("humedad").takeUnless { it.isNaN() || it <= 0 }
    // Rocío por Magnus inversa: corregir() vuelve a sacar la humedad de él.
    val rocio = if (temp != null && hum != null) {
        val g = ln(hum.coerceAtMost(100.0) / 100) + 17.625 * temp / (243.04 + temp)
        243.04 * g / (17.625 - g)
    } else null
    // Intensidad en el formato del METAR para reutilizar codigoEstacion(). Las nubes no las mide: "" (desconocidas).
    val tiempo = when {
        mm < 0.1 -> ""
        mm < 0.5 -> "-DZ"
        mm < 2.5 -> "-RA"
        mm < 7.6 -> "RA"
        else -> "+RA"
    }
    return Estacion(o.getString("nombre"), o.getLong("obs"), o.getDouble("distKm"), mm >= 0.1, tiempo, "", temp, rocio, mm)
}

/**
 * Lo observado que manda en el «ahora»: la estación INAMHI (lluvia de la última hora a pocos km, temperatura y
 * humedad) con las nubes del METAR; si la INAMHI no mide temperatura, la del aeropuerto. Sin INAMHI, el METAR.
 */
// El INAMHI llega con 1-2 h de retraso: si el aeropuerto ve lluvia, hay lluvia (un «seco» de hace 2 h no la desmiente),
// y la temperatura es la del dato más reciente de los dos (por la mañana, 2 h son varios grados).
fun combinar(inamhi: Estacion?, metar: Estacion?): Estacion? {
    if (inamhi == null) return metar
    val tempMetar = metar?.temp != null && (inamhi.temp == null || metar.obs > inamhi.obs)
    return inamhi.copy(
        nubes = metar?.nubes ?: "",
        llueve = inamhi.llueve || metar?.llueve == true,
        temp = if (tempMetar) metar!!.temp else inamhi.temp,
        rocio = if (tempMetar) metar!!.rocio else inamhi.rocio,
    )
}

/** Bloqueante. La estación más cercana a menos de 20 km con datos de hace menos de 3 h, o null. */
fun observarInamhi(lat: Double, lon: Double): JSONObject? {
    // Solo las 2 más cercanas: el pronóstico espera a esto y cada intento puede tardar.
    for ((e, d) in cercanasInamhi(lat, lon).take(2)) {
        val ahora = Instant.now()
        // Solo 3 variables: la API manda 720 horas de cada una. Viento no: en Durán el anemómetro marca 0 siempre.
        val cuerpo = JSONObject().put("id_estacion", e.id).put("table_names", JSONArray(listOf(HUMEDAD, TEMP, LLUVIA)))
            .put("start_date", ahora.minusSeconds(6 * 3600L).toString()).put("end_date", ahora.toString()).toString()
        val url = "https://inamhi.gob.ec/api_rest/station_data_hourly/data"
        // A veces responde 502: un reintento corto y, si no, la siguiente estación.
        val r = runCatching { post(url, cuerpo) }.getOrNull()
            ?: run { Thread.sleep(1_500); runCatching { post(url, cuerpo) }.getOrNull() }
            ?: continue
        jsonInamhi(e, d, runCatching { ultimosInamhi(JSONArray(r), ahora.epochSecond) }.getOrDefault(emptyMap()))?.let { return it }
    }
    return null
}

private fun post(url: String, cuerpo: String): String? {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = 8_000
    c.readTimeout = 15_000
    c.requestMethod = "POST"
    c.doOutput = true
    c.setRequestProperty("Content-Type", "application/json")
    return try {
        c.outputStream.use { it.write(cuerpo.toByteArray()) }
        if (c.responseCode != 200) null else c.inputStream.bufferedReader().use { it.readText() }
    } finally {
        c.disconnect()
    }
}

// --- Pronóstico oficial del día (25 localidades del país, sin Durán: se usa Guayaquil) ---

/** La localidad del pronóstico oficial a menos de 30 km. Pura. */
fun elegirOficial(arr: JSONArray, lat: Double, lon: Double): JSONObject? =
    (0 until arr.length()).map { arr.getJSONObject(it) }
        .map { it to distanciaKm(lat, lon, it.optDouble("latitude"), it.optDouble("longitude")) }
        .filter { it.second <= 30.0 }.minByOrNull { it.second }?.first

/** «Pronóstico INAMHI hoy en Guayaquil: 25–30,5° · tarde: lluvia». Null si no es de hoy. */
fun textoOficial(o: JSONObject, ahora: LocalDateTime): String? {
    if (o.optString("date") != ahora.toLocalDate().toString()) return null
    fun g(k: String) = o.optString(k).toDoubleOrNull()?.let { if (it % 1 == 0.0) "%.0f".format(it) else "%.1f".format(it) } ?: "?"
    val h = "%02d".format(ahora.hour)
    // Las horas vienen con un desfase raro (-05:19): se comparan solo las horas locales del texto.
    val periodo = o.optJSONArray("forecast")?.let { f -> (0 until f.length()).map { f.getJSONObject(it) } }
        ?.firstOrNull { it.optString("period_start").drop(11).take(2) <= h && h <= it.optString("period_end").drop(11).take(2) }
    val ahoraTxt = periodo?.let { " · ${it.optString("period_name").lowercase()}: ${it.optString("condition_description").lowercase()}" } ?: ""
    return "Pronóstico INAMHI hoy en ${o.optString("locality_name")}: ${g("min_temperature")}–${g("max_temperature")}°$ahoraTxt"
}

/** Bloqueante. Null si no responde o no hay localidad cerca. */
fun descargarOficial(lat: Double, lon: Double): JSONObject? = runCatching {
    val c = URL("https://inamhi.gob.ec/api_pronos/forecast/daily_forecast/list_by_date_now/").openConnection() as HttpURLConnection
    c.connectTimeout = 8_000
    c.readTimeout = 10_000
    try {
        if (c.responseCode != 200) return@runCatching null
        elegirOficial(JSONArray(c.inputStream.bufferedReader().use { it.readText() }), lat, lon)
    } finally {
        c.disconnect()
    }
}.getOrNull()
