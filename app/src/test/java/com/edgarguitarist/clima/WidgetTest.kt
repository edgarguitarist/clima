package com.edgarguitarist.clima

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class WidgetTest {
    @Test fun fondoSegunTiempoYHora() {
        assertEquals(R.drawable.widget_dia_despejado, fondoWidget(0, true))
        assertEquals(R.drawable.widget_dia_despejado, fondoWidget(2, true))
        assertEquals(R.drawable.widget_dia_nublado, fondoWidget(3, true))
        assertEquals(R.drawable.widget_dia_nublado, fondoWidget(45, true))
        assertEquals(R.drawable.widget_lluvia, fondoWidget(61, true))
        assertEquals(R.drawable.widget_lluvia, fondoWidget(95, true))
        assertEquals(R.drawable.widget_noche_despejada, fondoWidget(1, false))
        assertEquals(R.drawable.widget_noche_nublada, fondoWidget(3, false))
        assertEquals(R.drawable.widget_noche_nublada, fondoWidget(63, false))
    }

    private fun h(hh: String) = Hora("2026-12-18T$hh:00", 27.0, 29.0, 10, 0.0, 2, 50)

    @Test fun proximasHorasSaltaLaEnCurso() {
        val horas = listOf("09", "10", "11", "12", "13", "14", "15").map(::h)
        val r = proximasHoras(horas, LocalDateTime.of(2026, 12, 18, 9, 42), 5)
        assertEquals(listOf("10", "11", "12", "13", "14"), r.map { it.hora.substring(11, 13) })
    }

    @Test fun cacheViejaDaMenosHoras() =
        assertEquals(1, proximasHoras(listOf("09", "10", "11").map(::h), LocalDateTime.of(2026, 12, 18, 10, 5), 5).size)

    private val dias = listOf(Dia("2026-12-18", 0, 31.0, 23.0, 33.0, 24.0, 0.0, 0, "2026-12-18T06:10", "2026-12-18T18:25", 9.0))

    @Test fun diaYNocheSegunSol() {
        assertTrue(esDeDia("2026-12-18T12:00", dias))
        assertFalse(esDeDia("2026-12-18T19:00", dias))
        assertFalse(esDeDia("2026-12-18T05:00", dias))
        assertTrue(esDeDia("2026-12-20T03:00", dias)) // día sin datos: se supone de día
    }

    @Test fun actualizadoHoyMuestraHora() =
        assertEquals("09:42", textoActualizado(LocalDateTime.of(2026, 12, 18, 9, 42), LocalDateTime.of(2026, 12, 18, 15, 0)))

    @Test fun actualizadoOtroDiaMuestraFecha() =
        assertEquals("17 dic", textoActualizado(LocalDateTime.of(2026, 12, 17, 22, 0), LocalDateTime.of(2026, 12, 18, 8, 0)))
}
