# Jarvis 2.0 · Fases 1 a 3 (v8.0)

Diagnóstico completo y plan: <https://claude.ai/artifact/UYk4qKjua2xpEtEDoK7Y16>
Decisión de Juan (6 de diciembre de 2026): **aprobado, con la nube apagada**. Todo sigue funcionando sin internet.

## Fase 1 · Auditoría y cronómetro

**Objetivo:** medir cuánto tarda cada etapa de una orden en el portátil real antes de optimizar nada.

**Implementación:** `jarvis/nucleo/tiempos.py` mide seis etapas por orden: pasar la voz a texto (Whisper),
entender la orden (reglas), elegir herramientas (rondas del modelo que terminan en una herramienta), ejecutar,
escribir la respuesta y preparar la voz (Piper hasta el primer audio). También mide cuánto tarda en
*empezar* a responder. Cada orden se guarda en `%LOCALAPPDATA%\Jarvis\tiempos.jsonl` y se imprime en la consola.

**Cómo verlo:** di «¿cuánto tardas?» o «dame el informe de tiempos», o ejecuta `scripts\informe_tiempos.py`.

## Fase 2 · Contratos del núcleo

**Objetivo:** una sola forma de describir estados, herramientas, acciones, planes y recuerdos.

**Implementación:**
- `nucleo/contratos.py`: `EstadoNucleo` (7 estados del orbe), `Permiso` (lectura, cambio, sensible,
  destructivo, externo), `EstadoAccion` (pedida, iniciada, completada, pendiente, fallida, cancelada),
  `Herramienta`, `Accion`, `Paso`/`Plan` (para la Fase 4) y `Recuerdo`/`TipoRecuerdo` (para la Fase 5).
- `nucleo/registro.py`: registro de las 30 herramientas actuales con su permiso y su habilidad, y validación de
  parámetros (corrige "30" → 30, rechaza valores fuera de la lista, avisa si falta un dato).
- `nucleo/verificar.py`: comprobaciones reales después de recordatorios, datos de memoria, rutinas y búsquedas.

## Fase 3 · Cerebro central (primera parte)

**Objetivo:** un núcleo independiente de la ventana, que deje conversar mientras trabaja, que se pueda detener
del todo y que nunca diga que hizo algo que no hizo.

**Implementación:**
- `nucleo/eventos.py`: bus de eventos. La ventana dibuja el estado **real** que publica el núcleo.
- `nucleo/tareas.py`: cola de tareas. La conversación es una sola fila que se puede interrumpir: si hablas
  mientras Ollama está escribiendo, deja eso y te atiende. Las tareas de fondo (escribir documentos) siguen
  aparte y se pueden detener.
- `nucleo/ejecutor.py`: único camino para que la IA use una herramienta. Valida, ejecuta, mide, comprueba y
  le dice al modelo el estado real («completada», «pendiente: todavía NO está hecho», «falló»).
- `nucleo/nucleo.py`: une todo y tiene el **botón de emergencia** (`detener_todo`).
- Los modelos pequeños ya no pueden «narrar» acciones inventadas entre corchetes: se quitan de la voz y del
  chat, y si no queda nada, Jarvis pide que se lo digas de otra forma.

**Interfaz:** botón rojo ⏹ en la barra (cuenta las tareas activas), nuevos estados del orbe (razonando en
violeta, ejecutando en dorado con anillos rápidos, error en rojo) y fichas en el chat con cada herramienta
usada y su estado: ✓ hecha, ⏳ en curso, ⏸ espera tu «sí», ✗ falló.

**Voz:** «detente», «para», «para todo», «cancela todo», «alto» o «basta» detienen todo al instante.

## Archivos afectados

| Archivo | Cambio |
| --- | --- |
| `jarvis/nucleo/*` | Nuevo: el núcleo |
| `jarvis/main.py` | `ejecutar` pasa por la cola de tareas; botón de emergencia; cronómetro; estados reales; el escritor de documentos es una tarea de fondo |
| `jarvis/ia.py`, `gemini.py`, `ollama.py` | Las herramientas pasan por el ejecutor; se pueden cancelar a mitad; se quitan acciones inventadas entre corchetes |
| `jarvis/voz.py` | Mide Whisper y el primer audio de Piper |
| `jarvis/ui/*` | Botón ⏹, estados nuevos y fichas de acciones |
| `scripts/informe_tiempos.py` | Nuevo |
| `tests/test_v8.py` | 16 pruebas nuevas |

## Pruebas y resultados

- 92 pruebas pasan (las 76 anteriores + 16 nuevas). Una prueba vieja se ajustó a propósito: ahora el resultado
  de una herramienta empieza con su estado (`[RESULTADO: completada] Volumen al 30 %.`).
- Prueba de humo del programa completo sin ventana: «qué hora es», una charla con herramienta (Ollama simulado),
  «detente» y «cuánto tardas» funcionan de punta a punta.
- La interfaz se revisó en Chromium sin errores de JavaScript.

## Errores encontrados y pendientes

- **Todavía falta la Fase 4**: «abre Spotify y ponme una canción de DCM» sigue fallando, porque las reglas de
  texto aún deciden antes que la IA. Eso es exactamente lo que cambia la Fase 4.
- Los tiempos reales hay que medirlos en el portátil de Juan (no se pueden medir en la nube).
- `test_celular_pide_codigo` sigue fallando solo en el PC de Juan por el antivirus (ya conocido).
- La interrupción se revisa entre trozos de la respuesta del modelo y antes de cada herramienta: una
  herramienta que ya empezó (por ejemplo, ordenar una carpeta) termina su paso antes de detenerse.
