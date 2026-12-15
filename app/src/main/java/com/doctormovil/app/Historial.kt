package com.doctormovil.app

import android.content.Context
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

enum class Calidad { BIEN, LENTO, CORTE }

/** Una medición del WiFi. [routerMs] es null si el router no contesta, algo que algunos hacen siempre. */
data class Muestra(
    val hora: Long,
    val routerMs: Double?,
    val internetMs: Double?,
    val perdida: Int,
    val senal: Int?,
    val bajada: Double? = null,
) {
    val calidad = when {
        perdida >= 100 -> Calidad.CORTE
        perdida >= 20 || (internetMs ?: 0.0) > 150 -> Calidad.LENTO
        else -> Calidad.BIEN
    }

    fun linea() = listOf(hora, routerMs, internetMs, perdida, senal, bajada).joinToString(",") { it?.toString().orEmpty() }

    companion object {
        fun leer(linea: String): Muestra? {
            val p = linea.split(',')
            if (p.size != 6) return null
            return Muestra(
                p[0].toLongOrNull() ?: return null, p[1].toDoubleOrNull(), p[2].toDoubleOrNull(),
                p[3].toIntOrNull() ?: return null, p[4].toIntOrNull(), p[5].toDoubleOrNull(),
            )
        }
    }
}

/** Mediciones seguidas sin internet. Entre la primera y la última hubo corte; pudo durar algo más. */
data class Corte(val inicio: Long, val fin: Long, val mediciones: Int)

data class Hora(val hora: Int, val total: Int, val conProblemas: Int) {
    val porcentaje get() = if (total == 0) 0 else conProblemas * 100 / total
}

object Historial {
    const val GUARDAR_MS = 30 * DIA_MS
    private const val HUECO_MS = 45 * 60_000L
    private const val TRABAJO = "registro_wifi"
    private const val MINUTOS = 15L

    private fun archivo(c: Context) = File(c.filesDir, "wifi.csv")
    private fun datos(c: Context) = c.getSharedPreferences("historial", Context.MODE_PRIVATE)

    fun activo(c: Context) = datos(c).getBoolean("activo", false)

    fun activar(c: Context, si: Boolean) {
        datos(c).edit { putBoolean("activo", si) }
        val wm = WorkManager.getInstance(c)
        if (!si) {
            wm.cancelUniqueWork(TRABAJO)
            return
        }
        // Sin exigir conexión: con esa condición, Android no mediría justo durante los cortes.
        val trabajo = PeriodicWorkRequestBuilder<RegistroWifi>(MINUTOS, TimeUnit.MINUTES).build()
        wm.enqueueUniquePeriodicWork(TRABAJO, ExistingPeriodicWorkPolicy.KEEP, trabajo)
    }

    @Synchronized
    fun leer(c: Context): List<Muestra> =
        runCatching { archivo(c).readLines() }.getOrDefault(emptyList()).mapNotNull(Muestra::leer)

    @Synchronized
    fun guardar(c: Context, m: Muestra) {
        val quedan = leer(c).filter { m.hora - it.hora < GUARDAR_MS } + m
        val nuevo = File(c.filesDir, "wifi.tmp")
        nuevo.writeText(quedan.joinToString("\n") { it.linea() })
        nuevo.renameTo(archivo(c))
    }

    @Synchronized
    fun vaciar(c: Context) {
        archivo(c).delete()
    }

    fun cortes(muestras: List<Muestra>): List<Corte> {
        val salida = mutableListOf<Corte>()
        var abierto: Corte? = null
        for (m in muestras.sortedBy { it.hora }) {
            val a = abierto
            if (m.calidad != Calidad.CORTE) {
                a?.let(salida::add)
                abierto = null
            } else if (a != null && m.hora - a.fin <= HUECO_MS) {
                abierto = a.copy(fin = m.hora, mediciones = a.mediciones + 1)
            } else {
                a?.let(salida::add)
                abierto = Corte(m.hora, m.hora, 1)
            }
        }
        abierto?.let(salida::add)
        return salida
    }

    fun porHora(muestras: List<Muestra>, zona: TimeZone = TimeZone.getDefault()): List<Hora> {
        val cal = Calendar.getInstance(zona)
        val grupos = muestras.groupBy {
            cal.timeInMillis = it.hora
            cal.get(Calendar.HOUR_OF_DAY)
        }
        return (0..23).map { h ->
            val g = grupos[h].orEmpty()
            Hora(h, g.size, g.count { it.calidad != Calidad.BIEN })
        }
    }

    private fun formato(patron: String) = SimpleDateFormat(patron, Locale.forLanguageTag("es"))

    fun texto(x: Corte): String {
        val dia = formato("EEE d MMM, HH:mm").format(Date(x.inicio))
        return if (x.mediciones == 1) dia else "$dia a ${formato(if (x.fin - x.inicio < DIA_MS) "HH:mm" else "EEE d MMM, HH:mm").format(Date(x.fin))}"
    }

    fun informe(muestras: List<Muestra>): String = buildString {
        val orden = muestras.sortedBy { it.hora }
        val fecha = formato("d 'de' MMMM 'de' yyyy")
        appendLine("Informe de conexión WiFi · Patagonia Doctor")
        if (orden.isEmpty()) return@buildString
        appendLine("Del ${fecha.format(Date(orden.first().hora))} al ${fecha.format(Date(orden.last().hora))}")
        appendLine()
        appendLine("Mediciones: ${orden.size}")
        appendLine("Sin internet: ${orden.count { it.calidad == Calidad.CORTE }}")
        appendLine("Lentas o con pérdidas: ${orden.count { it.calidad == Calidad.LENTO }}")
        val ms = orden.mapNotNull { it.internetMs }.sorted()
        if (ms.isNotEmpty()) appendLine("Respuesta habitual de internet: %.0f ms".format(ms[ms.size / 2]))
        val bajadas = orden.mapNotNull { it.bajada }
        if (bajadas.isNotEmpty()) appendLine("Velocidad de bajada: de %.1f a %.1f Mbps en %d pruebas".format(bajadas.min(), bajadas.max(), bajadas.size))
        val cortes = cortes(orden)
        if (cortes.isNotEmpty()) {
            appendLine()
            appendLine("Cortes de internet con el WiFi conectado:")
            cortes.forEach { appendLine("- ${texto(it)}") }
        }
    }.trim()
}

class RegistroWifi(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val c = applicationContext
        var m = Red.muestra(c)
        if (m?.calidad == Calidad.CORTE) {
            // Se confirma antes de anotar un corte: el WiFi puede estar recién despertando.
            delay(10_000)
            m = Red.muestra(c)
        }
        if (m != null) Historial.guardar(c, m)
        Result.success()
    }
}
