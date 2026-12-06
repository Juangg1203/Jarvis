package com.juan.asistente

import android.content.Context
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService

/**
 * Oído de Juan: reconocimiento de voz en español 100 % dentro del teléfono (Vosk).
 * No manda nada a internet.
 */
class Oido(private val context: Context) {

    var alParcial: (String) -> Unit = {}
    var alFrase: (String) -> Unit = {}
    var alError: (String) -> Unit = {}

    private var modelo: Model? = null
    private var servicio: SpeechService? = null
    var cargando = false
        private set
    val listo get() = modelo != null
    val escuchando get() = servicio != null

    /** Copia el modelo de voz al teléfono la primera vez (tarda unos segundos) y lo carga. */
    fun cargar(alTerminar: (Boolean, String?) -> Unit) {
        if (modelo != null) { alTerminar(true, null); return }
        if (cargando) return
        cargando = true
        StorageService.unpack(
            context, "model-es", "model",
            { m: Model -> modelo = m; cargando = false; alTerminar(true, null) },
            { e: java.io.IOException -> cargando = false; alTerminar(false, e.message) },
        )
    }

    fun empezar(): Boolean {
        if (servicio != null) return true
        val m = modelo ?: return false
        return try {
            val rec = Recognizer(m, 16000.0f)
            val s = SpeechService(rec, 16000.0f)
            s.startListening(oyente)
            servicio = s
            true
        } catch (e: Exception) {
            alError(e.message ?: "No pude usar el micrófono")
            false
        }
    }

    fun pausar(pausa: Boolean) { servicio?.setPause(pausa) }

    fun parar() {
        servicio?.let {
            try { it.stop(); it.shutdown() } catch (_: Exception) {}
        }
        servicio = null
    }

    private val oyente = object : RecognitionListener {
        override fun onPartialResult(hypothesis: String?) {
            val t = leer(hypothesis, "partial")
            if (t.isNotEmpty()) alParcial(t)
        }
        override fun onResult(hypothesis: String?) {
            val t = leer(hypothesis, "text")
            if (t.isNotEmpty()) alFrase(t)
        }
        override fun onFinalResult(hypothesis: String?) {
            val t = leer(hypothesis, "text")
            if (t.isNotEmpty()) alFrase(t)
        }
        override fun onError(exception: Exception?) {
            parar()
            alError(exception?.message ?: "Error del micrófono")
        }
        override fun onTimeout() { parar() }
    }

    private fun leer(json: String?, campo: String): String =
        try { JSONObject(json ?: "{}").optString(campo, "").trim() } catch (_: Exception) { "" }
}
