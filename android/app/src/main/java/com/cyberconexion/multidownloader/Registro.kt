package com.cyberconexion.multidownloader

import androidx.compose.runtime.mutableStateListOf
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Últimas líneas de yt-dlp, para revisar qué pasó si algo falla (Ajustes → Registro técnico). */
object Registro {
    val lineas = mutableStateListOf<String>()
    private val hora = SimpleDateFormat("HH:mm:ss", Locale.US)

    @Synchronized
    fun agregar(texto: String) {
        val t = texto.trim()
        if (t.isEmpty()) return
        // las líneas de progreso se repiten mucho: solo se guarda la última
        if (t.startsWith("[download]") && t.contains("%") && lineas.lastOrNull()?.contains("[download]") == true && lineas.last().contains("%"))
            lineas[lineas.size - 1] = "${hora.format(Date())}  ${t.take(300)}"
        else lineas.add("${hora.format(Date())}  ${t.take(300)}")
        while (lineas.size > 300) lineas.removeAt(0)
    }

    fun texto() = lineas.joinToString("\n")
}
