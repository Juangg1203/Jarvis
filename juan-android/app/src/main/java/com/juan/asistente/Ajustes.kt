package com.juan.asistente

import android.content.Context

/** Preferencias guardadas en el teléfono. */
class Ajustes(context: Context) {
    private val p = context.getSharedPreferences("juan", Context.MODE_PRIVATE)

    /** Frase para despertar a Juan. */
    var palabra: String
        get() = p.getString("palabra", "oye juan") ?: "oye juan"
        set(v) = p.edit().putString("palabra", v.trim().ifEmpty { "oye juan" }).apply()

    /** Escuchar «Oye Juan» aunque la app esté cerrada (notificación fija). */
    var escuchaFondo: Boolean
        get() = p.getBoolean("fondo", false)
        set(v) = p.edit().putBoolean("fondo", v).apply()

    /** Hablar en voz alta las respuestas. */
    var hablar: Boolean
        get() = p.getBoolean("hablar", true)
        set(v) = p.edit().putBoolean("hablar", v).apply()

    /** Velocidad de la voz (0.5 – 2.0). */
    var velocidad: Float
        get() = p.getFloat("velocidad", 1.0f)
        set(v) = p.edit().putFloat("velocidad", v).apply()
}
