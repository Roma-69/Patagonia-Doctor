package com.doctormovil.app

/** Detección de repeticiones anómalas. Sin dependencias de Android para poder probarla. */
object Bucles {
    const val VENTANA_MS = 10 * 60 * 1000L
    const val MINIMO = 6

    /** Mayor número de marcas de tiempo que caen dentro de una misma ventana. */
    fun maximoEnVentana(tiempos: List<Long>, ventana: Long = VENTANA_MS): Int {
        val t = tiempos.sorted()
        var inicio = 0
        var maximo = 0
        for (fin in t.indices) {
            while (t[fin] - t[inicio] > ventana) inicio++
            maximo = maxOf(maximo, fin - inicio + 1)
        }
        return maximo
    }

    fun esBucle(tiempos: List<Long>) = maximoEnVentana(tiempos) >= MINIMO
}
