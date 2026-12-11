package com.cyberconexion.multidownloader.ui

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cyberconexion.multidownloader.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaLote() {
    val ctx = LocalContext.current
    val aj by Config.estado.collectAsState()
    val e = UiEstado
    val trabajando = Descargas.loteTrabajando
    val lineas = e.lineas()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Encabezado("Descarga en lote", "YouTube, Facebook, TikTok, Instagram, SoundCloud y más") }

        // ── Enlaces ──
        item {
            Tarjeta {
                OutlinedTextField(
                    value = e.enlaces, onValueChange = { e.enlaces = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp, max = 240.dp),
                    enabled = !trabajando,
                    placeholder = {
                        Text("Pega aquí varios enlaces (uno por línea), o usa «Buscar en YouTube».\n\nhttps://youtu.be/XXXXXXXXXXX\nhttps://www.tiktok.com/@usuario/video/…",
                            fontSize = 13.sp)
                    },
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                    shape = RoundedCornerShape(12.dp),
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        // Si la última línea escrita es un nombre (no enlace), se busca ese nombre y se reemplaza
                        val nombre = lineas.lastOrNull { !Util.esEnlace(it) }
                        e.lineaOrigen = nombre
                        abrirBusqueda(nombre ?: "", modoLote = true)
                    },
                    enabled = !trabajando, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
                ) { Icon(Icons.Default.Search, null); Spacer(Modifier.width(8.dp)); Text("Buscar en YouTube") }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val t = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim().orEmpty()
                        if (t.isNotEmpty()) e.enlaces = (if (e.enlaces.isBlank()) "" else e.enlaces.trimEnd() + "\n") + t + "\n"
                    }, enabled = !trabajando, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Default.ContentPaste, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Pegar")
                    }
                    OutlinedButton(onClick = { e.enlaces = ""; Descargas.limpiarLote() }, enabled = !trabajando,
                        modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Default.DeleteOutline, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Limpiar")
                    }
                }
                Text("${lineas.size} elemento(s)", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            }
        }

        // ── Opciones ──
        item {
            Tarjeta {
                Etiqueta("Tipo de descarga")
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(selected = !aj.esVideo, onClick = { Config.cambiar { it.copy(esVideo = false) } },
                        shape = SegmentedButtonDefaults.itemShape(0, 2), enabled = !trabajando,
                        icon = { Icon(Icons.Default.MusicNote, null, Modifier.size(18.dp)) }) { Text("Audio (MP3)") }
                    SegmentedButton(selected = aj.esVideo, onClick = { Config.cambiar { it.copy(esVideo = true) } },
                        shape = SegmentedButtonDefaults.itemShape(1, 2), enabled = !trabajando,
                        icon = { Icon(Icons.Default.Movie, null, Modifier.size(18.dp)) }) { Text("Video (MP4)") }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (aj.esVideo) Selector("Calidad", Calidades.videoTxt, aj.calidadVideo, !trabajando, Modifier.weight(1f)) { i -> Config.cambiar { it.copy(calidadVideo = i) } }
                    else Selector("Calidad", Calidades.audioTxt, aj.calidadAudio, !trabajando, Modifier.weight(1f)) { i -> Config.cambiar { it.copy(calidadAudio = i) } }
                    Selector("A la vez", Calidades.simultaneasTxt, aj.simultaneas - 1, !trabajando, Modifier.weight(0.8f)) { i -> Config.cambiar { it.copy(simultaneas = i + 1) } }
                }
                Spacer(Modifier.height(10.dp))
                Selector("Al terminar, guardar como", Calidades.alTerminarTxt, aj.alTerminar, !trabajando) { i -> Config.cambiar { it.copy(alTerminar = i) } }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = e.nombreLote, onValueChange = { e.nombreLote = it }, enabled = !trabajando,
                    label = { Text("Nombre del lote (carpeta)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp), leadingIcon = { Icon(Icons.Default.Folder, null) },
                )
                val nombre = Util.limpiarNombre(e.nombreLote).ifEmpty { e.nombreLoteAuto }
                Text("Se guarda en: " + (if (aj.alTerminar == 2) "Descargas/${Guardado.CARPETA}/$nombre.zip" else Guardado.rutaVisible(aj.esVideo, nombre)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp, start = 4.dp))
                Spacer(Modifier.height(8.dp))
                Casilla("Si es una playlist, bajarla completa", aj.playlist, !trabajando) { v -> Config.cambiar { it.copy(playlist = v) } }
                Casilla(if (aj.esVideo) "Poner portada y datos al video" else "Poner portada y datos (título, artista)", aj.portada, !trabajando) { v -> Config.cambiar { it.copy(portada = v) } }
            }
        }

        // ── Botones ──
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (trabajando) {
                    Button(onClick = { Descargas.cancelarLote() }, modifier = Modifier.fillMaxWidth().height(52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Rojo), shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Default.Close, null); Spacer(Modifier.width(8.dp)); Text("Cancelar todo", fontSize = 16.sp)
                    }
                } else {
                    Button(onClick = {
                        if (lineas.isEmpty()) { Toast.makeText(ctx, "Pega al menos un enlace o busca en YouTube", Toast.LENGTH_SHORT).show(); return@Button }
                        val nombre = Util.limpiarNombre(e.nombreLote).ifEmpty { e.nombreLoteAuto }
                        val p = Parametros(aj.esVideo, Calidades.audioKbps[aj.calidadAudio], Calidades.videoAltura[aj.calidadVideo],
                            false, aj.playlist, aj.portada, nombre)
                        Descargas.iniciarLote(ctx, lineas, nombre, p, aj.alTerminar)
                        if (e.nombreLote == e.nombreLoteAuto) { e.nombreLoteAuto = Descargas.nombreLoteNuevo(); e.nombreLote = e.nombreLoteAuto }
                    }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Default.Download, null); Spacer(Modifier.width(8.dp)); Text("Descargar todo", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                    if (Descargas.lote.any { it.tipo == EstadoElemento.Error || it.tipo == EstadoElemento.Cancelado })
                        OutlinedButton(onClick = { Descargas.reintentarFallidos(ctx, aj.alTerminar) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(8.dp)); Text("Reintentar fallidos")
                        }
                }
                if (Descargas.loteBloqueo && !trabajando) AvisoBloqueo()
            }
        }

        // ── Lista ──
        if (Descargas.lote.isNotEmpty()) {
            item {
                val ok = Descargas.lote.count { it.tipo == EstadoElemento.Listo }
                val mal = Descargas.lote.count { it.tipo == EstadoElemento.Error }
                val term = Descargas.lote.count { it.terminado }
                val pct = Descargas.lote.map { if (it.tipo == EstadoElemento.Error || it.tipo == EstadoElemento.Cancelado) 100f else it.progreso }.average().toFloat()
                val vel = Descargas.lote.filter { it.activo }.sumOf { it.velocidadBps }
                Tarjeta {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Lista de descargas (${Descargas.lote.size})", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text("✔ $ok   ✖ $mal   ·   $term/${Descargas.lote.size}", style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(progress = { pct / 100f }, modifier = Modifier.fillMaxWidth().height(8.dp),
                        strokeCap = androidx.compose.ui.graphics.StrokeCap.Round, drawStopIndicator = {})
                    Row(Modifier.padding(top = 6.dp)) {
                        Text(if (trabajando) "Puede tardar; puedes salir de la app, sigue en segundo plano." else Descargas.loteMensaje,
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        if (vel > 0) Text("↓ ${Util.tamano(vel)}/s", style = MaterialTheme.typography.bodySmall, color = Verde, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            item {
                Tarjeta(padding = 12.dp) {
                    Descargas.lote.forEachIndexed { i, el ->
                        FilaElemento(el, alQuitar = { Descargas.quitar(el) }, alAbrir = {
                            el.ultimoUri?.let { Guardado.abrir(ctx, Uri.parse(it), if (el.meta.startsWith("MP4")) "video/*" else "audio/*") }
                        })
                        if (i < Descargas.lote.size - 1) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
    }
}

@Composable
fun Casilla(texto: String, valor: Boolean, habilitado: Boolean = true, alCambiar: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Checkbox(checked = valor, onCheckedChange = alCambiar, enabled = habilitado)
        Text(texto, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun AvisoBloqueo() {
    Tarjeta {
        Row(verticalAlignment = Alignment.Top) {
            Icon(Icons.Default.Warning, null, tint = Rojo)
            Spacer(Modifier.width(10.dp))
            Column {
                Text("YouTube pidió verificar que no eres un robot", fontWeight = FontWeight.SemiBold)
                Text("Pasa cuando se bajan muchos videos seguidos. Inicia sesión en YouTube dentro de la app (Ajustes) " +
                    "y baja las descargas a 1 o 2 a la vez. También se quita solo en 1 o 2 horas.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { UiEstado.pestana = 3 }) { Text("Ir a Ajustes → Cuenta de YouTube") }
            }
        }
    }
}
