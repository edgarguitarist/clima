package com.edgarguitarist.clima

import java.time.Duration
import java.time.ZonedDateTime
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// Fase de la luna, calculada en el teléfono (sin internet) con los términos principales de Meeus, «Astronomical
// Algorithms», cap. 47. La lunación media no basta: se desvía hasta ~14 h y daría la luna llena en otro día.

/** `indice`: 0 nueva, 2 cuarto creciente, 4 llena, 6 cuarto menguante; los impares son las fases intermedias. */
data class FaseLuna(val indice: Int, val desde: ZonedDateTime) {
    val icono get() = listOf("🌑", "🌒", "🌓", "🌔", "🌕", "🌖", "🌗", "🌘")[indice]
    val nombre get() = listOf(
        "Luna nueva", "Luna creciente", "Cuarto creciente", "Gibosa creciente",
        "Luna llena", "Gibosa menguante", "Cuarto menguante", "Luna menguante",
    )[indice]
}

private const val GRADOS_POR_DIA = 12.19074912 // lo que la luna se separa del sol, en promedio

/** Ángulo entre la luna y el sol vistos desde la Tierra: 0 nueva, 90 cuarto creciente, 180 llena, 270 menguante. */
fun elongacion(t: ZonedDateTime): Double {
    val s = (t.toEpochSecond() / 86400.0 + 2440587.5 - 2451545.0) / 36525 // siglos desde J2000
    fun rad(g: Double) = Math.toRadians(g % 360)
    val d = rad(297.8501921 + 445267.1114034 * s)  // elongación media
    val m = rad(357.5291092 + 35999.0502909 * s)   // anomalía del sol
    val l = rad(134.9633964 + 477198.8675055 * s)  // anomalía de la luna
    val f = rad(93.2720950 + 483202.0175233 * s)   // latitud de la luna
    val luna = 6.288774 * sin(l) + 1.274027 * sin(2 * d - l) + .658314 * sin(2 * d) + .213618 * sin(2 * l) -
        .185116 * sin(m) - .114332 * sin(2 * f) + .058793 * sin(2 * d - 2 * l) + .057066 * sin(2 * d - m - l) +
        .053322 * sin(2 * d + l) + .045758 * sin(2 * d - m) - .040923 * sin(m - l) - .034720 * sin(d) -
        .030383 * sin(m + l) + .015327 * sin(2 * d - 2 * f)
    val sol = 1.914602 * sin(m) + .019993 * sin(2 * m)
    return (Math.toDegrees(d) + luna - sol).mod(360.0)
}

/** Porcentaje del disco iluminado. */
fun iluminacion(t: ZonedDateTime) = ((1 - cos(Math.toRadians(elongacion(t)))) * 50).roundToInt()

/** Próximo instante, a partir de `desde`, en que la elongación llega a `angulo`. */
fun proximaFase(angulo: Double, desde: ZonedDateTime): ZonedDateTime {
    fun avanzar(t: ZonedDateTime, grados: Double) = t.plus(Duration.ofSeconds((grados / GRADOS_POR_DIA * 86400).toLong()))
    var t = avanzar(desde, (angulo - elongacion(desde)).mod(360.0))
    repeat(8) { t = avanzar(t, (angulo - elongacion(t) + 180).mod(360.0) - 180) }
    return t
}

/**
 * Las ocho fases en orden, empezando por la de hoy. Las cuatro principales son un instante y nombran todo ese día;
 * las intermedias van desde el día siguiente hasta la próxima principal.
 */
fun cicloLunar(ahora: ZonedDateTime): List<FaseLuna> {
    val hoy = ahora.toLocalDate().atStartOfDay(ahora.zone)
    val fases = (0..3).map { FaseLuna(it * 2, proximaFase(it * 90.0, hoy)) }.sortedBy { it.desde }.flatMap {
        listOf(it, FaseLuna(it.indice + 1, it.desde.toLocalDate().plusDays(1).atStartOfDay(ahora.zone)))
    }
    if (fases[0].desde.toLocalDate() == hoy.toLocalDate()) return fases
    return listOf(FaseLuna((fases[0].indice + 7) % 8, hoy)) + fases.dropLast(1)
}
