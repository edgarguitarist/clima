package com.edgarguitarist.clima

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime

class InamhiTest {
    // Respuesta real del 18-dic-2026 05:40 UTC para M5133 Durán (recortada a las 2 últimas horas), con un dato de
    // 2022 agregado al final: la API a veces manda historial viejo y desordenado.
    private val duran = """[{"nemonico": "009010401h", "id_estacion": 63783, "data": [{"fecha_toma_dato": "2026-12-18T03:00:00Z", "valor": 100.0}, {"fecha_toma_dato": "2026-12-18T04:00:00Z", "valor": 100.0}]},
        {"nemonico": "029030401h", "id_estacion": 63783, "data": [{"fecha_toma_dato": "2026-12-18T03:00:00Z", "valor": 26.36}, {"fecha_toma_dato": "2026-12-18T04:00:00Z", "valor": 26.04}]},
        {"nemonico": "017140801h", "id_estacion": 63783, "data": [{"fecha_toma_dato": "2026-12-18T03:00:00Z", "valor": 3.0}, {"fecha_toma_dato": "2026-12-18T04:00:00Z", "valor": 4.5}, {"fecha_toma_dato": "2022-05-01T10:00:00Z", "valor": 0.0}]}]"""
    // M5305 Biodynamics Guayaquil: solo mide lluvia.
    private val biodynamics = """[{"nemonico": "029030401h", "id_estacion": 66963, "data": []}, {"nemonico": "017140801h", "id_estacion": 66963, "data": [{"fecha_toma_dato": "2026-12-18T04:00:00Z", "valor": 5.0}]}]"""
    private val t04 = Instant.parse("2026-12-18T04:00:00Z").epochSecond
    private val ahora = t04 + 100 * 60
    private val duranEst = ESTACIONES_INAMHI.first { it.codigo == "M5133" }
    private val actual = Actual("2026-12-17T23:00", 27.0, 30.0, 90, 25.0, 0.2, 51, 100, 1008.0, 2.0, 100.0, 8.0, 0.0, 20000.0, false)
    private val cuartos = listOf(Cuarto("2026-12-17T23:00", 0.2, 80))

    @Test fun parseaElUltimoDatoPorFecha() {
        val u = ultimosInamhi(JSONArray(duran), ahora)
        assertEquals(t04 to 4.5, u["017140801h"])
        assertEquals(26.04, u["029030401h"]!!.second, 0.0)
        val e = leerInamhi(jsonInamhi(duranEst, 2.0, u)!!)
        assertEquals("INAMHI Durán", e.nombre)
        assertTrue(e.llueve)
        assertEquals("RA", e.tiempo)
        assertEquals(100, humedadRelativa(e.temp!!, e.rocio!!))
        val txt = textoEstacion(e)
        assertTrue(txt, txt.startsWith("INAMHI Durán (a 2 km) · 4"))
        assertTrue(txt, txt.endsWith("mm en la última hora · 26° medidos"))
    }

    @Test fun descartaDatosDeMasDe3Horas() {
        assertTrue(ultimosInamhi(JSONArray(duran), t04 + 3 * 3600 + 1).isEmpty())
        assertNull(jsonInamhi(duranEst, 2.0, emptyMap()))
    }

    @Test fun soloLluviaTomaLaTemperaturaDelMetar() {
        val u = ultimosInamhi(JSONArray(biodynamics), ahora)
        assertEquals(setOf("017140801h"), u.keys)
        val i = leerInamhi(jsonInamhi(ESTACIONES_INAMHI.first { it.codigo == "M5305" }, 1.0, u)!!)
        val metar = Estacion("Guayaquil", 0, 4.0, false, "", "OVC", 25.0, 24.0)
        val c = combinar(i, metar)!!
        assertEquals(true, c.llueve); assertEquals(25.0, c.temp!!, 0.0); assertEquals("OVC", c.nubes); assertEquals(5.0, c.lluviaMm!!, 0.0)
        assertEquals(metar, combinar(null, metar))
    }

    @Test fun eligeLaMasCercanaAMenosDe20Km() {
        assertEquals("M5133", cercanasInamhi(-2.17, -79.83).first().first.codigo) // Durán
        assertEquals("M5305", cercanasInamhi(-2.1894, -79.8891).first().first.codigo) // centro de Guayaquil
        assertEquals("M5132", cercanasInamhi(-2.10, -79.93).first().first.codigo) // norte
        assertTrue(cercanasInamhi(-2.9, -79.0).isEmpty()) // Cuenca
    }

    @Test fun laInamhiSecaDesmienteLaLlovizna() {
        val seca = Estacion("INAMHI Durán", t04, 2.0, false, "", "", 26.0, 25.0, 0.0)
        val metar = Estacion("Guayaquil", 0, 9.0, false, "", "BKN")
        val (a, c, modelo) = corregir(actual, cuartos, combinar(seca, metar))
        assertEquals(2, a.codigo) // nubes del METAR
        assertEquals(0.0, c[0].lluvia, 0.0)
        assertEquals(51, modelo)
        assertEquals(26.0, a.temp, 0.0)
        // Sin METAR no se sabe cuántas nubes hay: nublado, no despejado.
        assertEquals(3, corregir(actual, cuartos, combinar(seca, null)).first.codigo)
    }

    @Test fun siElAeropuertoVeLluviaUnaInamhiSecaNoLaDesmiente() {
        // El INAMHI llega con 1-2 h de retraso: su «seco» puede ser de antes de que empezara a llover.
        val seca = Estacion("INAMHI Durán", t04, 2.0, false, "", "", 26.0, 25.0, 0.0)
        val metar = Estacion("Guayaquil", t04 + 7200, 9.0, true, "-RA", "BKN", 24.0, 23.0)
        val c = combinar(seca, metar)!!
        assertTrue(c.llueve)
        assertEquals(24.0, c.temp!!, 0.0) // la temperatura del dato más reciente
        assertEquals(51, corregir(actual, cuartos, c).first.codigo)
    }

    @Test fun lluviaMedidaSinLluviaDelModelo() {
        val e = leerInamhi(jsonInamhi(duranEst, 2.0, ultimosInamhi(JSONArray(duran), ahora))!!)
        assertEquals(63, corregir(actual.copy(lluvia = 0.0, codigo = 3), cuartos, combinar(e, null)).first.codigo)
    }

    // Respuesta real del pronóstico oficial (18-dic-2026), solo Guayaquil y recortada.
    private val oficial = """[{"min_temperature": "25", "max_temperature": "30.5", "date": "2026-12-18", "locality_name": "Guayaquil", "latitude": -2.1894128, "longitude": -79.8890662, "forecast": [{"period_name": "Madrugada", "condition_description": "Tormenta", "period_start": "2026-12-18T00:00:00-05:19", "period_end": "2026-12-18T05:59:59-05:19"}, {"period_name": "Mañana", "condition_description": "Lluvia y llovizna", "period_start": "2026-12-18T06:00:00-05:19", "period_end": "2026-12-18T11:59:59-05:19"}, {"period_name": "Tarde", "condition_description": "Lluvia", "period_start": "2026-12-18T12:00:00-05:19", "period_end": "2026-12-18T17:59:59-05:19"}, {"period_name": "Noche", "condition_description": "Lluvia", "period_start": "2026-12-18T18:00:00-05:19", "period_end": "2026-12-18T23:59:59-05:19"}]}]"""

    @Test fun pronosticoOficial() {
        val o = elegirOficial(JSONArray(oficial), -2.17, -79.83)!! // Durán usa Guayaquil
        val t = textoOficial(o, LocalDateTime.parse("2026-12-18T14:30"))!!
        assertTrue(t, t.startsWith("Pronóstico INAMHI hoy en Guayaquil: 25–30"))
        assertTrue(t, t.endsWith("° · tarde: lluvia"))
        assertTrue(textoOficial(o, LocalDateTime.parse("2026-12-18T08:00"))!!.endsWith("mañana: lluvia y llovizna"))
        assertNull(textoOficial(o, LocalDateTime.parse("2026-12-19T08:00"))) // de ayer
        assertNull(elegirOficial(JSONArray(oficial), -2.9, -79.0))
    }
}
