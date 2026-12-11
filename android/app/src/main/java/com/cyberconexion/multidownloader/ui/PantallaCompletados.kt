package com.cyberconexion.multidownloader.ui

import android.net.Uri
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyberconexion.multidownloader.Guardado
import com.cyberconexion.multidownloader.Historial
import com.cyberconexion.multidownloader.Util
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PantallaCompletados() {
    val ctx = LocalContext.current
    var confirmar by remember { mutableStateOf(false) }
    val fmt = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US) }
    val grupos = Historial.lista.groupBy { it.lote }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Encabezado("Completados", "Tus descargas. Toca para reproducir o compartir.") }
                if (Historial.lista.isNotEmpty()) IconButton(onClick = { confirmar = true }) { Icon(Icons.Default.DeleteSweep, "Limpiar lista") }
            }
        }
        if (Historial.lista.isEmpty()) item {
            Tarjeta {
                Column(Modifier.fillMaxWidth().padding(vertical = 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.CheckCircleOutline, null, Modifier.size(42.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Todavía no hay descargas terminadas", color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
        }
        grupos.forEach { (lote, archivos) ->
            item(key = "g_$lote") {
                Tarjeta(padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Folder, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(lote, fontWeight = FontWeight.SemiBold)
                            Text("${archivos.size} archivo(s)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    archivos.forEach { a ->
                        val esVideo = a.mime.startsWith("video")
                        val esZip = a.mime == "application/zip"
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Miniatura(a.miniatura, "", 72.dp, 42.dp,
                                when { esZip -> Icons.Default.FolderZip; esVideo -> Icons.Default.Movie; else -> Icons.Default.MusicNote })
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(a.titulo, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(fmt.format(Date(a.fecha)) + (if (a.tamano > 0) "  ·  " + Util.tamano(a.tamano.toDouble()) else ""),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { Guardado.abrir(ctx, Uri.parse(a.uri), a.mime) }) { Icon(Icons.Default.PlayCircle, "Abrir", tint = MaterialTheme.colorScheme.primary) }
                            IconButton(onClick = { Guardado.compartir(ctx, Uri.parse(a.uri), a.mime) }) { Icon(Icons.Default.Share, "Compartir") }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    if (confirmar) AlertDialog(
        onDismissRequest = { confirmar = false },
        title = { Text("¿Limpiar la lista?") },
        text = { Text("Solo se borra la lista. Tus archivos siguen en Música, Películas y Descargas.") },
        confirmButton = { TextButton(onClick = { Historial.limpiar(); confirmar = false }) { Text("Limpiar") } },
        dismissButton = { TextButton(onClick = { confirmar = false }) { Text("Cancelar") } },
    )
}
