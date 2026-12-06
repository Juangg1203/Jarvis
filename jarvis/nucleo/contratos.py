"""Contratos del núcleo: cómo se describen los estados, las herramientas, las acciones, los planes y los recuerdos.

Todas las piezas de Jarvis 2.0 hablan con estas mismas estructuras, así una habilidad nueva no obliga a
tocar el cerebro.
"""
import itertools
import time
from dataclasses import asdict, dataclass, field
from enum import Enum
from typing import Callable, Optional


class EstadoNucleo(str, Enum):
    """Lo que el orbe muestra. Los valores son los nombres que usa la interfaz."""
    INACTIVO = "esperando"
    ESCUCHANDO = "escuchando"
    PROCESANDO = "pensando"     # entendiendo la orden (reglas locales)
    RAZONANDO = "razonando"     # esperando al modelo de IA
    EJECUTANDO = "ejecutando"   # usando una herramienta
    HABLANDO = "hablando"
    ERROR = "error"
    DORMIDO = "dormido"


class Permiso(str, Enum):
    """Cuánto puede cambiar una herramienta. El guardián decide con esto, nunca con lo que diga el modelo."""
    LECTURA = "lectura"          # solo mira: buscar, leer, batería
    CAMBIO = "cambio"            # cambia algo reversible: abrir, volumen, recordatorios
    SENSIBLE = "sensible"        # pide tu «sí»: apagar, cerrar programas, ordenar carpetas
    DESTRUCTIVO = "destructivo"  # borra: siempre pide tu «sí» y va a la Papelera
    EXTERNO = "externo"          # sale a internet


class EstadoAccion(str, Enum):
    """Jarvis nunca dice que algo terminó si no llegó a COMPLETADA."""
    PEDIDA = "pedida"
    INICIADA = "iniciada"
    COMPLETADA = "completada"
    PENDIENTE = "pendiente"      # espera tu confirmación: todavía NO está hecho
    FALLIDA = "fallida"
    CANCELADA = "cancelada"


@dataclass
class Herramienta:
    nombre: str
    descripcion: str
    esquema: dict                       # JSON Schema de los parámetros
    permiso: Permiso = Permiso.CAMBIO
    habilidad: str = "general"          # grupo: windows, files, multimedia...
    activa: bool = True
    verificar: Optional[Callable] = None  # fn(parametros, respuesta) -> bool: comprueba que de verdad ocurrió


_ids = itertools.count(1)


@dataclass
class Accion:
    """Un uso de una herramienta, de principio a fin."""
    herramienta: str
    parametros: dict
    estado: EstadoAccion = EstadoAccion.PEDIDA
    id: int = field(default_factory=lambda: next(_ids))
    inicio: float = field(default_factory=time.time)
    fin: Optional[float] = None
    resultado: str = ""
    verificada: Optional[bool] = None   # None = esta herramienta todavía no sabe comprobarse
    tarea: Optional[int] = None

    def a_dict(self) -> dict:
        d = asdict(self)
        d["estado"] = self.estado.value
        d["segundos"] = round((self.fin or time.time()) - self.inicio, 2)
        return d


@dataclass
class Paso:
    """Un paso de un plan (Fase 4): qué herramienta, con qué datos y de qué pasos depende."""
    herramienta: str
    parametros: dict = field(default_factory=dict)
    depende_de: list = field(default_factory=list)  # índices de pasos anteriores
    descripcion: str = ""


@dataclass
class Plan:
    objetivo: str
    pasos: list = field(default_factory=list)

    def validar(self) -> list:
        """Errores del plan: dependencias hacia pasos que no existen o hacia adelante."""
        errores = []
        for i, p in enumerate(self.pasos):
            for d in p.depende_de:
                if not isinstance(d, int) or d < 0 or d >= i:
                    errores.append(f"El paso {i + 1} depende de un paso inválido ({d}).")
        return errores


class TipoRecuerdo(str, Enum):
    """Los seis tipos de memoria de Jarvis 2.0 (se implementan en la Fase 5)."""
    CORTO_PLAZO = "corto_plazo"
    LARGO_PLAZO = "largo_plazo"
    CONTEXTO = "contexto"
    PROYECTO = "proyecto"
    EXPERIENCIA = "experiencia"
    PROCEDIMIENTO = "procedimiento"


@dataclass
class Recuerdo:
    tipo: TipoRecuerdo
    texto: str
    importancia: float = 0.5            # 0 a 1: decide qué se recupera primero
    creado: float = field(default_factory=time.time)
    actualizado: float = field(default_factory=time.time)
    caduca: Optional[float] = None      # None = no caduca
    etiquetas: list = field(default_factory=list)
