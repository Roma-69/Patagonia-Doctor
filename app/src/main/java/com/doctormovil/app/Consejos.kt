package com.doctormovil.app

import android.os.PowerManager

enum class Accion { LIMPIEZA, BATERIA, APPS, SEGUNDO_PLANO, ERRORES, WIFI, DNS, HISTORIAL }

/** [claves] identifica las causas que merecen un aviso; vacío si solo se muestra en la app. */
data class Consejo(
    val titulo: String,
    val detalle: String,
    val boton: String? = null,
    val accion: Accion? = null,
    val claves: Set<String> = emptySet(),
)

object Consejos {
    fun generales(
        s: EstadoSistema,
        apps: List<AppInfo>,
        act: Actividad,
        fallos: List<Fallo>,
        accesoUso: Boolean,
        ahora: Long,
    ) = buildList {
        val libre = s.discoLibre * 100 / s.discoTotal.coerceAtLeast(1)
        if (libre < 10) add(Consejo("Queda poco espacio ($libre%)", "Con menos del 10% libre, Android se vuelve lento. Borra archivos o apps que no uses.", "Liberar espacio", Accion.LIMPIEZA, setOf("espacio")))
        if (s.ramBaja) add(Consejo("La memoria está casi llena", "El sistema está cerrando apps para poder seguir. Revisa cuáles trabajan en segundo plano.", "Ver segundo plano", Accion.SEGUNDO_PLANO))
        if (s.calor >= PowerManager.THERMAL_STATUS_MODERATE || s.temperatura >= 42)
            add(Consejo("El teléfono está caliente", "Cuando se calienta, baja su velocidad para protegerse. Quítale la funda, deja de cargarlo y cierra juegos o cámara.", claves = setOf("calor")))
        if (s.ahorro) add(Consejo("El ahorro de batería está activo", "Reduce la velocidad y limita las apps. Desactívalo si notas lentitud.", "Abrir batería", Accion.BATERIA))
        val dias = s.encendidoMs / DIA_MS
        if (dias >= 7) add(Consejo("Lleva $dias días sin reiniciarse", "Reiniciar cierra procesos atascados. Mantén pulsado el botón de encendido y elige Reiniciar.", claves = setOf("reiniciar")))
        if (act.reinicios.size >= 3) add(Consejo("Se encendió ${act.reinicios.size} veces en 24 horas", "Si no lo apagaste tú, puede haber una app defectuosa o un fallo de batería. Prueba el modo seguro.", claves = setOf("encendidos")))
        val enBucle = act.servicios.filter { it.bucle }
        val bucles = enBucle.size
        if (bucles > 0) add(Consejo(if (bucles == 1) "1 app arranca sin parar" else "$bucles apps arrancan sin parar", "${nombres(enBucle.map { it.nombre })}. Muchos inicios en pocos minutos gastan batería y memoria.", "Ver cuáles", Accion.SEGUNDO_PLANO, enBucle.map { "bucle:${it.paquete}" }.toSet()))
        val queFallan = fallos.filter { it.cierres + it.bloqueos >= 2 }
        val conFallos = queFallan.size
        if (conFallos > 0) add(Consejo(if (conFallos == 1) "1 app falla repetidamente" else "$conFallos apps fallan repetidamente", "${nombres(queFallan.map { it.nombre })}. Hubo varios cierres o bloqueos esta semana.", "Ver errores", Accion.ERRORES, queFallan.map { "fallo:${it.paquete}" }.toSet()))
        val sinUso = if (accesoUso) apps.filter { it.sinUso(ahora) } else emptyList()
        if (sinUso.isNotEmpty()) add(Consejo(if (sinUso.size == 1) "1 app sin usar en 30 días" else "${sinUso.size} apps sin usar en 30 días", "Ocupan ${tamano(sinUso.sumOf { it.bytes })}. Puedes desinstalar las que no necesites.", "Revisar apps", Accion.APPS))
    }

    private fun nombres(n: List<String>) = n.take(3).joinToString(", ") + if (n.size > 3) " y ${n.size - 3} más" else ""

    fun wifi(e: EstadoWifi, p: PruebaRed?) = buildList {
        if (!e.conectado) {
            add(Consejo("No hay conexión", "Activa el WiFi y elige una red.", "Abrir WiFi", Accion.WIFI))
            return@buildList
        }
        if (e.senal != null && e.senal < -70) add(Consejo("La señal es débil", "Acércate al router o ponlo en un lugar alto y despejado. Si la casa es grande, ayuda un repetidor o una red mesh."))
        if (e.frecuencia != null && e.frecuencia < 3000 && (e.senal ?: -100) > -60)
            add(Consejo("Estás en la banda de 2,4 GHz", "Estás cerca del router. Si tu red ofrece 5 GHz, suele ser más rápida y con menos interferencias.", "Elegir red", Accion.WIFI))
        if (p == null) return@buildList
        if (p.internet.medio == null && p.bajadaMbps == null) {
            add(Consejo("Hay red, pero no internet", "Reinicia el router. Si es una red pública, puede pedirte iniciar sesión en el navegador.", "Abrir WiFi", Accion.WIFI))
            return@buildList
        }
        // Una pérdida del 100% suele significar que el equipo no contesta a ping, no que falle.
        if (e.esWifi && p.router != null && lento(p.router, 50.0))
            add(Consejo("El problema está entre el teléfono y el router", "El router responde lento o pierde datos. Reinícialo (30 segundos desenchufado) y acércate a él."))
        else if (lento(p.internet, 150.0))
            add(Consejo("El problema está en tu conexión a internet", "La respuesta de internet es lenta o se pierden datos. Reinicia el router y, si sigue igual, llama a tu operador."))
        mejorDns(p)?.let { add(Consejo("Hay un DNS más rápido: ${it.nombre}", "Las páginas empezarían a cargar antes. En Ajustes busca «DNS privado» y escribe ${it.host}", "Copiar y abrir ajustes", Accion.DNS)) }
    }

    private fun lento(p: Ping, limiteMs: Double) = (p.perdida ?: 0) in 10..99 || (p.medio ?: 0.0) > limiteMs

    /** Solo se recomienda cambiar si la mejora es apreciable. */
    fun mejorDns(p: PruebaRed): Dns? {
        val actual = p.dnsActual?.ms ?: return null
        return p.dns.filter { it.ms != null }.minByOrNull { it.ms!! }?.takeIf { actual - it.ms!! >= 20 }
    }
}

fun tamano(b: Long): String = when {
    b >= 1_000_000_000 -> "%.1f GB".format(b / 1e9)
    b >= 1_000_000 -> "%.0f MB".format(b / 1e6)
    else -> "%.0f kB".format(b / 1e3)
}
