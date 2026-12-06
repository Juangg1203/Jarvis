"""Comprobaciones: después de usar una herramienta, mirar si de verdad pasó lo que dice.

Cada verificador recibe (cerebro, parametros, respuesta) y devuelve True, False o None (no se pudo saber).
Se irán sumando más en las fases 6 y 7 (por ejemplo, comprobar que la ventana de un programa sí se abrió).
"""
from ..texto import normalizar


def _recordatorio(cerebro, parametros, respuesta):
    cuando = str(parametros.get("fecha_hora", ""))[:16]
    return any(str(x.get("cuando", ""))[:16] == cuando for x in cerebro.agenda.pendientes()) if cuando else None


def _dato(cerebro, parametros, respuesta):
    dato = normalizar(str(parametros.get("dato", "")))
    return any(normalizar(d.get("texto", "")) == dato for d in cerebro.memoria.datos) if dato else None


def _olvido(cerebro, parametros, respuesta):
    dato = normalizar(str(parametros.get("dato", "")))
    return not any(dato in normalizar(d.get("texto", "")) for d in cerebro.memoria.datos) if dato else None


def _rutina(cerebro, parametros, respuesta):
    return cerebro.rutinas.buscar(str(parametros.get("nombre", ""))) is not None


def _archivo_resultado(cerebro, parametros, respuesta):
    import os
    return all(os.path.exists(r) for r in respuesta.resultados) if respuesta.resultados else None


VERIFICADORES = {
    "crear_recordatorio": _recordatorio,
    "recordar_dato": _dato,
    "olvidar_dato": _olvido,
    "crear_rutina": _rutina,
    "buscar_archivos": _archivo_resultado,
}
