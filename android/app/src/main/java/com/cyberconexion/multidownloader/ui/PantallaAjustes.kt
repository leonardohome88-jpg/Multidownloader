package com.cyberconexion.multidownloader.ui

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.cyberconexion.multidownloader.*
import kotlinx.coroutines.launch

@Composable
fun PantallaAjustes() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val aj by Config.estado.collectAsState()
    val motor by Motor.estado.collectAsState()
    val sesion by Sesion.activa.collectAsState()
    var actualizando by remember { mutableStateOf(false) }
    var salir by remember { mutableStateOf(false) }

    val login = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (Sesion.revisar()) {
            Sesion.exportar(ctx)
            Config.cambiar { it.copy(usarSesion = true) }
            Toast.makeText(ctx, "Sesión de YouTube iniciada ✔", Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(Unit) { Sesion.revisar() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Encabezado("Ajustes", "Cuenta de YouTube, motor de descarga y apariencia")

        // ── Cuenta de YouTube ──
        Tarjeta {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).background(Color(0xFFFF0033), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.PlayArrow, null, tint = Color.White)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Cuenta de YouTube (recomendado)", fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(9.dp).background(if (sesion) Verde else Gris, CircleShape))
                        Text(if (sesion) "  Sesión iniciada" else "  Sin sesión", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Text("Inicia sesión una sola vez dentro de la app. Así YouTube no pide «confirmar que no eres un robot» " +
                "y la app renueva la sesión sola antes de cada descarga.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { login.launch(Intent(ctx, LoginActivity::class.java)) }, shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Default.Login, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                    Text(if (sesion) "Ver / cambiar cuenta" else "Iniciar sesión")
                }
                if (sesion) OutlinedButton(onClick = { salir = true }, shape = RoundedCornerShape(12.dp)) { Text("Cerrar sesión") }
            }
            if (sesion) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                Text("Usar la sesión al descargar", modifier = Modifier.weight(1f))
                Switch(checked = aj.usarSesion, onCheckedChange = { v -> Config.cambiar { it.copy(usarSesion = v) } })
            }
        }

        // ── Motor ──
        Tarjeta {
            Text("Motor de descarga", fontWeight = FontWeight.SemiBold)
            val txt = when (val m = motor) {
                is EstadoMotor.Iniciando -> "Preparando yt-dlp…"
                is EstadoMotor.Actualizando -> m.texto
                is EstadoMotor.Listo -> "yt-dlp ${m.version}  ·  Python 3.12  ·  QuickJS  ·  ffmpeg"
                is EstadoMotor.Falla -> m.mensaje
            }
            Text(txt, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp))
            Text("YouTube cambia seguido: si fallan muchas descargas, actualiza yt-dlp. La app lo revisa sola una vez al día.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                actualizando = true
                scope.launch {
                    val r = Motor.actualizar(ctx)
                    Toast.makeText(ctx, r, Toast.LENGTH_LONG).show()
                    actualizando = false
                }
            }, enabled = !actualizando && !Descargas.loteTrabajando && !Descargas.indTrabajando, shape = RoundedCornerShape(12.dp)) {
                if (actualizando) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp)); Text("Actualizar yt-dlp")
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Text("Buscar actualización al abrir la app", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = aj.actualizarAlAbrir, onCheckedChange = { v -> Config.cambiar { it.copy(actualizarAlAbrir = v) } })
            }
        }

        // ── Registro técnico ──
        Tarjeta {
            var ver by remember { mutableStateOf(false) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Registro técnico", fontWeight = FontWeight.SemiBold)
                    Text("Lo que va diciendo yt-dlp. Si algo falla, cópialo y envíalo.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { ver = !ver }) { Text(if (ver) "Ocultar" else "Ver") }
            }
            if (ver) {
                Spacer(Modifier.height(6.dp))
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = RoundedCornerShape(10.dp)) {
                    Text(
                        Registro.lineas.takeLast(80).joinToString("\n").ifEmpty { "(vacío)" },
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        fontSize = androidx.compose.ui.unit.TextUnit(10.5f, androidx.compose.ui.unit.TextUnitType.Sp),
                        modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()).padding(10.dp),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                    OutlinedButton(onClick = {
                        val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("Registro", Registro.texto()))
                        Toast.makeText(ctx, "Registro copiado", Toast.LENGTH_SHORT).show()
                    }) { Icon(Icons.Default.ContentCopy, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Copiar") }
                    TextButton(onClick = { Registro.lineas.clear() }) { Text("Borrar") }
                }
            }
        }

        // ── Apariencia ──
        Tarjeta {
            Text("Tema", fontWeight = FontWeight.SemiBold)
            listOf("Igual que el teléfono", "Claro", "Oscuro").forEachIndexed { i, t ->
                Row(Modifier.fillMaxWidth().selectable(selected = aj.tema == i, onClick = { Config.cambiar { it.copy(tema = i) } }),
                    verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = aj.tema == i, onClick = { Config.cambiar { it.copy(tema = i) } })
                    Text(t)
                }
            }
        }

        // ── Dónde se guarda ──
        Tarjeta {
            Text("Dónde se guardan tus descargas", fontWeight = FontWeight.SemiBold)
            Text("Música: Música/${Guardado.CARPETA}/<lote>\nVideos: Películas/${Guardado.CARPETA}/<lote>\nZIP: Descargas/${Guardado.CARPETA}\n" +
                "Aparecen en tu reproductor de música y en la galería.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }

        // ── Acerca de ──
        Tarjeta {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Image(painterResource(com.cyberconexion.multidownloader.R.drawable.logo), null, Modifier.size(110.dp))
                Text("MultiDownloader Pro", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Versión ${BuildConfigInfo.version(ctx)} para Android", style = MaterialTheme.typography.bodySmall)
                Text("Cyber Conexión · Zacapa · Tel. 3636 5189", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                Text("Motor: yt-dlp, Python, QuickJS y ffmpeg (software libre).\nDescarga solo contenido que tengas derecho a guardar.",
                    style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp))
            }
        }
        Spacer(Modifier.height(16.dp))
    }

    if (salir) AlertDialog(
        onDismissRequest = { salir = false },
        title = { Text("¿Cerrar la sesión de YouTube?") },
        confirmButton = { TextButton(onClick = { Sesion.cerrar(ctx); salir = false }) { Text("Cerrar sesión") } },
        dismissButton = { TextButton(onClick = { salir = false }) { Text("Cancelar") } },
    )
}

object BuildConfigInfo {
    fun version(ctx: android.content.Context): String =
        try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "1.0" } catch (_: Exception) { "1.0" }
}
