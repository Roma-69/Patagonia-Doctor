package com.doctormovil.app

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class Analisis(
    val sistema: EstadoSistema,
    val accesoUso: Boolean,
    val apps: List<AppInfo>,
    val actividad: Actividad,
    val puedeLeerFallos: Boolean,
    val fallos: List<Fallo>,
    val hora: Long,
) {
    val consejos = Consejos.generales(sistema, apps, actividad, fallos, accesoUso, hora)
}

class Modelo(app: Application) : AndroidViewModel(app) {
    var analisis by mutableStateOf<Analisis?>(null)
        private set
    var analizando by mutableStateOf(false)
        private set
    var prueba by mutableStateOf<PruebaRed?>(null)
        private set
    var pasoRed by mutableStateOf<String?>(null)
        private set

    var vigilancia by mutableStateOf(Vigilancia.estado(app))
        private set

    fun vigilar(activar: Boolean) {
        val c = getApplication<Application>()
        if (activar) Vigilancia.activar(c) else Vigilancia.desactivar(c)
        vigilancia = Vigilancia.estado(c)
    }

    var actualizacion by mutableStateOf(Actualizacion.estado(app))
        private set
    var actualizando by mutableStateOf<String?>(null)
        private set
    var mensajeActualizacion by mutableStateOf<String?>(null)
        private set

    fun avisarVersiones(si: Boolean) {
        Actualizacion.cambiarAvisos(getApplication(), si)
        actualizacion = Actualizacion.estado(getApplication())
    }

    /** Al volver a la app: como mucho una consulta al día. */
    fun revisarVersion() {
        viewModelScope.launch {
            // Con una descarga en marcha no se toca su carpeta.
            if (actualizando == null) withContext(Dispatchers.IO) { Actualizacion.buscarSiToca(getApplication()) }
            actualizacion = Actualizacion.estado(getApplication())
        }
    }

    fun buscarVersion() {
        if (actualizando != null) return
        actualizando = "Buscando…"
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { Actualizacion.buscar(getApplication()) }
            actualizacion = Actualizacion.estado(getApplication())
            actualizando = null
            mensajeActualizacion = when (r) {
                Busqueda.HAY_NUEVA -> null
                Busqueda.AL_DIA -> "Ya tienes la última versión."
                Busqueda.NO_SE_PUDO -> "No se pudo buscar. Revisa la conexión e inténtalo de nuevo."
            }
        }
    }

    fun actualizar(c: Context) {
        val nueva = actualizacion.nueva
        if (actualizando != null || nueva == null) return
        if (!c.packageManager.canRequestPackageInstalls()) {
            mensajeActualizacion = "Activa el permiso para instalar, vuelve y toca el botón de nuevo. Se hace una sola vez."
            Abrir.permisoInstalar(c)
            return
        }
        actualizando = "Descargando y comprobando…"
        mensajeActualizacion = null
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { Actualizacion.preparar(getApplication(), nueva) } }
            actualizando = null
            val apk = r.getOrNull()
            mensajeActualizacion = when {
                r.isFailure -> "No se pudo descargar. Revisa la conexión e inténtalo de nuevo."
                apk == null -> "El archivo no es una versión oficial. Se borró y no se instaló nada."
                else -> "Acepta la ventana de Android para instalarla. No pierdes tus datos."
            }
            if (apk != null) Abrir.archivo(c, apk)
        }
    }

    var historial by mutableStateOf<List<Muestra>>(emptyList())
        private set
    var registrando by mutableStateOf(Historial.activo(app))
        private set

    fun leerHistorial() {
        viewModelScope.launch { historial = withContext(Dispatchers.IO) { Historial.leer(getApplication()) } }
    }

    fun registrar(si: Boolean) {
        Historial.activar(getApplication(), si)
        registrando = si
    }

    fun vaciarHistorial() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { Historial.vaciar(getApplication()) }
            historial = emptyList()
        }
    }

    var permisoArchivos by mutableStateOf(Limpieza.tienePermiso(app))
        private set
    var hallazgos by mutableStateOf<Map<Grupo, List<Elemento>>?>(null)
        private set
    var elegidos by mutableStateOf<Set<File>>(emptySet())
        private set
    var buscando by mutableStateOf(false)
        private set
    var ultimoBorrado by mutableStateOf<ResultadoBorrado?>(null)
        private set

    fun elegir(rutas: Set<File>, si: Boolean) {
        elegidos = if (si) elegidos + rutas else elegidos - rutas
    }

    fun buscarArchivos() = trabajarArchivos { null }

    fun borrarElegidos() {
        val lista = hallazgos.orEmpty().values.flatten().filter { it.archivo.ruta in elegidos }
        trabajarArchivos {
            Limpieza.borrar(lista).also { r ->
                // Para que la galería deje de mostrar lo borrado.
                if (r.borrados.isNotEmpty()) MediaScannerConnection.scanFile(
                    getApplication(), r.borrados.map { it.path }.toTypedArray(), null, null,
                )
            }
        }
    }

    private fun trabajarArchivos(antes: () -> ResultadoBorrado?) {
        if (buscando) return
        buscando = true
        viewModelScope.launch {
            try {
                val (borrado, nuevos) = withContext(Dispatchers.IO) {
                    antes() to Limpieza.buscar(Limpieza.raiz(), System.currentTimeMillis())
                }
                ultimoBorrado = borrado
                hallazgos = nuevos
                elegidos = emptySet()
            } finally {
                buscando = false
            }
            analizar()
        }
    }

    fun analizar() {
        permisoArchivos = Limpieza.tienePermiso(getApplication())
        vigilancia = Vigilancia.estado(getApplication())
        if (analizando) return
        analizando = true
        viewModelScope.launch {
            try {
                analisis = withContext(Dispatchers.IO) {
                    val c = getApplication<Application>()
                    Analisis(
                        sistema = Sistema.leer(c),
                        accesoUso = Aplicaciones.tieneAccesoUso(c),
                        apps = Aplicaciones.listar(c),
                        actividad = Aplicaciones.actividad(c),
                        puedeLeerFallos = Aplicaciones.puedeLeerFallos(c),
                        fallos = Aplicaciones.fallos(c),
                        hora = System.currentTimeMillis(),
                    )
                }
            } finally {
                analizando = false
            }
        }
    }

    fun probarRed() {
        if (pasoRed != null) return
        pasoRed = "Empezando…"
        viewModelScope.launch {
            try {
                prueba = withContext(Dispatchers.IO) {
                    val c = getApplication<Application>()
                    val r = Red.probar(c) { t -> viewModelScope.launch { if (pasoRed != null) pasoRed = t } }
                    Red.muestra(c)?.let { Historial.guardar(c, it.copy(bajada = r.bajadaMbps.takeIf { _ -> Red.estado(c).esWifi })) }
                    r
                }
            } finally {
                pasoRed = null
            }
        }
    }
}

class MainActivity : ComponentActivity() {
    private val modelo: Modelo by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        Actualizacion.programar(applicationContext)
        setContent { TemaDoctor { Pantalla(modelo) } }
    }

    // Al volver de Ajustes o de desinstalar una app, los datos ya cambiaron.
    override fun onResume() {
        super.onResume()
        modelo.analizar()
        modelo.leerHistorial()
        modelo.revisarVersion()
    }
}

/** Android no permite que una app cambie esto por su cuenta: se abre la pantalla exacta. */
object Abrir {
    private fun lanzar(c: Context, vararg intentos: Intent) {
        for (i in intentos) {
            try {
                c.startActivity(i)
                return
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        Toast.makeText(c, "Tu teléfono no permite abrir esta pantalla", Toast.LENGTH_LONG).show()
    }

    private fun uri(p: String) = Uri.fromParts("package", p, null)

    fun ficha(c: Context, p: String) = lanzar(c, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri(p)))
    fun desinstalar(c: Context, p: String) = lanzar(c, Intent(Intent.ACTION_DELETE, uri(p)))
    fun accesoUso(c: Context) = lanzar(
        c, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, uri(c.packageName)), Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
    )
    fun almacenamiento(c: Context) = lanzar(
        c, Intent("android.os.storage.action.MANAGE_STORAGE"), Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
    )
    fun bateria(c: Context) = lanzar(c, Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS), Intent(Settings.ACTION_SETTINGS))
    fun wifi(c: Context) = lanzar(c, Intent(Settings.Panel.ACTION_WIFI), Intent(Settings.ACTION_WIFI_SETTINGS))

    fun dns(c: Context, host: String?) {
        if (host != null) copiar(c, host)
        lanzar(c, Intent(Settings.ACTION_WIRELESS_SETTINGS), Intent(Settings.ACTION_SETTINGS))
    }

    fun notificaciones(c: Context) = lanzar(
        c, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName),
    )

    @androidx.annotation.RequiresApi(30)
    fun archivos(c: Context) = lanzar(
        c, Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, uri(c.packageName)),
        Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
    )

    fun archivo(c: Context, f: File) {
        val tipo = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"
        val enlace = FileProvider.getUriForFile(c, "${c.packageName}.archivos", f)
        lanzar(c, Intent(Intent.ACTION_VIEW).setDataAndType(enlace, tipo).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    fun compartir(c: Context, texto: String) = lanzar(
        c, Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, texto), "Compartir informe"),
    )

    fun permisoInstalar(c: Context) = lanzar(c, Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, uri(c.packageName)))

    fun copiar(c: Context, texto: String) {
        c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Patagonia Doctor", texto))
        Toast.makeText(c, "Copiado", Toast.LENGTH_SHORT).show()
    }
}
