package com.doctormovil.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile

class LimpiezaTest {
    @get:Rule val tmp = TemporaryFolder()
    private val ahora = System.currentTimeMillis()

    private fun crear(ruta: String, semilla: Int = ruta.hashCode(), bytes: Int = 200_000, dias: Int = 1): File =
        File(tmp.root, ruta).apply {
            parentFile!!.mkdirs()
            writeBytes(kotlin.random.Random(semilla).nextBytes(bytes))
            setLastModified(ahora - dias * DIA_MS)
        }

    private fun buscar() = Limpieza.buscar(tmp.root, ahora)
    private fun Map<Grupo, List<Elemento>>.rutas(g: Grupo) = this[g].orEmpty().map { it.archivo.ruta }.toSet()

    @Test fun conservaLaFotoDeLaCamara() {
        val camara = crear("DCIM/a.jpg", 1, dias = 1)
        val vieja = crear("Pictures/a.jpg", 1, dias = 50)
        val otra = crear("Download/a (1).jpg", 1, dias = 5)
        val r = buscar()
        assertEquals(setOf(vieja, otra), r.rutas(Grupo.COPIAS))
        assertTrue(r.getValue(Grupo.COPIAS).all { it.conserva!!.ruta == camara })
    }

    @Test fun mismoTamanoYPrincipioPeroDistintoFinalNoEsCopia() {
        val a = crear("DCIM/a.jpg", 1)
        File(tmp.root, "DCIM/b.jpg").writeBytes(a.readBytes().also { it[it.size - 1] = (it.last() + 1).toByte() })
        assertNull(buscar()[Grupo.COPIAS])
    }

    @Test fun elConservadoNoApareceEnOtroGrupo() {
        crear("Download/x.pdf", 2, dias = 200)
        crear("Download/y.pdf", 2, dias = 100)
        val r = buscar()
        assertEquals(1, r.getValue(Grupo.COPIAS).size)
        assertNull(r[Grupo.DESCARGAS])
    }

    @Test fun clasificaElResto() {
        val apk = crear("Download/juego.APK", dias = 200)
        val antigua = crear("Download/notas.txt", dias = 91)
        crear("Download/reciente.txt", dias = 5)
        crear("Documents/viejo.txt", dias = 400)
        val video = crear("Movies/v.mp4").also { f -> RandomAccessFile(f, "rw").use { it.setLength(Limpieza.GRANDE) } }
        val r = buscar()
        assertEquals(setOf(apk), r.rutas(Grupo.INSTALADORES))
        assertEquals(setOf(antigua), r.rutas(Grupo.DESCARGAS))
        assertEquals(setOf(video), r.rutas(Grupo.GRANDES))
    }

    @Test fun ignoraOcultosYDatosDeApps() {
        crear(".oculta/a.apk")
        crear("Android/data/com.x/b.apk")
        crear("Android/obb/com.x/c.apk")
        val whatsapp = crear("Android/media/com.whatsapp/d.apk")
        assertEquals(setOf(whatsapp), buscar().rutas(Grupo.INSTALADORES))
    }

    @Test fun borraCopiaYConservaOriginal() {
        val original = crear("DCIM/a.jpg", 1)
        val copia = crear("Pictures/a.jpg", 1)
        val r = Limpieza.borrar(buscar().getValue(Grupo.COPIAS))
        assertEquals(ResultadoBorrado(listOf(copia), 200_000, 0), r)
        assertTrue(original.exists())
        assertFalse(copia.exists())
    }

    @Test fun noBorraLaCopiaSiElOriginalDesaparecio() {
        val original = crear("DCIM/a.jpg", 1)
        val copia = crear("Pictures/a.jpg", 1)
        val e = buscar().getValue(Grupo.COPIAS)
        original.delete()
        assertEquals(1, Limpieza.borrar(e).omitidos)
        assertTrue(copia.exists())
    }

    @Test fun noBorraLoQueCambioDespuesDeAnalizar() {
        val apk = crear("Download/a.apk")
        val e = buscar().getValue(Grupo.INSTALADORES)
        apk.appendText("nuevo")
        assertEquals(1, Limpieza.borrar(e).omitidos)
        assertTrue(apk.exists())
    }
}
