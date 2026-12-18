package com.edgarguitarist.clima

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LugaresTest {
    @Test fun losCercanosVanPrimero() {
        val mexico = Lugar("La Aurora", 16.7, -92.6, detalle = "Chiapas, México")
        val lejos = Lugar("La Aurora", -1.0, -80.5, detalle = "Manabí, Ecuador")
        val cerca = Lugar("La Aurora", -2.1, -79.9, detalle = "Guayas, Ecuador")
        assertEquals(listOf(cerca, lejos, mexico), cercanosPrimero(listOf(mexico, lejos, cerca), -2.17 to -79.85))
        assertEquals(listOf(mexico, lejos), cercanosPrimero(listOf(mexico, lejos), null))
    }

    @Test fun ecuador() {
        assertTrue(enEcuador(-2.17, -79.85)) // Durán
        assertTrue(enEcuador(-0.74, -90.31)) // Galápagos
        assertFalse(enEcuador(4.6, -74.1)) // Bogotá
        assertFalse(enEcuador(-12.0, -77.0)) // Lima
    }
}
