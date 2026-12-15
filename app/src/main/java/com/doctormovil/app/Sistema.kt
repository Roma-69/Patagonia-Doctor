package com.doctormovil.app

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock

data class EstadoSistema(
    val ramTotal: Long,
    val ramLibre: Long,
    val ramBaja: Boolean,
    val discoTotal: Long,
    val discoLibre: Long,
    val bateria: Int,
    val temperatura: Float,
    val calor: Int,
    val ahorro: Boolean,
    val encendidoMs: Long,
)

object Sistema {
    fun leer(c: Context): EstadoSistema {
        val mem = ActivityManager.MemoryInfo()
        c.getSystemService(ActivityManager::class.java).getMemoryInfo(mem)
        val disco = StatFs(Environment.getDataDirectory().path)
        val bat = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val nivel = bat?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
        val escala = (bat?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100).coerceAtLeast(1)
        val energia = c.getSystemService(PowerManager::class.java)
        return EstadoSistema(
            ramTotal = mem.totalMem,
            ramLibre = mem.availMem,
            ramBaja = mem.lowMemory,
            discoTotal = disco.totalBytes,
            discoLibre = disco.availableBytes,
            bateria = nivel * 100 / escala,
            temperatura = (bat?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f,
            calor = energia.currentThermalStatus,
            ahorro = energia.isPowerSaveMode,
            encendidoMs = SystemClock.elapsedRealtime(),
        )
    }
}
