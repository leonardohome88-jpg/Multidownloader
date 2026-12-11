package com.cyberconexion.multidownloader

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.cyberconexion.multidownloader.ui.*

class MainActivity : ComponentActivity() {

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pedirPermisos()
        recibirCompartido(intent)

        setContent {
            TemaApp {
                val aj by Config.estado.collectAsState()
                val motor by Motor.estado.collectAsState()
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Image(painterResource(R.drawable.logo), null, Modifier.size(36.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(buildAnnotatedString {
                                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("Multi") }
                                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)) { append("Downloader") }
                                        append(" Pro")
                                    })
                                }
                            },
                            actions = {
                                IconButton(onClick = { Config.cambiar { it.copy(tema = (it.tema + 1) % 3) } }) {
                                    Icon(when (aj.tema) { 1 -> Icons.Default.LightMode; 2 -> Icons.Default.DarkMode; else -> Icons.Default.BrightnessAuto }, "Tema")
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                        )
                    },
                    bottomBar = {
                        NavigationBar {
                            val items = listOf(
                                Triple("Lote", Icons.Default.Download, 0),
                                Triple("Individual", Icons.Default.Link, 1),
                                Triple("Completados", Icons.Default.CheckCircle, 2),
                                Triple("Ajustes", Icons.Default.Settings, 3),
                            )
                            items.forEach { (t, ic, i) ->
                                NavigationBarItem(selected = UiEstado.pestana == i, onClick = { UiEstado.pestana = i },
                                    icon = {
                                        if (i == 0 && Descargas.loteTrabajando || i == 1 && Descargas.indTrabajando)
                                            BadgedBox(badge = { Badge() }) { Icon(ic, t) } else Icon(ic, t)
                                    }, label = { Text(t) })
                            }
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.background,
                ) { pad ->
                    Column(Modifier.padding(pad).fillMaxSize()) {
                        if (motor is EstadoMotor.Iniciando || motor is EstadoMotor.Actualizando) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text(if (motor is EstadoMotor.Actualizando) (motor as EstadoMotor.Actualizando).texto else "Preparando el motor de descarga (la primera vez tarda un poco)…",
                                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
                        }
                        if (motor is EstadoMotor.Falla) Text((motor as EstadoMotor.Falla).mensaje, color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(14.dp))
                        Box(Modifier.weight(1f)) {
                            when (UiEstado.pestana) {
                                0 -> PantallaLote()
                                1 -> PantallaIndividual()
                                2 -> PantallaCompletados()
                                else -> PantallaAjustes()
                            }
                        }
                    }
                }
                DialogoBusqueda(alElegirIndividual = { url ->
                    UiEstado.url = url
                    UiEstado.pestana = 1
                    UiEstado.analizarAlAbrir = true
                })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        recibirCompartido(intent)
    }

    /** "Compartir" desde YouTube/TikTok/etc. → abre Individual y analiza. */
    private fun recibirCompartido(i: Intent?) {
        if (i?.action != Intent.ACTION_SEND) return
        val texto = i.getStringExtra(Intent.EXTRA_TEXT) ?: return
        val url = Regex("""https?://\S+""").find(texto)?.value ?: return
        UiEstado.url = url
        UiEstado.pestana = 1
        UiEstado.analizarAlAbrir = true
    }

    private fun pedirPermisos() {
        val faltan = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            faltan += Manifest.permission.POST_NOTIFICATIONS
        if (Build.VERSION.SDK_INT <= 28 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
            faltan += Manifest.permission.WRITE_EXTERNAL_STORAGE
        if (faltan.isNotEmpty()) ActivityCompat.requestPermissions(this, faltan.toTypedArray(), 1)
    }
}
