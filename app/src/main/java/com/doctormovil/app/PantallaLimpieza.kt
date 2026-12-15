package com.doctormovil.app

import android.Manifest
import android.graphics.Bitmap
import android.media.ThumbnailUtils
import android.os.Build
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private fun cuantos(n: Int) = if (n == 1) "1 archivo" else "$n archivos"

@Composable
fun PantallaLimpieza(m: Modelo) {
    val c = LocalContext.current
    LaunchedEffect(m.permisoArchivos) { if (m.permisoArchivos && m.hallazgos == null) m.buscarArchivos() }
    if (!m.permisoArchivos) {
        Column(Modifier.padding(16.dp, 8.dp)) { PedirArchivos(m) }
        return
    }
    val hallazgos = m.hallazgos
    if (hallazgos == null || m.buscando) {
        Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Suave("Buscando archivos…", Modifier.padding(top = 16.dp))
        }
        return
    }
    var confirmar by remember { mutableStateOf(false) }
    val elegidos = hallazgos.values.flatten().filter { it.archivo.ruta in m.elegidos }
    val total = tamano(elegidos.sumOf { it.archivo.bytes })
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            m.ultimoBorrado?.let { r ->
                item {
                    Tarjeta {
                        Titulo(if (r.borrados.isEmpty()) "No se borró nada" else "Liberaste ${tamano(r.bytes)}")
                        if (r.borrados.isNotEmpty()) Suave((if (r.borrados.size == 1) "Se borró " else "Se borraron ") + cuantos(r.borrados.size) + ".")
                        if (r.omitidos > 0) Suave("Sin borrar: ${cuantos(r.omitidos)}. Cambiaron desde la búsqueda o el sistema no lo permitió.")
                    }
                }
            }
            if (hallazgos.isEmpty()) item { Tarjeta { Suave("No encontré archivos que sobren.") } }
            hallazgos.forEach { (grupo, lista) ->
                item(key = grupo.name) { Encabezado(m, grupo, lista) }
                items(lista, key = { it.archivo.ruta.path }) { Fila(m, it) }
            }
            item {
                Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton({ m.buscarArchivos() }) { Text("Buscar otra vez") }
                    FilledTonalButton({ Abrir.almacenamiento(c) }) { Text("Ver almacenamiento") }
                }
            }
        }
        if (elegidos.isNotEmpty()) Surface(color = Noche) {
            Button({ confirmar = true }, Modifier.fillMaxWidth().padding(16.dp, 12.dp)) {
                Text("Borrar ${cuantos(elegidos.size)} ($total)")
            }
        }
    }
    if (confirmar) AlertDialog(
        onDismissRequest = { confirmar = false },
        title = { Text("¿Borrar ${cuantos(elegidos.size)}?") },
        text = { Text("Se liberarán $total. Se borran para siempre y no se pueden recuperar.") },
        confirmButton = {
            TextButton({ confirmar = false; m.borrarElegidos() }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                Text("Borrar")
            }
        },
        dismissButton = { TextButton({ confirmar = false }) { Text("Cancelar") } },
    )
}

@Composable
private fun PedirArchivos(m: Modelo) {
    val c = LocalContext.current
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { concedido ->
        if (concedido) m.analizar() else Abrir.ficha(c, c.packageName)
    }
    Tarjeta {
        Titulo("Falta un permiso")
        Suave("Para encontrar archivos que sobran necesito acceso a todos los archivos. Solo se revisan en el teléfono y nada se borra sin que lo elijas.")
        Button({
            if (Build.VERSION.SDK_INT >= 30) Abrir.archivos(c) else pedir.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }) { Text("Dar permiso") }
    }
}

@Composable
private fun Encabezado(m: Modelo, grupo: Grupo, lista: List<Elemento>) {
    val rutas = lista.map { it.archivo.ruta }.toSet()
    val todos = m.elegidos.containsAll(rutas)
    Row(
        Modifier.padding(top = 12.dp).background(Noche.copy(alpha = 0.85f), RoundedCornerShape(12.dp)).padding(start = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Titulo("${grupo.titulo} · ${tamano(lista.sumOf { it.archivo.bytes })}")
            Suave(grupo.detalle)
        }
        TextButton({ m.elegir(rutas, !todos) }) { Text(if (todos) "Ninguno" else "Todos") }
    }
}

@Composable
private fun Fila(m: Modelo, e: Elemento) {
    val c = LocalContext.current
    val ruta = e.archivo.ruta
    val marcado = ruta in m.elegidos
    fun carpeta(f: File) = f.parentFile?.relativeToOrNull(Limpieza.raiz())?.path.orEmpty().ifEmpty { "Memoria interna" }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Row(
            Modifier.fillMaxWidth().toggleable(marcado, role = Role.Checkbox) { m.elegir(setOf(ruta), it) }.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Miniatura(ruta) { Abrir.archivo(c, ruta) }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(ruta.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                Suave("${tamano(e.archivo.bytes)} · ${hace(e.archivo.fecha)}")
                Suave("En ${carpeta(ruta)}")
                e.conserva?.let { Suave("Se conserva ${it.ruta.name} en ${carpeta(it.ruta)}") }
            }
            Checkbox(marcado, null)
        }
    }
}

/** Al tocarla se abre el archivo, para poder verlo antes de decidir. */
@Composable
private fun Miniatura(f: File, abrir: () -> Unit) {
    val img by produceState<Bitmap?>(null, f) {
        if (Limpieza.tieneMiniatura(f)) value = withContext(Dispatchers.IO) {
            val t = Size(160, 160)
            runCatching {
                if (Limpieza.esVideo(f)) ThumbnailUtils.createVideoThumbnail(f, t, null) else ThumbnailUtils.createImageThumbnail(f, t, null)
            }.getOrNull()
        }
    }
    Box(
        Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.secondaryContainer)
            .clickable(onClickLabel = "Abrir archivo", onClick = abrir),
        contentAlignment = Alignment.Center,
    ) {
        val b = img
        if (b != null) Image(b.asImageBitmap(), "Vista previa", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(f.extension.uppercase().take(4), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}
