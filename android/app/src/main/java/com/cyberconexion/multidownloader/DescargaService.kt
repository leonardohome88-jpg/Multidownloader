package com.cyberconexion.multidownloader

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*

/** Mantiene vivas las descargas aunque se cierre la app, con una notificación de progreso. */
class DescargaService : Service() {
    private var tarea: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = notificacion("Preparando descargas…", 0, true)
        if (Build.VERSION.SDK_INT >= 29)
            ServiceCompat.startForeground(this, ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(ID, n)
        if (tarea == null) tarea = App.scope.launch {
            while (isActive) {
                val r = Descargas.resumen()
                if (r == null) break
                try { NotificationManagerCompat.from(this@DescargaService).notify(ID, notificacion(r.first, r.second, false)) } catch (_: SecurityException) {}
                delay(1000)
            }
            withContext(Dispatchers.Main) {
                ServiceCompat.stopForeground(this@DescargaService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            tarea = null
        }
        return START_NOT_STICKY
    }

    private fun notificacion(texto: String, pct: Int, indeterminado: Boolean): Notification {
        val abrir = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, App.CANAL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("MultiDownloader Pro")
            .setContentText(texto)
            .setProgress(100, pct, indeterminado)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(abrir)
            .build()
    }

    override fun onDestroy() { tarea?.cancel(); super.onDestroy() }

    companion object {
        private const val ID = 77
        fun iniciar(ctx: Context) {
            try { ContextCompat.startForegroundService(ctx, Intent(ctx, DescargaService::class.java)) } catch (_: Exception) {}
        }
    }
}
