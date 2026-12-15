package com.doctormovil.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.SystemClock
import java.io.ByteArrayOutputStream
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URL
import kotlin.random.Random

data class EstadoWifi(
    val conectado: Boolean,
    val esWifi: Boolean,
    val senal: Int?,
    val frecuencia: Int?,
    val enlaceMbps: Int?,
)

data class Ping(val medio: Double?, val variacion: Double?, val perdida: Int?)
data class Dns(val nombre: String, val host: String?, val ms: Double?)
data class PruebaRed(
    val router: Ping?,
    val internet: Ping,
    val dnsActual: Dns?,
    val dns: List<Dns>,
    val bajadaMbps: Double?,
)

object Red {
    @Suppress("DEPRECATION")
    fun estado(c: Context): EstadoWifi {
        val cm = c.getSystemService(ConnectivityManager::class.java)
        val cap = cm.getNetworkCapabilities(cm.activeNetwork)
            ?: return EstadoWifi(false, false, null, null, null)
        if (!cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return EstadoWifi(true, false, null, null, null)
        val info = cap.transportInfo as? WifiInfo
            ?: c.applicationContext.getSystemService(WifiManager::class.java).connectionInfo
        return EstadoWifi(
            conectado = true,
            esWifi = true,
            senal = info?.rssi?.takeIf { it in -120..-1 },
            frecuencia = info?.frequency?.takeIf { it > 0 },
            enlaceMbps = info?.linkSpeed?.takeIf { it > 0 },
        )
    }

    /** Bloqueante: llamar siempre fuera del hilo principal. */
    fun probar(c: Context, paso: (String) -> Unit): PruebaRed {
        val cm = c.getSystemService(ConnectivityManager::class.java)
        val enlace = cm.getLinkProperties(cm.activeNetwork)
        paso("Midiendo la respuesta del router…")
        val router = puerta(enlace)?.hostAddress?.let { ping(it) }
        paso("Midiendo la respuesta de internet…")
        val internet = ping("1.1.1.1")
        paso("Comparando servidores DNS…")
        val actual = enlace?.dnsServers?.firstOrNull()?.let { Dns("el que usas ahora", null, medirDns(it)) }
        val otros = listOf(
            Triple("Cloudflare", "one.one.one.one", "1.1.1.1"),
            Triple("Google", "dns.google", "8.8.8.8"),
            Triple("Quad9", "dns.quad9.net", "9.9.9.9"),
        ).map { (nombre, host, ip) -> Dns(nombre, host, medirDns(InetAddress.getByName(ip))) }
        paso("Midiendo la velocidad de bajada…")
        return PruebaRed(router, internet, actual, otros, bajada())
    }

    private fun puerta(enlace: LinkProperties?) =
        enlace?.routes?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.takeIf { !it.isAnyLocalAddress }

    /**
     * Medición ligera para el historial. Va atada al WiFi: cuando este se queda sin internet,
     * Android pasa a los datos móviles y una prueba normal no vería el corte.
     * Devuelve null si no hay WiFi o si Android bloquea la red de la app en ese momento.
     */
    @Suppress("DEPRECATION")
    fun muestra(c: Context): Muestra? {
        val cm = c.getSystemService(ConnectivityManager::class.java)
        val wifi = cm.allNetworks.firstOrNull { n ->
            cm.getNetworkCapabilities(n)?.let {
                it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && it.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            } == true
        } ?: return null
        val hora = System.currentTimeMillis()
        val info = cm.getNetworkCapabilities(wifi)?.transportInfo as? WifiInfo
            ?: c.applicationContext.getSystemService(WifiManager::class.java).connectionInfo
        val router = puerta(cm.getLinkProperties(wifi))?.let { p -> List(3) { conectar(wifi, p, 80, rechazoVale = true) }.filterNotNull().minOrNull() }
        val senal = info?.rssi?.takeIf { it in -120..-1 }
        for (ip in listOf("1.1.1.1", "8.8.8.8", "9.9.9.9")) {
            val destino = InetAddress.getByName(ip)
            val intentos = 5
            val primeros = List(2) { conectar(wifi, destino, 443) }
            if (primeros.all { it == null }) continue // este servidor no contesta: se prueba otro antes de culpar a la red
            val tiempos = (primeros + List(intentos - 2) { conectar(wifi, destino, 443) }).filterNotNull().sorted()
            return Muestra(hora, router, tiempos[tiempos.size / 2], (intentos - tiempos.size) * 100 / intentos, senal)
        }
        if (cm.activeNetwork == null && router == null) return null
        return Muestra(hora, router, null, 100, senal)
    }

    /**
     * Milisegundos hasta que el equipo contesta. Si el router rechaza la conexión, también contestó;
     * en un servidor de internet, en cambio, el rechazo suele venir de un router sin línea.
     */
    private fun conectar(red: Network, destino: InetAddress, puerto: Int, rechazoVale: Boolean = false): Double? {
        val inicio = SystemClock.elapsedRealtimeNanos()
        fun ms() = (SystemClock.elapsedRealtimeNanos() - inicio) / 1e6
        return try {
            red.socketFactory.createSocket().use { it.connect(InetSocketAddress(destino, puerto), 2000) }
            ms()
        } catch (e: ConnectException) {
            if (rechazoVale && e.message.orEmpty().contains("ECONNREFUSED")) ms() else null
        } catch (_: Exception) {
            null
        }
    }

    private fun ping(ip: String): Ping = runCatching {
        val p = ProcessBuilder("/system/bin/ping", "-c", "10", "-i", "0.2", "-W", "2", ip).redirectErrorStream(true).start()
        interpretarPing(p.inputStream.bufferedReader().readText())
    }.getOrDefault(Ping(null, null, null))

    fun interpretarPing(salida: String): Ping {
        val perdida = Regex("""([\d.]+)% packet loss""").find(salida)?.groupValues?.get(1)?.toDouble()?.toInt()
        val rtt = Regex("""= [\d.]+/([\d.]+)/[\d.]+/([\d.]+) ms""").find(salida)?.groupValues
        return Ping(rtt?.get(1)?.toDouble(), rtt?.get(2)?.toDouble(), perdida)
    }

    /** Mediana de varias consultas; null si falla más de una. */
    private fun medirDns(servidor: InetAddress): Double? {
        val tiempos = listOf("wikipedia.org", "android.com", "mozilla.org", "github.com", "bbc.com")
            .mapNotNull { consulta(servidor, it) }.sorted()
        return if (tiempos.size >= 4) tiempos[tiempos.size / 2] else null
    }

    private fun consulta(servidor: InetAddress, dominio: String): Double? = runCatching {
        val id = Random.nextInt(0x10000)
        val q = ByteArrayOutputStream()
        q.write(byteArrayOf((id shr 8).toByte(), id.toByte(), 1, 0, 0, 1, 0, 0, 0, 0, 0, 0))
        dominio.split('.').forEach {
            q.write(it.length)
            q.write(it.toByteArray())
        }
        q.write(byteArrayOf(0, 0, 1, 0, 1))
        val datos = q.toByteArray()
        DatagramSocket().use { s ->
            s.soTimeout = 1500
            s.connect(servidor, 53)
            val inicio = SystemClock.elapsedRealtimeNanos()
            s.send(DatagramPacket(datos, datos.size))
            val r = DatagramPacket(ByteArray(1500), 1500)
            s.receive(r)
            check(r.data[0] == datos[0] && r.data[1] == datos[1])
            (SystemClock.elapsedRealtimeNanos() - inicio) / 1e6
        }
    }.getOrNull()

    /** Descarga como máximo 10 MB o durante 8 segundos. */
    private fun bajada(): Double? = runCatching {
        val con = URL("https://speed.cloudflare.com/__down?bytes=10000000").openConnection() as HttpURLConnection
        con.connectTimeout = 5000
        con.readTimeout = 5000
        try {
            con.inputStream.use { flujo ->
                val buf = ByteArray(64 * 1024)
                var total = 0L
                var seg = 0.0
                val inicio = SystemClock.elapsedRealtimeNanos()
                while (seg < 8) {
                    val n = flujo.read(buf)
                    if (n < 0) break
                    total += n
                    seg = (SystemClock.elapsedRealtimeNanos() - inicio) / 1e9
                }
                if (total < 100_000 || seg <= 0) null else total * 8 / seg / 1e6
            }
        } finally {
            con.disconnect()
        }
    }.getOrNull()
}
