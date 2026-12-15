package com.doctormovil.app

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.DropBoxManager
import android.os.Process
import android.os.storage.StorageManager
import java.io.File

const val DIA_MS = 24 * 60 * 60 * 1000L

data class AppInfo(
    val paquete: String,
    val nombre: String,
    val bytes: Long,
    val cache: Long,
    val instalada: Long,
    val ultimoUso: Long?,
    val tieneIcono: Boolean,
) {
    /** Solo se considera sin uso si lleva más de 30 días instalada y otros tantos sin abrirse. */
    fun sinUso(ahora: Long) =
        tieneIcono && ahora - instalada > 30 * DIA_MS && (ultimoUso == null || ahora - ultimoUso > 30 * DIA_MS)
}

data class SegundoPlano(
    val paquete: String,
    val nombre: String,
    val arranques: Int,
    val activoAhora: Boolean,
    val bucle: Boolean,
)

data class Fallo(
    val paquete: String,
    val nombre: String,
    val cierres: Int,
    val bloqueos: Int,
    val ultimo: Long,
    val causa: String?,
)

data class Actividad(val servicios: List<SegundoPlano>, val reinicios: List<Long>)

object Aplicaciones {
    private val ETIQUETAS_FALLO = listOf(
        "data_app_crash", "data_app_native_crash", "data_app_anr",
        "system_app_crash", "system_app_native_crash", "system_app_anr",
    )

    fun tieneAccesoUso(c: Context): Boolean {
        val ops = c.getSystemService(AppOpsManager::class.java)
        return when (ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName)) {
            AppOpsManager.MODE_ALLOWED -> true
            AppOpsManager.MODE_DEFAULT -> concedido(c, Manifest.permission.PACKAGE_USAGE_STATS)
            else -> false
        }
    }

    private fun concedido(c: Context, permiso: String) =
        c.checkSelfPermission(permiso) == PackageManager.PERMISSION_GRANTED

    private fun nombre(pm: PackageManager, paquete: String) =
        runCatching { pm.getApplicationInfo(paquete, 0).loadLabel(pm).toString() }.getOrDefault(paquete)

    /** Apps instaladas por el usuario, de mayor a menor tamaño. */
    fun listar(c: Context): List<AppInfo> {
        val pm = c.packageManager
        val acceso = tieneAccesoUso(c)
        val ahora = System.currentTimeMillis()
        val uso = if (acceso) {
            c.getSystemService(UsageStatsManager::class.java).queryAndAggregateUsageStats(ahora - 365 * DIA_MS, ahora)
        } else {
            emptyMap()
        }
        val espacio = c.getSystemService(StorageStatsManager::class.java)
        return pm.getInstalledPackages(0).mapNotNull { p ->
            val info = p.applicationInfo ?: return@mapNotNull null
            if (info.flags and ApplicationInfo.FLAG_SYSTEM != 0 || p.packageName == c.packageName) return@mapNotNull null
            val st = if (!acceso) null else runCatching {
                espacio.queryStatsForPackage(StorageManager.UUID_DEFAULT, p.packageName, Process.myUserHandle())
            }.getOrNull()
            AppInfo(
                paquete = p.packageName,
                nombre = info.loadLabel(pm).toString(),
                // dataBytes ya incluye la caché
                bytes = st?.let { it.appBytes + it.dataBytes } ?: File(info.sourceDir).length(),
                cache = st?.cacheBytes ?: 0,
                instalada = p.firstInstallTime,
                ultimoUso = uso[p.packageName]?.lastTimeUsed?.takeIf { it > DIA_MS },
                tieneIcono = pm.getLaunchIntentForPackage(p.packageName) != null,
            )
        }.sortedByDescending { it.bytes }
    }

    /** Servicios en primer plano y encendidos del teléfono en las últimas 24 horas. */
    fun actividad(c: Context): Actividad {
        val vacia = Actividad(emptyList(), emptyList())
        if (!tieneAccesoUso(c)) return vacia
        val ahora = System.currentTimeMillis()
        val eventos = c.getSystemService(UsageStatsManager::class.java).queryEvents(ahora - DIA_MS, ahora) ?: return vacia
        val arranques = HashMap<String, MutableList<Long>>()
        val activos = HashMap<String, MutableSet<String>>()
        val reinicios = mutableListOf<Long>()
        val e = UsageEvents.Event()
        while (eventos.getNextEvent(e)) {
            val p = e.packageName ?: continue
            when (e.eventType) {
                UsageEvents.Event.FOREGROUND_SERVICE_START -> {
                    arranques.getOrPut(p) { mutableListOf() } += e.timeStamp
                    activos.getOrPut(p) { mutableSetOf() } += e.className.orEmpty()
                }
                UsageEvents.Event.FOREGROUND_SERVICE_STOP -> activos[p]?.remove(e.className.orEmpty())
                UsageEvents.Event.DEVICE_STARTUP -> {
                    activos.clear()
                    reinicios += e.timeStamp
                }
            }
        }
        val pm = c.packageManager
        val servicios = arranques.filterKeys { it != c.packageName }.map { (p, t) ->
            SegundoPlano(p, nombre(pm, p), t.size, !activos[p].isNullOrEmpty(), Bucles.esBucle(t))
        }.sortedWith(
            compareByDescending<SegundoPlano> { it.bucle }.thenByDescending { it.activoAhora }.thenByDescending { it.arranques },
        )
        return Actividad(servicios, reinicios)
    }

    fun puedeLeerFallos(c: Context) = tieneAccesoUso(c) && concedido(c, Manifest.permission.READ_LOGS) &&
        (Build.VERSION.SDK_INT < 35 || concedido(c, "android.permission.READ_DROPBOX_DATA"))

    private class Registro(val paquete: String, val anr: Boolean, val hora: Long, val causa: String?)

    /** Cierres (crash) y bloqueos (ANR) que el sistema guardó de cualquier app en 7 días. */
    fun fallos(c: Context): List<Fallo> {
        if (!puedeLeerFallos(c)) return emptyList()
        val caja = c.getSystemService(DropBoxManager::class.java)
        val desde = System.currentTimeMillis() - 7 * DIA_MS
        val registros = mutableListOf<Registro>()
        for (etiqueta in ETIQUETAS_FALLO) {
            var t = desde
            while (true) {
                val entrada = runCatching { caja.getNextEntry(etiqueta, t) }.getOrNull() ?: break
                entrada.use {
                    t = it.timeMillis
                    leerRegistro(it.getText(6000).orEmpty(), etiqueta.endsWith("anr"), t)?.let(registros::add)
                }
            }
        }
        val pm = c.packageManager
        return registros.groupBy { it.paquete }.map { (p, r) ->
            val ultimo = r.maxBy { it.hora }
            Fallo(p, nombre(pm, p), r.count { !it.anr }, r.count { it.anr }, ultimo.hora, ultimo.causa)
        }.sortedByDescending { it.cierres + it.bloqueos }
    }

    private fun leerRegistro(texto: String, anr: Boolean, hora: Long): Registro? {
        val lineas = texto.lines()
        fun campo(n: String) = lineas.firstOrNull { it.startsWith("$n:") }?.substringAfter(':')?.trim()
        val paquete = (campo("Package") ?: campo("Process"))?.substringBefore(' ') ?: return null
        val causa = campo("Subject") ?: lineas.dropWhile { it.isNotBlank() }.firstOrNull { it.isNotBlank() }
        return Registro(paquete, anr, hora, causa?.take(160))
    }
}
