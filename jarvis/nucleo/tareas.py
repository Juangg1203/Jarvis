"""Cola de tareas (Fase 3): cada cosa que Jarvis hace es una tarea que se puede ver y detener.

- La CONVERSACIÓN es una sola fila: si le hablas mientras está pensando, deja lo anterior y te atiende
  (interrupción).
- Las tareas de FONDO (escribir un documento, y en fases siguientes planes largos) siguen solas: puedes
  seguir conversando mientras tanto.
- El botón de emergencia cancela todas.

Una tarea cancelada no se mata a la fuerza: el código revisa `comprobar()` en puntos seguros (antes de cada
herramienta, entre trozos de la respuesta del modelo) y se detiene ahí, sin dejar nada a medias.
"""
import itertools
import threading
import time
from collections import deque

from .eventos import bus as _bus_global


class Cancelado(BaseException):
    """La tarea se detuvo porque la cancelaste (o pulsaste el botón de emergencia).

    Hereda de BaseException (como asyncio.CancelledError) para que ningún «except Exception» la trague."""


_ids = itertools.count(1)
_local = threading.local()


class Tarea:
    def __init__(self, descripcion, tipo="fondo"):
        self.id = next(_ids)
        self.descripcion = descripcion[:140]
        self.tipo = tipo
        self.estado = "en_cola"
        self.inicio = time.time()
        self.fin = None
        self.error = ""
        self._cancelar = threading.Event()

    @property
    def cancelada(self) -> bool:
        return self._cancelar.is_set()

    def cancelar(self):
        self._cancelar.set()

    def a_dict(self) -> dict:
        return {"id": self.id, "descripcion": self.descripcion, "tipo": self.tipo, "estado": self.estado,
                "segundos": round((self.fin or time.time()) - self.inicio, 1), "error": self.error}


def tarea_actual():
    return getattr(_local, "tarea", None)


def comprobar():
    """Lanza Cancelado si la tarea de este hilo fue cancelada. Llamarlo en puntos seguros."""
    t = tarea_actual()
    if t is not None and t.cancelada:
        raise Cancelado()


def cancelada() -> bool:
    t = tarea_actual()
    return t is not None and t.cancelada


class ColaTareas:
    def __init__(self, bus=None, historial=50):
        self.bus = bus or _bus_global
        self._activas = {}
        self._historial = deque(maxlen=historial)
        self._lock = threading.Lock()
        self._conversacion = threading.Lock()  # una sola conversación a la vez

    def _publicar(self, t):
        self.bus.publicar("tarea", tarea=t.a_dict(), activas=len(self._activas))

    def _correr(self, t, funcion, args, kwargs):
        _local.tarea = t
        try:
            if t.cancelada:
                raise Cancelado()
            t.estado = "en_curso"
            self._publicar(t)
            resultado = funcion(*args, **kwargs)
            t.estado = "cancelada" if t.cancelada else "completada"
            return resultado
        except Cancelado:
            t.estado = "cancelada"
        except Exception as e:
            t.estado, t.error = "fallida", str(e)[:200]
            raise
        finally:
            t.fin = time.time()
            _local.tarea = None
            with self._lock:
                self._activas.pop(t.id, None)
                self._historial.appendleft(t)
            self._publicar(t)

    def _nueva(self, descripcion, tipo):
        t = Tarea(descripcion, tipo)
        with self._lock:
            self._activas[t.id] = t
        return t

    def lanzar(self, descripcion, funcion, *args, **kwargs) -> Tarea:
        """Tarea de fondo en su propio hilo. Devuelve la tarea enseguida."""
        t = self._nueva(descripcion, "fondo")

        def hilo():
            try:
                self._correr(t, funcion, args, kwargs)
            except Exception as e:
                print(f"[tareas] La tarea «{t.descripcion}» falló: {e}")
        threading.Thread(target=hilo, daemon=True, name=f"tarea-{t.id}").start()
        return t

    def conversar(self, descripcion, funcion, *args, **kwargs):
        """Corre funcion como LA conversación actual, en este mismo hilo.

        Si ya había una conversación pensando, la cancela primero (la interrumpes al hablar) y espera a que
        suelte el turno."""
        for vieja in self.activas("conversacion"):
            vieja.cancelar()
        t = self._nueva(descripcion, "conversacion")
        with self._conversacion:
            return self._correr(t, funcion, args, kwargs)

    def activas(self, tipo=None) -> list:
        with self._lock:
            return [t for t in self._activas.values() if tipo is None or t.tipo == tipo]

    def historial(self) -> list:
        with self._lock:
            return list(self._historial)

    def cancelar(self, id_) -> bool:
        with self._lock:
            t = self._activas.get(int(id_))
        if t:
            t.cancelar()
            self._publicar(t)
        return bool(t)

    def cancelar_todo(self) -> int:
        activas = self.activas()
        for t in activas:
            t.cancelar()
        return len(activas)
