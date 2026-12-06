package com.juan.asistente

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RecoverableSecurityException
import android.bluetooth.BluetoothManager
import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import juan.nucleo.Numeros
import juan.nucleo.Orden
import juan.nucleo.Orden.Nivel
import juan.nucleo.Orden.TipoAjuste
import juan.nucleo.Orden.TipoArchivo
import juan.nucleo.Texto
import java.io.File
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Algo que Juan pregunta antes de hacerlo («¿Llamo a Mamá?»). */
class Pendiente(val pregunta: String, val accion: () -> Respuesta)

/** Un elemento de la lista que aparece bajo el orbe. */
class Resultado(val titulo: String, val detalle: String, val alTocar: () -> Unit)

class Respuesta(
    val texto: String,
    val resultados: List<Resultado> = emptyList(),
    val pendiente: Pendiente? = null,
    val permisos: List<String> = emptyList(),
)

/** Las manos de Juan: todo lo que hace en el teléfono. */
class Telefono(private val ctx: Context) {

    /** Pantalla de Juan si está abierta (para diálogos del sistema). */
    var actividad: Activity? = null

    private data class App(val nombre: String, val paquete: String)
    private data class Contacto(val nombre: String, val numero: String)
    private data class Archivo(val id: Long, val uri: Uri, val nombre: String, val mime: String, val ruta: String?, val tamano: Long)

    private var ultimos: List<Archivo> = emptyList()

    fun ejecutar(o: Orden): Respuesta = try {
        when (o) {
            is Orden.AbrirApp -> abrirApp(o.nombre)
            is Orden.Llamar -> llamar(o.destino)
            is Orden.Mensaje -> mensaje(o)
            is Orden.Alarma -> alarma(o.hora, o.minuto)
            is Orden.Temporizador -> temporizador(o.segundos)
            is Orden.Linterna -> linterna(o.encender)
            is Orden.Volumen -> volumen(o.accion)
            is Orden.Brillo -> brillo(o.accion)
            is Orden.Ajuste -> ajuste(o.tipo, o.encender)
            is Orden.BuscarArchivo -> buscar(o.consulta, o.tipo)
            is Orden.BorrarArchivo -> borrarBuscando(o.consulta, o.tipo)
            is Orden.AbrirResultado -> elegido(o.numero)?.let { abrirArchivo(it) } ?: sinResultados()
            is Orden.BorrarResultado -> elegido(o.numero)?.let { confirmarBorrado(it) } ?: sinResultados()
            is Orden.Navegar -> navegar(o.destino)
            is Orden.YouTube -> youtube(o.consulta)
            Orden.Camara -> camara()
            Orden.Hora -> Respuesta("Son las " + SimpleDateFormat("h:mm a", Locale("es")).format(Date()).replace(".", ""))
            Orden.Fecha -> Respuesta("Hoy es " + SimpleDateFormat("EEEE d 'de' MMMM 'de' yyyy", Locale("es")).format(Date()))
            Orden.Bateria -> bateria()
            Orden.Ayuda -> ayuda()
            Orden.Si, Orden.No -> Respuesta("Vale.")
            is Orden.Desconocido -> Respuesta("No entendí «${o.texto}».")
        }
    } catch (e: SecurityException) {
        Respuesta("Me falta un permiso para eso. Revísalo en los ajustes de Juan.")
    } catch (e: Exception) {
        Respuesta("Algo falló: ${e.message ?: "error desconocido"}")
    }

    // ------------------------------------------------------------------ utilidades

    private fun tiene(permiso: String) =
        ContextCompat.checkSelfPermission(ctx, permiso) == PackageManager.PERMISSION_GRANTED

    private fun lanzar(intent: Intent): Boolean {
        val a = actividad
        return try {
            if (a != null && !a.isFinishing) a.startActivity(intent)
            else ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }

    private fun permisosArchivos(): List<String> =
        if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
        else if (Build.VERSION.SDK_INT >= 30) listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        else listOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)

    private fun faltan(permisos: List<String>) = permisos.filterNot { tiene(it) }

    // ------------------------------------------------------------------ apps

    private val alias = mapOf(
        "camara" to listOf("camara", "camera"),
        "galeria" to listOf("galeria", "fotos", "gallery", "google fotos"),
        "fotos" to listOf("galeria", "fotos", "gallery"),
        "tienda" to listOf("play store", "appgallery", "tienda"),
        "play store" to listOf("play store", "google play"),
        "navegador" to listOf("chrome", "navegador", "browser", "internet"),
        "internet" to listOf("chrome", "navegador", "browser"),
        "mapas" to listOf("maps", "mapas", "petal maps"),
        "correo" to listOf("gmail", "correo", "email", "outlook"),
        "mensajes" to listOf("mensajes", "messages", "sms"),
        "telefono" to listOf("telefono", "phone", "marcador"),
        "contactos" to listOf("contactos", "contacts"),
        "musica" to listOf("musica", "spotify", "youtube music", "music"),
        "reloj" to listOf("reloj", "clock"),
        "notas" to listOf("bloc de notas", "notas", "keep", "notepad"),
        "calculadora" to listOf("calculadora", "calculator"),
        "calendario" to listOf("calendario", "calendar"),
        "face" to listOf("facebook"),
        "insta" to listOf("instagram"),
        "tiktok" to listOf("tiktok", "tik tok"),
    )

    private fun apps(): List<App> {
        val pm = ctx.packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(i, 0)
            .map { App(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
            .filter { it.paquete != ctx.packageName }
            .distinctBy { it.paquete }
    }

    /**
     * Para frases sin verbo claro («el guasap», «necesito spotify»): si la frase nombra
     * una app instalada, la abre. Devuelve null si no hay ninguna.
     */
    fun adivinarApp(texto: String): Respuesta? {
        val n = Texto.normalizar(texto)
        val palabras = n.split(" ").filter { it.length >= 4 }
        if (palabras.isEmpty() || n.split(" ").size > 4) return null
        val lista = apps()
        val app = lista.firstOrNull { a ->
            val nombre = Texto.normalizar(a.nombre)
            nombre.length >= 4 && " $n ".contains(" $nombre ")
        } ?: palabras.firstNotNullOfOrNull { w ->
            if (w.length < 5) null else lista.firstOrNull { a ->
                Texto.normalizar(a.nombre).split(" ").any { it.length >= 5 && Texto.similitud(it, w) >= 0.8 }
            }
        } ?: return null
        val intent = ctx.packageManager.getLaunchIntentForPackage(app.paquete) ?: return null
        lanzar(intent)
        return Respuesta("Abriendo ${app.nombre}")
    }

    private fun abrirApp(nombre: String): Respuesta {
        val lista = apps()
        val n = Texto.normalizar(nombre)
        val candidatos = alias[n] ?: alias.entries.firstOrNull { n.startsWith(it.key) }?.value
        var app = Texto.mejorCoincidencia(n, lista) { it.nombre }
        if (app == null && candidatos != null) {
            for (c in candidatos) { app = Texto.mejorCoincidencia(c, lista) { it.nombre }; if (app != null) break }
        }
        if (app == null) {
            if (n.startsWith("ajuste") || n.startsWith("configuracion")) return ajuste(TipoAjuste.GENERAL, null)
            return Respuesta("No encontré la app «$nombre» en tu celular.")
        }
        val intent = ctx.packageManager.getLaunchIntentForPackage(app.paquete)
            ?: return Respuesta("No puedo abrir ${app.nombre}.")
        lanzar(intent)
        return Respuesta("Abriendo ${app.nombre}")
    }

    // ------------------------------------------------------------------ contactos, llamadas, mensajes

    private fun contactos(): List<Contacto> {
        val lista = mutableListOf<Contacto>()
        ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val nombre = c.getString(0) ?: continue
                val numero = c.getString(1) ?: continue
                lista += Contacto(nombre, numero)
            }
        }
        return lista.distinctBy { it.nombre + it.numero.filter(Char::isDigit) }
    }

    /** Devuelve (nombre, número) o una respuesta de error. */
    private fun resolver(destino: String): Pair<Contacto?, Respuesta?> {
        val digitos = Numeros.digitos(destino)
        val soloNumeros = Texto.normalizar(destino).split(" ").all { Numeros.esPalabraNumero(it) || it == "y" || it.startsWith("+") }
        if (digitos.length >= 3 && soloNumeros) return Contacto(digitos, digitos) to null
        if (!tiene(Manifest.permission.READ_CONTACTS))
            return null to Respuesta("Necesito permiso para ver tus contactos.", permisos = listOf(Manifest.permission.READ_CONTACTS))
        val c = Texto.mejorCoincidencia(destino, contactos(), 0.65) { it.nombre }
            ?: return null to Respuesta("No encontré a «$destino» en tus contactos.")
        return c to null
    }

    private fun llamar(destino: String): Respuesta {
        val (c, error) = resolver(destino)
        if (error != null) return error
        c!!
        val quien = if (c.nombre == c.numero) "al ${c.numero}" else "a ${c.nombre}"
        return Respuesta("¿Llamo $quien?", pendiente = Pendiente("¿Llamo $quien?") {
            val uri = Uri.parse("tel:" + Uri.encode(c.numero))
            if (tiene(Manifest.permission.CALL_PHONE)) {
                lanzar(Intent(Intent.ACTION_CALL, uri))
                Respuesta("Llamando $quien")
            } else {
                lanzar(Intent(Intent.ACTION_DIAL, uri))
                Respuesta("Te dejé el número marcado. Pulsa llamar.", permisos = listOf(Manifest.permission.CALL_PHONE))
            }
        })
    }

    private val codigosPais = mapOf(
        "co" to "57", "mx" to "52", "ar" to "54", "cl" to "56", "pe" to "51", "ec" to "593", "ve" to "58",
        "es" to "34", "us" to "1", "gt" to "502", "hn" to "504", "sv" to "503", "ni" to "505", "cr" to "506",
        "pa" to "507", "do" to "1", "bo" to "591", "py" to "595", "uy" to "598", "pr" to "1",
    )

    private fun internacional(numero: String): String {
        val limpio = numero.trim()
        val dig = limpio.filter(Char::isDigit)
        if (limpio.startsWith("+")) return dig
        if (dig.startsWith("00")) return dig.drop(2)
        val iso = (ctx.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager)?.simCountryIso?.lowercase() ?: ""
        val codigo = codigosPais[iso] ?: return dig
        if (dig.length > 10 && dig.startsWith(codigo)) return dig
        return codigo + dig.trimStart('0')
    }

    private fun paqueteWhatsapp(): String? = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull {
        try { ctx.packageManager.getPackageInfo(it, 0); true } catch (_: Exception) { false }
    }

    /** Deja el mensaje escrito y abierto. Nunca lo envía: tú pulsas enviar. */
    private fun mensaje(o: Orden.Mensaje): Respuesta {
        val (c, error) = resolver(o.destino)
        if (error != null) return error
        c!!
        val texto = o.texto.replaceFirstChar { it.uppercase() }
        val quien = if (c.nombre == c.numero) c.numero else c.nombre
        if (o.app == Orden.App.WHATSAPP) {
            val paquete = paqueteWhatsapp()
            if (paquete != null) {
                val url = "https://api.whatsapp.com/send?phone=${internacional(c.numero)}" +
                    if (texto.isNotEmpty()) "&text=" + URLEncoder.encode(texto, "UTF-8") else ""
                lanzar(Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(paquete))
                return Respuesta(
                    if (texto.isEmpty()) "Te abrí el chat de $quien en WhatsApp."
                    else "Te dejé el WhatsApp para $quien listo. Revísalo y pulsa enviar."
                )
            }
        }
        val sms = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(c.numero))).putExtra("sms_body", texto)
        lanzar(sms)
        val nota = if (o.app == Orden.App.WHATSAPP) " (no encontré WhatsApp, usé SMS)" else ""
        return Respuesta("Te dejé el mensaje para $quien listo$nota. Revísalo y pulsa enviar.")
    }

    // ------------------------------------------------------------------ alarmas

    private fun alarma(h: Int, m: Int): Respuesta {
        val i = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, h)
            .putExtra(AlarmClock.EXTRA_MINUTES, m)
            .putExtra(AlarmClock.EXTRA_MESSAGE, "Juan")
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        if (!lanzar(i)) return Respuesta("Tu reloj no me deja poner alarmas.")
        val h12 = if (h % 12 == 0) 12 else h % 12
        val parte = when (h) { in 0..11 -> "de la mañana"; in 12..18 -> "de la tarde"; else -> "de la noche" }
        return Respuesta("Alarma puesta a las $h12:${"%02d".format(m)} $parte")
    }

    private fun temporizador(s: Int): Respuesta {
        val i = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, s)
            .putExtra(AlarmClock.EXTRA_MESSAGE, "Juan")
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        if (!lanzar(i)) return Respuesta("Tu reloj no me deja poner temporizadores.")
        val texto = when {
            s >= 3600 && s % 3600 == 0 -> "${s / 3600} hora" + if (s >= 7200) "s" else ""
            s >= 60 && s % 60 == 0 -> "${s / 60} minuto" + if (s >= 120) "s" else ""
            s >= 60 -> "${s / 60} minutos y ${s % 60} segundos"
            else -> "$s segundos"
        }
        return Respuesta("Temporizador de $texto en marcha")
    }

    // ------------------------------------------------------------------ ajustes

    private fun linterna(encender: Boolean): Respuesta {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return Respuesta("Tu celular no tiene linterna.")
        cm.setTorchMode(id, encender)
        return Respuesta(if (encender) "Linterna encendida" else "Linterna apagada")
    }

    private fun volumen(n: Nivel): Respuesta {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val s = AudioManager.STREAM_MUSIC
        val max = am.getStreamMaxVolume(s)
        fun modo(modo: Int, texto: String): Respuesta {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (!nm.isNotificationPolicyAccessGranted && modo != AudioManager.RINGER_MODE_NORMAL) {
                lanzar(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                return Respuesta("Dame el permiso de «No molestar» para Juan y vuelve a pedírmelo.")
            }
            return try { am.ringerMode = modo; Respuesta(texto) } catch (e: SecurityException) {
                lanzar(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                Respuesta("Dame el permiso de «No molestar» para Juan y vuelve a pedírmelo.")
            }
        }
        return when (n) {
            Nivel.SUBIR -> { repeat(2) { am.adjustStreamVolume(s, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI) }; Respuesta("Subí el volumen") }
            Nivel.BAJAR -> { repeat(2) { am.adjustStreamVolume(s, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI) }; Respuesta("Bajé el volumen") }
            Nivel.MAXIMO -> { am.setStreamVolume(s, max, AudioManager.FLAG_SHOW_UI); Respuesta("Volumen al máximo") }
            Nivel.MINIMO -> { am.setStreamVolume(s, 1, AudioManager.FLAG_SHOW_UI); Respuesta("Volumen al mínimo") }
            Nivel.SILENCIO -> modo(AudioManager.RINGER_MODE_SILENT, "Celular en silencio")
            Nivel.VIBRAR -> modo(AudioManager.RINGER_MODE_VIBRATE, "Celular en vibración")
            Nivel.NORMAL -> modo(AudioManager.RINGER_MODE_NORMAL, "Sonido normal activado")
        }
    }

    private fun brillo(n: Nivel): Respuesta {
        if (!Settings.System.canWrite(ctx)) {
            lanzar(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + ctx.packageName)))
            return Respuesta("Activa «Modificar ajustes del sistema» para Juan y vuelve a pedírmelo.")
        }
        val cr = ctx.contentResolver
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        val actual = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128)
        val nuevo = when (n) {
            Nivel.SUBIR -> actual + 60
            Nivel.BAJAR -> actual - 60
            Nivel.MAXIMO -> 255
            Nivel.MINIMO -> 10
            else -> 128
        }.coerceIn(10, 255)
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, nuevo)
        return Respuesta("Brillo al ${nuevo * 100 / 255} %")
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun ajuste(t: TipoAjuste, encender: Boolean?): Respuesta {
        val accion = if (encender == true) "Encendí" else "Apagué"
        when (t) {
            TipoAjuste.WIFI -> {
                if (encender != null && Build.VERSION.SDK_INT < 29) {
                    val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                    if (wm.setWifiEnabled(encender)) return Respuesta("$accion el wifi")
                }
                if (Build.VERSION.SDK_INT >= 29) lanzar(Intent(Settings.Panel.ACTION_WIFI)) else lanzar(Intent(Settings.ACTION_WIFI_SETTINGS))
                return Respuesta("Te abrí el wifi" + if (encender != null) ". Android no me deja cambiarlo solo, tócalo tú." else "")
            }
            TipoAjuste.BLUETOOTH -> {
                if (encender != null && Build.VERSION.SDK_INT < 31) {
                    try {
                        val bt = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
                        if (bt != null && (if (encender) bt.enable() else bt.disable())) return Respuesta("$accion el bluetooth")
                    } catch (_: SecurityException) {}
                }
                lanzar(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                return Respuesta("Te abrí el bluetooth")
            }
            TipoAjuste.DATOS -> {
                if (Build.VERSION.SDK_INT >= 29) lanzar(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
                else if (!lanzar(Intent(Settings.ACTION_DATA_ROAMING_SETTINGS))) lanzar(Intent(Settings.ACTION_WIRELESS_SETTINGS))
                return Respuesta("Te abrí los datos móviles")
            }
            TipoAjuste.UBICACION -> { lanzar(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)); return Respuesta("Te abrí la ubicación") }
            TipoAjuste.AVION -> { lanzar(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)); return Respuesta("Te abrí el modo avión") }
            TipoAjuste.SONIDO -> { lanzar(Intent(Settings.ACTION_SOUND_SETTINGS)); return Respuesta("Ajustes de sonido") }
            TipoAjuste.PANTALLA -> { lanzar(Intent(Settings.ACTION_DISPLAY_SETTINGS)); return Respuesta("Ajustes de pantalla") }
            TipoAjuste.BATERIA -> {
                if (!lanzar(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))) lanzar(Intent(Settings.ACTION_SETTINGS))
                return Respuesta("Ajustes de batería")
            }
            TipoAjuste.GENERAL -> { lanzar(Intent(Settings.ACTION_SETTINGS)); return Respuesta("Abriendo ajustes") }
        }
    }

    private fun bateria(): Respuesta {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val nivel = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val cargando = bm.isCharging
        return Respuesta("Tienes $nivel % de batería" + if (cargando) " y se está cargando" else "")
    }

    // ------------------------------------------------------------------ archivos

    private fun consultar(consulta: String, tipo: TipoArchivo): List<Archivo> {
        val coleccion = MediaStore.Files.getContentUri("external")
        @Suppress("DEPRECATION")
        val proyeccion = arrayOf(
            MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.MIME_TYPE, MediaStore.Files.FileColumns.DATA,
            MediaStore.Files.FileColumns.SIZE, MediaStore.Files.FileColumns.MEDIA_TYPE,
        )
        val condiciones = mutableListOf<String>()
        val args = mutableListOf<String>()
        val vacias = setOf("de", "del", "la", "el", "los", "las", "mi", "mis", "y", "que", "en")
        Texto.normalizar(consulta).split(" ").filter { it.isNotEmpty() && it !in vacias }.forEach {
            condiciones += "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ?"
            args += "%$it%"
        }
        val mt = MediaStore.Files.FileColumns.MEDIA_TYPE
        when (tipo) {
            TipoArchivo.FOTO -> condiciones += "$mt = ${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE}"
            TipoArchivo.VIDEO -> condiciones += "$mt = ${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO}"
            TipoArchivo.MUSICA -> condiciones += "$mt = ${MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO}"
            TipoArchivo.DOCUMENTO -> condiciones += "(${MediaStore.Files.FileColumns.MIME_TYPE} LIKE 'application/%' OR ${MediaStore.Files.FileColumns.MIME_TYPE} LIKE 'text/%')"
            TipoArchivo.TODO -> condiciones += "${MediaStore.Files.FileColumns.MIME_TYPE} IS NOT NULL"
        }
        val lista = mutableListOf<Archivo>()
        ctx.contentResolver.query(
            coleccion, proyeccion, condiciones.joinToString(" AND "), args.toTypedArray(),
            "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC",
        )?.use { c ->
            while (c.moveToNext() && lista.size < 20) {
                val id = c.getLong(0)
                val tipoMedia = c.getInt(5)
                val base = when (tipoMedia) {
                    MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                    else -> coleccion
                }
                lista += Archivo(
                    id, ContentUris.withAppendedId(base, id), c.getString(1) ?: "(sin nombre)",
                    c.getString(2) ?: "*/*", c.getString(3), c.getLong(4),
                )
            }
        }
        return lista
    }

    private fun palabraTipo(t: TipoArchivo, plural: Boolean) = when (t) {
        TipoArchivo.FOTO -> if (plural) "fotos" else "foto"
        TipoArchivo.VIDEO -> if (plural) "videos" else "video"
        TipoArchivo.MUSICA -> if (plural) "audios" else "audio"
        TipoArchivo.DOCUMENTO -> if (plural) "documentos" else "documento"
        TipoArchivo.TODO -> if (plural) "archivos" else "archivo"
    }

    private fun tamano(b: Long) = when {
        b >= 1_048_576 -> "%.1f MB".format(b / 1_048_576.0)
        b >= 1024 -> "${b / 1024} KB"
        else -> "$b B"
    }

    private fun lista(archivos: List<Archivo>) = archivos.mapIndexed { i, a ->
        Resultado("${i + 1}. ${a.nombre}", tamano(a.tamano) + (a.ruta?.let { " · " + File(it).parentFile?.name } ?: "")) { abrirArchivo(a) }
    }

    private fun buscar(consulta: String, tipo: TipoArchivo): Respuesta {
        val falta = faltan(permisosArchivos())
        if (falta.isNotEmpty()) return Respuesta("Necesito permiso para ver tus archivos.", permisos = falta)
        val r = consultar(consulta, tipo)
        ultimos = r
        if (r.isEmpty()) return Respuesta("No encontré ${palabraTipo(tipo, true)}" + if (consulta.isNotEmpty()) " con «$consulta»" else "")
        val que = if (consulta.isEmpty()) "Tus últimas ${palabraTipo(tipo, true)}" else "Encontré ${r.size} ${palabraTipo(tipo, r.size != 1)} con «$consulta»"
        return Respuesta("$que. Di «abre el primero» o toca uno.", lista(r))
    }

    private fun elegido(n: Int): Archivo? = when {
        ultimos.isEmpty() -> null
        n == -1 -> ultimos.last()
        n in 1..ultimos.size -> ultimos[n - 1]
        else -> null
    }

    private fun sinResultados() = Respuesta("Primero pídeme que busque algo, por ejemplo «busca mis fotos».")

    private fun abrirArchivo(a: Archivo): Respuesta {
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(a.uri, a.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return if (lanzar(i)) Respuesta("Abriendo ${a.nombre}") else Respuesta("No tengo una app para abrir ${a.nombre}")
    }

    private fun borrarBuscando(consulta: String, tipo: TipoArchivo): Respuesta {
        val falta = faltan(permisosArchivos())
        if (falta.isNotEmpty()) return Respuesta("Necesito permiso para ver tus archivos.", permisos = falta)
        val r = consultar(consulta, tipo)
        ultimos = r
        return when (r.size) {
            0 -> Respuesta("No encontré nada con «$consulta» para borrar.")
            1 -> confirmarBorrado(r[0])
            else -> Respuesta("Hay ${r.size} archivos con «$consulta». Dime cuál: «borra el primero», «borra el segundo»…", lista(r))
        }
    }

    private fun confirmarBorrado(a: Archivo): Respuesta {
        val donde = if (Build.VERSION.SDK_INT >= 30) " Irá a la papelera." else " Se borra para siempre."
        val pregunta = "¿Borro «${a.nombre}»?$donde"
        return Respuesta(pregunta, pendiente = Pendiente(pregunta) { borrar(a) })
    }

    private fun borrar(a: Archivo): Respuesta {
        val cr = ctx.contentResolver
        if (Build.VERSION.SDK_INT >= 30) {
            val pi: PendingIntent = MediaStore.createTrashRequest(cr, listOf(a.uri), true)
            val act = actividad
            if (act != null) act.startIntentSenderForResult(pi.intentSender, 41, null, 0, 0, 0) else pi.send()
            ultimos = ultimos - a
            return Respuesta("Confirma en la ventana del sistema y «${a.nombre}» irá a la papelera.")
        }
        try {
            val filas = cr.delete(a.uri, null, null)
            if (filas > 0) { ultimos = ultimos - a; return Respuesta("Listo, borré «${a.nombre}».") }
        } catch (e: SecurityException) {
            if (Build.VERSION.SDK_INT == 29 && e is RecoverableSecurityException) {
                val act = actividad
                if (act != null) {
                    act.startIntentSenderForResult(e.userAction.actionIntent.intentSender, 42, null, 0, 0, 0)
                    return Respuesta("Confirma en la ventana del sistema y vuelve a pedírmelo.")
                }
            }
        }
        val f = a.ruta?.let { File(it) }
        if (f != null && f.exists() && f.delete()) {
            try { cr.delete(a.uri, null, null) } catch (_: Exception) {}
            ultimos = ultimos - a
            return Respuesta("Listo, borré «${a.nombre}».")
        }
        return Respuesta("No pude borrar «${a.nombre}». Puede que Android no me deje.")
    }

    // ------------------------------------------------------------------ otros

    private fun camara(): Respuesta {
        if (!lanzar(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))) return abrirApp("camara")
        return Respuesta("Abriendo la cámara")
    }

    private fun navegar(destino: String): Respuesta {
        val ok = lanzar(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(destino))))
        return if (ok) Respuesta("Buscando cómo llegar a $destino") else Respuesta("No tienes una app de mapas.")
    }

    private fun youtube(q: String): Respuesta {
        val i = Intent(Intent.ACTION_SEARCH).setPackage("com.google.android.youtube").putExtra("query", q)
        if (!lanzar(i)) lanzar(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(q))))
        return Respuesta("Buscando «$q» en YouTube")
    }

    private fun ayuda() = Respuesta(
        "Puedo abrir apps, llamar, dejarte mensajes listos, poner alarmas, manejar la linterna, el volumen y el brillo, y buscar o borrar archivos. Mira los ejemplos.",
        listOf(
            "Abre WhatsApp", "Llama a mamá", "Mándale un mensaje a Pedro que ya voy",
            "Pon una alarma a las 6 y media", "Temporizador de 10 minutos", "Prende la linterna",
            "Sube el volumen", "Baja el brillo", "Abre el wifi", "Busca mis fotos",
            "Busca el documento factura", "Borra la foto captura", "¿Cuánta batería tengo?",
            "¿Qué hora es?", "Cómo llego al centro", "Pon música de DCM en YouTube",
        ).map { Resultado("«$it»", "", {}) },
    )
}
