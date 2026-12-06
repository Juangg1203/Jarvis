package com.juan.asistente

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity(), Pantalla {

    private lateinit var orbe: OrbeView
    private lateinit var estado: TextView
    private lateinit var oido: TextView
    private lateinit var respuesta: TextView
    private lateinit var panel: ScrollView
    private lateinit var resultados: LinearLayout
    private lateinit var entrada: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        orbe = findViewById(R.id.orbe)
        estado = findViewById(R.id.estado)
        oido = findViewById(R.id.oido)
        respuesta = findViewById(R.id.respuesta)
        panel = findViewById(R.id.panelResultados)
        resultados = findViewById(R.id.resultados)
        entrada = findViewById(R.id.entrada)

        Juan.iniciar(this)
        Juan.telefono.actividad = this
        Juan.pantalla = this

        orbe.setOnClickListener { Juan.tocarOrbe() }
        findViewById<ImageButton>(R.id.botonEnviar).setOnClickListener { enviar() }
        entrada.setOnEditorActionListener { _, id, _ ->
            if (id == EditorInfo.IME_ACTION_SEND) { enviar(); true } else false
        }
        findViewById<ImageButton>(R.id.botonAjustes).setOnClickListener { mostrarAjustes() }

        respuesta.text = "Toca el orbe o di «${Juan.ajustes.palabra.replaceFirstChar { it.uppercase() }}»"
        pedirPermisosIniciales()
        if (Juan.ajustes.escuchaFondo && tiene(Manifest.permission.RECORD_AUDIO)) EscuchaService.iniciar(this)
        if (intent?.action == Intent.ACTION_ASSIST) orbe.post { Juan.tocarOrbe() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_ASSIST) Juan.tocarOrbe()
    }

    override fun onStart() {
        super.onStart()
        Juan.telefono.actividad = this
        Juan.pantalla = this
        if (tiene(Manifest.permission.RECORD_AUDIO)) Juan.visible(true)
    }

    override fun onStop() {
        Juan.visible(false)
        if (Juan.pantalla === this) Juan.pantalla = null
        if (Juan.telefono.actividad === this) Juan.telefono.actividad = null
        super.onStop()
    }

    private fun enviar() {
        val t = entrada.text.toString()
        entrada.setText("")
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(entrada.windowToken, 0)
        Juan.escrito(t)
    }

    // ------------------------------------------------------------------ Pantalla

    override fun mostrarEstado(estado: Juan.Estado, texto: String) {
        runOnUiThread {
            orbe.estado = estado
            this.estado.text = texto
        }
    }

    override fun mostrarOido(texto: String) {
        runOnUiThread { oido.text = texto }
    }

    override fun mostrarRespuesta(r: Respuesta) {
        runOnUiThread {
            respuesta.text = r.texto
            resultados.removeAllViews()
            for (res in r.resultados) resultados.addView(fila(res))
            panel.visibility = if (r.resultados.isEmpty()) View.GONE else View.VISIBLE
            panel.scrollTo(0, 0)
            val faltan = r.permisos.filterNot { tiene(it) }
            if (faltan.isNotEmpty()) ActivityCompat.requestPermissions(this, faltan.toTypedArray(), 2)
        }
    }

    private fun fila(r: Resultado): View {
        val d = resources.displayMetrics.density
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((10 * d).toInt(), (8 * d).toInt(), (10 * d).toInt(), (8 * d).toInt())
            addView(TextView(context).apply {
                text = r.titulo
                textSize = 15f
                setTextColor(ContextCompat.getColor(context, R.color.texto))
            })
            if (r.detalle.isNotEmpty()) addView(TextView(context).apply {
                text = r.detalle
                textSize = 12f
                setTextColor(ContextCompat.getColor(context, R.color.texto_suave))
            })
            isClickable = true
            setOnClickListener { r.alTocar() }
        }
    }

    // ------------------------------------------------------------------ permisos

    private fun tiene(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun pedirPermisosIniciales() {
        val lista = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.CALL_PHONE,
        )
        if (Build.VERSION.SDK_INT >= 33) {
            lista += listOf(
                Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.POST_NOTIFICATIONS,
            )
        } else {
            lista += Manifest.permission.READ_EXTERNAL_STORAGE
            if (Build.VERSION.SDK_INT <= 29) lista += Manifest.permission.WRITE_EXTERNAL_STORAGE
        }
        val faltan = lista.filterNot { tiene(it) }
        if (faltan.isNotEmpty()) ActivityCompat.requestPermissions(this, faltan.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (tiene(Manifest.permission.RECORD_AUDIO)) {
            Juan.visible(true)
        } else if (requestCode == 1) {
            respuesta.text = "Sin permiso de micrófono no te puedo oír. Puedes escribirme abajo."
        }
    }

    // ------------------------------------------------------------------ ajustes

    /**
     * Android 13+ bloquea algunos permisos («Controlado por ajustes restringidos») a las apps
     * instaladas desde un APK. Hay que desbloquearlos a mano una vez.
     */
    private fun guiarAjustesRestringidos() {
        AlertDialog.Builder(this, R.style.Dialogo_Juan)
            .setTitle("Desbloquear el permiso")
            .setMessage(
                "Android bloquea este permiso porque instalaste Juan desde un archivo. Se desbloquea una sola vez:\n\n" +
                    "1. Pulsa «Ir» y se abrirá la información de Juan.\n" +
                    "2. Toca los tres puntos ⋮ arriba a la derecha.\n" +
                    "3. Elige «Permitir ajustes restringidos» y confirma con tu huella o PIN.\n" +
                    "4. Vuelve a Juan, entra a ⚙️ y pulsa otra vez «Permitir abrir apps desde segundo plano». Ahora el interruptor sí se podrá activar.\n\n" +
                    "Si no ves los tres puntos, primero intenta activar el permiso una vez (saldrá el aviso de restringido) y vuelve a la información de la app."
            )
            .setPositiveButton("Ir") { _, _ ->
                // Si ya lo desbloqueó, ir directo al permiso; si no, a la información de la app.
                try {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                } catch (_: Exception) {}
            }
            .setNeutralButton("Ya lo desbloqueé") { _, _ ->
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
            .setNegativeButton("Cerrar", null)
            .show()
    }

    @SuppressLint("BatteryLife")
    private fun mostrarAjustes() {
        val d = resources.displayMetrics.density
        val caja = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((22 * d).toInt(), (12 * d).toInt(), (22 * d).toInt(), 0)
        }
        fun etiqueta(t: String) = TextView(this).apply {
            text = t; textSize = 13f
            setTextColor(ContextCompat.getColor(context, R.color.texto_suave))
            setPadding(0, (10 * d).toInt(), 0, (2 * d).toInt())
        }
        caja.addView(etiqueta("Palabra para despertarme"))
        val palabra = EditText(this).apply {
            setText(Juan.ajustes.palabra)
            setTextColor(ContextCompat.getColor(context, R.color.texto))
            setSingleLine()
        }
        caja.addView(palabra)
        val fondo = SwitchCompat(this).apply {
            text = "Escuchar con la app cerrada"
            isChecked = Juan.ajustes.escuchaFondo
            setTextColor(ContextCompat.getColor(context, R.color.texto))
            setPadding(0, (12 * d).toInt(), 0, 0)
        }
        caja.addView(fondo)
        caja.addView(etiqueta("Usa un poco más de batería y deja una notificación fija."))
        val voz = SwitchCompat(this).apply {
            text = "Responder en voz alta"
            isChecked = Juan.ajustes.hablar
            setTextColor(ContextCompat.getColor(context, R.color.texto))
            setPadding(0, (12 * d).toInt(), 0, 0)
        }
        caja.addView(voz)

        fun boton(t: String, accion: () -> Unit) = Button(this).apply {
            text = t
            isAllCaps = false
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setOnClickListener { accion() }
        }
        // --- Cerebro de conversación (IA dentro del celular) ---
        caja.addView(etiqueta("Conversar de todo (IA dentro del celular, gratis y privada)"))
        val estadoIa = TextView(this).apply {
            textSize = 14f
            setTextColor(ContextCompat.getColor(context, R.color.texto))
        }
        caja.addView(estadoIa)
        val wifi = SwitchCompat(this).apply {
            text = "Descargar solo con wifi"
            isChecked = true
            setTextColor(ContextCompat.getColor(context, R.color.texto))
        }
        val botonIa = Button(this).apply { isAllCaps = false }
        fun pintarIa() {
            when (Juan.ia.estado()) {
                IaLocal.Estado.NO_DESCARGADO, IaLocal.Estado.ERROR -> {
                    estadoIa.text = (Juan.ia.ultimoError?.let { "⚠️ $it\n" } ?: "") +
                        "No descargado. Pesa unos ${IaLocal.TAMANO_MB} MB, se baja una sola vez y luego funciona sin internet."
                    botonIa.text = "Descargar cerebro de conversación"
                    botonIa.setOnClickListener {
                        Juan.descargarIa(wifi.isChecked)
                        respuesta.text = "Descargando el cerebro. Te aviso cuando esté listo."
                        pintarIa()
                    }
                    wifi.visibility = View.VISIBLE
                }
                IaLocal.Estado.DESCARGANDO -> {
                    estadoIa.text = "Descargando… ${Juan.ia.progreso()} %"
                    botonIa.text = "Cancelar descarga"
                    botonIa.setOnClickListener { Juan.ia.cancelar(); pintarIa() }
                    wifi.visibility = View.GONE
                }
                IaLocal.Estado.LISTO -> {
                    estadoIa.text = "✓ Listo. Puedo conversar contigo de lo que quieras, sin internet."
                    botonIa.text = "Borrar cerebro (libera ${IaLocal.TAMANO_MB} MB)"
                    botonIa.setOnClickListener { Juan.ia.borrar(); estadoIa.postDelayed({ pintarIa() }, 500) }
                    wifi.visibility = View.GONE
                }
            }
        }
        pintarIa()
        caja.addView(wifi)
        caja.addView(botonIa)

        caja.addView(etiqueta("Permisos extra (para que funcione con la app cerrada)"))
        val overlayOk = Settings.canDrawOverlays(this)
        caja.addView(boton(if (overlayOk) "✓ Abrir apps desde segundo plano" else "Permitir abrir apps desde segundo plano") {
            if (Settings.canDrawOverlays(this)) { respuesta.text = "Ese permiso ya está activado."; return@boton }
            if (Build.VERSION.SDK_INT >= 33) guiarAjustesRestringidos()
            else startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })
        caja.addView(boton("Que el ahorro de batería no me cierre") {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            if (pm.isIgnoringBatteryOptimizations(packageName)) {
                respuesta.text = "Ya estoy fuera del ahorro de batería."
            } else {
                try {
                    startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
                } catch (_: Exception) {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
        })
        caja.addView(boton("Cambiar el brillo del sistema") {
            startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
        })
        caja.addView(boton("Modo silencio («No molestar»)") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        })
        caja.addView(boton("Todos los permisos de Juan") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })

        AlertDialog.Builder(this, R.style.Dialogo_Juan)
            .setTitle("Ajustes de Juan")
            .setView(ScrollView(this).apply { addView(caja) })
            .setPositiveButton("Guardar") { _, _ ->
                Juan.ajustes.palabra = palabra.text.toString()
                Juan.ajustes.hablar = voz.isChecked
                Juan.ajustes.escuchaFondo = fondo.isChecked
                if (fondo.isChecked && tiene(Manifest.permission.RECORD_AUDIO)) EscuchaService.iniciar(this)
                else EscuchaService.detener(this)
                respuesta.text = "Guardado. Di «${Juan.ajustes.palabra.replaceFirstChar { it.uppercase() }}» para llamarme."
                Juan.actualizarEscucha()
            }
            .setNegativeButton("Cerrar", null)
            .show()
    }
}
