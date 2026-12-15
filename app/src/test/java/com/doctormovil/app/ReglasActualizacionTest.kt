package com.doctormovil.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReglasActualizacionTest {
    private val r = ReglasActualizacion

    private fun version(n: String, url: String = r.direccion(n), extra: String = "", bytes: Long = 10) =
        """{"tag_name":"v$n",$extra"assets":[{"browser_download_url":"$url","size":$bytes}]}"""

    @Test fun comparaPorNumeroYNoPorTexto() {
        assertTrue(r.esMasNueva("1.10.0", "1.9.9"))
        assertFalse(r.esMasNueva("1.4.0", "1.4.0"))
        assertFalse(r.esMasNueva("1.3.9", "1.4.0"))
        assertFalse(r.esMasNueva("2.0", "1.4.0"))
    }

    @Test fun eligeLaMasNuevaAunqueNoVengaPrimera() =
        assertEquals("1.10.0", r.ultima("[${version("1.9.0")},${version("1.10.0")},${version("1.2.0")}]")?.numero)

    @Test fun ignoraBorradoresYPruebas() = assertNull(
        r.ultima("[${version("2.0.0", extra = "\"draft\":true,")},${version("2.0.1", extra = "\"prerelease\":true,")}]"),
    )

    @Test fun soloAceptaLaDescargaOficialDeEsaVersion() {
        assertNull(r.ultima("[${version("2.0.0", url = "https://ejemplo.com/Patagonia-Doctor-2.0.0.apk")}]"))
        assertNull(r.ultima("[${version("2.0.0", url = r.direccion("1.0.0"))}]"))
        assertNull(r.ultima("[${version("2.0.0", bytes = r.MAX_BYTES + 1)}]"))
    }

    private val bueno = DatosApk(listOf(r.HUELLA), r.PAQUETE, "2.0.0", 20)

    @Test fun aceptaElApkOficial() = assertTrue(r.esConfiable(bueno, "2.0.0", 5))

    @Test fun rechazaApkFalsoOViejo() {
        assertFalse(r.esConfiable(bueno.copy(huellas = emptyList()), "2.0.0", 5))
        assertFalse(r.esConfiable(bueno.copy(huellas = listOf("00")), "2.0.0", 5))
        assertFalse(r.esConfiable(bueno.copy(huellas = listOf(r.HUELLA, "00")), "2.0.0", 5))
        assertFalse(r.esConfiable(bueno.copy(paquete = "otra.app"), "2.0.0", 5))
        assertFalse(r.esConfiable(bueno, "2.0.1", 5))
        assertFalse(r.esConfiable(bueno, "2.0.0", 20))
    }
}
