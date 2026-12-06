"""El núcleo de Jarvis 2.0 (Fase 3): une el bus de eventos, la cola de tareas y el botón de emergencia.

No sabe nada de la ventana ni de las habilidades: la interfaz se suscribe a sus eventos y las habilidades solo
se usan a través del ejecutor. En la Fase 4 aquí se añaden la comprensión del lenguaje y los planes.
"""
import re
from collections import deque

from .eventos import bus as _bus_global
from .tareas import ColaTareas

# Frases que detienen TODO al instante, sin esperar a que termine lo que esté haciendo.
EMERGENCIA = {"para", "para todo", "para ya", "parale", "detente", "detente jarvis", "deten todo", "detenlo todo",
              "detener todo", "cancela todo", "cancelalo todo", "alto", "stop", "basta", "jarvis detente",
              "jarvis para", "para jarvis"}
_RE_INFORME = re.compile(r"^(?:dame (?:el |un )?|dime (?:el |tu )?)?(?:informe|reporte) de (?:tus )?tiempos$|"
                         r"^(?:cuanto|que tanto) (?:tardas|te demoras|demoras)(?: en responder)?$|"
                         r"^(?:que tan rapido|que tan lento) (?:eres|respondes|estas)$|^(?:mide|muestrame) tus tiempos$")


class Nucleo:
    def __init__(self, bus=None):
        self.bus = bus or _bus_global
        self.tareas = ColaTareas(self.bus)
        self.al_detener = []           # funciones extra para el botón de emergencia (callar la voz, etc.)
        self.acciones = deque(maxlen=40)
        self.bus.suscribir("accion", self._anotar_accion)

    def _anotar_accion(self, evento):
        a = evento.datos.get("accion") or {}
        for i, vieja in enumerate(self.acciones):
            if vieja.get("id") == a.get("id"):
                self.acciones[i] = a
                return
        self.acciones.appendleft(a)

    @staticmethod
    def es_emergencia(t_normalizado: str) -> bool:
        return t_normalizado.strip() in EMERGENCIA

    @staticmethod
    def es_informe_tiempos(t_normalizado: str) -> bool:
        return bool(_RE_INFORME.match(t_normalizado.strip()))

    def estado(self, estado: str):
        self.bus.publicar("estado", estado=estado)

    def detener_todo(self) -> int:
        """Botón de emergencia: cancela todas las tareas y llama a cada función de al_detener."""
        n = self.tareas.cancelar_todo()
        for funcion in self.al_detener:
            try:
                funcion()
            except Exception as e:
                print(f"[nucleo] Error al detener: {e}")
        self.bus.publicar("emergencia", tareas=n)
        return n

    def resumen(self) -> dict:
        """Lo que se ve en el centro de operaciones."""
        return {"activas": [t.a_dict() for t in self.tareas.activas()],
                "historial": [t.a_dict() for t in self.tareas.historial()[:15]],
                "acciones": list(self.acciones)[:15]}
