package com.cyberconexion.multidownloader.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cyberconexion.multidownloader.Analisis
import com.cyberconexion.multidownloader.Descargas
import com.cyberconexion.multidownloader.Resultado

/** Lo que el usuario escribió, para que no se pierda al cambiar de pestaña. */
object UiEstado {
    var pestana by mutableIntStateOf(0)

    // Lote
    var enlaces by mutableStateOf("")
    var nombreLote by mutableStateOf(Descargas.nombreLoteNuevo())
    var nombreLoteAuto = nombreLote

    // Individual
    var url by mutableStateOf("")
    var analisis by mutableStateOf<Analisis?>(null)
    var analizando by mutableStateOf(false)
    var analisisPaso by mutableStateOf("")
    var analisisInicio = 0L
    var errorAnalisis by mutableStateOf<String?>(null)
    var indVideo by mutableStateOf(true)
    var indCalidadVideo by mutableIntStateOf(0)
    var indCalidadAudio by mutableIntStateOf(1)
    var analizarAlAbrir by mutableStateOf(false)

    // Búsqueda en YouTube
    var buscarVisible by mutableStateOf(false)
    var buscarModoLote by mutableStateOf(true)
    var buscarTexto by mutableStateOf("")
    var buscarConsulta = ""
    val resultados = mutableStateListOf<Resultado>()
    val agregados = mutableStateListOf<String>()
    var buscando by mutableStateOf(false)
    var hayMas by mutableStateOf(false)
    var buscarError by mutableStateOf<String?>(null)
    var lineaOrigen: String? = null

    fun lineas() = enlaces.split('\n').map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.distinct()

    fun agregarEnlace(url: String) {
        val origen = lineaOrigen
        if (origen != null) {
            val ls = enlaces.split('\n').toMutableList()
            val i = ls.indexOfFirst { it.trim() == origen }
            if (i >= 0) { ls[i] = url; enlaces = ls.joinToString("\n"); lineaOrigen = null; return }
        }
        enlaces = (if (enlaces.isBlank()) "" else enlaces.trimEnd() + "\n") + url + "\n"
    }
}
