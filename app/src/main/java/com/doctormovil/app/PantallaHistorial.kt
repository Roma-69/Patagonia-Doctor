package com.doctormovil.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun PantallaHistorial(m: Modelo) {
    val c = LocalContext.current
    // Las mediciones automáticas pueden llegar con la pantalla abierta.
    LaunchedEffect(Unit) {
        while (true) {
            m.leerHistorial()
            delay(5000)
        }
    }
    var dias by remember { mutableIntStateOf(7) }
    var confirmar by remember { mutableStateOf(false) }
    val desde = System.currentTimeMillis() - dias * DIA_MS
    val muestras = m.historial.filter { it.hora >= desde }
    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Interruptor(m) }
        if (m.historial.isEmpty()) {
            item { Tarjeta { Suave("Todavía no hay mediciones. También se guarda cada prueba que hagas en WiFi.") } }
            return@LazyColumn
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1 to "24 horas", 7 to "7 días", 30 to "30 días").forEach { (n, t) ->
                    Filtro(dias == n, t) { dias = n }
                }
            }
        }
        if (muestras.isEmpty()) {
            item { Tarjeta { Suave("No hay mediciones en este período.") } }
            return@LazyColumn
        }
        val cortes = Historial.cortes(muestras).reversed()
        item { Resumen(muestras, cortes.size) }
        item { GraficoHoras(Historial.porHora(muestras)) }
        if (cortes.isNotEmpty()) {
            item { Titulo("Cortes de internet") }
            items(cortes) { x ->
                Tarjeta {
                    Text(Historial.texto(x), style = MaterialTheme.typography.bodyLarge)
                    Suave(if (x.mediciones == 1) "1 medición sin internet" else "${x.mediciones} mediciones seguidas sin internet")
                }
            }
        }
        item {
            Button({ Abrir.compartir(c, Historial.informe(muestras)) }, Modifier.fillMaxWidth()) { Text("Compartir informe") }
            FilledTonalButton({ confirmar = true }, Modifier.fillMaxWidth()) { Text("Borrar historial") }
        }
    }
    if (confirmar) AlertDialog(
        onDismissRequest = { confirmar = false },
        title = { Text("¿Borrar el historial?") },
        text = { Text("Se borran todas las mediciones guardadas y no se pueden recuperar.") },
        confirmButton = { TextButton({ confirmar = false; m.vaciarHistorial() }) { Text("Borrar") } },
        dismissButton = { TextButton({ confirmar = false }) { Text("Cancelar") } },
    )
}

@Composable
private fun Interruptor(m: Modelo) = Tarjeta {
    Row(
        Modifier.fillMaxWidth().toggleable(m.registrando, role = Role.Switch, onValueChange = m::registrar),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Titulo("Medir automáticamente")
            Suave("Cada 15 minutos comprueba el WiFi sin gastar casi datos. Con el teléfono en reposo, Android puede espaciar las mediciones.")
        }
        Switch(m.registrando, null)
    }
}

@Composable
private fun Resumen(muestras: List<Muestra>, cortes: Int) = Tarjeta {
    val mal = muestras.count { it.calidad != Calidad.BIEN }
    Text(
        when (cortes) {
            0 -> if (mal == 0) "Sin problemas" else "Sin cortes, con momentos lentos"
            1 -> "1 corte de internet"
            else -> "$cortes cortes de internet"
        },
        style = MaterialTheme.typography.headlineSmall,
    )
    Suave("$mal de ${muestras.size} mediciones tuvieron problemas.")
}

/** Una sola serie: porcentaje de mediciones con problemas en cada hora. Al tocar una barra se ve su detalle. */
@Composable
private fun GraficoHoras(horas: List<Hora>) = Tarjeta {
    val peor = horas.maxBy { it.porcentaje }
    var elegida by remember(horas) { mutableIntStateOf(peor.hora) }
    val tope = maxOf(peor.porcentaje, 20)
    val alto = 120
    Titulo("Problemas según la hora")
    val h = horas[elegida]
    Suave("De ${h.hora}:00 a ${h.hora}:59: " + if (h.total == 0) "sin mediciones" else "${h.porcentaje}% con problemas (${h.conProblemas} de ${h.total})")
    Row(Modifier.fillMaxWidth().padding(top = 8.dp).height(alto.dp), verticalAlignment = Alignment.Bottom) {
        horas.forEach { x ->
            Box(
                Modifier.weight(1f).fillMaxHeight()
                    .clickable(remember { MutableInteractionSource() }, null) { elegida = x.hora }
                    .semantics { contentDescription = "${x.hora} horas, " + if (x.total == 0) "sin mediciones" else "${x.porcentaje}% con problemas" }
                    .padding(horizontal = 1.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                val color = if (x.hora == elegida) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                if (x.conProblemas > 0) Box(
                    Modifier.fillMaxWidth().height((alto * x.porcentaje / tope).coerceAtLeast(3).dp)
                        .background(color, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)),
                )
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Row(Modifier.fillMaxWidth()) {
        listOf(0, 6, 12, 18).forEach {
            Text("$it h", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
