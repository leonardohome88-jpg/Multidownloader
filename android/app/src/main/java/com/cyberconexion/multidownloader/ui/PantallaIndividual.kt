package com.cyberconexion.multidownloader.ui

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cyberconexion.multidownloader.*
import kotlinx.coroutines.launch

const val SUB_INDIVIDUAL = "Individuales"

/** Analiza un enlace (o busca si es un nombre). Corre en segundo plano: no se pierde al cambiar de pestaña. */
fun analizarAhora(ctx: android.content.Context, @Suppress("UNUSED_PARAMETER") scope: kotlinx.coroutines.CoroutineScope? = null) {
    val e = UiEstado
    val t = e.url.trim()
    if (t.isEmpty() || e.analizando || Descargas.indTrabajando) return
    if (!Util.esEnlace(t)) { abrirBusqueda(t, modoLote = false); return }
    e.analizando = true; e.errorAnalisis = null; e.analisis = null
    e.analisisPaso = "Conectando…"; e.analisisInicio = System.currentTimeMillis()
    App.scope.launch {
        Motor.analizar(ctx.applicationContext, t) { paso -> e.analisisPaso = paso }
            .onSuccess { a ->
                e.analisis = a
                if (a.calidadesVideo.isEmpty()) e.indVideo = false
                // por defecto 1080p o la más alta por debajo
                e.indCalidadVideo = a.calidadesVideo.indexOfFirst { it.altura <= 1080 }.coerceAtLeast(0)
            }
            .onFailure { if (it.message != "cancelado") e.errorAnalisis = it.message ?: "error desconocido" }
        e.analizando = false
    }
}

@Composable
fun PantallaIndividual() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val aj by Config.estado.collectAsState()
    val e = UiEstado
    val a = e.analisis
    val el = Descargas.individual
    val trabajando = Descargas.indTrabajando

    LaunchedEffect(e.analizarAlAbrir) { if (e.analizarAlAbrir) { e.analizarAlAbrir = false; analizarAhora(ctx, scope) } }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Encabezado("Descarga individual", "Pega un enlace, analízalo y elige exactamente la calidad")

        Tarjeta(padding = 12.dp) {
            OutlinedTextField(
                value = e.url, onValueChange = { e.url = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Enlace o nombre de una canción") },
                leadingIcon = { Icon(Icons.Default.Link, null) },
                trailingIcon = { if (e.url.isNotEmpty()) IconButton(onClick = { e.url = "" }) { Icon(Icons.Default.Clear, "Borrar") } },
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { analizarAhora(ctx, scope) }),
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim()?.let { if (it.isNotEmpty()) e.url = it }
                }, shape = RoundedCornerShape(12.dp)) { Icon(Icons.Default.ContentPaste, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Pegar") }
                val esNombre = e.url.isNotBlank() && !Util.esEnlace(e.url.trim())
                Button(onClick = { analizarAhora(ctx, scope) }, enabled = !e.analizando && !trabajando,
                    modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Default.Search, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                    Text(if (esNombre) "Buscar en YouTube" else "Analizar")
                }
            }
        }

        when {
            e.analizando -> Tarjeta {
                var segundos by remember { mutableIntStateOf(0) }
                LaunchedEffect(Unit) {
                    while (true) { segundos = ((System.currentTimeMillis() - e.analisisInicio) / 1000).toInt(); kotlinx.coroutines.delay(1000) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(28.dp)); Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Analizando… ${segundos} s", fontWeight = FontWeight.SemiBold)
                        Text(e.analisisPaso, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { Motor.cancelarAnalisis() }) { Text("Cancelar") }
                }
                if (segundos > 40) Text("YouTube a veces tarda en responder la primera vez del día. Si pasa de 3 minutos se detiene solo.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            }
            e.errorAnalisis != null -> {
                Tarjeta {
                    Row {
                        Icon(Icons.Default.ErrorOutline, null, tint = Rojo); Spacer(Modifier.width(10.dp))
                        Text("No se pudo analizar: " + Util.traducirError(e.errorAnalisis!!))
                    }
                }
                if (Util.esBloqueoBot(e.errorAnalisis)) AvisoBloqueo()
            }
            a == null -> Tarjeta {
                Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.TravelExplore, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Text("Pega un enlace y toca «Analizar» para ver las calidades, o escribe el nombre de una canción para buscarla.\n\n" +
                        "Tip: desde YouTube, TikTok o Facebook usa «Compartir» → MultiDownloader Pro.",
                        textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            else -> {
                Tarjeta {
                    Miniatura(a.miniatura, a.duracion, Dp.Unspecified, 190.dp, Icons.Default.Movie)
                    Spacer(Modifier.height(12.dp))
                    Text(a.sitio, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, fontSize = 12.sp,
                        modifier = Modifier.background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp))
                    Spacer(Modifier.height(6.dp))
                    Text(a.titulo, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    if (a.canal.isNotEmpty()) Text(a.canal, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
                // Video
                OpcionCaja(seleccionada = e.indVideo, habilitada = a.calidadesVideo.isNotEmpty() && !trabajando,
                    icono = Icons.Default.Movie, titulo = "Descargar video (MP4)", alElegir = { e.indVideo = true }) {
                    if (a.calidadesVideo.isEmpty()) Text("Este enlace no tiene video", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else Selector("Calidad", a.calidadesVideo.map { it.texto }, e.indCalidadVideo, !trabajando) { e.indCalidadVideo = it; e.indVideo = true }
                }
                // Audio
                OpcionCaja(seleccionada = !e.indVideo, habilitada = !trabajando, icono = Icons.Default.MusicNote,
                    titulo = "Descargar audio (MP3)", alElegir = { e.indVideo = false }) {
                    val opciones = Calidades.audioTxt.mapIndexed { i, t ->
                        if (a.duracionSeg > 0) t + "  ·  ~" + Util.tamano(Calidades.audioKbps[i].toDouble() * 125 * a.duracionSeg) else t
                    }
                    Selector("Calidad", opciones, e.indCalidadAudio, !trabajando) { e.indCalidadAudio = it; e.indVideo = false }
                }
                Tarjeta(padding = 10.dp) {
                    Casilla(if (e.indVideo) "Poner portada y datos al video" else "Poner portada y datos (título, artista)", aj.portada, !trabajando) { v -> Config.cambiar { it.copy(portada = v) } }
                    Text("Se guarda en: " + Guardado.rutaVisible(e.indVideo, SUB_INDIVIDUAL), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp, bottom = 4.dp))
                }
                if (trabajando) {
                    Button(onClick = { Descargas.cancelarIndividual() }, modifier = Modifier.fillMaxWidth().height(54.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Rojo), shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Default.Close, null); Spacer(Modifier.width(8.dp)); Text("Cancelar", fontSize = 16.sp)
                    }
                } else {
                    Button(onClick = {
                        val altura = a.calidadesVideo.getOrNull(e.indCalidadVideo)?.altura ?: 0
                        val p = Parametros(e.indVideo, Calidades.audioKbps[e.indCalidadAudio], altura, true, false, aj.portada, SUB_INDIVIDUAL)
                        Descargas.descargarIndividual(ctx, a, p)
                    }, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Default.Download, null); Spacer(Modifier.width(8.dp)); Text("Descargar ahora", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (el != null && el.entrada == a.url) Tarjeta(padding = 12.dp) {
                    FilaElemento(el, alQuitar = { Descargas.cancelarIndividual() }, alAbrir = {
                        el.ultimoUri?.let { Guardado.abrir(ctx, Uri.parse(it), if (el.meta.startsWith("MP4")) "video/*" else "audio/*") }
                    })
                    if (Util.esBloqueoBot(el.errorOriginal)) AvisoBloqueo()
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun OpcionCaja(
    seleccionada: Boolean, habilitada: Boolean, icono: androidx.compose.ui.graphics.vector.ImageVector, titulo: String,
    alElegir: () -> Unit, contenido: @Composable ColumnScope.() -> Unit,
) {
    val c = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(enabled = habilitada, onClick = alElegir),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(if (seleccionada) 2.dp else 1.dp, if (seleccionada) c.primary else c.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = if (seleccionada) c.primaryContainer.copy(alpha = .45f) else c.surface),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = seleccionada, onClick = alElegir, enabled = habilitada)
                Icon(icono, null, tint = if (seleccionada) c.primary else c.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Text(titulo, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(8.dp))
            contenido()
        }
    }
}
