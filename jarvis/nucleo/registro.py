"""Registro de herramientas (Fase 2): una sola lista con cada herramienta, su descripción, sus parámetros y
su nivel de permiso. El núcleo valida aquí los datos antes de ejecutar nada.

En esta versión el registro se llena con las herramientas que Jarvis ya tenía (ia.HERRAMIENTAS). En la Fase 7
cada habilidad vivirá en su propia carpeta y se registrará sola, sin tocar este archivo.
"""
import threading

from .contratos import Herramienta, Permiso

# Nivel de permiso de cada herramienta existente. Lo que no aparezca aquí se trata como CAMBIO.
PERMISOS = {
    "buscar_archivos": Permiso.LECTURA, "estado_seguridad": Permiso.LECTURA, "listar_recordatorios": Permiso.LECTURA,
    "buscar_en_conversaciones": Permiso.LECTURA, "leer_documento": Permiso.LECTURA, "bateria": Permiso.LECTURA,
    "ver_pantalla": Permiso.LECTURA, "leer_notificaciones": Permiso.LECTURA,
    "abrir": Permiso.CAMBIO, "bloquear_equipo": Permiso.CAMBIO, "crear_recordatorio": Permiso.CAMBIO,
    "cancelar_recordatorio": Permiso.CAMBIO, "ejecutar_rutina": Permiso.CAMBIO, "crear_rutina": Permiso.CAMBIO,
    "recordar_dato": Permiso.CAMBIO, "olvidar_dato": Permiso.CAMBIO, "volumen": Permiso.CAMBIO,
    "brillo": Permiso.CAMBIO, "wifi": Permiso.CAMBIO, "reproducir_musica": Permiso.CAMBIO,
    "control_musica": Permiso.CAMBIO, "redactar_documento": Permiso.CAMBIO, "redactar_correo": Permiso.CAMBIO,
    "preparar_respuesta": Permiso.CAMBIO,
    "energia": Permiso.SENSIBLE, "cerrar_programa": Permiso.SENSIBLE, "cerrar_colgados": Permiso.SENSIBLE,
    "ordenar_carpeta": Permiso.SENSIBLE,
    "eliminar": Permiso.DESTRUCTIVO,
    "buscar_internet": Permiso.EXTERNO,
}

HABILIDADES = {
    "files": {"buscar_archivos", "abrir", "eliminar", "leer_documento", "ordenar_carpeta"},
    "windows": {"volumen", "brillo", "wifi", "bateria", "energia", "cerrar_programa", "cerrar_colgados",
                "bloquear_equipo", "ver_pantalla"},
    "productivity": {"crear_recordatorio", "listar_recordatorios", "cancelar_recordatorio", "ejecutar_rutina",
                     "crear_rutina", "redactar_documento"},
    "memory": {"recordar_dato", "olvidar_dato", "buscar_en_conversaciones"},
    "multimedia": {"reproducir_musica", "control_musica"},
    "email": {"redactar_correo", "leer_notificaciones", "preparar_respuesta"},
    "security": {"estado_seguridad"},
    "research": {"buscar_internet"},
}

_TIPOS = {"string": str, "integer": int, "number": (int, float), "boolean": bool, "array": list, "object": dict}


class Registro:
    def __init__(self):
        self._herramientas = {}
        self._lock = threading.Lock()

    def registrar(self, h: Herramienta) -> Herramienta:
        with self._lock:
            self._herramientas[h.nombre] = h
        return h

    def obtener(self, nombre):
        return self._herramientas.get(nombre)

    def todas(self, solo_activas=True) -> list:
        return [h for h in self._herramientas.values() if h.activa or not solo_activas]

    def activar(self, nombre, activa=True) -> bool:
        h = self.obtener(nombre)
        if h:
            h.activa = activa
        return bool(h)

    def validar(self, nombre, parametros):
        """Devuelve (parametros_limpios, lista_de_errores). Corrige tipos obvios ("3" -> 3, "sí" -> True)."""
        h = self.obtener(nombre)
        if h is None:
            return {}, [f"No existe la herramienta «{nombre}»."]
        if not h.activa:
            return {}, [f"La herramienta «{nombre}» está desactivada."]
        if not isinstance(parametros, dict):
            parametros = {}
        props = (h.esquema or {}).get("properties", {}) or {}
        limpio, errores = dict(parametros), []
        for campo in (h.esquema or {}).get("required", []) or []:
            if limpio.get(campo) in (None, ""):
                errores.append(f"Falta «{campo}».")
        for campo, valor in list(limpio.items()):
            regla = props.get(campo)
            if not regla or valor is None:
                continue  # se aceptan campos extra: algunas herramientas leen nombres alternativos
            tipo = regla.get("type")
            valor = _corregir(valor, tipo)
            limpio[campo] = valor
            esperado = _TIPOS.get(tipo)
            if esperado and not isinstance(valor, esperado) or (tipo in ("integer", "number") and isinstance(valor, bool)):
                errores.append(f"«{campo}» debería ser {tipo}.")
            elif "enum" in regla and valor not in regla["enum"]:
                errores.append(f"«{campo}» debe ser uno de: {', '.join(map(str, regla['enum']))}.")
        return limpio, errores


def _corregir(valor, tipo):
    if tipo == "integer" and isinstance(valor, str) and valor.strip().lstrip("-").isdigit():
        return int(valor.strip())
    if tipo == "integer" and isinstance(valor, float) and valor.is_integer():
        return int(valor)
    if tipo == "number" and isinstance(valor, str):
        try:
            return float(valor.replace(",", "."))
        except ValueError:
            return valor
    if tipo == "boolean" and isinstance(valor, str) and valor.strip().lower() in ("true", "false", "si", "sí", "no"):
        return valor.strip().lower() in ("true", "si", "sí")
    if tipo == "string" and isinstance(valor, (int, float)) and not isinstance(valor, bool):
        return str(valor)
    return valor


def _verificadores():
    """Herramientas que saben comprobar que de verdad ocurrió lo que dicen."""
    from .verificar import VERIFICADORES
    return VERIFICADORES


_registro = None


def registro() -> Registro:
    """El registro de Jarvis, lleno con sus herramientas (se arma la primera vez que se pide)."""
    global _registro
    if _registro is None:
        from ..gemini import BUSCAR_INTERNET
        from ..ia import HERRAMIENTAS
        r = Registro()
        verifs = _verificadores()
        for d in HERRAMIENTAS + [BUSCAR_INTERNET]:
            if "input_schema" not in d:
                continue  # herramientas de servidor (el buscador de Claude) no pasan por Jarvis
            nombre = d["name"]
            r.registrar(Herramienta(
                nombre=nombre, descripcion=d.get("description", ""), esquema=d["input_schema"],
                permiso=PERMISOS.get(nombre, Permiso.CAMBIO),
                habilidad=next((k for k, v in HABILIDADES.items() if nombre in v), "general"),
                verificar=verifs.get(nombre)))
        _registro = r
    return _registro
