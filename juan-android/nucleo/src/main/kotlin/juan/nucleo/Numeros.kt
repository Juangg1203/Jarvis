package juan.nucleo

/** Convierte números dichos con palabras («siete y media», «tres cero cero») a cifras. */
object Numeros {

    private val basicos = mapOf(
        "cero" to 0, "un" to 1, "uno" to 1, "una" to 1, "dos" to 2, "tres" to 3, "cuatro" to 4,
        "cinco" to 5, "seis" to 6, "siete" to 7, "ocho" to 8, "nueve" to 9, "diez" to 10,
        "once" to 11, "doce" to 12, "trece" to 13, "catorce" to 14, "quince" to 15,
        "dieciseis" to 16, "diecisiete" to 17, "dieciocho" to 18, "diecinueve" to 19,
        "veinte" to 20, "veintiun" to 21, "veintiuno" to 21, "veintiuna" to 21, "veintidos" to 22,
        "veintitres" to 23, "veinticuatro" to 24, "veinticinco" to 25, "veintiseis" to 26,
        "veintisiete" to 27, "veintiocho" to 28, "veintinueve" to 29,
    )
    private val decenas = mapOf(
        "treinta" to 30, "cuarenta" to 40, "cincuenta" to 50, "sesenta" to 60,
        "setenta" to 70, "ochenta" to 80, "noventa" to 90,
    )
    private val centenas = mapOf(
        "cien" to 100, "ciento" to 100, "doscientos" to 200, "trescientos" to 300,
        "cuatrocientos" to 400, "quinientos" to 500, "seiscientos" to 600,
        "setecientos" to 700, "ochocientos" to 800, "novecientos" to 900,
    )

    fun esPalabraNumero(t: String) =
        t in basicos || t in decenas || t in centenas || t == "mil" || t.all { it.isDigit() } && t.isNotEmpty()

    /**
     * Lee un número que empieza en tokens[i]. Devuelve (valor, cuántos tokens usó) o null.
     * Ejemplos: «treinta y dos» -> 32, «ciento cinco» -> 105, «dos mil» -> 2000, «15» -> 15.
     */
    fun leer(tokens: List<String>, i: Int, permitirUn: Boolean = true): Pair<Int, Int>? {
        if (i >= tokens.size) return null
        val t = tokens[i]
        if (t.isNotEmpty() && t.all { it.isDigit() } && t.length <= 9) return t.toInt() to 1
        if (!permitirUn && (t == "un" || t == "una" || t == "uno")) return null
        var j = i
        var total = 0
        var algo = false

        fun menorQueCien(): Int? {
            val w = tokens.getOrNull(j) ?: return null
            decenas[w]?.let { d ->
                j++
                if (tokens.getOrNull(j) == "y") {
                    val u = tokens.getOrNull(j + 1)?.let { basicos[it] }
                    if (u != null && u in 1..9) { j += 2; return d + u }
                }
                return d
            }
            basicos[w]?.let { j++; return it }
            return null
        }

        val c = centenas[tokens[j]]
        if (c != null) {
            j++; total += c; algo = true
            menorQueCien()?.let { total += it }
        } else {
            menorQueCien()?.let { total += it; algo = true }
        }
        if (tokens.getOrNull(j) == "mil") {
            j++
            total = (if (algo) total else 1) * 1000
            algo = true
            val resto = leer(tokens, j)
            if (resto != null && resto.first < 1000) { total += resto.first; j += resto.second }
        }
        return if (algo) total to (j - i) else null
    }

    /** Para teléfonos: «tres cero cero uno dos» -> «30012». Ignora palabras que no son números. */
    fun digitos(texto: String): String {
        val tokens = Texto.normalizar(texto).split(" ").filter { it.isNotEmpty() }
        val sb = StringBuilder()
        var i = 0
        while (i < tokens.size) {
            val t = tokens[i]
            if (t.startsWith("+") && t.drop(1).all { it.isDigit() }) { sb.append(t); i++; continue }
            val r = leer(tokens, i)
            if (r != null) { sb.append(r.first); i += r.second } else i++
        }
        return sb.toString()
    }

    /**
     * Cambia números en palabras por cifras dentro de una frase, sin tocar «un/una»
     * (para no convertir «una alarma» en «1 alarma»).
     */
    fun aCifras(texto: String): String {
        val tokens = texto.split(" ").filter { it.isNotEmpty() }
        val salida = mutableListOf<String>()
        var i = 0
        while (i < tokens.size) {
            val r = leer(tokens, i, permitirUn = false)
            if (r != null) { salida += r.first.toString(); i += r.second } else { salida += tokens[i]; i++ }
        }
        return salida.joinToString(" ")
    }
}
