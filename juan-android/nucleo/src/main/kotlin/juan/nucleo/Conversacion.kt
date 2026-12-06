package juan.nucleo

import kotlin.random.Random

/**
 * Charla básica sin internet y sin IA: saludos, cortesía y preguntas sobre Juan.
 * Si nada encaja devuelve null (y la app prueba con la IA local, si está descargada).
 */
object Conversacion {

    private class Tema(val patron: Regex, val respuestas: List<String>)

    private fun t(patron: String, vararg r: String) = Tema(Regex(patron), r.toList())

    private val temas = listOf(
        t("^(hola|holi|holis|hey|ey|oye|buenas|que mas|que hubo|quiubo|epa|saludos|alo|aloha)( juan)?( que tal| como estas| como vas| que mas)?$",
            "¡Hola! ¿En qué te ayudo?", "¡Hola, aquí estoy! ¿Qué necesitas?", "¡Qué más! Dime qué hacemos."),
        t("^(buenos dias|buen dia)( juan)?",
            "¡Buenos días! ¿Qué hacemos hoy?", "¡Buen día! Aquí estoy para lo que necesites."),
        t("^(buenas tardes)( juan)?", "¡Buenas tardes! ¿En qué te ayudo?"),
        t("^(buenas noches)( juan)?", "¡Buenas noches! ¿Necesitas algo antes de descansar?"),
        t("\\b(como estas|como te va|como vas|que tal estas|como andas|todo bien)\\b",
            "¡Muy bien, gracias! Listo para ayudarte. ¿Y tú cómo estás?", "Todo bien por aquí. ¿Qué necesitas?"),
        t("^(bien|muy bien|todo bien|excelente|super|chevere|bacano)( y tu| gracias)?$",
            "¡Me alegra! ¿En qué te ayudo?", "¡Qué bueno! Dime si necesitas algo."),
        t("\\b(gracias|muchas gracias|te lo agradezco|mil gracias)\\b",
            "¡Con gusto!", "Para eso estoy.", "¡A la orden!"),
        t("^(adios|chao|chau|hasta luego|nos vemos|hasta manana|me voy)\\b",
            "¡Hasta luego! Aquí estaré cuando me necesites.", "¡Chao! Llámame cuando quieras."),
        t("\\b(quien eres|que eres|como te llamas|cual es tu nombre|tu nombre)\\b",
            "Soy Juan, tu asistente de voz. Manejo el celular por ti: abro apps, llamo, dejo mensajes listos, pongo alarmas y busco archivos."),
        t("\\b(quien te (creo|hizo|programo)|de donde saliste)\\b",
            "Me crearon para ti, como hermano de Jarvis, el asistente de tu computador."),
        t("\\b(cuantos anos tienes|tu edad|cuando naciste)\\b",
            "Nací hace muy poquito, en diciembre de 2026. Todavía estoy aprendiendo."),
        t("\\b(te quiero|te amo|eres el mejor|eres genial|me caes bien|eres lo maximo)\\b",
            "¡Gracias! Yo también te aprecio mucho.", "¡Qué lindo! Me alegra ayudarte."),
        t("\\b(eres (un )?(tonto|bruto|inutil|malo)|no sirves|no entiendes nada)\\b",
            "Perdón, todavía estoy aprendiendo. Dime la orden de otra forma y lo intento de nuevo."),
        t("\\b(cuentame un chiste|dime un chiste|un chiste|hazme reir)\\b",
            "¿Qué le dice un celular a otro? ¡Te veo muy conectado!",
            "¿Por qué el libro de matemáticas está triste? Porque tiene muchos problemas.",
            "¿Cuál es el café más peligroso del mundo? El ex-preso.",
            "¿Qué hace una abeja en el gimnasio? ¡Zum-ba!"),
        t("\\b(estoy (aburrido|aburrida)|me aburro|que hago)\\b",
            "Puedo ponerte música en YouTube, contarte un chiste o abrirte un juego. ¿Qué prefieres?"),
        t("\\b(estoy (triste|mal|cansado|cansada)|me siento (mal|triste))\\b",
            "Siento que estés así. Si quieres, te pongo música o llamo a alguien de confianza. Aquí estoy."),
        t("\\b(clima|tiempo hace|va a llover|temperatura)\\b",
            "Para saber el clima necesito internet y yo funciono sin él. Puedo abrirte la app del tiempo: di «abre el tiempo»."),
        t("\\b(me escuchas|estas ahi|sigues ahi|funcionas|me oyes)\\b",
            "¡Sí, te escucho! ¿Qué necesitas?"),
        t("^(ok|okey|vale|listo|perfecto|entendido|de acuerdo|bueno)$",
            "¡Perfecto!", "Listo."),
        t("\\b(que sabes hacer|que puedes hacer|para que sirves|en que me ayudas)\\b",
            "Abro apps, llamo, dejo mensajes listos, pongo alarmas, manejo linterna, volumen y brillo, y busco archivos. Di «ayuda» para ver ejemplos."),
    )

    /** Respuesta de charla o null si no es charla conocida. */
    fun responder(texto: String, azar: Random = Random.Default): String? {
        val n = Texto.normalizar(texto).replace(Regex("\\b(juan|jarvis)\\b"), " ").replace(Regex("\\s+"), " ").trim()
        val conNombre = Texto.normalizar(texto)
        for (tema in temas) {
            if (tema.patron.containsMatchIn(n) || tema.patron.containsMatchIn(conNombre)) {
                return tema.respuestas[azar.nextInt(tema.respuestas.size)]
            }
        }
        return null
    }

    /** Respuesta cuando de verdad no se entendió nada. */
    fun noEntendi(texto: String, hayIa: Boolean): String =
        if (hayIa) "No te entendí bien. ¿Me lo dices de otra forma?"
        else "Todavía no sé responder a «$texto». Para conversar de todo, activa el cerebro de conversación en ⚙️ Ajustes."
}
