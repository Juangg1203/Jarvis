package com.juan.asistente

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import java.io.File
import java.util.concurrent.Executors

/**
 * Cerebro de conversación: una IA pequeña (Qwen2.5 0.5B, gratis, licencia Apache 2.0)
 * que corre DENTRO del celular. Se descarga una sola vez (~550 MB, por wifi) y después
 * funciona sin internet. Nada de lo que dices sale del teléfono.
 */
class IaLocal(private val ctx: Context) {

    enum class Estado { NO_DESCARGADO, DESCARGANDO, LISTO, ERROR }

    companion object {
        const val URL_MODELO =
            "https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct/resolve/main/Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task"
        const val TAMANO_MB = 550
        private const val MINIMO_BYTES = 400L * 1024 * 1024
        private const val LIBERAR_TRAS_MS = 4 * 60 * 1000L
    }

    private val carpeta: File get() = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "modelos").apply { mkdirs() }
    private val archivo: File get() = File(carpeta, "juan-ia.task")
    private val parcial: File get() = File(carpeta, "juan-ia.part")
    private val prefs = ctx.getSharedPreferences("juan-ia", Context.MODE_PRIVATE)
    private val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    private val ejecutor = Executors.newSingleThreadExecutor()
    private val principal = Handler(Looper.getMainLooper())
    private var llm: LlmInference? = null
    private val historial = ArrayDeque<Pair<String, String>>()
    var ultimoError: String? = null
        private set

    private val liberar = Runnable { ejecutor.execute { llm?.close(); llm = null } }

    // ------------------------------------------------------------------ descarga

    fun estado(): Estado {
        if (archivo.exists() && archivo.length() > MINIMO_BYTES) return Estado.LISTO
        val id = prefs.getLong("descarga", -1L)
        if (id < 0) return Estado.NO_DESCARGADO
        dm.query(DownloadManager.Query().setFilterById(id))?.use { c ->
            if (!c.moveToFirst()) { prefs.edit().remove("descarga").apply(); return Estado.NO_DESCARGADO }
            return when (c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    prefs.edit().remove("descarga").apply()
                    if (parcial.exists() && parcial.renameTo(archivo) && archivo.length() > MINIMO_BYTES) Estado.LISTO
                    else { ultimoError = "La descarga quedó incompleta."; Estado.ERROR }
                }
                DownloadManager.STATUS_FAILED -> {
                    prefs.edit().remove("descarga").apply()
                    ultimoError = "La descarga falló (código ${c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))})."
                    Estado.ERROR
                }
                else -> Estado.DESCARGANDO
            }
        }
        return Estado.NO_DESCARGADO
    }

    /** 0–100 mientras descarga. */
    fun progreso(): Int {
        val id = prefs.getLong("descarga", -1L)
        if (id < 0) return 0
        dm.query(DownloadManager.Query().setFilterById(id))?.use { c ->
            if (c.moveToFirst()) {
                val hecho = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                if (total > 0) return (hecho * 100 / total).toInt()
            }
        }
        return 0
    }

    fun descargar(soloWifi: Boolean = true) {
        if (estado() == Estado.DESCARGANDO || estado() == Estado.LISTO) return
        parcial.delete()
        ultimoError = null
        val pedido = DownloadManager.Request(Uri.parse(URL_MODELO))
            .setTitle("Juan: cerebro de conversación")
            .setDescription("Se descarga una sola vez (~$TAMANO_MB MB)")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationUri(Uri.fromFile(parcial))
            .setAllowedOverMetered(!soloWifi)
            .setAllowedOverRoaming(false)
        prefs.edit().putLong("descarga", dm.enqueue(pedido)).apply()
    }

    fun cancelar() {
        val id = prefs.getLong("descarga", -1L)
        if (id >= 0) dm.remove(id)
        prefs.edit().remove("descarga").apply()
        parcial.delete()
    }

    fun borrar() {
        cancelar()
        ejecutor.execute { llm?.close(); llm = null; archivo.delete() }
    }

    // ------------------------------------------------------------------ conversar

    private val sistema =
        "Eres Juan, un asistente de voz amable que vive en el celular de tu dueño. " +
            "Respondes SIEMPRE en español, en 1 a 3 frases cortas, cálidas y sencillas, sin listas ni emojis. " +
            "Nunca digas que hiciste algo en el teléfono (llamar, abrir apps, enviar mensajes): solo conversas. " +
            "Si no sabes algo o necesitarías internet, dilo con honestidad."

    private fun armarPrompt(pregunta: String): String {
        val sb = StringBuilder("<|im_start|>system\n$sistema<|im_end|>\n")
        for ((u, a) in historial) sb.append("<|im_start|>user\n$u<|im_end|>\n<|im_start|>assistant\n$a<|im_end|>\n")
        sb.append("<|im_start|>user\n$pregunta<|im_end|>\n<|im_start|>assistant\n")
        return sb.toString()
    }

    /** Responde en segundo plano; [alResponder] se llama en el hilo principal (null si falló). */
    fun preguntar(pregunta: String, alResponder: (String?) -> Unit) {
        principal.removeCallbacks(liberar)
        ejecutor.execute {
            val respuesta = try {
                val motor = llm ?: LlmInference.createFromOptions(
                    ctx,
                    LlmInference.LlmInferenceOptions.builder()
                        .setModelPath(archivo.absolutePath)
                        .setMaxTokens(768)
                        .build(),
                ).also { llm = it }
                limpiar(motor.generateResponse(armarPrompt(pregunta)))
            } catch (e: Throwable) {
                ultimoError = e.message
                null
            }
            if (!respuesta.isNullOrBlank()) {
                historial.addLast(pregunta to respuesta)
                while (historial.size > 2) historial.removeFirst()
            }
            principal.post {
                alResponder(respuesta)
                principal.postDelayed(liberar, LIBERAR_TRAS_MS) // suelta la memoria si no se usa
            }
        }
    }

    private fun limpiar(t: String): String =
        t.replace("<|im_end|>", "").replace("<|im_start|>", "").replace("assistant\n", "")
            .replace(Regex("[*#_`]"), "").replace(Regex("\\s+"), " ").trim()
}
