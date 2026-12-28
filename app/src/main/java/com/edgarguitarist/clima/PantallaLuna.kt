package com.edgarguitarist.clima

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.edgarguitarist.clima.ui.Ambar
import com.edgarguitarist.clima.ui.TextoSec
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val diaHora = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale("es"))
private val diaMes = DateTimeFormatter.ofPattern("d MMM", Locale("es"))

/** Fase de hoy, la siguiente, la próxima luna llena y las ocho fases del ciclo con su fecha. */
@Composable
fun TarjetaLuna() = Tarjeta("🌙  Fase lunar") {
    val ahora = ZonedDateTime.now()
    val ciclo = cicloLunar(ahora)
    val hoy = ciclo[0]
    val siguiente = ciclo.drop(1).first { it.indice % 2 == 0 }
    val llena = proximaFase(180.0, ahora.toLocalDate().plusDays(1).atStartOfDay(ahora.zone))

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(hoy.icono, fontSize = 48.sp)
        Column(Modifier.padding(start = 14.dp)) {
            Text(hoy.nombre, fontSize = 24.sp, fontWeight = FontWeight.Light)
            Text("${iluminacion(ahora)}% iluminada", color = TextoSec, fontSize = 14.sp)
        }
    }
    Row(Modifier.padding(top = 12.dp)) {
        Proxima("Sigue", siguiente, ahora, Color.White, Modifier.weight(1f))
        if (siguiente.indice != 4) Proxima("Próxima llena", FaseLuna(4, llena), ahora, Ambar, Modifier.weight(1f))
    }
    // Dos filas y no una tira deslizable: al llegar al final, el impulso sobrante cambiaba de lugar.
    ciclo.chunked(4).forEach { fila ->
        Row(Modifier.padding(top = 14.dp)) {
            fila.forEach { f ->
                val esHoy = f == hoy
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(f.icono, fontSize = 26.sp)
                    Text(
                        f.nombre, color = if (esHoy) Color.White else TextoSec, fontSize = 11.sp, lineHeight = 13.sp, minLines = 2,
                        fontWeight = if (esHoy) FontWeight.SemiBold else FontWeight.Normal, textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Text(if (esHoy) "Hoy" else f.desde.format(diaMes), fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun Proxima(titulo: String, f: FaseLuna, ahora: ZonedDateTime, color: Color, modifier: Modifier) {
    val dias = ChronoUnit.DAYS.between(ahora.toLocalDate(), f.desde.toLocalDate())
    Column(modifier) {
        Text(titulo, color = TextoSec, fontSize = 12.sp)
        Text(f.nombre, color = color, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        Text(f.desde.format(diaHora), fontSize = 13.sp)
        Text(if (dias == 1L) "Mañana" else "En $dias días", color = TextoSec, fontSize = 12.sp)
    }
}
