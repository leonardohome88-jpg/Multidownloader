package com.cyberconexion.multidownloader

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Cola de descargas: lote e individual. Vive mientras la app esté abierta o el servicio activo. */
object Descargas {
    // ── Lote ──
    val lote = mutableStateListOf<Elemento>()
    var loteTrabajando by mutableStateOf(false); private set
    var loteMensaje by mutableStateOf("")
    var loteBloqueo by mutableStateOf(false)
    var ultimoLote: String? = null; private set
    private var ultimoParams: Parametros? = null
    private var loteJob: Job? = null
    private val archivosLote = mutableListOf<File>()

    // ── Individual ──
    var individual by mutableStateOf<Elemento?>(null); private set
    var indTrabajando by mutableStateOf(false); private set
    private var indJob: Job? = null

    fun nombreLoteNuevo(): String = "Lote " + SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.US).format(Date())

    /** Texto y % para la notificación; null = no hay nada descargando. */
    fun resumen(): Pair<String, Int>? {
        if (!loteTrabajando && !indTrabajando) return null
        if (loteTrabajando && lote.isNotEmpty()) {
            val t = lote.count { it.terminado }
            val pct = lote.map { if (it.tipo == EstadoElemento.Error || it.tipo == EstadoElemento.Cancelado) 100f else it.progreso }.average().toInt()
            return "Lote: $t de ${lote.size} terminadas · $pct%" to pct
        }
        val i = individual ?: return "Descargando…" to 0
        return "${i.titulo.take(60)} · ${i.progreso.toInt()}%" to i.progreso.toInt()
    }

    // ───────────────────────── Lote ─────────────────────────

    fun iniciarLote(ctx: Context, entradas: List<String>, nombreLote: String, p: Parametros, alTerminar: Int) {
        if (loteTrabajando || entradas.isEmpty()) return
        val meta = if (p.esVideo) "MP4  ·  ${if (p.altura == 0) "mejor calidad" else "${p.altura}p"}" else "MP3  ·  ${p.kbps} kbps"
        lote.clear()
        entradas.forEach { lote += Elemento(it, meta) }
        archivosLote.clear()
        correrLote(ctx.applicationContext, lote.toList(), nombreLote, p, alTerminar)
    }

    fun reintentarFallidos(ctx: Context, alTerminar: Int) {
        val n = ultimoLote ?: return
        val p = ultimoParams ?: return
        if (loteTrabajando) return
        val fallidos = lote.filter { it.tipo == EstadoElemento.Error || it.tipo == EstadoElemento.Cancelado }
        if (fallidos.isEmpty()) return
        fallidos.forEach { it.reiniciar() }
        correrLote(ctx.applicationContext, fallidos, n, p, alTerminar)
    }

    private fun correrLote(ctx: Context, elementos: List<Elemento>, nombreLote: String, p: Parametros, alTerminar: Int) {
        ultimoLote = nombreLote; ultimoParams = p
        loteTrabajando = true; loteBloqueo = false
        loteMensaje = "Preparando…"
        DescargaService.iniciar(ctx)
        loteJob = App.scope.launch {
            Motor.asegurar(ctx)
            Sesion.preparar(ctx)
            val sem = Semaphore(Config.actual.simultaneas.coerceIn(1, 4))
            coroutineScope {
                elementos.forEach { el ->
                    launch {
                        sem.withPermit {
                            if (el.quitado) return@withPermit
                            descargarUno(ctx, el, p, nombreLote, guardarSuelto = alTerminar != 2, acumular = alTerminar >= 1)
                        }
                    }
                }
            }
            // ZIP al terminar
            if (alTerminar >= 1 && archivosLote.isNotEmpty()) {
                loteMensaje = "Creando ZIP con ${archivosLote.size} archivo(s)…"
                try {
                    val uri = Guardado.guardarZip(ctx, archivosLote.toList(), nombreLote)
                    if (uri != null) Historial.agregar(ArchivoDescargado("$nombreLote.zip", uri.toString(), "application/zip",
                        System.currentTimeMillis(), nombreLote, 0, null))
                } catch (e: Exception) { loteMensaje = "No se pudo crear el ZIP: ${e.message}" }
            }
            archivosLote.forEach { it.delete() }
            archivosLote.clear()
            File(ctx.cacheDir, "dl").deleteRecursively()

            val ok = lote.count { it.tipo == EstadoElemento.Listo }
            val mal = lote.count { it.tipo == EstadoElemento.Error }
            loteBloqueo = lote.any { Util.esBloqueoBot(it.errorOriginal) }
            val dondeTxt = when (alTerminar) {
                2 -> "Descargas/${Guardado.CARPETA}"
                else -> Guardado.rutaVisible(p.esVideo, nombreLote)
            }
            loteMensaje = if (ok > 0) "¡Terminado! $ok listo(s) en $dondeTxt" + (if (mal > 0) " · $mal con error" else "")
                          else "No se descargó ningún archivo."
            loteTrabajando = false
        }
    }

    private suspend fun descargarUno(ctx: Context, el: Elemento, p: Parametros, sub: String, guardarSuelto: Boolean, acumular: Boolean) {
        try {
            Motor.descargar(ctx, el, p.copy(subcarpeta = sub)) { f -> guardarArchivo(ctx, el, f, sub, guardarSuelto, acumular) }
        } catch (e: CancellationException) {
            if (el.archivos > 0) { el.tipo = EstadoElemento.Listo; el.estado = "Listo (parcial)" }
            else { el.tipo = EstadoElemento.Cancelado; el.estado = if (el.quitado) "Quitado de la lista" else "Cancelado" }
            el.velocidad = ""
        }
    }

    @Synchronized
    private fun guardarArchivo(ctx: Context, el: Elemento, f: File, sub: String, guardarSuelto: Boolean, acumular: Boolean) {
        if (!f.exists()) return
        try {
            var uri: String? = null
            if (guardarSuelto) {
                uri = Guardado.guardar(ctx, f, sub)?.toString()
                if (uri != null) Historial.agregar(ArchivoDescargado(f.nameWithoutExtension, uri, Guardado.mime(f.extension),
                    System.currentTimeMillis(), sub, f.length(), el.miniatura))
            }
            if (acumular) {
                // se guarda una copia para el ZIP
                val z = File(ctx.cacheDir, "zip/${el.id}_${f.name}").apply { parentFile?.mkdirs() }
                if (f.renameTo(z) || run { f.copyTo(z, true); true }) archivosLote += z
            }
            el.archivos += 1
            el.ultimoUri = uri ?: el.ultimoUri
        } catch (e: Exception) {
            el.estado = "No se pudo guardar: ${e.message}"
        } finally {
            if (f.exists()) f.delete()
        }
    }

    fun cancelarLote() {
        // No se cancela la corrutina: así igual se crea el ZIP con lo que ya bajó
        lote.forEach { it.quitado = true; if (it.activo) Motor.cancelar(it.id) }
        lote.filter { it.tipo == EstadoElemento.Esperando }.forEach { it.tipo = EstadoElemento.Cancelado; it.estado = "Cancelado" }
    }

    fun quitar(el: Elemento) {
        el.quitado = true
        if (el.activo) Motor.cancelar(el.id)
        else if (el.tipo == EstadoElemento.Esperando) { el.tipo = EstadoElemento.Cancelado; el.estado = "Quitado de la lista" }
    }

    fun limpiarLote() { if (!loteTrabajando) { lote.clear(); loteMensaje = "" } }

    // ───────────────────────── Individual ─────────────────────────

    fun descargarIndividual(ctx: Context, a: Analisis, p: Parametros) {
        if (indTrabajando) return
        val c = ctx.applicationContext
        val meta = if (p.esVideo) "MP4  ·  ${p.altura}p" else "MP3  ·  ${p.kbps} kbps"
        val el = Elemento(a.url, meta).apply { titulo = a.titulo; miniatura = a.miniatura; duracion = a.duracion }
        individual = el
        indTrabajando = true
        DescargaService.iniciar(c)
        indJob = App.scope.launch {
            Sesion.preparar(c)
            descargarUno(c, el, p, p.subcarpeta, guardarSuelto = true, acumular = false)
            File(c.cacheDir, "dl/${el.id}").deleteRecursively()
            indTrabajando = false
        }
    }

    fun cancelarIndividual() {
        individual?.let { it.quitado = true; Motor.cancelar(it.id) }
    }
}
