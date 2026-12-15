package com.doctormovil.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicaTest {
    private val min = 60_000L

    @Test fun seisArranquesSeguidosSonBucle() = assertTrue(Bucles.esBucle(List(6) { it * min }))
    @Test fun arranquesRepartidosNoSonBucle() = assertFalse(Bucles.esBucle(List(20) { it * 30 * min }))
    @Test fun sinArranquesNoHayBucle() = assertEquals(0, Bucles.maximoEnVentana(emptyList()))
    @Test fun elOrdenNoImporta() = assertTrue(Bucles.esBucle(List(6) { it * min }.reversed()))

    @Test fun interpretaPing() {
        val salida = "10 packets transmitted, 9 received, 10% packet loss, time 1800ms\nrtt min/avg/max/mdev = 1.1/2.5/9.0/0.7 ms"
        assertEquals(Ping(2.5, 0.7, 10), Red.interpretarPing(salida))
    }

    @Test fun pingSinRespuesta() =
        assertEquals(Ping(null, null, 100), Red.interpretarPing("10 packets transmitted, 0 received, 100% packet loss, time 1800ms"))

    private val wifiBueno = EstadoWifi(true, true, -50, 5180, 400)
    private fun prueba(actual: Double?, otro: Double?, router: Ping? = null) =
        PruebaRed(router, Ping(10.0, 1.0, 0), Dns("a", null, actual), listOf(Dns("b", "b", otro)), 50.0)

    @Test fun recomiendaDnsClaramenteMejor() = assertEquals("b", Consejos.mejorDns(prueba(60.0, 15.0))?.nombre)
    @Test fun noRecomiendaPorDiferenciaMinima() = assertNull(Consejos.mejorDns(prueba(20.0, 15.0)))
    @Test fun routerQueIgnoraPingNoEsProblema() =
        assertTrue(Consejos.wifi(wifiBueno, prueba(20.0, 15.0, Ping(null, null, 100))).isEmpty())
    @Test fun routerConPerdidasSiEsProblema() =
        assertEquals(1, Consejos.wifi(wifiBueno, prueba(20.0, 15.0, Ping(5.0, 1.0, 30))).size)

    private val ahora = 400 * DIA_MS
    private fun problema(vararg claves: String) = Consejo("t", "d", claves = claves.toSet())

    @Test fun avisaDeProblemaNuevo() = assertEquals(1, Vigilancia.nuevos(listOf(problema("espacio")), emptyMap(), ahora).size)
    @Test fun noRepiteElMismoAviso() =
        assertTrue(Vigilancia.nuevos(listOf(problema("espacio")), mapOf("espacio" to ahora - DIA_MS), ahora).isEmpty())
    @Test fun recuerdaALaSemana() =
        assertEquals(1, Vigilancia.nuevos(listOf(problema("espacio")), mapOf("espacio" to ahora - 7 * DIA_MS), ahora).size)
    @Test fun avisaSiFallaOtraApp() =
        assertEquals(1, Vigilancia.nuevos(listOf(problema("fallo:a", "fallo:b")), mapOf("fallo:a" to ahora), ahora).size)
    @Test fun consejoMenorNoAvisa() = assertTrue(Vigilancia.nuevos(listOf(problema()), emptyMap(), ahora).isEmpty())
    private fun app(instalada: Long, uso: Long?, icono: Boolean = true) = AppInfo("p", "n", 1, 0, instalada, uso, icono)

    @Test fun appRecienInstaladaNoCuenta() = assertFalse(app(ahora - DIA_MS, null).sinUso(ahora))
    @Test fun appAbandonada() = assertTrue(app(DIA_MS, ahora - 60 * DIA_MS).sinUso(ahora))
    @Test fun appSinIconoNoCuenta() = assertFalse(app(DIA_MS, null, false).sinUso(ahora))
}
