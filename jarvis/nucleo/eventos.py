"""Bus de eventos: el núcleo cuenta lo que hace y quien quiera (la ventana, el celular, las pruebas) lo escucha.

Así el orbe muestra el estado REAL de Jarvis: solo cambia cuando el núcleo publica un cambio.
"""
import threading
import time
from collections import defaultdict
from dataclasses import dataclass, field


@dataclass
class Evento:
    tipo: str
    datos: dict = field(default_factory=dict)
    hora: float = field(default_factory=time.time)


class Bus:
    def __init__(self):
        self._subs = defaultdict(list)
        self._lock = threading.Lock()

    def suscribir(self, tipo: str, funcion):
        """tipo "*" recibe todos los eventos. Devuelve una función para darse de baja."""
        with self._lock:
            self._subs[tipo].append(funcion)

        def baja():
            with self._lock:
                if funcion in self._subs[tipo]:
                    self._subs[tipo].remove(funcion)
        return baja

    def publicar(self, tipo: str, **datos) -> Evento:
        evento = Evento(tipo, datos)
        with self._lock:
            oyentes = list(self._subs.get(tipo, ())) + list(self._subs.get("*", ()))
        for funcion in oyentes:
            try:
                funcion(evento)
            except Exception as e:  # un oyente roto nunca debe tumbar al núcleo
                print(f"[eventos] Error en un oyente de «{tipo}»: {e}")
        return evento


bus = Bus()  # el bus de todo Jarvis
