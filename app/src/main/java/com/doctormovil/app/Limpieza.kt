package com.doctormovil.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import java.io.File
import java.security.MessageDigest

data class Archivo(val ruta: File, val bytes: Long, val fecha: Long) {
    constructor(f: File) : this(f, f.length(), f.lastModified())

    /** El archivo sigue siendo el mismo que se analizó. */
    fun intacto() = ruta.isFile && ruta.length() == bytes && ruta.lastModified() == fecha
}

/** [conserva] es el archivo idéntico que se queda cuando este es una copia. */
data class Elemento(val archivo: Archivo, val conserva: Archivo? = null)

enum class Grupo(val titulo: String, val detalle: String) {
    COPIAS("Archivos repetidos", "Son copias idénticas. Siempre se conserva una."),
    INSTALADORES("Instaladores de apps", "Ya no hacen falta después de instalar la app."),
    GRANDES("Archivos grandes", "Videos y otros archivos de más de 50 MB."),
    DESCARGAS("Descargas antiguas", "Llevan más de 90 días en la carpeta de descargas."),
}

data class ResultadoBorrado(val borrados: List<File>, val bytes: Long, val omitidos: Int)

/** La búsqueda y el borrado solo usan java.io para poder probarlos en la computadora. */
object Limpieza {
    const val GRANDE = 50_000_000L
    const val COPIA_MINIMA = 10_000L
    const val ANTIGUA_MS = 90 * DIA_MS

    private val FOTOS = setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "dng")
    private val VIDEOS = setOf("mp4", "mkv", "mov", "avi", "webm", "3gp", "m4v")
    private val OTROS = setOf("mp3", "m4a", "wav", "flac", "ogg", "opus", "aac", "pdf", "zip", "rar", "7z", "iso")
    private val INSTALADORES = setOf("apk", "apks", "xapk", "apkm")

    private fun ext(f: File) = f.extension.lowercase()
    private fun conocido(f: File) = ext(f).let { it in FOTOS || it in VIDEOS || it in OTROS }
    fun tieneMiniatura(f: File) = ext(f).let { it in FOTOS || it in VIDEOS }
    fun esVideo(f: File) = ext(f) in VIDEOS

    fun tienePermiso(c: Context) =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else c.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    @Suppress("DEPRECATION")
    fun raiz(): File = Environment.getExternalStorageDirectory()

    /** Cada archivo aparece como mucho en un grupo, y el que se conserva de un repetido no aparece en ninguno. */
    fun buscar(raiz: File, ahora: Long): Map<Grupo, List<Elemento>> {
        // Se saltan carpetas ocultas y los datos internos de las apps.
        val privadas = setOf(File(raiz, "Android/data"), File(raiz, "Android/obb"))
        val todos = raiz.walkTopDown()
            .onEnter { it == raiz || (!it.name.startsWith(".") && it !in privadas) }
            .filter { it.isFile && !it.name.startsWith(".") }
            .map { Archivo(it) }.filter { it.bytes > 0 }.toList()

        val copias = copias(todos.filter { conocido(it.ruta) && it.bytes >= COPIA_MINIMA }, raiz)
        val ocupados = copias.flatMap { listOfNotNull(it.archivo.ruta, it.conserva?.ruta) }.toSet()
        val resto = todos.filter { it.ruta !in ocupados }
        val descargas = File(raiz, "Download")
        val porGrupo = resto.groupBy { a ->
            when {
                ext(a.ruta) in INSTALADORES -> Grupo.INSTALADORES
                conocido(a.ruta) && a.bytes >= GRANDE -> Grupo.GRANDES
                a.ruta.startsWith(descargas) && ahora - a.fecha > ANTIGUA_MS -> Grupo.DESCARGAS
                else -> null
            }
        }
        return Grupo.entries.associateWith { g ->
            (if (g == Grupo.COPIAS) copias else porGrupo[g].orEmpty().map { Elemento(it) })
                .sortedByDescending { it.archivo.bytes }
        }.filterValues { it.isNotEmpty() }
    }

    private fun copias(archivos: List<Archivo>, raiz: File): List<Elemento> {
        val camara = File(raiz, "DCIM")
        // Leer es lento: primero se comparan tamaños, luego el principio y solo al final todo el contenido.
        return archivos.groupBy { it.bytes }.values.filter { it.size > 1 }
            .flatMap { mismos -> mismos.groupBy { huella(it.ruta, 64 * 1024L) }.filterKeys { it != null }.values }
            .filter { it.size > 1 }
            .flatMap { mismos -> mismos.groupBy { huella(it.ruta, Long.MAX_VALUE) }.filterKeys { it != null }.values }
            .filter { it.size > 1 }
            .flatMap { iguales ->
                // Se queda la de la cámara y, si no hay, la más antigua.
                val orden = iguales.sortedWith(
                    compareBy<Archivo>({ !it.ruta.startsWith(camara) }, { it.fecha }, { it.ruta.path }),
                )
                orden.drop(1).map { Elemento(it, conserva = orden.first()) }
            }
    }

    private fun huella(f: File, limite: Long): String? = runCatching {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { flujo ->
            val buf = ByteArray(64 * 1024)
            var quedan = limite
            while (quedan > 0) {
                val n = flujo.read(buf, 0, minOf(buf.size.toLong(), quedan).toInt())
                if (n < 0) break
                md.update(buf, 0, n)
                quedan -= n
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    /** Omite lo que cambió desde el análisis y las copias cuyo original ya no está. */
    fun borrar(elementos: List<Elemento>): ResultadoBorrado {
        val borrados = elementos.filter { e ->
            e.archivo.intacto() && e.conserva?.intacto() != false && e.archivo.ruta.delete()
        }
        return ResultadoBorrado(borrados.map { it.archivo.ruta }, borrados.sumOf { it.archivo.bytes }, elementos.size - borrados.size)
    }
}
