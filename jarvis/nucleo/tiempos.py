"""Cronómetro por etapa (Fase 1): mide cuánto tarda cada parte de una orden para saber qué mejorar.

Etapas:
  reconocimiento  Whisper pasando tu voz a texto (solo órdenes habladas)
  comprension     reglas locales que intentan entender la orden
  seleccion       el modelo decidiendo qué herramienta usar (rondas que terminan en una herramienta)
  ejecucion       las herramientas trabajando (abrir, buscar, recordatorios...)
  respuesta       el modelo escribiendo la respuesta final
  sintesis        Piper preparando el primer audio de la respuesta
Además: primera_frase = desde que llega la orden hasta que la primera frase está lista para decirse.

Todo se guarda en %LOCALAPPDATA%\\Jarvis\\tiempos.jsonl. Nada sale de tu computador.
"""
import json
import statistics
import threading
import time

from .. import config

ETAPAS = ("reconocimiento", "comprension", "seleccion", "ejecucion", "respuesta", "sintesis")
NOMBRES = {"reconocimiento": "pasar tu voz a texto", "comprension": "entender la orden",
           "seleccion": "elegir herramientas", "ejecucion": "ejecutar", "respuesta": "escribir la respuesta",
           "sintesis": "preparar la voz", "primera_frase": "empezar a responder"}
MAX_LINEAS = 2000


def _archivo():
    return config.CARPETA_DATOS / "tiempos.jsonl"


class Medicion:
    def __init__(self, texto, origen="texto", reconocimiento=None):
        self.texto = texto[:120]
        self.origen = origen
        self.hora = time.time()
        self.inicio = time.monotonic()
        self.etapas = {}
        self.ruta = ""        # "reglas" o el nombre del cerebro que respondió
        self.guardada = False
        if reconocimiento is not None:
            self.etapas["reconocimiento"] = reconocimiento

    def sumar(self, etapa, segundos):
        self.etapas[etapa] = self.etapas.get(etapa, 0.0) + max(0.0, segundos)

    def primera_vez(self, etapa, segundos):
        self.etapas.setdefault(etapa, max(0.0, segundos))

    def marcar(self, etapa):
        """Registra el tiempo transcurrido desde que llegó la orden (solo la primera vez)."""
        self.primera_vez(etapa, time.monotonic() - self.inicio)

    def a_dict(self):
        return {"hora": round(self.hora, 1), "texto": self.texto, "origen": self.origen, "ruta": self.ruta,
                **{k: round(v, 3) for k, v in self.etapas.items()}}

    def linea(self):
        partes = [f"{NOMBRES.get(k, k)} {v:.2f}s" for k, v in self.etapas.items()]
        return f"[tiempos] {self.ruta or '?'} · " + " · ".join(partes)


_lock = threading.Lock()
_actual = None


def nueva(texto, origen="texto", reconocimiento=None) -> Medicion:
    """Empieza a medir una orden. Guarda la anterior si aún no se guardó."""
    global _actual
    with _lock:
        anterior, _actual = _actual, Medicion(texto, origen, reconocimiento)
    if anterior:
        guardar(anterior)
    return _actual


def actual():
    return _actual


def sumar(etapa, segundos):
    m = _actual
    if m and not m.guardada:
        m.sumar(etapa, segundos)


def primera_vez(etapa, segundos):
    m = _actual
    if m and not m.guardada:
        m.primera_vez(etapa, segundos)


def marcar(etapa):
    m = _actual
    if m and not m.guardada:
        m.marcar(etapa)


def ruta(nombre):
    m = _actual
    if m and not m.guardada:
        m.ruta = nombre


class medir:
    """with tiempos.medir("ejecucion"): ...  suma lo que tarde el bloque a esa etapa."""

    def __init__(self, etapa):
        self.etapa = etapa

    def __enter__(self):
        self.t0 = time.monotonic()
        return self

    def __exit__(self, *exc):
        sumar(self.etapa, time.monotonic() - self.t0)
        return False


def terminar():
    """Guarda la orden actual (se llama cuando Jarvis termina de hablar)."""
    m = _actual
    if m:
        guardar(m)


def guardar(m: Medicion):
    with _lock:
        if m.guardada:
            return
        m.guardada = True
    if not m.etapas:
        return  # órdenes sin nada medido (detente, informe de tiempos) no ensucian el promedio
    print(m.linea())
    try:
        config.CARPETA_DATOS.mkdir(parents=True, exist_ok=True)
        archivo = _archivo()
        with open(archivo, "a", encoding="utf-8") as f:
            f.write(json.dumps(m.a_dict(), ensure_ascii=False) + "\n")
        if archivo.stat().st_size > MAX_LINEAS * 400:  # recorta para que nunca crezca sin límite
            lineas = archivo.read_text(encoding="utf-8").splitlines()[-MAX_LINEAS // 2:]
            archivo.write_text("\n".join(lineas) + "\n", encoding="utf-8")
    except OSError as e:
        print(f"[tiempos] No pude guardar: {e}")


def leer(ultimas=50) -> list:
    try:
        lineas = _archivo().read_text(encoding="utf-8").splitlines()[-ultimas:]
    except OSError:
        return []
    salida = []
    for linea in lineas:
        try:
            salida.append(json.loads(linea))
        except ValueError:
            continue
    return salida


def resumen(ultimas=50) -> dict:
    """{etapa: {"mediana": s, "p90": s, "n": cuántas}} de las últimas órdenes."""
    datos = leer(ultimas)
    salida = {}
    for etapa in ETAPAS + ("primera_frase",):
        valores = sorted(d[etapa] for d in datos if isinstance(d.get(etapa), (int, float)))
        if valores:
            p90 = valores[min(len(valores) - 1, int(round(0.9 * (len(valores) - 1))))]
            salida[etapa] = {"mediana": round(statistics.median(valores), 2), "p90": round(p90, 2), "n": len(valores)}
    salida["_ordenes"] = len(datos)
    return salida


def _seg(s):
    return f"{s:.1f}".replace(".", ",") + " segundos"


def informe() -> str:
    """Resumen para decirlo en voz alta."""
    r = resumen()
    n = r.pop("_ordenes")
    if not n:
        return "Todavía no tengo tiempos medidos. Pídeme unas cuantas cosas y vuelve a preguntarme."
    partes = [f"{NOMBRES[k]}, {_seg(v['mediana'])}" for k, v in r.items() if k != "primera_frase"]
    texto = f"En mis últimas {n} órdenes, lo normal fue: " + "; ".join(partes) + "."
    if "primera_frase" in r:
        texto += f" Empiezo a responder en unos {_seg(r['primera_frase']['mediana'])}."
    lentas = {k: v for k, v in r.items() if k != "primera_frase"}
    peor = max(lentas, key=lambda k: lentas[k]["mediana"]) if lentas else None
    if peor and lentas[peor]["mediana"] >= 0.1:
        texto += f" Lo más lento es {NOMBRES[peor]}."
    return texto
