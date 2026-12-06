package com.juan.asistente

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import juan.nucleo.Conversacion
import juan.nucleo.Interprete
import juan.nucleo.Orden

/** Lo que muestra la pantalla de Juan. */
interface Pantalla {
    fun mostrarEstado(estado: Juan.Estado, texto: String)
    fun mostrarOido(texto: String)
    fun mostrarRespuesta(r: Respuesta)
}

/**
 * Cerebro de Juan: escucha, entiende, hace y responde.
 * Vive mientras la app o el servicio de escucha estén activos.
 */
@SuppressLint("StaticFieldLeak") // solo guarda el contexto de la aplicación
object Juan {

    enum class Estado { CARGANDO, REPOSO, ESPERANDO, ESCUCHANDO, PENSANDO, HABLANDO, ERROR }

    lateinit var ajustes: Ajustes
        private set
    lateinit var telefono: Telefono
        private set
    lateinit var ia: IaLocal
        private set
    private lateinit var ctx: Context
    private lateinit var oido: Oido
    private lateinit var habla: Habla
    private val hilo = Handler(Looper.getMainLooper())

    var pantalla: Pantalla? = null
        set(v) { field = v; v?.mostrarEstado(estado, textoEstado()) }
    var estado = Estado.CARGANDO
        private set
    private var iniciado = false
    private var appVisible = false
    var servicioActivo = false
    private var atento = false          // escuchando una orden (sin necesitar «Oye Juan»)
    private var hablando = false
    private var enLlamada = false
    private var pendiente: Pendiente? = null
    private var errorOido: String? = null

    private val cerrarVentana = Runnable {
        atento = false
        if (pendiente != null) { pendiente = null; pantalla?.mostrarRespuesta(Respuesta("Lo dejé cancelado.")) }
        actualizarEscucha()
    }

    fun iniciar(context: Context) {
        if (iniciado) return
        iniciado = true
        ctx = context.applicationContext
        ajustes = Ajustes(ctx)
        telefono = Telefono(ctx)
        ia = IaLocal(ctx)
        habla = Habla(ctx, ajustes).apply {
            alEmpezar = { hilo.post { hablando = true; oido.pausar(true); cambiar(Estado.HABLANDO) } }
            alTerminar = {
                hilo.post {
                    hablando = false
                    if (!enLlamada) oido.pausar(false)
                    cambiar(estadoEscucha())
                }
            }
        }
        oido = Oido(ctx).apply {
            alParcial = { t -> if (atento) pantalla?.mostrarOido("$t…") }
            alFrase = { t -> alOir(t) }
            alError = { e -> errorOido = e; cambiar(Estado.ERROR) }
        }
        vigilarLlamadas()
        cargarOido()
        if (ia.estado() == IaLocal.Estado.DESCARGANDO) vigilarDescarga()
    }

    fun cargarOido() {
        cambiar(Estado.CARGANDO)
        oido.cargar { ok, error ->
            hilo.post {
                if (ok) { errorOido = null; actualizarEscucha() }
                else { errorOido = "No pude cargar la voz: $error"; cambiar(Estado.ERROR) }
            }
        }
    }

    /** La pantalla se abrió o se cerró. */
    fun visible(v: Boolean) {
        appVisible = v
        actualizarEscucha()
    }

    /** Tocar el orbe: escuchar una orden ya (o callar si está hablando). */
    fun tocarOrbe() {
        if (hablando) { habla.callar(); return }
        if (!oido.listo) {
            pantalla?.mostrarRespuesta(Respuesta(errorOido ?: "Estoy preparando el oído, dame unos segundos…"))
            if (!oido.cargando) cargarOido()
            return
        }
        abrirVentana()
    }

    /** Escribir una orden en vez de decirla. */
    fun escrito(texto: String) {
        if (texto.isBlank()) return
        procesar(texto)
    }

    // ------------------------------------------------------------------

    private fun escuchaContinua() = appVisible || servicioActivo

    /** Enciende o apaga el micrófono según lo que toque. */
    fun actualizarEscucha() {
        if (!iniciado) return
        val debe = (escuchaContinua() || atento) && !enLlamada
        if (debe && oido.listo && !oido.escuchando) {
            if (!oido.empezar()) return
        } else if (!debe && oido.escuchando) {
            oido.parar()
        }
        cambiar(estadoEscucha())
    }

    private fun estadoEscucha(): Estado = when {
        hablando -> Estado.HABLANDO
        !oido.listo -> if (errorOido != null) Estado.ERROR else Estado.CARGANDO
        atento -> Estado.ESCUCHANDO
        oido.escuchando -> Estado.ESPERANDO
        else -> Estado.REPOSO
    }

    private fun abrirVentana(segundos: Long = 8) {
        atento = true
        hilo.removeCallbacks(cerrarVentana)
        hilo.postDelayed(cerrarVentana, segundos * 1000)
        actualizarEscucha()
        pantalla?.mostrarOido("")
    }

    private fun alOir(texto: String) {
        if (hablando) return
        if (atento) {
            // Si repite «Oye Juan» dentro de la ventana, quitarlo.
            val resto = Interprete.quitarDespertador(texto, ajustes.palabra)
            if (resto == "") { abrirVentana(); return }
            procesar(resto ?: texto)
            return
        }
        val resto = Interprete.quitarDespertador(texto, ajustes.palabra) ?: return
        if (resto.isEmpty()) {
            habla.decir("¿Sí?")
            pantalla?.mostrarRespuesta(Respuesta("¿Sí? Te escucho…"))
            abrirVentana()
        } else {
            procesar(resto)
        }
    }

    private fun procesar(texto: String) {
        hilo.removeCallbacks(cerrarVentana)
        atento = false
        pantalla?.mostrarOido("«$texto»")
        cambiar(Estado.PENSANDO)

        val orden = Interprete.interpretar(texto)
        val p = pendiente
        pendiente = null
        val r = when {
            orden == Orden.Si && p != null -> p.accion()
            orden == Orden.No && p != null -> Respuesta("Vale, no lo hago.")
            orden == Orden.Si || orden == Orden.No -> Respuesta(Conversacion.responder(texto) ?: "Vale.")
            orden is Orden.Desconocido -> conversar(texto) ?: return
            else -> telefono.ejecutar(orden)
        }
        responder(r)
    }

    /**
     * No era una orden: charla. Primero respuestas rápidas, luego apps nombradas,
     * y si está descargado, el cerebro de IA dentro del celular.
     * Devuelve null si la respuesta llegará más tarde (la IA está pensando).
     */
    private fun conversar(texto: String): Respuesta? {
        Conversacion.responder(texto)?.let { return Respuesta(it) }
        telefono.adivinarApp(texto)?.let { return it }
        if (ia.estado() == IaLocal.Estado.LISTO) {
            pantalla?.mostrarRespuesta(Respuesta("Pensando…"))
            ia.preguntar(texto) { resp ->
                responder(Respuesta(resp ?: "Se me trabó el cerebro (${ia.ultimoError ?: "error"}). Intenta otra vez."))
            }
            return null
        }
        return Respuesta(Conversacion.noEntendi(texto, hayIa = false))
    }

    /** Descarga el cerebro de conversación y avisa cuando esté listo. */
    fun descargarIa(soloWifi: Boolean) {
        ia.descargar(soloWifi)
        vigilarDescarga()
    }

    private var vigilando = false

    private fun vigilarDescarga() {
        if (vigilando) return
        vigilando = true
        hilo.postDelayed(object : Runnable {
            override fun run() {
                val e = ia.estado()
                if (e != IaLocal.Estado.DESCARGANDO) vigilando = false
                when (e) {
                    IaLocal.Estado.DESCARGANDO -> {
                        pantalla?.mostrarOido("Descargando cerebro de conversación: ${ia.progreso()} %")
                        hilo.postDelayed(this, 3000)
                    }
                    IaLocal.Estado.LISTO -> responder(Respuesta("¡Ya tengo mi cerebro de conversación! Ahora puedes hablarme de lo que quieras."))
                    IaLocal.Estado.ERROR -> responder(Respuesta("No pude descargar el cerebro: ${ia.ultimoError}. Inténtalo otra vez en ⚙️ Ajustes."))
                    IaLocal.Estado.NO_DESCARGADO -> pantalla?.mostrarOido("")
                }
            }
        }, 2000)
    }

    private fun responder(r: Respuesta) {
        pendiente = r.pendiente
        pantalla?.mostrarRespuesta(r)
        habla.decir(r.texto)
        if (r.pendiente != null) abrirVentana(12) else actualizarEscucha()
    }

    private fun cambiar(e: Estado) {
        estado = e
        pantalla?.mostrarEstado(e, textoEstado())
    }

    private fun textoEstado(): String = when (estado) {
        Estado.CARGANDO -> "Preparando el oído…"
        Estado.REPOSO -> "Toca el orbe para hablar"
        Estado.ESPERANDO -> "Di «${ajustes.palabra.replaceFirstChar { it.uppercase() }}» o toca el orbe"
        Estado.ESCUCHANDO -> if (pendiente != null) "Esperando tu «sí» o «no»…" else "Te escucho…"
        Estado.PENSANDO -> "Pensando…"
        Estado.HABLANDO -> "Hablando (toca para callar)"
        Estado.ERROR -> errorOido ?: "Error"
    }

    /** Durante una llamada, Juan suelta el micrófono. */
    @Suppress("DEPRECATION")
    private fun vigilarLlamadas() {
        try {
            val tm = ctx.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return
            tm.listen(object : PhoneStateListener() {
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    hilo.post {
                        enLlamada = state != TelephonyManager.CALL_STATE_IDLE
                        actualizarEscucha()
                    }
                }
            }, PhoneStateListener.LISTEN_CALL_STATE)
        } catch (_: Exception) {
            // En Android 12+ esto pide otro permiso; si falla, seguimos sin vigilar llamadas.
        }
    }
}
