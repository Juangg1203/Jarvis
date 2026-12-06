package com.juan.asistente

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Al encender el teléfono, vuelve a escuchar «Oye Juan» si estaba activado. */
class AlArrancar : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && Ajustes(context).escuchaFondo) {
            EscuchaService.iniciar(context)
        }
    }
}
