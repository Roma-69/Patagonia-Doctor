package com.doctormovil.app

import android.Manifest
import android.os.Build
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val Claro = lightColorScheme(
    primary = Color(0xFF0B5563), onPrimary = Color.White,
    secondaryContainer = Color(0xFFCDE5EA), onSecondaryContainer = Color(0xFF06313A),
    background = Color(0xFFF5F8F8), surface = Color(0xFFF5F8F8), surfaceContainer = Color(0xFFE8EFF0),
    surfaceContainerLow = Color.White, onSurface = Color(0xFF142326), onBackground = Color(0xFF142326),
    onSurfaceVariant = Color(0xFF4A5E62), outlineVariant = Color(0xFFD3DEE0), error = Color(0xFFB3401F),
)
private val Oscuro = darkColorScheme(
    primary = Color(0xFF82CFDF), onPrimary = Color(0xFF00363F),
    secondaryContainer = Color(0xFF1E4A53), onSecondaryContainer = Color(0xFFCDE5EA),
    background = Color(0xFF0E1718), surface = Color(0xFF0E1718), surfaceContainer = Color(0xFF233235),
    surfaceContainerLow = Color(0xFF182527), onSurface = Color(0xFFE0EAEC), onBackground = Color(0xFFE0EAEC),
    onSurfaceVariant = Color(0xFFA5B8BC), outlineVariant = Color(0xFF2F4144), error = Color(0xFFFFB59E),
)

@Composable
fun TemaDoctor(contenido: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Oscuro else Claro, content = contenido)

private enum class Seccion(val titulo: String, val corto: String, val icono: Int, val dentroDe: Seccion? = null) {
    INICIO("Patagonia Doctor", "Inicio", R.drawable.ic_inicio),
    WIFI("Conexión WiFi", "WiFi", R.drawable.ic_wifi),
    APPS("Apps instaladas", "Apps", R.drawable.ic_apps),
    FONDO("Segundo plano", "Activas", R.drawable.ic_capas),
    ERRORES("Errores", "Errores", R.drawable.ic_error),
    LIMPIEZA("Limpieza de archivos", "Inicio", R.drawable.ic_inicio, INICIO),
    HISTORIAL("Historial del WiFi", "WiFi", R.drawable.ic_wifi, WIFI),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Pantalla(m: Modelo) {
    var seccion by rememberSaveable { mutableStateOf(Seccion.INICIO) }
    BackHandler(seccion != Seccion.INICIO) { seccion = seccion.dentroDe ?: Seccion.INICIO }
    val c = LocalContext.current
    val ejecutar: (Accion) -> Unit = {
        when (it) {
            Accion.LIMPIEZA -> seccion = Seccion.LIMPIEZA
            Accion.HISTORIAL -> seccion = Seccion.HISTORIAL
            Accion.BATERIA -> Abrir.bateria(c)
            Accion.WIFI -> Abrir.wifi(c)
            Accion.DNS -> Abrir.dns(c, m.prueba?.let(Consejos::mejorDns)?.host)
            Accion.APPS -> seccion = Seccion.APPS
            Accion.SEGUNDO_PLANO -> seccion = Seccion.FONDO
            Accion.ERRORES -> seccion = Seccion.ERRORES
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(seccion.titulo, fontWeight = FontWeight.SemiBold) },
                actions = {
                    if (seccion != Seccion.WIFI && seccion.dentroDe == null) TextButton(onClick = { m.analizar() }, enabled = !m.analizando) {
                        Text(if (m.analizando) "Analizando…" else "Analizar")
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                Seccion.entries.filter { it.dentroDe == null }.forEach {
                    NavigationBarItem(
                        selected = it == seccion || it == seccion.dentroDe,
                        onClick = { seccion = it },
                        icon = { Icon(painterResource(it.icono), null) },
                        label = { Text(it.corto, maxLines = 1) },
                    )
                }
            }
        },
    ) { margen ->
        Box(Modifier.padding(margen).fillMaxSize()) {
            val a = m.analisis
            when {
                seccion == Seccion.WIFI -> Wifi(m, ejecutar)
                seccion == Seccion.LIMPIEZA -> PantallaLimpieza(m)
                seccion == Seccion.HISTORIAL -> PantallaHistorial(m)
                a == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                seccion == Seccion.INICIO -> Inicio(a, m, ejecutar)
                seccion == Seccion.APPS -> Apps(a)
                seccion == Seccion.FONDO -> Fondo(a)
                else -> Errores(a)
            }
        }
    }
}

@Composable
private fun Lista(contenido: LazyListScope.() -> Unit) = LazyColumn(
    Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    content = contenido,
)

@Composable
internal fun Suave(t: String, modifier: Modifier = Modifier) =
    Text(t, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
internal fun Titulo(t: String) = Text(t, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

@Composable
internal fun Tarjeta(contenido: @Composable ColumnScope.() -> Unit) = Card(
    Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
) { Column(Modifier.padding(16.dp), Arrangement.spacedBy(6.dp), content = contenido) }

@Composable
private fun TarjetaConsejo(x: Consejo, ejecutar: (Accion) -> Unit) = Tarjeta {
    Titulo(x.titulo)
    Suave(x.detalle)
    if (x.boton != null && x.accion != null) FilledTonalButton({ ejecutar(x.accion) }) { Text(x.boton) }
}

@Composable
private fun Dato(nombre: String, valor: String, alerta: Boolean = false) = Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
    Suave(nombre, Modifier.weight(1f))
    Text(
        valor, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
        color = if (alerta) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun Medidor(valor: Float, alerta: Boolean) = LinearProgressIndicator(
    progress = { valor.coerceIn(0f, 1f) },
    modifier = Modifier.fillMaxWidth(),
    color = if (alerta) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
    trackColor = MaterialTheme.colorScheme.surfaceContainer,
    drawStopIndicator = {},
)

@Composable
private fun Barra(nombre: String, libre: Long, total: Long, alerta: Boolean) {
    Dato(nombre, "${tamano(libre)} libres de ${tamano(total)}", alerta)
    Medidor((total - libre).toFloat() / total.coerceAtLeast(1), alerta)
}

@Composable
private fun PedirAcceso(motivo: String) {
    val c = LocalContext.current
    Tarjeta {
        Titulo("Falta un permiso")
        Suave("$motivo Activa «Patagonia Doctor» en Acceso a datos de uso. Esa información no sale del teléfono.")
        Button({ Abrir.accesoUso(c) }) { Text("Dar permiso") }
    }
}

@Composable
private fun TarjetaVigilancia(m: Modelo) {
    val c = LocalContext.current
    val v = m.vigilancia
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { concedido ->
        // Si ya lo rechazó antes, Android no vuelve a preguntar: hay que ir a Ajustes.
        if (concedido) m.vigilar(true) else Abrir.notificaciones(c)
    }
    val cambiar: (Boolean) -> Unit = { activar ->
        when {
            !activar || Vigilancia.puedeAvisar(c) -> m.vigilar(activar)
            Build.VERSION.SDK_INT >= 33 -> pedir.launch(Manifest.permission.POST_NOTIFICATIONS)
            else -> Abrir.notificaciones(c)
        }
    }
    Tarjeta {
        Row(
            Modifier.fillMaxWidth().toggleable(v.activa, role = Role.Switch, onValueChange = cambiar),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Titulo("Vigilancia automática")
                Suave(
                    if (v.activa) "Revisa el teléfono cada 6 horas y te avisa si aparece un problema nuevo."
                    else "Actívala para recibir un aviso cuando aparezca un problema nuevo.",
                )
            }
            Switch(v.activa, null)
        }
        if (v.activa) Suave(v.ultima?.let { "Última revisión: ${hace(it)}" } ?: "La primera revisión será en unas 6 horas.")
    }
}

@Composable
private fun Inicio(a: Analisis, m: Modelo, ejecutar: (Accion) -> Unit) = Lista {
    item {
        val n = a.consejos.size
        Text(
            when (n) {
                0 -> if (a.accesoUso) "No encontré problemas" else "Análisis incompleto"
                1 -> "Hay 1 cosa por revisar"
                else -> "Hay $n cosas por revisar"
            },
            style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold,
        )
    }
    if (!a.accesoUso) item { PedirAcceso("Lo necesito para saber qué apps no usas y cuáles trabajan en segundo plano.") }
    items(a.consejos) { TarjetaConsejo(it, ejecutar) }
    item { TarjetaVigilancia(m) }
    item {
        Tarjeta {
            Titulo("Limpieza de archivos")
            Suave("Encuentra videos pesados, archivos repetidos, instaladores y descargas viejas. Tú eliges qué borrar.")
            FilledTonalButton({ ejecutar(Accion.LIMPIEZA) }) { Text("Buscar archivos") }
        }
    }
    item {
        val s = a.sistema
        Tarjeta {
            Titulo("Estado del teléfono")
            Barra("Memoria", s.ramLibre, s.ramTotal, s.ramBaja)
            Barra("Almacenamiento", s.discoLibre, s.discoTotal, s.discoLibre * 10 < s.discoTotal)
            Dato("Batería", "${s.bateria}%")
            Dato("Temperatura", "%.1f °C".format(s.temperatura), s.temperatura >= 42)
            val h = s.encendidoMs / 3_600_000
            Dato("Encendido desde hace", if (h >= 24) "${h / 24} d ${h % 24} h" else "$h h ${s.encendidoMs / 60_000 % 60} min")
        }
    }
}

@Composable
private fun Wifi(m: Modelo, ejecutar: (Accion) -> Unit) {
    val c = LocalContext.current
    val e by produceState(remember { Red.estado(c) }) {
        while (true) {
            delay(1500)
            value = withContext(Dispatchers.IO) { Red.estado(c) }
        }
    }
    val p = m.prueba
    Lista {
        item {
            Tarjeta {
                val s = e.senal
                Text(
                    when {
                        !e.conectado -> "Sin conexión"
                        !e.esWifi -> "Usas datos móviles u otra red"
                        s == null -> "Conectado por WiFi"
                        s >= -55 -> "Señal excelente"
                        s >= -67 -> "Señal buena"
                        s >= -75 -> "Señal regular"
                        else -> "Señal mala"
                    },
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold,
                )
                if (s != null) {
                    Medidor((s + 90) / 50f, s < -70)
                    Suave("Se actualiza en vivo: camina por la casa para encontrar el mejor lugar.")
                    Dato("Intensidad", "$s dBm", s < -70)
                }
                e.frecuencia?.let { Dato("Banda", if (it < 3000) "2,4 GHz" else if (it < 5925) "5 GHz" else "6 GHz") }
                e.enlaceMbps?.let { Dato("Enlace con el router", "$it Mbps") }
            }
        }
        item {
            Button({ m.probarRed() }, Modifier.fillMaxWidth(), enabled = m.pasoRed == null && e.conectado) {
                Text(m.pasoRed ?: if (p == null) "Probar conexión" else "Probar otra vez")
            }
            Suave("Gasta unos 10 MB. Se conecta a Cloudflare, Google y Quad9 para medir.", Modifier.padding(top = 6.dp))
        }
        items(Consejos.wifi(e, p)) { TarjetaConsejo(it, ejecutar) }
        if (p != null) item { Resultados(p, e.esWifi) }
        item {
            Tarjeta {
                Titulo("Historial del WiFi")
                Suave("Descubre a qué horas falla tu internet y comparte un informe con tu operador.")
                FilledTonalButton({ ejecutar(Accion.HISTORIAL) }) { Text("Ver historial") }
            }
        }
    }
}

private fun ms(x: Double?) = if (x == null) "Sin respuesta" else "%.0f ms".format(x)

@Composable
private fun Resultados(p: PruebaRed, esWifi: Boolean) = Tarjeta {
    Titulo("Resultados")
    Dato("Velocidad de bajada", p.bajadaMbps?.let { "%.1f Mbps".format(it) } ?: "No se pudo medir")
    if (esWifi) p.router?.let { Dato("Respuesta del router", ms(it.medio)) }
    Dato("Respuesta de internet", ms(p.internet.medio))
    p.internet.variacion?.let { Dato("Variación", ms(it)) }
    p.internet.perdida?.let { Dato("Datos perdidos", "$it%", it >= 10) }
    HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
    (listOfNotNull(p.dnsActual) + p.dns).forEach { Dato("DNS: ${it.nombre}", ms(it.ms)) }
}

@Composable
private fun IconoApp(paquete: String) {
    val pm = LocalContext.current.packageManager
    val img by produceState<ImageBitmap?>(null, paquete) {
        value = withContext(Dispatchers.IO) {
            runCatching { pm.getApplicationIcon(paquete).toBitmap(96, 96).asImageBitmap() }.getOrNull()
        }
    }
    Box(Modifier.size(40.dp)) { img?.let { Image(it, null, Modifier.fillMaxSize()) } }
}

@Composable
private fun FilaApp(
    paquete: String,
    nombre: String,
    detalle: String,
    alerta: String? = null,
    botones: @Composable RowScope.() -> Unit,
) = Tarjeta {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconoApp(paquete)
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(nombre, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Suave(detalle)
            if (alerta != null) Text(alerta, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.End, content = botones)
}

internal fun hace(t: Long) =
    DateUtils.getRelativeTimeSpanString(t, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

@Composable
private fun Apps(a: Analisis) {
    val c = LocalContext.current
    var soloSinUso by rememberSaveable { mutableStateOf(false) }
    val sinUso = a.apps.filter { it.sinUso(a.hora) }
    val lista = if (soloSinUso) sinUso else a.apps
    Lista {
        if (!a.accesoUso) item { PedirAcceso("Lo necesito para saber cuándo usaste cada app y cuánto ocupa de verdad.") }
        else item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!soloSinUso, { soloSinUso = false }, { Text("Todas (${a.apps.size})") })
                FilterChip(soloSinUso, { soloSinUso = true }, { Text("Sin usar 30 días (${sinUso.size})") })
            }
        }
        if (lista.isEmpty()) item {
            Suave(if (soloSinUso) "Ninguna app lleva más de 30 días sin usarse." else "No hay apps instaladas por ti.")
        }
        items(lista, key = { it.paquete }) { x ->
            val uso = when {
                !a.accesoUso -> null
                x.ultimoUso != null -> "usada ${hace(x.ultimoUso)}"
                else -> "sin uso registrado"
            }
            val cache = if (x.cache > 50_000_000) "${tamano(x.cache)} de caché" else null
            FilaApp(
                x.paquete, x.nombre, listOfNotNull(tamano(x.bytes), cache, uso).joinToString(" · "),
                if (!x.tieneIcono) "No aparece en el menú de apps" else null,
            ) {
                TextButton({ Abrir.ficha(c, x.paquete) }) { Text("Ver ficha") }
                TextButton({ Abrir.desinstalar(c, x.paquete) }) { Text("Desinstalar") }
            }
        }
    }
}

@Composable
private fun Fondo(a: Analisis) {
    val c = LocalContext.current
    Lista {
        if (!a.accesoUso) {
            item { PedirAcceso("Lo necesito para ver qué apps trabajan sin que las abras.") }
            return@Lista
        }
        item { Suave("Apps que mantuvieron un servicio activo en las últimas 24 horas. Para detener una, abre su ficha y toca «Forzar detención». En «Batería» puedes limitar su trabajo en segundo plano.") }
        if (a.actividad.servicios.isEmpty()) item { Suave("Ninguna app lo hizo.") }
        items(a.actividad.servicios, key = { it.paquete }) { x ->
            val veces = if (x.arranques == 1) "arrancó 1 vez" else "arrancó ${x.arranques} veces"
            FilaApp(
                x.paquete, x.nombre, (if (x.activoAhora) "Activa ahora · " else "Detenida · ") + veces,
                if (x.bucle) "Posible bucle: arranca sin parar" else null,
            ) {
                TextButton({ Abrir.ficha(c, x.paquete) }) { Text("Abrir ficha") }
            }
        }
    }
}

@Composable
private fun ActivarErrores() {
    val c = LocalContext.current
    val permisos = listOf("READ_LOGS", "READ_DROPBOX_DATA")
    val orden = "adb shell \"" + permisos.joinToString("; ") { "pm grant ${c.packageName} android.permission.$it" } + "\""
    Tarjeta {
        Titulo("Activar la lectura de errores")
        Suave("Android solo deja ver los fallos de otras apps si lo autorizas una vez desde una computadora. Activa la depuración USB, conecta el teléfono y ejecuta:")
        SelectionContainer { Text(orden, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
        FilledTonalButton({ Abrir.copiar(c, orden) }) { Text("Copiar orden") }
    }
}

@Composable
private fun Errores(a: Analisis) {
    val c = LocalContext.current
    Lista {
        if (!a.accesoUso) {
            item { PedirAcceso("Es el primer paso para leer los errores de otras apps.") }
            return@Lista
        }
        if (!a.puedeLeerFallos) {
            item { ActivarErrores() }
            return@Lista
        }
        item { Suave("Fallos de los últimos 7 días. Prueba en este orden: actualizar la app, borrar su caché desde la ficha y, si sigue igual, reinstalarla.") }
        if (a.fallos.isEmpty()) item { Suave("Ninguna app falló.") }
        items(a.fallos, key = { it.paquete }) { x ->
            val partes = listOfNotNull(
                x.cierres.takeIf { it > 0 }?.let { if (it == 1) "1 cierre" else "$it cierres" },
                x.bloqueos.takeIf { it > 0 }?.let { if (it == 1) "1 bloqueo" else "$it bloqueos" },
                hace(x.ultimo),
            )
            FilaApp(x.paquete, x.nombre, partes.joinToString(" · "), x.causa) {
                TextButton({ Abrir.ficha(c, x.paquete) }) { Text("Abrir ficha") }
            }
        }
    }
}
