package com.edgarguitarist.clima

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.LottieDrawable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Widget de pantalla de inicio: pinta el último pronóstico en caché y lo refresca en segundo plano. */
class ClimaWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, manager: AppWidgetManager, ids: IntArray) {
        pintar(ctx, manager, ids)
        val pendiente = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                refrescarCache(ctx)
                pintar(ctx, manager, ids)
            } catch (_: Exception) {
                // sin red o respuesta rara: se queda lo que ya se ve
            } finally {
                pendiente.finish()
            }
        }
    }

    // Al cambiarle el tamaño: mostrar u ocultar la fila de horas.
    override fun onAppWidgetOptionsChanged(ctx: Context, manager: AppWidgetManager, id: Int, opciones: Bundle) =
        pintar(ctx, manager, intArrayOf(id))
}

/** Descarga el pronóstico y lo guarda en la caché (lo comparten los dos widgets). Lanza si falla. */
internal fun refrescarCache(ctx: Context) {
    val c = ctx.getSharedPreferences("cache", Context.MODE_PRIVATE)
    // Sin ubicación en segundo plano: se usan las coordenadas que guardó la app (o Guayaquil).
    val lat = if (c.contains("lat")) c.getFloat("lat", 0f).toDouble() else -2.19
    val lon = if (c.contains("lon")) c.getFloat("lon", 0f).toDouble() else -79.89
    val json = descargarPronostico(lat, lon)
    parsear(json) // valida antes de pisar la caché
    c.edit().putString("json", json).apply()
}

/** Vuelve a pintar todos los widgets desde la caché, sin red. La app lo llama tras cargar datos. */
fun actualizarWidgets(ctx: Context) {
    val m = AppWidgetManager.getInstance(ctx)
    pintar(ctx, m, m.getAppWidgetIds(ComponentName(ctx, ClimaWidget::class.java)))
    pintarChico(ctx, m, m.getAppWidgetIds(ComponentName(ctx, ClimaWidgetChico::class.java)))
}

/** Fondo degradado según el tiempo y si es de día. Niebla cuenta como nublado; de noche la lluvia va con lo nublado. */
fun fondoWidget(codigo: Int, esDia: Boolean): Int = when {
    !esDia && codigo <= 1 -> R.drawable.widget_noche_despejada
    !esDia -> R.drawable.widget_noche_nublada
    codigo <= 2 -> R.drawable.widget_dia_despejado
    codigo <= 48 -> R.drawable.widget_dia_nublado
    else -> R.drawable.widget_lluvia
}

/** Las [n] horas completas que vienen después de [ahora] (la hora en curso ya la cuenta la temperatura actual). */
fun proximasHoras(horas: List<Hora>, ahora: LocalDateTime, n: Int): List<Hora> =
    horas.filter { LocalDateTime.parse(it.hora).isAfter(ahora) }.take(n)

/** Si [hora] cae entre el amanecer y el atardecer de su día. Sin ese día en los datos, se supone de día. */
fun esDeDia(hora: String, dias: List<Dia>): Boolean {
    val d = dias.firstOrNull { it.fecha == hora.take(10) } ?: return true
    return hora >= d.amanecer && hora < d.atardecer // ISO local: se comparan como texto
}

/** «09:42» si es de hoy, «17 dic» si es de otro día: cuándo llegaron de verdad los datos, no la hora del modelo. */
fun textoActualizado(t: LocalDateTime, ahora: LocalDateTime): String =
    if (t.toLocalDate() == ahora.toLocalDate()) t.format(DateTimeFormatter.ofPattern("HH:mm"))
    else t.format(DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("es"))).trimEnd('.')

/**
 * Cuándo cambió el JSON de la caché por última vez. La app y el widget pintan justo después de guardarlo,
 * así que basta con anotar la hora la primera vez que se ve un JSON distinto.
 */
internal fun momentoActualizacion(ctx: Context): LocalDateTime? {
    val c = ctx.getSharedPreferences("cache", Context.MODE_PRIVATE)
    val json = c.getString("json", null) ?: return null
    if (c.getInt("widget_hash", 0) != json.hashCode() || !c.contains("widget_t")) {
        c.edit().putInt("widget_hash", json.hashCode()).putLong("widget_t", System.currentTimeMillis()).apply()
    }
    return LocalDateTime.ofInstant(Instant.ofEpochMilli(c.getLong("widget_t", 0)), ZoneId.systemDefault())
}

/** Pone la hora de actualización; en ámbar si los datos tienen más de 3 h (sin red hace rato). */
internal fun ponerActualizado(v: RemoteViews, ctx: Context) {
    val t = momentoActualizacion(ctx) ?: return
    val ahora = LocalDateTime.now()
    v.setTextViewText(R.id.hora, textoActualizado(t, ahora))
    v.setTextColor(R.id.hora, if (t.plusHours(3).isBefore(ahora)) 0xFFFDE68A.toInt() else 0xCCFFFFFF.toInt())
}

/** El mismo ícono Meteocons de la app (Lottie), congelado en un cuadro y pasado a bitmap. Null si no carga. */
internal fun iconoBitmap(ctx: Context, codigo: Int, esDia: Boolean, dp: Int): Bitmap? = try {
    val comp = LottieCompositionFactory.fromAssetSync(ctx, archivoIcono(codigo, esDia)).value
    if (comp == null) null else {
        val px = (dp * ctx.resources.displayMetrics.density).roundToInt()
        val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        LottieDrawable().apply {
            setComposition(comp)
            progress = 0.5f // mismo cuadro que los íconos fijos de la app
            setBounds(0, 0, px, px)
            draw(Canvas(b))
        }
        b
    }
} catch (_: Exception) {
    null
}

/** Ícono en el ImageView o, si el Lottie no se pudo dibujar, el emoji de siempre. */
internal fun ponerIcono(v: RemoteViews, img: Int, txt: Int, bmp: Bitmap?, codigo: Int, esDia: Boolean) {
    if (bmp != null) {
        v.setImageViewBitmap(img, bmp)
        v.setViewVisibility(img, View.VISIBLE); v.setViewVisibility(txt, View.GONE)
    } else {
        v.setTextViewText(txt, icono(codigo, esDia))
        v.setViewVisibility(img, View.GONE); v.setViewVisibility(txt, View.VISIBLE)
    }
}

internal fun abrirApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
    ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

// Alto (dp) desde el que cabe la fila de horas, y ancho desde el que caben 5 en vez de 4.
private const val ALTO_HORAS = 150
private const val ANCHO_5_HORAS = 280

private fun pintar(ctx: Context, manager: AppWidgetManager, ids: IntArray) {
    if (ids.isEmpty()) return
    val c = ctx.getSharedPreferences("cache", Context.MODE_PRIVATE)
    val p = try { c.getString("json", null)?.let { parsear(it) } } catch (_: Exception) { null }
    // Lo caro (íconos) se calcula una vez para todos los widgets; cada uno elige cuánto mostrar según su tamaño.
    val proximas = p?.let { proximasHoras(it.horas, LocalDateTime.now(), 5) }.orEmpty()
    val iconoActual = p?.let { iconoBitmap(ctx, it.actual.codigo, it.actual.esDia, 56) }
    val iconosHoras = proximas.map { iconoBitmap(ctx, it.codigo, esDeDia(it.hora, p!!.dias), 30) }
    for (id in ids) {
        val v = RemoteViews(ctx.packageName, R.layout.widget_clima)
        if (p != null) {
            val a = p.actual
            val hoy = p.dias.firstOrNull()
            v.setInt(R.id.raiz, "setBackgroundResource", fondoWidget(a.codigo, a.esDia))
            v.setTextViewText(R.id.lugar, c.getString("lugar", null) ?: "Clima")
            v.setTextViewText(R.id.temp, "${a.temp.roundToInt()}°")
            ponerIcono(v, R.id.icono, R.id.emoji, iconoActual, a.codigo, a.esDia)
            v.setTextViewText(R.id.condicion, texto(a.codigo))
            v.setTextViewText(R.id.sensacion, "Sensación ${a.sensacion.roundToInt()}°")
            v.setTextViewText(R.id.maxmin, hoy?.let { "↑${it.max.roundToInt()}° ↓${it.min.roundToInt()}°" } ?: "")
            v.setTextViewText(R.id.lluvia, resumenLluvia(p.cuartos))
            ponerActualizado(v, ctx)

            val op = manager.getAppWidgetOptions(id)
            // En vertical el alto real es el MAX_HEIGHT; 0 = el launcher no lo dijo: se muestra la fila.
            val alto = op.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
            val ancho = op.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
            val cuantas = if (ancho in 1 until ANCHO_5_HORAS) 4 else 5
            // El launcher reaplica las acciones sobre la vista que ya tiene: sin vaciarla, cada repintado suma celdas.
            v.removeAllViews(R.id.horas)
            if (alto == 0 || alto >= ALTO_HORAS) {
                proximas.take(cuantas).forEachIndexed { i, h ->
                    val celda = RemoteViews(ctx.packageName, R.layout.widget_hora)
                    celda.setTextViewText(R.id.h_hora, h.hora.substring(11, 16))
                    ponerIcono(celda, R.id.h_icono, R.id.h_emoji, iconosHoras[i], h.codigo, esDeDia(h.hora, p.dias))
                    celda.setTextViewText(R.id.h_temp, "${h.temp.roundToInt()}°")
                    if (h.prob > 20) {
                        celda.setTextViewText(R.id.h_prob, "${h.prob}%")
                        celda.setViewVisibility(R.id.h_prob, View.VISIBLE)
                    }
                    v.addView(R.id.horas, celda)
                }
            }
        }
        v.setOnClickPendingIntent(R.id.raiz, abrirApp(ctx))
        manager.updateAppWidget(id, v)
    }
}
