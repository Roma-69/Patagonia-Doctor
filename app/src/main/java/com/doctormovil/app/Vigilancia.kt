package com.doctormovil.app

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

data class EstadoVigilancia(val activa: Boolean, val ultima: Long?)

object Vigilancia {
    private const val TRABAJO = "vigilancia"
    private const val CANAL = "problemas"
    private const val HORAS = 6L
    private const val AVISADO = "avisado:"
    const val REPETIR_MS = 7 * DIA_MS

    private fun datos(c: Context) = c.getSharedPreferences("vigilancia", Context.MODE_PRIVATE)
    private fun avisos(c: Context) = c.getSystemService(NotificationManager::class.java)

    fun puedeAvisar(c: Context) = avisos(c).areNotificationsEnabled()

    fun estado(c: Context): EstadoVigilancia {
        val d = datos(c)
        return EstadoVigilancia(
            activa = d.getBoolean("activa", false) && puedeAvisar(c),
            ultima = d.getLong("ultima", 0).takeIf { it > 0 },
        )
    }

    fun activar(c: Context) {
        datos(c).edit { putBoolean("activa", true) }
        // La primera espera evita avisar de lo que el usuario ya está viendo en pantalla.
        val trabajo = PeriodicWorkRequestBuilder<Revision>(HORAS, TimeUnit.HOURS)
            .setInitialDelay(HORAS, TimeUnit.HOURS).build()
        WorkManager.getInstance(c).enqueueUniquePeriodicWork(TRABAJO, ExistingPeriodicWorkPolicy.KEEP, trabajo)
    }

    fun desactivar(c: Context) {
        datos(c).edit { putBoolean("activa", false) }
        WorkManager.getInstance(c).cancelUniqueWork(TRABAJO)
    }

    /** Problemas con alguna causa de la que no se haya avisado en los últimos 7 días. */
    fun nuevos(consejos: List<Consejo>, avisados: Map<String, Long>, ahora: Long) = consejos.filter { x ->
        x.claves.any { clave -> avisados[clave]?.let { ahora - it >= REPETIR_MS } ?: true }
    }

    fun revisar(c: Context) {
        val ahora = System.currentTimeMillis()
        val d = datos(c)
        val consejos = Consejos.generales(
            Sistema.leer(c), emptyList(), Aplicaciones.actividad(c), Aplicaciones.fallos(c), false, ahora,
        )
        val avisados = d.all.filterKeys { it.startsWith(AVISADO) }
            .map { (k, v) -> k.removePrefix(AVISADO) to v as Long }.toMap()
        val nuevos = nuevos(consejos, avisados, ahora)
        val avisar = nuevos.isNotEmpty() && puedeAvisar(c)
        if (avisar) mostrar(c, nuevos)
        d.edit {
            putLong("ultima", ahora)
            avisados.filterValues { ahora - it >= REPETIR_MS }.keys.forEach { remove(AVISADO + it) }
            if (avisar) nuevos.flatMap { it.claves }.forEach { putLong(AVISADO + it, ahora) }
        }
    }

    @SuppressLint("MissingPermission") // puedeAvisar() ya lo comprobó
    private fun mostrar(c: Context, problemas: List<Consejo>) {
        val gestor = avisos(c)
        gestor.createNotificationChannel(
            NotificationChannel(CANAL, "Problemas del teléfono", NotificationManager.IMPORTANCE_DEFAULT),
        )
        val abrir = PendingIntent.getActivity(
            c, 0, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val uno = problemas.singleOrNull()
        val texto = uno?.detalle ?: problemas.joinToString("\n") { it.titulo }
        val aviso = Notification.Builder(c, CANAL)
            .setSmallIcon(R.drawable.ic_aviso)
            .setColor(c.getColor(R.color.icono_fondo))
            .setContentTitle(uno?.titulo ?: "${problemas.size} problemas nuevos en tu teléfono")
            .setContentText(texto.replace("\n", " · "))
            .setStyle(Notification.BigTextStyle().bigText(texto))
            .setContentIntent(abrir)
            .setAutoCancel(true)
            .build()
        gestor.notify(1, aviso)
    }
}

class Revision(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result {
        withContext(Dispatchers.IO) { Vigilancia.revisar(applicationContext) }
        return Result.success()
    }
}
