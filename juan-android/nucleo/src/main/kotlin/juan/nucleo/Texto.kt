package juan.nucleo

import java.text.Normalizer

/** Utilidades de texto: quitar tildes, comparar palabras parecidas. */
object Texto {

    private val marcas = Regex("\\p{Mn}+")
    private val noPermitidos = Regex("[^a-z0-9ñ:+ ]")
    private val espacios = Regex("\\s+")

    /** «¡Ábreme WhatsApp!» -> «abreme whatsapp». Mantiene la ñ. */
    fun normalizar(texto: String): String {
        val minus = texto.lowercase().replace('ñ', '\u0001')
        val sinTildes = Normalizer.normalize(minus, Normalizer.Form.NFD).replace(marcas, "")
        return sinTildes.replace('\u0001', 'ñ')
            .replace(noPermitidos, " ")
            .replace(espacios, " ")
            .trim()
    }

    /** Distancia de edición clásica. */
    fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var previo = IntArray(b.length + 1) { it }
        var actual = IntArray(b.length + 1)
        for (i in 1..a.length) {
            actual[0] = i
            for (j in 1..b.length) {
                val costo = if (a[i - 1] == b[j - 1]) 0 else 1
                actual[j] = minOf(actual[j - 1] + 1, previo[j] + 1, previo[j - 1] + costo)
            }
            val t = previo; previo = actual; actual = t
        }
        return previo[b.length]
    }

    /** 1.0 = iguales, 0.0 = nada que ver. */
    fun similitud(a: String, b: String): Double {
        val x = normalizar(a).replace(" ", "")
        val y = normalizar(b).replace(" ", "")
        if (x.isEmpty() || y.isEmpty()) return 0.0
        val largo = maxOf(x.length, y.length)
        return 1.0 - levenshtein(x, y).toDouble() / largo
    }

    /**
     * Busca en [opciones] la que mejor encaja con lo que se dijo.
     * Prioriza: igual > empieza igual > contiene > parecido.
     */
    fun <T> mejorCoincidencia(
        dicho: String,
        opciones: List<T>,
        minimo: Double = 0.6,
        nombre: (T) -> String,
    ): T? {
        val d = normalizar(dicho)
        if (d.isEmpty()) return null
        var mejor: T? = null
        var mejorPuntos = 0.0
        for (o in opciones) {
            val n = normalizar(nombre(o))
            if (n.isEmpty()) continue
            val puntos = when {
                n == d -> 3.0
                n.replace(" ", "") == d.replace(" ", "") -> 2.9
                n.startsWith(d) && d.length >= 3 -> 2.0 + d.length.toDouble() / n.length
                n.split(" ").any { it == d } -> 1.9
                d.length >= 4 && n.contains(d) -> 1.5
                else -> {
                    // Compara también contra cada palabra del nombre («mama» vs «mama casa»).
                    val s = maxOf(similitud(d, n), n.split(" ").maxOf { similitud(d, it) } - 0.05)
                    if (s >= minimo) s else 0.0
                }
            }
            if (puntos > mejorPuntos) {
                mejorPuntos = puntos
                mejor = o
            }
        }
        return mejor
    }
}
