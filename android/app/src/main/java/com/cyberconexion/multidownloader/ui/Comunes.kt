package com.cyberconexion.multidownloader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.cyberconexion.multidownloader.Elemento
import com.cyberconexion.multidownloader.EstadoElemento

@Composable
fun Tarjeta(modifier: Modifier = Modifier, padding: Dp = 16.dp, contenido: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) { Column(Modifier.padding(padding), content = contenido) }
}

@Composable
fun Etiqueta(t: String) = Text(t, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(bottom = 6.dp))

/** Menú desplegable legible en claro y oscuro. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Selector(etiqueta: String, opciones: List<String>, seleccion: Int, habilitado: Boolean = true, modifier: Modifier = Modifier, alElegir: (Int) -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = abierto, onExpandedChange = { if (habilitado) abierto = it }, modifier = modifier) {
        OutlinedTextField(
            value = opciones.getOrElse(seleccion) { "" },
            onValueChange = {},
            readOnly = true,
            enabled = habilitado,
            singleLine = true,
            label = { Text(etiqueta) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = abierto) },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }) {
            opciones.forEachIndexed { i, o ->
                DropdownMenuItem(
                    text = { Text(o, fontWeight = if (i == seleccion) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (i == seleccion) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) },
                    onClick = { alElegir(i); abierto = false },
                )
            }
        }
    }
}

@Composable
fun Miniatura(url: String?, duracion: String, ancho: Dp, alto: Dp, icono: ImageVector = Icons.Default.MusicNote) {
    Box(
        (if (ancho == Dp.Unspecified) Modifier.fillMaxWidth().height(alto) else Modifier.size(ancho, alto)).clip(RoundedCornerShape(10.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF2B8CFF), Color(0xFF7C5CFF)))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icono, null, tint = Color.White.copy(alpha = .85f))
        if (url != null) AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        if (duracion.isNotEmpty()) Text(
            duracion, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp)
                .background(Color(0xCC000000), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp)
        )
    }
}

fun colorEstado(t: EstadoElemento, primario: Color) = when (t) {
    EstadoElemento.Listo -> Verde; EstadoElemento.Error -> Rojo
    EstadoElemento.Cancelado, EstadoElemento.Esperando -> Gris; else -> primario
}

/** Renglón de la lista de descargas. */
@Composable
fun FilaElemento(el: Elemento, alQuitar: () -> Unit, alAbrir: () -> Unit) {
    val prim = MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Miniatura(el.miniatura, el.duracion, 104.dp, 58.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(el.titulo, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
            Text(el.meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { el.progreso / 100f },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                color = colorEstado(el.tipo, prim),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                drawStopIndicator = {},
            )
            Spacer(Modifier.height(4.dp))
            Row {
                Text(el.estado, style = MaterialTheme.typography.bodySmall, color = if (el.tipo == EstadoElemento.Error) Rojo else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (el.velocidad.isNotEmpty()) Text(el.velocidad, style = MaterialTheme.typography.bodySmall, color = Verde, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.width(4.dp))
        when (el.tipo) {
            EstadoElemento.Listo -> IconButton(onClick = alAbrir) {
                Box(Modifier.size(34.dp).background(Verde, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.PlayArrow, "Abrir", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
            EstadoElemento.Error -> Icon(Icons.Default.ErrorOutline, null, tint = Rojo, modifier = Modifier.padding(12.dp))
            EstadoElemento.Cancelado -> Icon(Icons.Default.Block, null, tint = Gris, modifier = Modifier.padding(12.dp))
            else -> IconButton(onClick = alQuitar) { Icon(Icons.Default.Close, "Cancelar") }
        }
    }
}

@Composable
fun Encabezado(titulo: String, subtitulo: String) {
    Column(Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
        Text(titulo, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(subtitulo, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
