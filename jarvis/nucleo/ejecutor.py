"""Ejecutor de herramientas (Fase 3): el único camino por el que la IA puede hacer algo en tu PC.

Para cada herramienta que pide el modelo:
  1. Revisa que no hayas cancelado la tarea.
  2. Valida los parámetros contra el registro (nada de datos inventados o con el tipo equivocado).
  3. Publica la acción como INICIADA (la interfaz la muestra) y la ejecuta midiendo el tiempo.
  4. Decide el estado real: COMPLETADA, PENDIENTE (espera tu «sí»), FALLIDA o CANCELADA.
  5. Si la herramienta sabe comprobarse, verifica que de verdad ocurrió.
  6. Lo deja anotado en el registro de acciones.
El texto que vuelve al modelo empieza con el estado, para que nunca diga «listo» si no lo está.
"""
import time

from .. import seguridad
from . import tareas, tiempos
from .contratos import Accion, EstadoAccion, EstadoNucleo
from .eventos import bus
from .registro import registro

_PALABRAS_FALLO = ("no pude", "no encontre", "no encontré", "no existe", "error", "fallo", "falló", "no se pudo",
                   "no es valid", "no es válid", "falta ", "no se", "no sé")


def _pendientes(cerebro):
    return (getattr(cerebro, "pendiente_borrar", None), getattr(cerebro, "pendiente_accion", None))


def _estado_de(respuesta, cerebro, antes) -> EstadoAccion:
    texto = (respuesta.texto or "").strip().lower()
    ahora = _pendientes(cerebro)
    if any(a is not None and a is not b for a, b in zip(ahora, antes)) or "(pendiente: el usuario debe decir" in texto:
        return EstadoAccion.PENDIENTE
    if respuesta.expresion in ("triste", "enojado") or texto.startswith(_PALABRAS_FALLO):
        return EstadoAccion.FALLIDA
    return EstadoAccion.COMPLETADA


ETIQUETAS = {
    EstadoAccion.COMPLETADA: "[RESULTADO: completada]",
    EstadoAccion.PENDIENTE: "[RESULTADO: pendiente: todavía NO está hecho, espera que el usuario diga «sí»]",
    EstadoAccion.FALLIDA: "[RESULTADO: falló: NO digas que se hizo]",
    EstadoAccion.CANCELADA: "[RESULTADO: cancelada por el usuario]",
}


def ejecutar(nombre, parametros, funcion, cerebro=None):
    """Ejecuta funcion(nombre, parametros_validados) -> Respuesta y devuelve (Respuesta, Accion)."""
    from ..comandos import Respuesta

    tareas.comprobar()
    t = tareas.tarea_actual()
    accion = Accion(herramienta=nombre, parametros=parametros if isinstance(parametros, dict) else {},
                    tarea=t.id if t else None)
    limpio, errores = registro().validar(nombre, parametros)
    if errores:
        accion.estado, accion.resultado, accion.fin = EstadoAccion.FALLIDA, " ".join(errores), time.time()
        bus.publicar("accion", accion=accion.a_dict())
        return Respuesta("Parámetros no válidos: " + " ".join(errores), "pensando"), accion

    accion.estado = EstadoAccion.INICIADA
    bus.publicar("estado", estado=EstadoNucleo.EJECUTANDO.value)
    bus.publicar("accion", accion=accion.a_dict())
    t0, antes = time.monotonic(), _pendientes(cerebro)
    try:
        r = funcion(nombre, limpio)
        accion.estado = _estado_de(r, cerebro, antes)
    except tareas.Cancelado:
        accion.estado, r = EstadoAccion.CANCELADA, Respuesta("Cancelado.", "normal")
    except Exception as e:
        accion.estado, r = EstadoAccion.FALLIDA, Respuesta(f"Error: {e}", "triste")
    finally:
        tiempos.sumar("ejecucion", time.monotonic() - t0)

    h = registro().obtener(nombre)
    if accion.estado == EstadoAccion.COMPLETADA and h and h.verificar and cerebro is not None:
        try:
            accion.verificada = h.verificar(cerebro, limpio, r)
        except Exception as e:
            print(f"[ejecutor] No pude verificar {nombre}: {e}")
        if accion.verificada is False:
            accion.estado = EstadoAccion.FALLIDA
            r = Respuesta(r.texto + " (La comprobación dice que no quedó hecho.)", "preocupado", r.resultados)

    accion.resultado, accion.fin = (r.texto or "")[:200], time.time()
    seguridad.registrar("herramienta", f"{nombre} {accion.estado.value} {str(limpio)[:150]}")
    bus.publicar("accion", accion=accion.a_dict())
    bus.publicar("estado", estado=EstadoNucleo.RAZONANDO.value)
    if accion.estado == EstadoAccion.CANCELADA:
        raise tareas.Cancelado()
    return r, accion


def texto_para_modelo(texto, accion) -> str:
    return f"{ETIQUETAS.get(accion.estado, '')} {texto}".strip()
