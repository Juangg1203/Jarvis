package com.juan.asistente

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Orbe holográfico de Juan (estilo Jarvis: violeta con núcleo dorado/naranja).
 * Ligero: sin sombras caras, ~30 fotogramas por segundo.
 */
class OrbeView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : View(context, attrs) {

    var estado: Juan.Estado = Juan.Estado.CARGANDO
        set(v) { field = v; invalidate() }

    private val halo = Paint(Paint.ANTI_ALIAS_FLAG)
    private val nucleo = Paint(Paint.ANTI_ALIAS_FLAG)
    private val brillo = Paint(Paint.ANTI_ALIAS_FLAG)
    private val anillo = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val anilloPunteado = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val particula = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    private var cx = 0f
    private var cy = 0f
    private var r = 0f
    private var ultimoCuadro = 0L
    private val inicio = SystemClock.uptimeMillis()

    private val dorado = Color.parseColor("#F5B342")
    private val naranja = Color.parseColor("#FF8A3D")
    private val violeta = Color.parseColor("#8B5CF6")
    private val violetaOscuro = Color.parseColor("#3B1A78")
    private val violetaClaro = Color.parseColor("#C4B5FD")

    private val semillas = FloatArray(36) { (it * 137.508f) % 360f }

    init {
        isClickable = true
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        cx = w / 2f
        cy = h / 2f
        r = min(w, h) * 0.26f
        halo.shader = RadialGradient(
            cx, cy, r * 2.0f,
            intArrayOf(Color.argb(150, 139, 92, 246), Color.argb(60, 109, 40, 217), Color.TRANSPARENT),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
        )
        nucleo.shader = RadialGradient(
            cx - r * 0.18f, cy - r * 0.22f, r * 1.15f,
            intArrayOf(Color.parseColor("#FFF1C9"), dorado, naranja, violeta, violetaOscuro),
            floatArrayOf(0f, 0.18f, 0.42f, 0.78f, 1f), Shader.TileMode.CLAMP,
        )
        brillo.shader = RadialGradient(
            cx - r * 0.35f, cy - r * 0.4f, r * 0.45f,
            intArrayOf(Color.argb(170, 255, 255, 255), Color.TRANSPARENT), null, Shader.TileMode.CLAMP,
        )
        anilloPunteado.pathEffect = DashPathEffect(floatArrayOf(r * 0.05f, r * 0.09f), 0f)
    }

    override fun onDraw(canvas: Canvas) {
        val t = (SystemClock.uptimeMillis() - inicio) / 1000f
        val (velocidad, energia) = when (estado) {
            Juan.Estado.ESCUCHANDO -> 2.2f to 1.0f
            Juan.Estado.HABLANDO -> 2.8f to 1.25f
            Juan.Estado.PENSANDO -> 4.0f to 0.8f
            Juan.Estado.ESPERANDO -> 0.9f to 0.45f
            Juan.Estado.ERROR -> 0.4f to 0.2f
            else -> 0.6f to 0.3f
        }
        val pulso = 1f + 0.035f * energia * sin(t * 3.2f * velocidad) +
            (if (estado == Juan.Estado.HABLANDO) 0.04f * sin(t * 17f) * sin(t * 5.3f) else 0f)

        // Halo
        canvas.save()
        canvas.scale(1f + 0.08f * energia * sin(t * 1.7f), 1f + 0.08f * energia * sin(t * 1.7f), cx, cy)
        canvas.drawCircle(cx, cy, r * 2.0f, halo)
        canvas.restore()

        // Anillos que giran
        val anchos = floatArrayOf(r * 0.025f, r * 0.018f, r * 0.012f)
        val radios = floatArrayOf(1.32f, 1.52f, 1.72f)
        val giros = floatArrayOf(40f, -26f, 15f)
        for (i in 0..2) {
            val rr = r * radios[i] * (1f + 0.02f * sin(t * 2f + i))
            rect.set(cx - rr, cy - rr, cx + rr, cy + rr)
            val ang = t * giros[i] * velocidad
            anillo.strokeWidth = anchos[i]
            anillo.color = if (i == 0) dorado else violetaClaro
            anillo.alpha = (110 + 120 * energia).toInt().coerceAtMost(255) - i * 40
            canvas.drawArc(rect, ang, 70f + 40f * energia, false, anillo)
            canvas.drawArc(rect, ang + 180f, 50f + 30f * energia, false, anillo)
        }
        anilloPunteado.strokeWidth = r * 0.01f
        anilloPunteado.color = violeta
        anilloPunteado.alpha = 120
        canvas.save()
        canvas.rotate(-t * 8f * velocidad, cx, cy)
        canvas.drawCircle(cx, cy, r * 1.95f, anilloPunteado)
        canvas.restore()

        // Núcleo
        canvas.save()
        canvas.scale(pulso, pulso, cx, cy)
        canvas.drawCircle(cx, cy, r, nucleo)
        canvas.drawCircle(cx, cy, r, brillo)
        canvas.restore()

        // Partículas de sonido
        val n = if (estado == Juan.Estado.HABLANDO || estado == Juan.Estado.ESCUCHANDO) 36 else 18
        for (i in 0 until n) {
            val a = Math.toRadians((semillas[i] + t * (12f + i % 5 * 6f) * velocidad).toDouble())
            val onda = 1.15f + 0.35f * energia * (0.5f + 0.5f * sin(t * (2f + i % 7) + i))
            val d = r * onda
            val x = cx + cos(a).toFloat() * d
            val y = cy + sin(a).toFloat() * d
            particula.color = if (i % 3 == 0) dorado else if (i % 3 == 1) naranja else violetaClaro
            particula.alpha = (90 + 150 * energia * (0.5f + 0.5f * sin(t * 3f + i))).toInt().coerceIn(30, 255)
            canvas.drawCircle(x, y, r * (0.018f + 0.012f * (i % 3)), particula)
        }

        // Siguiente cuadro (~30 fps)
        if (isShown) {
            val ahora = SystemClock.uptimeMillis()
            val espera = (33 - (ahora - ultimoCuadro)).coerceIn(0, 33)
            ultimoCuadro = ahora + espera
            postInvalidateDelayed(espera)
        }
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE) invalidate()
    }
}
