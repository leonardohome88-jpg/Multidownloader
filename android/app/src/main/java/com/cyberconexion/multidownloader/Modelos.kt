package com.cyberconexion.multidownloader

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.UUID

enum class EstadoElemento { Esperando, Descargando, Convirtiendo, Listo, Error, Cancelado }

/** Un renglón de la lista de descargas (los cambios se ven al instante en pantalla). */
class Elemento(val entrada: String, meta: String) {
    val id: String = UUID.randomUUID().toString().take(8)
    var titulo by mutableStateOf(entrada)
    var meta by mutableStateOf(meta)
    var estado by mutableStateOf("En cola…")
    var velocidad by mutableStateOf("")
    var velocidadBps = 0.0
    var miniatura by mutableStateOf<String?>(null)
    var duracion by mutableStateOf("")
    var progreso by mutableFloatStateOf(0f)
    var tipo by mutableStateOf(EstadoElemento.Esperando)
    var archivos by mutableIntStateOf(0)
    var ultimoUri: String? = null
    var quitado = false
    var errorOriginal: String? = null

    val activo get() = tipo == EstadoElemento.Descargando || tipo == EstadoElemento.Convirtiendo
    val terminado get() = tipo == EstadoElemento.Listo || tipo == EstadoElemento.Error || tipo == EstadoElemento.Cancelado

    fun reiniciar() {
        quitado = false; archivos = 0; ultimoUri = null; velocidadBps = 0.0
        velocidad = ""; progreso = 0f; estado = "En cola…"; tipo = EstadoElemento.Esperando; errorOriginal = null
    }
}

/** Un resultado de búsqueda en YouTube. */
data class Resultado(
    val id: String,
    val titulo: String,
    val canal: String,
    val detalle: String,
    val duracion: String,
    val url: String,
) {
    val miniatura get() = "https://i.ytimg.com/vi/$id/mqdefault.jpg"
}

data class OpcionCalidad(val texto: String, val altura: Int)

/** Lo que devuelve "Analizar" en la descarga individual. */
data class Analisis(
    val url: String,
    val titulo: String,
    val sitio: String,
    val canal: String,
    val duracion: String,
    val duracionSeg: Double,
    val miniatura: String?,
    val calidadesVideo: List<OpcionCalidad>,
)

/** Parámetros de una descarga. */
data class Parametros(
    val esVideo: Boolean,
    val kbps: String,
    val altura: Int,
    val alturaExacta: Boolean,
    val playlist: Boolean,
    val portada: Boolean,
    val subcarpeta: String,
)
