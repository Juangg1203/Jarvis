package com.juan.asistente

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/** Mantiene a Juan escuchando «Oye Juan» con la app cerrada (muestra una notificación fija). */
class EscuchaService : Service() {

    companion object {
        private const val CANAL = "escucha"
        private const val PARAR = "com.juan.asistente.PARAR"

        fun iniciar(ctx: Context) {
            ContextCompat.startForegroundService(ctx, Intent(ctx, EscuchaService::class.java))
        }

        fun detener(ctx: Context) {
            ctx.stopService(Intent(ctx, EscuchaService::class.java))
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == PARAR) {
            Juan.iniciar(this)
            Juan.ajustes.escuchaFondo = false
            stopSelf()
            return START_NOT_STICKY
        }
        val tipo = if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        try {
            ServiceCompat.startForeground(this, 7, notificacion(), tipo)
        } catch (e: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        Juan.iniciar(this)
        Juan.servicioActivo = true
        Juan.actualizarEscucha()
        return START_STICKY
    }

    override fun onDestroy() {
        Juan.servicioActivo = false
        Juan.actualizarEscucha()
        super.onDestroy()
    }

    private fun notificacion(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CANAL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CANAL, "Juan escuchando", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Aviso fijo mientras Juan espera «Oye Juan»"
                    setShowBadge(false)
                }
            )
        }
        val abrir = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val parar = PendingIntent.getService(
            this, 1, Intent(this, EscuchaService::class.java).setAction(PARAR),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val palabra = try { Juan.ajustes.palabra } catch (_: Exception) { Ajustes(this).palabra }
        return NotificationCompat.Builder(this, CANAL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Juan te escucha")
            .setContentText("Di «${palabra.replaceFirstChar { it.uppercase() }}» cuando me necesites")
            .setContentIntent(abrir)
            .addAction(0, "Dejar de escuchar", parar)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }
}
