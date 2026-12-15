package com.doctormovil.app

import org.json.JSONArray

data class VersionNueva(val numero: String, val apk: String, val bytes: Long)

/** Lo que dice un APK descargado. [huellas] queda vacía si la firma no es válida. */
data class DatosApk(val huellas: List<String>, val paquete: String?, val version: String?, val compilacion: Long)

/** Qué versión es más nueva, de dónde se acepta descargar y qué debe cumplir el APK. Sin Android, para poder probarlo. */
object ReglasActualizacion {
    const val URL_VERSIONES = "https://api.github.com/repos/Roma-69/Patagonia-Doctor/releases?per_page=30"
    const val PAQUETE = "com.doctormovil.app"

    /** SHA-256 del certificado con el que se firman las versiones oficiales. No cambia nunca. */
    const val HUELLA = "c5ead30d75705cee50a73fff008b03e19b0ccf8dc9671a63196625a7d91f0b4b"
    const val MAX_BYTES = 100L * 1024 * 1024

    private val VERSION = Regex("""^(\d{1,4})\.(\d{1,4})\.(\d{1,4})$""")

    private fun partes(v: String?) = VERSION.find(v.orEmpty())?.groupValues?.drop(1)?.map { it.toInt() }

    fun esMasNueva(candidata: String?, instalada: String?): Boolean {
        val a = partes(candidata) ?: return false
        val b = partes(instalada) ?: return false
        val i = (0..2).firstOrNull { a[it] != b[it] } ?: return false
        return a[i] > b[i]
    }

    /** La única dirección aceptada para cada versión. */
    fun direccion(numero: String) =
        "https://github.com/Roma-69/Patagonia-Doctor/releases/download/v$numero/Patagonia-Doctor-$numero.apk"

    /** La versión publicada más nueva, sin borradores ni versiones de prueba. */
    fun ultima(json: String): VersionNueva? {
        val lista = JSONArray(json)
        var mejor: VersionNueva? = null
        for (i in 0 until lista.length()) {
            val item = lista.optJSONObject(i) ?: continue
            if (item.optBoolean("draft") || item.optBoolean("prerelease")) continue
            val numero = item.optString("tag_name").removePrefix("v")
            if (partes(numero) == null) continue
            val archivos = item.optJSONArray("assets") ?: continue
            val apk = (0 until archivos.length()).mapNotNull { archivos.optJSONObject(it) }
                .firstOrNull { it.optString("browser_download_url") == direccion(numero) } ?: continue
            val bytes = apk.optLong("size")
            if (bytes !in 1..MAX_BYTES) continue
            if (mejor == null || esMasNueva(numero, mejor.numero)) mejor = VersionNueva(numero, direccion(numero), bytes)
        }
        return mejor
    }

    fun esConfiable(apk: DatosApk, anunciada: String, compilacionInstalada: Long) =
        apk.huellas == listOf(HUELLA) && apk.paquete == PAQUETE && apk.version == anunciada && apk.compilacion > compilacionInstalada
}
