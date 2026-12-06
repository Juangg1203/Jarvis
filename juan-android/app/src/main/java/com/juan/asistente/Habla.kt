package com.juan.asistente

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Voz de Juan (usa el motor de voz del propio teléfono, sin internet). */
class Habla(context: Context, private val ajustes: Ajustes) {

    var alEmpezar: () -> Unit = {}
    var alTerminar: () -> Unit = {}
    private var listo = false
    private var pendiente: String? = null
    private var contador = 0

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { estado ->
        if (estado == TextToSpeech.SUCCESS) {
            elegirIdioma()
            listo = true
            pendiente?.let { decir(it) }
            pendiente = null
        }
    }

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = alEmpezar()
            override fun onDone(id: String?) = alTerminar()
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) = alTerminar()
            override fun onError(id: String?, code: Int) = alTerminar()
        })
    }

    private fun elegirIdioma() {
        val opciones = listOf(Locale("es", "CO"), Locale("es", "MX"), Locale("es", "US"), Locale("es", "ES"), Locale("es"))
        for (l in opciones) {
            val r = tts.setLanguage(l)
            if (r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED) return
        }
    }

    fun decir(texto: String) {
        if (!ajustes.hablar || texto.isBlank()) { alTerminar(); return }
        if (!listo) { pendiente = texto; return }
        tts.setSpeechRate(ajustes.velocidad)
        tts.speak(texto, TextToSpeech.QUEUE_FLUSH, null, "juan-${contador++}")
    }

    fun callar() { if (listo) tts.stop() }

    fun cerrar() { tts.shutdown() }
}
