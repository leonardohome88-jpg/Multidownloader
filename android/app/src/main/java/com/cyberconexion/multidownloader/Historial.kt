package com.cyberconexion.multidownloader

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Un archivo descargado (para la pantalla "Completados"). */
data class ArchivoDescargado(
    val titulo: String,
    val uri: String,
    val mime: String,
    val fecha: Long,
    val lote: String,
    val tamano: Long,
    val miniatura: String?,
)

object Historial {
    val lista = mutableStateListOf<ArchivoDescargado>()
    private lateinit var archivo: File

    fun cargar(ctx: Context) {
        archivo = File(ctx.filesDir, "historial.json")
        try {
            if (!archivo.exists()) return
            val a = JSONArray(archivo.readText())
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                lista += ArchivoDescargado(
                    o.optString("titulo"), o.optString("uri"), o.optString("mime"), o.optLong("fecha"),
                    o.optString("lote"), o.optLong("tamano"), o.optString("miniatura").takeIf { it.isNotEmpty() },
                )
            }
        } catch (_: Exception) {}
    }

    @Synchronized
    fun agregar(a: ArchivoDescargado) {
        lista.add(0, a)
        while (lista.size > 500) lista.removeAt(lista.size - 1)
        guardar()
    }

    @Synchronized
    fun quitar(a: ArchivoDescargado) { lista.remove(a); guardar() }

    @Synchronized
    fun limpiar() { lista.clear(); guardar() }

    private fun guardar() {
        try {
            val a = JSONArray()
            for (x in lista.toList()) a.put(JSONObject().apply {
                put("titulo", x.titulo); put("uri", x.uri); put("mime", x.mime); put("fecha", x.fecha)
                put("lote", x.lote); put("tamano", x.tamano); put("miniatura", x.miniatura ?: "")
            })
            archivo.writeText(a.toString())
        } catch (_: Exception) {}
    }
}
