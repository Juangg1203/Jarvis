package juan.nucleo

/** Lo que Juan entendió que tiene que hacer. */
sealed class Orden {
    data class AbrirApp(val nombre: String) : Orden()
    data class Llamar(val destino: String) : Orden()
    data class Mensaje(val app: App, val destino: String, val texto: String) : Orden()
    data class Alarma(val hora: Int, val minuto: Int) : Orden()
    data class Temporizador(val segundos: Int) : Orden()
    data class Linterna(val encender: Boolean) : Orden()
    data class Volumen(val accion: Nivel) : Orden()
    data class Brillo(val accion: Nivel) : Orden()
    data class Ajuste(val tipo: TipoAjuste, val encender: Boolean?) : Orden()
    data class BuscarArchivo(val consulta: String, val tipo: TipoArchivo) : Orden()
    data class BorrarArchivo(val consulta: String, val tipo: TipoArchivo) : Orden()
    data class AbrirResultado(val numero: Int) : Orden()   // -1 = último
    data class BorrarResultado(val numero: Int) : Orden()
    data class Navegar(val destino: String) : Orden()
    data class YouTube(val consulta: String) : Orden()
    object Camara : Orden()
    object Hora : Orden()
    object Fecha : Orden()
    object Bateria : Orden()
    object Ayuda : Orden()
    object Si : Orden()
    object No : Orden()
    data class Desconocido(val texto: String) : Orden()

    enum class App { WHATSAPP, SMS }
    enum class Nivel { SUBIR, BAJAR, MAXIMO, MINIMO, SILENCIO, VIBRAR, NORMAL }
    enum class TipoAjuste { WIFI, BLUETOOTH, DATOS, UBICACION, SONIDO, PANTALLA, BATERIA, GENERAL, AVION }
    enum class TipoArchivo { TODO, FOTO, VIDEO, MUSICA, DOCUMENTO }
}

object Interprete {

    private val aliasWhatsapp = listOf(
        "whats app", "what s app", "guasap", "guasa", "wasap", "wasa", "watsap", "wassap",
        "guatsap", "wats", "whatsap", "wasapp", "guasapp",
    )
    private val cortesia = Regex(
        "^(oye |hey |ey |juan |jarvis |por favor |porfa |porfavor |bueno |mira |este |eh |a ver |ya |y |entonces |" +
            "puedes |podrias |me puedes |me podrias |puedes por favor |quiero que |necesito que |quisiera que |" +
            "ayudame a |hazme el favor de |me haces el favor de |me haces el favor y |seria posible |" +
            "quiero |quisiera |me gustaria |necesito |vamos a |voy a |tienes que |debes |dale |rapido )+"
    )
    private val cortesiaFinal = Regex("( por favor| porfa| porfavor| gracias| ya| ahora)+$")

    /** Prepara la frase: minúsculas, sin tildes, números en cifras, sin «por favor». */
    fun preparar(texto: String): String {
        var n = " " + Texto.normalizar(texto) + " "
        for (a in aliasWhatsapp) n = n.replace(" $a ", " whatsapp ")
        n = Numeros.aCifras(n.trim())
        n = n.replace(cortesia, "").replace(cortesiaFinal, "").trim()
        return n
    }

    /**
     * Si la frase contiene la palabra para despertar («oye juan»), devuelve lo que viene después
     * (puede ser ""). Si no la contiene, devuelve null.
     */
    fun quitarDespertador(texto: String, palabra: String): String? {
        val n = Texto.normalizar(texto)
        val p = Texto.normalizar(palabra)
        if (p.isEmpty()) return null
        val variantes = mutableListOf(p)
        val partes = p.split(" ")
        if (partes.size >= 2 && partes[0] in setOf("oye", "hey", "ey", "hola", "oiga")) {
            val nombre = partes.drop(1).joinToString(" ")
            listOf("oye", "hey", "ey", "oi", "olle", "hola", "oiga", "o").forEach { variantes += "$it $nombre" }
        }
        for (v in variantes) {
            val idx = " $n ".indexOf(" $v ")
            if (idx >= 0) return " $n ".substring(idx + v.length + 2).trim()
        }
        return null
    }

    fun interpretar(texto: String): Orden {
        val n = preparar(texto)
        if (n.isEmpty()) return Orden.Desconocido(texto)
        val palabras = n.split(" ")

        // --- Confirmaciones ---
        if (palabras.size <= 4 && Regex("^(si|sip|dale|claro|confirmo|hazlo|correcto|de una|ok|okey|listo|afirmativo|exacto|eso|adelante)( .*)?$").matches(n))
            return Orden.Si
        if (palabras.size <= 4 && Regex("^(no|nop|cancela|cancelar|cancelalo|olvidalo|olvida|detente|para|nada|mejor no)( .*)?$").matches(n))
            return Orden.No

        if (Regex("^(ayuda|que puedes hacer|que sabes hacer|que haces|comandos|que te puedo pedir)").containsMatchIn(n)) return Orden.Ayuda
        if (Regex("\\b(que hora|la hora|dime la hora|hora es)\\b").containsMatchIn(n)) return Orden.Hora
        if (Regex("\\b(que dia|que fecha|la fecha|fecha de hoy|dia es hoy)\\b").containsMatchIn(n)) return Orden.Fecha
        if (Regex("\\b(bateria|pila|carga tengo|cuanta carga)\\b").containsMatchIn(n) && !n.contains("ajuste")) return Orden.Bateria

        val apagar = Regex("\\b(apaga|apagar|apagame|desactiva|desactivar|quita|quitar)\\b").containsMatchIn(n)
        val encender = Regex("\\b(enciende|encender|prende|prender|activa|activar|pon|ponme|prendeme|enciendeme)\\b").containsMatchIn(n)

        if (Regex("\\b(linterna|flash|lampara)\\b").containsMatchIn(n)) return Orden.Linterna(!apagar)

        // --- Volumen ---
        if (Regex("\\b(modo silencio|silencia|silencio|mutea|sin sonido)\\b").containsMatchIn(n) && !n.contains("quita"))
            return Orden.Volumen(Orden.Nivel.SILENCIO)
        if (Regex("\\b(vibrar|vibracion|modo vibrar)\\b").containsMatchIn(n)) return Orden.Volumen(Orden.Nivel.VIBRAR)
        if (Regex("\\b(volumen|sonido)\\b").containsMatchIn(n) && !n.contains("ajuste") && !n.contains("configuracion")) {
            return Orden.Volumen(nivel(n) ?: if (apagar) Orden.Nivel.SILENCIO else Orden.Nivel.NORMAL)
        }
        if (Regex("\\b(brillo)\\b").containsMatchIn(n)) return Orden.Brillo(nivel(n) ?: Orden.Nivel.SUBIR)

        // --- Alarmas y temporizador ---
        if (Regex("\\b(temporizador|cronometro|cuenta regresiva|avisame en|timer)\\b").containsMatchIn(n) ||
            (Regex("\\b(alarma|despiertame)\\b").containsMatchIn(n) && Regex("\\ben (\\d+|un|una|media|medio)\\b").containsMatchIn(n))
        ) {
            val s = duracion(n)
            if (s != null && s > 0) return Orden.Temporizador(s)
        }
        if (Regex("\\b(alarma|despiertame|despertador)\\b").containsMatchIn(n)) {
            val h = hora(n)
            if (h != null) return Orden.Alarma(h.first, h.second)
            return Orden.Desconocido(texto)
        }

        // --- Ajustes del teléfono ---
        ajuste(n)?.let { return Orden.Ajuste(it, if (apagar) false else if (encender) true else null) }

        // --- Llamadas ---
        Regex("^(llama|llamar|llamame|llamale|llamarle|marca|marcale|marcar|marcarle|haz una llamada|hazme una llamada|hacer una llamada|" +
            "hablar por telefono con|hablar con|comunicame con|comunicarme con|contactar a|timbrale|timbrar)( a| al| a la)? (.+)$")
            .find(n)?.let { m -> return Orden.Llamar(limpiarDestino(m.groupValues[3])) }

        // --- Mensajes ---
        mensaje(n)?.let { return it }

        // --- Resultados de una búsqueda anterior ---
        Regex("^(abre|abrir|abreme|muestrame|ensename|reproduce|pon) (el |la )?(${ordinales}|numero \\d+|\\d+)$").find(n)?.let {
            return Orden.AbrirResultado(ordinal(it.groupValues[3]))
        }
        Regex("^(borra|borrar|borrame|elimina|eliminar|eliminame) (el |la )?(${ordinales}|numero \\d+|\\d+)$").find(n)?.let {
            return Orden.BorrarResultado(ordinal(it.groupValues[3]))
        }

        // --- Archivos ---
        val tipoArchivo = tipoArchivo(n)
        Regex("^(borra|borrar|borrame|elimina|eliminar|eliminame|suprime) (el |la |los |las |mi |mis )?(?:(archivos|archivo|documentos|documento|fotos|foto|imagenes|imagen|videos|video|canciones|cancion|audios|audio|pdfs|pdf)\\b)? ?(que se llama |llamado |llamada |de )?(.+)$")
            .find(n)?.let { m ->
                val q = m.groupValues[5].trim()
                if (q.isNotEmpty()) return Orden.BorrarArchivo(q, tipoArchivo)
            }
        Regex("^(busca|buscar|buscame|encuentra|encuentrame|encontrar|muestrame|mostrar|ensename|ver|mirar|donde esta|donde estan|abre|abreme|abrir) (el |la |los |las |mi |mis |un |una )?(ultimas |ultimos )?(archivos|archivo|documentos|documento|fotos|foto|imagenes|imagen|videos|video|canciones|cancion|musica|audios|audio|pdfs|pdf)\\b( que se llama| llamado| llamada| de| del| sobre| con)? ?(.*)$")
            .find(n)?.let { m ->
                val q = m.groupValues[6].trim().removePrefix("el ").removePrefix("la ")
                return Orden.BuscarArchivo(if (q in setOf("hoy", "recientes", "nuevas", "nuevos")) "" else q, tipoArchivo)
            }

        // --- Cámara, mapas, YouTube ---
        if (Regex("\\b(toma|tomame|tomar|saca|sacame|hazme) (una )?(foto|selfie|fotografia)\\b").containsMatchIn(n)) return Orden.Camara
        Regex("^(como llego a|como llego al|llevame a|llevame al|navega a|navegar a|ruta a|ruta al|ruta para|donde queda|donde esta) (.+)$").find(n)?.let {
            return Orden.Navegar(it.groupValues[2])
        }
        Regex("^(pon|ponme|reproduce|busca|buscame) (.+) en (el )?youtube$").find(n)?.let { return Orden.YouTube(it.groupValues[2]) }
        Regex("^(busca|buscame) en (el )?youtube (.+)$").find(n)?.let { return Orden.YouTube(it.groupValues[3]) }

        // --- Abrir apps ---
        Regex("^(abre|abrir|abreme|abrirme|inicia|iniciar|ejecuta|ejecutar|lanza|entra a|entra en|entrar a|entrar en|ve a|ir a|" +
            "muestrame|mostrar|pon|ponme|poner|ver|usar|utilizar|prende|enciende|activa|arranca|carga) (la app de |la aplicacion de |la app |la aplicacion |el app |el |la |los |las |mi |mis )?(.+)$")
            .find(n)?.let { return Orden.AbrirApp(it.groupValues[3].trim()) }

        return Orden.Desconocido(texto)
    }

    // ------------------------------------------------------------------

    private const val ordinales = "primero|primera|segundo|segunda|tercero|tercera|tercer|cuarto|cuarta|quinto|quinta|sexto|sexta|septimo|septima|octavo|octava|noveno|novena|decimo|decima|ultimo|ultima"

    private fun ordinal(s: String): Int {
        val mapa = mapOf(
            "primer" to 1, "segund" to 2, "tercer" to 3, "cuart" to 4, "quint" to 5, "sext" to 6,
            "septim" to 7, "octav" to 8, "noven" to 9, "decim" to 10, "ultim" to -1,
        )
        mapa.entries.firstOrNull { s.startsWith(it.key) }?.let { return it.value }
        return Regex("\\d+").find(s)?.value?.toInt() ?: 1
    }

    private fun nivel(n: String): Orden.Nivel? = when {
        Regex("\\b(maximo|al maximo|a tope|todo)\\b").containsMatchIn(n) -> Orden.Nivel.MAXIMO
        Regex("\\b(minimo|al minimo)\\b").containsMatchIn(n) -> Orden.Nivel.MINIMO
        Regex("\\b(sube|subir|subele|aumenta|aumentar|mas)\\b").containsMatchIn(n) -> Orden.Nivel.SUBIR
        Regex("\\b(baja|bajar|bajale|disminuye|reduce|menos)\\b").containsMatchIn(n) -> Orden.Nivel.BAJAR
        Regex("\\b(quita el silencio|activa el sonido|normal)\\b").containsMatchIn(n) -> Orden.Nivel.NORMAL
        else -> null
    }

    private fun ajuste(n: String): Orden.TipoAjuste? = when {
        Regex("\\b(wifi|wi fi|wi-fi|internet inalambrico)\\b").containsMatchIn(n) -> Orden.TipoAjuste.WIFI
        Regex("\\b(bluetooth|blutu|blutooth|bluetu)\\b").containsMatchIn(n) -> Orden.TipoAjuste.BLUETOOTH
        Regex("\\b(modo avion|avion)\\b").containsMatchIn(n) -> Orden.TipoAjuste.AVION
        Regex("\\b(datos moviles|datos|internet)\\b").containsMatchIn(n) && !n.startsWith("busca") -> Orden.TipoAjuste.DATOS
        Regex("\\b(ubicacion|gps|localizacion)\\b").containsMatchIn(n) -> Orden.TipoAjuste.UBICACION
        Regex("\\b(ajustes|configuracion)\\b").containsMatchIn(n) -> when {
            n.contains("sonido") -> Orden.TipoAjuste.SONIDO
            n.contains("pantalla") -> Orden.TipoAjuste.PANTALLA
            n.contains("bateria") -> Orden.TipoAjuste.BATERIA
            else -> Orden.TipoAjuste.GENERAL
        }
        else -> null
    }

    private fun tipoArchivo(n: String): Orden.TipoArchivo = when {
        Regex("\\b(foto|fotos|imagen|imagenes|selfie|selfies)\\b").containsMatchIn(n) -> Orden.TipoArchivo.FOTO
        Regex("\\b(video|videos)\\b").containsMatchIn(n) -> Orden.TipoArchivo.VIDEO
        Regex("\\b(cancion|canciones|musica|audio|audios|nota de voz|notas de voz)\\b").containsMatchIn(n) -> Orden.TipoArchivo.MUSICA
        Regex("\\b(documento|documentos|pdf|pdfs|word|excel)\\b").containsMatchIn(n) -> Orden.TipoArchivo.DOCUMENTO
        else -> Orden.TipoArchivo.TODO
    }

    private fun limpiarDestino(s: String): String =
        s.trim().removePrefix("a ").removePrefix("al ").removePrefix("mi ").removePrefix("numero ").trim()

    private val verbosMensaje = "manda|mandale|mandar|mandarle|envia|enviale|enviar|enviarle|escribe|escribele|escribir|escribirle|dile|decirle|deja|dejale"
    private val separadores = listOf(
        " diciendole que ", " diciendole ", " diciendo que ", " diciendo ", " dile que ", " que diga ",
        " con el texto ", " con el mensaje ", " que ",
    )

    private fun mensaje(n: String): Orden? {
        val m = Regex("^(($verbosMensaje) )?(un |una )?(mensaje de texto|mensaje|whatsapp|sms|texto|wasap|nota)?( por whatsapp| por mensaje| por sms| de whatsapp)? ?(a |al |a la |para )(.+)$").find(n)
            ?: return null
        val tieneVerbo = m.groupValues[2].isNotEmpty()
        val tieneTipo = m.groupValues[4].isNotEmpty()
        if (!tieneVerbo && !tieneTipo) return null
        val app = if (n.contains("whatsapp")) Orden.App.WHATSAPP
        else if (Regex("\\b(sms|mensaje de texto|texto)\\b").containsMatchIn(n)) Orden.App.SMS
        else Orden.App.WHATSAPP
        var resto = m.groupValues[7]
        resto = resto.replace(Regex(" (por|de|en) (whatsapp|sms|mensaje de texto|mensaje)"), "")
        var destino = resto
        var texto = ""
        for (sep in separadores) {
            val i = resto.indexOf(sep)
            if (i > 0) {
                destino = resto.substring(0, i)
                texto = resto.substring(i + sep.length)
                break
            }
        }
        return Orden.Mensaje(app, limpiarDestino(destino), texto.trim())
    }

    /** «a las 7 y media de la tarde» -> (19, 30). */
    fun hora(n: String): Pair<Int, Int>? {
        val t = n.replace(Regex("\\ba la una\\b"), "a las 1").replace(Regex("\\bla una\\b"), "las 1")
        val m = Regex("\\b(a las|para las|las|a la)? ?(\\d{1,2})(?:[: ](\\d{2}))?( y media| y cuarto| menos cuarto| y (\\d{1,2})| menos (\\d{1,2}))?( de la manana| de la tarde| de la noche| de la madrugada| am| pm| a m| p m| en punto)?\\b")
            .findAll(t).firstOrNull { it.groupValues[1].isNotEmpty() || it.groupValues[3].isNotEmpty() } ?: return null
        var h = m.groupValues[2].toInt()
        var min = m.groupValues[3].toIntOrNull() ?: 0
        val extra = m.groupValues[4]
        when {
            extra == " y media" -> min = 30
            extra == " y cuarto" -> min = 15
            extra == " menos cuarto" -> { h -= 1; min = 45 }
            extra.startsWith(" y ") -> min = m.groupValues[5].toInt()
            extra.startsWith(" menos ") -> { h -= 1; min = 60 - m.groupValues[6].toInt() }
        }
        val parte = m.groupValues[7]
        val pm = parte.contains("tarde") || parte.contains("noche") || parte == " pm" || parte == " p m"
        val am = parte.contains("manana") || parte.contains("madrugada") || parte == " am" || parte == " a m"
        if (pm && h in 1..11) h += 12
        if (am && h == 12) h = 0
        if (h < 0) h += 24
        if (h > 23 || min > 59) return null
        return h to min
    }

    /** «5 minutos», «una hora y media», «30 segundos» -> segundos. */
    fun duracion(n: String): Int? {
        var total = 0
        var algo = false
        Regex("\\b(\\d+|un|una|medio|media) (hora|horas|minuto|minutos|segundo|segundos)\\b").findAll(n).forEach { m ->
            val cantidad = when (m.groupValues[1]) {
                "un", "una" -> 1.0
                "medio", "media" -> 0.5
                else -> m.groupValues[1].toDouble()
            }
            val factor = when {
                m.groupValues[2].startsWith("hora") -> 3600
                m.groupValues[2].startsWith("minuto") -> 60
                else -> 1
            }
            total += (cantidad * factor).toInt()
            algo = true
        }
        if (Regex("\\b(hora|horas) y media\\b").containsMatchIn(n)) total += 1800
        if (Regex("\\b(minuto|minutos) y medio\\b").containsMatchIn(n)) total += 30
        return if (algo) total else null
    }
}
