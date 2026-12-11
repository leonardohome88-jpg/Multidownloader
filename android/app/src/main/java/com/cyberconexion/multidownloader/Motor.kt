package com.cyberconexion.multidownloader

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

sealed class EstadoMotor {
    data object Iniciando : EstadoMotor()
    data class Actualizando(val texto: String) : EstadoMotor()
    data class Listo(val version: String) : EstadoMotor()
    data class Falla(val mensaje: String) : EstadoMotor()
}

/** Envoltura de yt-dlp (con Python, QuickJS y ffmpeg incluidos en la app). */
object Motor {
    val estado = MutableStateFlow<EstadoMotor>(EstadoMotor.Iniciando)
    private val candado = Mutex()
    @Volatile private var iniciado = false

    private val extensionesFinales = setOf("mp3", "mp4", "m4a", "webm", "mkv", "opus", "ogg", "wav", "mov")

    suspend fun iniciar(ctx: Context) = candado.withLock {
        if (iniciado) return@withLock
        withContext(Dispatchers.IO) {
            try {
                YoutubeDL.getInstance().init(ctx)
                FFmpeg.getInstance().init(ctx)
                iniciado = true
                estado.value = EstadoMotor.Listo(version(ctx))
                // YouTube cambia seguido: actualizar yt-dlp una vez al día
                val hace = System.currentTimeMillis() - Config.numero("ultimaActualizacion")
                if (Config.actual.actualizarAlAbrir && hace > 20L * 60 * 60 * 1000) {
                    try { actualizarInterno(ctx) } catch (_: Exception) { estado.value = EstadoMotor.Listo(version(ctx)) }
                }
            } catch (e: Exception) {
                estado.value = EstadoMotor.Falla("No se pudo preparar yt-dlp: ${e.message}")
            }
        }
    }

    suspend fun asegurar(ctx: Context) { if (!iniciado) iniciar(ctx) }

    fun version(ctx: Context): String = try { YoutubeDL.getInstance().version(ctx) ?: "?" } catch (_: Exception) { "?" }

    /** Devuelve un texto para mostrar al usuario. */
    suspend fun actualizar(ctx: Context): String = withContext(Dispatchers.IO) {
        asegurar(ctx)
        candado.withLock { actualizarInterno(ctx) }
    }

    private fun actualizarInterno(ctx: Context): String {
        estado.value = EstadoMotor.Actualizando("Actualizando yt-dlp…")
        return try {
            val r = YoutubeDL.getInstance().updateYoutubeDL(ctx, YoutubeDL.UpdateChannel._STABLE)
            Config.guardarNumero("ultimaActualizacion", System.currentTimeMillis())
            val v = version(ctx)
            estado.value = EstadoMotor.Listo(v)
            if (r == YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE) "yt-dlp ya está en la última versión ($v) ✔"
            else "yt-dlp se actualizó a la versión $v ✔"
        } catch (e: Exception) {
            estado.value = EstadoMotor.Listo(version(ctx))
            "No se pudo actualizar: ${e.message?.take(160)}"
        }
    }

    /** Opciones que se usan en todas las llamadas: sesión de YouTube, etc. */
    private fun comunes(ctx: Context, r: YoutubeDLRequest) {
        r.addOption("--no-warnings")
        r.addOption("--encoding", "utf-8")
        val cookies = Sesion.archivo(ctx)
        if (Config.actual.usarSesion && cookies.exists()) r.addOption("--cookies", cookies.absolutePath)
    }

    private fun mensajeError(e: Throwable): String {
        val t = e.message ?: e.toString()
        return t.lines().lastOrNull { it.startsWith("ERROR:") }?.removePrefix("ERROR:")?.trim() ?: t.trim()
    }

    // ───────────────────────── Analizar (descarga individual) ─────────────────────────

    /** Traduce lo que va haciendo yt-dlp a algo entendible. */
    fun pasoLegible(linea: String): String? {
        val l = linea.lowercase()
        return when {
            linea.isBlank() -> null
            "jsc" in l || "challenge" in l || "quickjs" in l || "solving" in l -> "Resolviendo el reto de YouTube con QuickJS (puede tardar un poco)…"
            "extracting url" in l -> "Conectando…"
            "downloading webpage" in l -> "Leyendo la página del video…"
            "player api json" in l || "player" in l && "download" in l -> "Consultando el reproductor…"
            "m3u8" in l || "manifest" in l || "formats" in l -> "Obteniendo las calidades disponibles…"
            "cookies" in l -> "Usando tu sesión de YouTube…"
            linea.startsWith("[info]") -> "Preparando la lista de calidades…"
            linea.startsWith("[") -> linea.substringBefore(":").take(60) + "…"
            else -> null
        }
    }

    suspend fun analizar(ctx: Context, url: String, alAvanzar: (String) -> Unit = {}): Result<Analisis> = withContext(Dispatchers.IO) {
        asegurar(ctx)
        alAvanzar("Preparando tu sesión de YouTube…")
        Sesion.preparar(ctx)
        val id = "analizar_" + System.nanoTime()
        // La información (que en YouTube pesa cientos de KB) se escribe a un archivo, no a la salida de texto
        val archivo = File(ctx.cacheDir, "$id.json").apply { delete() }
        analisisActual = id
        var ultimo = "Conectando…"
        alAvanzar(ultimo)
        val vigilante = App.scope.launch {
            kotlinx.coroutines.delay(180_000)
            cancelar(id)
        }
        try {
            val r = YoutubeDLRequest(url)
            r.addOption("--simulate"); r.addOption("--no-playlist"); r.addOption("--newline")
            r.addOption("--ignore-no-formats-error")
            r.addCommands(listOf("--print-to-file", "%()j", archivo.absolutePath))
            comunes(ctx, r)
            Registro.agregar("── Analizar: $url")
            YoutubeDL.getInstance().execute(r, id) { _, _, linea ->
                Registro.agregar(linea)
                pasoLegible(linea)?.let { if (it != ultimo) { ultimo = it; alAvanzar(it) } }
            }
            val txt = if (archivo.exists()) archivo.readText().trim() else ""
            if (txt.isEmpty() || txt == "null") return@withContext Result.failure(Exception("yt-dlp no devolvió información del video"))
            var v = JSONObject(txt.lineSequence().first { it.isNotBlank() })
            if (v.optString("_type") == "playlist") {
                val e = v.optJSONArray("entries")?.optJSONObject(0) ?: return@withContext Result.failure(Exception("no se encontró ningún resultado"))
                v = e
            }
            Result.success(leerAnalisis(v, url))
        } catch (e: YoutubeDL.CanceledException) {
            Result.failure(Exception(if (vigilante.isCompleted) "tardó más de 3 minutos (se quedó en: $ultimo)" else "cancelado"))
        } catch (e: Exception) {
            Registro.agregar("ERROR (analizar): " + (e.message ?: e.toString()))
            Result.failure(Exception(mensajeError(e)))
        } finally {
            vigilante.cancel()
            archivo.delete()
            analisisActual = null
        }.also { analisisActual = null }
    }

    @Volatile var analisisActual: String? = null
    fun cancelarAnalisis() { analisisActual?.let { cancelar(it) } }

    private fun JSONObject.txt(k: String): String? = if (has(k) && !isNull(k)) optString(k).takeIf { it.isNotEmpty() } else null
    private fun JSONObject.num(k: String): Double? = if (has(k) && !isNull(k)) optDouble(k).takeIf { !it.isNaN() } else null

    private fun leerAnalisis(v: JSONObject, entrada: String): Analisis {
        val dur = v.num("duration") ?: 0.0
        val id = v.txt("id") ?: ""
        val sitio = v.txt("extractor_key") ?: v.txt("extractor") ?: ""
        val partes = mutableListOf<String>()
        (v.txt("channel") ?: v.txt("uploader"))?.let { partes += it }
        v.num("view_count")?.let { partes += Util.vistas(it) }
        v.txt("upload_date")?.takeIf { it.length == 8 }?.let { partes += "${it.substring(6, 8)}/${it.substring(4, 6)}/${it.substring(0, 4)}" }

        val mini = if (sitio.equals("Youtube", true) && id.isNotEmpty()) "https://i.ytimg.com/vi/$id/hqdefault.jpg"
        else v.txt("thumbnail") ?: v.optJSONArray("thumbnails")?.let { a -> (a.length() - 1 downTo 0).firstNotNullOfOrNull { a.optJSONObject(it)?.txt("url") } }

        // Calidades de video reales con tamaño aproximado
        data class F(val alto: Int, val fps: Double, val vcodec: String, val tam: Double?, val tbr: Double, val conAudio: Boolean)
        val videos = mutableListOf<F>()
        var tamAudio: Double? = null
        var mejor = -1.0
        v.optJSONArray("formats")?.let { arr ->
            for (i in 0 until arr.length()) {
                val f = arr.optJSONObject(i) ?: continue
                val vc = f.txt("vcodec") ?: "none"
                val ac = f.txt("acodec") ?: "none"
                val tbr = f.num("tbr") ?: 0.0
                var tam = f.num("filesize") ?: f.num("filesize_approx")
                if (tam == null && tbr > 0 && dur > 0) tam = tbr * 125 * dur
                val alto = (f.num("height") ?: 0.0).toInt()
                if (vc != "none" && alto > 0) videos += F(alto, f.num("fps") ?: 0.0, vc, tam, tbr, ac != "none")
                else if (vc == "none" && ac != "none") {
                    val puntos = tbr + if (f.txt("ext") == "m4a") 10000 else 0
                    if (puntos > mejor) { mejor = puntos; tamAudio = tam }
                }
            }
        }
        val opciones = videos.groupBy { it.alto }.toSortedMap(compareByDescending { it }).map { (h, g) ->
            val avc = g.filter { it.vcodec.startsWith("avc1") }
            val rep = (if (h <= 1080 && avc.isNotEmpty()) avc else g).maxBy { it.tbr }
            val fps = g.maxOf { it.fps }
            val total = rep.tam?.let { it + if (rep.conAudio) 0.0 else (tamAudio ?: 0.0) }
            OpcionCalidad(
                "${h}p${if (fps > 30) Math.round(fps).toString() else ""}${Util.nombreResolucion(h)}" +
                    (total?.let { "  ·  ~${Util.tamano(it)}" } ?: ""), h
            )
        }
        return Analisis(
            url = v.txt("webpage_url") ?: v.txt("original_url") ?: entrada,
            titulo = v.txt("title") ?: "Sin título",
            sitio = Util.nombreSitio(sitio),
            canal = partes.joinToString("  ·  "),
            duracion = v.txt("duration_string") ?: if (dur > 0) Util.duracion(dur) else "",
            duracionSeg = dur,
            miniatura = mini,
            calidadesVideo = opciones,
        )
    }

    // ───────────────────────── Buscar en YouTube ─────────────────────────

    suspend fun buscar(ctx: Context, texto: String, desde: Int, hasta: Int): Result<List<Resultado>> = withContext(Dispatchers.IO) {
        asegurar(ctx)
        try {
            val r = YoutubeDLRequest("ytsearch$hasta:$texto")
            r.addOption("--flat-playlist"); r.addOption("-J")
            r.addOption("--playlist-items", "$desde:$hasta")
            r.addOption("--no-warnings")
            val resp = YoutubeDL.getInstance().execute(r, "buscar_" + System.nanoTime())
            val v = JSONObject(resp.out.trim())
            val arr = v.optJSONArray("entries")
            val lista = mutableListOf<Resultado>()
            if (arr != null) for (i in 0 until arr.length()) {
                val e = arr.optJSONObject(i) ?: continue
                val id = e.txt("id") ?: continue
                val det = mutableListOf<String>()
                e.num("view_count")?.let { det += Util.vistas(it) }
                if (e.txt("live_status") == "is_live") det += "🔴 En vivo"
                val seg = e.num("duration")
                lista += Resultado(
                    id = id,
                    titulo = e.txt("title") ?: "(sin título)",
                    canal = e.txt("channel") ?: e.txt("uploader") ?: "",
                    detalle = det.joinToString("  ·  "),
                    duracion = if (seg != null && seg > 0) Util.duracion(seg) else "",
                    url = e.txt("url")?.takeIf { it.startsWith("http") } ?: "https://www.youtube.com/watch?v=$id",
                )
            }
            Result.success(lista)
        } catch (e: Exception) {
            Registro.agregar("ERROR (buscar): " + (e.message ?: e.toString()))
            Result.failure(Exception(mensajeError(e)))
        }
    }

    // ───────────────────────── Descargar ─────────────────────────

    private val rxProgreso = Regex("""\[download\]\s+(\d+(?:\.\d+)?)%(?:\s+of\s+~?\s*([\d.]+\s*[KMGT]?i?B))?(?:\s+at\s+([\d.]+\s*[KMGT]?i?B/s))?(?:\s+ETA\s+(\S+))?""")
    private val rxItem = Regex("""Downloading (?:item|video) (\d+) of (\d+)""")

    /**
     * Descarga un elemento a una carpeta temporal y devuelve los archivos terminados.
     * El guardado en Música/Videos lo hace quien llama (Guardado).
     */
    suspend fun descargar(ctx: Context, el: Elemento, p: Parametros, alTerminarArchivo: (File) -> Unit): Boolean = withContext(Dispatchers.IO) {
        asegurar(ctx)
        val home = File(ctx.cacheDir, "dl/${el.id}").apply { deleteRecursively(); mkdirs() }
        val temp = File(ctx.cacheDir, "tmp/${el.id}").apply { deleteRecursively(); mkdirs() }
        val esEnlace = Util.esEnlace(el.entrada)
        val r = YoutubeDLRequest(if (esEnlace) el.entrada else "ytsearch1:${el.entrada}")
        r.addOption("--newline"); r.addOption("--no-colors")
        r.addOption("--no-mtime")
        r.addOption("--trim-filenames", "120")
        r.addOption("--retries", "5"); r.addOption("--fragment-retries", "5")
        r.addOption("--sleep-requests", "0.75")
        r.addOption("-P", "home:${home.absolutePath}")
        r.addOption("-P", "temp:${temp.absolutePath}")
        r.addOption("-o", "%(title)s.%(ext)s")
        r.addOption("--no-simulate")
        r.addOption("--print", "before_dl:@@INFO@@%(title)s@@S@@%(duration_string|)s@@S@@%(id)s@@S@@%(extractor_key)s@@S@@%(thumbnail|)s")
        r.addOption("--print", "after_move:@@ARCHIVO@@%(filepath)s")
        if (p.esVideo) {
            val h = p.altura
            val f = when {
                p.alturaExacta && h > 0 -> "bv*[height=$h]+ba/b[height=$h]/bv*[height<=$h]+ba/b"
                h > 0 -> "bv*[height<=$h]+ba/b[height<=$h]/bv*+ba/b"
                else -> "bv*+ba/b"
            }
            r.addOption("-f", f)
            r.addOption("-S", if (p.alturaExacta || h > 0) "vcodec:h264,res,acodec:m4a" else "res,vcodec:h264,acodec:m4a")
            r.addOption("--merge-output-format", "mp4")
            r.addOption("--remux-video", "mp4")
            if (p.portada) { r.addOption("--embed-metadata"); r.addOption("--embed-thumbnail"); r.addOption("--convert-thumbnails", "jpg") }
        } else {
            r.addOption("-f", "ba/b")
            r.addOption("--extract-audio"); r.addOption("--audio-format", "mp3")
            r.addOption("--audio-quality", "${p.kbps}K")
            if (p.portada) { r.addOption("--embed-thumbnail"); r.addOption("--embed-metadata"); r.addOption("--convert-thumbnails", "jpg") }
        }
        r.addOption(if (p.playlist && esEnlace) "--yes-playlist" else "--no-playlist")
        comunes(ctx, r)

        var item = 1; var total = 1; var fase = 0; var tituloBase = ""
        fun totalPct(local: Double) = (((item - 1) * 100 + local) / maxOf(1, total)).coerceIn(0.0, 100.0).toFloat()

        el.tipo = EstadoElemento.Descargando
        el.estado = "Conectando…"
        try {
            Registro.agregar("── Descargar: ${el.entrada}")
            YoutubeDL.getInstance().execute(r, el.id) { _, _, linea ->
                Registro.agregar(linea)
                procesarLinea(linea, el, p, home, alTerminarArchivo,
                    getItem = { item }, setItem = { a, b -> item = a; total = b },
                    getFase = { fase }, setFase = { fase = it },
                    setTitulo = { tituloBase = it }, getTotal = { total }, pct = ::totalPct)
            }
        } catch (e: YoutubeDL.CanceledException) {
            throw kotlinx.coroutines.CancellationException("cancelado")
        } catch (e: YoutubeDLException) {
            // Puede fallar parcialmente (por ejemplo en una playlist): se guarda lo que haya
            Registro.agregar("ERROR (descargar): " + (e.message ?: e.toString()))
            if (el.archivos == 0) {
                el.errorOriginal = mensajeError(e)
                el.tipo = EstadoElemento.Error
                el.estado = "Error: " + Util.traducirError(el.errorOriginal!!)
                el.velocidad = ""; el.velocidadBps = 0.0
                return@withContext false
            }
        } catch (e: Exception) {
            if (el.archivos == 0) {
                el.errorOriginal = e.message
                el.tipo = EstadoElemento.Error
                el.estado = "Error: " + (e.message ?: "desconocido").take(200)
                el.velocidad = ""; el.velocidadBps = 0.0
                return@withContext false
            }
        }

        // Archivos que no avisaron con after_move (por si acaso)
        home.listFiles()?.filter { it.extension.lowercase() in extensionesFinales }?.forEach { alTerminarArchivo(it) }
        temp.deleteRecursively()
        el.velocidad = ""; el.velocidadBps = 0.0
        if (el.archivos > 0) {
            el.tipo = EstadoElemento.Listo
            el.progreso = 100f
            el.estado = if (el.archivos > 1) "Listo · ${el.archivos} archivos" else "100% completado"
            if (el.archivos > 1 && total > 1) el.titulo = "Playlist: ${el.archivos} de $total"
            true
        } else {
            el.tipo = EstadoElemento.Error
            el.estado = "Error: no se generó ningún archivo"
            false
        }
    }

    private fun procesarLinea(
        linea: String, el: Elemento, p: Parametros, home: File, alTerminarArchivo: (File) -> Unit,
        getItem: () -> Int, setItem: (Int, Int) -> Unit, getFase: () -> Int, setFase: (Int) -> Unit,
        setTitulo: (String) -> Unit, getTotal: () -> Int, pct: (Double) -> Float,
    ) {
        if (linea.isBlank()) return
        when {
            linea.startsWith("@@INFO@@") -> {
                val parts = linea.removePrefix("@@INFO@@").split("@@S@@")
                val t = parts.getOrElse(0) { "" }
                setTitulo(t); setFase(0)
                val id = parts.getOrElse(2) { "" }
                val sitio = parts.getOrElse(3) { "" }
                val thumb = parts.getOrElse(4) { "" }
                el.titulo = if (getTotal() > 1) "$t  (${getItem()}/${getTotal()})" else t
                el.duracion = parts.getOrElse(1) { "" }
                el.miniatura = if (sitio.equals("Youtube", true) && id.isNotEmpty()) "https://i.ytimg.com/vi/$id/mqdefault.jpg"
                else thumb.takeIf { it.startsWith("http") }
                el.tipo = EstadoElemento.Descargando
                el.estado = "Descargando…"
            }
            linea.startsWith("@@ARCHIVO@@") -> {
                val f = File(linea.removePrefix("@@ARCHIVO@@").trim())
                if (f.exists()) alTerminarArchivo(f)
            }
            linea.startsWith("[download] Destination:") -> setFase(getFase() + 1)
            rxItem.containsMatchIn(linea) -> {
                val m = rxItem.find(linea)!!
                setItem(m.groupValues[1].toInt(), m.groupValues[2].toInt())
            }
            linea.startsWith("[download]") && rxProgreso.containsMatchIn(linea) -> {
                val m = rxProgreso.find(linea)!!
                val pc = m.groupValues[1].toDoubleOrNull() ?: return
                val fase = getFase()
                val local = if (p.esVideo) (if (fase <= 1) pc * 0.72 else 72 + pc * 0.20) else pc * 0.85
                val tam = m.groupValues[2].replace(" ", "")
                val vel = m.groupValues[3].replace(" ", "")
                val eta = m.groupValues[4]
                val bps = Util.aBytes(vel)
                val parte = if (p.esVideo) (if (fase <= 1) "Video" else "Sonido") else "Audio"
                el.progreso = pct(local)
                el.velocidadBps = bps
                el.velocidad = if (bps > 0) "↓ ${Util.tamano(bps)}/s" else ""
                el.estado = "$parte: ${pc.toInt()}%" + (if (tam.isNotEmpty()) "  de ${Util.tamano(Util.aBytes(tam))}" else "") +
                    (if (eta.isNotEmpty() && eta != "Unknown") "  ·  faltan $eta" else "")
            }
            linea.startsWith("[ExtractAudio]") -> {
                el.tipo = EstadoElemento.Convirtiendo; el.estado = "Convirtiendo a MP3…"
                el.progreso = pct(90.0); el.velocidad = ""; el.velocidadBps = 0.0
            }
            linea.startsWith("[Merger]") || linea.startsWith("[VideoRemuxer]") || linea.startsWith("[VideoConvertor]") -> {
                el.tipo = EstadoElemento.Convirtiendo; el.estado = "Uniendo video y sonido…"
                el.progreso = pct(94.0); el.velocidad = ""; el.velocidadBps = 0.0
            }
            linea.startsWith("[EmbedThumbnail]") || linea.startsWith("[Metadata]") -> el.estado = "Poniendo portada y datos…"
        }
    }

    fun cancelar(id: String) { try { YoutubeDL.getInstance().destroyProcessById(id) } catch (_: Exception) {} }
}
