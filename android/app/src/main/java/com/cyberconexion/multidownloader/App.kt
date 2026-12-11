package com.cyberconexion.multidownloader

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        instancia = this
        Config.iniciar(this)
        Historial.cargar(this)
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CANAL, "Descargas", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Progreso de las descargas"
                }
            )
        }
        // yt-dlp + Python + ffmpeg se preparan en segundo plano
        scope.launch { Motor.iniciar(this@App) }
    }

    companion object {
        const val CANAL = "descargas"
        lateinit var instancia: App
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
