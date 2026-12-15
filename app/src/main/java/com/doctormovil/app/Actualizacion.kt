package com.doctormovil.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.android.apksig.ApkVerifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** [oficial] es false en copias compiladas por otra persona: Android no dejaría instalar encima la versión publicada. */
data class EstadoActualizacion(val instalada: String, val oficial: Boolean, val avisos: Boolean, val nueva: VersionNueva?)

enum class Busqueda { HAY_NUEVA, AL_DIA, NO_SE_PUDO }

/**
 * Busca versiones nuevas en GitHub, descarga el APK y comprueba que lleve la firma oficial.
 * No envía datos propios y no instala nada por su cuenta: Android siempre pregunta.
 */
object Actualizacion {
    private const val TAG = "Actualizacion"
    private const val TRABAJO = "version_nueva"
    private val ENTRE_CONSULTAS = TimeUnit.HOURS.toMillis(20)

    private fun datos(c: Context) = c.getSharedPreferences("actualizacion", Context.MODE_PRIVATE)
    private fun carpeta(c: Context) = File(c.cacheDir, "actualizacion")
    private fun instalada(c: Context) = c.packageManager.getPackageInfo(c.packageName, 0)

    private fun esOficial(c: Context): Boolean {
        val huella = ReglasActualizacion.HUELLA.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        return c.packageManager.hasSigningCertificate(c.packageName, huella, PackageManager.CERT_INPUT_SHA256)
    }

    fun estado(c: Context): EstadoActualizacion {
        val d = datos(c)
        val version = instalada(c).versionName.orEmpty()
        val oficial = esOficial(c)
        val numero = d.getString("version", null)
        val nueva = numero?.takeIf { oficial && ReglasActualizacion.esMasNueva(it, version) }
            ?.let { VersionNueva(it, ReglasActualizacion.direccion(it), d.getLong("bytes", 0)) }
        return EstadoActualizacion(version, oficial, d.getBoolean("avisos", true), nueva)
    }

    fun cambiarAvisos(c: Context, si: Boolean) = datos(c).edit { putBoolean("avisos", si) }

    fun programar(c: Context) {
        val trabajo = PeriodicWorkRequestBuilder<BuscarVersion>(24, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(c).enqueueUniquePeriodicWork(TRABAJO, ExistingPeriodicWorkPolicy.KEEP, trabajo)
    }

    /** Una vez al día como mucho y solo con los avisos activos. Bloqueante. */
    fun buscarSiToca(c: Context) {
        val e = estado(c)
        val pasaron = System.currentTimeMillis() - datos(c).getLong("consulta", 0)
        if (e.oficial && e.avisos && pasaron !in 0 until ENTRE_CONSULTAS) buscar(c)
        // Ya instalada la versión nueva, su descarga sobra.
        if (e.nueva == null) carpeta(c).deleteRecursively()
    }

    /** Bloqueante. */
    fun buscar(c: Context): Busqueda = try {
        val salida = ByteArrayOutputStream()
        descargar(ReglasActualizacion.URL_VERSIONES, salida, 2L * 1024 * 1024, 60)
        val ultima = ReglasActualizacion.ultima(salida.toString("UTF-8"))
        datos(c).edit {
            putLong("consulta", System.currentTimeMillis())
            putString("version", ultima?.numero)
            putLong("bytes", ultima?.bytes ?: 0)
        }
        if (estado(c).nueva != null) Busqueda.HAY_NUEVA else Busqueda.AL_DIA
    } catch (e: Exception) {
        Log.w(TAG, "No se pudo buscar una versión nueva", e)
        Busqueda.NO_SE_PUDO
    }

    /** Descarga y comprueba el APK. Devuelve null si no es la versión oficial anunciada. Bloqueante. */
    fun preparar(c: Context, v: VersionNueva): File? {
        val destino = File(carpeta(c), "Patagonia-Doctor-${v.numero}.apk")
        if (destino.isFile && esConfiable(c, destino, v)) return destino
        carpeta(c).deleteRecursively()
        carpeta(c).mkdirs()
        val bajados = destino.outputStream().use { descargar(v.apk, it, v.bytes, 30 * 60) }
        if (bajados != v.bytes) throw IOException("Descarga incompleta")
        if (esConfiable(c, destino, v)) return destino
        destino.delete()
        return null
    }

    private fun esConfiable(c: Context, f: File, v: VersionNueva): Boolean {
        val info = c.packageManager.getPackageArchiveInfo(f.path, 0) ?: return false
        val apk = DatosApk(huellas(f), info.packageName, info.versionName, info.longVersionCode)
        return ReglasActualizacion.esConfiable(apk, v.numero, instalada(c).longVersionCode)
    }

    private fun huellas(f: File): List<String> = runCatching {
        val r = ApkVerifier.Builder(f).build().verify()
        if (!r.isVerified) emptyList() else r.signerCertificates.map { cert ->
            MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString("") { "%02x".format(it) }
        }
    }.getOrDefault(emptyList())

    /** Sigue redirecciones, pero Android nunca pasa de https a http. */
    private fun descargar(direccion: String, salida: OutputStream, maximo: Long, segundos: Long): Long {
        val con = URL(direccion).openConnection() as HttpURLConnection
        con.connectTimeout = 15_000
        con.readTimeout = 30_000
        con.setRequestProperty("User-Agent", "PatagoniaDoctor")
        try {
            if (con.responseCode != HttpURLConnection.HTTP_OK) throw IOException("El servidor respondió ${con.responseCode}")
            val fin = System.nanoTime() + TimeUnit.SECONDS.toNanos(segundos)
            val buf = ByteArray(64 * 1024)
            var total = 0L
            con.inputStream.use { entrada ->
                while (true) {
                    val n = entrada.read(buf)
                    if (n < 0) return total
                    total += n
                    if (total > maximo) throw IOException("Archivo más grande de lo anunciado")
                    if (System.nanoTime() > fin) throw IOException("Descarga demasiado lenta")
                    salida.write(buf, 0, n)
                }
            }
        } finally {
            con.disconnect()
        }
    }

    /** Avisa una sola vez de cada versión. */
    fun notificar(c: Context) {
        val e = estado(c)
        val numero = e.nueva?.numero ?: return
        val gestor = c.getSystemService(NotificationManager::class.java)
        if (!e.avisos || !gestor.areNotificationsEnabled() || datos(c).getString("notificada", null) == numero) return
        gestor.createNotificationChannel(NotificationChannel("versiones", "Versiones nuevas", NotificationManager.IMPORTANCE_DEFAULT))
        val abrir = PendingIntent.getActivity(
            c, 2, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        gestor.notify(
            2,
            Notification.Builder(c, "versiones").setSmallIcon(R.drawable.ic_aviso).setColor(c.getColor(R.color.icono_fondo))
                .setContentTitle("Patagonia Doctor $numero ya está disponible")
                .setContentText("Toca aquí para abrir la app y actualizar.")
                .setContentIntent(abrir).setAutoCancel(true).build(),
        )
        datos(c).edit { putString("notificada", numero) }
    }
}

class BuscarVersion(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        Actualizacion.buscarSiToca(applicationContext)
        Actualizacion.notificar(applicationContext)
        Result.success()
    }
}
