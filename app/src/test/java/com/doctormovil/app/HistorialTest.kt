package com.doctormovil.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class HistorialTest {
    private val min = 60_000L
    private fun bien(t: Long) = Muestra(t, 2.0, 20.0, 0, -50)
    private fun corte(t: Long) = Muestra(t, 2.0, null, 100, -50)

    @Test fun guardaYLeeLaMismaMuestra() {
        val completa = Muestra(123, 1.5, 20.25, 20, -60, 98.7)
        assertEquals(completa, Muestra.leer(completa.linea()))
        assertEquals(corte(5), Muestra.leer(corte(5).linea()))
    }

    @Test fun ignoraLineasDanadas() {
        assertNull(Muestra.leer(""))
        assertNull(Muestra.leer("1,2"))
        assertNull(Muestra.leer("x,,,0,,"))
    }

    @Test fun clasifica() {
        assertEquals(Calidad.BIEN, bien(0).calidad)
        assertEquals(Calidad.CORTE, corte(0).calidad)
        assertEquals(Calidad.LENTO, bien(0).copy(internetMs = 400.0).calidad)
        assertEquals(Calidad.LENTO, bien(0).copy(perdida = 40).calidad)
    }

    @Test fun uneCortesSeguidosYSeparaLosDemas() {
        val m = listOf(bien(0), corte(15 * min), corte(30 * min), bien(45 * min), corte(60 * min))
        assertEquals(listOf(Corte(15 * min, 30 * min, 2), Corte(60 * min, 60 * min, 1)), Historial.cortes(m))
    }

    @Test fun unHuecoLargoSeparaCortes() =
        assertEquals(2, Historial.cortes(listOf(corte(0), corte(300 * min))).size)

    @Test fun agrupaPorHoraLocal() {
        val h = Historial.porHora(listOf(bien(30 * min), corte(40 * min)), TimeZone.getTimeZone("GMT-03:00"))
        assertEquals(24, h.size)
        assertEquals(Hora(21, 2, 1), h[21])
        assertEquals(50, h[21].porcentaje)
    }

    @Test fun elInformeSoloListaCortesSiHubo() {
        assertTrue(Historial.informe(listOf(bien(0), corte(min))).contains("Cortes de internet"))
        assertFalse(Historial.informe(listOf(bien(0))).contains("Cortes de internet"))
    }
}
