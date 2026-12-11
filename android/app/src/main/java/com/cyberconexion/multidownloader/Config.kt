package com.cyberconexion.multidownloader

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Ajustes que se recuerdan entre usos. */
data class Ajustes(
    val tema: Int = 0,             // 0 igual que el sistema, 1 claro, 2 oscuro
    val esVideo: Boolean = false,
    val calidadAudio: Int = 1,     // 192 kbps
    val calidadVideo: Int = 2,     // 720p
    val simultaneas: Int = 2,
    val alTerminar: Int = 0,       // 0 carpeta, 1 carpeta + ZIP, 2 solo ZIP
    val playlist: Boolean = false,
    val portada: Boolean = true,
    val usarSesion: Boolean = true,
    val actualizarAlAbrir: Boolean = true,
)

object Config {
    private lateinit var sp: SharedPreferences
    private val _estado = MutableStateFlow(Ajustes())
    val estado: StateFlow<Ajustes> = _estado
    val actual get() = _estado.value

    fun iniciar(ctx: Context) {
        sp = ctx.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
        _estado.value = Ajustes(
            tema = sp.getInt("tema", 0),
            esVideo = sp.getBoolean("esVideo", false),
            calidadAudio = sp.getInt("calidadAudio", 1),
            calidadVideo = sp.getInt("calidadVideo", 2),
            simultaneas = sp.getInt("simultaneas", 2),
            alTerminar = sp.getInt("alTerminar", 0),
            playlist = sp.getBoolean("playlist", false),
            portada = sp.getBoolean("portada", true),
            usarSesion = sp.getBoolean("usarSesion", true),
            actualizarAlAbrir = sp.getBoolean("actualizarAlAbrir", true),
        )
    }

    fun cambiar(f: (Ajustes) -> Ajustes) {
        val n = f(_estado.value)
        _estado.value = n
        sp.edit()
            .putInt("tema", n.tema).putBoolean("esVideo", n.esVideo)
            .putInt("calidadAudio", n.calidadAudio).putInt("calidadVideo", n.calidadVideo)
            .putInt("simultaneas", n.simultaneas).putInt("alTerminar", n.alTerminar)
            .putBoolean("playlist", n.playlist).putBoolean("portada", n.portada)
            .putBoolean("usarSesion", n.usarSesion).putBoolean("actualizarAlAbrir", n.actualizarAlAbrir)
            .apply()
    }

    fun texto(clave: String, def: String = ""): String = sp.getString(clave, def) ?: def
    fun guardarTexto(clave: String, valor: String) = sp.edit().putString(clave, valor).apply()
    fun numero(clave: String): Long = sp.getLong(clave, 0)
    fun guardarNumero(clave: String, valor: Long) = sp.edit().putLong(clave, valor).apply()
}

object Calidades {
    val audioKbps = listOf("128", "192", "256", "320")
    val audioTxt = listOf("128 kbps (liviano)", "192 kbps (recomendado)", "256 kbps (alta)", "320 kbps (máxima)")
    val videoAltura = listOf(0, 1080, 720, 480, 360)
    val videoTxt = listOf("La mejor disponible", "1080p (Full HD)", "720p (HD)", "480p", "360p (liviano)")
    val simultaneasTxt = listOf("1 (una por una)", "2 a la vez", "3 a la vez", "4 a la vez")
    val alTerminarTxt = listOf("Carpeta (conforme descarga)", "Carpeta + archivo ZIP", "Solo archivo ZIP")
}
