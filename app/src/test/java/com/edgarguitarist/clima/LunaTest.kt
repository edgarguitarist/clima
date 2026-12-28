package com.edgarguitarist.clima

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs

class LunaTest {
    private val gye = ZoneId.of("America/Guayaquil")
    private fun t(a: Int, m: Int, d: Int, h: Int = 12, min: Int = 0, z: ZoneId = gye) = ZonedDateTime.of(a, m, d, h, min, 0, 0, z)

    // Instantes en UTC calculados con PyEphem.
    @Test fun fasesAlMinuto() {
        val utc = ZoneId.of("UTC")
        listOf(
            Triple(0.0, t(2026, 8, 1), t(2026, 8, 12, 17, 37, utc)), // eclipse total de sol
            Triple(270.0, t(2026, 12, 28), t(2026, 12, 30, 18, 59, utc)),
            Triple(0.0, t(2026, 12, 28), t(2027, 1, 7, 20, 24, utc)),
            Triple(90.0, t(2026, 12, 28), t(2027, 1, 15, 20, 34, utc)),
            Triple(180.0, t(2026, 12, 28), t(2027, 1, 22, 12, 17, utc)),
        ).forEach { (angulo, desde, esperado) ->
            val f = proximaFase(angulo, desde)
            assertTrue("$esperado vs $f", abs(Duration.between(esperado, f).toMinutes()) <= 10)
        }
        assertEquals(72.0, iluminacion(t(2026, 12, 28)).toDouble(), 1.0)
    }

    @Test fun cicloDesdeHoy() {
        val c = cicloLunar(t(2026, 12, 28))
        assertEquals(listOf(5, 6, 7, 0, 1, 2, 3, 4), c.map { it.indice })
        assertEquals("Gibosa menguante", c[0].nombre)
    }

    // La llena del 28-ago-2026 04:18 UTC es el 27 a las 23:18 en Guayaquil: ese día entero es «Luna llena».
    @Test fun laFasePrincipalNombraSuDiaLocal() {
        assertEquals(listOf(3, 4, 5), listOf(26, 27, 28).map { cicloLunar(t(2026, 8, it, 9))[0].indice })
    }

    @Test fun siempreLasOchoEnOrden() {
        for (d in 0L..800L) {
            val c = cicloLunar(t(2026, 1, 1).plusDays(d))
            assertEquals((0..7).map { (c[0].indice + it) % 8 }, c.map { it.indice })
            assertTrue(c.zipWithNext().all { (a, b) -> a.desde.isBefore(b.desde) })
        }
    }
}
