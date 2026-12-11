package com.cyberconexion.multidownloader.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cyberconexion.multidownloader.Motor
import com.cyberconexion.multidownloader.Resultado
import com.cyberconexion.multidownloader.Util
import kotlinx.coroutines.launch

private const val POR_PAGINA = 20
private const val MAXIMO = 200

/** Abre la búsqueda. En modo lote, elegir agrega el enlace; en individual, lo analiza. */
fun abrirBusqueda(texto: String, modoLote: Boolean) {
    UiEstado.buscarModoLote = modoLote
    UiEstado.buscarTexto = texto
    UiEstado.agregados.clear()
    UiEstado.buscarVisible = true
    if (texto.isNotBlank() && (texto != UiEstado.buscarConsulta || UiEstado.resultados.isEmpty())) UiEstado.resultados.clear()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DialogoBusqueda(alElegirIndividual: (String) -> Unit) {
    if (!UiEstado.buscarVisible) return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val e = UiEstado

    fun buscar(nueva: Boolean) {
        if (e.buscando) return
        val q = if (nueva) e.buscarTexto.trim() else e.buscarConsulta
        if (q.isEmpty()) return
        if (Util.esEnlace(q)) {   // pegaron un enlace: se usa directo
            if (e.buscarModoLote) { e.agregarEnlace(q); e.buscarTexto = "" } else { e.buscarVisible = false; alElegirIndividual(q) }
            return
        }
        if (nueva) { e.resultados.clear(); e.buscarConsulta = q }
        val desde = e.resultados.size + 1
        val hasta = e.resultados.size + POR_PAGINA
        e.buscando = true; e.buscarError = null
        scope.launch {
            Motor.buscar(ctx, q, desde, hasta)
                .onSuccess { lista ->
                    lista.forEach { r -> if (e.resultados.none { it.id == r.id }) e.resultados += r }
                    e.hayMas = lista.size >= POR_PAGINA && e.resultados.size < MAXIMO
                    if (e.resultados.isEmpty()) e.buscarError = "No se encontraron resultados para «$q»."
                }
                .onFailure { e.buscarError = "No se pudo buscar: " + Util.traducirError(it.message ?: "") }
            e.buscando = false
        }
    }

    LaunchedEffect(Unit) { if (e.buscarTexto.isNotBlank() && e.resultados.isEmpty()) buscar(true) }

    Dialog(onDismissRequest = { e.buscarVisible = false; e.lineaOrigen = null },
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                TopAppBar(
                    title = {
                        Column {
                            Text("Buscar en YouTube", fontWeight = FontWeight.Bold)
                            Text(if (e.buscarModoLote) "Toca los videos para agregarlos a tu lista" else "Elige un video para ver sus calidades",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    navigationIcon = { IconButton(onClick = { e.buscarVisible = false; e.lineaOrigen = null }) { Icon(Icons.Default.ArrowBack, "Volver") } },
                    actions = {
                        if (e.buscarModoLote) Button(onClick = { e.buscarVisible = false; e.lineaOrigen = null },
                            modifier = Modifier.padding(end = 8.dp)) { Text("Listo" + if (e.agregados.isNotEmpty()) " (${e.agregados.size})" else "") }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
                Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = e.buscarTexto, onValueChange = { e.buscarTexto = it },
                        modifier = Modifier.weight(1f), singleLine = true,
                        placeholder = { Text("Canción, artista o enlace…") },
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        trailingIcon = { if (e.buscarTexto.isNotEmpty()) IconButton(onClick = { e.buscarTexto = "" }) { Icon(Icons.Default.Clear, "Borrar") } },
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { buscar(true) }),
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { buscar(true) }, enabled = !e.buscando, shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)) { Text("Buscar") }
                }
                Spacer(Modifier.height(8.dp))
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (e.resultados.isEmpty()) {
                        Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            if (e.buscando) { CircularProgressIndicator(); Spacer(Modifier.height(12.dp)); Text("Buscando…") }
                            else Text(e.buscarError ?: "Escribe el nombre de una canción o artista y presiona Buscar",
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        LazyVerticalGrid(columns = GridCells.Adaptive(165.dp), contentPadding = PaddingValues(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(e.resultados, key = { it.id }) { r ->
                                val agregado = r.url in e.agregados || r.url in e.lineas()
                                TarjetaResultado(r, e.buscarModoLote, agregado) {
                                    if (e.buscarModoLote) {
                                        if (!agregado) { e.agregarEnlace(r.url); e.agregados += r.url }
                                    } else { e.buscarVisible = false; alElegirIndividual(r.url) }
                                }
                            }
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                                    when {
                                        e.buscando -> CircularProgressIndicator()
                                        e.hayMas -> OutlinedButton(onClick = { buscar(false) }) {
                                            Icon(Icons.Default.ExpandMore, null); Spacer(Modifier.width(6.dp)); Text("Cargar más resultados")
                                        }
                                        else -> Text("${e.resultados.size} resultados", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TarjetaResultado(r: Resultado, modoLote: Boolean, agregado: Boolean, alTocar: () -> Unit) {
    Card(
        onClick = alTocar,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = if (agregado) BorderStroke(2.dp, Verde) else null,
    ) {
        Box {
            Miniatura(r.miniatura, r.duracion, androidx.compose.ui.unit.Dp.Unspecified, 100.dp, Icons.Default.PlayArrow)
            if (agregado) Box(Modifier.matchParentSize().background(Color(0xCC16A34A)), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Check, null, tint = Color.White)
                    Text("Agregado", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Column(Modifier.padding(10.dp)) {
            Text(r.titulo, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(r.canal, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (r.detalle.isNotEmpty()) Text(r.detalle, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            if (modoLote && !agregado) {
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(8.dp)).padding(vertical = 5.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Add, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Text(" Agregar", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            }
        }
    }
}
