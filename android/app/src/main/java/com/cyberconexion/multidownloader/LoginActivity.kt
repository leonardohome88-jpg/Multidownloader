package com.cyberconexion.multidownloader

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.cyberconexion.multidownloader.ui.TemaApp

/** Navegador interno para iniciar sesión en YouTube una sola vez. */
class LoginActivity : ComponentActivity() {
    private val urlLogin = "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true" +
        "&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26app%3Dm%26next%3Dhttps%253A%252F%252Fm.youtube.com%252F"

    @OptIn(ExperimentalMaterial3Api::class)
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        CookieManager.getInstance().setAcceptCookie(true)
        setContent {
            TemaApp {
                var iniciada by remember { mutableStateOf(Sesion.revisar()) }
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = {
                                Column {
                                    Text(if (iniciada) "✔ Sesión iniciada" else "Iniciar sesión en YouTube", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        if (iniciada) "Ya puedes tocar Listo" else "Solo se hace una vez. Tu contraseña no se guarda en la app.",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            },
                            navigationIcon = { IconButton(onClick = { finish() }) { Icon(Icons.Default.Close, "Cerrar") } },
                            actions = {
                                FilledTonalButton(onClick = {
                                    Sesion.exportar(this@LoginActivity)
                                    setResult(if (Sesion.revisar()) RESULT_OK else RESULT_CANCELED)
                                    finish()
                                }, modifier = Modifier.padding(end = 8.dp)) {
                                    Icon(Icons.Default.Check, null); Spacer(Modifier.width(6.dp)); Text("Listo")
                                }
                            }
                        )
                    }
                ) { pad ->
                    AndroidView(
                        modifier = Modifier.padding(pad).fillMaxSize(),
                        factory = { c ->
                            WebView(c).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.userAgentString = Sesion.agenteLimpio(settings.userAgentString)
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                webViewClient = object : WebViewClient() {
                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        CookieManager.getInstance().flush()
                                        iniciada = Sesion.revisar()
                                    }
                                }
                                loadUrl(if (Sesion.revisar()) "https://m.youtube.com/" else urlLogin)
                            }
                        }
                    )
                }
            }
        }
    }
}
